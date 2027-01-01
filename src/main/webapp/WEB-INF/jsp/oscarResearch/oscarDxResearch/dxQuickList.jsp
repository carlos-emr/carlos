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
Liberated by Dennis Warren @ Colcamex
Created by RJ
Required Parameters to plug-in:

	disabled : returns true or false.
	quickList : default quick list name by parameter

Works both inside finished dxResearch.jsp (using the page view model) and
inside unfinished host pages (falling back to allQuickLists/allQuickListItems
and plain DOM listeners in /js/dxresearch/dxQuickList.js).
 --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<table id="dxCodeQuicklist">
    <tr>
        <td class="heading">
            <div class="card">
                <div class="card-body">
                    <fmt:message key="oscarResearch.oscarDxResearch.quickList"/>
                    <small class="float-end">
                        <button type="button" class="btn btn-link p-0 align-baseline" id="dxQuickListOpen"
                                aria-haspopup="dialog" aria-controls="dxQuickListDialog"
                                data-url="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/ViewDxResearchCustomization">
                            <fmt:message key="global.btnAdd"/>/<fmt:message key="global.btnEdit"/>
                        </button>
                    </small>
                </div>
            </div>
        </td>
    </tr>
    <tr>
        <td class="quickList">
            <c:choose>
                <c:when test="${page != null and page.quickLists != null}">
                    <select class="form-select" style="overflow:auto" name="quickList"
                            data-dx-quicklist-select="true"
                            data-setup-url="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/setupDxResearch"
                            data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo)}"
                            data-provider-no="${carlos:forHtmlAttribute(page.providerNo)}">
                        <c:forEach var="quickListOption" items="${page.quickLists}">
                            <option value="${carlos:forHtmlAttribute(quickListOption.name)}" ${quickListOption.selected ? 'selected' : ''}>
                                <carlos:encode value="${quickListOption.name}"/>
                            </option>
                        </c:forEach>
                    </select>
                    <ul class="list-group">
                        <c:forEach var="item" items="${page.quickListItems}">
                            <li class="list-group-item">
                                <span class="float-end">
                                    <a href="#" title="${carlos:forHtmlAttribute(item.dxSearchCode)}"
                                       data-dx-quicklist-add="true"
                                       data-code="${carlos:forHtmlAttribute(item.dxSearchCode)}"
                                       data-type="${carlos:forHtmlAttribute(item.type)}">
                                        add
                                    </a>
                                </span>
                                <carlos:encode value="${item.type}"/>:
                                <carlos:encode value="${item.description}"/>
                            </li>
                        </c:forEach>
                    </ul>
                </c:when>
                <c:otherwise>
                    <select class="form-select" style="overflow:auto" name="quickList"
                            data-dx-quicklist-select="true"
                            data-setup-url="${pageContext.request.contextPath}/oscarResearch/oscarDxResearch/setupDxResearch"
                            data-demographic-no="${carlos:forHtmlAttribute(not empty param.demographicNo ? param.demographicNo : demographicNo)}"
                            data-provider-no="${carlos:forHtmlAttribute(not empty param.providerNo ? param.providerNo : providerNo)}">
                        <c:forEach var="quickLists" items="${allQuickLists.dxQuickListBeanVector}">
                            <option value="${carlos:forHtmlAttribute(quickLists.quickListName)}" ${(not empty param.quickList and quickLists.quickListName eq param.quickList) or (empty param.quickList and quickLists.lastUsed eq 'Selected') ? 'selected' : ''}>
                                <carlos:encode value="${quickLists.quickListName}"/>
                            </option>
                        </c:forEach>
                    </select>
                    <ul class="list-group">
                        <c:forEach var="item" items="${allQuickListItems.dxQuickListItemsVector}">
                            <li class="list-group-item">
                                <span class="float-end">
                                    <a href="#" title="${carlos:forHtmlAttribute(item.dxSearchCode)}"
                                       data-dx-quicklist-add="true"
                                       data-code="${carlos:forHtmlAttribute(item.dxSearchCode)}"
                                       data-type="${carlos:forHtmlAttribute(item.type)}">
                                        add
                                    </a>
                                </span>
                                <carlos:encode value="${item.type}"/>:
                                <carlos:encode value="${item.description}"/>
                            </li>
                        </c:forEach>
                    </ul>
                </c:otherwise>
            </c:choose>
        </td>
    </tr>
</table>

<fmt:message key="oscarResearch.oscarDxResearch.dxCustomization.title" var="customizationTitle"/>
<dialog id="dxQuickListDialog" aria-label="${carlos:forHtmlAttribute(customizationTitle)}"
        class="border-0 rounded shadow p-3">
    <iframe class="d-block w-100" title="${carlos:forHtmlAttribute(customizationTitle)}"></iframe>
    <div class="text-end mt-3">
        <button type="button" class="btn btn-secondary" autofocus>
            <fmt:message key="global.btnClose"/>
        </button>
    </div>
</dialog>

<carlos:script src="/js/dxresearch/dxQuickList.js" defer="defer"/>
