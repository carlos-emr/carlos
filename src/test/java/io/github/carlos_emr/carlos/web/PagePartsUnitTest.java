/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@DisplayName("Everything that a page consists of")
class PagePartsUnitTest {

    private static final String PAGE = "WEB-INF/jsp/lab/reviews.jsp";

    @TempDir
    private Path webapp;
    private PageParts parts;

    @BeforeEach
    void setUp() throws IOException {
        parts = new PageParts(webapp, address -> address.equals("/lab/Part") ? List.of("WEB-INF/jsp/lab/part.jsp") : List.of());
        write("js/carlosPage.js", "on('click', {'close-window': close}); start('focus', focus);");
        write("WEB-INF/jsp/lab/part.jsp", "<button onclick=\"f()\">x</button>");
        write("WEB-INF/tags/lab/row.tag", "<button onclick=\"f()\">x</button>");
        write("js/lab/old.js", "eval(x);");
        write("js/lab/old-fr.js", "eval(x);");
    }

    private void write(String file, String content) throws IOException {
        Files.createDirectories(webapp.resolve(file).getParent());
        Files.writeString(webapp.resolve(file), content);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<%@ include file=\"part.jsp\" %>", "<jsp:include page='/WEB-INF/jsp/lab/part.jsp'/>", "<jsp:include page=\"part.jsp?a=${page.a}\"/>",
        "<c:import url=\"/WEB-INF/jsp/lab/part.jsp\"/>", "<jsp:include flush=\"true\"\n page=\"/lab/Part\"/>", "<jsp:include page=\"/lab/Part?a=1\"/>"})
    void shouldLookIntoAPart_howeverItIsIncluded(String included) throws IOException {
        write(PAGE, included);
        assertThat(parts.refused(PAGE)).singleElement().asString().startsWith("shows WEB-INF/jsp/lab/part.jsp");
    }

    @Test
    void shouldLookIntoATagFile_whenThePageUsesIt() throws IOException {
        write(PAGE, "<%@ taglib tagdir=\"/WEB-INF/tags/lab\" prefix=\"lab\" %><lab:row id=\"1\"/>");
        assertThat(parts.refused(PAGE)).singleElement().asString().startsWith("shows WEB-INF/tags/lab/row.tag");
    }

    @ParameterizedTest
    @ValueSource(strings = {"<jsp:include page=\"${page.part}\"/>", "<c:import url=\"/lab/${page.part}\"/>", "<jsp:include page=\"/lab/Nobody\"/>",
        "<jsp:include page=\"/lab/${page.isOpen ? 'Part' : 'part.jsp'}\"/>"})
    void shouldRefuseAnInclude_whenNobodyCanSeeWhatItShows(String included) throws IOException {
        write(PAGE, included);
        assertThat(parts.refused(PAGE)).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<carlos:script src=\"/js/lab/old.js\"/>", "<carlos:script defer=\"defer\" src='/js/lab/old.js'/>",
        "<script src=\"${pageContext.request.contextPath}/js/lab/old.js?v=1\"></script>", "<script src='<%= request.getContextPath() %>/js/lab/old.js'></script>",
        "<carlos:script src=\"/js/lab/old-${page.language}.js\"/>", "<script src=\"${ctx}/js/lab/old-<fmt:message key=\"a\"/>.js\"></script>"})
    void shouldLookIntoALinkedScript_howeverItIsWritten(String link) throws IOException {
        write(PAGE, link);
        assertThat(parts.refused(PAGE)).singleElement().asString().startsWith("links js/lab/old");
    }

    @Test
    void shouldFindNothing_whenAllPartsKeepToTheRules() throws IOException {
        write("js/lab/reviews.js", "// 'lab.none'\ncarlosPage.on('click', {'lab.sign': sign, close() { }});");
        write("js/lab/last.js", "carlosPage.start('lab.last', f);");
        write("WEB-INF/jsp/lab/last.jspf", "<p data-start=\"lab.last\"></p><carlos:script src=\"/js/lab/last.js\"/><%-- data-start=\"x\" --%>");
        write(PAGE, """
                <%@ include file="last.jspf" %><carlos:script src="/js/lab/reviews.js"/><script src="/library/none.js"></script>
                <button data-on-click="lab.sign" data-start='focus'></button><p data-on-click="${page.open ? 'close' : 'close-window'}"></p>
                """);
        assertThat(parts.refused(PAGE)).isEmpty();
        assertThat(parts.missing(PAGE)).isEmpty();
    }

    @Test
    void shouldNameEachAction_whenNoScriptHasIt() throws IOException {
        write("js/lab/reviews.js", "// 'lab.none'\ncarlosPage.on('click', {'lab.sign': sign, close() { }});");
        write(PAGE, """
                <carlos:script src="/js/lab/reviews.js"/><button data-on-click="lab.sing"></button><b data-start="lab.none"></b>
                <p data-on-change="${page.open ? 'close' : 'lab.days'}"></p>
                """);
        assertThat(parts.missing(PAGE)).containsExactly(
                PAGE + ": data-on-click=\"lab.sing\"", PAGE + ": data-start=\"lab.none\"", PAGE + ": data-on-change=\"lab.days\"");
    }

    @Test
    void shouldAskForTheScriptWithTheToken_whenThePageSendsData() throws IOException {
        write("share/javascript/carlosCsrfForm.js", "window.CarlosCsrf = {};");
        write("js/lab/reviews.js", "await carlosPage.send(address, {});");
        write(PAGE, "<carlos:script src=\"/js/lab/reviews.js\"/>");
        assertThat(parts.missing(PAGE)).singleElement().asString().startsWith("/share/javascript/carlosCsrfForm.js");
        write(PAGE, "<carlos:script src=\"/share/javascript/carlosCsrfForm.js\"/><carlos:script src=\"/js/lab/reviews.js\"/>");
        assertThat(parts.missing(PAGE)).isEmpty();
    }

    @Test
    void shouldFindTheProgram_whenAPageIncludesItInTheMiddleOfAScript() throws IOException {
        write(PAGE, """
                <%@ include file="head.jspf" %><% /* <script> */ %><%@ include file="body.jspf" %>
                <script>let a; <%@ include file="search.jspf" %></script><%@ include file="end.jspf" %>
                <script><%-- <%@ include file="old.jspf" %> --%> <%@ include file="/WEB-INF/jspf/save.jspf" %></script>
                """);
        assertThat(parts.programs(PAGE)).containsExactly("WEB-INF/jsp/lab/search.jspf", "WEB-INF/jspf/save.jspf");
        write(PAGE, "<%@ page contentType=\"text/javascript; charset=UTF-8\" %>let a = 1;");
        assertThat(parts.programs(PAGE)).containsExactly(PAGE);
    }

    @Test
    void shouldReadOnlyWhatIsCompiledIn_forTheWholePage() throws IOException {
        write("WEB-INF/jsp/lab/head.jspf", "<%-- not this --%><head></head>");
        write(PAGE, "<%@ include file=\"/WEB-INF/jsp/lab/head.jspf\" %><jsp:include page=\"part.jsp\"/>");
        assertThat(parts.compiled(PAGE)).contains("<head></head>").doesNotContain("not this", "onclick");
    }
}
