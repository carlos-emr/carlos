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

--%>

<%--
  generatePreviewPDF.jsp - Attach documents to messenger messages

  Displays a selection interface for attaching medical documents (demographics,
  encounters, prescriptions) to a messenger message. Supports preview and
  batch attachment modes via PDF conversion.

  Security:
  - Requires "_msg" object with read ("r") permissions

  Request parameters:
  - demographic_no: Required patient demographic number (validated as integer)
  - attachmentKey: the key of the compose window the chooser was opened from, posted back with
    the ticked items so they are staged for that window's message only (issue #4673)

  The form posts item KEYS to messenger/Doc2PDF (item=demographic|currentEncounter|encounter|
  prescriptions, or previewItem=<key> with isPreview=true) and the server renders each item itself
  (MsgAttachPDFController / MsgPdfAttachmentResolver). The current encounter (#5856) is the patient's
  notes and CPP from the modern chart (every current note, locked notes left out), printed as the
  chart prints them; the historical encounter is the last legacy revision, offered only when it has
  content. The page used to load each item into the
  frameset's hidden source frame and post the captured page HTML back; that let a forged request
  store arbitrary markup as a chart PDF and was refused by the front-door WAF (#4133).

  Session dependencies:
  - none for the attachments: they are staged per compose window (MsgAttachmentStaging)
  (It no longer seeds the login-wide EctSessionBean: the encounter item's print loads its own
  requested patient, issue #4673.)

  @since 2003
--%>






<%@ page import="java.lang.*" %>

<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>



<%@ page import="io.github.carlos_emr.carlos.messenger.pageUtil.MsgAttachmentStaging" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.*" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.EChartDao" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicData" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.messenger.pageUtil.MsgAttachPDFController" %>
<%@ page import="io.github.carlos_emr.carlos.messenger.pageUtil.MsgPdfAttachmentResolver" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%-- The locale MsgAttachPDFController titles the stored attachments in (every Accept-Language
     preference, English otherwise), so the labels offered here match the titles they become. --%>
<fmt:setLocale value="<%= io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request) %>"/>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="messenger.generatePreviewPDF.information" var="informationLabel"/>
<fmt:message key="messenger.generatePreviewPDF.currentEncounter" var="currentEncounterTitle"/>
<fmt:message key="messenger.generatePreviewPDF.currentPrescriptions" var="currentPrescTitle"/>
<fmt:message key="messenger.generatePreviewPDF.confirmClose" var="exitConfirmMsg"/>

<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
    EChartDao eChartDao = SpringUtils.getBean(EChartDao.class);
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_msg" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_msg");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<%
    String demographic_no_raw = request.getParameter("demographic_no");
    // Validate and parse demographic_no as integer to prevent trust boundary violation (CWE-501)
    int demographicNoInt;
    if (demographic_no_raw == null || demographic_no_raw.isEmpty()) {
        response.sendRedirect(request.getContextPath() + "/securityError?type=_msg");
        return;
    }
    try {
        demographicNoInt = Integer.parseInt(demographic_no_raw);
    } catch (NumberFormatException e) {
        response.sendRedirect(request.getContextPath() + "/securityError?type=_msg");
        return;
    }
    // Use the validated integer value as the canonical demographic number string
    String demographic_no = String.valueOf(demographicNoInt);

    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

    // Same patient-level gate Doc2PDF applies (it also honours a per-patient _eChart$<id> "o"
    // restriction): without it this page would show the patient's name for a patient every
    // preview and attach would then refuse.
    SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNoInt)) {
        response.sendRedirect(request.getContextPath() + "/securityError?type=_demographic");
        return;
    }

    // Offer only the items Doc2PDF would let this user attach for this patient (module read,
    // globally and for the patient). The encounter lookup itself is skipped without _eChart
    // read, so the page does not reveal whether, or when, an encounter exists.
    boolean canDemographic = MsgAttachPDFController.canReadItem(securityInfoManager, loggedInInfo,
            MsgPdfAttachmentResolver.Item.DEMOGRAPHIC, demographicNoInt);
    boolean canCurrentEncounter = MsgAttachPDFController.canReadItem(securityInfoManager, loggedInInfo,
            MsgPdfAttachmentResolver.Item.CURRENT_ENCOUNTER, demographicNoInt);
    boolean canEncounter = MsgAttachPDFController.canReadItem(securityInfoManager, loggedInInfo,
            MsgPdfAttachmentResolver.Item.ENCOUNTER, demographicNoInt);
    boolean canPrescriptions = MsgAttachPDFController.canReadItem(securityInfoManager, loggedInInfo,
            MsgPdfAttachmentResolver.Item.PRESCRIPTIONS, demographicNoInt);
    pageContext.setAttribute("canDemographic", canDemographic);
    pageContext.setAttribute("canCurrentEncounter", canCurrentEncounter);

    // The name is shown only with the demographic item, so it is looked up only when that item is
    // offered: the lookup enforces _demographic read, which a user attaching only the encounter
    // or prescriptions need not hold.
    String demoName = "";
    if (canDemographic) {
        Demographic demo = new DemographicData().getDemographic(loggedInInfo, demographic_no);
        if (demo != null) {
            demoName = demo.getLastName() + ", " + demo.getFirstName();
        }
    }
    pageContext.setAttribute("demoName", demoName);
    pageContext.setAttribute("canPrescriptions", canPrescriptions);

    // Share availability and historical labeling with preview/attach; empty legacy rows are not PDFs.
    java.util.Optional<MsgPdfAttachmentResolver.Attachment> encounter = canEncounter
            ? new MsgPdfAttachmentResolver(eChartDao).resolve(MsgPdfAttachmentResolver.Item.ENCOUNTER,
                    demographicNoInt, "", MsgPdfAttachmentResolver.labels(
                            io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request)))
            : java.util.Optional.empty();
    pageContext.setAttribute("hasEncounter", encounter.isPresent());
    if (encounter.isPresent()) {
        pageContext.setAttribute("encounterTitle", encounter.get().title());
    }

