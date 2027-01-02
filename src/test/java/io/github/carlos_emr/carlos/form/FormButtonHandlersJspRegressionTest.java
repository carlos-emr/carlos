/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Button handlers of the consultant letter and counseling forms.
 *
 * <p>The #1806 merge repeated lines in these handlers. In {@code formConsultant.jsp},
 * {@code onPrint()} also declared {@code ret} with both {@code let} and {@code const} (#1805),
 * and #1806 repeated {@code const ret = confirm(...)}. A repeated declaration is a syntax error
 * for the whole {@code <script>} block, so none of its functions existed. The Save, Save and Exit,
 * Exit and Print buttons are submit buttons whose {@code onclick} handler then failed, so each
 * one submitted the form with its hidden default {@code submit=exit}: the form was saved and
 * closed without the confirmation, even from Exit. In {@code formCounseling.jsp} the repeated
 * line used {@code var}, which parses, so Save and Save and Exit asked the same question twice
 * and only the second answer counted.</p>
 *
 * @since 2026-10-06
 */
@DisplayName("Form button handlers (consultant letter, counseling)")
@Tag("unit")
@Tag("form")
class FormButtonHandlersJspRegressionTest {

    private static final Path FORM_JSP_DIR = resolveProjectPath(Path.of("src/main/webapp/WEB-INF/jsp/form"));
    private static final Path WEBAPP_ROOT = FORM_JSP_DIR.resolve("../../..");

    private static final Pattern FORM_SCRIPT_TAG = Pattern.compile(
            "<carlos:script\\b[^>]*?\\bsrc\\s*=\\s*\"(/js/form/[^\"]+\\.js)\"[^>]*/>");
    private static final Pattern HANDLER_START = Pattern.compile(
            "(?:\\bfunction\\s+(\\w+)\\s*\\(|'([\\w.-]+)'\\s*:\\s*(?:\\([^)]*\\)\\s*=>|function\\s*\\())");
    private static final Pattern LEXICAL_DECLARATION = Pattern.compile("\\b(?:let|const)\\s+(\\w+)");
    private static final Pattern CONFIRM_CALL = Pattern.compile("confirm\\([^;\\n]*\\)");

    /** Parses one file as a classic browser script, as a {@code <script>} element is parsed. */
    private static final String SCRIPT_PARSE = """
            const fs = require('fs');
            const vm = require('vm');
            new vm.Script(fs.readFileSync(process.argv[2], 'utf8'), { filename: process.argv[2] });
            """;

    /**
     * Runs the linked form scripts with a minimal {@code carlosPage} stub and reports expected
     * click handlers that are not registered as functions.
     */
    private static final String HANDLER_PROBE = """
            const fs = require('fs');
            const vm = require('vm');
            const registered = Object.create(null);
            const carlosPage = {
                start() {},
                on(event, handlers) {
                    if (event === 'click' && handlers) {
                        for (const [name, fn] of Object.entries(handlers)) {
                            registered[name] = fn;
                        }
                    }
                }
            };
            const context = vm.createContext({ carlosPage, window: {} }, { microtaskMode: 'afterEvaluate' });
            const files = process.argv[2].split('|').filter(Boolean);
            for (const file of files) {
                const script = new vm.Script(fs.readFileSync(file, 'utf8'), { filename: file });
                script.runInContext(context, { timeout: 5000 });
            }
            const missing = process.argv.slice(3).filter(name => typeof registered[name] !== 'function');
            if (missing.length) {
                console.log('not defined: ' + missing.join(', '));
                process.exit(2);
            }
            """;

    @TempDir
    Path scratchDir;

    static Stream<Arguments> formsWithButtonHandlers() {
        return Stream.of(
                Arguments.of("formConsultant.jsp", List.of(
                        "consultant.save", "consultant.save-exit", "consultant.exit", "consultant.print",
                        "consultant.search-ref-doc", "consultant.noop")),
                Arguments.of("formCounseling.jsp", List.of(
                        "clinical.save", "clinical.save-exit", "clinical.exit", "clinical.print-pdf")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formsWithButtonHandlers")
    @DisplayName("should declare each let/const name once per function")
    void shouldDeclareEachNameOnce_inEveryFunction(String jsp, List<String> handlers) throws IOException {
        List<String> redeclared = new ArrayList<>();
        for (String block : handlerScriptBlocks(jsp, handlers)) {
            redeclared.addAll(findRepeats(block, LEXICAL_DECLARATION));
        }

        assertThat(redeclared).as("let/const names declared twice in one function of %s", jsp).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formsWithButtonHandlers")
    @DisplayName("should ask each confirmation question once per function")
    void shouldAskOnce_inEveryFunction(String jsp, List<String> handlers) throws IOException {
        List<String> repeatedPrompts = new ArrayList<>();
        for (String block : handlerScriptBlocks(jsp, handlers)) {
            repeatedPrompts.addAll(findRepeats(block, CONFIRM_CALL));
        }

        assertThat(repeatedPrompts).as("the same confirm(...) call twice in one function of %s", jsp).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("formsWithButtonHandlers")
    @DisplayName("should parse every linked form script and define the button handlers")
    void shouldDefineButtonHandlers_whenScriptsRunInNode(String jsp, List<String> handlers)
            throws IOException, InterruptedException {
        assumeTrue(nodeIsAvailable(), "node is not on the PATH; the source checks still ran");

        List<Path> scripts = linkedFormScripts(jsp);
        assertThat(scripts).as("linked /js/form scripts in %s", jsp).isNotEmpty();
        Path parser = scratchDir.resolve("script-parse.js");
        Files.writeString(parser, SCRIPT_PARSE, StandardCharsets.UTF_8);
        for (Path script : scripts) {
            assertNodeSucceeds(List.of("node", parser.toString(), script.toString()),
                    "classic-script parse of " + script.getFileName() + " linked by " + jsp);
        }

        Path probe = scratchDir.resolve("handler-probe.js");
        Files.writeString(probe, HANDLER_PROBE, StandardCharsets.UTF_8);
        String joined = String.join("|", scripts.stream().map(Path::toString).toList());
        List<String> command = new ArrayList<>(List.of("node", probe.toString(), joined));
        command.addAll(handlers);
        assertNodeSucceeds(command, "button handlers defined by " + jsp);
    }

    @Test
    @DisplayName("should report repeated declarations and prompts in the #1805/#1806 shapes")
    void shouldReportRepeats_forTheIssueShapes() {
        String broken = """
                function onPrint() {
                    let ret;
                    const ret = confirm("x");
                    return ret;
                }
                function onSave() {
                    var ret = confirm("x");
                    var ret = confirm("x");
                    return ret;
                }
                function onExit() {
                    if (confirm("x") == true) {
                        window.close();
                    }
                    return false;
                }
                """;

        assertThat(findRepeats(broken, LEXICAL_DECLARATION)).containsExactly("onPrint: ret");
        assertThat(findRepeats(broken, CONFIRM_CALL)).containsExactly("onSave: confirm(\"x\")");
    }

    /** The page's linked external form scripts, after checking that they register every expected handler. */
    private static List<String> handlerScriptBlocks(String jsp, List<String> handlers) throws IOException {
        String pageSource = Files.readString(FORM_JSP_DIR.resolve(jsp), StandardCharsets.UTF_8);
        List<Path> scriptPaths = linkedFormScripts(jsp);
        assertThat(scriptPaths).as("linked /js/form scripts in %s", jsp).isNotEmpty();
        List<String> blocks = new ArrayList<>();
        for (Path path : scriptPaths) {
            blocks.add(Files.readString(path, StandardCharsets.UTF_8));
        }
        String scripts = String.join("\n", blocks);
        assertThat(scripts).as("carlosPage.on handler registration for %s", jsp).contains("carlosPage.on(");
        for (String handler : handlers) {
            assertThat(pageSource).as("button wiring for %s in %s", handler, jsp)
                    .contains("data-on-click=\"" + handler + "\"");
            assertThat(scripts).as("registration of %s in the scripts linked by %s", handler, jsp)
                    .contains("'" + handler + "':");
        }
        return blocks;
    }

    /** The external {@code /js/form/*.js} files linked by the JSP via {@code <carlos:script>}. */
    private static List<Path> linkedFormScripts(String jsp) throws IOException {
        String source = Files.readString(FORM_JSP_DIR.resolve(jsp), StandardCharsets.UTF_8);
        List<Path> scripts = new ArrayList<>();
        Matcher matcher = FORM_SCRIPT_TAG.matcher(source);
        while (matcher.find()) {
            Path script = WEBAPP_ROOT.resolve(matcher.group(1).substring(1)).normalize();
            assertThat(script).as("script %s referenced by %s", matcher.group(1), jsp).isRegularFile();
            scripts.add(script);
        }
        return scripts;
    }

    /**
     * Returns "handler: match" for each match of {@code pattern} seen twice in one named function
     * or {@code carlosPage.on} handler entry.
     *
     * <p>A source-level check that also runs without node. Each handler runs to the next one, and
     * block scope is ignored: these handlers have no nested named functions and no same-name
     * declarations in sibling blocks. The node check is the authoritative syntax test.</p>
     */
    private static List<String> findRepeats(String script, Pattern pattern) {
        List<String> repeats = new ArrayList<>();
        Matcher handler = HANDLER_START.matcher(script);
        List<Integer> starts = new ArrayList<>();
        List<String> names = new ArrayList<>();
        while (handler.find()) {
            starts.add(handler.start());
            names.add(handler.group(1) != null ? handler.group(1) : handler.group(2));
        }
        for (int index = 0; index < starts.size(); index++) {
            int end = index + 1 < starts.size() ? starts.get(index + 1) : script.length();
            Set<String> seen = new HashSet<>();
            Matcher match = pattern.matcher(script.substring(starts.get(index), end));
            while (match.find()) {
                String found = match.groupCount() > 0 ? match.group(1) : match.group();
                if (!seen.add(found)) {
                    repeats.add(names.get(index) + ": " + found);
                }
            }
        }
        return repeats;
    }

    private void assertNodeSucceeds(List<String> command, String description)
            throws IOException, InterruptedException {
        // Output goes to a file so the timed wait below is the only place this can block.
        Path output = Files.createTempFile(scratchDir, "node-", ".log");
        Process process = new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(output.toFile()).start();
        boolean finished = process.waitFor(30, TimeUnit.SECONDS);
        if (!finished) {
            process.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
        }
        assertThat(finished).as("%s finished", description).isTrue();
        assertThat(process.exitValue())
                .as("%s%n%s", description, Files.readString(output, StandardCharsets.UTF_8))
                .isZero();
    }

    private static boolean nodeIsAvailable() {
        try {
            Process probe = new ProcessBuilder("node", "--version").redirectErrorStream(true).start();
            probe.getInputStream().readAllBytes();
            return probe.waitFor(10, TimeUnit.SECONDS) && probe.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty("basedir", System.getProperty("user.dir")))
                .toAbsolutePath()
                .normalize();
        for (int checkedParents = 0; current != null && checkedParents < 6; checkedParents++) {
            Path candidate = current.resolve(relativePath).normalize();
            if (Files.isDirectory(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate " + relativePath);
    }
}
