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
    dxResearchEditQuickList.jsp - Edit diagnosis codes in a quick list

    Purpose:
    Three-panel editor for managing items in a quick list. Left panel has code
    entry fields and a code search button. Center panel has Add/Remove buttons.
    Right panel shows current items in the list as a multi-select.

    Each of the two buttons sends the form to its own address, which shows this
    page again with the changed list.

    Request Attributes:
    - quickListName: Name of the quick list being edited
    - codingSystem: Available coding systems (icd9, icd10, etc.)
    - allQuickListItems: Current items in the selected quick list

    @since 2006-01-01 (original OSCAR implementation)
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
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title><fmt:message key="oscarResearch.oscarDxResearch.dxResearch.title"/></title>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/dxresearch/dxResearchEditQuickList.js" defer="defer"/>
    </head>

    <body>
    <fmt:message key="oscarResearch.oscarDxResearch.btnCodeSearch" var="btnCodeSearchLabel"/>
    <fmt:message key="ADD" var="btnAddLabel"/>
    <fmt:message key="REMOVE" var="btnRemoveLabel"/>
    <fmt:message key="global.btnClose" var="btnCloseLabel"/>
    <div class="container" style="padding-top:10px;"
         data-start="dx-edit-quicklist"
         data-code-search-url="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/dxResearchCodeSearch">

        <%-- Page header matching search.jsp / report.jsp pattern --%>
        <div class="page-header-bar">
            <h4 class="page-header-title">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" class="page-header-icon" viewBox="0 0 16 16">
                    <path d="M12.146.146a.5.5 0 0 1 .708 0l3 3a.5.5 0 0 1 0 .708l-10 10a.5.5 0 0 1-.168.11l-5 2a.5.5 0 0 1-.65-.65l2-5a.5.5 0 0 1 .11-.168zM11.207 2.5 13.5 4.793 14.793 3.5 12.5 1.207zm1.586 3L10.5 3.207 4 9.707V10h.5a.5.5 0 0 1 .5.5v.5h.5a.5.5 0 0 1 .5.5v.5h.293zm-9.761 5.175-.106.106-1.528 3.821 3.821-1.528.106-.106A.5.5 0 0 1 5 12.5V12h-.5a.5.5 0 0 1-.5-.5V11h-.5a.5.5 0 0 1-.468-.325"/>
                </svg>
                &nbsp;&#8212; ${carlos:forHtml(quickListName)}
            </h4>
        </div>

        <c:if test="${not empty actionErrors}">
            <div class="action-errors">
                <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
            </div>
        </c:if>

        <form action="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/dxResearchAddQuickListItems" method="post">
            <input type="hidden" name="quickListName" value="${carlos:forHtmlAttribute(quickListName)}"/>

            <div class="d-flex flex-wrap gap-3 mt-3">

                <%-- Left panel: code entry and search --%>
                <div style="flex:1; min-width:200px;">
                    <div class="mb-2">
                        <label class="form-label" for="selectedCodingSystem"><fmt:message key="oscarResearch.oscarDxResearch.codingSystem"/></label>
                        <select class="form-select form-select-sm" name="selectedCodingSystem" id="selectedCodingSystem">
                            <c:forEach var="codingSys" items="${codingSystem.codingSystems}">
                                <option value="${carlos:forHtmlAttribute(codingSys)}"><carlos:encode value="${codingSys}"/></option>
                            </c:forEach>
                        </select>
                    </div>
                    <input type="text" class="form-control form-control-sm mb-1" name="xml_research1"/>
                    <input type="text" class="form-control form-control-sm mb-1" name="xml_research2"/>
                    <input type="text" class="form-control form-control-sm mb-1" name="xml_research3"/>
                    <input type="text" class="form-control form-control-sm mb-1" name="xml_research4"/>
                    <input type="text" class="form-control form-control-sm mb-1" name="xml_research5"/>
                    <input type="button" class="btn btn-primary btn-sm mt-1"
                           value="${carlos:forHtmlAttribute(btnCodeSearchLabel)}"
                           data-on-click="dx-edit-quicklist.code-search">
                </div>

                <%-- Center: add/remove buttons --%>
                <div class="d-flex flex-column justify-content-center gap-2">
                    <input type="submit" class="btn btn-primary btn-sm"
                           value="${carlos:forHtmlAttribute(btnAddLabel)} >>">
                    <input type="submit" class="btn btn-secondary btn-sm"
                           value="<< ${carlos:forHtmlAttribute(btnRemoveLabel)}"
                           formaction="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/dxResearchRemoveQuickListItems">
                </div>

                <%-- Right panel: current quick list items --%>
                <div style="flex:1; min-width:200px;">
                    <label class="form-label"><fmt:message key="oscarResearch.oscarDxResearch.quickListItemsOf"/> <carlos:encode value="${quickListName}"/></label>
                    <select class="form-select" name="quickListItems" size="10" multiple="true">
                        <c:forEach var="qlItems" items="${allQuickListItems.dxQuickListItemsVector}">
                            <option value="${carlos:forHtmlAttribute(qlItems.type)},${carlos:forHtmlAttribute(qlItems.dxSearchCode)}"><carlos:encode value="${qlItems.description}"/></option>
                        </c:forEach>
                    </select>
                </div>
            </div>

            <div style="margin-top:15px;">
                <input type="button" class="btn btn-secondary"
                       value="${carlos:forHtmlAttribute(btnCloseLabel)}"
                       data-on-click="close-window">
            </div>
        </form>

    </div>
    </body>
</html>
