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
<fmt:message key="tickler.ticklerTextSuggest.addText" var="addTextLabel"/>
<fmt:message key="tickler.ticklerTextSuggest.save" var="saveTextLabel"/>
<fmt:message key="global.btnBack" var="backLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="global.tickler"/> - <fmt:message key="tickler.ticklerTextSuggest.textSuggestTitle"/></title>
    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8">
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/tickler/ticklerSuggestedText.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/tickler/ticklerSuggestedText.js" defer="defer"/>
</head>
<body>
<div class="container" data-start="tickler.suggestedText" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <h3><fmt:message key="global.tickler"/> <fmt:message key="tickler.ticklerTextSuggest.textSuggestTitle"/></h3>
    <form action="${pageContext.request.contextPath}/tickler/EditTicklerTextSuggest" method="post"
          data-on-submit="tickler.selectAllSuggestions">
        <input type="hidden" name="suggestionValueFormat" value="prefixed">
        <table class="tickler-suggest-layout" role="presentation">
            <tr>
                <td class="heading-cell" id="activeTextHeading"><fmt:message key="tickler.ticklerTextSuggest.activeText"/></td>
                <td></td>
                <td class="heading-cell" id="inactiveTextHeading"><fmt:message key="tickler.ticklerTextSuggest.inactiveText"/></td>
            </tr>
            <tr>
                <td class="tickler-suggest-col">
                    <select class="form-select text-selection" name="activeText" multiple="multiple" size="10"
                            aria-labelledby="activeTextHeading">
                        <c:choose>
                            <c:when test="${empty page.activeTexts}">
                                <option value=""></option>
                            </c:when>
                            <c:otherwise>
                                <c:forEach items="${page.activeTexts}" var="item">
                                    <option value="${carlos:forHtmlAttribute(item.id)}"><carlos:encode value="${item.text}"/></option>
                                </c:forEach>
                            </c:otherwise>
                        </c:choose>
                    </select>
                </td>
                <td>
                    <input type="button" class="btn btn-outline-secondary" name="movetoInactive" value="&gt;&gt;"
                           data-on-click="tickler.moveToInactive" aria-label="Move to inactive"/>
                    <br/>
                    <input type="button" class="btn btn-outline-secondary" name="movetoActive" value="&lt;&lt;"
                           data-on-click="tickler.moveToActive" aria-label="Move to active"/>
                </td>
                <td class="tickler-suggest-col">
                    <select class="form-select text-selection" name="inactiveText" multiple="multiple" size="10"
                            aria-labelledby="inactiveTextHeading">
                        <c:choose>
                            <c:when test="${empty page.inactiveTexts}">
                                <option value=""></option>
                            </c:when>
                            <c:otherwise>
                                <c:forEach items="${page.inactiveTexts}" var="item">
                                    <option value="${carlos:forHtmlAttribute(item.id)}"><carlos:encode value="${item.text}"/></option>
                                </c:forEach>
                            </c:otherwise>
                        </c:choose>
                    </select>
                </td>
            </tr>
            <tr>
                <td colspan="3">
                    <label for="newTextSuggest"><fmt:message key="tickler.ticklerTextSuggest.enterText"/>:</label>
                    <div class="input-group">
                        <input id="newTextSuggest" class="form-control" name="newTextSuggest" type="text"
                               data-on-keydown="tickler.addOnEnter" maxlength="100"/>
                        <div class="input-group">
                            <input type="button" class="btn btn-secondary" name="addNewTextSuggest"
                                   value="${carlos:forHtmlAttribute(addTextLabel)}"
                                   data-on-click="tickler.addSuggestion"/>
                        </div>
                    </div>
                </td>
            </tr>
            <tr>
                <td colspan="3">
                    <div class="mb-3 float-end">
                        <input type="submit" class="btn btn-primary" name="saveTextChanges"
                               value="${carlos:forHtmlAttribute(saveTextLabel)}"/>
                        <input type="button" class="btn btn-secondary" name="cancelTextChanges"
                               value="${carlos:forHtmlAttribute(backLabel)}"
                               data-on-click="close-window"/>
                    </div>
                </td>
            </tr>
        </table>
    </form>
</div>
</body>
</html>
