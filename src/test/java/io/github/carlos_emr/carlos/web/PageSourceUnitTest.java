/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@DisplayName("What a finished page no longer has")
class PageSourceUnitTest {

    @Test
    void shouldCountNothing_forAFinishedPage() {
        assertThat(PageSource.ofPage("""
                <%-- A comment with <% code(); %> and <script>alert(1)</script> --%>
                <%@ page contentType="text/html; charset=UTF-8" %>
                <%@ taglib uri="carlos" prefix="carlos" %>
                <carlos:scriptPolicy/>
                <!DOCTYPE html>
                <html><head>
                <carlos:stylesheet href="/css/admin/list.css"/>
                <link rel="icon" href="${pageContext.request.contextPath}/images/icon.ico">
                <carlos:script src="/js/admin/list.js" defer="defer" data-lang="${pageContext.response.locale.language}"/>
                <script src="${pageContext.request.contextPath}/js/a.js" integrity="sha384-x"></script>
                <script src="${pageContext.request.contextPath}/csrfguard"></script>
                <style>a > b { color: red }</style>
                </head><body>
                <!-- <a onclick="old()">not shown</a> -->
                <p title="1 > 0 onclick=" data-on-click="list.sort">The sessionScope, once upon a time = online <b>eval()</b></p>
                <ul data-settings="${carlos:forJsonAttribute(page.settings)}"></ul>
                <script type="application/json">{"a": "eval("}</script>
                <c:if test="${page.mayEdit}"><a href="<c:url value='/x'><c:param name="a" value="1"/></c:url>">x</a></c:if>
                </body></html>
                """)).isEqualTo(PageSource.FINISHED);
    }

    @Test
    void shouldCountJavaInEveryForm_forAPage() {
        assertThat(PageSource.ofPage("""
                <% int a = 1; %><%! int b; %><%= a %><p title="<%= b %>"><jsp:scriptlet>c();</jsp:scriptlet>
                <jsp:useBean id="x" class="y"/><jsp:forward page="/z"/>
                <%@ page import="java.util.List" %><%@ page contentType="text/html" %>
                <% if (a) {
                """).java()).isEqualTo(9);
    }

