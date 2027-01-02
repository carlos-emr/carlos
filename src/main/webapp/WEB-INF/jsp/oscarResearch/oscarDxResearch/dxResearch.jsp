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
    dxResearch.jsp - Disease Registry main page

    Purpose:
    Primary interface for viewing and managing a patient's diagnosis codes.
    Left panel provides code entry fields, coding system selector, code search
    popup, and a quick list sidebar. Right panel displays the patient's active
    and resolved diagnoses with actions (resolve, delete, update date).

    Loaded via setupDxResearch from the patient encounter or demographic view.

    Model Attribute (set by DxResearchController):
    - page: immutable DxResearchViewModel containing patient, provider, flags,
      diagnoses, coding systems, quick lists, and quick list items.

    Security:
    - Requires "_dxresearch" read privilege; write access controls editing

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
        <title><fmt:message key="oscarResearch.oscarDxResearch.dxResearch.title"/></title>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:stylesheet href="/oscarResearch/oscarDxResearch/dxResearch.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/dxresearch/dxResearch.js" defer="defer"/>
    </head>

    <body>
    <fmt:message key="oscarResearch.oscarDxResearch.btnCodeSearch" var="btnCodeSearchLabel"/>
    <fmt:message key="ADD" var="btnAddLabel"/>
    <fmt:message key="global.btnBack" var="btnBackLabel"/>
    <div class="wrapper" data-start="dx-research"
         data-code-search-url="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/dxResearchCodeSearch">

        <%-- Page header matching search.jsp / report.jsp / tickler pattern --%>
        <div class="page-header-bar">
            <h4 class="page-header-title">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" class="page-header-icon" viewBox="0 0 16 16">
                    <path d="M8 15A7 7 0 1 1 8 1a7 7 0 0 1 0 14m0 1A8 8 0 1 0 8 0a8 8 0 0 0 0 16"/>
                    <path d="M5.255 5.786a.237.237 0 0 0 .241.247h.825c.138 0 .248-.113.266-.25.09-.656.54-1.134 1.342-1.134.686 0 1.314.343 1.314 1.168 0 .635-.374.927-.965 1.371-.673.489-1.206 1.06-1.168 1.987l.003.217a.25.25 0 0 0 .25.246h.811a.25.25 0 0 0 .25-.25v-.105c0-.718.273-.927 1.01-1.486.609-.463 1.244-.977 1.244-2.056 0-1.511-1.276-2.241-2.673-2.241-1.267 0-2.655.59-2.75 2.286m1.557 5.763c0 .533.425.927 1.01.927.609 0 1.028-.394 1.028-.927 0-.552-.42-.94-1.029-.94-.584 0-1.009.388-1.009.94"/>
                </svg>
                &nbsp;<fmt:message key="global.disease"/>
            </h4>
            <span><carlos:encode value="${page.patientNameAge}"/></span>
        </div>

        <table>
            <tr>
                <td><form action="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/dxResearch" method="post">
                    <table>
                        <c:if test="${not empty actionErrors}">
                            <div class="action-errors">
                                <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
                            </div>
                        </c:if>
                        <tr>
                            <td id="codeSelectorTable">

                                <table>
                                    <tr>
                                        <td>
                                            <div class="input-group">
                                                <span class="input-group-text" id="basic-addon3">
                                                    <fmt:message key="oscarResearch.oscarDxResearch.codingSystem"/>
                                                </span>

                                                <select class="form-select" name="selectedCodingSystem" ${page.disable ? 'disabled' : ''}>
                                                    <c:forEach var="codingSys" items="${page.codingSystems}">
                                                        <option value="${carlos:forHtmlAttribute(codingSys)}">
                                                            <carlos:encode value="${codingSys}"/>
                                                        </option>
                                                    </c:forEach>
                                                </select>
                                            </div>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><input type="text" class="form-control" name="xml_research1" data-start="focus-and-select" ${page.disable ? 'disabled' : ''}/>
                                            <input type="hidden" name="demographicNo"
                                                   value="${carlos:forHtmlAttribute(page.demographicNo)}">
                                            <input type="hidden" name="providerNo"
                                                   value="${carlos:forHtmlAttribute(page.providerNo)}"></td>
                                    </tr>
                                    <tr>
                                        <td><input type="text" class="form-control" name="xml_research2" ${page.disable ? 'disabled' : ''}/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="text" class="form-control" name="xml_research3" ${page.disable ? 'disabled' : ''}/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="text" class="form-control" name="xml_research4" ${page.disable ? 'disabled' : ''}/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="text" class="form-control" name="xml_research5" ${page.disable ? 'disabled' : ''}/></td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="hidden" name="forward" value="none"/>
                                            <c:choose>
                                                <c:when test="${not page.disable}">
                                                    <input type="button" name="codeSearch" class="btn btn-primary"
                                                           value="${carlos:forHtmlAttribute(btnCodeSearchLabel)}"
                                                           data-on-click="dx-research.code-search">
                                                    <input type="button" name="codeAdd" class="btn btn-primary"
                                                           value="${carlos:forHtmlAttribute(btnAddLabel)}"
                                                           data-on-click="dx-research.add">
                                                </c:when>
                                                <c:otherwise>
                                                    <input type="button" name="button" class="btn btn-primary"
                                                           value="${carlos:forHtmlAttribute(btnCodeSearchLabel)}"
                                                           data-on-click="dx-research.code-search"
                                                           disabled>
                                                    <input type="button" name="button" class="btn btn-primary"
                                                           value="${carlos:forHtmlAttribute(btnAddLabel)}"
                                                           data-on-click="dx-research.add"
                                                           disabled>
                                                </c:otherwise>
                                            </c:choose>
                                        </td>
                                    </tr>

                                    <%-- DX QUICK LIST - returns a table --%>
                                    <c:if test="${page.showQuicklist}">
                                        <tr>
                                            <td>
                                                <jsp:include page="dxQuickList.jsp">
                                                    <jsp:param value="false" name="disable"/>
                                                    <jsp:param value="${param.quickList}" name="quickList"/>
                                                    <jsp:param value="${page.demographicNo}" name="demographicNo"/>
                                                    <jsp:param value="${page.providerNo}" name="providerNo"/>
                                                </jsp:include>
                                            </td>
                                        </tr>
                                    </c:if>
                                    <%-- DX QUICK LIST --%>

                                </table>

                            </td>
                            <td id="displayDxCodeTable">

                                <table>
                                    <tr>
                                        <th><fmt:message key="oscarResearch.oscarDxResearch.dxResearch.msgSystem"/></th>
                                        <th class="heading"><fmt:message key="oscarResearch.oscarDxResearch.dxResearch.msgCode"/></th>
                                        <th class="heading"><fmt:message key="oscarResearch.oscarDxResearch.dxResearch.msgDiagnosis"/></th>
                                        <th class="heading"><fmt:message key="oscarResearch.oscarDxResearch.dxResearch.msgFirstVisit"/></th>
                                        <th class="heading"><fmt:message key="oscarResearch.oscarDxResearch.dxResearch.msgLastVisit"/></th>
                                        <c:if test="${not page.disable}">
                                            <th class="heading"><fmt:message key="oscarResearch.oscarDxResearch.dxResearch.msgAction"/></th>
                                        </c:if>
                                    </tr>
                                    <c:forEach var="diagnosis" items="${page.diagnoses}">
                                        <c:choose>
                                            <c:when test="${diagnosis.status == 'A'}">
                                                <tr>
                                                    <td><carlos:encode value="${diagnosis.type}"/></td>
                                                    <td class="notResolved"><carlos:encode value="${diagnosis.dxSearchCode}"/></td>
                                                    <td class="notResolved"><carlos:encode value="${diagnosis.description}"/></td>
                                                    <td class="notResolved">
                                                        <a href="#" data-on-click="dx-research.show-date-box"
                                                           data-did="${carlos:forHtmlAttribute(diagnosis.dxResearchNo)}">
                                                            <div id="startdate1st${carlos:forHtmlAttribute(diagnosis.dxResearchNo)}">
                                                                <carlos:encode value="${diagnosis.startDate}"/>
                                                            </div>
                                                            <input class="form-control" id="startdatenew${carlos:forHtmlAttribute(diagnosis.dxResearchNo)}"
                                                                   type="text" name="start_date" size="8"
                                                                   value="${carlos:forHtmlAttribute(diagnosis.startDate)}" style="display:none"/>
                                                        </a>
                                                    </td>
                                                    <td class="notResolved"><carlos:encode value="${diagnosis.lastChanged}"/></td>
                                                    <c:if test="${not page.disable}">
                                                        <td class="notResolved">
                                                            <a href="#" data-on-click="dx-research.resolve"
                                                               data-did="${carlos:forHtmlAttribute(diagnosis.dxResearchNo)}"
                                                               data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo)}"
                                                               data-provider-no="${carlos:forHtmlAttribute(page.providerNo)}">
                                                                <fmt:message key="oscarResearch.oscarDxResearch.dxResearch.btnResolve"/>
                                                            </a>
                                                            <a href="#" data-on-click="dx-research.delete"
                                                               data-confirm-text="${carlos:forHtmlAttribute(diagnosis.deleteConfirmMessage)}"
                                                               data-did="${carlos:forHtmlAttribute(diagnosis.dxResearchNo)}"
                                                               data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo)}"
                                                               data-provider-no="${carlos:forHtmlAttribute(page.providerNo)}">
                                                                <fmt:message key="oscarResearch.oscarDxResearch.dxResearch.btnDelete"/>
                                                            </a>
                                                            <a href="#" data-on-click="dx-research.update-date"
                                                               data-did="${carlos:forHtmlAttribute(diagnosis.dxResearchNo)}"
                                                               data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo)}"
                                                               data-provider-no="${carlos:forHtmlAttribute(page.providerNo)}">
                                                                <fmt:message key="oscarResearch.oscarDxResearch.dxResearch.btnUpdate"/>
                                                            </a>
                                                        </td>
                                                    </c:if>
                                                </tr>
                                            </c:when>
                                            <c:when test="${diagnosis.status == 'C'}">
                                                <tr>
                                                    <td><carlos:encode value="${diagnosis.type}"/></td>
                                                    <td><carlos:encode value="${diagnosis.dxSearchCode}"/></td>
                                                    <td><carlos:encode value="${diagnosis.description}"/></td>
                                                    <td><carlos:encode value="${diagnosis.startDate}"/></td>
                                                    <td><carlos:encode value="${diagnosis.lastChanged}"/></td>
                                                    <c:if test="${not page.disable}">
                                                        <td>
                                                            <fmt:message key="oscarResearch.oscarDxResearch.dxResearch.btnResolve"/> |
                                                            <a href="#" data-on-click="dx-research.delete"
                                                               data-confirm-text="${carlos:forHtmlAttribute(diagnosis.deleteConfirmMessage)}"
                                                               data-did="${carlos:forHtmlAttribute(diagnosis.dxResearchNo)}"
                                                               data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo)}"
                                                               data-provider-no="${carlos:forHtmlAttribute(page.providerNo)}">
                                                                <fmt:message key="oscarResearch.oscarDxResearch.dxResearch.btnDelete"/>
                                                            </a>
                                                        </td>
                                                    </c:if>
                                                </tr>
                                            </c:when>
                                        </c:choose>
                                    </c:forEach>

                                </table>

                                <%-- Back button below the diagnosis list — stays at the bottom
                                     of the right column and moves down as more items are added --%>
                                <div class="mt-2 text-end">
                                    <input type="button" class="btn btn-secondary"
                                           value="${carlos:forHtmlAttribute(btnBackLabel)}"
                                           data-on-click="dx-research.back">
                                </div>

                            </td>
                        </tr>
                    </table>
                </form>
                </td>
            </tr>
        </table>
    </div>
    <form id="dxResearchActionForm" method="post" action="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/dxResearchUpdate" style="display:none">
        <input type="hidden" name="status" value="">
        <input type="hidden" name="startdate" value="">
        <input type="hidden" name="did" value="">
        <input type="hidden" name="demographicNo" value="">
        <input type="hidden" name="providerNo" value="">
    </form>
    </body>
</html>
