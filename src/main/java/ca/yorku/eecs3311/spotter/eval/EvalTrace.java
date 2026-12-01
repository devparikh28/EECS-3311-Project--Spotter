package ca.yorku.eecs3311.spotter.eval;

import java.time.Duration;
import java.util.Collection;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.JsonNode;

import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.exporter.otlp.http.trace
        .OtlpHttpSpanExporter;
import io.opentelemetry.sdk.common
        .CompletableResultCode;
import io.opentelemetry.sdk.trace
        .SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export
        .SimpleSpanProcessor;
import io.opentelemetry.sdk.trace.export
        .SpanExporter;

/**
 * The Trace exporter for one Input.
 *
 * Built from that Input's own otlp settings and
 * closed once its answer is ready, so every Input
 * goes to the endpoint the runner named for it.
 * The provider is owned here and never registered
 * as the global one, so nothing outside the eval
 * session can export through it.
 *
 * Follows the KUMA course kit's EvalTrace. There
 * is no log bridge: Spotter's model spans are
 * written with their messages already attached,
 * so no OTel log events need to be projected.
 */
final class EvalTrace implements AutoCloseable {

    static final String ENDPOINT =
        "OTEL_EXPORTER_OTLP_TRACES_ENDPOINT";
    static final String PROTOCOL =
        "OTEL_EXPORTER_OTLP_TRACES_PROTOCOL";
    static final String HEADERS =
        "OTEL_EXPORTER_OTLP_TRACES_HEADERS";

    /** The instrumentation scope of every span. */
    static final String SCOPE =
        "ca.yorku.eecs3311.spotter.eval";

    /** Opens the trace for one Input. */
    @FunctionalInterface
    interface Factory {
        /**
         * @throws IllegalStateException when the
         *         settings are not usable
         */
        EvalTrace open(JsonNode otlpSettings);
    }

    private final CheckedExporter exporter;
    private final SdkTracerProvider provider;

    private EvalTrace(SpanExporter delegate) {
        this.exporter = new CheckedExporter(delegate);
        this.provider = SdkTracerProvider.builder()
            .addSpanProcessor(
                SimpleSpanProcessor.create(exporter))
            .build();
    }

    /** A trace exporting over OTLP/HTTP. */
    static EvalTrace fromSettings(JsonNode settings) {
        if (settings == null || !settings.isObject()) {
            throw new IllegalStateException(
                "The Input has no OTLP settings");
        }
        String endpoint =
            settings.path(ENDPOINT).asText("");
        String protocol =
            settings.path(PROTOCOL).asText("");
        String headers =
            settings.path(HEADERS).asText("");
        String prefix = "Authorization=";
        if (endpoint.isBlank()
                || !protocol.equals("http/protobuf")
                || !headers.startsWith(
                    prefix + "Bearer ")) {
            // The header holds a token, so it is
            // never repeated in the message.
            throw new IllegalStateException(
                "Expected the OTLP settings from"
                + " the course runner");
        }
        SpanExporter delegate =
            OtlpHttpSpanExporter.builder()
                .setEndpoint(endpoint)
                .addHeader("Authorization",
                    headers.substring(
                        prefix.length()))
                .setTimeout(Duration.ofSeconds(3))
                .build();
        return new EvalTrace(delegate);
    }

    /** A trace exporting to the given exporter. */
    static EvalTrace withExporter(
            SpanExporter exporter) {
        if (exporter == null) {
            throw new IllegalArgumentException(
                "An exporter is required");
        }
        return new EvalTrace(exporter);
    }

    Tracer tracer() {
        return provider.get(SCOPE);
    }

    /**
     * Flushes, then waits for every export.
     *
     * @throws IllegalStateException unless every
     *         span was exported and confirmed
     */
    void requireDelivered() {
        boolean flushed = provider.forceFlush()
            .join(4, TimeUnit.SECONDS).isSuccess();
        boolean delivered =
            !exporter.exports.isEmpty()
            && CompletableResultCode
                .ofAll(exporter.exports)
                .join(4, TimeUnit.SECONDS)
                .isSuccess();
        if (!flushed || !delivered) {
            throw new IllegalStateException(
                "Trace export failed");
        }
    }

    @Override
    public void close() {
        provider.close();
    }

    /** Keeps the outcome of every export. */
    private static final class CheckedExporter
            implements SpanExporter {

        private final SpanExporter delegate;
        private final Collection<
                CompletableResultCode> exports =
            new ConcurrentLinkedQueue<>();

        CheckedExporter(SpanExporter delegate) {
            this.delegate = delegate;
        }

        @Override
        public CompletableResultCode export(
                Collection<SpanData> spans) {
            CompletableResultCode result =
                delegate.export(spans);
            exports.add(result);
            return result;
        }

        @Override
        public CompletableResultCode flush() {
            return delegate.flush();
        }

        @Override
        public CompletableResultCode shutdown() {
            return delegate.shutdown();
        }
    }
}
