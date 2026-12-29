/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static io.github.carlos_emr.carlos.web.JspOutputEncodingPolicyUnitTest.ATTRIBUTE;
import static io.github.carlos_emr.carlos.web.JspOutputEncodingPolicyUnitTest.EL;
import static io.github.carlos_emr.carlos.web.JspOutputEncodingPolicyUnitTest.JAVA_LITERAL_OR_COMMENT;
import static io.github.carlos_emr.carlos.web.JspOutputEncodingPolicyUnitTest.JSP_ACTION;
import static io.github.carlos_emr.carlos.web.JspOutputEncodingPolicyUnitTest.JSP_COMMENT;
import static io.github.carlos_emr.carlos.web.JspOutputEncodingPolicyUnitTest.SCRIPTLET;
import static io.github.carlos_emr.carlos.web.JspOutputEncodingPolicyUnitTest.SCRIPTLET_BLOCK;
import static io.github.carlos_emr.carlos.web.JspOutputEncodingPolicyUnitTest.WEBAPP;
import static io.github.carlos_emr.carlos.web.JspOutputEncodingPolicyUnitTest.WRITER_CALL;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The messages of a controller can hold what a user typed or the name of a file. A page gets them as {@code actionErrors},
 * {@code actionMessages} and {@code fieldErrors} and must encode each of them: {@code <carlos:messages>} draws a list,
 * {@code <carlos:encode>} writes one text.
 *
 * <p>The check follows the lists through the source of a page: into a variable, through a loop, into a text that is put
 * together from them. It knows a variable only by its name, so a page that uses the same name for something else has to
 * encode that too, or to rename it.</p>
 *
 * @since 2026-12-29
 */
@Tag("unit")
@DisplayName("Messages of a controller are encoded by every page")
class JspMessageListEncodingPolicyUnitTest {

    private static final Set<String> LISTS = Set.of("actionErrors", "actionMessages", "fieldErrors");

    /** Pages that write a message without one of the encoders, and why they may. */
    private static final Map<String, String> EXCEPTIONS = Map.of("WEB-INF/jsp/documentManager/uploadRejected.jsp",
            "The answer is JSON and not HTML. The page escapes the text for JSON itself.");

    /** Tags that write their value. {@code fmt:message} writes a parameter as it is, and {@code c:out} is not our encoder. */
    private static final Set<String> WRITING_TAGS = Set.of("c:out", "fmt:param");

    private static final Pattern ASSIGNMENT = Pattern.compile("(\\w+)\\s*=(?!=)([^;]*);");
    private static final Pattern LOOP = Pattern.compile("\\bfor\\s*\\([^:;]*?(\\w+)\\s*:([^;{]*)");
    private static final Pattern COLLECTING_CALL =
            Pattern.compile("(\\w+)\\s*\\.\\s*(?:append|add|addAll|put|putAll)\\s*\\(([^;]*);");
    private static final Pattern WRITTEN_VALUE = Pattern.compile(WRITER_CALL.pattern() + "([^;]*)");
    private static final Pattern ENCODER_CALL = Pattern.compile("(?:Encode\\s*\\.\\s*|carlos:)for\\w+\\s*\\(");

    /** Every place of a page that writes a text of the lists as it is. */
    static List<String> unencodedMessages(String jspSource) {
        String page = JSP_COMMENT.matcher(jspSource).replaceAll(" ");
        Set<String> names = namesOfMessages(page);
        List<String> found = new ArrayList<>();
        JSP_ACTION.matcher(page).results().filter(tag -> WRITING_TAGS.contains(tag.group(1)))
                .filter(tag -> expressions(tag.group(2)).anyMatch(value -> hasMessage(value.group(1), names)))
                .map(MatchResult::group).forEach(found::add);
        WRITTEN_VALUE.matcher(javaOf(page)).results().filter(call -> hasMessage(call.group(1), names))
                .map(MatchResult::group).forEach(found::add);
        // What stands in a tag is a value for the tag, and what is left is written as it is.
        expressions(JSP_ACTION.matcher(page).replaceAll(" ")).filter(value -> hasMessage(value.group(1), names))
                .map(MatchResult::group).forEach(found::add);
        return found;
    }

