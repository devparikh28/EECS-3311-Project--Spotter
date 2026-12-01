package ca.yorku.eecs3311.spotter.eval;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import ca.yorku.eecs3311.spotter.agent.Tool;
import ca.yorku.eecs3311.spotter.agent.ToolSchema;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;

/**
 * Records one execute_tool span around each run
 * of a lookup, with its arguments and result, as
 * the course kit's DemoCalculator does for its
 * custom tool.
 *
 * Name, schema and behaviour are the wrapped
 * tool's own; only the span is added. Text is
 * redacted before it reaches the span.
 */
final class TracedTool implements Tool {

    private static final ObjectMapper JSON =
            new ObjectMapper();

    private final Tool wrapped;
    private final Supplier<Tracer> tracer;
    private final UnaryOperator<String> redact;

    TracedTool(Tool wrapped,
               Supplier<Tracer> tracer,
               UnaryOperator<String> redact) {
        if (wrapped == null) {
            throw new IllegalArgumentException(
                "A tool to wrap is required");
        }
        this.wrapped = wrapped;
        this.tracer = tracer;
        this.redact = redact;
    }

    @Override
    public String name() {
        return wrapped.name();
    }

    @Override
    public ToolSchema schema() {
        return wrapped.schema();
    }

    @Override
    public String execute(
            Map<String, String> arguments) {
        Span span = tracer.get()
            .spanBuilder("execute_tool " + name())
            .setSpanKind(SpanKind.INTERNAL)
            .startSpan();
        span.setAttribute("gen_ai.operation.name",
            "execute_tool");
        span.setAttribute("gen_ai.tool.name",
            name());
        span.setAttribute("gen_ai.tool.type",
            "function");
        span.setAttribute(
            "gen_ai.tool.call.arguments",
            redact.apply(json(arguments)));
        try (Scope ignored = span.makeCurrent()) {
            String result =
                wrapped.execute(arguments);
            span.setAttribute(
                "gen_ai.tool.call.result",
                redact.apply(
                    result == null ? "" : result));
            span.setStatus(StatusCode.OK);
            return result;
        } catch (RuntimeException e) {
            span.setAttribute("error.type",
                e.getClass().getName());
            span.setStatus(StatusCode.ERROR);
            throw e;
        } finally {
            span.end();
        }
    }

    private static String json(
            Map<String, String> arguments) {
        try {
            return JSON.writeValueAsString(
                new TreeMap<>(arguments == null
                    ? Map.of()
                    : arguments));
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }
}
