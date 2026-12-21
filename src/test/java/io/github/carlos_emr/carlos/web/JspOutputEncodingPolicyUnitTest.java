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
package io.github.carlos_emr.carlos.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards JSP output while tracking the remaining raw scriptlets by file.
 *
 * @since 2026-12-04
 */
@Tag("unit")
class JspOutputEncodingPolicyUnitTest {
    private static final Path PROJECT_ROOT = Path.of(System.getProperty("basedir", "."));
    private static final Path WEBAPP = PROJECT_ROOT.resolve("src/main/webapp");
    private static final Path BASELINE = PROJECT_ROOT.resolve("src/test/resources/policy/jsp-raw-scriptlet-baseline.txt");
    private static final String WRITE_BASELINE = "carlos.jspRawOutput.writeBaseline";

    private static final Pattern JSP_FILE = Pattern.compile(".*\\.(?:jspf?|tagf?)$");
    private static final Pattern JSP_COMMENT = Pattern.compile("<%--[\\s\\S]*?--%>");
    private static final String JSP_EXPRESSION = "<%=([\\s\\S]*?)%>";
    private static final String QUOTED = "'(?:[^'\\\\]|\\\\.)*+'|\"(?:[^\"\\\\]|\\\\.)*+\"";
    private static final Pattern JSP_ACTION = Pattern.compile("<([\\w-]+:[\\w-]+)\\b"
            + "((?:<%[\\s\\S]*?%>|" + QUOTED + "|[^'\">])*+)>");
    private static final Pattern ATTRIBUTE = Pattern.compile("([\\w:-]+)\\s*=\\s*(" + QUOTED + ")");
    private static final Pattern EL = Pattern.compile("[#$]\\{((?:" + QUOTED + "|[^'\"}])*+)}");
    private static final Pattern REQUEST_REFERENCE = Pattern.compile(
            "(?<![\\w.])(?:param|paramValues|header|headerValues|cookie)\\s*[.\\[]");
    private static final Pattern CONSTANT_BRANCHES = Pattern.compile(
            "[^?:]+\\?\\s*(?:" + QUOTED + ")\\s*:\\s*(?:" + QUOTED + ")\\s*");
    private static final Pattern ENCODER = Pattern.compile("carlos:for\\w+\\s*\\(");
    private static final Pattern SCRIPTLET = Pattern.compile(JSP_EXPRESSION);
    private static final Pattern ENCODE_VALUE = Pattern.compile(
            "(<carlos:encode\\s+value\\s*=\\s*['\"])\\s*" + JSP_EXPRESSION);
    private static final Pattern SCRIPTLET_BLOCK = Pattern.compile("<%(?![=@-])([\\s\\S]*?)%>");
    private static final Pattern JAVA_LITERAL_OR_COMMENT = Pattern.compile(
            "\"\"\"[\\s\\S]*?\"\"\"|" + QUOTED + "|/\\*[\\s\\S]*?\\*/|//[^\\r\\n]*");
    private static final Pattern WRITER_CALL = Pattern.compile(
            "\\bout\\s*\\.\\s*(?:print|println|write|append)\\s*\\(");

    private record OutputCounts(int expressions, int writerCalls) {}

    static List<String> requestElViolations(String jspSource) {
        String source = JSP_COMMENT.matcher(jspSource).replaceAll("");
        Matcher tags = JSP_ACTION.matcher(source);
        List<String> violations = new ArrayList<>();
        StringBuilder literalOutput = new StringBuilder();
        while (tags.find()) {
            if ("fmt:message".equals(tags.group(1))) {
                Matcher attributes = ATTRIBUTE.matcher(tags.group(2));
                String key = "";
                boolean exportsVariable = false;
                while (attributes.find()) {
                    String value = attributes.group(2);
                    if ("key".equals(attributes.group(1))) {
                        key = value.substring(1, value.length() - 1);
                    }
                    if ("var".equals(attributes.group(1))) {
                        exportsVariable = !value.substring(1, value.length() - 1).isBlank();
                    }
                }
                if (!exportsVariable) {
                    collectExpressions(key, violations, expression -> !hasConstantBranches(expression));
                }
            }
            tags.appendReplacement(literalOutput, " ");
        }
        tags.appendTail(literalOutput);
        collectExpressions(literalOutput.toString(), violations,
                expression -> !isEncoded(expression) && !hasConstantBranches(expression));
        return violations;
    }

    private static void collectExpressions(String source, List<String> violations, Predicate<String> unsafe) {
        Matcher expressions = EL.matcher(source);
        while (expressions.find()) {
            String expression = expressions.group(1).strip();
            String references = expression.replaceAll(QUOTED, "''");
            if (REQUEST_REFERENCE.matcher(references).find() && unsafe.test(expression)) {
                violations.add(expressions.group());
            }
        }
    }

    private static boolean hasConstantBranches(String expression) {
        String condition = expression;
        while (condition.startsWith("(") && condition.endsWith(")")) {
            condition = condition.substring(1, condition.length() - 1).strip();
        }
        return CONSTANT_BRANCHES.matcher(condition).matches();
    }

