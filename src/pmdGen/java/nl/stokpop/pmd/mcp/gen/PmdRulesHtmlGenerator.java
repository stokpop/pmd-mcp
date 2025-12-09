package nl.stokpop.pmd.mcp.gen;

import net.sourceforge.pmd.lang.rule.Rule;
import net.sourceforge.pmd.lang.rule.RuleSet;
import net.sourceforge.pmd.lang.rule.RuleSetLoader;
import org.sonar.plugins.pmd.rule.MarkdownToHtmlConverter;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Build-time generator that precomputes HTML snippets for PMD rules and writes
 * them to a properties file mapping { ruleId -> html }.
 */
public final class PmdRulesHtmlGenerator {

    private static final List<String> JAVA_CATEGORIES = List.of(
            "category/java/bestpractices.xml",
            "category/java/errorprone.xml",
            "category/java/performance.xml",
            "category/java/design.xml",
            "category/java/codestyle.xml",
            "category/java/documentation.xml",
            "category/java/multithreading.xml"
    );
    private static final String JPINPOINT_RULESET_CLASSPATH = "pmd/jpinpoint/jpinpoint-java-rules.xml";

    private PmdRulesHtmlGenerator() { }

    public static void main(String[] args) throws IOException {
        if (args.length < 1 || args[0] == null || args[0].isBlank()) {
            throw new IllegalArgumentException("Output file path is required as first argument");
        }
        String outputPath = args[0];

        RuleSetLoader loader = new RuleSetLoader();
        Map<String, String> htmlById = new TreeMap<>();
        for (String ref : JAVA_CATEGORIES) {
            try {
                RuleSet rs = loader.loadFromResource(ref);
                for (Rule r : rs.getRules()) {
                    String id = toResourceId(r);
                    String html = renderHtml(r);
                    htmlById.put(id, html);
                }
            } catch (RuntimeException ignored) { }
        }

        // Also include jPinpoint ruleset if present on the classpath (downloaded during build)
        try {
            RuleSet jp = loader.loadFromResource(JPINPOINT_RULESET_CLASSPATH);
            for (Rule r : jp.getRules()) {
                String id = toJpinpointResourceId(r);
                String html = renderHtml(r);
                htmlById.put(id, html);
            }
        } catch (RuntimeException ignored) { }

        Properties props = new Properties();
        for (Map.Entry<String, String> e : htmlById.entrySet()) {
            props.setProperty(e.getKey(), e.getValue());
        }

        File outFile = new File(outputPath);
        File parent = outFile.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Failed to create directories for " + parent);
        }
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(outFile), StandardCharsets.UTF_8)) {
            props.store(writer, "Precomputed PMD rule HTML (id -> html)");
        }
        System.out.println("[DEBUG_LOG] Generated PMD rule HTML: " + outFile.getAbsolutePath() + " (" + props.size() + " rules)");
    }

    // Local copies of utility logic to avoid dependency on main source set
    private static Optional<String> loadSonarMarkdown(String ruleName) {
        String resource = "org/sonar/l10n/pmd/rules/pmd/" + ruleName + ".md";
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        if (cl == null) cl = PmdRulesHtmlGenerator.class.getClassLoader();
        try (InputStream is = cl.getResourceAsStream(resource)) {
            if (is == null) return Optional.empty();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                return Optional.of(br.lines().collect(Collectors.joining("\n")));
            }
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private static String toResourceId(Rule rule) { return "pmd:java:" + rule.getName(); }
    private static String toJpinpointResourceId(Rule rule) { return "pmd:jpinpoint-java:" + rule.getName(); }

    private static String renderHtml(Rule rule) {
        String md = loadSonarMarkdown(rule.getName()).orElse(null);
        if (md != null && !md.isBlank()) {
            try { return MarkdownToHtmlConverter.convertToHtml(md); } catch (Throwable ignored) { }
        }
        String desc = Optional.ofNullable(rule.getDescription()).orElse("No description available.");
        if (!desc.contains("<") && desc.contains("\n")) {
            try { return MarkdownToHtmlConverter.convertToHtml(desc); } catch (Throwable ignored) { }
        }
        return desc;
    }
}
