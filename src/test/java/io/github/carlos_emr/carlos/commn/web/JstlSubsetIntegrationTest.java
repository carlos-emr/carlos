/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.web;

import java.nio.file.Path;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exercises the packaged core, formatting and functions tags through Jasper on Tomcat 11.
 * Both URI families must render the same output and reject invalid tag nesting.
 *
 * @since 2026-12-29
 */
@Tag("integration")
@Tag("web")
@DisplayName("JSTL subset on Tomcat 11")
class JstlSubsetIntegrationTest {

    @ParameterizedTest
    @ValueSource(strings = {"jakarta.tags.", "http://java.sun.com/jsp/jstl/"})
    void shouldRenderAndValidateTags_withEitherUriFamily(String prefix, @TempDir Path directory) throws Exception {
        String tags = """
                <%@ page session="false" %>
                <%@ taglib prefix="c" uri="PREFIXcore" %>
                <%@ taglib prefix="fmt" uri="PREFIXfmt" %>
                <%@ taglib prefix="fn" uri="PREFIXfunctions" %>
                """.replace("PREFIX", prefix);
        String page = """
                <c:forEach var="item" items="${fn:split('a,b', ',')}"><c:out value="${item}"/></c:forEach>
                <c:out value="${unsafe}"/>
                <fmt:setLocale value="fr_CA"/>
                <fmt:bundle basename="Sample"><fmt:message key="hello"><fmt:param value="Ada"/></fmt:message></fmt:bundle>
                <fmt:formatNumber value="12.5" pattern="0.00"/>
                <c:url value="lookup"><c:param name="q" value="a/b!~ +()"/></c:url>
                <c:import url="/middle.jsp"/>
                """;
        try (var server = JspRenderServer.builder(directory)
                .file("WEB-INF/classes/Sample_fr_CA.properties", "hello=Bonjour {0}")
                .file("sample.jsp", tags + page)
                .file("middle.jsp", tags + "outer[<c:import url=\"/inner.jsp\"/>]")
                .file("inner.jsp", "inner")
                .file("invalid.jsp", tags + "<c:choose><c:otherwise>invalid</c:otherwise></c:choose>")
                .start()) {
            var rendered = server.render("sample.jsp", request -> request.setAttribute("unsafe", "<b>&"));
            assertThat(rendered.assertOk().body().lines().map(String::strip).filter(line -> !line.isEmpty()))
                    .containsExactly("ab", "&lt;b&gt;&amp;", "Bonjour Ada", "12,50",
                            "lookup?q=a%2fb!~+%2b()", "outer[inner]");

            var invalid = server.render("invalid.jsp", request -> { });
            assertThat(invalid.status()).isEqualTo(500);
            assertThat(invalid.failure().orElseThrow()).hasStackTraceContaining("TagLibraryValidator")
                    .hasStackTraceContaining("choose");
        }
    }
}