%>

<!DOCTYPE html>
<html lang="<%= SafeEncode.forHtmlAttribute(io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request).getLanguage()) %>">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <title>CARLOS - <fmt:message key="messenger.generatePreviewPDF.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>

    <script>
        // i18n message strings for JavaScript dialogs
        var MSGS = {
            exitConfirm: '${carlos:forJavaScript(exitConfirmMsg)}'
        };

        /**
         * Streams one item back as a PDF into this frame. Only the item key is posted; the
         * server renders the page (messenger/Doc2PDF, MsgAttachPDFController).
         *
         * @param {string} itemKey - demographic | currentEncounter | encounter | prescriptions
         */
        function PreviewPDF(itemKey) {
            var form = document.getElementById('attachForm');
            form.previewItem.value = itemKey;
            form.isPreview.value = 'true';
            form.submit();
        }

        /**
         * Attaches every ticked item to the message being composed. The server renders each one
         * and closes this window when done; ticking nothing clears earlier chart attachments.
         */
        function AttachingPDF() {
            var form = document.getElementById('attachForm');
            form.previewItem.value = '';
            form.isPreview.value = 'false';
            form.querySelector('button[name="Attach"]').disabled = true;
            form.submit();
        }
    </script>
</head>

<body>
<div class="container-fluid px-2 py-2">

    <%-- Alert banner — hidden by default, shown via JS on error --%>
    <div id="jsAlertBanner"
         class="alert alert-danger alert-dismissible"
         style="display:none"
         role="alert">
        <span id="jsAlertText"></span>
        <button type="button"
                class="btn-close"
                onclick="this.closest('.alert').style.display='none'"
                aria-label="Close"></button>
    </div>

    <%-- Page header bar --%>
    <div class="page-header-bar d-flex align-items-center justify-content-between py-2 mb-2 border-bottom"
         id="header">
        <div class="d-flex align-items-center gap-2">
            <i class="fa-regular fa-paperclip" aria-hidden="true"></i>
            <span class="fw-semibold"><fmt:message key="messenger.CreateMessage.msgMessenger"/></span>
        </div>
        <div class="d-flex align-items-center gap-3">
            <span class="text-muted small">
                <fmt:message key="messenger.generatePreviewPDF.attachDocFor"/>
                ${carlos:forHtml(demoName)}
            </span>
            <a href="<%=request.getContextPath()%>/encounter/ViewAbout" target="_blank" rel="noopener" class="small text-decoration-none">
                <fmt:message key="global.about"/>
            </a>
            <a href="<%=request.getContextPath()%>/encounter/ViewLicense" target="_blank" rel="noopener" class="small text-decoration-none">
                <fmt:message key="global.license"/>
            </a>
        </div>
    </div>

    <div class="bg-light border rounded p-2">

        <%-- Close button --%>
        <div class="mb-2">
            <button type="button"
                    class="btn btn-outline-secondary btn-sm"
                    onclick="if (confirm(MSGS.exitConfirm)) { top.window.close(); }">
                <i class="fa-regular fa-circle-xmark" aria-hidden="true"></i>
                <fmt:message key="messenger.generatePreviewPDF.btnClose"/>
            </button>
        </div>

        <form id="attachForm" action="${pageContext.request.contextPath}/messenger/Doc2PDF" method="post">

            <table class="table table-sm table-bordered">

                <%-- Demographic information section --%>
                <tr class="table-secondary">
                    <th colspan="3">
                        <fmt:message key="messenger.generatePreviewPDF.secDemographic"/>
                    </th>
                </tr>
                <c:if test="${canDemographic}">
                <tr>
                    <td class="align-middle" style="width:2rem;">
                        <input type="checkbox" name="item" value="demographic"
                               aria-label="${carlos:forHtmlAttribute(demoName)} ${carlos:forHtmlAttribute(informationLabel)}"/>
                    </td>
                    <td class="align-middle">
                        ${carlos:forHtml(demoName)}
                        <fmt:message key="messenger.generatePreviewPDF.information"/>
                    </td>
                    <td class="align-middle" style="width:8rem;">
                        <button type="button"
                                class="btn btn-outline-secondary btn-sm"
                                data-preview-item="demographic"
                                onclick="PreviewPDF(this.dataset.previewItem)">
                            <fmt:message key="messenger.generatePreviewPDF.btnPreview"/>
                        </button>
                    </td>
                </tr>
                </c:if>

                <%-- Encounters section: the current notes and CPP (#5856), then the historical revision --%>
                <tr class="table-secondary">
                    <th colspan="3">
                        <fmt:message key="messenger.generatePreviewPDF.secEncounters"/>
                    </th>
                </tr>
                <c:if test="${canCurrentEncounter}">
                <tr>
                    <td class="align-middle">
                        <input type="checkbox" name="item" value="currentEncounter"
                               aria-label="${carlos:forHtmlAttribute(currentEncounterTitle)}"/>
                    </td>
                    <td class="align-middle">${carlos:forHtml(currentEncounterTitle)}</td>
                    <td class="align-middle">
                        <button type="button"
                                class="btn btn-outline-secondary btn-sm"
                                data-preview-item="currentEncounter"
                                onclick="PreviewPDF(this.dataset.previewItem)">
                            <fmt:message key="messenger.generatePreviewPDF.btnPreview"/>
                        </button>
                    </td>
                </tr>
                </c:if>
                <c:if test="${hasEncounter}">
                <tr>
                    <td class="align-middle">
                        <input type="checkbox" name="item" value="encounter"
                               aria-label="${carlos:forHtmlAttribute(encounterTitle)}"/>
                    </td>
                    <td class="align-middle">${carlos:forHtml(encounterTitle)}</td>
                    <td class="align-middle">
                        <button type="button"
                                class="btn btn-outline-secondary btn-sm"
                                data-preview-item="encounter"
                                onclick="PreviewPDF(this.dataset.previewItem)">
                            <fmt:message key="messenger.generatePreviewPDF.btnPreview"/>
                        </button>
                    </td>
                </tr>
                </c:if>

                <%-- Prescriptions section --%>
                <tr class="table-secondary">
                    <th colspan="3">
                        <fmt:message key="messenger.generatePreviewPDF.secPrescriptions"/>
                    </th>
                </tr>
                <c:if test="${canPrescriptions}">
                <tr>
                    <td class="align-middle">
                        <input type="checkbox" name="item" value="prescriptions"
                               aria-label="${carlos:forHtmlAttribute(currentPrescTitle)}"/>
                    </td>
                    <td class="align-middle">
                        <fmt:message key="messenger.generatePreviewPDF.currentPrescriptions"/>
                    </td>
                    <td class="align-middle">
                        <button type="button"
                                class="btn btn-outline-secondary btn-sm"
                                data-preview-item="prescriptions"
                                onclick="PreviewPDF(this.dataset.previewItem)">
                            <fmt:message key="messenger.generatePreviewPDF.btnPreview"/>
                        </button>
                    </td>
                </tr>
                </c:if>

                <%-- Action row --%>
                <tr>
                    <td colspan="3" class="text-center">
                        <button type="button"
                                class="btn btn-primary btn-sm"
                                name="Attach"
                                onclick="AttachingPDF()">
                            <fmt:message key="messenger.generatePreviewPDF.btnAttach"/>
                        </button>
                    </td>
                </tr>
            </table>

            <input type="hidden" name="demographic_no" value="<%=SafeEncode.forHtmlAttribute(demographic_no)%>"/>
            <%-- The compose window this chooser attaches to; a malformed value is dropped and Attach is refused. --%>
            <% String attachmentKey = request.getParameter(MsgAttachmentStaging.KEY_PARAMETER); %>
            <input type="hidden" name="attachmentKey"
                   value="<%= MsgAttachmentStaging.isKey(attachmentKey) ? SafeEncode.forHtmlAttribute(attachmentKey) : "" %>"/>
            <input type="hidden" name="isPreview" value="false"/>
            <input type="hidden" name="previewItem" value=""/>
        </form>
    </div>

</div>
</body>
</html>
