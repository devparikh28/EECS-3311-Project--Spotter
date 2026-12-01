package ca.yorku.eecs3311.spotter.eval;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.function.UnaryOperator;

import ca.yorku.eecs3311.spotter.agent
        .ClaudeClient;
import ca.yorku.eecs3311.spotter.agent.LLMClient;
import ca.yorku.eecs3311.spotter.agent.ModelTier;
import ca.yorku.eecs3311.spotter
        .infrastructure.config.SpotterConfig;

/**
 * The KUMA evaluation entry point:
 *
 *   java -jar spotter.jar --eval-session
 *
 * One process is one Case. The session is built
 * once, then every line on stdin is one Input and
 * every line on stdout is its answer. stdout
 * carries JSON and nothing else; diagnostics go
 * to stderr, and the API key is never written to
 * either.
 *
 * Configuration comes from the environment only.
 * A .env file in the working directory is
 * ignored, so the container cannot pick up a key
 * that was not passed to it.
 */
public final class EvalMain {

    public static final String FLAG =
            "--eval-session";

    /** The command line was not just the flag. */
    public static final int EXIT_USAGE = 2;

    /** No usable LLM_API_KEY. */
    public static final int EXIT_NO_KEY = 3;

    /** Builds the model client from the config. */
    @FunctionalInterface
    interface ModelFactory {
        LLMClient create(SpotterConfig config);
    }

    private EvalMain() {
    }

    public static void main(String[] args) {
        // Hold the real stdout for JSON, and send
        // anything else that prints to stderr, so a
        // stray library message cannot corrupt the
        // protocol.
        OutputStream stdout = new FileOutputStream(
                FileDescriptor.out);
        System.setOut(System.err);

        int code = run(args,
            SpotterConfig.load(null),
            ClaudeClient::new,
            System.in, stdout, System.err);
        System.exit(code);
    }

    /**
     * Runs one session and returns its exit code.
     * Tests call this rather than main.
     */
    static int run(String[] args,
                   SpotterConfig config,
                   ModelFactory models,
                   InputStream in,
                   OutputStream out,
                   PrintStream err) {
        return run(args, config, models,
            EvalTrace::fromSettings, in, out, err);
    }

    /** As above, choosing how traces are opened. */
    static int run(String[] args,
                   SpotterConfig config,
                   ModelFactory models,
                   EvalTrace.Factory traces,
                   InputStream in,
                   OutputStream out,
                   PrintStream err) {
        if (args == null || args.length != 1
                || !FLAG.equals(args[0])) {
            err.println("Usage: java -jar"
                + " spotter.jar " + FLAG);
            return EXIT_USAGE;
        }
        if (config == null || !config.hasApiKey()) {
            err.println("No model API key. Set the "
                + SpotterConfig.KEY_API
                + " environment variable (for"
                + " Docker, pass it with -e "
                + SpotterConfig.KEY_API + ").");
            return EXIT_NO_KEY;
        }

        UnaryOperator<String> redact =
                redactor(config.requireApiKey());
        try (EvalSession session = EvalSession.open(
                models.create(config), redact,
                tier -> tier == ModelTier.REASONING
                    ? config.reasoningModel()
                    : config.model(),
                traces)) {
            BufferedReader reader =
                new BufferedReader(
                    new InputStreamReader(in,
                        StandardCharsets.UTF_8));
            PrintWriter writer = new PrintWriter(
                    out, false,
                    StandardCharsets.UTF_8);
            return session.serve(reader, writer, err);
        } catch (Exception e) {
            err.println("Could not start the"
                + " evaluation session: "
                + redact.apply(
                    e.getClass().getSimpleName()
                    + ": " + e.getMessage()));
            return EvalSession.EXIT_FAILED;
        }
    }

    /** Replaces the key wherever it appears. */
    static UnaryOperator<String> redactor(
            String secret) {
        return text -> {
            if (text == null || secret == null
                    || secret.isEmpty()) {
                return text;
            }
            return text.replace(secret,
                    "[redacted]");
        };
    }
}
