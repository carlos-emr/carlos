<%--

    SPDX-License-Identifier: GPL-3.0-or-later
    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>


<%-- Updated by Eugene Petruhin on 16 dec 2008 while fixing #2434234 --%>

<%@ page import="io.github.carlos_emr.carlos.carlosrx.RxPageResolver" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@ include file="/WEB-INF/jsp/casemgmt/taglibs.jsp" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_rx" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_rx");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
    io.github.carlos_emr.carlos.utility.LoggedInInfo prescriber = io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request);
    if (prescriber == null || prescriber.getLoggedInProviderNo() == null || prescriber.getLoggedInProviderNo().isBlank()) {
        response.sendError(403);
        return;
    }
    String rxModulePath = RxPageResolver.modulePath(prescriber);
    String rxChartContext = io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request);
    String rxChartQuery = rxChartContext == null ? "" : "&chartContext=" + SafeEncode.forUriComponent(rxChartContext);
    request.setAttribute("prescriptionViewer", prescriber.getLoggedInProviderNo());
    request.setAttribute("prescriptionProgram", new io.github.carlos_emr.carlos.encounter.data.EctProgram(session)
            .prescriptionProgram(prescriber.getLoggedInProviderNo()));
%>




<%@ taglib uri="carlos" prefix="carlos" %>
Prescriptions
<div><source:cdsSourceFields demographicNo="${requestScope.demographicNo}" category="MedicationsAndTreatments"/></div>
<table width="100%" border="0" cellpadding="0" cellspacing="1" bgcolor="#C0C0C0">
    <tr class="title">
        <td>Start Date</td>
        <td>Prescription Details</td>
    </tr>
    <c:forEach var="prescription" items="${Prescriptions}">
        <tr>
            <td bgcolor="white">
                <c:if test="${prescription.expired}">
                    *
                </c:if>
                <c:out value="${PrescriptionDateLabels[prescription.id]}"/>
            </td>

            <%String styleColor = ""; %>
            <c:if test="${!prescription.expired && prescription.archived}">
                <%styleColor = "style=\"color:red;text-decoration: line-through;\"";%>
            </c:if>
            <c:if test="${prescription.expired && prescription.archived}">
                <%styleColor = "style=\"text-decoration: line-through;\"";%>
            </c:if>
            <c:if test="${!prescription.expired && !prescription.archived}">
                <%styleColor = "style=\"color:red;\"";%>
            </c:if>
            <td bgcolor="white">
                <caisirole:SecurityAccess accessName="prescription Write" accessType="access"
                                          providerNo="${carlos:forHtmlAttribute(requestScope.prescriptionViewer)}"
                                          demoNo="${carlos:forHtmlAttribute(param.demographicNo)}"
                                          programId="${carlos:forHtmlAttribute(requestScope.prescriptionProgram)}">
                    <a <%= styleColor%> target="_blank"
                                        href="<%= SafeEncode.forHtmlAttribute(request.getContextPath() + rxModulePath) %>/ViewStaticScript2?demographicNo=${carlos:forUriComponent(prescription.demographicId)}&regionalIdentifier=${carlos:forUriComponent(prescription.regionalIdentifier)}&cn=${carlos:forUriComponent(prescription.customName)}<c:if test="${prescription.demographicId eq requestScope.demographicNo}"><%= SafeEncode.forHtmlAttribute(rxChartQuery) %></c:if>">
                        ${carlos:forHtml(prescription.special)}
                    </a>
                </caisirole:SecurityAccess>

                <caisirole:SecurityAccess accessName="prescription Write" accessType="access"
                                          providerNo="${carlos:forHtmlAttribute(requestScope.prescriptionViewer)}"
                                          demoNo="${carlos:forHtmlAttribute(param.demographicNo)}"
                                          programId="${carlos:forHtmlAttribute(requestScope.prescriptionProgram)}"
                                          reverse="true">
                    <span <%= styleColor%> >${carlos:forHtml(prescription.special)}</span>
                </caisirole:SecurityAccess>
            </td>

        </tr>
    </c:forEach>
</table>
<c:if test="${sessionScope.caseManagementViewForm.prescipt_view!='all'}">
    <span style="text-decoration: underline;cursor:pointer;color: blue"
          onclick="document.caseManagementViewForm.prescipt_view.value='all';document.caseManagementViewForm.method.value='setPrescriptViewType';document.caseManagementViewForm.submit(); return false;">show all</span>
</c:if>
<c:if test="${sessionScope.caseManagementViewForm.prescipt_view=='all'}">
    <span style="text-decoration: underline;cursor:pointer;color: blue"
          onclick="document.caseManagementViewForm.prescipt_view.value='current';document.caseManagementViewForm.method.value='setPrescriptViewType';document.caseManagementViewForm.submit(); return false;">show current</span>
</c:if>
<br>
<span> *expired medications in blue,</span><span style="color:red">current medications in red </span>
