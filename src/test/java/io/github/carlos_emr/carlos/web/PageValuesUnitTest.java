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
@DisplayName("Values that a page writes")
class PageValuesUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {
        "<td>${row.name}</td>", "<td>${ row['name'] }</td>", "<td id=\"r${row.id}\">x</td>", "<input value='${param.x}'>", "<td>#{row.name}</td>",
        "<p>${page.open ? row.name : ''}</p>", "<p>${page.open ? 'a' : (page.closed ? 'b' : row.name)}</p>",
        "<p>${carlos:forHtmlContent(row.first) += row.last}</p>", "<p>${fn:trim(row.name)}</p>", "<p>${row.index}</p>",
        "<c:out value=\"${row.name}\"/>", "<c:out value=\"a\">b</c:out>", "<c:if test=\"${row.open}\">${row.name}</c:if>",
        "<fmt:message key=\"a\"><fmt:param value=\"${row.name}\"/></fmt:message>",
        "<c:set var=\"x\" value=\"${row.name}\"/><p>${x}</p>", "<c:set var=\"x\">${carlos:forHtmlContent(row.name)}</c:set><p>${x}</p>",
        "<c:set var=\"x\" value=\"a\"/><c:set var=\"x\" value=\"${row.name}\"/><p>${x}</p>",
        "<c:set var=\"x\" value=\"${carlos:forHtmlContent(row.name)}\"/><p title=\"${x}\">a</p>"})
    void shouldNameTheValue_whenItHasNoEncoder(String page) {
        assertThat(PageValues.unencoded(page)).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<p title=\"${carlos:forHtmlContent(row.name)}\">x</p>", "<p ${page.open ? 'a' : carlos:forHtmlContent(row.name)}>x</p>",
        "<p>${carlos:forJavaScript(row.name)}</p>", "<p>${carlos:forUri(row.name)}</p>", "<p title='${carlos:forJavaScript(row.name)}'>x</p>",
        "<a href=\"/x?name=${carlos:forHtmlAttribute(row.name)}\">x</a>", "<a href='/x?a=1&amp;name=${carlos:forUri(row.name)}'>x</a>"})
    void shouldNameTheValue_whenItsEncoderDoesNotFitThePlace(String page) {
        assertThat(PageValues.unencoded(page)).hasSize(1);
    }

    @Test
    void shouldAcceptEachEncoder_whereItFits() {
        assertThat(PageValues.unencoded("""
                <p title="${carlos:forHtmlAttribute(row.name)}">${carlos:forHtmlContent(row.name)} <carlos:encode value="${row.name}"/></p>
                <a href="${pageContext.request.contextPath}/x?a=${carlos:forUriComponent(row.a)}&amp;b=${carlos:forUriComponent(row.b += ')')}">x</a>
                <ul data-settings="${carlos:forJsonAttribute(page.settings)}">${page.open ? carlos:forHtmlContent(row.name) : 'none'}</ul>
                <fmt:message key="a"><fmt:param value="${carlos:forHtmlContent(row.name)}"/></fmt:message>
                <fmt:message key="b" var="text"><fmt:param value="${page.count}"/></fmt:message>${carlos:forHtmlContent(text)}
                """)).isEmpty();
    }

    @Test
    void shouldAcceptWhatThePageMakesItself_withoutAnEncoder() {
        assertThat(PageValues.unencoded("""
                <%-- ${row.name} --%><%@ page trimDirectiveWhitespaces="${row.name}" %>
                <html lang="${pageContext.response.locale.language}">
                <c:set var="ctx" value="${pageContext.request.contextPath}"/><c:set var="list" value="${ctx}/x"/>
                <c:set var="root" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/><img src="${root}/a.png">
                <c:if test="${row.name eq 'a>b'}"><c:set var="look" value="warning"/></c:if>
                <a href="${ctx}/a" class="${look}" ${page.checked('a')}>${row.open ? "yes" : (row.old ? 'was ?:' : 7)}</a><a href="${list}"></a>
                <c:forEach items="${page.rows}" var="row" varStatus="line"><tr id="r${line.index + 1}" aria-hidden="${not row.open}">
                <td>${line.count}</td><td>${fn:length(row.names)}</td><td>${row.a == row.b && !row.c}</td></tr></c:forEach>
                <script src="${carlos:fileAddress(pageContext, '/a.js')}" integrity="${carlos:fileIntegrity(pageContext, '/a.js')}"></script>
                """)).isEmpty();
    }
}
