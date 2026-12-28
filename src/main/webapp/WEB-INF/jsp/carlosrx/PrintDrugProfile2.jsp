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
    Prints a medication summary for the authorised Rx patient. The show filter selects the profile
    and ids limits it to the selected medications. Includes patient and prescriber details.

    @since 2026-12-26
--%>
<%@ page import="io.github.carlos_emr.carlos.commn.ISO36612" %>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.MedicationTimeline" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList" %>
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
    pageContext.setAttribute("profileProvince", ISO36612.forAddress(patient.getProvince()));
%>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.DrugDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.PartialDateDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.PartialDate" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Drug" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Allergy" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%
    String show = request.getParameter("show");
    String ids = request.getParameter("ids");
    java.util.Set<Integer> idFilter = new java.util.HashSet<>();
    String selectedIds = "";
    if (ids != null) {
        try {
            for (String id : ids.split(",", -1)) idFilter.add(Integer.valueOf(id));
        } catch (NumberFormatException e) {
            response.sendError(400);
            return;
        }
        selectedIds = "&amp;ids=" + SafeEncode.forUriComponent(ids);
    }
    // A selection can span current and archived prescriptions. Only an explicit Current
    // filter should narrow that selection. An unfiltered profile still opens on Current.
    boolean showAll = "all".equals(show) || (show == null && !idFilter.isEmpty());
    // Keep each dose. The unique-prescriptions lookup collapses rows with the same GCN.
    DrugDao drugDao = SpringUtils.getBean(DrugDao.class);
    PartialDateDao partialDates = SpringUtils.getBean(PartialDateDao.class);
    java.util.List<Drug> drugs = drugDao.findByDemographicIdOrderByDate(bean.getDemographicNo(), showAll ? null : Boolean.FALSE);
    drugs = io.github.carlos_emr.carlos.prescript.data.RxMedicationReview.complete(
            io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request),
            bean.getDemographicNo(), drugs, chart -> drugDao.findByDemographicIdOrderByDate(chart, showAll ? null : Boolean.FALSE));
%>

