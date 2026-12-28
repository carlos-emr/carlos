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
    Displays the medication, dates, prescriber and indications for id. The action provides
    reviewedDrug after checking read access to its owner. The form editor uses the same record id.

    @since 2026-12-26
--%>
<%@page import="io.github.carlos_emr.carlos.commn.model.DrugReason" %>
<%@page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.DrugReasonDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.PartialDate" %>
<%@page import="io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.PartialDateDao" %>
<%@page import="io.github.carlos_emr.carlos.managers.CodingSystemManager" %>
<%@page import="io.github.carlos_emr.carlos.managers.PharmacyManager" %>


<%@page import="io.github.carlos_emr.carlos.commn.model.PharmacyInfo" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="java.text.SimpleDateFormat" %>
<%@page import="io.github.carlos_emr.carlos.rx.StaticScriptBean" %>
<%@page import="java.util.List" %>
<%@page import="org.apache.commons.lang3.StringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Drug, io.github.carlos_emr.carlos.utility.SpringUtils, io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao, io.github.carlos_emr.carlos.commn.dao.DemographicDao" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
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
%>

<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    ProviderDao providerDao = (ProviderDao) SpringUtils.getBean(ProviderDao.class);
    DemographicDao demographicDao = (DemographicDao) SpringUtils.getBean(DemographicDao.class);

    Drug drug = (Drug) request.getAttribute("reviewedDrug");
    Integer drugId = drug.getId();

    SimpleDateFormat dateTimeFormatter = new SimpleDateFormat("yyyy-MM-dd HH:mm");
    // A pick-up date saved without a time is stored at midnight and shows as the date alone, as on the static script.
    SimpleDateFormat dateOnlyFormatter = new SimpleDateFormat("yyyy-MM-dd");

    PartialDateDao partialDateDao = SpringUtils.getBean(PartialDateDao.class);
    DrugReasonDao drugReasonDao = SpringUtils.getBean(DrugReasonDao.class);

/**
 * Define value for the ProblemCode field.
 */
    CodingSystemManager codingSystemManager = SpringUtils.getBean(CodingSystemManager.class);
    List<DrugReason> drugReasonList = drugReasonDao.getReasonsForDrugID(drug.getId(), true);
    StringBuilder stringBuilder = null;

    for (DrugReason dr : drugReasonList) {
        String codeSystem = dr.getCodingSystem();
        String code = dr.getCode();
        String codeDescription = codingSystemManager.getCodeDescription(codeSystem, code);

        if (stringBuilder == null) {
            stringBuilder = new StringBuilder("");
        }

        if (codeDescription == null || codeDescription.isEmpty()) {
            codeDescription = dr.getComments();
        }

        stringBuilder.append(SafeEncode.forHtmlContent(codeDescription));

        if (codeSystem != null && !codeSystem.isEmpty() && code != null && !code.isEmpty()) {
            stringBuilder.append(" (");
            stringBuilder.append(SafeEncode.forHtmlContent(codeSystem));
            stringBuilder.append(":");
            stringBuilder.append(SafeEncode.forHtmlContent(code));
            stringBuilder.append(")");
        }

        if (drugReasonList.size() > 1) {
            stringBuilder.append("<br>");
        }
    }

    if (stringBuilder != null) {
        pageContext.setAttribute("ProblemCode", stringBuilder.toString());
    }

// Get the pharmacy information for this drug.
    PharmacyManager pharmacyManager = SpringUtils.getBean(PharmacyManager.class);
    PharmacyInfo pharmacy = null;
    if (drug.getPharmacyId() != null) {
        pharmacy = pharmacyManager.getPharmacy(loggedInInfo, drug.getPharmacyId());
    }
    pageContext.setAttribute("pharmacy", pharmacy);

%>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN">

