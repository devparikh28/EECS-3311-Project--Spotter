package ca.yorku.eecs3311.spotter.eval;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ca.yorku.eecs3311.spotter.agent
        .AgentResult;
import ca.yorku.eecs3311.spotter.agent
        .ConversationHistory;
import ca.yorku.eecs3311.spotter.agent.LLMClient;
import ca.yorku.eecs3311.spotter.agent
        .LLMClientDecorator;
import ca.yorku.eecs3311.spotter.agent
        .LLMException;
import ca.yorku.eecs3311.spotter.agent
        .LLMRequest;
import ca.yorku.eecs3311.spotter.agent
        .LLMResponse;
import ca.yorku.eecs3311.spotter.agent
        .MemoryManager;
import ca.yorku.eecs3311.spotter.agent
        .ModelTier;
import ca.yorku.eecs3311.spotter.agent
        .PromptBuilder;
import ca.yorku.eecs3311.spotter.agent
        .ResponseParser;
import ca.yorku.eecs3311.spotter.agent.agents
        .ChatAgent;
import ca.yorku.eecs3311.spotter.application
        .CoachController;
import ca.yorku.eecs3311.spotter.domain
        .ChatReply;
import ca.yorku.eecs3311.spotter
        .infrastructure.persistence.Database;
import ca.yorku.eecs3311.spotter
        .infrastructure.persistence
        .SqliteMemoryRepository;

import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;

/**
 * One coach conversation for one KUMA Case.
 *
 * Everything that must outlive a single Input is
 * built here, once: the database, the controller,
 * the memory and the conversation. Each Input then
 * runs F11 the way the Coach screen does, so the
 * evaluator talks to the same agent a lifter does.
 *
 * serve() speaks the runner's protocol: one JSON
 * object per line in, one per line out with the
 * same id. Nothing else is ever written to out.
 *
 * Each Input gets its own EvalTrace from its otlp
 * settings. The model and the four lookups are
 * wrapped so every call and every tool run is a
 * span under that Input's invoke_agent span, and
 * telemetry_export_ok is true only when the
 * export was confirmed.
 */
