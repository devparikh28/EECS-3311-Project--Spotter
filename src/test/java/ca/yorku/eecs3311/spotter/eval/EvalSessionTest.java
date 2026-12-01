package ca.yorku.eecs3311.spotter.eval;

import static org.assertj.core.api.Assertions
        .assertThat;
import static org.assertj.core.api.Assertions
        .assertThatThrownBy;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider
        .ValueSource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ca.yorku.eecs3311.spotter.agent.LLMClient;
import ca.yorku.eecs3311.spotter.agent
        .LLMException;
import ca.yorku.eecs3311.spotter.agent
        .LLMRequest;
import ca.yorku.eecs3311.spotter.agent
        .LLMResponse;
import ca.yorku.eecs3311.spotter.agent
        .ScriptedLLMClient;
import ca.yorku.eecs3311.spotter.agent
        .TokenUsage;
import ca.yorku.eecs3311.spotter.domain
        .ChatReply;

/**
 * The JSON line protocol the KUMA runner speaks.
 *
 * The model is a stub, so every test is about
 * what Spotter does with a line: the id comes
 * back unchanged, the reply is the output, the
 * conversation and memory carry to the next
 * line, and a bad line stops the session without
 * writing anything to stdout.
 */
class EvalSessionTest {

    private static final ObjectMapper JSON =
            new ObjectMapper();

    @TempDir
    Path dir;

    private ScriptedLLMClient model;
    private EvalSession session;
    private final StringWriter stdout =
            new StringWriter();
    private final ByteArrayOutputStream stderr =
            new ByteArrayOutputStream();

    @BeforeEach
    void open() {
        model = new ScriptedLLMClient();
        session = new EvalSession(model,
            dir.resolve("eval.db"),
            LocalDate.now(),
            EvalMain.redactor("sk-test-secret"));
    }

    @AfterEach
    void close() {
        session.close();
    }

    private int serve(String... lines) {
        return session.serve(
            new BufferedReader(new StringReader(
                String.join("\n", lines) + "\n")),
            new PrintWriter(stdout),
            new PrintStream(stderr, true,
                StandardCharsets.UTF_8));
    }

    private List<JsonNode> responses()
            throws Exception {
        List<JsonNode> parsed =
                new java.util.ArrayList<>();
        for (String line : stdout.toString()
                .split("\n")) {
            if (!line.isBlank()) {
                parsed.add(JSON.readTree(line));
            }
        }
        return parsed;
    }

    private static String input(String id,
                                String question) {
        return JSON.createObjectNode()
            .put("id", id)
            .put("input", question)
            .set("otlp", JSON.createObjectNode())
            .toString();
    }

    @Test
    @DisplayName("Each Input gets one JSON line"
            + " with its id and the reply")
    void answersEachLine() throws Exception {
        model.reply("{\"reply\":\"Squat is"
                + " moving well.\"}")
             .reply("{\"reply\":\"Bench has"
                + " stalled.\"}");

        int code = serve(
            input("1", "How is my squat?"),
            input("2", "And my bench?"));

        assertThat(code).isZero();
        List<JsonNode> out = responses();
        assertThat(out).hasSize(2);
        assertThat(out.get(0).get("id").asText())
            .isEqualTo("1");
        assertThat(out.get(0).get("output")
            .asText())
            .isEqualTo("Squat is moving well.");
        assertThat(out.get(0)
            .get("telemetry_export_ok")
            .isBoolean()).isTrue();
        assertThat(out.get(0)
            .get("telemetry_export_ok")
            .asBoolean()).isFalse();
        assertThat(out.get(1).get("id").asText())
            .isEqualTo("2");
        assertThat(out.get(1).get("output")
            .asText())
            .isEqualTo("Bench has stalled.");
    }

    @Test
    @DisplayName("The second Input sees the first"
            + " turn and the remembered fact")
    void keepsConversationAndMemory() {
        model.reply("{\"reply\":\"Noted, we will"
                + " plan around Fridays.\","
                + "\"remember\":\"cannot train on"
                + " Fridays any more\"}")
             .reply("{\"reply\":\"Thursday"
                + " then.\"}");

        int code = serve(
            input("a", "I can't train Fridays"
                + " now."),
            input("b", "When should I deadlift?"));

        assertThat(code).isZero();
        String second =
                model.lastRequest().userPrompt();
        assertThat(second)
            .contains("I can't train Fridays now.")
            .contains("Noted, we will plan around"
                + " Fridays.")
            .contains("cannot train on Fridays any"
                + " more");
    }

