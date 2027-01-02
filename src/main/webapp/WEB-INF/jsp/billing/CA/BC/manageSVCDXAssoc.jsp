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

    Modifications by CARLOS Contributors, 2027: migrated to script-free JSTL/EL rendering with external JS/CSS.
    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
  Page role: Lists BC service-code to diagnostic-code associations and links to create, edit, or remove them.
  Expected request model data: assocs (List<ServiceCodeAssociation>), actionErrors.
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="oscar.billing.CA.BC.billingBC.manageSVCDXAssoc.title" var="assocTitle"/>
<fmt:message key="oscar.billing.CA.BC.billingBC.manageSVCDXAssoc.svc" var="assocSvcHeading"/>
<fmt:message key="oscar.billing.CA.BC.billingBC.manageSVCDXAssoc.dx" var="assocDxHeading"/>
<fmt:message key="oscar.billing.CA.BC.billingBC.manageSVCDXAssoc.options" var="assocOptionsHeading"/>
<fmt:message key="global.about" var="aboutLabel"/>
<fmt:message key="global.license" var="licenseLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><carlos:encode value="${assocTitle}"/></title>
        <carlos:stylesheet href="/encounter/encounterStyles.css"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:stylesheet href="/css/billing/CA/BC/manageSVCDXAssoc.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/billing/CA/BC/manageSVCDXAssoc.js" defer="defer"/>
    </head>
    <body class="BodyStyle" vlink="#0000FF">
    <h2><c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if></h2>
    <table class="MainTable" id="scrollNumber1">
        <tr>
            <td class="MainTableRightColumn">
                <table width="100%" border="1" cellspacing="0" cellpadding="0">
                    <tr class="TopStatusBar">
                        <td>
                            <h3><carlos:encode value="${assocTitle}"/></h3>
                        </td>
                        <td class="bc-assoc-header-links" colspan="2">
                            <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/ViewHelp" target="_blank" rel="noopener" data-on-click="open-window" data-window-size="400x300"><fmt:message key="global.help"/></a> |
                            <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/ViewAbout" target="_blank" rel="noopener"><carlos:encode value="${aboutLabel}"/></a> |
                            <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/ViewLicense" target="_blank" rel="noopener"><carlos:encode value="${licenseLabel}"/></a>
                        </td>
                    </tr>
                    <tr class="bc-assoc-head-row">
                        <th><carlos:encode value="${assocSvcHeading}"/></th>
                        <th><carlos:encode value="${assocDxHeading}"/></th>
                        <th><carlos:encode value="${assocOptionsHeading}"/></th>
                    </tr>
                    <c:forEach var="assoc" items="${assocs}" varStatus="row">
                        <tr align="center" class="assocRow ${row.index % 2 == 0 ? 'bc-assoc-row-even' : 'bc-assoc-row-odd'}">
                            <td><carlos:encode value="${assoc.serviceCode()}"/></td>
                            <td>
                                <c:forEach var="dxCode" items="${assoc.dxCodes()}">
                                    <carlos:encode value="${dxCode}"/><br/>
                                </c:forEach>
                            </td>
                            <td>
                                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/editServiceCodeAssocAction?svcCode=${carlos:forUriComponent(assoc.serviceCode())}">Edit</a>
                                <br/>
                                <a href="#" data-on-click="billing.bc.svcDxAssoc.remove" data-form-id="deleteAssocForm_${row.index}">Remove</a>
                                <form id="deleteAssocForm_${row.index}" method="post"
                                      action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/deleteServiceCodeAssoc"
                                      class="bc-assoc-delete-form">
                                    <input type="hidden" name="svcCode" value="${carlos:forHtmlAttribute(assoc.serviceCode())}"/>
                                </form>
                            </td>
                        </tr>
                    </c:forEach>
                    <tr class="bc-assoc-head-row">
                        <td colspan="3">
                            <%-- No svcCode: the editor opens empty, in create mode (#4439 D14). --%>
                            <div class="bc-assoc-centered"><a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/editServiceCodeAssocAction">Create
                                New Association</a></div>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowRightColumn"></td>
        </tr>
    </table>
    </body>
</html>
