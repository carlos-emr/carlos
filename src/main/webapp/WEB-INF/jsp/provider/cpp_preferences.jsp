<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/"/>
        <title><fmt:message key="provider.cppPrefs"/></title>
        <carlos:stylesheet href="/encounter/encounterStyles.css" type="text/css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" type="text/css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/js/cppPreferences.js" defer="defer"/>
    </head>

    <body class="BodyStyle">
    <table class="MainTable" id="scrollNumber1" role="presentation">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn"><fmt:message key="provider.setNoteStaleDate.msgPrefs"/></td>
            <td style="color: white" class="MainTableTopRowRightColumn"><fmt:message key="provider.cppPrefs"/></td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn">&nbsp;</td>
            <td class="MainTableRightColumn">
                <form id="cppPreferences" action="${pageContext.request.contextPath}/provider/CppPreferencesSave" method="post">
                    <table style="width: 100%;" border="1" role="presentation">
                        <tr>
                            <td colspan="2"><input type="checkbox" name="${carlos:forHtmlAttribute(page.enableName)}"<c:if test="${page.enableChecked}"> checked="checked"</c:if> /><fmt:message key="provider.cppPrefs.enableCustomEChart"/></td>
                        </tr>
                        <c:forEach items="${page.sections}" var="section">
                        <tr>
                            <td><fmt:message key="${section.titleKey}"/></td>
                            <td>
                                <select name="${carlos:forHtmlAttribute(section.selectName)}" aria-label="<fmt:message key='${section.titleKey}'/>">
                                    <c:forEach items="${section.options}" var="option">
                                    <option value="${carlos:forHtmlAttribute(option.value)}"<c:if test="${option.selected}"> selected="selected"</c:if>><carlos:encode value="${option.label}"/></option>
                                    </c:forEach>
                                </select>
                                <c:if test="${not empty section.checkboxes}">
                                <br/>
                                <c:forEach items="${section.checkboxes}" var="box">
                                <input type="checkbox" name="${carlos:forHtmlAttribute(box.name)}"<c:if test="${box.checked}"> checked="checked"</c:if> /><fmt:message key="${box.labelKey}"/>
                                </c:forEach>
                                </c:if>
                            </td>
                        </tr>
                        </c:forEach>
                    </table>
                    <input type="submit" value="<fmt:message key='provider.pref.btnSave'/>"/>
                </form>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn"></td>
            <td class="MainTableBottomRowRightColumn"></td>
        </tr>
    </table>
    </body>
</html>
