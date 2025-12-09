package nl.stokpop.pmd.mcp;

import net.sourceforge.pmd.lang.rule.Rule;
import org.sonar.plugins.pmd.rule.MarkdownToHtmlConverter;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Shared helper methods for rendering PMD rule documentation.
 */
final class PmdRulesDocUtils {

    private PmdRulesDocUtils() { }

    static String toResourceId(Rule rule) {
        return "pmd:java:" + rule.getName();
    }

    static String toJpinpointResourceId(Rule rule) {
        return "pmd:jpinpoint-java:" + rule.getName();
    }

    static String renderHtml(Rule rule) {
        String md = loadSonarMarkdown(rule.getName()).orElse(null);
        if (md != null && !md.isBlank()) {
            try {
                return MarkdownToHtmlConverter.convertToHtml(md);
            } catch (Throwable ignored) { }
        }
        String desc = Optional.ofNullable(rule.getDescription()).orElse("No description available.");
        if (!desc.contains("<") && desc.contains("\n")) {
            try {
                return MarkdownToHtmlConverter.convertToHtml(desc);
            } catch (Throwable ignored) { }
        }
        return desc;
    }

    static Optional<String> loadSonarMarkdown(String ruleName) {
        String resource = "org/sonar/l10n/pmd/rules/pmd/" + ruleName + ".md";
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        if (cl == null) cl = PmdRulesDocUtils.class.getClassLoader();
        try (InputStream is = cl.getResourceAsStream(resource)) {
            if (is == null) return Optional.empty();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                return Optional.of(br.lines().collect(Collectors.joining("\n")));
            }
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    static String firstLine(String s) {
        if (s == null || s.isBlank()) return "";
        int idx = s.indexOf('\n');
        return idx >= 0 ? s.substring(0, idx).trim() : s.trim();
    }
}
