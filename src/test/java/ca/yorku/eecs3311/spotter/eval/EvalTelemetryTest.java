package ca.yorku.eecs3311.spotter.eval;

import static org.assertj.core.api.Assertions
        .assertThat;
import static org.assertj.core.api.Assertions
        .assertThatThrownBy;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ca.yorku.eecs3311.spotter.agent
        .ModelTier;
import ca.yorku.eecs3311.spotter.agent
        .ScriptedLLMClient;
import ca.yorku.eecs3311.spotter
        .infrastructure.config.SpotterConfig;

import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.sdk.trace.data.SpanData;

/**
 * The spans each Input exports: one invoke_agent
 * span, a chat span per model call and an
 * execute_tool span per lookup, all in that
 * Input's own trace. The model is a stub and the
 * exporter a fake, so nothing leaves the process.
 */
class EvalTelemetryTest {

    private static final ObjectMapper JSON =
            new ObjectMapper();
    private static final String KEY =
            "sk-ant-telemetry-test-0123456789";
    private static final String FAST = "fast-model";
    private static final String STRONG =
            "strong-model";

    private static final AttributeKey<String> OP =
        AttributeKey.stringKey(
            "gen_ai.operation.name");
    private static final AttributeKey<String> MODEL =
        AttributeKey.stringKey(
            "gen_ai.request.model");
    private static final AttributeKey<String> IN =
        AttributeKey.stringKey(
            "gen_ai.input.messages");
    private static final AttributeKey<String> OUT =
        AttributeKey.stringKey(
            "gen_ai.output.messages");
    private static final AttributeKey<String> TOOL =
        AttributeKey.stringKey("gen_ai.tool.name");
    private static final AttributeKey<String> ARGS =
        AttributeKey.stringKey(
            "gen_ai.tool.call.arguments");
    private static final AttributeKey<String>
        RESULT = AttributeKey.stringKey(
            "gen_ai.tool.call.result");

    @TempDir
    Path dir;

    private final ScriptedLLMClient model =
            new ScriptedLLMClient();
    private final List<FakeSpanExporter> exporters =
            new ArrayList<>();
    private final StringWriter stdout =
            new StringWriter();
    private final ByteArrayOutputStream stderr =
            new ByteArrayOutputStream();
    private EvalSession session;

    @AfterEach
    void close() {
        if (session != null) {
            session.close();
        }
    }

    /** A session whose traces go to fakes. */
    private void open(boolean exportFails) {
        session = new EvalSession(model,
            dir.resolve("eval.db"), LocalDate.now(),
            EvalMain.redactor(KEY),
            tier -> tier == ModelTier.REASONING
                ? STRONG : FAST,
            settings -> {
                FakeSpanExporter fake = exportFails
                    ? FakeSpanExporter.failing()
                    : FakeSpanExporter.accepting();
                exporters.add(fake);
                return EvalTrace.withExporter(fake);
            });
    }

    private int serve(String... lines) {
        return session.serve(
            new BufferedReader(new StringReader(
                String.join("\n", lines) + "\n")),
            new PrintWriter(stdout),
            new PrintStream(stderr, true,
                StandardCharsets.UTF_8));
    }

    private static String input(String id,
                                String question) {
        return JSON.createObjectNode()
            .put("id", id)
            .put("input", question)
            .set("otlp", JSON.createObjectNode()
                .put(EvalTrace.ENDPOINT,
                    "http://collector.invalid/v1/traces")
                .put(EvalTrace.PROTOCOL,
                    "http/protobuf")
                .put(EvalTrace.HEADERS,
                    "Authorization=Bearer test"))
            .toString();
    }

    private List<JsonNode> responses()
            throws Exception {
        List<JsonNode> parsed = new ArrayList<>();
        for (String line
                : stdout.toString().split("\n")) {
            if (!line.isBlank()) {
                parsed.add(JSON.readTree(line));
            }
        }
        return parsed;
    }

    private String err() {
        return stderr.toString(
            StandardCharsets.UTF_8);
    }

    /** All four lookups, then an answer. */
    private void scriptAllFourTools() {
        model.requestTool("strength_analytics",
                Map.of("lift", "squat"))
            .requestTool("training_plan", Map.of())
            .requestTool("recovery_readings",
                Map.of("days", "7"))
            .requestTool("available_foods",
                Map.of("query", "chicken"))
            .reply("{\"reply\":\"Squat is up and"
                + " recovery is fine.\"}");
    }

