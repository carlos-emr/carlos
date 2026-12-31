/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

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
                <carlos:script src="/js/admin/list.js" defer="defer" data-lang="${page.language}"/>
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
                <jsp:useBean id="x" class="y"/>
                <% if (a) {
                """).java()).isEqualTo(7);
    }

    @Test
    void shouldCountRightsAndTheSession_whenThePageAsksItself() {
        assertThat(PageSource.ofPage("""
                <security:oscarSec roleName="${sessionScope.userrole}" objectName="_admin" rights="r">x</security:oscarSec>
                <oscar:oscarPropertiesCheck property="a" value="b">y</oscar:oscarPropertiesCheck>
                ${pageContext.session.id}
                """).access()).isEqualTo(4);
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
        assertThat(page).isEqualTo(new PageSource(3, 0, 2, 4, 2, 1, 1));
    }

    @Test
    void shouldCountAScript_whenItsEndIsInAnotherFile() {
        assertThat(PageSource.ofPage("<script>\nvar a = '<c:if test=\"${b}\">'").inline()).isEqualTo(1);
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
                """)).isEqualTo(new PageSource(0, 0, 0, 2, 1, 3, 0));
    }
}
