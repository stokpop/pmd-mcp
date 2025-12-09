# pmd-mcp

This project uses Quarkus, the Supersonic Subatomic Java Framework.

If you want to learn more about Quarkus, please visit its website: <https://quarkus.io/>.

## Running the application in dev mode

You can run your application in dev mode that enables live coding using:

```shell script
./gradlew quarkusDev
```

> **_NOTE:_**  Quarkus now ships with a Dev UI, which is available in dev mode only at <http://localhost:8080/q/dev/>.

## Packaging and running the application

The application can be packaged using:

```shell script
./gradlew build
```

It produces the `quarkus-run.jar` file in the `build/quarkus-app/` directory.
Be aware that it’s not an _über-jar_ as the dependencies are copied into the `build/quarkus-app/lib/` directory.

The application is now runnable using `java -jar build/quarkus-app/quarkus-run.jar`.

If you want to build an _über-jar_, execute the following command:

```shell script
./gradlew build -Dquarkus.package.jar.type=uber-jar
```

The application, packaged as an _über-jar_, is now runnable using `java -jar build/*-runner.jar`.

## Creating a native executable

You can create a native executable using:

```shell script
./gradlew build -Dquarkus.native.enabled=true
```

Or, if you don't have GraalVM installed, you can run the native executable build in a container using:

```shell script
./gradlew build -Dquarkus.native.enabled=true -Dquarkus.native.container-build=true
```

You can then execute your native executable with: `./build/pmd-mcp-1.0-SNAPSHOT-runner`

If you want to learn more about building native executables, please consult <https://quarkus.io/guides/gradle-tooling>.

## MCP PMD Server

This project exposes an MCP (Model Context Protocol) server over stdio that provides a tool to run PMD on a Java codebase and return findings.

The tool runs PMD in‑process using PMD 7’s public CLI API (no external process). It invokes PMD the same way as the `pmd` command, and returns the renderer output (JSON by default). Only PMD 7 is supported; there is no fallback to PMD 6.

### Tool: run_pmd

- name: `run_pmd`
- description: Run PMD on a Java codebase and return the findings as JSON
- input params:
  - `basePath` (string, required): directory or file to analyze
  - `rulesets` (string, optional): comma-separated PMD rulesets. Default: `category/java/bestpractices.xml,category/java/errorprone.xml,category/java/performance.xml`
  - `format` (string, optional): Output format passed to PMD’s renderer (default `json`).
  - `useCliTraversal` (boolean, optional): If true and `basePath` is a directory, let PMD walk the directory itself using `-d <dir>`. Default is false, which enumerates `*.java` files and passes them via `-file-list` to avoid potential recursion/symlink issues.

IMPORTANT: Always provide `basePath` as a full absolute path. MCP servers may run with a different working directory than your project, and relative paths can resolve incorrectly.

Supported rulesets:

- Standard PMD 7 Java categories like `category/java/bestpractices.xml`, `category/java/errorprone.xml`, etc.
- jPinpoint Java ruleset is bundled at build time and can also be used: `pmd/jpinpoint/jpinpoint-java-rules.xml`.
  - Example: `rulesets="category/java/errorprone.xml,pmd/jpinpoint/jpinpoint-java-rules.xml"`.

Output:

- Raw PMD renderer output from PMD 7 (JSON if `format=json`).

If an error occurs, the tool returns a JSON object with an `error` field.

### Run in dev mode (stdio)

Start the MCP server over stdio in dev mode:

```bash
./gradlew quarkusDev
```

Your AI agent / MCP client should spawn the process and communicate via stdio. The server will advertise the `run_pmd` tool.

### Packaging and running

Build a runnable JAR:

```bash
./gradlew build
```

Run the server:

```bash
java -jar build/quarkus-app/quarkus-run.jar
```

### Example invocation (conceptual)

Using an MCP client, call the tool with params:

{
  "name": "run_pmd",
  "arguments": {
    "basePath": "/absolute/full/path/to/java/project",
    "rulesets": "category/java/bestpractices.xml,category/java/errorprone.xml,pmd/jpinpoint/jpinpoint-java-rules.xml",
    "format": "json",
    "useCliTraversal": true
  }
}

The result will be PMD 7’s renderer output.

### Notes

- PMD 7 CLI is executed in-process via the PMD library (no external binary required).
- Default rulesets target common Java issues; customize via the `rulesets` argument.
- Ensure the analyzed project sources are available and readable by the server process.
- When `useCliTraversal` is true, PMD will recurse directories itself (like the `pmd` CLI). On some file trees this can hit symlink loops or very deep trees; if you encounter a StackOverflowError, rerun with `useCliTraversal=false` (the default) so the tool enumerates files safely.

### Tool: list_pmd_rules

- name: `list_pmd_rules`
- description: List PMD rules that this server knows about (including jPinpoint rules when available) with basic metadata.
- input params:
  - `filter` (string, optional): filter string to narrow the list client-side (implementation-defined on the client; the server returns all). Pass an empty string to receive everything.

### Tool: get_pmd_rule_html

- name: `get_pmd_rule_html`
- description: Retrieve the HTML description for a PMD rule id. This works for both standard PMD rules and the bundled jPinpoint rules.
- input params:
  - `id` (string, required): PMD rule id in the form `pmd:java:<RuleName>` for PMD categories, or `pmd:jpinpoint-java:<RuleName>` for jPinpoint rules. Examples:
    - `pmd:java:GuardLogStatement` (PMD rule)
    - `pmd:jpinpoint-java:AvoidCalendar` (jPinpoint rule)

Returned value is the rule’s HTML description that you can render in your client.

### MCP agent prompt examples

Below are example prompts you can paste into your MCP client/agent to drive the tools effectively.

- Discover available Java and jPinpoint rules, then open docs:
  - Prompt: "List all PMD rules that mention logging or calendar, then fetch the HTML doc for the most relevant one."
  - Tool flow:
    1) `list_pmd_rules` with `filter="log"` or `filter="calendar"`
    2) Pick an id like `pmd:java:GuardLogStatement` or `pmd:jpinpoint-java:AvoidCalendar`
    3) `get_pmd_rule_html` with `id`

- Run PMD using standard and jPinpoint rulesets:
  - Prompt: "Analyze this project with PMD error-prone and jPinpoint rules, return JSON. Base path is /absolute/path/to/project."
  - Tool call:
    ```json
    {
      "name": "run_pmd",
      "arguments": {
        "basePath": "/absolute/path/to/project",
        "rulesets": "category/java/errorprone.xml,pmd/jpinpoint/jpinpoint-java-rules.xml",
        "format": "json"
      }
    }
    ```

- Get rule docs for display in UI:
  - Prompt: "Show the HTML description for `pmd:jpinpoint-java:AvoidCalendar`."
  - Tool call:
    ```json
    {
      "name": "get_pmd_rule_html",
      "arguments": { "id": "pmd:jpinpoint-java:AvoidCalendar" }
    }
    ```

- Explore and then run with a custom set:
  - Prompt: "Find concurrency-related rules, show the first three ids, and run PMD with those plus PMD error-prone. Project at /abs/path."
  - Suggested flow: `list_pmd_rules` with `filter="thread"` → choose ids → construct `rulesets` string → call `run_pmd`.