    /**
     * A stub that fails the way ClaudeClient does
     * when the provider cannot be reached or
     * refuses the request.
     */
    private static final class UnreachableModel
            implements LLMClient {

        private final String error;
        private int calls;

        UnreachableModel(String error) {
            this.error = error;
        }

        @Override
        public String name() {
            return "unreachable";
        }

        @Override
        public LLMResponse complete(
                LLMRequest request) {
            calls++;
            throw new LLMException(
                "The model could not be reached: "
                + error);
        }

        @Override
        public TokenUsage totalUsage() {
            return TokenUsage.NONE;
        }
    }

    private EvalSession sessionOn(LLMClient stub) {
        session.close();
        session = new EvalSession(stub,
            dir.resolve("eval-stub.db"),
            LocalDate.now(),
            EvalMain.redactor("sk-test-secret"));
        return session;
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "401 invalid x-api-key sk-test-secret",
        "402 credit balance is too low",
        "java.net.SocketTimeoutException: timeout",
        "java.net.UnknownHostException:"
            + " api.anthropic.com"})
    @DisplayName("A model that cannot be reached"
            + " exits 1, redacted, nothing on"
            + " stdout")
    void unreachableModelStopsSession(
            String error) {
        UnreachableModel stub =
                new UnreachableModel(error);
        sessionOn(stub);

        int code = serve(input("7", "Hello?"));

        assertThat(code)
            .isEqualTo(EvalSession.EXIT_FAILED);
        assertThat(stub.calls).isEqualTo(1);
        assertThat(stdout.toString()).isEmpty();
        assertThat(stderr.toString(
                StandardCharsets.UTF_8))
            .contains("could not answer")
            .doesNotContain("sk-test-secret");
    }

    @Test
    @DisplayName("Earlier answers stay; the Input"
            + " whose call failed gets no line")
    void unreachableMidSessionWritesNothing()
            throws Exception {
        model.reply("{\"reply\":\"Squat is"
                + " moving well.\"}");
        // The script then runs out, which the
        // stub reports as a failed call.

        int code = serve(
            input("1", "How is my squat?"),
            input("2", "And my bench?"));

        assertThat(code)
            .isEqualTo(EvalSession.EXIT_FAILED);
        List<JsonNode> out = responses();
        assertThat(out).hasSize(1);
        assertThat(out.get(0).get("id").asText())
            .isEqualTo("1");
    }

    @Test
    @DisplayName("answer() throws when the model"
            + " cannot be reached")
    void answerThrowsWhenUnreachable() {
        sessionOn(new UnreachableModel(
                "connection refused"));

        assertThatThrownBy(() ->
                session.answer("Hello?"))
            .isInstanceOf(EvalSession
                .ModelUnavailableException.class)
            .hasMessageContaining(
                "connection refused")
            .hasCauseInstanceOf(
                LLMException.class);
    }

    @Test
    @DisplayName("A reply the agent rejects is"
            + " still an answer, exit 0")
    void rejectedReplyIsAnAnswer()
            throws Exception {
        model.alwaysReply("{\"reply\":\""
            + "x".repeat(ChatReply.MAX_REPLY + 1)
            + " sk-test-secret\"}");

        int code = serve(input("7", "Hello?"));

        assertThat(code).isZero();
        JsonNode out = responses().get(0);
        assertThat(out.get("id").asText())
            .isEqualTo("7");
        assertThat(out.get("output").asText())
            .contains("could not produce")
            .doesNotContain("sk-test-secret");
    }

    @Test
    @DisplayName("An unreadable reply is still an"
            + " answer, exit 0")
    void unreadableReplyIsAnAnswer()
            throws Exception {
        model.alwaysReply("this is not json");

        int code = serve(input("8", "Hello?"));

        assertThat(code).isZero();
        assertThat(responses().get(0)
                .get("output").asText())
            .contains("could not be read");
    }

    @Test
    @DisplayName("A line that is not JSON stops"
            + " the session with nothing on stdout")
    void rejectsInvalidJson() {
        int code = serve("this is not json");

        assertThat(code)
            .isEqualTo(EvalSession.EXIT_FAILED);
        assertThat(stdout.toString()).isEmpty();
        assertThat(stderr.toString(
                StandardCharsets.UTF_8))
            .contains("not valid JSON");
    }

    @Test
    @DisplayName("A line without an id or input"
            + " stops the session")
    void rejectsMissingFields() {
        int code = serve(
                "{\"input\":\"no id here\"}");

        assertThat(code)
            .isEqualTo(EvalSession.EXIT_FAILED);
        assertThat(stdout.toString()).isEmpty();
        assertThat(model.callCount()).isZero();
    }

    @Test
    @DisplayName("End of input with no lines is a"
            + " clean exit")
    void emptyInputIsClean() {
        int code = session.serve(
            new BufferedReader(new StringReader("")),
            new PrintWriter(stdout),
            new PrintStream(stderr));

        assertThat(code).isZero();
        assertThat(stdout.toString()).isEmpty();
    }
}
