package ca.yorku.eecs3311.spotter.agent;

import static org.assertj.core.api.Assertions
        .assertThat;
import static org.assertj.core.api.Assertions
        .assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests for the registry that decides which
 * tools an agent may use.
 *
 * The behaviour under test is how a bad request
 * is handled: the model is told what went wrong
 * as text and the task carries on.
 */
class ToolManagerTest {

    private ToolManager manager;

    @BeforeEach
    void setUp() {
        manager = new ToolManager();
    }

    @Test
    @DisplayName("A null tool cannot be registered")
    void rejectsNullTool() {
        assertThatThrownBy(
                () -> manager.register(null))
            .isInstanceOf(
                IllegalArgumentException.class)
            .hasMessageContaining("tool");
    }

    @Test
    @DisplayName("Registered tools are listed and"
            + " counted")
    void registersTools() {
        manager.register(echo("one"))
               .register(echo("two"));

        assertThat(manager.size()).isEqualTo(2);
        assertThat(manager.has("one")).isTrue();
        assertThat(manager.has("three"))
            .isFalse();
        assertThat(manager.schemas())
            .extracting(ToolSchema::name)
            .containsExactly("one", "two");
    }

    @Test
    @DisplayName("Registering the same name again"
            + " replaces the earlier tool")
    void duplicateNameReplaces() {
        manager.register(fixed("same", "first"));
        manager.register(fixed("same", "second"));

        assertThat(manager.size()).isEqualTo(1);
        assertThat(manager.execute(
                new ToolCall("1", "same",
                        Map.of())))
            .isEqualTo("second");
    }

    @Test
    @DisplayName("A requested tool runs with its"
            + " arguments")
    void executesTool() {
        manager.register(echo("echo"));

        String result = manager.execute(
            new ToolCall("1", "echo",
                    Map.of("text", "hello")));

        assertThat(result).isEqualTo("hello");
    }

    @Test
    @DisplayName("An unknown tool is reported with"
            + " the names that are available")
    void unknownToolListsAvailable() {
        manager.register(echo("echo"));

        String result = manager.execute(
            new ToolCall("1", "missing",
                    Map.of()));

        assertThat(result)
            .contains("no tool called")
            .contains("missing")
            .contains("echo");
    }

    @Test
    @DisplayName("A null call is answered, not"
            + " thrown")
    void nullCallIsAnswered() {
        assertThat(manager.execute(null))
            .isEqualTo("No tool was requested.");
    }

    @Test
    @DisplayName("A tool that throws becomes text"
            + " the model can read")
    void throwingToolBecomesText() {
        manager.register(new Tool() {
            public String name() {
                return "broken";
            }
            public ToolSchema schema() {
                return schemaFor("broken");
            }
            public String execute(
                    Map<String, String> a) {
                throw new IllegalStateException(
                        "database is locked");
            }
        });

        String result = manager.execute(
            new ToolCall("1", "broken",
                    Map.of()));

        assertThat(result)
            .contains("broken")
            .contains("failed")
            .contains("database is locked");
    }

    @Test
    @DisplayName("A blank or null result is"
            + " replaced with a clear message")
    void blankResultIsReplaced() {
        manager.register(fixed("blank", "   "));
        manager.register(fixed("nothing", null));

        assertThat(manager.execute(new ToolCall(
                "1", "blank", Map.of())))
            .isEqualTo(
                "The tool returned nothing.");
        assertThat(manager.execute(new ToolCall(
                "2", "nothing", Map.of())))
            .isEqualTo(
                "The tool returned nothing.");
    }

    @Test
    @DisplayName("The schema list cannot be used to"
            + " change the registry")
    void schemasAreACopy() {
        manager.register(echo("echo"));

        assertThatThrownBy(() -> manager.schemas()
                .add(schemaFor("extra")))
            .isInstanceOf(
                UnsupportedOperationException
                    .class);
        assertThat(manager.size()).isEqualTo(1);
    }

    private static ToolSchema schemaFor(
            String name) {
        return new ToolSchema(name,
                "A test tool", Map.of());
    }

    private static Tool echo(String name) {
        return new Tool() {
            public String name() {
                return name;
            }
            public ToolSchema schema() {
                return schemaFor(name);
            }
            public String execute(
                    Map<String, String> a) {
                return a.getOrDefault("text", "");
            }
        };
    }

    private static Tool fixed(String name,
            String result) {
        return new Tool() {
            public String name() {
                return name;
            }
            public ToolSchema schema() {
                return schemaFor(name);
            }
            public String execute(
                    Map<String, String> a) {
                return result;
            }
        };
    }
}
