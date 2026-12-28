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
    Preview2.jsp: prescription print preview.

    Purpose: renders the printable prescription for the current Rx session:
    clinic and practitioner header, patient block, drug lines and signature.
    ViewScript2.jsp loads it into its preview frame for printing.

    Features:
    - Reads the prescription from the request's per-patient RxSessionBean
      (RxSessionBeanResolver). With no bean for that patient the page redirects
      to error.html instead of rendering.
    - The prescription text and practitioner number are encoded for their
      context (html or htmlAttribute) (#3873). Some older clinic header fields
      are still written unencoded and need the same treatment.
    - The hidden rx_no_newlines field carries the plain-text prescription that
      ViewScript2.jsp copies into the encounter note when pasting to the eChart.

    Parameters:
    - scriptId: optional; the saved prescription to preview.

    Reached through the carlosrx/ViewPreview2 gate action (struts-prescription.xml).

    @since 2004-02-05
--%>
<%@ page import="io.github.carlos_emr.carlos.commn.ISO36612" %>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@page import="io.github.carlos_emr.carlos.prescript.data.RxPatientData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxReprintWorkspace" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="/WEB-INF/oscarProperties-tag.tld" prefix="oscar" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ page import="io.github.carlos_emr.carlos.providers.data.ProSignatureData" %>

<%@ page import="io.github.carlos_emr.*,
                 java.lang.*,
                 java.util.Date,
                 java.text.SimpleDateFormat,
                 io.github.carlos_emr.carlos.prescript.util.RxUtil,
                 org.springframework.web.context.WebApplicationContext,
                 org.springframework.web.context.support.WebApplicationContextUtils,
                 io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO,
                 io.github.carlos_emr.carlos.commn.model.UserProperty" %>

<!-- Classes needed for signature injection -->
<%@page import="io.github.carlos_emr.carlos.commn.model.*" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.ui.servlet.ImageRenderingServlet" %>
<!-- end -->
<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    String providerNo = loggedInInfo.getLoggedInProviderNo();
    RxPreviewSnapshot previewSnapshot = (RxPreviewSnapshot) request.getAttribute(RxPreviewSnapshot.REQUEST_ATTRIBUTE);
    String rx_enhance = CarlosProperties.getInstance().getProperty("rx_enhance");
    RxSessionBean bean = null;
%>

<%@page import="io.github.carlos_emr.carlos.web.PrescriptionQrCodeUIBean" %>
<%@ page import="io.github.carlos_emr.carlos.managers.DemographicManager" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="java.util.Objects" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxProviderData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData" %>
<%@ page import="io.github.carlos_emr.carlos.prescript.data.RxPharmacyData" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.DemographicExt" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.PharmacyInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.utility.PathValidationUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@ page import="java.io.File" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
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

<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
        <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
            <%--<script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>--%>
            <%--<script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/prototype.js"></script>--%>
            <%--<script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/Oscar.js"></script>--%>
        <title><fmt:message key="RxPreview.title"/></title>
        <fmt:message key="dms.incomingDocs.page" var="pageLabel"/>
        <fmt:message key="dms.incomingDocs.of" var="ofLabel"/>
        <style media="print">
            .noprint {
                display: none;
            }

            @page {
                margin: 10mm;
                @bottom-center {
                    content: "${carlos:forCssString(pageLabel)} " counter(page) " ${carlos:forCssString(ofLabel)} " counter(pages);
                    font: 9pt Arial, sans-serif;
                }
            }

            body { margin: 0; }
            #pwTable {
                overflow-wrap: anywhere;
                width: 400px;
                height: 500px;
                border: 2px outset gray;
                border-collapse: collapse;
            }
            :where(#pwTable) th, :where(#pwTable) td { padding: 10px; }
            .rxDetails .rx-contacts { height: 100px; }
            .rxDetails tr:first-child th:first-child { width: 100px; }
            .rxDetails th[colspan] { height: 75px; }
            tfoot td { height: 25px; }
            tfoot tr:first-child td:first-child { width: 25%; }
            tfoot tr:first-child td:last-child { width: 75%; }
            tfoot td[colspan] { height: 55px; }
            #pharmInfo:not(:empty) { clear: both; margin-top: 4px; }
            #additNotes:empty {
                display: none;
            }

            /* Chromium only repeats table groups below a quarter of the printable height.
               Contact details and optional clinic material stay in the body, outside those groups. */
            #pwTable thead th {
                padding: 3px;
            }
            #pwTable .rxExtras,
            #pwTable .rxDetails {
                break-inside: avoid;
            }
            #pwTable .rxExtras img {
                max-width: 100%;
                height: auto;
            }
        </style>
        <style id="compactPrint" media="print and (max-height: 230mm)">
            /* Keep the page footer clear. The compact preflight in actions.js uses these margins. */
            @page { margin: 6mm 6mm 10mm; }
            #pwTable {
                width: 100%;
                height: auto;
                table-layout: fixed;
            }
            #pwTable .rxDetails tr {
                display: table-cell;
                vertical-align: top;
                width: 50%;
                border-bottom: 2px solid;
            }
            #pwTable .rxDetails th {
                display: block;
                width: auto;
                height: auto;
                border: none;
                padding: 3px;
            }
            /* Keep clinic and patient/pharmacy details in balanced columns. On A6 an
               oversized header can leave the first signed sheet without a medication. */
            #pwTable .rxDetails th, #pwTable .rxDetails th * {
                font-size: 10px;
                line-height: 1.1;
            }
            #pwTable .rxDetails tr:first-child th:first-child {
                float: left;
            }
            #halfLetterPrint img {
                width: 32px;
            }
            #pwTable .rxDetails span:not(.noprint) {
                display: block;
                float: none !important;
            }
            #pwTable .rxExtras td {
                padding: 2px;
            }
            #pwTable tfoot td {
                height: auto;
                padding: 1px 3px;
            }
            #pwTable tfoot td:has(#signature) {
                font-size: 0;
            }
            #signature {
                width: min(100%, 180px) !important;
                height: auto !important;
                aspect-ratio: 5 / 1;
            }
        </style>
        <style media="all">
            .rxDetails th { vertical-align: top; }
            tfoot tr, .rxExtras tr:has(#additNotes), .rx-promotion { vertical-align: bottom; }
            .rx-promotion { text-align: center; }

            #pwTable .rxExtras img[alt="qr_code"] {
                float: right;
                margin-left: 4px;
                width: min(42%, 170px);
            }

            html {
                overscroll-behavior: none;
            }

            * {
        font-family: Arial, "Helvetica Neue", Helvetica, sans-serif !important;
        font-size: 12px;
        -webkit-font-smoothing: antialiased;
        -moz-osx-font-smoothing: grayscale;
            }

            #fax-success {
                color: green;
            }

            th {
                border-bottom: 2px solid;
                text-align: left;
            }
        </style>
        <style id="paperSize" media="print"></style>
        <link rel="stylesheet" media="screen" href="${pageContext.request.contextPath}/carlosrx/print/preview.css">
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

