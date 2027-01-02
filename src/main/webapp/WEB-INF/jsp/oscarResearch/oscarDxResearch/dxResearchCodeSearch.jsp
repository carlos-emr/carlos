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
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
    dxResearchCodeSearch.jsp - Diagnosis code search results popup

    Purpose:
    Displays matching diagnosis codes from a code search and allows the user to
    select up to 5 codes. Selected codes are written back to the opener window's
    research form fields (xml_research1 through xml_research5).

    Opened as a popup from dxResearch.jsp and dxResearchEditQuickList.jsp via
    the Code Search button.

    Request Attributes:
    - allMatchedCodes: the codes found (DxCodeSearchController.Match)
    - codeType: the code system (e.g. "icd9")

    @since 2006-01-01 (original OSCAR implementation)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title><fmt:message key="oscarResearch.oscarDxResearch.dxResearchCodeSearch.title"/></title>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/dxresearch/dxResearchCodeSearch.js" defer="defer"/>
    </head>

    <body>
    <fmt:message key="global.btnConfirm" var="btnConfirmLabel"/>
    <fmt:message key="global.btnCancel" var="btnCancelLabel"/>
    <div class="container">

        <%-- Page header matching search.jsp / report.jsp / tickler pattern --%>
        <div class="page-header-bar">
            <h4 class="page-header-title">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" class="page-header-icon" viewBox="0 0 16 16">
                    <path d="M11.742 10.344a6.5 6.5 0 1 0-1.397 1.398h-.001q.044.06.098.115l3.85 3.85a1 1 0 0 0 1.415-1.414l-3.85-3.85a1 1 0 0 0-.115-.1zM12 6.5a5.5 5.5 0 1 1-11 0 5.5 5.5 0 0 1 11 0"/>
                </svg>
                &nbsp;<carlos:encode value="${fn:toUpperCase(codeType)}"/>
                <fmt:message key="oscarResearch.oscarDxResearch.dxResearchCodeSearch.msgCodeSearch"/>
            </h4>
        </div>

        <form name="codeSearchForm" method="post">
            <table class="table table-sm table-striped table-hover mt-2">
                <thead>
                    <tr>
                        <th style="width:20%;"><fmt:message key="oscarResearch.oscarDxResearch.dxResearchCodeSearch.msgCode"/></th>
                        <th style="width:80%;"><fmt:message key="oscarResearch.oscarDxResearch.dxResearchCodeSearch.msgDescription"/></th>
                    </tr>
                </thead>
                <tbody>
                    <c:forEach var="code" items="${allMatchedCodes}" varStatus="loopStatus">
                        <tr>
                            <td>
                                <input type="checkbox" name="searchCodes" value="${carlos:forHtmlAttribute(code.code)}"
                                    ${code.exact ? 'checked' : ''} />
                                <carlos:encode value="${code.code}"/>
                            </td>
                            <td><carlos:encode value="${code.description}"/></td>
                        </tr>
                    </c:forEach>
                    <c:if test="${empty allMatchedCodes}">
                        <tr>
                            <td colspan="2"><fmt:message key="oscarResearch.oscarDxResearch.dxResearchCodeSearch.msgNoMatch"/>.</td>
                        </tr>
                    </c:if>
                </tbody>
            </table>

            <div style="margin-top:10px;">
                <input type="button" class="btn btn-primary" name="confirm"
                       value="${carlos:forHtmlAttribute(btnConfirmLabel)}"
                       data-on-click="dx-code-search.confirm">
                <input type="button" class="btn btn-secondary" name="cancel"
                       value="${carlos:forHtmlAttribute(btnCancelLabel)}"
                       data-on-click="close-window">
            </div>
        </form>

    </div>
    </body>
</html>
