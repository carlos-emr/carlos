<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
<%--
    Shows the print history for scriptNo in the current Rx patient context, including patient
    identification and the recorded print details.

    @since 2026-12-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPatientData" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_rx" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_rx");%>
</security:oscarSec>
<%
    if (!authed) return;
    RxSessionBean bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
    if (bean == null || !bean.isValid()) {
        response.sendRedirect("error.html");
        return;
    }
    RxPatientData.Patient patient = RxSessionBeanResolver.resolvePatient(request, bean.getDemographicNo());
    if (patient == null || patient.getDemographicNo() != bean.getDemographicNo()) {
        response.sendRedirect("error.html");
        return;
    }
    pageContext.setAttribute("profilePatient", patient);
%>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%
    String scriptNo = request.getParameter("scriptNo");
    RxPrescriptionData.Prescription prescription = null;
    // Only a prescription returned for the authorised patient can supply the print history.
    for (RxPrescriptionData.Prescription candidate : patient.getPrescribedDrugScripts()) {
        if (scriptNo != null && scriptNo.equals(candidate.getScript_no())) {
            prescription = candidate;
            break;
        }
    }
    if (prescription == null) {
        response.sendError(404);
        return;
    }
    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
    Provider original = providerDao.getProvider(prescription.getProviderNo());
%>

<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <title><fmt:message key="carlosrx.print.history"/></title>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico">
        <link rel="stylesheet" href="${pageContext.request.contextPath}/carlosrx/print/workspace.css">
        <script src="${pageContext.request.contextPath}/js/global.js"></script>
        <script src="${pageContext.request.contextPath}/carlosrx/js/rx-patient-context.js"
                data-demographic-no="<%= bean.getDemographicNo() %>"
                data-chart-context="<carlos:encode value='<%= io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext.token(request) %>' context="htmlAttribute"/>"></script>
    </head>
    <body>
        <div class="rx-person">
            <span>&#8478; ${carlos:forHtmlContent(profilePatient.surname)}, ${carlos:forHtmlContent(profilePatient.firstName)}</span>
            <c:if test="${not empty profilePatient.DOB}">
                <span><fmt:message key="RxPreview.msgDOB"/> <fmt:formatDate value="${profilePatient.DOB}" pattern="yyyy-MM-dd"/></span>
            </c:if>
        </div>
        <header class="rx-title">
            <fmt:message key="carlosrx.print.history"/>
            <button type="button" onclick="window.close()"><fmt:message key="global.btnClose"/></button>
        </header>
        <main class="rx-workspace">
            <section class="rx-stage">
                <div class="rx-sheet">
                    <table>
                        <thead>
                            <tr><th colspan="2">
                                <span><fmt:formatDate value="<%= new java.util.Date() %>" pattern="yyyy-MM-dd"/></span>
                                ${carlos:forHtmlContent(profilePatient.firstName)} ${carlos:forHtmlContent(profilePatient.surname)}
                                <c:if test="${not empty profilePatient.DOB}">
                                    &nbsp; <fmt:message key="RxPreview.msgDOB"/> <fmt:formatDate value="${profilePatient.DOB}" pattern="yyyy-MM-dd"/>
                                </c:if>
                            </th></tr>
                        </thead>
                        <tbody>
                            <tr>
                                <th scope="col"><fmt:message key="carlosrx.print.date"/></th>
                                <th scope="col"><fmt:message key="appointment.addappointment.msgProvider"/></th>
                            </tr>
                            <tr>
                                <td><fmt:formatDate value="<%= prescription.getPrintDate() %>" pattern="yyyy-MM-dd"/></td>
                                <td><carlos:encode value='<%= original == null ? prescription.getProviderNo() : original.getFormattedName() %>' context="html"/></td>
                            </tr>
                            <% for (String entry : java.util.Objects.toString(prescription.getDatesReprinted(), "").split(",")) {
                                if (entry.isBlank()) continue;
                                String[] fields = entry.split(";", 2);
                                String number = fields.length > 1 ? fields[1].trim() : "";
                                Provider reprintedBy = number.isBlank() ? null : providerDao.getProvider(number);
                            %>
                            <tr>
                                <td><carlos:encode value='<%= fields[0] %>' context="html"/></td>
                                <td><carlos:encode value='<%= reprintedBy == null ? number : reprintedBy.getFormattedName() %>' context="html"/></td>
                            </tr>
                            <% } %>
                        </tbody>
                    </table>
                </div>
            </section>
            <aside>
                <button type="button" class="primary" onclick="window.print()"><fmt:message key="ViewScript.msgPrint"/></button>
                <button type="button" onclick="window.close()"><fmt:message key="global.btnClose"/></button>
            </aside>
        </main>
    </body>
</html>
