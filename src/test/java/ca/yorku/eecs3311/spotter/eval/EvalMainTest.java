package ca.yorku.eecs3311.spotter.eval;

import static org.assertj.core.api.Assertions
        .assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ca.yorku.eecs3311.spotter.agent
        .ScriptedLLMClient;
import ca.yorku.eecs3311.spotter
        .infrastructure.config.SpotterConfig;

/**
 * The entry point's checks before any Input is
 * read: the flag, the key, and that the key is
 * never written anywhere.
 */
class EvalMainTest {

    private static final String KEY =
            "sk-ant-test-0123456789";

    @TempDir
    Path dir;

    private final ByteArrayOutputStream out =
            new ByteArrayOutputStream();
    private final ByteArrayOutputStream err =
            new ByteArrayOutputStream();

    /**
     * A config from a file. The file wins over the
     * real environment, so a developer's own key
     * cannot leak into these tests.
     */
    private SpotterConfig configWithKey(String key)
            throws Exception {
        Path env = dir.resolve(".env");
        Files.writeString(env,
            SpotterConfig.KEY_API + "=" + key + "\n");
        return SpotterConfig.load(env);
    }

    private int run(String[] args,
                    SpotterConfig config,
                    ScriptedLLMClient model,
                    String stdin) {
        return EvalMain.run(args, config,
            ignored -> model,
            new ByteArrayInputStream(stdin.getBytes(
                StandardCharsets.UTF_8)),
            out,
            new PrintStream(err, true,
                StandardCharsets.UTF_8));
    }

    private String text(ByteArrayOutputStream s) {
        return s.toString(StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("Anything but the flag is a"
            + " usage error")
    void requiresTheFlag() throws Exception {
        int code = run(new String[] {"--other"},
            configWithKey(KEY),
            new ScriptedLLMClient(), "");

        assertThat(code)
            .isEqualTo(EvalMain.EXIT_USAGE);
        assertThat(text(out)).isEmpty();
    }

    @Test
    @DisplayName("No key exits nonzero with a"
            + " clear message on stderr")
    void requiresAKey() throws Exception {
        int code = run(
            new String[] {EvalMain.FLAG},
            configWithKey(
                "YOUR_LOCAL_API_KEY_HERE"),
            new ScriptedLLMClient(),
            "{\"id\":\"1\",\"input\":\"hi\"}\n");

        assertThat(code)
            .isEqualTo(EvalMain.EXIT_NO_KEY);
        assertThat(text(out)).isEmpty();
        assertThat(text(err))
            .contains(SpotterConfig.KEY_API);
    }

    @Test
    @DisplayName("A full run answers on stdout and"
            + " never prints the key")
    void runsAndNeverPrintsTheKey()
            throws Exception {
        ScriptedLLMClient model =
            new ScriptedLLMClient()
                .reply("{\"reply\":\"Sleep was"
                    + " short on one night.\"}");

        int code = run(
            new String[] {EvalMain.FLAG},
            configWithKey(KEY), model,
            "{\"id\":\"1\",\"input\":\"How did I"
                + " recover?\",\"otlp\":{}}\n");

        assertThat(code).isZero();
        String[] lines = text(out).strip()
                .split("\n");
        assertThat(lines).hasSize(1);
        JsonNode reply =
            new ObjectMapper().readTree(lines[0]);
        assertThat(reply.get("id").asText())
            .isEqualTo("1");
        assertThat(reply.get("output").asText())
            .isEqualTo(
                "Sleep was short on one night.");
        assertThat(text(out) + text(err))
            .doesNotContain(KEY);
    }

    @Test
    @DisplayName("The redactor scrubs the key from"
            + " any text")
    void redacts() {
        assertThat(EvalMain.redactor(KEY)
                .apply("bad key " + KEY + "!"))
            .isEqualTo("bad key [redacted]!");
    }
}