public final class EvalSession
        implements AutoCloseable {

    /** A protocol or execution failure. */
    public static final int EXIT_FAILED = 1;

    private final ObjectMapper json =
            new ObjectMapper();
    private final CallWatch model;
    private final Path databaseFile;
    private final CoachController controller;
    private final MemoryManager memory;
    private final ConversationHistory history =
            new ConversationHistory();
    private final PromptBuilder prompts =
            new PromptBuilder();
    private final UnaryOperator<String> redact;
    private final EvalTrace.Factory traces;

    /** Where spans go; a no-op between Inputs. */
    private Tracer tracer = NO_TRACE;

    private static final Tracer NO_TRACE =
        OpenTelemetry.noop()
            .getTracer(EvalTrace.SCOPE);

    /**
     * Opens a session on a database file that is
     * deleted again on close.
     *
     * @param model   the client every Input uses
     * @param file    a new, empty database file
     * @param today   the day the sample ends on
     * @param redact  scrubs secrets from any text
     *                written to stderr
     */
    public EvalSession(LLMClient model, Path file,
            LocalDate today,
            UnaryOperator<String> redact) {
        this(model, file, today, redact,
            null, EvalTrace::fromSettings);
    }

    /**
     * As above, naming the provider's model for
     * each tier in the model spans (the client's
     * name when null) and choosing how each
     * Input's trace is opened.
     */
    EvalSession(LLMClient model, Path file,
            LocalDate today,
            UnaryOperator<String> redact,
            Function<ModelTier, String> modelNames,
            EvalTrace.Factory traces) {
        if (model == null || file == null) {
            throw new IllegalArgumentException(
                "A model and a database file are"
                + " required");
        }
        this.redact = redact == null
                ? UnaryOperator.identity()
                : redact;
        this.traces = traces == null
                ? EvalTrace::fromSettings
                : traces;
        this.model = new CallWatch(new TracedModel(
            model,
            modelNames == null
                ? tier -> model.name()
                : modelNames,
            this.redact, () -> this.tracer));
        this.databaseFile = file;
        Database database =
                Database.atPath(file);
        this.controller =
                new CoachController(database);
        this.memory = new MemoryManager(
                new SqliteMemoryRepository(
                        database));
        EvalSeed.seed(controller, today);
    }

    /** A session on a fresh temporary file. */
    public static EvalSession open(
            LLMClient model,
            UnaryOperator<String> redact)
            throws IOException {
        return open(model, redact, null,
            EvalTrace::fromSettings);
    }

    /** As above, with model names and traces. */
    static EvalSession open(
            LLMClient model,
            UnaryOperator<String> redact,
            Function<ModelTier, String> modelNames,
            EvalTrace.Factory traces)
            throws IOException {
        Path file = Files.createTempFile(
                "spotter-eval-", ".db");
        return new EvalSession(model, file,
                LocalDate.now(), redact,
                modelNames, traces);
    }

    /**
     * Answers one question, keeping the
     * conversation and memory for the next.
     *
     * Two kinds of failure are told apart. When
     * the model answered but the reply was
     * rejected or could not be used, that is
     * still an answer: the lifter would see the
     * same message on the Coach screen, so the
     * evaluator sees it too. When the model could
     * not be reached or refused the request (an
     * authentication, billing, timeout or network
     * error), there is no answer to give, so this
     * throws instead.
     *
     * @throws ModelUnavailableException when a
     *         call to the model itself failed
     */
    public String answer(String question) {
        Span invocation = tracer
            .spanBuilder("invoke_agent chat")
            .startSpan();
        invocation.setAttribute(
            "gen_ai.operation.name",
            "invoke_agent");
        invocation.setAttribute(
            "gen_ai.agent.name", "chat");
        try (Scope ignored =
                invocation.makeCurrent()) {
            String answer = answerUntraced(question);
            invocation.setStatus(StatusCode.OK);
            return answer;
        } catch (RuntimeException e) {
            invocation.setAttribute("error.type",
                e.getClass().getName());
            invocation.setStatus(StatusCode.ERROR);
            throw e;
        } finally {
            invocation.end();
        }
    }

    private String answerUntraced(String question) {
        history.said(question);
        model.reset();

        ChatAgent agent = new ChatAgent(
            model, prompts, question, history,
            memory,
            controller.profiles().current()
                .orElse(null),
            controller.blocks().active()
                .orElse(null),
            controller.workouts().findAll(),
            controller.recovery().findSince(
                LocalDate.now().minusWeeks(4)),
            controller.foods(),
            new ResponseParser(
                controller.catalog(),
                controller.foods()),
            tool -> new TracedTool(tool,
                () -> this.tracer, redact));

        AgentResult<ChatReply> result =
                agent.run();
        if (!result.succeeded()) {
            LLMException cause = model.failure();
            if (cause != null) {
                throw new ModelUnavailableException(
                    cause);
            }
            return result.failureReason()
                .orElse("I could not answer that.");
        }
        ChatReply reply =
                result.value().orElseThrow();
        history.replied(reply.reply());
        agent.remember(reply);
        return reply.reply();
    }

    /**
     * Reads Inputs until end of input.
     *
     * @return 0 at a clean end of input, otherwise
     *         EXIT_FAILED with the reason on err
     */
    public int serve(BufferedReader in,
                     PrintWriter out,
                     PrintStream err) {
        try {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                JsonNode request = json.readTree(line);
                String id = text(request, "id");
                String input = text(request, "input");
                if (id == null || input == null
                        || input.isBlank()) {
                    err.println("Each Input needs an id"
                        + " and a non-empty input.");
                    return EXIT_FAILED;
                }

                String output;
                boolean exported = false;
                try (EvalTrace trace = openTrace(
                        request.get("otlp"), err)) {
                    tracer = trace == null
                        ? NO_TRACE : trace.tracer();
                    try {
                        // Scrubbed too: a failure
                        // reason can carry text from
                        // the model's error.
                        output = redact.apply(
                            answer(input));
                    } finally {
                        tracer = NO_TRACE;
                    }
                    if (trace != null) {
                        try {
                            trace.requireDelivered();
                            exported = true;
                        } catch (RuntimeException e) {
                            err.println("Trace export"
                                + " incomplete;"
                                + " returning the"
                                + " actual answer.");
                        }
                    }
                }

                ObjectNode response =
                        json.createObjectNode();
                response.put("id", id);
                response.put("output", output);
                response.put("telemetry_export_ok",
                        exported);
                out.println(
                    json.writeValueAsString(response));
                out.flush();
                if (out.checkError()) {
                    err.println("The response pipe"
                        + " closed.");
                    return EXIT_FAILED;
                }
            }
            return 0;
        } catch (ModelUnavailableException e) {
            err.println("The model could not"
                + " answer: " + redact.apply(
                    e.getMessage()));
            return EXIT_FAILED;
        } catch (JsonProcessingException e) {
            err.println("An Input line was not valid"
                + " JSON.");
            return EXIT_FAILED;
        } catch (IOException | RuntimeException e) {
            err.println("Evaluation failed: "
                + redact.apply(
                    e.getClass().getSimpleName()
                    + ": " + e.getMessage()));
            return EXIT_FAILED;
        }
    }

    /**
     * The trace for one Input, or null when its
     * settings cannot be used. The answer is still
     * given; it is reported as not exported.
     */
    private EvalTrace openTrace(JsonNode settings,
                                PrintStream err) {
        try {
            return traces.open(settings);
        } catch (RuntimeException e) {
            err.println("No Trace for this Input: "
                + redact.apply(e.getMessage()));
            return null;
        }
    }

    /** A field as text, or null when absent. */
    private static String text(JsonNode node,
                               String field) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode value = node.get(field);
        if (value == null || value.isNull()
                || value.isContainerNode()) {
            return null;
        }
        return value.asText();
    }

    /**
     * The model could not be reached or refused
     * the request, so there is no answer for the
     * Input. Not the same as a reply that was
     * rejected, which is still an answer.
     */
    public static final class
            ModelUnavailableException
            extends RuntimeException {

        private static final long
                serialVersionUID = 1L;

        ModelUnavailableException(
                LLMException cause) {
            super(cause.getMessage(), cause);
        }
    }

    /**
     * Remembers the last call that failed, so
     * answer() can tell a model that never
     * answered from one whose reply was rejected.
     * The agent turns both into a failed result;
     * only the client sees which it was.
     */
    private static final class CallWatch
            extends LLMClientDecorator {

        private LLMException failure;

        CallWatch(LLMClient wrapped) {
            super(wrapped);
        }

        void reset() {
            failure = null;
        }

        LLMException failure() {
            return failure;
        }

        @Override
        public LLMResponse complete(
                LLMRequest request) {
            try {
                return wrapped().complete(request);
            } catch (LLMException e) {
                failure = e;
                throw e;
            }
        }
    }

    /** The controller, for tests to inspect. */
    CoachController controller() {
        return controller;
    }

    /** Closes the database and deletes its file. */
    @Override
    public void close() {
        try {
            controller.close();
        } finally {
            try {
                Files.deleteIfExists(databaseFile);
            } catch (IOException ignored) {
                // A leftover temp file is harmless.
            }
        }
    }
}