    /** The lists and every variable that gets a value from them, directly or through another variable. */
    private static Set<String> namesOfMessages(String page) {
        String java = javaOf(page);
        Set<String> names = new TreeSet<>(LISTS);
        int known;
        do {
            known = names.size();
            for (Pattern pattern : List.of(ASSIGNMENT, LOOP, COLLECTING_CALL)) {
                pattern.matcher(java).results().filter(match -> hasMessage(match.group(2), names))
                        .map(match -> match.group(1)).toList().forEach(names::add);
            }
            JSP_ACTION.matcher(page).results().map(tag -> attributes(tag.group(2)))
                    .filter(tag -> tag.containsKey("var"))
                    .filter(tag -> expressions(tag.getOrDefault("items", tag.getOrDefault("value", "")))
                            .anyMatch(value -> hasMessage(value.group(1), names)))
                    .map(tag -> tag.get("var")).toList().forEach(names::add);
        } while (names.size() > known);
        return names;
    }

    /** Whether the value of an expression can have a message in it that no encoder has seen. */
    private static boolean hasMessage(String expression, Set<String> names) {
        if (JspOutputEncodingPolicyUnitTest.hasConstantBranches(expression.strip())) {
            return false;
        }
        // The property of another object may have the name of a variable: "bean.error" is not "error".
        Pattern name = Pattern.compile("(?<!\\w)(?:" + String.join("|", LISTS) + ")(?!\\w)|(?<![\\w.])(?:"
                + String.join("|", names) + ")(?!\\w)");
        return name.matcher(withoutEncodedParts(withoutLiterals(expression))).find();
    }

    private static String withoutEncodedParts(String expression) {
        StringBuilder rest = new StringBuilder(expression);
        Matcher encoder = ENCODER_CALL.matcher(rest);
        while (encoder.find()) {
            int end = encoder.end();
            for (int depth = 1; depth > 0 && end < rest.length(); end++) {
                char character = rest.charAt(end);
                depth += character == '(' ? 1 : character == ')' ? -1 : 0;
            }
            rest.replace(encoder.start(), end, " ");
            encoder = ENCODER_CALL.matcher(rest);
        }
        return rest.toString();
    }

    /** Empties every string except the name of a list, as in {@code request.getAttribute("actionErrors")}. */
    private static String withoutLiterals(String code) {
        return JAVA_LITERAL_OR_COMMENT.matcher(code).replaceAll(match -> {
            String text = match.group();
            if (text.startsWith("/")) {
                return " ";
            }
            return LISTS.contains(text.substring(1, text.length() - 1)) ? text : "\"\"";
        });
    }

    private static String javaOf(String page) {
        return SCRIPTLET_BLOCK.matcher(page).results().map(block -> withoutLiterals(block.group(1)))
                .collect(Collectors.joining("\n;"));
    }

    private static Stream<MatchResult> expressions(String source) {
        return Stream.of(SCRIPTLET, EL).flatMap(pattern -> pattern.matcher(source).results());
    }

