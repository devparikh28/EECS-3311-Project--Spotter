package ca.yorku.eecs3311.spotter.eval;

import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ca.yorku.eecs3311.spotter.agent.LLMClient;
import ca.yorku.eecs3311.spotter.agent
        .LLMClientDecorator;
import ca.yorku.eecs3311.spotter.agent
        .LLMRequest;
import ca.yorku.eecs3311.spotter.agent
        .LLMResponse;
import ca.yorku.eecs3311.spotter.agent
        .ModelTier;
import ca.yorku.eecs3311.spotter.agent.ToolCall;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;

/**
 * Records one model span per call.
 *
 * Spotter reaches the model through LangChain4j
 * behind its own LLMClient, which no OTel library
 * instruments, so the span is written here around
 * the actual call, with the GenAI attributes KUMA
 * reads as model evidence.
 *
 * Every text attribute passes through the
 * session's redactor, so the API key cannot reach
 * a span even if a prompt or reply contained it.
 * An exception's message is never recorded.
 */
final class TracedModel extends LLMClientDecorator {

    private final ObjectMapper json =
            new ObjectMapper();
    private final Function<ModelTier, String>
            modelNames;
    private final UnaryOperator<String> redact;
    private final Supplier<Tracer> tracer;

    /**
     * @param wrapped     the actual client
     * @param modelNames  the provider's model name
     *                    for each tier
     * @param redact      scrubs secrets from text
     * @param tracer      the current Input's tracer
     */
    TracedModel(LLMClient wrapped,
                Function<ModelTier, String> modelNames,
                UnaryOperator<String> redact,
                Supplier<Tracer> tracer) {
        super(wrapped);
        this.modelNames = modelNames;
        this.redact = redact;
        this.tracer = tracer;
    }

    @Override
    public LLMResponse complete(LLMRequest request) {
        String model = redact.apply(
            modelNames.apply(request.tier()));
        Span span = tracer.get()
            .spanBuilder("chat " + model)
            .setSpanKind(SpanKind.CLIENT)
            .startSpan();
        span.setAttribute("gen_ai.operation.name",
            "chat");
        span.setAttribute("gen_ai.request.model",
            model);
        span.setAttribute(
            "gen_ai.request.max_tokens",
            request.maxTokens());
        span.setAttribute("gen_ai.input.messages",
            redact.apply(inputMessages(request)));
        try (Scope ignored = span.makeCurrent()) {
            LLMResponse response =
                wrapped().complete(request);
            span.setAttribute(
                "gen_ai.output.messages",
                redact.apply(
                    outputMessages(response)));
            span.setAttribute(
                "gen_ai.usage.input_tokens",
                response.usage().inputTokens());
            span.setAttribute(
                "gen_ai.usage.output_tokens",
                response.usage().outputTokens());
            span.setStatus(StatusCode.OK);
            return response;
        } catch (RuntimeException e) {
            span.setAttribute("error.type",
                e.getClass().getName());
            span.setStatus(StatusCode.ERROR);
            throw e;
        } finally {
            span.end();
        }
    }

    /** The system and user messages as sent. */
    String inputMessages(LLMRequest request) {
        ArrayNode messages = json.createArrayNode();
        if (!request.systemPrompt().isBlank()) {
            messages.addObject()
                .put("role", "system")
                .put("content",
                    request.systemPrompt());
        }
        messages.addObject()
            .put("role", "user")
            .put("content", request.userPrompt());
        return write(messages);
    }

    /** The reply, with any tools it asked for. */
    String outputMessages(LLMResponse response) {
        ArrayNode messages = json.createArrayNode();
        ObjectNode message = messages.addObject()
            .put("role", "assistant");
        if (!response.text().isBlank()
                || !response.wantsTools()) {
            message.put("content", response.text());
        }
        if (response.wantsTools()) {
            ArrayNode calls =
                message.putArray("tool_calls");
            for (ToolCall call
                    : response.toolCalls()) {
                ObjectNode entry = calls.addObject()
                    .put("id", call.id())
                    .put("type", "function");
                entry.putObject("function")
                    .put("name", call.toolName())
                    .put("arguments", write(
                        json.valueToTree(
                            new java.util.TreeMap<>(
                                call.arguments()))));
            }
        }
        return write(messages);
    }

    private String write(Object node) {
        try {
            return json.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            return "[]";
        }
    }
}