<%-- Rx state is per patient (#3875): expose this request's bean where the page's EL expects it. --%>
<%-- No bean for the request's patient (none named and none open, a patient whose Rx is not open,
     or a malformed/conflicting demographicNo): redirect and stop here, before any scriptlet below
     dereferences the bean (#3908). --%>
<% { RxSessionBean rxResolvedBean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r"); if (rxResolvedBean != null) { pageContext.setAttribute("RxSessionBean", rxResolvedBean); } else { response.sendRedirect("error.html"); return; } } %>
        <c:if test="${empty RxSessionBean}">
            <% response.sendRedirect("error.html"); %>
        </c:if>
        <c:if test="${not empty pageScope.RxSessionBean}">
            <%
                // Directly access the RxSessionBean from the session
                bean = RxRequestedPatientAccess.resolveAuthorised(request, "_rx", "r");
                if (bean != null && !bean.isValid()) {
                    response.sendRedirect("error.html");
                    return; // Ensure no further JSP processing
                }
            %>
        </c:if>

    </head>
    <body>

    <%
        Date rxDate = null;
//String rePrint = request.getParameter("rePrint");
        // Reprint state is per patient (#3908): only a reprint loaded for the patient this request
        // resolved to renders here, never another open window's reprint.
        RxReprintWorkspace.Entry reprintEntry = previewSnapshot == null ? RxReprintWorkspace.findForRequest(request, session, bean.getDemographicNo()) : null;
        String rePrint = previewSnapshot != null
                ? ("true".equals(request.getParameter("rePrint")) ? "true" : "")
                : reprintEntry != null ? "true" : null;
        String reprintedBy = RxReprintWorkspace.reprintedBy(loggedInInfo);
        if ("true".equals(rePrint) && reprintedBy.isEmpty()) {
            response.sendError(500, "Incomplete prescription reprint details");
            return;
        }
        RxProviderData.Provider provider;
        String signingProvider;
        if (previewSnapshot != null || reprintEntry != null) {
            bean = previewSnapshot != null ? previewSnapshot.bean() : reprintEntry.bean();
            signingProvider = bean.getStashItem(0).getProviderNo();
            provider = new RxProviderData().getProvider(signingProvider);
            String ip = request.getRemoteAddr();
            //LogAction.addLog((String) session.getAttribute("user"), LogConst.UPDATE, LogConst.CON_PRESCRIPTION, String.valueOf(bean.getDemographicNo()), ip);
        } else {
            bean = (RxSessionBean) pageContext.findAttribute("RxSessionBean");

            rxDate = RxUtil.Today();
            rePrint = "";
            signingProvider = bean.getProviderNo();
            provider = new RxProviderData().getProvider(bean.getProviderNo());
        }

        // Keep the history visible without issuing a signed, scannable prescription.
        boolean hasVoidedOrder = java.util.Arrays.stream(bean.getStash()).anyMatch(line -> line.isVoidedOrSuperseded());

        // Saved rows are ordered by profile position. Match the fax header even for past dates.
        for (int idx = 0; idx < bean.getStashSize(); ++idx) {
            Date candidate = bean.getStashItem(idx).getRxDate();
            if (candidate != null && (rxDate == null || candidate.after(rxDate))) {
                rxDate = candidate;
            }
        }

        DemographicManager demographicManager = SpringUtils.getBean(DemographicManager.class);

        RxPatientData.Patient patient = RxPatientData.getPatient(loggedInInfo, bean.getDemographicNo());
        String patientAddress = patient.getAddress() == null ? "" : patient.getAddress();
        String patientCity = patient.getCity() == null ? "" : patient.getCity();
        String patientProvince = patient.getProvince() == null ? "" : ISO36612.forAddress(patient.getProvince());
        String patientPostal = patient.getPostal() == null ? "" : patient.getPostal();
        String patientPhone = patient.getPhone() == null ? "" : patient.getPhone();
        String patientHin = patient.getHin() == null ? "" : patient.getHin();


        RxPrescriptionData.Prescription rx = null;
        int i;
        ProSignatureData sig = new ProSignatureData();
        boolean hasSig = sig.hasSignature(signingProvider);
        String doctorName = "";
        if (hasSig) {
            doctorName = sig.getSignature(signingProvider);
        } else {
            doctorName = (provider.getFirstName() + ' ' + provider.getSurname());
        }

//doctorName = doctorName.replaceAll("\\d{6}","");
//doctorName = doctorName.replaceAll("\\-","");

        if ("true".equalsIgnoreCase(CarlosProperties.getInstance().getProperty("FIRST_NATIONS_MODULE"))) {
            // Addition of First Nations Band Number to prescriptions
            DemographicExt demographicExtStatusNum = demographicManager.getDemographicExt(loggedInInfo, bean.getDemographicNo(), "statusNum");
            DemographicExt demographicExtBandName = null;
            DemographicExt demographicExtBandFamily = null;
            DemographicExt demographicExtBandFamilyPosition = null;
            String bandNumber = "";
            String bandName = "";
            String bandFamily = "";
            String bandFamilyPosition = "";

            if (demographicExtStatusNum != null) {
                bandNumber = demographicExtStatusNum.getValue();
            }

            if (bandNumber == null) {
                bandNumber = "";
            }

            // if band number is empty try the alternate composite.
            if (bandNumber.isEmpty()) {

                demographicExtBandName = demographicManager.getDemographicExt(loggedInInfo, bean.getDemographicNo(), "fNationCom");
                demographicExtBandFamily = demographicManager.getDemographicExt(loggedInInfo, bean.getDemographicNo(), "fNationFamilyNumber");
                demographicExtBandFamilyPosition = demographicManager.getDemographicExt(loggedInInfo, bean.getDemographicNo(), "fNationFamilyPosition");

                if (demographicExtBandName != null) {
                    bandName = demographicExtBandName.getValue();
                }

                if (demographicExtBandFamily != null) {
                    bandFamily = demographicExtBandFamily.getValue();
                }

                if (demographicExtBandFamilyPosition != null) {
                    bandFamilyPosition = demographicExtBandFamilyPosition.getValue();
                }

                if (bandName == null) {
                    bandName = "";
                }

                if (bandFamily == null) {
                    bandFamily = "";
                }

                if (bandFamilyPosition == null) {
                    bandFamilyPosition = "";
                }

                StringBuilder bandNumberString = new StringBuilder();

                if (!bandName.isEmpty()) {
                    bandNumberString.append(bandName);
                }

                if (!bandFamily.isEmpty()) {
                    bandNumberString.append("-" + bandFamily);
                }

                if (!bandFamilyPosition.isEmpty()) {
                    bandNumberString.append("-" + bandFamilyPosition);
                }

                bandNumber = bandNumberString.toString();
            }

            pageContext.setAttribute("bandNumber", bandNumber);
        }

        CarlosProperties props = CarlosProperties.getInstance();

        String pracNo = provider.getPractitionerNo();
        String pharmaFax = "";
        String pharmaFax2 = "";
        String pharmaName = "";
        RxPharmacyData pharmacyData = new RxPharmacyData();
        PharmacyInfo pharmacy;
        String pharmacyId = request.getParameter("pharmacyId");

        // viewScript builds this iframe URL with pharmacyId= EMPTY when the patient
        // has no preferred pharmacy, so a blank value must mean "no pharmacy" here -
        // it used to fall through to Integer.parseInt("") and 500 the whole preview.
        if (pharmacyId != null && !pharmacyId.isBlank() && !"null".equalsIgnoreCase(pharmacyId)) {
            pharmacy = pharmacyData.getPharmacy(pharmacyId);
            if (pharmacy != null) {
                pharmaFax = pharmacy.getFax();
                pharmaFax2 = "<fmt:message key='RxPreview.msgFax'/>" + ": " + pharmacy.getFax();
                pharmaName = pharmacy.getName();
            }
        }

        String patientDOBStr = RxUtil.DateToString(patient.getDOB(), "MMM d, yyyy");
        String clinicDisplayName = provider.getClinicName().replaceAll("\\(\\d{6}\\)", "");
        boolean showPatientDOB = false;

//check if user prefer to show dob in print
        WebApplicationContext ctx = WebApplicationContextUtils.getRequiredWebApplicationContext(request.getSession().getServletContext());
        UserPropertyDAO userPropertyDAO = (UserPropertyDAO) ctx.getBean(UserPropertyDAO.class);
        UserProperty prop = userPropertyDAO.getProp(signingProvider, UserProperty.RX_SHOW_PATIENT_DOB);
        if (prop != null && prop.getValue().equalsIgnoreCase("yes")) {
            showPatientDOB = true;
        }
        String printReview = previewSnapshot == null ? "" : previewSnapshot.printReview();
    %>
    <form action="${pageContext.request.contextPath}/form/formname" method="post" id="preview2Form"
          data-print-review="<carlos:encode value='<%= printReview %>' context="htmlAttribute"/>"
          data-script-id="<carlos:encode value='<%= bean.getStashSize() > 0 ? bean.getStashItem(0).getScript_no() : "" %>' context="htmlAttribute"/>">
        <input type="hidden" name="demographic_no" value="<%=bean.getDemographicNo()%>"/>
        <input type="hidden" name="previewReview" value="<carlos:encode value='<%= printReview %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="previewSignatureId" value=""/>
        <input type="hidden" name="previewCommentHash" value=""/>
                    <table id="pwTable">
                        <thead>
                            <% if (hasVoidedOrder) { %>
                            <tr><th colspan="2" id="voidedOrder" role="alert"><fmt:message key="carlosrx.print.voidedOrder"/></th></tr>
                            <% } %>
                            <tr>
                                <th colspan="2">
                                    <span style="float:right"><%= RxUtil.DateToString(rxDate, "MMMM d, yyyy", request.getLocale()) %></span>
                                    <carlos:encode value='<%= patient.getFirstName() %>' context="html"/> <carlos:encode value='<%= patient.getSurname() %>' context="html"/>
                                    <c:if test="${empty infirmaryView_programAddress}">
                                        <br><span id="printClinicName"><carlos:encode value='<%= clinicDisplayName %>' context="html"/></span>
                                    </c:if>
                                </th>
                            </tr>
                        </thead>
                        <tbody class="rxDetails">
                        <tr>
                            <th scope="col">
                                <button type="button" id="halfLetterPrint" disabled title="Print in a half letter size paper"
                                        style="border:0;background:transparent;padding:0;cursor:pointer"
                                        onclick="<%= SafeEncode.forHtmlAttribute("parent.printHalfLetter('" + ("true".equalsIgnoreCase(rePrint) ? "rePrint" : "print") + "', this.form.dataset.scriptId)") %>">
                                    <img src="${pageContext.request.contextPath}/images/rx.gif" alt="Print prescription on half-letter paper"/>
                                </button>
                                <%
                                    String clinicTitle = clinicDisplayName + "<br>";
                                    clinicTitle += provider.getClinicAddress() + "<br>";
                                    clinicTitle += provider.getClinicCity() + "   " + provider.getClinicPostal();

                                    if (rx_enhance != null && rx_enhance.equals("true")) {
                                        SimpleDateFormat formatter = new SimpleDateFormat("yyyy/MM/dd");
                                        String patientDOB = patient.getDOB() == null ? "" : formatter.format(patient.getDOB());

                                        String docInfo = doctorName + "\n" + clinicDisplayName
                                                + "<fmt:message key='RxPreview.PractNo'/>" + pracNo
                                                + "\n" + provider.getClinicAddress() + "\n"
                                                + provider.getClinicCity() + "   "
                                                + provider.getClinicPostal() + "\n"
                                                + "<fmt:message key='RxPreview.msgTel'/>" + ": "
                                                + provider.getClinicPhone() + "\n"
                                                + "<fmt:message key='RxPreview.msgFax'/>" + ": "
                                                + provider.getClinicFax();

                                        String patientInfo = patient.getFirstName() + " "
                                                + patient.getSurname() + "\n"
                                                + patientAddress + "\n"
                                                + patientCity + "   "
                                                + patientPostal + "\n"
                                                + "<fmt:message key='RxPreview.msgTel'/>" + ": " + patientPhone
                                                + (patientDOB != null && !patientDOB.trim().equals("") ? "\n"
                                                + "<fmt:message key='RxPreview.msgDOB'/>" + ": " + patientDOB : "")
                                                + (!patientHin.trim().equals("") ? "\n" + "<fmt:message key='oscar.rx.hin'/>" + ": " + patientHin : "");
                                    }
                                %>
                                <input type="hidden" name="doctorName"
                                       value="<carlos:encode value='<%= doctorName %>' context="htmlAttribute"/>"/>
                                <c:choose>
                                    <c:when test="${empty infirmaryView_programAddress}">
                                        <%
                                            UserProperty phoneProp = userPropertyDAO.getProp(provider.getProviderNo(), "rxPhone");
                                            String finalPhone = provider.getClinicPhone();

                                            if (phoneProp != null && phoneProp.getValue().length() > 0) {
                                                finalPhone = phoneProp.getValue();
                                            }

                                            request.setAttribute("phone", finalPhone);
                                        %>
                                        <%-- clinicTitle joins its lines with <br>; the PDF wants real line breaks. This is a
                                             tag ATTRIBUTE, and the JSP spec unescapes "\\" to "\" inside attribute values, so the
                                             former replaceAll("(<br>)", "\\\n") reached Java as "\\n": a replacement string of
                                             backslash + n, which regex replacement reads as an escaped literal 'n'. Every <br>
                                             became the letter n and the faxed clinic header rendered as one glued line
                                             ("ClinicnAddressnCity"). A literal replace with a plain "\n" has no escaping layer
                                             to fall through. --%>
                                        <input type="hidden" name="clinicName"
                                               value="<carlos:encode value='<%= clinicTitle.replace("<br>", "\n") %>' context="htmlAttribute"/>"/>
                                        <input type="hidden" name="clinicPhone"
                                               value="<carlos:encode value='<%= finalPhone %>' context="htmlAttribute"/>"/>
                                        <input type="hidden" id="finalFax" name="clinicFax"
                                               value="<carlos:encode value='<%= provider.getClinicFax() %>' context="htmlAttribute"/>"/>
                                    </c:when>
                                    <c:otherwise>
                                        <%
                                            UserProperty phoneProp = userPropertyDAO.getProp(provider.getProviderNo(), "rxPhone");
                                            UserProperty faxProp = userPropertyDAO.getProp(provider.getProviderNo(), "faxnumber");

                                            String finalPhone = (String) session.getAttribute("infirmaryView_programTel");
                                            String finalFax = (String) session.getAttribute("infirmaryView_programFax");

                                            if (phoneProp != null && phoneProp.getValue().length() > 0) {
                                                finalPhone = phoneProp.getValue();
                                            }
                                            if (faxProp != null && faxProp.getValue().length() > 0) {
                                                finalFax = faxProp.getValue();
                                            }

                                            request.setAttribute("phone", finalPhone);
                                        %>
                                        <input type="hidden" name="clinicName"
                                               value="${carlos:forHtmlAttribute(infirmaryView_programAddress)}"/>
                                        <input type="hidden" name="clinicPhone" value="<%= SafeEncode.forHtmlAttribute(finalPhone) %>"/>
                                        <input type="hidden" id="finalFax" name="clinicFax"
                                               value="<carlos:encode value='<%= finalFax %>' context="htmlAttribute"/>"/>
                                    </c:otherwise>
                                </c:choose>
                                <input type="hidden" name="patientName"
                                       value="<%= SafeEncode.forHtmlAttribute(patient.getFirstName())+ " " +SafeEncode.forHtmlAttribute(patient.getSurname()) %>"/>
                                <input type="hidden" name="patientDOB"
                                       value="<carlos:encode value='<%= patientDOBStr %>' context="htmlAttribute"/>"/>
                                <input type="hidden" name="faxPharmacyId" value="<carlos:encode value='<%= pharmacyId %>' context="htmlAttribute"/>"/>
                                <input type="hidden" name="pharmaFax" value="<carlos:encode value='<%= pharmaFax %>' context="htmlAttribute"/>"/>
                                <input type="hidden" name="pharmaName" value="<carlos:encode value='<%= pharmaName %>' context="htmlAttribute"/>"/>
                                <input type="hidden" name="pracNo" value="<carlos:encode value='<%= pracNo %>' context="htmlAttribute"/>"/>
                                <input type="hidden" name="showPatientDOB" value="<%=showPatientDOB%>"/>
                                <input type="hidden" name="pdfId" id="pdfId" value=""/>
                                <input type="hidden" name="patientAddress"
                                       value="<carlos:encode value='<%= patientAddress %>' context="htmlAttribute"/>"/>
                                <%
                                    int check = (patientCity.trim().length() > 0 ? 1 : 0) | (patientProvince.trim().length() > 0 ? 2 : 0);
                                    String patientCityPostal = String.format("%s%s%s %s",
                                            patientCity,
                                            check == 3 ? ", " : check == 2 ? "" : " ",
                                            patientProvince,
                                            patientPostal);
                                %>
                                <input type="hidden" name="patientCityPostal"
                                       value="<carlos:encode value='<%= patientCityPostal %>' context="htmlAttribute"/>"/>
                                <input type="hidden" name="patientHIN"
                                       value="<carlos:encode value='<%= patientHin %>' context="htmlAttribute"/>"/>
                                <input type="hidden" name="bandNumber" value="${carlos:forHtmlAttribute(bandNumber)}"/>
                                <input type="hidden" name="patientPhone"
                                       value="<fmt:message key="RxPreview.msgTel"/>: <carlos:encode value='<%= patientPhone %>' context="htmlAttribute"/>"/>
                                <input type="hidden" name="rxDate"
                                       value="<carlos:encode value='<%= RxUtil.DateToString(rxDate, "MMMM d, yyyy") %>' context="htmlAttribute"/>"/>
                                <input type="hidden" name="sigDoctorName"
                                       value="<carlos:encode value='<%= doctorName %>' context="htmlAttribute"/>"/>
                                <!--img src="img/prescript.gif" border="0"-->
                            </th>
                            <th id="rxContacts" class="rx-contacts">
                                <div id="clinicAddress">
                                <b><%= SafeEncode.forHtmlContent(doctorName) %>
                                </b><br>
                                <c:choose>
                                    <c:when test="${empty infirmaryView_programAddress}">
                                        <span class="noprint"><carlos:encode value='<%= clinicDisplayName %>' context="html"/><br></span>
                                        <%= SafeEncode.forHtmlContent(provider.getClinicAddress()) %><br>
                                        <%= SafeEncode.forHtmlContent(provider.getClinicCity()) %>&nbsp;&nbsp;<%= SafeEncode.forHtmlContent(provider.getClinicProvince()) %>&nbsp;&nbsp;
                                        <%= SafeEncode.forHtmlContent(provider.getClinicPostal()) %>
                                        <% if (provider.getPractitionerNo() != null && !provider.getPractitionerNo().equals("")) { %>
                                        <br><fmt:message key="RxPreview.PractNo"/>:<carlos:encode value='<%= provider.getPractitionerNo() %>'/>
                                        <% } %>
                                        <br>
                                        <%
                                            UserProperty phoneProp = userPropertyDAO.getProp(provider.getProviderNo(), "rxPhone");
                                            UserProperty faxProp = userPropertyDAO.getProp(provider.getProviderNo(), "faxnumber");

                                            String finalPhone = provider.getClinicPhone();
                                            String finalFax = provider.getClinicFax();
                                            //if(providerPhone != null) {
                                            //	finalPhone = providerPhone;
                                            //}
                                            if (phoneProp != null && phoneProp.getValue().length() > 0) {
                                                finalPhone = phoneProp.getValue();
                                            }

                                            if (faxProp != null && faxProp.getValue().length() > 0) {
                                                finalFax = faxProp.getValue();
                                            }

                                            request.setAttribute("phone", finalPhone);

                                        %>
                                        <fmt:message key="RxPreview.msgTel"/>: <%= SafeEncode.forHtmlContent(finalPhone) %><br>
                                        <oscar:oscarPropertiesCheck property="RXFAX" value="yes">
                                            <fmt:message key="RxPreview.msgFax"/>: <%= SafeEncode.forHtmlContent(finalFax) %><br>
                                        </oscar:oscarPropertiesCheck>
                                    </c:when>
                                    <c:otherwise>
                                        <%
                                            UserProperty phoneProp = userPropertyDAO.getProp(provider.getProviderNo(), "rxPhone");
                                            UserProperty faxProp = userPropertyDAO.getProp(provider.getProviderNo(), "faxnumber");

                                            String finalPhone = (String) session.getAttribute("infirmaryView_programTel");
                                            String finalFax = (String) session.getAttribute("infirmaryView_programFax");

                                            //if(providerPhone != null) {
                                            //	finalPhone = providerPhone;
                                            //}
                                            if (phoneProp != null && phoneProp.getValue().length() > 0) {
                                                finalPhone = phoneProp.getValue();
                                            }

                                            if (faxProp != null && faxProp.getValue().length() > 0) {
                                                finalFax = faxProp.getValue();
                                            }

                                            request.setAttribute("phone", finalPhone);

                                        %>
                                        ${infirmaryView_programAddress}<br>
                                        <fmt:message key="RxPreview.msgTel"/>: <%= SafeEncode.forHtmlContent(finalPhone) %><br>
                                        <oscar:oscarPropertiesCheck property="RXFAX" value="yes">
                                            <fmt:message key="RxPreview.msgFax"/>: <%= SafeEncode.forHtmlContent(finalFax) %>
                                        </oscar:oscarPropertiesCheck>
                                    </c:otherwise>
                                </c:choose>
                                </div>
                            </th>
                        </tr>
                        <tr>
                            <th colspan="2">
                                <span style="float: left">
                                    <span class="noprint"><carlos:encode value='<%= patient.getFirstName() %>' context="html"/> <carlos:encode value='<%= patient.getSurname() %>' context="html"/></span> <%if (showPatientDOB) {%><fmt:message key="RxPreview.msgDOB"/> <carlos:encode value='<%= patientDOBStr %>' context="html"/><br><%} else {%><br class="noprint"><%}%>
                                        <carlos:encode value='<%= patientAddress %>' context="html"/><br>
                                        <carlos:encode value='<%= patientCityPostal %>' context="html"/><br>
                                        <carlos:encode value='<%= patientPhone %>' context="html"/><br>
                                        <oscar:oscarPropertiesCheck value="true" property="showRxBandNumber">
                                            <c:if test="${ not empty bandNumber }">
                                                <span class="rx-paper-only"><br/>
                                                    <b><fmt:message key="io.github.carlos_emr.carlos.rx.bandNumber"/></b>
                                                    ${carlos:forHtml(bandNumber)}
                                                </span>
                                            </c:if>
                                        </oscar:oscarPropertiesCheck>
                                        <b>
                                            <% if (!props.getProperty("showRxHin", "").equals("false")) { %>
                                                <fmt:message key="io.github.carlos_emr.carlos.rx.hin"/><carlos:encode value='<%= patientHin %>' context="html"/>
                                            <% } %>
                                        </b><br>
                                </span>
                                <span class="noprint" style="float:right">
                                    <%= RxUtil.DateToString(rxDate, "MMMM d, yyyy", request.getLocale()) %>
                                </span>
                                <div id="pharmInfo"></div>
                            </th>
                        </tr>
                        </tbody>
                        <tfoot>
                        <% if (!hasVoidedOrder) { %>
                        <tr>
                            <td><fmt:message key="RxPreview.msgSignature"/>:</td>
                            <td style="border-bottom: 2px solid;">
                                <%
                                    String signatureId = "";
                                    String startimageUrl = request.getContextPath() + "/images/1x1.gif";

                                    // Check for provider signature stamp (may differ from session user on reprints)
                                    boolean hasRxStampSignature = false;
                                    if (signingProvider != null && !signingProvider.trim().isEmpty()) {
                                        try {
                                            File imageFolder = new File(CarlosProperties.getInstance().getEformImageDirectory());
                                            File rxStampFile = PathValidationUtils.validatePath(UserProperty.CONSULT_SIGNATURE_PREFIX + signingProvider + ".png", imageFolder);
                                            hasRxStampSignature = rxStampFile.exists();
                                        } catch (SecurityException e) {
                                            MiscUtils.getLogger().warn("Blocked unexpected Rx signature stamp path for provider {}", signingProvider, e);
                                        }
                                    }

                                    if (bean.getStashSize() > 0 && Objects.nonNull(bean.getStashItem(0).getDigitalSignatureId())) {
                                        signatureId = String.valueOf(bean.getStashItem(0).getDigitalSignatureId());
                                        startimageUrl = request.getContextPath() + "/imageRenderingServlet?source=" + ImageRenderingServlet.Source.signature_stored.name() + "&digitalSignatureId=" + bean.getStashItem(0).getDigitalSignatureId();
                                    } else if (previewSnapshot == null && !"true".equalsIgnoreCase(rePrint) && hasRxStampSignature) {
                                        // Persisted previews always use the saved signature, regardless of caller-supplied rePrint.
                                        // When the signing provider differs from the session user, request the actual signing provider's stamp.
                                        startimageUrl = request.getContextPath() + "/provider/providerSignatureImage?providerNo=" + SafeEncode.forUriComponent(signingProvider);
                                    }
                                %>

                                <img id="signature" data-signature-id="<%= SafeEncode.forHtmlAttribute(signatureId) %>" style="width:300px; height:60px" src="<%=SafeEncode.forHtmlAttribute(startimageUrl)%>"
                                     alt="digital_signature"/>
                                <input type="hidden" name="imgFile" id="imgFile" value=""/>

                                &nbsp;
                            </td>
                        </tr>

                        <% } %>
                        <tr>
                            <td>
                                <%-- Topaz signature pad support removed - HTML5 signature capture is now standard --%>
                            </td>
                            <td>
                                &nbsp; <carlos:encode value='<%= doctorName %>' context="html"/>
                                <% if (pracNo != null && !pracNo.equals("") && !pracNo.equalsIgnoreCase("null")) { %>
                                <br>
                                &nbsp;<fmt:message key="RxPreview.PractNo"/> <carlos:encode value='<%= pracNo %>'/>
                                <% } %>
                            </td>
                        </tr>

                        <%
                            if (bean.getStashSize() > 0) {
                                rx = bean.getStashItem(0);
                                if (!hasVoidedOrder && rePrint.equalsIgnoreCase("true") && rx != null) {
                                    String originalPrintDate = Objects.toString(rx.getPrintDate(), "");
                        %>
                        <tr>
                            <td colspan="2">
                                        <span style="float:right; font-size:10px;">
                                            <fmt:message key="RxPreview.msgReprintBy"/> <carlos:encode value='<%= reprintedBy %>' context="html"/> <br>
                                            <fmt:message key="RxPreview.msgOrigPrinted"/>:&nbsp;<% if (originalPrintDate.isEmpty()) { %>
                                                <fmt:message key="WriteScript.msgUnknown"/>
                                            <% } else { %>
                                                <carlos:encode value='<%= originalPrintDate %>' context="html"/>
                                            <% } %><br>
                                            <fmt:message key="RxPreview.msgTimesPrinted"/>:&nbsp;<%=String.valueOf(rx.getNumPrints())%>
                                        </span>
                                <input type="hidden" name="origPrintDate" value="<carlos:encode value='<%= originalPrintDate %>' context="htmlAttribute"/>"/>
                                <input type="hidden" name="numPrints" value="<%=String.valueOf(rx.getNumPrints())%>"/>
                                <input type="hidden" name="rxReprint" value="true"/>
                            </td>
                        </tr>
                        <%
                                }
                            }
                        %>

                        </tfoot>
                        <tbody>
                        <%
                            String strRx = "";
                            StringBuffer strRxNoNewLines = new StringBuffer();

                            for (i = 0; i < bean.getStashSize(); i++) {
                                rx = bean.getStashItem(i);
                                boolean lastDrug = i == bean.getStashSize() - 1;
                                // The outline is the stored drug name and instructions, kept raw; it is encoded here,
                                // once, line by line (#3952).
                                String rawOutLine = rx.getFullOutLine();
                                String fullOutLine = RxPrescriptionData.fullOutLineToHtml(rawOutLine);

                                if (rawOutLine == null || rawOutLine.length() <= 6) {
                                    io.github.carlos_emr.carlos.utility.MiscUtils.getLogger();
                                    fullOutLine = "<span style=\"color:red;font-size:16;font-weight:bold\">An error occurred, please write a new prescription.</span><br />" + fullOutLine;
                                }
                        %>
                        <%-- Keep the final medication with notes, QR and configured footer when they fit. --%>
                        <% if (lastDrug) { %>
                        </tbody>
                        <tbody class="rxExtras">
                        <% } %>
                        <tr style="page-break-inside: avoid;">
                            <td colspan="2">
                                <% if (lastDrug && !hasVoidedOrder && PrescriptionQrCodeUIBean.isPrescriptionQrCodeEnabledForProvider(providerNo)) {
                                    String scriptId = SafeEncode.forUriComponent(bean.getStashItem(0).getScript_no());
                                %>
                                <img id="prescriptionQr" hidden data-url="<%=request.getContextPath()%>/contentRenderingServlet/prescription_qr_code_<%=scriptId%>.png?source=prescriptionQrCode&amp;prescriptionId=<%=scriptId%>"
                                     alt="qr_code"/>
                                <% } %>
                                <%-- Keep each reviewed line separate, even if its instructions contain blank lines. --%>
                                <input type="hidden" name="previewMedication" value="<carlos:encode value='<%= rawOutLine %>' context="htmlAttribute"/>"/>
                                <div class="rx-directions"><%=fullOutLine%></div>
                            </td>
                        </tr>

                        <%
                                strRx += rx.getFullOutLine() + ";;";
                                strRxNoNewLines.append(rx.getFullOutLine().replaceAll(";", " ") + "\n");
                            }
                            /*
                             * ";" is the stash's internal line separator; FrmCustomedPDFServlet splits the
                             * posted rx parameter on the platform line separator (";;" -> blank line between
                             * scripts). This must be computed here in the scriptlet: writing the replaceAll
                             * with a "\\\n" literal inline in the <carlos:encode> value attribute goes through
                             * JSP tag-attribute unquoting, which turns the intended newline into a literal
                             * "n" — the servlet then finds no line breaks and renders the prescription body
                             * empty (drug/instructions/quantity silently missing from printed and faxed PDFs).
                             */
                            String strRxForPdf = strRx.replace(";", System.getProperty("line.separator"));
                        %>
                        <tr>
                            <% if (hasVoidedOrder) {
                                // History has no editor. Keep this text bound to the same saved rows,
                                // even when the parent still holds an older, editable preview.
                                String historyComment = previewSnapshot != null ? previewSnapshot.comment()
                                        : reprintEntry != null ? reprintEntry.comment() : "";
                            %>
                            <td colspan="2" style="white-space: pre-wrap"><carlos:encode value='<%= historyComment %>' context="html"/></td>
                            <% } else { %>
                            <td colspan="2" id="additNotes"></td>
                            <% } %>
                        </tr>

                        <input type="hidden" name="rx"
                               value="<carlos:encode value='<%= strRxForPdf %>' context="htmlAttribute"/>"/>
                        <input type="hidden" name="rx_no_newlines"
                               value="<carlos:encode value='<%= strRxNoNewLines.toString() %>' context="htmlAttribute"/>"/>
                        <input type="hidden" name="additNotes" value=""/>
                        <% if (io.github.carlos_emr.CarlosProperties.getInstance().getProperty("RX_FOOTER") != null) {
                            out.write(io.github.carlos_emr.CarlosProperties.getInstance().getProperty("RX_FOOTER"));
                        } %>

                        <% if (io.github.carlos_emr.CarlosProperties.getInstance().getProperty("FORMS_PROMOTEXT") != null && io.github.carlos_emr.CarlosProperties.getInstance().getProperty("FORMS_PROMOTEXT").length() > 0) { %>
                        <tr class="rx-promotion">
                            <td colspan="2" style="font-size: 9px">
                                <%= io.github.carlos_emr.CarlosProperties.getInstance().getProperty("FORMS_PROMOTEXT") %>
                            </td>
                        </tr>
                        <% } %>
                        </tbody>
                    </table>
        <div class="noprint" id="faxDisclaimer" hidden><carlos:encode value='<%= CarlosProperties.getInstance().getProperty("DEFAULT_FAX_COVERPAGE_COMMENT", "") %>' context="html"/></div>
    </form>
    </body>
</html>