    private static Map<String, String> attributes(String tag) {
        Map<String, String> attributes = new HashMap<>();
        ATTRIBUTE.matcher(tag).results().forEach(attribute ->
                attributes.put(attribute.group(1), attribute.group(2).substring(1, attribute.group(2).length() - 1)));
        return attributes;
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // How about 50 pages drew the errors of their action before this test existed.
            """
            <% java.util.List<String> actionErrors = (java.util.List<String>) request.getAttribute("actionErrors");
               if (actionErrors != null && !actionErrors.isEmpty()) { %>
               <div class="action-errors"><ul><% for (String error : actionErrors) { %><li><%= error %></li><% } %></ul></div>
            <% } %>
            """,
            """
            <c:forEach items="${requestScope.actionMessages}" var="message"><li>${message}</li></c:forEach>
            """,
            """
            <c:forEach var="field" items="${fieldErrors}"><c:forEach var="text" items="${field.value}">
                <input title="${text}"></c:forEach></c:forEach>
            """,
            """
            <% Map<String, List<String>> problems = (Map<String, List<String>>) request.getAttribute("fieldErrors");
               for (Map.Entry<String, List<String>> problem : problems.entrySet()) {
                   for (String text : problem.getValue()) { out.println("<li>" + text + "; </li>"); } } %>
            """,
            """
            <% String reason = String.join(", ", (List<String>) request.getAttribute("actionErrors")); %><p><%=reason%></p>
            """,
            """
            <% StringBuilder all = new StringBuilder(); Iterator<String> i = actionErrors.iterator();
               while (i.hasNext()) { String next = i.next(); all.append(next).append("<br>"); } %><p><%= all %></p>
            """,
            """
            <c:set var="first" value="${actionErrors[0]}"/><script>alert('${first}');</script>
            """,
            """
            <c:forEach var="error" items="${actionErrors}"><c:out value="${error}" escapeXml="false"/></c:forEach>
            """,
            """
            <fmt:message key="FAKE.refused"><fmt:param value="${actionErrors[0]}"/></fmt:message>
            """,
            """
            <p>${carlos:forHtml(title)} ${carlos:forHtml(title) += actionErrors}</p>
            """})
    @DisplayName("should report a message that is written as it is")
    void shouldReportMessage_whenWrittenAsItIs(String page) {
        assertThat(unencodedMessages(page)).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            """
            <c:if test="${not empty actionErrors}"><div class="action-errors">
                <carlos:messages value="${actionErrors}" cssClass="errorMessage"/></div></c:if>
            """,
            """
            <% java.util.List<String> actionErrors = (java.util.List<String>) request.getAttribute("actionErrors");
               if (actionErrors != null) { for (String error : actionErrors) { %>
               <li><carlos:encode value='<%= error %>'/> <%= SafeEncode.forHtmlContent(error) %></li><% } } %>
            """,
            """
            <c:forEach var="field" items="${fieldErrors}"><c:forEach var="text" items="${field.value}">
                <input title="${carlos:forHtmlAttribute(text)}"></c:forEach></c:forEach>
            """,
            """
            <% List<String> safe = new ArrayList<>(); for (String error : actionErrors) { safe.add(SafeEncode.forHtml(error)); }
               String box = actionErrors.isEmpty() ? "" : "is-invalid"; %><p class="<%= box %>"><%= safe %></p>
            """,
            """
            <input class="form-control${empty model.fieldErrors['title'] ? '' : ' is-invalid'}">
            """,
            """
            <%-- <c:forEach items="${actionErrors}" var="error">${error}</c:forEach> --%>
            <c:forEach items="${actionErrors}" var="error"><carlos:encode value="${error}"/></c:forEach>
            <p><%= bean.error %> ${bean.error}</p>
            """})
    @DisplayName("should accept a message that an encoder writes, and an expression that only asks for messages")
    void shouldAcceptMessage_whenEncoded(String page) {
        assertThat(unencodedMessages(page)).isEmpty();
    }

    @Test
    @DisplayName("should find no page that writes a message as it is")
    void shouldFindNoUnencodedMessage_onAnyPage() throws IOException {
        Map<String, List<String>> unencoded = new TreeMap<>();
        for (Path page : JspOutputEncodingPolicyUnitTest.jspFiles()) {
            List<String> found = unencodedMessages(Files.readString(page));
            if (!found.isEmpty()) {
                unencoded.put(WEBAPP.relativize(page).toString().replace('\\', '/'), found);
            }
        }
        assertThat(unencoded).as("draw a list of messages with <carlos:messages value=\"…\" cssClass=\"…\"/>")
                .containsOnlyKeys(EXCEPTIONS.keySet());
    }
}