    @Test
    @DisplayName("A model span per call carries the"
            + " model, input and output messages")
    void modelSpans() throws Exception {
        open(false);
        scriptAllFourTools();

        assertThat(serve(input("1",
            "How is my squat?"))).isZero();

        FakeSpanExporter fake = exporters.get(0);
        List<SpanData> chats = fake.named("chat ");
        assertThat(chats).hasSize(5);
        for (SpanData chat : chats) {
            assertThat(chat.getName())
                .isEqualTo("chat " + STRONG);
            assertThat(chat.getAttributes().get(OP))
                .isEqualTo("chat");
            assertThat(chat.getAttributes()
                .get(MODEL)).isEqualTo(STRONG);
            assertThat(chat.getStatus()
                .getStatusCode())
                .isEqualTo(StatusCode.OK);

            JsonNode in = JSON.readTree(
                chat.getAttributes().get(IN));
            assertThat(in.get(0).get("role")
                .asText()).isEqualTo("system");
            assertThat(in.get(1).get("role")
                .asText()).isEqualTo("user");
            assertThat(in.get(1).get("content")
                .asText())
                .contains("How is my squat?");
        }

        JsonNode firstOut = JSON.readTree(chats.get(0)
            .getAttributes().get(OUT)).get(0);
        assertThat(firstOut.get("role").asText())
            .isEqualTo("assistant");
        JsonNode call = firstOut.get("tool_calls")
            .get(0).get("function");
        assertThat(call.get("name").asText())
            .isEqualTo("strength_analytics");
        assertThat(JSON.readTree(call
                .get("arguments").asText())
                .get("lift").asText())
            .isEqualTo("squat");

        JsonNode lastOut = JSON.readTree(chats.get(4)
            .getAttributes().get(OUT)).get(0);
        assertThat(lastOut.get("content").asText())
            .contains("Squat is up");
        assertThat(lastOut.has("tool_calls"))
            .isFalse();
    }

    @Test
    @DisplayName("Each of the four lookups gets an"
            + " execute_tool span with its arguments"
            + " and result")
    void toolSpans() {
        open(false);
        scriptAllFourTools();

        assertThat(serve(input("1",
            "How is my squat?"))).isZero();

        FakeSpanExporter fake = exporters.get(0);
        List<SpanData> tools =
            fake.named("execute_tool ");
        assertThat(tools).extracting(
                s -> s.getAttributes().get(TOOL))
            .containsExactly("strength_analytics",
                "training_plan",
                "recovery_readings",
                "available_foods");
        for (SpanData tool : tools) {
            assertThat(tool.getName()).isEqualTo(
                "execute_tool "
                + tool.getAttributes().get(TOOL));
            assertThat(tool.getAttributes().get(OP))
                .isEqualTo("execute_tool");
            assertThat(tool.getAttributes()
                .get(ARGS)).startsWith("{");
            assertThat(tool.getAttributes()
                .get(RESULT)).isNotBlank();
        }
        assertThat(tools.get(0).getAttributes()
                .get(ARGS))
            .isEqualTo("{\"lift\":\"squat\"}");

        // The result on the span is what the model
        // was actually sent next.
        String sentBack = model.received().get(1)
            .userPrompt();
        assertThat(sentBack).contains(
            tools.get(0).getAttributes()
                .get(RESULT));
    }

    @Test
    @DisplayName("Model and tool spans sit under the"
            + " Input's invoke_agent span")
    void spansShareOneTrace() {
        open(false);
        scriptAllFourTools();

        serve(input("1", "How is my squat?"));

        FakeSpanExporter fake = exporters.get(0);
        List<SpanData> agents =
            fake.named("invoke_agent");
        assertThat(agents).hasSize(1);
        SpanData agent = agents.get(0);
        assertThat(agent.getAttributes().get(OP))
            .isEqualTo("invoke_agent");
        assertThat(agent.getParentSpanContext()
            .isValid()).isFalse();

        for (SpanData span : fake.spans()) {
            if (span == agent) {
                continue;
            }
            assertThat(span.getTraceId())
                .isEqualTo(agent.getTraceId());
            assertThat(span.getParentSpanId())
                .isEqualTo(agent.getSpanId());
        }
    }

    @Test
    @DisplayName("Every Input has its own trace and"
            + " exporter, and reports export ok")
    void oneTracePerInput() throws Exception {
        open(false);
        model.reply("{\"reply\":\"First.\"}")
            .reply("{\"reply\":\"Second.\"}");

        assertThat(serve(input("1", "One?"),
            input("2", "Two?"))).isZero();

        assertThat(exporters).hasSize(2);
        assertThat(exporters.get(0)
            .named("chat ")).hasSize(1);
        assertThat(exporters.get(1)
            .named("chat ")).hasSize(1);
        assertThat(exporters.get(0).spans().get(0)
                .getTraceId())
            .isNotEqualTo(exporters.get(1).spans()
                .get(0).getTraceId());
        assertThat(responses()).allSatisfy(r ->
            assertThat(r.get("telemetry_export_ok")
                .asBoolean()).isTrue());
    }

