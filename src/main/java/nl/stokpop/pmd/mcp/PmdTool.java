package nl.stokpop.pmd.mcp;

import io.quarkiverse.mcp.server.Tool;
import jakarta.enterprise.context.ApplicationScoped;
import net.sourceforge.pmd.cli.PmdCli;
import org.slf4j.bridge.SLF4JBridgeHandler;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.LogManager;
import java.util.logging.Logger;

/**
 * MCP Tool that runs PMD on a given Java codebase and returns findings as JSON text.
 *
 * This tool uses PMD's CLI entry point via the PMD library (no external process),
 * and collects the renderer output (JSON by default) to return to the AI agent.
 */
@ApplicationScoped
public class PmdTool {

    /** Input parameters for the PMD tool. */
    public record PmdParams(
            String basePath,
            String rulesets,
            String format
    ) {
    }

    /**
     * Run PMD on the provided basePath using the specified rulesets.
     *
     * @param params basePath: directory or file path to analyze
     *               rulesets: PMD rulesets (comma-separated). If null or empty, defaults to "category/java/bestpractices.xml,category/java/errorprone.xml,category/java/performance.xml"
     *               format: output format, defaults to "json"
     *
     * NOTE: Provide basePath as a full absolute path. Relative paths may not resolve correctly when the MCP server runs in a different working directory.
     * @return JSON string with PMD findings (the PMD JSON report). If no issues found, returns an empty "[]" list in the JSON report field.
     */
    @Tool(name = "run_pmd", description = "Run PMD 7 on a Java codebase and return the renderer output (default: JSON). Provide basePath as a full absolute path. Rulesets: standard PMD categories (e.g. category/java/errorprone.xml) and the bundled jPinpoint ruleset via 'pmd/jpinpoint/jpinpoint-java-rules.xml'. Example rulesets: 'category/java/errorprone.xml,pmd/jpinpoint/jpinpoint-java-rules.xml'. Default rulesets when omitted: category/java/bestpractices.xml,category/java/errorprone.xml,category/java/performance.xml.")
    public String runPmd(PmdParams params) {
        Objects.requireNonNull(params, "params must not be null");

        String basePath = params.basePath();
        if (basePath == null || basePath.isBlank()) {
            return errorJson("Missing required parameter: basePath (provide a full absolute path)");
        }

        Path targetPath = Paths.get(basePath);
        if (!Files.exists(targetPath)) {
            return errorJson("Path does not exist: " + basePath);
        }

        String rulesets = (params.rulesets() == null || params.rulesets().isBlank())
                ? "category/java/bestpractices.xml,category/java/errorprone.xml,category/java/performance.xml"
                : params.rulesets();

        String format = (params.format() == null || params.format().isBlank()) ? "json" : params.format();

        Path tmpReportFile = null;
        Path tmpListFile = null;
        try {
            tmpReportFile = Files.createTempFile("pmd-report-", "." + format);

            String[] cliArgs;
            if (Files.isDirectory(targetPath)) {
                // Build a file-list to avoid PMD recursive traversal pitfalls (eg. symlink loops)
                tmpListFile = Files.createTempFile("pmd-files-", ".list");
                String fileList = Files.walk(targetPath)
                        .filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".java"))
                        .map(p -> p.toAbsolutePath().toString())
                        .reduce(new StringBuilder(), (sb, s) -> sb.append(s).append(System.lineSeparator()), StringBuilder::append)
                        .toString();
                if (fileList.isBlank()) {
                    return errorJson("No Java source files found under directory: " + targetPath.toAbsolutePath());
                }
                Files.writeString(tmpListFile, fileList, StandardCharsets.UTF_8);

                cliArgs = new String[]{
                        "--file-list", tmpListFile.toAbsolutePath().toString(),
                        "-R", rulesets,
                        "--format", format,
                        "-r", tmpReportFile.toAbsolutePath().toString(),
                        "--no-cache"
                };
            } else {
                // Single file input
                cliArgs = new String[]{
                        "-d", targetPath.toAbsolutePath().toString(),
                        "-R", rulesets,
                        "--format", format,
                        "-r", tmpReportFile.toAbsolutePath().toString(),
                        "--no-cache"
                };
            }

            int exit = invokePmdCli(cliArgs);
            String reply = Files.readString(tmpReportFile, StandardCharsets.UTF_8);
            return reply;
        } catch (Throwable t) {
            // If a report was already written, prefer returning it instead of an error wrapper
            try {
                if (tmpReportFile != null && Files.exists(tmpReportFile)) {
                    return Files.readString(tmpReportFile, StandardCharsets.UTF_8);
                }
            } catch (IOException ignore) { /* fallthrough to error */ }
            return errorJson("PMD execution error: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        } finally {
            if (tmpReportFile != null) {
                try { Files.deleteIfExists(tmpReportFile); } catch (IOException ignored) {}
            }
            if (tmpListFile != null) {
                try { Files.deleteIfExists(tmpListFile); } catch (IOException ignored) {}
            }
        }
    }

    private static String errorJson(String message) {
        return "{\"error\":\"" + escapeJson(message) + "\"}";
    }

    // Reflection helpers removed as we now use direct CLI API

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * Invokes PMD 7's CLI entry point through the library. This avoids spawning an external process.
     * Only PMD 7 is supported.
     */
    private static int invokePmdCli(String[] args) {
        String[] withCmd = prependCommand("check", args);
        try {
            // Workaround: prevent JUL->SLF4J bridge from causing recursive logging with JBoss LogManager
            try { SLF4JBridgeHandler.removeHandlersForRootLogger(); } catch (Throwable ignored) { }
            try { SLF4JBridgeHandler.uninstall(); } catch (Throwable ignored) { }
            // Additionally, reset JUL and silence root logger to avoid any propagation back into SLF4J during PMD init
            try {
                LogManager.getLogManager().reset();
                Logger root = Logger.getLogger("");
                if (root != null) {
                    root.setLevel(Level.OFF);
                }
            } catch (Throwable ignored) { }
            Method mainWithoutExit = PmdCli.class.getDeclaredMethod("mainWithoutExit", String[].class);
            mainWithoutExit.setAccessible(true);
            return (int) mainWithoutExit.invoke(null, new Object[]{withCmd});
        } catch (ReflectiveOperationException e) {
            // Avoid printing stacktraces directly to keep logs clean during tests and runtime.
            // The caller will handle and report errors in a controlled way.
            throw new RuntimeException("Failed to invoke PMD CLI", e);
        }
    }

    private static String[] prependCommand(String cmd, String[] args) {
        String[] out = new String[args.length + 1];
        out[0] = cmd;
        System.arraycopy(args, 0, out, 1, args.length);
        return out;
    }
}
