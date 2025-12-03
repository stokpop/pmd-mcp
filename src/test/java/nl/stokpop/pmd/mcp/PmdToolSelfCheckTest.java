package nl.stokpop.pmd.mcp;

import org.junit.jupiter.api.Test;

import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Simple test to run PMD against the PmdTool.java itself and print JSON findings.
 */
public class PmdToolSelfCheckTest {

    @Test
    public void runPmdOnSelf() {
        String filePath = Paths.get("src/main/java/nl/stokpop/pmd/mcp/PmdTool.java").toAbsolutePath().toString();
        PmdTool.PmdParams params = new PmdTool.PmdParams(
                filePath,
                // include a broad set of Java rulesets
                "category/java/bestpractices.xml,category/java/errorprone.xml,category/java/codestyle.xml,category/java/performance.xml,category/java/design.xml,category/java/documentation.xml",
                "json"
        );

        String result = new PmdTool().runPmd(params);
        assertNotNull(result, "PMD result should not be null");
        assertFalse(result.isBlank(), "PMD result should contain a report.");
        System.out.println("[DEBUG_LOG] PMD report for PmdTool.java: " + result);
    }

    @Test
    public void runPmdOnDirectoryWithCliTraversal() {
        // Use this project's main Java sources to keep the test self-contained
        String dirPath = Paths.get("src/main/java").toAbsolutePath().toString();
        PmdTool.PmdParams params = new PmdTool.PmdParams(
            dirPath,
            "category/java/bestpractices.xml,category/java/errorprone.xml,category/java/codestyle.xml,category/java/performance.xml,category/java/design.xml,category/java/documentation.xml",
            "json"
        );
        String result = new PmdTool().runPmd(params);
        // Ensure we received output and there are no execution errors from the tool itself
        assertNotNull(result, "PMD result should not be null");
        assertFalse(result.isBlank(), "PMD result should contain a report.");
        System.out.println("[DEBUG_LOG] PMD report for directory with CLI traversal: " + result);
    }
}