    @Test
    @DisplayName("A failed export still answers but"
            + " reports telemetry_export_ok false")
    void failedExportIsReported() throws Exception {
        open(true);
        model.reply("{\"reply\":\"Still here.\"}");

        assertThat(serve(input("1", "Hi?")))
            .isZero();

        JsonNode reply = responses().get(0);
        assertThat(reply.get("output").asText())
            .isEqualTo("Still here.");
        assertThat(reply.get("telemetry_export_ok")
            .asBoolean()).isFalse();
        assertThat(err())
            .contains("Trace export incomplete");
    }

    @Test
    @DisplayName("Missing OTLP settings answer"
            + " without a trace and report false")
    void missingSettings() throws Exception {
        session = new EvalSession(model,
            dir.resolve("eval.db"), LocalDate.now(),
            EvalMain.redactor(KEY));
        model.reply("{\"reply\":\"No trace.\"}");

        assertThat(serve("{\"id\":\"1\","
            + "\"input\":\"Hi?\"}")).isZero();

        JsonNode reply = responses().get(0);
        assertThat(reply.get("output").asText())
            .isEqualTo("No trace.");
        assertThat(reply.get("telemetry_export_ok")
            .asBoolean()).isFalse();
        assertThat(err())
            .contains("No Trace for this Input");
    }

    @Test
    @DisplayName("Settings that are not the"
            + " runner's are refused without"
            + " echoing the header")
    void rejectsBadSettings() {
        assertThatThrownBy(() ->
            EvalTrace.fromSettings(JSON
                .createObjectNode()
                .put(EvalTrace.ENDPOINT,
                    "http://x/v1/traces")
                .put(EvalTrace.PROTOCOL, "grpc")
                .put(EvalTrace.HEADERS,
                    "Authorization=Bearer secret")))
            .isInstanceOf(
                IllegalStateException.class)
            .hasMessageNotContaining("secret");
    }

    @Test
    @DisplayName("The API key never reaches a span,"
            + " stdout or stderr")
    void neverExportsTheKey() throws Exception {
        Path env = dir.resolve(".env");
        Files.writeString(env,
            SpotterConfig.KEY_API + "=" + KEY + "\n");
        SpotterConfig config = SpotterConfig.load(env);

        // The key turns up in the question, in a
        // tool's arguments and so its result, and in
        // the model's reply, then the model fails
        // with it in the error message.
        ScriptedLLMClient leaky =
            new ScriptedLLMClient()
                .requestTool("strength_analytics",
                    Map.of("lift", KEY))
                .reply("{\"reply\":\"Your key is "
                    + KEY + "\"}");
        List<FakeSpanExporter> fakes =
            new ArrayList<>();
        EvalTrace.Factory traces = settings -> {
            FakeSpanExporter fake =
                FakeSpanExporter.accepting();
            fakes.add(fake);
            return EvalTrace.withExporter(fake);
        };
        ByteArrayOutputStream out =
            new ByteArrayOutputStream();
        int code = EvalMain.run(
            new String[] {EvalMain.FLAG}, config,
            ignored -> leaky, traces,
            new ByteArrayInputStream((input("1",
                "Is " + KEY + " my key?")
                + "\n" + input("2", "Again?") + "\n")
                .getBytes(StandardCharsets.UTF_8)),
            out, new PrintStream(stderr, true,
                StandardCharsets.UTF_8));

        // The second Input runs out of script, so
        // the model "fails" and the session ends.
        assertThat(code)
            .isEqualTo(EvalSession.EXIT_FAILED);
        assertThat(fakes).hasSize(2);

        String spans = fakes.get(0).everything()
            + fakes.get(1).everything();
        assertThat(fakes.get(0).named("chat "))
            .hasSize(2);
        assertThat(fakes.get(0)
            .named("execute_tool ")).hasSize(1);
        assertThat(fakes.get(1).named("chat "))
            .hasSize(1);
        assertThat(spans).contains("[redacted]");
        assertThat(spans).doesNotContain(KEY);
        assertThat(out.toString(
                StandardCharsets.UTF_8))
            .contains("[redacted]")
            .doesNotContain(KEY);
        assertThat(err()).doesNotContain(KEY);
    }
}
