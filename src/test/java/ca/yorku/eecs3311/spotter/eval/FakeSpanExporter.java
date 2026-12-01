package ca.yorku.eecs3311.spotter.eval;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import io.opentelemetry.sdk.common
        .CompletableResultCode;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export
        .SpanExporter;

/**
 * Keeps exported spans in memory, and can be told
 * to report every export as failed so the
 * telemetry_export_ok path can be tested without
 * a collector.
 */
final class FakeSpanExporter implements SpanExporter {

    private final List<SpanData> spans =
            new ArrayList<>();
    private final boolean fail;

    private FakeSpanExporter(boolean fail) {
        this.fail = fail;
    }

    static FakeSpanExporter accepting() {
        return new FakeSpanExporter(false);
    }

    static FakeSpanExporter failing() {
        return new FakeSpanExporter(true);
    }

    @Override
    public synchronized CompletableResultCode export(
            Collection<SpanData> batch) {
        spans.addAll(batch);
        return fail
            ? CompletableResultCode.ofFailure()
            : CompletableResultCode.ofSuccess();
    }

    @Override
    public CompletableResultCode flush() {
        return CompletableResultCode.ofSuccess();
    }

    @Override
    public CompletableResultCode shutdown() {
        return CompletableResultCode.ofSuccess();
    }

    synchronized List<SpanData> spans() {
        return List.copyOf(spans);
    }

    /** Spans whose name starts with the prefix. */
    List<SpanData> named(String prefix) {
        return spans().stream()
            .filter(s -> s.getName()
                .startsWith(prefix))
            .toList();
    }

    /** Every name and attribute value, as text. */
    String everything() {
        StringBuilder all = new StringBuilder();
        for (SpanData span : spans()) {
            all.append(span.getName()).append('\n')
               .append(span.getStatus()
                   .getDescription()).append('\n');
            span.getAttributes().forEach((k, v) ->
                all.append(k.getKey()).append('=')
                   .append(v).append('\n'));
            span.getEvents().forEach(e ->
                all.append(e.getName())
                   .append(e.getAttributes())
                   .append('\n'));
        }
        return all.toString();
    }
}