    private static boolean isEncoded(String expression) {
        Matcher encoder = ENCODER.matcher(expression);
        if (!encoder.lookingAt()) {
            return false;
        }
        String argument = expression.substring(encoder.end());
        // After masking string literals, the encoder's closing parenthesis must end the expression.
        String delimiters = argument.replaceAll(QUOTED, "''");
        int depth = 1;
        for (int index = 0; index < delimiters.length(); index++) {
            char character = delimiters.charAt(index);
            if (character == '(') {
                depth++;
            } else if (character == ')' && --depth == 0) {
                return index == delimiters.length() - 1;
            }
        }
        return false;
    }

    static int rawScriptletCount(String jspSource) {
        String source = JSP_COMMENT.matcher(jspSource).replaceAll("");
        String unwrapped = ENCODE_VALUE.matcher(source).replaceAll("$1");
        return (int) SCRIPTLET.matcher(unwrapped).results()
                .map(match -> match.group(1).strip())
                .filter(value -> !value.startsWith("SafeEncode.for"))
                .filter(value -> !value.startsWith("io.github.carlos_emr.carlos.utility.SafeEncode.for"))
                .filter(value -> !value.startsWith("FormPropertyEncoder.prop"))
                .filter(value -> !value.startsWith("io.github.carlos_emr.carlos.form.FormPropertyEncoder.prop"))
                .filter(value -> !value.equals("request.getContextPath()"))
                .count();
    }

    private static int scriptletWriterCalls(String jspSource) {
        String source = JSP_COMMENT.matcher(jspSource).replaceAll("");
        return SCRIPTLET_BLOCK.matcher(source).results()
                .map(block -> JAVA_LITERAL_OR_COMMENT.matcher(block.group(1)).replaceAll(" "))
                .mapToInt(code -> (int) WRITER_CALL.matcher(code).results().count())
                .sum();
    }

    @Test
    void shouldFlagRequestValues_whenRenderedWithoutEncoding() {
        assertThat(requestElViolations("""
                <input value="${param.x}">
                <a onclick="f('${ param.status }')">
                <fmt:message key="${param.title}" />
                <p>${carlos:forHtml(param.first) += param.second}</p>
                <p>#{header['odd}name']}</p>
                """)).hasSize(5);
    }

    @Test
    void shouldAcceptRequestValues_whenEncodedOrUsedAsInput() {
        assertThat(requestElViolations("""
                <input value="${carlos:forHtmlAttribute(param.x)}">
                <c:if test="${param.view eq 'detached'}">
                <c:set var="n" value="${param.n}"/>
                <fmt:message key="${param.title}" var="t"/>
                <a href="x${param.s eq '1' ? '?s=1' : ''}">
                <%-- ${param.x} --%>
                """)).isEmpty();
    }

    @Test
    void shouldCountOnlyUnencodedScriptlets_forTheRatchet() {
        assertThat(rawScriptletCount("""
                <%= name %>
                <carlos:encode value='<%= name %>'/>
                <%= SafeEncode.forHtmlContent(name) %>
                <%= FormPropertyEncoder.propAttr(props, "patientName") %>
                <%= FormPropertyEncoder.propHtml(props, "comments") %>
                <%= FormPropertyEncoder.propJs(props, "dateOfBirth") %>
                <%= request.getContextPath() %>
                <%-- <%= hidden %> --%>
                """)).isEqualTo(1);
    }

    @Test
    void shouldCountWriterCalls_separatelyFromExpressionOutput() {
        String source = """
                <%= name %>
                <% out.print(name); out.write(description); %>
                <% String note = "out.print(name)"; // out.append(name)
                   /* out.write(name); */ %>
                <%-- <% out.println(name); %> --%>
                """;
        assertThat(rawScriptletCount(source)).isEqualTo(1);
        assertThat(scriptletWriterCalls(source)).isEqualTo(2);
    }

    @Test
    void shouldHaveNoRequestElViolations_acrossAllJsps() throws IOException {
        List<String> violations = new ArrayList<>();
        for (Path path : jspFiles()) {
            requestElViolations(Files.readString(path))
                    .forEach(violation -> violations.add(PROJECT_ROOT.relativize(path) + ": " + violation));
        }
        assertThat(violations).isEmpty();
    }

    @Test
    void shouldMatchRawScriptletBaseline_forEveryJsp() throws IOException {
        Map<String, OutputCounts> actual = new TreeMap<>();
        for (Path path : jspFiles()) {
            String source = Files.readString(path);
            int expressions = rawScriptletCount(source);
            int writerCalls = scriptletWriterCalls(source);
            if (expressions > 0 || writerCalls > 0) {
                actual.put(PROJECT_ROOT.relativize(path).toString().replace('\\', '/'),
                        new OutputCounts(expressions, writerCalls));
            }
        }
        List<String> observed = actual.entrySet().stream()
                .map(entry -> entry.getValue().expressions() + "\t" + entry.getValue().writerCalls()
                        + "\t" + entry.getKey())
                .toList();
        if (Boolean.getBoolean(WRITE_BASELINE)) {
            Files.createDirectories(BASELINE.getParent());
            Files.write(BASELINE, observed);
        } else {
            assertThat(observed).as("raw scriptlet counts (regenerate with -D%s=true after removing raw output)",
                    WRITE_BASELINE).containsExactlyElementsOf(Files.readAllLines(BASELINE));
        }
    }

    private static List<Path> jspFiles() throws IOException {
        try (Stream<Path> paths = Files.walk(WEBAPP)) {
            return paths.filter(Files::isRegularFile)
                    .filter(path -> JSP_FILE.matcher(path.getFileName().toString()).matches())
                    .sorted()
                    .toList();
        }
    }
}