    @Test
    void shouldCountRightsAndTheSession_whenThePageAsksItself() {
        assertThat(PageSource.ofPage("""
                <security:oscarSec roleName="${sessionScope.userrole}" objectName="_admin" rights="r">x</security:oscarSec>
                <oscar:oscarPropertiesCheck property="a" value="b">y</oscar:oscarPropertiesCheck>
                ${pageContext.session.id}
                """).access()).isEqualTo(4);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "${CarlosProperties.getInstance().isPropertyActive('x')}", "<c:if test=\"${SpringUtils.getBean('d').find(1).open}\">x</c:if>",
        "${bean.getBean('d')}", "${pageContext.request.session.id}", "${pageContext['session'].id}", "${ applicationScope.x }",
        "${cookie.x.value}", "${initParam['x']}", "<unknown:tag/>",
        "<%@ taglib uri=\"/WEB-INF/oscar-tag.tld\" prefix=\"o\" %><o:oscarPropertiesCheck property=\"x\" value=\"y\"/>",
        "<%@ taglib uri=\"/WEB-INF/oscar-tag.tld\" prefix=\"c\" %><c:oscarPropertiesCheck property=\"x\" value=\"y\"/>",
        "<%@ taglib prefix='q' uri='jakarta.tags.sql' %><q:query var=\"r\"/>",
        "<%@ taglib prefix='q' uri='http://java.sun.com/jsp/jstl/sql' %><q:query var=\"r\"/>"})
    void shouldCountAQuestionToTheApplication_inEveryForm(String asked) {
        assertThat(PageSource.ofPage(asked).access()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "${pageContext.request.contextPath}", "${pageContext.response.locale.language}", "${carlos:fileAddress(pageContext, '/js/a.js')}",
        "${page.sessionScope}", "${page.Title}", "${row.Date.from}", "${'sessionScope'}", "${PageForm.name}",
        "<%@ taglib tagdir=\"/WEB-INF/tags/lab\" prefix=\"lab\" %><lab:row id=\"1\"/>",
        "<%@ taglib uri=\"http://java.sun.com/jsp/jstl/core\" prefix=\"c\" %><c:if test=\"${page.open}\">x</c:if>",
        "<%@ taglib uri=\"http://java.sun.com/jsp/jstl/fmt\" prefix=\"f\" %><f:message key=\"x\"/>",
        "<%@ taglib uri=\"http://java.sun.com/jsp/jstl/functions\" prefix=\"fn\" %><fn:x/>"})
    void shouldNotTakeAValueForAQuestion_whenItComesFromThePageModel(String shown) {
        assertThat(PageSource.ofPage(shown)).isEqualTo(PageSource.FINISHED);
    }

    @Test
    void shouldCountScriptsAndHandlers_whenTheServerFillsInTheirValues() {
        PageSource page = PageSource.ofPage("""
                <body onload="start('<%= SafeEncode.forJavaScript("a > b") %>')">
                <a href="javascript:void(0)" onclick="open('<carlos:encode value='${a["b"]}' context="javaScript"/>'); return false">x</a>
                <a href='<%= base %>' ONCLICK = go()>x</a>
                <form action=" JavaScript:send()"><input <c:if test="${a}">checked</c:if> onchange='x("}")'></form>
                <script>if (a < b) { document.write('<a onclick="c()">'); } setTimeout("d()", 1);
                // eval(</script>
                <SCRIPT type="text/javascript">e()</SCRIPT>
                <script src="<%= base %>/js/f.js"></script>
                """);
        assertThat(page).isEqualTo(new PageSource(3, 0, 2, 5, 2, 1, 1));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<c:set var=\"h\" value=\"onclick='f()'\"/><button ${h}>a</button>", "<button ${page.open ? '' : 'onclick=\"f()\"'}>a</button>",
        "<p title=\"a\"\" onclick=\"f()\">x</p>", "<svg><a onbegin=\"f()\"/></svg>", "<iframe srcdoc=\"<a onclick='f()'>x</a>\"></iframe>"})
    void shouldCountAHandler_whenItIsHiddenInAValue(String page) {
        assertThat(PageSource.ofPage(page)).isEqualTo(new PageSource(0, 0, 0, 1, 0, 0, 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<a href=\"${'javascript:f()'}\">a</a>", "<a href=\"${page.start}javascript:f()\">a</a>", "<a href=\"&#106;avascript:f()\">a</a>",
        "<a href=\"java\nscript:f()\">a</a>", "<meta http-equiv=\"refresh\" content=\"0;url=javascript:f()\">",
        "<c:set var=\"a\" value=\"javascript:f()\"/>", "<carlos:encode value=\"javascript:f()\"/>"})
    void shouldCountAScriptAddress_howeverItIsWritten(String page) {
        assertThat(PageSource.ofPage(page)).isEqualTo(new PageSource(0, 0, 0, 0, 1, 0, 0));
    }

    @Test
    void shouldCountAScript_whenItIsPartOfAValue() {
        assertThat(PageSource.ofPage("<iframe srcdoc=\"&lt;script>f()&lt;/script>\"></iframe>").inline()).isEqualTo(1);
        assertThat(PageSource.ofPage("${page.old ? '<script>f()</script>' : ''}").inline()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<script src=\"/x.js\"></script>", "<script src=\"/x.js\" integrity=\"\"></script>", "<link rel=\"stylesheet\" href=\"/x.css\">",
        "<link href='/x.css' rel=\"preload stylesheet\" integrity=\" \"/>"})
    void shouldCountALinkedFile_whenItHasNoIntegrityValue(String link) {
        assertThat(PageSource.ofPage(link)).isEqualTo(new PageSource(0, 0, 0, 0, 0, 0, 1));
    }

    @Test
    void shouldCountAScript_whenItsEndIsInAnotherFile() {
        assertThat(PageSource.ofPage("<script>\nvar a = '<c:if test=\"${b}\">'").inline()).isEqualTo(1);
    }

    @Test
    void shouldCountWhatAScriptFileWouldHave_forAProgramOfTheServer() {
        assertThat(PageSource.ofProgram("""
                <%@ taglib uri="carlos" prefix="carlos" %><%-- eval(x) --%>
                const name = "<%= name %>"; if (a < b && c > d) { box.innerHTML = '<a onclick="f()">'; }
                """)).isEqualTo(new PageSource(1, 0, 1, 1, 0, 0, 0));
    }

    @Test
    void shouldCountMarkupAndEval_forAScriptFile() {
        assertThat(PageSource.ofScript("""
                /* eval(x) onclick="a()" */
                // new Function('a')
                const a = '<b onclick="c()">' + "<i onChange=\\"d()\\">";
                b.setAttribute('onclick', 'c()');
                b.onclick = c;
                location = 'javascript:d()';
                window.eval(e); setInterval('f()', 9); new Function('g'); model.eval(h); setTimeout(i, 9);
                """)).isEqualTo(new PageSource(0, 0, 0, 3, 1, 3, 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "$(b).attr('onclick', 'f()');", "$('<a>', {onclick: 'f()'});", "x.innerHTML = '<input onpaste=\"f()\">';",
        "x.innerHTML = '<input oncontextmenu=\\'f()\\'>';", "x.innerHTML = '<div onscroll=\"f()\">';",
        "x.innerHTML = '<div ondragstart=\"f()\">';", "x.innerHTML = '<input onselect=\"f()\">';",
        "x.innerHTML = '<input onpointerdown=\"f()\">';", "x.innerHTML = '<a onclick=f()>';", "x.innerHTML = `<a onclick=${f}>`;"})
    void shouldCountAHandler_whenAScriptWritesIt(String script) {
        assertThat(PageSource.ofScript(script)).isEqualTo(new PageSource(0, 0, 0, 1, 0, 0, 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "x.innerHTML = '<script>f()</script>';", "document.write(\"<scr\" + \"ipt src='/x.js'></scr\" + \"ipt>\");"})
    void shouldCountAScript_whenAScriptWritesIt(String script) {
        assertThat(PageSource.ofScript(script)).isEqualTo(new PageSource(0, 0, 1, 0, 0, 0, 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"self.setTimeout('f()', 5);", "parent.eval(x);", "$.globalEval(x);", "globalThis.Function('f()');"})
    void shouldCountAProgramInAText_whenItIsRun(String script) {
        assertThat(PageSource.ofScript(script)).isEqualTo(new PageSource(0, 0, 0, 0, 0, 1, 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "b.onclick = f; b['onclick'] = f;", "on('change', f); const actions = {click: f, 'on-hold': 'x'};", "f(); // <a onclick=\"g()\">",
        "if (address.startsWith(name + ':')) { f(); }", "html.replace(/<script[^>]*>/gi, '');", "setTimeout(f, 5);",
        "const once = 'a', online = \"b\", onHold = `c`;"})
    void shouldCountNothing_forAScriptThatNamesTheEventOnly(String script) {
        assertThat(PageSource.ofScript(script)).isEqualTo(PageSource.FINISHED);
    }
}
