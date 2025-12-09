package nl.stokpop.pmd.mcp;

import io.quarkiverse.mcp.server.Tool;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import net.sourceforge.pmd.lang.rule.Rule;
import net.sourceforge.pmd.lang.rule.RuleSet;
import net.sourceforge.pmd.lang.rule.RuleSetLoader;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.TreeMap;

/**
 * Temporary tools exposing PMD rule docs while Resource API details are clarified.
 * - list_pmd_rules: returns metadata and ids (pmd:java:RuleName)
 * - get_pmd_rule_html: returns HTML for a rule id
 */
@ApplicationScoped
public class PmdRulesTool {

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

    private final Map<String, Rule> rulesById = new TreeMap<>();
    private final Map<String, String> precomputedHtmlById = new TreeMap<>();

    @PostConstruct
    void init() {
        RuleSetLoader loader = new RuleSetLoader();
        for (String ref : JAVA_CATEGORIES) {
            try {
                RuleSet rs = loader.loadFromResource(ref);
                for (Rule r : rs.getRules()) {
                    rulesById.put(PmdRulesDocUtils.toResourceId(r), r);
                }
            } catch (RuntimeException ignored) { }
        }
        // Also load jPinpoint ruleset if present (downloaded at build time)
        try {
            RuleSet jp = loader.loadFromResource(JPINPOINT_RULESET_CLASSPATH);
            for (Rule r : jp.getRules()) {
                rulesById.put(PmdRulesDocUtils.toJpinpointResourceId(r), r);
            }
        } catch (RuntimeException ignored) { }
        // Load precomputed HTML if available (generated at build time)
        try (InputStream is = resourceStream("pmd/pmd-rules-html.properties")) {
            if (is != null) {
                Properties props = new Properties();
                props.load(is);
                for (String key : props.stringPropertyNames()) {
                    precomputedHtmlById.put(key, props.getProperty(key));
                }
            }
        } catch (IOException ignored) { }
    }

    private static InputStream resourceStream(String path) {
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        if (cl == null) cl = PmdRulesTool.class.getClassLoader();
        return cl.getResourceAsStream(path);
    }

    public record ListParams(String filter) {}

    @Tool(name = "list_pmd_rules", description = "List PMD Java rules (and jPinpoint when available) with metadata and resource ids. Id formats: pmd:java:<RuleName> and pmd:jpinpoint-java:<RuleName>.")
    public List<Map<String, Object>> listRules(ListParams params) {
        String filter = params != null ? params.filter() : null;
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<String, Rule> e : rulesById.entrySet()) {
            String id = e.getKey();
            Rule r = e.getValue();
            if (filter != null && !filter.isBlank()) {
                String f = filter.toLowerCase();
                if (!id.toLowerCase().contains(f) && !r.getName().toLowerCase().contains(f)) {
                    continue;
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", id);
            row.put("name", r.getName());
            row.put("since", Optional.ofNullable(r.getSince()).orElse(""));
            row.put("descriptionFirstLine", PmdRulesDocUtils.firstLine(markdownOrPlainText(r)));
            row.put("precomputed", precomputedHtmlById.containsKey(id));
            out.add(row);
        }
        return out;
    }

    public record RuleIdParams(String id) {}

    @Tool(name = "get_pmd_rule_html", description = "Get the HTML description for a rule id. Supports PMD (pmd:java:<RuleName>) and jPinpoint (pmd:jpinpoint-java:<RuleName>), e.g. pmd:jpinpoint-java:AvoidCalendar. Returns { mimeType, html }.")
    public String getRuleHtml(RuleIdParams params) {
        Objects.requireNonNull(params, "params must not be null");
        String id = params.id();
        if (id == null || id.isBlank()) {
            return errorJson("Missing required parameter: id (e.g. pmd:java:AvoidDuplicateLiterals)");
        }
        Rule rule = rulesById.get(id);
        if (rule == null) {
            return errorJson("Unknown PMD rule id: " + id);
        }
        String html = precomputedHtmlById.get(id);
        if (html == null || html.isBlank()) {
            html = renderHtml(rule);
        }
        // wrap in object so clients know it's HTML
        return "{\"mimeType\":\"text/html; charset=UTF-8\",\"html\":\"" + escapeJson(html) + "\"}";
    }

    private String markdownOrPlainText(Rule rule) {
        return PmdRulesDocUtils.loadSonarMarkdown(rule.getName()).orElseGet(() -> Optional.ofNullable(rule.getDescription()).orElse(""));
    }

    private String renderHtml(Rule rule) {
        return PmdRulesDocUtils.renderHtml(rule);
    }

    private static String firstLine(String s) {
        return PmdRulesDocUtils.firstLine(s);
    }

    private static String errorJson(String message) {
        return "{\"error\":\"" + escapeJson(message) + "\"}";
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
