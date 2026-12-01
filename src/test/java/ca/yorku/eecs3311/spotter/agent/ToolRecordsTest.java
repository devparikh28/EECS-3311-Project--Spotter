package ca.yorku.eecs3311.spotter.agent;

import static org.assertj.core.api.Assertions
        .assertThat;
import static org.assertj.core.api.Assertions
        .assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests for the two small records that describe
 * a tool to the model and carry a request back.
 */
class ToolRecordsTest {

    @Test
    @DisplayName("A tool call needs a name")
    void callNeedsName() {
        assertThatThrownBy(() ->
                new ToolCall("1", null, Map.of()))
            .isInstanceOf(
                IllegalArgumentException.class);
        assertThatThrownBy(() ->
                new ToolCall("1", "  ", Map.of()))
            .isInstanceOf(
                IllegalArgumentException.class);
    }

    @Test
    @DisplayName("A missing id defaults to the tool"
            + " name and missing arguments to empty")
    void callDefaults() {
        ToolCall call =
            new ToolCall(null, "lookup", null);

        assertThat(call.id()).isEqualTo("lookup");
        assertThat(call.arguments()).isEmpty();
    }

    @Test
    @DisplayName("Call arguments are copied, so a"
            + " later change does not leak in")
    void callArgumentsAreCopied() {
        Map<String, String> args = new HashMap<>();
        args.put("lift", "squat");
        ToolCall call =
            new ToolCall("1", "load", args);

        args.put("lift", "bench");

        assertThat(call.arguments())
            .containsEntry("lift", "squat");
        assertThatThrownBy(() -> call.arguments()
                .put("x", "y"))
            .isInstanceOf(
                UnsupportedOperationException
                    .class);
    }

    @Test
    @DisplayName("A schema needs a name and a"
            + " description")
    void schemaNeedsNameAndDescription() {
        assertThatThrownBy(() -> new ToolSchema(
                "", "text", Map.of()))
            .isInstanceOf(
                IllegalArgumentException.class);
        assertThatThrownBy(() -> new ToolSchema(
                "name", null, Map.of()))
            .isInstanceOf(
                IllegalArgumentException.class)
            .hasMessageContaining("description");
        assertThatThrownBy(() -> new ToolSchema(
                "name", " ", Map.of()))
            .isInstanceOf(
                IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Null schema parameters become an"
            + " empty map")
    void schemaDefaultsParameters() {
        ToolSchema schema = new ToolSchema(
                "name", "does something", null);

        assertThat(schema.parameters()).isEmpty();
    }
}