<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <title><fmt:message key="carlosrx.print.profile"/></title>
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
            <fmt:message key="carlosrx.print.profile"/>
            <button type="button" onclick="window.close()"><fmt:message key="global.btnClose"/></button>
        </header>
        <main class="rx-workspace">
            <section class="rx-stage">
                <div class="rx-sheet">
                    <table>
                        <thead>
                            <tr><th colspan="4">
                                <span><fmt:formatDate value="<%= new java.util.Date() %>" pattern="yyyy-MM-dd"/></span>
                                ${carlos:forHtmlContent(profilePatient.firstName)} ${carlos:forHtmlContent(profilePatient.surname)}
                                <c:if test="${not empty profilePatient.DOB}">
                                    &nbsp; <fmt:message key="RxPreview.msgDOB"/> <fmt:formatDate value="${profilePatient.DOB}" pattern="yyyy-MM-dd"/>
                                </c:if>
                            </th></tr>
                            <tr><th colspan="4">
                                <fmt:message key="encounter.NavBar.Medications"/> ·
                                <% if (showAll) { %><fmt:message key="SearchDrug.msgShowAll"/>
                                <% } else { %><fmt:message key="SearchDrug.msgShowCurrent"/><% } %>
                                <% if (!idFilter.isEmpty()) { %>
                                    · <fmt:message key="carlosrx.print.selected"/>
                                <% } %>
                            </th></tr>
                        </thead>
                        <tbody>
                            <tr><td colspan="4" class="rx-summary">
                                ${carlos:forHtmlContent(profilePatient.address)} ${carlos:forHtmlContent(profilePatient.city)}
                                ${carlos:forHtmlContent(profileProvince)} ${carlos:forHtmlContent(profilePatient.postal)}
                                <br><fmt:message key="SearchDrug.sexText"/> ${carlos:forHtmlContent(profilePatient.sex)}
                                &nbsp; <fmt:message key="report.reportactivepatientlist.msgHIN"/> ${carlos:forHtmlContent(profilePatient.hin)}
                                &nbsp; <fmt:message key="rourkeExport.user"/> ${carlos:forHtmlContent(sessionScope.userfirstname)} ${carlos:forHtmlContent(sessionScope.userlastname)}
                            </td></tr>
                            <% if (RxRequestedPatientAccess.resolveAuthorised(request, "_allergy", "r") != null) {
                                java.util.StringJoiner allergies = new java.util.StringJoiner("; ");
                                for (Allergy allergy : io.github.carlos_emr.carlos.carlosrx.CarlosRxAllergyWrite.summary(
                                        io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request),
                                        bean.getDemographicNo(), patient.getActiveAllergies())) {
                                    String reaction = allergy.getReaction();
                                    allergies.add(allergy.getDescription() + (reaction == null || reaction.isBlank() ? "" : " (" + reaction + ")"));
                                }
                                if (allergies.length() > 0) { %>
                            <tr><td colspan="4" class="rx-summary">
                                <b><fmt:message key="encounter.oscarConsultationRequest.consultationFormPrint.msgAllergies"/></b>
                                <carlos:encode value='<%= allergies.toString() %>' context="html"/>
                            </td></tr>
                            <% }} %>
                            <tr>
                                <th scope="col"><fmt:message key="SearchDrug.msgRxDate"/></th>
                                <th scope="col"><fmt:message key="SearchDrug.msgPrescription"/></th>
                                <th scope="col"><fmt:message key="chartspace.chartSpace.medLongTerm"/></th>
                                <th scope="col"><fmt:message key="dms.documentList.msgStatus"/></th>
                            </tr>
                            <% boolean any = false;
                               boolean omittedSelection = false;
                               for (Drug drug : drugs) {
                                   if (!idFilter.isEmpty() && !idFilter.contains(drug.getId())) continue;
                                   if (MedicationTimeline.isVoidedOrSuperseded(drug)) {
                                       omittedSelection = !idFilter.isEmpty();
                                       continue;
                                   }
                                   any = true;
                                   String precision = partialDates.getFormat(PartialDate.DRUGS, drug.getId(), PartialDate.DRUGS_STARTDATE);
                                   boolean partial = UniqueMedicationList.partialDate(precision);
                                   boolean unknownStart = UniqueMedicationList.recordedStart(drug, partial) == null;
                                   boolean active = UniqueMedicationList.isActive(drug);
                                   String importedStatus = drug.getCdsCurrentness();
                                   java.util.Date statusDate = UniqueMedicationList.profileStatusDate(drug, partial);
                            %>
                            <tr>
                                <td class="rx-date">
                                    <% if (unknownStart) { %><fmt:message key="WriteScript.msgUnknown"/>
                                    <% } else { %>
                                        <carlos:encode value='<%= partialDates.getDatePartial(drug.getRxDate(), precision) %>' context="html"/>
                                    <% } %>
                                </td>
                                <td>
                                    <a<% if (Integer.valueOf(bean.getDemographicNo()).equals(drug.getDemographicId()) && !Boolean.TRUE.equals(drug.isCustomNote())) { %> href="${pageContext.request.contextPath}/carlosrx/ViewStaticScript2?demographicNo=<%= bean.getDemographicNo() %>&amp;regionalIdentifier=<carlos:encode value='<%= drug.getRegionalIdentifier() %>' context="uriComponent"/>&amp;cn=<carlos:encode value='<%= drug.getCustomName() %>' context="uriComponent"/>&amp;bn=<carlos:encode value='<%= drug.getBrandName() %>' context="uriComponent"/>"<% } %>>
                                        <carlos:encode value='<%= Drug.getFullOutLine(UniqueMedicationList.displayText(drug)).replace(";", " ") %>' context="html"/>
                                    </a>
                                </td>
                                <td class="rx-term"><% if (drug.isLongTerm()) { %><fmt:message key="chartspace.chartSpace.medLongTerm"/><% } %></td>
                                <td>
                                    <% if (drug.isArchived()) { %><fmt:message key="carlosrx.print.archived"/>
                                    <% } else if ("SUSPENDED".equals(importedStatus)) { %><fmt:message key="WriteScript.msgRxStatus.Suspended"/>
                                    <% } else if ("NEW".equals(importedStatus)) { %><fmt:message key="WriteScript.msgRxStatus.New"/>
                                    <% } else if ("CURRENT".equals(importedStatus)) { %><fmt:message key="SearchDrug.msgShowCurrent"/>
                                    <% } else if ("HISTORICAL".equals(importedStatus)) { %><fmt:message key="SearchDrug.msgInactive"/>
                                    <% } else if (importedStatus != null) { %><fmt:message key="WriteScript.msgUnknown"/>
                                    <% } else if (drug.isCustomNote()) { %>&mdash;
                                    <% } else if (UniqueMedicationList.uncertainStatus(drug, partial)) { %><fmt:message key="WriteScript.msgUnknown"/>
                                    <% } else if (!active) { %><fmt:message key="SearchDrug.msgInactive"/>
                                        <% if (statusDate != null) { %> · <fmt:message key="WriteScript.endDate"/><% } %>
                                    <% } else if (drug.isLongTerm()) { %><fmt:message key="SearchDrug.msgShowCurrent"/>
                                        <% if (statusDate != null) { %> · <fmt:message key="WriteScript.endDate"/><% } %>
                                    <% } else if (statusDate == null && (unknownStart || partial)) { %>&mdash;
                                    <% } else if (statusDate == null) { %><fmt:message key="carlosrx.print.noDate"/>
                                    <% } else { %><fmt:message key="carlosrx.print.until"/><% } %>
                                    <% if (statusDate != null) { %><fmt:formatDate value="<%= statusDate %>" pattern="yyyy-MM-dd"/><% } %>
                                </td>
                            </tr>
                            <% } if (omittedSelection) { %>
                            <tr><td colspan="4" class="rx-summary" role="alert"><fmt:message key="carlosrx.print.omittedSelection"/></td></tr>
                            <% } if (!any) { %>
                            <tr><td colspan="4"><fmt:message key="carlosrx.print.noDrugs"/></td></tr>
                            <% } %>
                        </tbody>
                    </table>
                </div>
            </section>
            <aside>
                <div class="rx-switch">
                    <a href="${pageContext.request.contextPath}/carlosrx/ViewPrintDrugProfile2?show=current&amp;demographicNo=<%= bean.getDemographicNo() %><%= selectedIds %>" <%= showAll ? "" : "aria-current='page'" %>><fmt:message key="SearchDrug.msgShowCurrent"/></a>
                    <a href="${pageContext.request.contextPath}/carlosrx/ViewPrintDrugProfile2?show=all&amp;demographicNo=<%= bean.getDemographicNo() %><%= selectedIds %>" <%= showAll ? "aria-current='page'" : "" %>><fmt:message key="SearchDrug.msgShowAll"/></a>
                </div>
                <% if (idFilter.isEmpty() && !showAll) { %>
                    <p><fmt:message key="carlosrx.print.doses"/></p>
                <% } %>
                <button type="button" class="primary" onclick="window.print()"><fmt:message key="ViewScript.msgPrint"/></button>
                <button type="button" onclick="window.close()"><fmt:message key="global.btnClose"/></button>
            </aside>
        </main>
    </body>
</html>