<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath()%>/js/global.js"></script>
    <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
    <title><fmt:message key="oscarRx.DisplayRxRecord.title"/></title>
    <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/share/css/OscarStandardLayout.css">
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
    <style>
        .label {
            font-weight: bold;
        }
    </style>
    <script>

        function updateForm() {
            popup(250, 500, '<%=request.getContextPath()%>/carlosrx/ViewUpdateForm?id=<%=drugId%>', '<%=drugId%>');
        }

        function popup(height, width, url, windowName) {
            return popup2(height, width, 0, 0, url, windowName);
        }


        function popup2(height, width, top, left, url, windowName) {
            var page = url;
            windowprops = "height=" + height + ",width=" + width + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=" + top + ",left=" + left;
            var popup = window.open(url, windowName, windowprops);
            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = self;
                }
            }
            popup.focus();
            return false;
        }


    </script>
    <style>
        :where(.rx-report, .rx-report-header) > tbody > tr > td { padding: 0; }
        .rx-report-header > tbody > tr > td { padding: 3px; }
    </style>
</head>


<body>
<table role="presentation" class="rx-report" style="width: 100%; height: 100%; border-spacing: 0">
    <tr>
        <td style="vertical-align: top">

            <table role="presentation" class="rx-report-header" style="width: 100%; border-spacing: 0; background-color: black">
                <tr>
                    <td class="Cell" style="width: 66%; text-align: left">
                        <div style="color:white;margin-left:5px;" class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formDetailResults"/></div>
                    </td>
                    <td style="text-align: right">
                        <input type="button" value="<fmt:message key="global.btnClose"/>" onClick="window.close()"/>
                        <input type="button" value="<fmt:message key="global.btnPrint"/>" onClick="window.print()"/>
                    </td>
                </tr>
            </table>

            <br/>

            <table role="presentation" style="width:100%">
                <tr>
                    <td class="label">Provider:</td>
                    <td><%= SafeEncode.forHtmlContent(drug.getCdsCurrentness() == null
                            ? providerDao.getProviderName(drug.getProviderNo())
                            : drug.getOutsideProviderName() == null ? "Unknown source prescriber" : drug.getOutsideProviderName()) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Patient:</td>
                    <td><%= SafeEncode.forHtmlContent(demographicDao.getDemographic("" + drug.getDemographicId()).getDisplayName()) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Drug Name:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getDrugName())) %>
                    </td>
                </tr>
                <% if (drug.getBrandName() != null && !drug.getBrandName().equalsIgnoreCase("null")) { %>
                <tr>
                    <td class="label">Brand Name:</td>
                    <td><%= SafeEncode.forHtmlContent(drug.getBrandName())%>
                    </td>
                </tr>
                <%}%>
                <% if (drug.getCustomName() != null && !drug.getCustomName().equalsIgnoreCase("null")) { %>
                <tr>
                    <td class="label">Drug Name:</td>
                    <td><%= SafeEncode.forHtmlContent(drug.getCustomName())%>
                    </td>
                </tr>
                <%}%>
                <tr style="height:15px">

                </tr>
                <% String precision = partialDateDao.getFormat(PartialDate.DRUGS, drug.getId(), PartialDate.DRUGS_STARTDATE);
                   boolean partial = UniqueMedicationList.partialDate(precision);
                   java.util.Date recordedEnd = UniqueMedicationList.recordedEnd(drug, partial); %>
                <tr>
                    <td class="label">Rx Date:</td>
                    <td><% if (UniqueMedicationList.recordedStart(drug, partial) != null) { %>
                        <carlos:encode value='<%= partialDateDao.getDatePartial(drug.getRxDate(), precision) %>' context="html"/>
                    <% } else { %><fmt:message key="WriteScript.msgUnknown"/><% } %></td>
                </tr>
                <tr>
                    <td class="label">Rx End Date:</td>
                    <td><% if (recordedEnd != null) { %>
                        <carlos:encode value='<%= UtilDateUtilities.DateToString(recordedEnd) %>' context="html"/>
                        <% if (UniqueMedicationList.uncertainDuration(drug)) { %>
                            &middot; <fmt:message key="oscarRx.timeline.durationUnknown"/>
                        <% } %>
                    <% } else { %><fmt:message key="WriteScript.msgUnknown"/><% } %></td>
                </tr>
                <tr>
                    <td class="label">Written Date:</td>
                    <td><% if (UniqueMedicationList.recordedDate(drug.getWrittenDate()) != null) { %>
                        <carlos:encode value='<%= partialDateDao.getDatePartial(drug.getWrittenDate(), PartialDate.DRUGS, drug.getId(), PartialDate.DRUGS_WRITTENDATE) %>' context="html"/>
                    <% } else { %><fmt:message key="WriteScript.msgUnknown"/><% } %></td>
                </tr>
                <tr>
                    <td class="label">Create Date:</td>
                    <td><%= dateTimeFormatter.format(drug.getCreateDate()) %>
                    </td>
                </tr>
                <tr style="height:15px">

                </tr>
                <tr>
                    <td class="label">Preferred Pharmacy:</td>
                    <td>
                        <%= SafeEncode.forHtmlContent(pharmacy == null ? null : pharmacy.getName()) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">ATC:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getAtc())) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">DIN:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getRegionalIdentifier())) %>
                    </td>
                </tr>
                <tr style="height:15px">

                </tr>
                <tr>
                    <td class="label">Rx Text:</td>
                    <td><%= SafeEncode.forHtmlContent(drug.getSpecial())%>
                    </td>
                </tr>
                <tr>
                    <td class="label">Special Instructions:</td>
                    <td><%= SafeEncode.forHtmlContent(drug.getSpecialInstruction())%>
                    </td>
                </tr>
                <tr>
                    <td class="label">Dosage:</td>
                    <td><%= SafeEncode.forHtmlContent(drug.getDosageDisplay()) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Frequency:</td>
                    <td><%= SafeEncode.forHtmlContent(drug.getFreqCode()) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Duration:</td>
                    <td><%= SafeEncode.forHtmlContent(drug.getDuration()) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Duration Unit:</td>
                    <td><%= SafeEncode.forHtmlContent(drug.getDurUnit()) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Quantity:</td>
                    <td><%= SafeEncode.forHtmlContent(drug.getQuantity()) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Repeats:</td>
                    <td><%= SafeEncode.forHtmlContent(drug.getRepeat() != null ? String.valueOf(drug.getRepeat()) : null) %>
                    </td>
                </tr>
                <tr style="height:15px">

                </tr>
                <tr>
                    <td class="label">Refill Duration:</td>
                    <td><%=drug.getRefillDuration() != null ? drug.getRefillDuration() : "" %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Refill Quantity:</td>
                    <td><%= drug.getRefillQuantity() != null ? drug.getRefillQuantity() : "" %>
                    </td>
                </tr>
                <tr style="height:15px">

                </tr>
                <tr>
                    <td class="label">Dispense Interval:</td>
                    <td><%= SafeEncode.forHtmlContent(drug.getDispenseInterval()) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Pickup Date/Time:</td>
                    <td><%=drug.getPickUpDateTime() != null ? (StaticScriptBean.hasPickupTime(drug.getPickUpDateTime()) ? dateTimeFormatter : dateOnlyFormatter).format(drug.getPickUpDateTime()) : ""%>
                    </td>
                </tr>
                <tr>
                    <td class="label">Unit:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getUnit())) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Method:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getMethod())) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Route:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getRoute())) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Form:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getDrugForm())) %> &nbsp; (<button type="button"
                                                                                      onClick="updateForm();return false;"><fmt:message key="global.update"/></button>)
                    </td>
                </tr>
                <tr>
                    <td class="label">Strength:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getDosage())) %>
                    </td>
                </tr>
                <% if (drug.getUnitName() != null && !drug.getUnitName().equalsIgnoreCase("null")) { %>
                <tr>
                    <td class="label">Strength:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getUnitName())) %>
                    </td>
                </tr>
                <%}%>
                <tr style="height:15px">

                </tr>
                <tr>
                    <td class="label">Long Term:</td>
                    <td>
                        <% if (drug.getLongTerm() == null) { %>
                        <fmt:message key="WriteScript.msgUnset"/>
                        <% } else if (drug.getLongTerm()) { %>
                        <fmt:message key="WriteScript.msgYes"/>
                        <% } else { %>
                        <fmt:message key="WriteScript.msgNo"/>
                        <% } %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Short Term:</td>
                    <td><%= drug.getShortTerm() != null ? drug.getShortTerm() : "" %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Past Medication:</td>
                    <td>
                        <% if (drug.getPastMed() == null) { %>
                        <fmt:message key="WriteScript.msgUnset"/>
                        <% } else if (drug.getPastMed()) { %>
                        <fmt:message key="WriteScript.msgYes"/>
                        <% } else { %>
                        <fmt:message key="WriteScript.msgNo"/>
                        <% } %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Patient Compliance:</td>
                    <td>
                        <% if (drug.getPatientCompliance() == null) { %>
                        <fmt:message key="WriteScript.msgUnset"/>
                        <% } else if (drug.getPatientCompliance()) { %>
                        <fmt:message key="WriteScript.msgYes"/>
                        <% } else { %>
                        <fmt:message key="WriteScript.msgNo"/>
                        <% } %>
                    </td>

                </tr>
                <tr>
                    <td class="label">Last Refill:</td>
                    <td><%= drug.getLastRefillDate() != null ? dateTimeFormatter.format(drug.getLastRefillDate()) : "" %>
                    </td>
                </tr>
                <tr>
                    <td class="label">eTreatment:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getETreatmentType())) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Status:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getRxStatus())) %>
                    </td>
                </tr>
                <%if (drug.getOutsideProviderName() != null || drug.getOutsideProviderOhip() != null) { %>
                <tr style="height:15px">

                </tr>
                <tr>
                    <td class="label">Outside Provider Name:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getOutsideProviderName())) %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Outside Provider OHIP:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getOutsideProviderOhip())) %>
                    </td>
                </tr>
                <% } %>
                <%if (drug.getArchivedDate() != null || drug.getArchivedReason() != null) { %>
                <tr style="height:15px">

                </tr>
                <tr>
                    <td class="label">Archived Date:</td>
                    <td><%=drug.getArchivedDate() != null ? dateTimeFormatter.format(drug.getArchivedDate()) : "" %>
                    </td>
                </tr>
                <tr>
                    <td class="label">Archived Reason:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getArchivedReason())) %>
                    </td>
                </tr>
                <% } %>

                <tr>
                    <td class="label">Protocol Reference:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getProtocol())) %>
                    </td>
                </tr>


                <tr>
                    <td class="label" style="vertical-align:top;">Prior Prescription Reference:</td>
                    <td><%= SafeEncode.forHtmlContent(StringUtils.trimToEmpty(drug.getPriorRxProtocol())) %>
                    </td>
                </tr>


                <% if (drug.getCdsCurrentness() != null) { %>
                <tr>
                    <td class="label">Imported medication state:</td>
                    <td><%= SafeEncode.forHtmlContent(drug.getCdsCurrentness()) %></td>
                </tr>
                <% } %>
                <tr>
                    <td class="label">Non Authorative:</td>
                    <td><%= SafeEncode.forHtmlContent(drug.getCdsCurrentness() != null && drug.getNonAuthoritative() == null
                            ? "Unknown" : drug.isNonAuthoritative().toString()) %>
                    </td>
                </tr>

                <tr>
                    <td class="label">Substitution Not Allowed:</td>
                    <td><%= drug.getCdsCurrentness() != null && drug.getNoSubs() == null ? "Unknown" : Boolean.toString(drug.isNoSubs()) %>
                    </td>
                </tr>

                <tr>
                    <td class="label">Problem Code:</td>
                    <td>
                        ${ ProblemCode }
                    </td>
                </tr>
                <tr style="height:15px">

                </tr>
                <tr>
                    <td class="label">Comment:</td>
                    <td style="white-space: pre-wrap"><%= SafeEncode.forHtmlContent(drug.getComment()) %>
                    </td>
                </tr>
            </table>

            <br/>

            <%--
            Unused Items

            ID: <%= drug.getId()%><br>
            Audit: <%= SafeEncode.forHtmlContent(drug.getAuditString())%><br>
            Full: <%= SafeEncode.forHtmlContent(drug.getFullOutLine())%><br>
            Position: <%= drug.getPosition()%><br>
            Start Date Unknown: <%= drug.getStartDateUnknown()%><br>
            Script No: <%= drug.getScriptNo()%><br>
            hide for cpp: <%= drug.getHideFromCpp() %><br>
            GCN: <%= SafeEncode.forHtmlContent(drug.getGcnSeqNo())%><br>
            Gen Name: <%= SafeEncode.forHtmlContent(drug.getGenericName())%><br>
            Min: <%= drug.getTakeMin()%><br>
            Max: <%= drug.getTakeMax()%><br>
             --%>

        </td>
    </tr>
</table>
</body>
</html>
