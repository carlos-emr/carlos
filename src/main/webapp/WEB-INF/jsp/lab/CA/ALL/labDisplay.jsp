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
    ================================================================================
    labDisplay.jsp 
    ================================================================================
    Purpose:
        Comprehensive lab results display and acknowledgment interface for CARLOS EMR.
        This JSP renders HL7 lab results with full formatting, segmentation, and
        provider-initiated acknowledgment workflows. Supports multi-jurisdictional
        lab systems (Ontario OLIS, etc.) with custom parsing and display rules.

    Key Features:
        - HL7 v2 lab result parsing and display with segment handling
        - Rich formatting for critical values, abnormal flags, and reference ranges
        - Patient-friendly and provider-friendly view options
        - Lab result acknowledgment with auto-populated comments via macros
        - Macro system integration: Quick-action templates for common acknowledgments
        - Tickler (follow-up reminder) creation during acknowledgment
        - Multi-lab display with result status tracking
        - Case management note linking and comment attachment
        - Results history and comparative views
        - Print-friendly output with RTF support
        - OWASP XSS encoding for all user inputs and data outputs. Result, reference
          range and NTE comment text uses context="htmlWithBreakMarkers": handlers turn the
          HL7 \.br\ escape into a literal <br /> marker, which must render as a line
          break, not as visible text (issue #3953)
        - OWASP CSRF protection via security tokens

    Architecture:
        - Displays HL7 lab results from database or file storage
        - Parses HL7 v2 segments: MSH, PID, OBR, OBX, NTE, etc.
        - Provides acknowledgment UI with optional macro quick-actions
        - Macro dropdown renders user-configured lab result templates
        - Macro application via runMacro() JavaScript function (defined in this file)
        - Result acknowledgment submitted to backend action for persistence
        - Audit logging for all result views and acknowledgments

    Lab Macro Integration:
        - Loads provider's configured lab macros from UserProperty.LAB_MACRO_JSON
        - Renders macro names as clickable links in results page
        - Macro application pre-fills acknowledgment comment and optionally creates tickler
        - Supports multiple macro templates per result (e.g., "Abnormal", "Critical")
        - Macro parsing uses Jackson ObjectMapper with error handling
        - Failed macro parsing displays user-friendly error in macro dropdown

    Security:
        - Requires "_lab" READ privilege via security.oscarSec tag
        - All JSP outputs escaped with OWASP Encoder for XSS prevention
        - Macro names XSS-encoded: Encode.forJavaScript() in onClick, Encode.forHtml() in link text
        - Audit logging via LogAction for all sensitive operations
        - HL7 message output encoding (OWASP) to prevent XSS

    Known Issues & Limitations:
        - RTF conversion may fail silently on unsupported characters

    Dependencies:
        - HL7 parsing: io.github.carlos_emr.carlos.lab.ca.all.parsers.*
        - Lab display helper: io.github.carlos_emr.carlos.lab.ca.all.web.LabDisplayHelper
        - User properties: io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO
        - Macros: Jackson ObjectMapper for JSON parsing
        - Security: OWASP Encoder for XSS prevention

    @since 2007-07-13 (Macro improvements 2026-02-17)
--%>

<%@ page import="com.fasterxml.jackson.databind.JsonNode" %>
<%@ page import="com.fasterxml.jackson.databind.ObjectMapper" %>


<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.MyDateFormat" %>

<%@ page import="io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO" %>

<%@ page import="io.github.carlos_emr.carlos.commn.model.Hl7TextInfo" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Hl7TextMessage" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.MeasurementMap" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.PatientLabRouting" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Tickler" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.UserProperty" %>
<%@ page import="io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver" %>
<%@ page import="io.github.carlos_emr.carlos.lab.LabRequestReportLink" %>
<%@ page import="io.github.carlos_emr.carlos.lab.ca.all.*" %>
<%@ page import="io.github.carlos_emr.carlos.lab.ca.all.AcknowledgementData" %>
<%@ page import="io.github.carlos_emr.carlos.managers.ProviderManager2" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.PropertyDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Property" %>
<%@ page import="io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData" %>
<%@ page import="io.github.carlos_emr.carlos.lab.ca.all.parsers.*" %>
<%@ page import="io.github.carlos_emr.carlos.lab.ca.all.util.LabVersionComparator"%>

<%@ page import="io.github.carlos_emr.carlos.log.*" %>
<%@ page import="io.github.carlos_emr.carlos.log.LogAction" %>
<%@ page import="io.github.carlos_emr.carlos.log.LogConst" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.lab.service.LabPatientAccess" %>
<%@ page import="io.github.carlos_emr.carlos.managers.TicklerManager" %>
<%@ page import="io.github.carlos_emr.carlos.mds.data.ReportStatus" %>
<%@ page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="java.io.ByteArrayInputStream" %>
<%@ page import="java.net.URLEncoder" %>
<%@ page import="java.nio.charset.StandardCharsets" %>
<%@ page import="java.time.LocalDate" %>
<%@ page import="java.time.format.DateTimeFormatter" %>
<%@ page import="java.util.*" %>
<%@ page import="javax.swing.text.rtf.RTFEditorKit" %>
<%@ page import="org.apache.commons.lang3.StringUtils" %>

<%@ page import="org.owasp.encoder.Encode" %>
<%@ page import="org.w3c.dom.Document" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.lab.ca.all.pageUtil.EmbeddedLabDocumentLoader" %>
<%@ page import="io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettings" %>
<%@ page import="io.github.carlos_emr.carlos.lab.service.LabPdfPreviewSettingsService" %>
<jsp:useBean id="oscarVariables" class="java.util.Properties" scope="session"/>


<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<fmt:setLocale value="<%= LocaleUtils.resolveBundleLocale(request) %>"/>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_lab" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_lab");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    CarlosProperties props = CarlosProperties.getInstance();
    String segmentID = request.getParameter("segmentID");
    String providerNo = request.getParameter("providerNo");
    String searchProviderNo = StringUtils.trimToEmpty(request.getParameter("searchProviderNo"));
    String patientMatched = request.getParameter("patientMatched");
    String remoteFacilityIdString = request.getParameter("remoteFacilityId");
    String remoteLabKey = request.getParameter("remoteLabKey");
    String demographicID = request.getParameter("demographicId");
    String showAllstr = request.getParameter("all");

    String showLatest = request.getParameter("showLatest");

    List<String> allLicenseNames = new ArrayList<String>();
    String lastLicenseNo = null, currentLicenseNo = null;

    if (providerNo == null) {
        providerNo = loggedInInfo.getLoggedInProviderNo();
    }


    UserPropertyDAO userPropertyDAO = (UserPropertyDAO) SpringUtils.getBean(UserPropertyDAO.class);
    UserProperty uProp = userPropertyDAO.getProp(providerNo, UserProperty.LAB_ACK_COMMENT);
    boolean skipComment = false;
    if (uProp != null && uProp.getValue().equalsIgnoreCase("yes")) {
        skipComment = true;
    }

    UserProperty getRecallDelegate = userPropertyDAO.getProp(providerNo, UserProperty.LAB_RECALL_DELEGATE);
    UserProperty getRecallTicklerAssignee = userPropertyDAO.getProp(providerNo, UserProperty.LAB_RECALL_TICKLER_ASSIGNEE);
    UserProperty getRecallTicklerPriority = userPropertyDAO.getProp(providerNo, UserProperty.LAB_RECALL_TICKLER_PRIORITY);
    boolean recall = false;
    String recallDelegate = "";
    String ticklerAssignee = "";
    String recallTicklerPriority = "";

    if (getRecallDelegate != null) {
        recall = true;
        recallDelegate = getRecallDelegate.getValue();
        if (getRecallTicklerPriority != null) {
            recallTicklerPriority = getRecallTicklerPriority.getValue();
        }
        if (getRecallTicklerAssignee != null && "yes".equals(getRecallTicklerAssignee.getValue())) {
            ticklerAssignee = "&taskTo=" + recallDelegate;
        }
    }

    MeasurementMapDao measurementMapDao = SpringUtils.getBean(MeasurementMapDao.class);
    // Inline preview of PDFs embedded in HL7 ED results (#3977): read the lab display
    // preferences once per page; lab-embedded-pdf-preview.jspf counts the preview rows.
    LabPdfPreviewSettings labPdfPreviewSettings = SpringUtils.getBean(LabPdfPreviewSettingsService.class).load();
    int labPdfPreviewCount = 0;
    final int labPdfPreviewColspan = 9;
    // "Date Received" is resolved further down, after showLatest has settled which segment this
    // page actually renders. Declared here only because the header markup reads it.
    String dateLabReceived = "n/a";

    boolean isLinkedToDemographic = false;
    ArrayList<ReportStatus> ackList = null;
    String multiLabId = null;
    String resolvedLabIds = null;
    MessageHandler handler = null;
    String hl7 = null;
    String reqID = null, reqTableID = null;
    String remoteFacilityIdQueryString = "";

    boolean bShortcutForm = CarlosProperties.getInstance().getProperty("appt_formview", "").equalsIgnoreCase("on") ? true : false;
    String formName = bShortcutForm ? CarlosProperties.getInstance().getProperty("appt_formview_name") : "";
    String formNameShort = formName.length() > 3 ? (formName.substring(0, 2) + ".") : formName;
    String formName2 = bShortcutForm ? CarlosProperties.getInstance().getProperty("appt_formview_name2", "") : "";
    String formName2Short = formName2.length() > 3 ? (formName2.substring(0, 2) + ".") : formName2;
    boolean bShortcutForm2 = bShortcutForm && !formName2.equals("");

    // Load LAB_VALUE_HX_JSON from carlos.properties (admin-controlled); default covers common tracked labs.
    // normal ranges are necessarily provided here to allow for 
    // - override (min max of 0) to always show past values eg PSA, CEA, LDL
    // - when the lab does not offer ranges but a note eg Cholesterol Ferritin or only one bound eg <10
    // NOTE: the LOINC key is not validated to allow for any coding system Identifier to be used, see OBX.4.1
    String labValueHxDefault = "[{\"name\":\"eGFR\",\"LOINC\":\"33914-3\",\"testName\":\"Glomerular Filtration Rate (eGFR)\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":60,\"max\":999}},"
      + "{\"name\":\"A1C\",\"LOINC\":\"4548-4\",\"testName\":\"Hemoglobin A1c\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":4,\"max\":5.9}},"
      + "{\"name\":\"K\",\"LOINC\":\"2823-3\",\"testName\":\"Potassium\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":3.5,\"max\":5}},"
      + "{\"name\":\"CRP\",\"LOINC\":\"1988-5\",\"testName\":\"C Reactive Protein\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":7.5}},"
      + "{\"name\":\"Hb\",\"LOINC\":\"718-7\",\"testName\":\"Hemoglobin\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":135,\"max\":180}},"
      + "{\"name\":\"AST\",\"LOINC\":\"1920-8\",\"testName\":\"Aspartate Aminotransferase\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":36}},"
      + "{\"name\":\"ALT\",\"LOINC\":\"1742-6\",\"testName\":\"Alanine Aminotransferase\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":50}},"
      + "{\"name\":\"LDL\",\"LOINC\":\"39469-2\",\"testName\":\"LDL Cholesterol\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":0}},"
      + "{\"name\":\"ACR\",\"LOINC\":\"9318-7\",\"testName\":\"Urine ACR (Albumin/Creatinine Ratio)\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":2}},"
      + "{\"name\":\"PSA\",\"LOINC\":\"2857-1\",\"testName\":\"Total PSA\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":0}},"
      + "{\"name\":\"CEA\",\"LOINC\":\"2039-6\",\"testName\":\"Carcinoembryonic Ag\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":0}},"
      + "{\"name\":\"Ferritin\",\"LOINC\":\"2276-4\",\"testName\":\"Ferritin\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":50,\"max\":200}},"
      + "{\"name\":\"TSH\",\"LOINC\":\"3016-3\",\"testName\":\"TSH\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0.3,\"max\":5.5}},"
      + "{\"name\":\"TG\",\"LOINC\":\"14927-8\",\"testName\":\"Triglycerides\",\"values\":[],\"dates\":[],\"normalRange\":{\"min\":0,\"max\":2.3}}]";
    String labValueHxJson;
    // Re-serialised through Jackson to reject malformed input and normalise the output.
    try {
        ObjectMapper labHxMapper = new ObjectMapper();
        JsonNode labHxNode = labHxMapper.readTree(props.getProperty("LAB_VALUE_HX_JSON", labValueHxDefault));
        // Replace "</" so the JSON can be safely embedded inside a <script> block
        labValueHxJson = labHxMapper.writeValueAsString(labHxNode).replace("</", "<\\/");
    } catch (Exception e_labHx) {
        labValueHxJson = labValueHxDefault;
    }


    SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    PatientLabRoutingDao accessRoutings = SpringUtils.getBean(PatientLabRoutingDao.class);
    List<MessageHandler> handlers = new ArrayList<MessageHandler>();
    String[] segmentIDs = null;
    Boolean showAll = showAllstr != null && !"null".equalsIgnoreCase(showAllstr);
    boolean versionChainReliable = !Boolean.TRUE.equals(request.getAttribute("cmlVersionChainUnavailable"));

    String duplicateOfLab = null;
    Map<String, ExcellerisOntarioHandler.OrderStatus> missingTests = new HashMap<>();

    if (remoteFacilityIdString == null) // local lab
    {



        // Several controllers show this page directly. Resolve the real patient ownership
        // before any HL7 parser, read audit or rendering, including all selected/comparison labs.
        LabPatientAccess.requireLabs(securityInfoManager, accessRoutings, loggedInInfo,
                new String[] {segmentID}, "HL7");
        if (showAll) {
            multiLabId = request.getParameter("multiID");
            LabPatientAccess.requireLabs(securityInfoManager, accessRoutings, loggedInInfo,
                    multiLabId.split(","), "HL7");
        }
        Hl7textResultsData.DisplayLabVersions display = Hl7textResultsData.getMatchingLabsForDisplay(segmentID);
        resolvedLabIds = display.labIds();
        versionChainReliable = versionChainReliable && display.reliable();
        if (!versionChainReliable) showAll = false;
        if (showAll) {
            multiLabId = request.getParameter("multiID");
            segmentIDs = multiLabId.split(",");
            LabPatientAccess.requireLabs(securityInfoManager, accessRoutings, loggedInInfo, segmentIDs, "HL7");
            for (int i = 0; i < segmentIDs.length; ++i) {
                handlers.add(Factory.getHandler(segmentIDs[i]));
            }

            handler = handlers.get(0);
        } else {
            multiLabId = resolvedLabIds;
            segmentIDs = multiLabId.split(",");
            LabPatientAccess.requireLabs(securityInfoManager, accessRoutings, loggedInInfo, segmentIDs, "HL7");

		int totalMatchingLabs = segmentIDs.length;
		if (showLatest != null && "true".equals(showLatest) && totalMatchingLabs > 1) {
			segmentID = segmentIDs[totalMatchingLabs - 1];
		}

            List<String> segmentIdList = new ArrayList<String>();
            handler = Factory.getHandler(segmentID);
            handlers.add(handler);

        if (handler != null && "ExcellerisON".equals(handler.getMsgType()) && segmentIDs.length > 1) {
            LabVersionComparator labVersionComparator = new LabVersionComparator(Arrays.asList(segmentIDs));
            duplicateOfLab = labVersionComparator.isLabDuplicate(segmentID);
            missingTests = labVersionComparator.findMissingTests(segmentID, true);
        }

            segmentIdList.add(segmentID);

            //this is where it gets weird. We want to show all messages with different filler order num but same accession in a single report
            segmentIDs = segmentIdList.toArray(new String[segmentIdList.size()]);

            hl7 = Factory.getHL7Body(segmentID);
        }

        if (handler == null || handlers.contains(null)) {
            // A stored report its parser cannot read has no handler: an ExcellerisON body the
            // Ontario parser refuses (earlier releases stored such bodies through the generic
            // parser), or a LAB_TYPES override naming a parser for other reports. Nothing below
            // can render without one, so say so instead of failing with a NullPointerException.
%>
<!DOCTYPE HTML>
<html lang="<%= SafeEncode.forHtmlAttribute(LocaleUtils.resolveBundleLocale(request).toLanguageTag()) %>">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="oscarMDS.segmentDisplay.msgUnreadable"/></title>
</head>
<body>
<p role="alert" data-testid="lab-unreadable"><fmt:message key="oscarMDS.segmentDisplay.msgUnreadable"/></p>
</body>
</html>
<%
            return;
        }

        // The demographic lookup and the READ audit below key on segmentID, so they run only
        // after showLatest has had its say: a caller requesting showLatest=true names one
        // segment but this page renders the newest version of that accession
        // (segmentIDs[last] above). Resolving the patient and writing the audit row from the
        // REQUESTED id recorded a lab the clinician never opened and, should an accession ever
        // be shared across patients, would have bound the page to the wrong chart.
        HashMap<String, Object> reqMap = LabRequestReportLink.getLinkByReport("hl7TextMessage", Long.valueOf(segmentID));
        if (reqMap.get("id") != null && reqMap.get("request_id") != null) {
            reqID = reqMap.get("id").toString();
            reqTableID = reqMap.get("request_id").toString();
        } else {
            reqID = "";
            reqTableID = "";
        }


        PatientLabRoutingDao dao = SpringUtils.getBean(PatientLabRoutingDao.class);
        List<PatientLabRouting> selectedRoutes = dao.findByLabNoAndLabType(ConversionUtils.fromIntString(segmentID), "HL7");
        demographicID = null;
        for (PatientLabRouting r : selectedRoutes) {
            demographicID = "" + r.getDemographicNo();
        }

        if (demographicID != null && !demographicID.equals("") && !demographicID.equals("0")) {
            isLinkedToDemographic = true;
            LogAction.addLog((String) session.getAttribute("user"), LogConst.READ, LogConst.CON_HL7_LAB, segmentID, request.getRemoteAddr(), demographicID);
        } else {
            LogAction.addLog((String) session.getAttribute("user"), LogConst.READ, LogConst.CON_HL7_LAB, segmentID, request.getRemoteAddr());
        }

    }

    // Same reason as the audit above: showLatest may have swapped segmentID for the newest
    // version of the accession, so the received date has to be read from the segment that is
    // being rendered. Reading it earlier showed the requested version's date on a page
    // displaying a different version's results.
    Hl7TextMessageDao hl7TxtMsgDao = SpringUtils.getBean(Hl7TextMessageDao.class);
    Hl7TextMessage hl7TextMessage = null;
    if (StringUtils.isNotBlank(segmentID) && StringUtils.isNumeric(segmentID)) {
        hl7TextMessage = hl7TxtMsgDao.find(Integer.parseInt(segmentID));
    }
    if (hl7TextMessage != null) {
        java.util.Date date = hl7TextMessage.getCreated();
        String stringFormat = "yyyy-MM-dd HH:mm";
        dateLabReceived = UtilDateUtilities.DateToString(date, stringFormat);
    }

request.setAttribute("duplicateOfLab", duplicateOfLab);
request.setAttribute("missingTests", missingTests);

/********************** Converted to this sport *****************************/

Integer demoI = 0;
Integer numTickler = 0;

if (demographicID != null && !demographicID.isEmpty()) {
    try {
        demoI = Integer.parseInt(demographicID);
    } catch (NumberFormatException e) {
        MiscUtils.getLogger().warn("Invalid demographicID: " + demographicID, e);
    }
}


LocalDate nearFuture = LocalDate.now().plusWeeks(6);
DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd");
String strDate = nearFuture.format(formatter);


TicklerManager ticklerManager= SpringUtils.getBean(TicklerManager.class);

if (isLinkedToDemographic && securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "r", null)
        && securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "r", demoI)) {
    List<Tickler> ticklers = ticklerManager.search_tickler(loggedInInfo, demoI, MyDateFormat.getSysDate(strDate));
    List<Tickler> pendingTicklers = new java.util.ArrayList<>();
    for (Tickler t : ticklers) {
        if (t.getMessage() != null && !t.getMessage().trim().isEmpty()) {
            pendingTicklers.add(t);
        }
    }
    numTickler = pendingTicklers.size();
    request.setAttribute("pendingTicklers", pendingTicklers);
}

// check for errors printing
    if (request.getAttribute("printError") != null && (Boolean) request.getAttribute("printError")) {
%>
<script>
    alert("The lab could not be printed due to an error. Please see the server logs for more detail.");
</script>
<%
    }


%>
<!DOCTYPE HTML>

<html lang="<%= SafeEncode.forHtmlAttribute(LocaleUtils.resolveBundleLocale(request).toLanguageTag()) %>">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
    <title><%=SafeEncode.forHtml(handler.getPatientName()) + " Lab Results"%>
    </title>

     <!-- include jQuery Bootstrap jQueryUI fontawesome standard scripts and styles -->
     <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>

    <script>
        var contextpath = "${pageContext.servletContext.contextPath}";
        const ctx = contextpath;

        <%-- Pre-declare i18n messages used in JavaScript so they can be safely embedded
        in JavaScript string literals using OWASP ${e:forJavaScript(msgComment)} encoding --%>

        <fmt:message key="oscarMDS.segmentDisplay.unnamedTest" var="unnamedTest"/>
        <fmt:message key="oscarMDS.segmentDisplay.msgComment" var="msgComment"/>
        <fmt:message key="oscarMDS.index.msgConfirmAcknowledge" var="msgAck"/>
        <fmt:message key="oscarMDS.index.msgConfirmAcknowledgeUnmatched" var="msgAckUnmatched"/>
        <fmt:message key="oscarMDS.segmentDisplay.msgConfirmRemoveLabel" var="msgConfirmRemoveLabel"/>
        <fmt:message key="oscarMDS.segmentDisplay.msgLabelRequired" var="msgLabelRequired"/>
        <fmt:message key="oscarMDS.segmentDisplay.msgLabelNotSaved" var="msgLabelNotSaved"/>
        <fmt:message key="oscarMDS.segmentDisplay.msgUnlink" var="msgUnlink"/>
        <fmt:message key="oscarMDS.segmentDisplay.msgUnlinkArchived" var="msgUnlinkArchived"/>
        <fmt:message key="global.btnClose" var="msgUnlinkNoticeClose"/>

    </script>


    <script type="text/javascript">
        // alternately refer to this function in oscarMDSindex.js as labDisplayAjax.jsp does
        function updateLabDemoStatus(labno) {
            if (document.getElementById("DemoTable" + labno)) {
                document.getElementById("DemoTable" + labno).style.backgroundColor = "#FFF";
            }
        }
    </script>

     <style type="text/css">
body { line-height: 12px; font-size: 12px; }
.RollRes     { font-weight: 700; font-size: 8pt; color: white; font-family:
               Verdana, Arial, Helvetica }
.RollRes a:link { color: white }
.RollRes a:hover { color: white }
.RollRes a:visited { color: white }
.RollRes a:active { color: white }
.AbnormalRollRes { font-weight: 700; font-size: 8pt; color: red; font-family:
               Verdana, Arial, Helvetica }
.AbnormalRollRes a:link { color: red }
.AbnormalRollRes a:hover { color: red }
.AbnormalRollRes a:visited { color: red }
.AbnormalRollRes a:active { color: red }
.CorrectedRollRes { font-weight: 700; font-size: 8pt; color: yellow; font-family:
               Verdana, Arial, Helvetica }
.CorrectedRollRes a:link { color: yellow }
.CorrectedRollRes a:hover { color: yellow }
.CorrectedRollRes a:visited { color: yellow }
.CorrectedRollRes a:active { color: yellow }
.AbnormalRes { font-weight: bold; font-size: 8pt; color: red; font-family:
               Verdana, Arial, Helvetica }
.AbnormalRes a:link { color: red }
.AbnormalRes a:hover { color: red }
.AbnormalRes a:visited { color: red }
.AbnormalRes a:active { color: red }
.NormalRes   { font-weight: bold; font-size: 8pt; color: black; font-family:
                      Verdana, Arial, Helvetica }
.NormalRes a:link { color: black }
.NormalRes a:hover { color: black }
.NormalRes a:visited { color: black }
.NormalRes a:active { color: black }
.HiLoRes     { font-weight: bold; font-size: 8pt; color: blue; font-family:
               Verdana, Arial, Helvetica }
.HiLoRes a:link { color: blue }
.HiLoRes a:hover { color: blue }
.HiLoRes a:visited { color: blue }
.HiLoRes a:active { color: blue }
.CorrectedRes { font-weight: bold; font-size: 8pt; color: #E000D0; font-family:
               Verdana, Arial, Helvetica }
.CorrectedRes         a:link { color: #6da997 }
.CorrectedRes a:hover { color: #6da997 }
.CorrectedRes a:visited { color: #6da997 }
.CorrectedRes a:active { color: #6da997 }
.Field       { font-weight: bold; font-size: 8.5pt; color: black; font-family:
               Verdana, Arial, Helvetica }
.NarrativeRes { font-weight: 700; font-size: 10pt; color: black; font-family:
               Courier New, Courier, mono }
div.Field a:link { color: black }
div.Field a:hover { color: black }
div.Field a:visited { color: black }
div.Field a:active { color: black }
.Field2      { font-weight: bold; font-size: 8pt; color: #ffffff; font-family:
               Verdana, Arial, Helvetica }
div.Field2   { font-weight: bold; font-size: 8pt; color: #ffffff; font-family:
               Verdana, Arial, Helvetica }
div.FieldData { font-weight: normal; font-size: 8pt; color: black; font-family:
               Verdana, Arial, Helvetica }
div.Field3   { font-weight: normal; font-size: 8pt; color: black; font-style: italic;
               font-family: Verdana, Arial, Helvetica }
div.Title    { font-weight: 800; font-size: 10pt; color: white; font-family:
               Verdana, Arial, Helvetica; padding-top: 4pt; padding-bottom:
               2pt }
div.Title a:link { color: white }
div.Title a:hover { color: white }
div.Title a:visited { color: white }
div.Title a:active { color: white }
div.Title2   { font-weight: bolder; font-size: 9pt; color: black; text-indent: 5pt;
               font-family: Verdana, Arial, Helvetica; padding: 10pt 15pt 2pt 2pt}
div.Title2 a:link { color: black }
div.Title2 a:hover { color: black }
div.Title2 a:visited { color: black }
div.Title2 a:active { color: black }

.Cell        { background-color: silver; border-left: thin solid grey;
               text-align: center;
               border-right: thin solid black;
               border-top: thin solid grey;
               border-bottom: thin solid black }
.Cell2       { background-color: #376c95; border-left-style: none; border-left-width: medium;
               border-right-style: none; border-right-width: medium;
               border-top: thin none #bfcbe3; border-bottom-style: none;
               border-bottom-width: medium }
.Cell3       { background-color: #add9c7; border-left: thin solid #dbfdeb;
               border-right: thin solid #5d9987;
               border-top: thin solid #dbfdeb;
               border-bottom: thin solid #5d9987 }
.CellHdr     { background-color: #cbe5d7; border-right-style: none; border-right-width:
               medium; border-bottom-style: none; border-bottom-width: medium }
.Nav         { font-weight: bold; font-size: 8pt; color: black; font-family:
               Verdana, Arial, Helvetica }
.PageLink a:link { font-size: 8pt; color: white }
.PageLink a:hover { color: red }
.PageLink a:visited { font-size: 9pt; color: yellow }
.PageLink a:active { font-size: 12pt; color: yellow }
.PageLink    { font-family: Verdana }
.text1       { font-size: 8pt; color: black; font-family: Verdana, Arial, Helvetica }
div.txt1     { font-size: 8pt; color: black; font-family: Verdana, Arial }
div.txt2     { font-weight: bolder; font-size: 6pt; color: black; font-family: Verdana, Arial }
div.Title3   { font-weight: bolder; font-size: 12pt; color: black; font-family:
               Verdana, Arial }
.red         { color: red }
.text2       { font-size: 7pt; color: black; font-family: Verdana, Arial }
.white       { color: white }
.title1      { font-size: 9pt; color: black; font-family: Verdana, Arial }
div.Title4   { font-weight: 600; font-size: 8pt; color: white; font-family:
               Verdana, Arial, Helvetica }
pre {
	display: block;
    font-family:  Verdana, Arial, Helvetica;
    background-color: #f5f5f5;
    border: 1px solid rgba(0, 0, 0, 0.15);
    white-space: -moz-pre-space;
    margin:0px;
    font-size: x-small;
    font-weight:400;
}

[id^=ticklerWrap]{position:relative;top:0px;background-color:#FF6600;width:100%;}

input[id^='acklabel_']{
    margin-top: 10px; /* align with bootstrap buttons */
}


.completedTickler{
    opacity: 0.8;
}

@media print {
.DoNotPrint{display:none;}
}


#labVersionInfoModal .modal-title {
    font-size: 18px;
    font-weight: bold;
    margin-bottom: 15px;
}

#labVersionInfoModal .info-section {
    margin-bottom: 20px;
}

#labVersionInfoModal .info-section p {
    margin: 5px 0;
    color: #555;
}

#labVersionInfoModal .test-list {
    margin-left: 10px;
}

#labVersionInfoModal .test-item {
    display: flex;
    justify-content: space-between;
    margin: 5px 0;
}

#labVersionInfoModal .status {
    font-weight: bold;
}

/* Macros dropdown — hover to open */
.macro-dropdown:hover > .dropdown-menu { display: block; }
.macro-dropdown .dropdown-item:hover, .macro-dropdown .dropdown-item:focus {
    background-color: var(--carlos-primary, #337ab7) !important;
    color: #fff !important;
}
    </style>

    <script type="text/javascript" src="<carlos:encode value='<%= request.getContextPath() %>' context="htmlAttribute"/>/share/javascript/csrfTokenFetch.js"></script>
    <fmt:message var="assignmentConflict" key="lab.assignment.changed"/>
    <script>
        var labNo = '<carlos:encode value='<%= segmentID %>' context="javaScriptBlock"/>';
        var providerNo = '<carlos:encode value='<%= providerNo %>' context="javaScriptBlock"/>';
        var demographicNo = '<carlos:encode value='<%= isLinkedToDemographic ? demographicID : "" %>' context="javaScriptBlock"/>';



        function popupStart(vheight, vwidth, varpage, windowname) {
            var page = varpage;
            windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes";
            var popup = window.open(varpage, windowname, windowprops);
        }

        function getComment(action, segmentId) {
            var ret = true;
            var comment = "";
            var text = providerNo + "_" + segmentId + "commentText";
            var textEl = document.getElementById(text);
            if (textEl != null) {
                // Use textContent (not innerHTML) to get decoded text, preventing
                // progressive HTML-entity double-encoding on each comment edit cycle.
                comment = textEl.textContent;
                if (comment == null) {
                    comment = "";
                }
            }
            // A comment the server did not save stays on this page; offer it again, not the saved one.
            var unsaved = addComment.unsaved[String(segmentId)];
            if (unsaved != null) {
                comment = unsaved;
            }
            var commentVal = prompt('${carlos:forJavaScript(msgComment)}',comment);

            var ackForm = document.forms['acknowledgeForm_' + segmentId];
            if (commentVal == null) {
                ret = false;
            } else if (ackForm && ackForm.comment) {
                if (commentVal.length > 0) {
                    ackForm.comment.value = commentVal;
                } else {
                    ackForm.comment.value = comment;
                }
            }

            if (ret) handleLab('acknowledgeForm_' + segmentId, segmentId, action);

            return false;
        }

        function printPDF(labid) {
            var frm = "acknowledgeForm_" + labid;
            var form = document.forms[frm];
            if (form) {
                form.action = "lab/CA/ALL/PrintPDF";
                form.submit();
            }
        }

        function linkreq(rptId, reqId) {
            var link = "<%= request.getContextPath() %>/lab/ViewLinkReq?table=hl7TextMessage&rptid=" + rptId + "&reqid=" + reqId + "<%=demographicID != null ? "&demographicNo=" + SafeEncode.forJavaScript(demographicID) : ""%>";
            window.open(link, "linkwin", "width=500, height=200");
        }


        function matchMe() {
            <% if (versionChainReliable && !isLinkedToDemographic) { %>
            popupStart(360, 680, '${pageContext.request.contextPath}/oscarMDS/SearchPatient?labType=HL7&segmentID=<carlos:encode value='<%= segmentID %>' context="javaScript"/>&name=<%=java.net.URLEncoder.encode(handler.getLastName()+", "+handler.getFirstName(), StandardCharsets.UTF_8)%>', 'searchPatientWindow');
            <% } %>
        }


        function getCsrfToken() {
            var el = document.querySelector('input[name="CSRF-TOKEN"]');
            if (!el) {
                console.warn('CSRF-TOKEN hidden input not found. POST requests will be rejected.');
                return '';
            }
            return el.value;
        }

        function handleLab(formid, labid, action, beforeAcknowledge) {
            var url = '<%= request.getContextPath() %>/documentManager/InboxManageLabPatient';
            var params = new URLSearchParams({labid: labid});
            // This link check gates Acknowledge and Comment; the page's CSRF-TOKEN input can still be
            // empty here, and a rejected check would stop either action (#1408).
            return carlosEnsureCsrfParam(params, '<carlos:encode value='<%= request.getContextPath() %>' context="javaScriptBlock"/>').then(function () {
                return fetch(url, {
                    method: 'POST',
                    headers: {'Content-Type': 'application/x-www-form-urlencoded'},
                    body: params.toString()
                });
            })
            .then(function(response) { return response.json(); })
            .then(function(json) {
                if (json != null) {
                    var success = json.isLinkedToDemographic;
                    var demoid = '';
                    //check if lab is linked to a providers
                    if (success) {
                        console.log("Lab IS linked to demographic: " + success);
                        console.log("Processing action: " + action);

                        if (action === 'ackLab') {
                            console.log("Acknowledging lab results");
                            if (confirmAck()) {
                                console.log("Acknowledge confirmed. Labid: " + labid);
                                return Promise.resolve(beforeAcknowledge ? beforeAcknowledge() : undefined).then(function () {
                                    document.getElementById("labStatus_" + labid).value = "A";
                                    return updateStatus(formid, Boolean(beforeAcknowledge));
                                });
                            }
                        } else if (action === 'msgLab') {
                            console.log("Sending message about lab. Demoid: " + demoid);
                            demoid = json.demoId;
                            if (demoid != null && demoid.length > 0) {
                                window.popup(700, 960, '${pageContext.request.contextPath}/messenger/SendDemoMessage?demographic_no=' + encodeURIComponent(demoid), 'msg');
                            }
                        } else if (action === 'msgLabRecall') {
                            demoid = json.demoId;
                            if (demoid != null && demoid.length > 0) {
                                window.popup(700, 980, '${pageContext.request.contextPath}/messenger/SendDemoMessage?demographic_no=' + encodeURIComponent(demoid) + "&recall", 'msgRecall');
                                window.popup(450, 600, '${pageContext.request.contextPath}/tickler/ForwardDemographicTickler?docType=HL7&docId=' + encodeURIComponent(labid) + '&demographic_no=' + encodeURIComponent(demoid) + '<carlos:encode value='<%= ticklerAssignee %>' context="javaScript"/>&priority=<carlos:encode value='<%= recallTicklerPriority %>' context="javaScript"/>&recall', 'ticklerRecall');
                            }
                        } else if (action === 'ticklerLab') {
                            console.log("Setting lab Tickler. Labid: " + labid + " Demoid: " + demoid);
                            demoid = json.demoId;
                            if (demoid != null && demoid.length > 0) {
                                window.popup(450, 600, '${pageContext.request.contextPath}/tickler/ForwardDemographicTickler?docType=HL7&docId=' + encodeURIComponent(labid) + '&demographic_no=' + encodeURIComponent(demoid), 'tickler');
                            }
                        } else if (action === 'addComment') {
                            console.log("Adding comment. Formid: " + formid + " labid: " + labid);
                            addComment(formid, labid);
                        }

                    } else {
                        console.log("Lab is NOT linked to demographic: " + success);
                        console.log("Processing action: " + action);

                        if (action === 'ackLab') {
                            if (confirmAckUnmatched()) {
                                return Promise.resolve(beforeAcknowledge ? beforeAcknowledge() : undefined).then(function () {
                                    document.getElementById("labStatus_" + labid).value = "A";
                                    return updateStatus(formid, Boolean(beforeAcknowledge));
                                });
                            } else {
                                matchMe();
                            }

                        } else {
                            alert("Please relate lab to a patient");
                            matchMe();
                        }
                    }
                }
            })
            .catch(function(error) {
                if (beforeAcknowledge) throw error;
                console.error('Failed to process lab action:', error);
                alert('An error occurred while processing this lab. Please refresh the page and try again.');
            });
        }

        function confirmAck() {
            <% if (props.getProperty("confirmAck", "").equals("yes")) { %>
            return confirm('${carlos:forJavaScript(msgAck)}');
            <% } else { %>
            return true;
            <% } %>
        }

        function confirmCommentUnmatched() {
            return confirm('${carlos:forJavaScript(msgAckUnmatched)}');
        }

        function confirmAckUnmatched() {
            return confirm('${carlos:forJavaScript(msgAckUnmatched)}');
        }

        /** Submits one unlink per report at a time, retaining failed reasons and separating success from refresh errors. */
        function unlinkDemographic(labNo, assignmentRevision) {
            var inFlight = unlinkDemographic.inFlight || (unlinkDemographic.inFlight = new Set());
            if (inFlight.has(String(labNo))) return false;
            var reasons = unlinkDemographic.reasons || (unlinkDemographic.reasons = Object.create(null));
            var reason = reasons[String(labNo)] || "Incorrect demographic";
            reason = prompt('${carlos:forJavaScript(msgUnlink)}', reason);

            //must include reason
            if (reason == null || reason.length === 0) {
                return false;
            }

            reasons[String(labNo)] = reason;
            var urlStr = '<%=request.getContextPath()%>' + "/lab/CA/ALL/UnlinkDemographic";
            var dataStr = "reason=" + encodeURIComponent(reason) + "&labNo=" + encodeURIComponent(labNo)
                    + "&assignmentRevision=" + encodeURIComponent(assignmentRevision) + "&CSRF-TOKEN=" + encodeURIComponent(getCsrfToken());
            inFlight.add(String(labNo));
            Promise.resolve().then(function() { return fetch(urlStr, {
                method: 'POST',
                headers: {'Content-Type': 'application/x-www-form-urlencoded'},
                body: dataStr
            }); })
            .then(function(response) {
                if (response.status === 409) {
                    var conflict = new Error('Assignment changed');
                    conflict.status = 409;
                    throw conflict;
                }
                return response.json().then(function(data) {
                    if (!response.ok || data.success !== true) {
                        throw new Error('The lab could not be unlinked.');
                    }
                    return data;
                });
            })
            .then(function(data) {
                if (data.success) {
                    delete reasons[String(labNo)];
                    // Unlink archives the readings the report filed to the chart (#6214). The reload
                    // below would discard a notice shown now, so the reloaded page shows it.
                    rememberUnlinkNotice(labNo, data.archivedMeasurementCount);
                    // A navigation problem must not undo a confirmed unlink outcome.
                    var refreshFailed = false;
                    try {
                        if (top.opener && !top.opener.closed) top.opener.location.reload();
                    } catch (refreshError) {
                        refreshFailed = true;
                        console.error('Lab unlinked; inbox refresh failed:', refreshError);
                    }
                    try {
                        window.location.reload();
                    } catch (refreshError) {
                        refreshFailed = true;
                        console.error('Lab unlinked; report refresh failed:', refreshError);
                    }
                    if (refreshFailed) {
                        alert('The lab was unlinked. Refresh the report and inbox manually to update their displayed status.');
                    }
                }
            })
            .catch(function(error) {
                console.error('Failed to unlink demographic:', error);
                if (error.status === 409) {
                    alert('${carlos:forJavaScript(assignmentConflict)}');
                    return;
                }
                alert('The unlink could not be confirmed. Your reason is retained on this page for retry. Refreshing will clear the reason.');
            })
            .finally(function() {
                inFlight.delete(String(labNo));
            });
        }

        /** Session key of the one-shot notice that a confirmed unlink archived readings (#6214). */
        var UNLINK_NOTICE_KEY = 'carlos.lab.unlinkArchivedNotice';
        /** How long the notice stays while this window has focus, and how old a kept notice may be. */
        var UNLINK_NOTICE_VISIBLE_MS = 10000;
        var UNLINK_NOTICE_MAX_AGE_MS = 120000;

        /**
         * Keeps the server's count of archived readings for the page that reloads after a confirmed
         * unlink. Storage that is unavailable or full loses only the notice, never the unlink.
         */
        function rememberUnlinkNotice(labNo, archived) {
            if (!Number.isInteger(archived) || archived < 1) return;
            try {
                window.sessionStorage.setItem(UNLINK_NOTICE_KEY,
                        JSON.stringify({labNo: String(labNo), archived: archived, at: Date.now()}));
            } catch (storageError) {
                // Private browsing or a disabled store: the unlink stands without its notice.
            }
        }

        /**
         * Shows once, as a Bootstrap alert, the notice a confirmed unlink of this report left for the
         * reloaded page. It closes itself once this window has had focus for a while (the patient
         * search that opens for an unmatched lab can take the focus first) or on its close button. A
         * notice appears in the matching report's section, including secondary reports in All view.
         */
        function showUnlinkNotice() {
            var notice;
            try {
                var kept = window.sessionStorage.getItem(UNLINK_NOTICE_KEY);
                window.sessionStorage.removeItem(UNLINK_NOTICE_KEY);
                notice = kept ? JSON.parse(kept) : null;
            } catch (storageError) {
                return;
            }
            var age = notice ? Date.now() - notice.at : NaN;
            if (!notice || typeof notice.labNo !== 'string' || !/^[1-9]\d*$/.test(notice.labNo)
                    || !Number.isInteger(notice.archived) || notice.archived < 1 || !(age >= 0 && age <= UNLINK_NOTICE_MAX_AGE_MS)) {
                return;
            }
            var report = document.getElementById('lab_' + notice.labNo);
            if (!report) return;

            var box = document.createElement('div');
            box.className = 'alert alert-info alert-dismissible fade show shadow position-fixed top-0 start-50 translate-middle-x mt-2 DoNotPrint';
            box.style.zIndex = '1080';
            box.style.width = 'min(40rem, calc(100vw - 2rem))';
            // The page sets a 12px line height for the report table; give the notice room to wrap.
            box.style.lineHeight = '1.4';
            box.setAttribute('role', 'status');
            box.setAttribute('aria-live', 'polite');
            box.setAttribute('data-carlos-lab-unlink-notice', String(notice.archived));
            var text = document.createElement('span');
            text.textContent = '${carlos:forJavaScript(msgUnlinkArchived)}'.replace('{0}', String(notice.archived));
            box.appendChild(text);
            var close = document.createElement('button');
            close.type = 'button';
            close.className = 'btn-close';
            close.setAttribute('aria-label', '${carlos:forJavaScript(msgUnlinkNoticeClose)}');
            box.appendChild(close);

            var timer = null;
            var closed = false;
            function arm() {
                window.clearTimeout(timer);
                timer = window.setTimeout(dismiss, UNLINK_NOTICE_VISIBLE_MS);
            }
            function disarm() {
                window.clearTimeout(timer);
                timer = null;
            }
            function dismiss() {
                if (closed) return;
                closed = true;
                disarm();
                window.removeEventListener('focus', arm);
                window.removeEventListener('blur', disarm);
                if (window.bootstrap && window.bootstrap.Alert) {
                    window.bootstrap.Alert.getOrCreateInstance(box).close();
                } else {
                    box.remove();
                }
            }
            close.addEventListener('click', dismiss);
            window.addEventListener('focus', arm);
            window.addEventListener('blur', disarm);
            report.insertBefore(box, report.firstChild);
            box.scrollIntoView({block: 'nearest'});
            if (document.hasFocus()) arm();
        }

        function addComment(formid, labid) {
            var url = '<%=request.getContextPath()%>' + "/oscarMDS/AddReportComment";

            var labStatusEl = document.getElementById("labStatus_" + labid);
            if (labStatusEl && labStatusEl.value === "") {
                labStatusEl.value = "N";
            }

            var formEl = document.getElementById(formid);
            if (!formEl) {
                console.error("Form not found: " + formid);
                return;
            }
            var params = new URLSearchParams(new FormData(formEl));
            console.log(url);
            // The form's CSRF-TOKEN input can still be empty here; never post an empty token (#1408).
            carlosEnsureCsrfParam(params, '<carlos:encode value='<%= request.getContextPath() %>' context="javaScriptBlock"/>').then(function () {
                return fetch(url, {
                    method: 'POST',
                    headers: {'Content-Type': 'application/x-www-form-urlencoded'},
                    body: params.toString()
                });
            })
            .then(function(response) {
                // fetch resolves on an HTTP error too; only a saved comment may reload the viewer.
                if (!response.ok) {
                    throw new Error('Add comment failed with HTTP ' + response.status);
                }
                delete addComment.unsaved[String(labid)];
                window.location.reload();
            })
            .catch(function(error) {
                console.error('Failed to add comment:', error);
                if (formEl.comment) {
                    addComment.unsaved[String(labid)] = formEl.comment.value;
                }
                alert('The comment was not saved. Your text is retained on this page: choose Comment to try again. Refreshing will clear it.');
            });
        }
        // Comments the server refused, by report, so a retry does not lose the clinician's text.
        addComment.unsaved = {};
        function submitLabel(lblval, segmentID) {
            var ackForm = document.forms['acknowledgeForm_' + segmentID];
            var labForm = document.forms['labLabelForm_' + segmentID];
            if (ackForm && ackForm.label && labForm && labForm.label) {
                labForm.label.value = ackForm.label.value;
            }
        }

        const labConfigs = <%=labValueHxJson%>;
        console.log("config "+labConfigs);
        const abnormalLabs = [];

        function loadHL7hx() {
            const start = Date.now();
             
            // First pass: check for current values out of range
            // note that tr.NormalRes can occur for abnormal labs without stated normal ranges    
            const rows = document.querySelectorAll("tr.NormalRes, tr.AbnormalRes, tr.HiLoRes");
            rows.forEach(row => {
                const cells = row.querySelectorAll("td");
                cells.forEach((cell, i) => {
                    const anchors = cell.querySelectorAll("a");
                    anchors.forEach(a => {
                        const testName = a.textContent.trim();
                        const lab = labConfigs.find(l => testName === l.testName);
                        if (lab && i + 1 < cells.length) {
                            const resultText = cells[i + 1].textContent.trim();
                            const normalizedResult = resultText.replace(/^[<>]=?\s*/, ""); // handle result <10 and 1x10E12
                            const value = parseFloat(normalizedResult);
                            if (!isNaN(value) && (value < lab.normalRange.min || value > lab.normalRange.max)) {
                                if (!abnormalLabs.includes(lab)) {
                                    abnormalLabs.push(lab);
                                }
                            }
                        }
                    });
                });
            });
            console.log("of "+rows.length +" abnormal Labs "+abnormalLabs.length +" to be checked");
               
          // Fetch and insert only for abnormal labs
          fetchLabsSequentially().then(() => {
              const ms = Date.now() - start;
              console.log("All labs fetched and inserted in "+Math.floor(ms / 100)/10+" sec");
          });
        }

        async function fetchLabsSequentially() {
          for (let i = 0; i < abnormalLabs.length; i++) {
              const lab = abnormalLabs[i];
      
              // Fetch values for this lab
              await fetchLabValues(lab, demographicNo);
      
              // Insert values immediately after fetching
              insertLabValues(lab);
              console.log("Inserted values for "+lab.name);
          }      
      }

      async function fetchLabValues(lab, demographicNo) {
          const newURL = "<%=request.getContextPath()%>/lab/CA/ON/ViewLabValues?testName=" + encodeURIComponent(lab.testName) +
            "&demo=" + encodeURIComponent(demographicNo) + "&labType=HL7&identifier=" + encodeURIComponent(lab.LOINC);      
     
          try {
              const response = await fetch(newURL);
      
              if (!response.ok) {
                  console.warn("Failed to fetch lab: " + lab.name + " — status: " + response.status);
                  return;
              }
      
              const responseText = await response.text();
      
              // Convert returned HTML into a DOM document
              const parser = new DOMParser();
              const doc = parser.parseFromString(responseText, "text/html");
      
              // Select all result rows
              const rows = doc.querySelectorAll(
                  "tr.NormalRes, tr.AbnormalRes, tr.LoRes, tr.HiLoRes"
              );
      
              rows.forEach((row) => {
                  const cells = row.querySelectorAll("td");
                  if (cells.length < 6) return;
                  const value = cells[1].textContent.trim();
                  const dateTime = cells[5].textContent.trim();
                  // Extract only the YYYY-MM-DD part
                  const dateMatch = dateTime.match(/^(\d{4}-\d{2}-\d{2})/);
                  if (!dateMatch) return;
                  if (lab.values.length < 10) {
                      lab.values.push(value);
                      lab.dates.push(dateMatch[1]);
                  }
              });
          } catch (error) {
              console.error("Error fetching lab: "+ lab.name, error);
          }
      }

      function insertLabValues(lab) {
          const rows = document.querySelectorAll("tr.NormalRes, tr.AbnormalRes, tr.HiLoRes");
      
          rows.forEach((row) => {
              const cells = row.querySelectorAll("td");
      
              cells.forEach((cell, cellIndex) => {
                  const anchors = cell.querySelectorAll("a");
                  anchors.forEach((a) => {
                      const anchorText = a.textContent.replace(/\s+/g, " ").trim();
      
                        if (anchorText === lab.testName) {
                          const resultCell = cells[cellIndex + 1];
                          if (resultCell) {
                              const resultText = resultCell.textContent.trim();
                              const normalizedResult = resultText.replace(/^[<>]=?\s*/, "");
                              const recentResult = parseFloat(normalizedResult);      
      
                              if (!isNaN(recentResult) &&
                                  (recentResult < lab.normalRange.min || recentResult > lab.normalRange.max)) {
                                  const span = document.createElement("span");
                                  span.style.marginLeft = "10px";
                                  span.style.color = "#000080";
                                  span.textContent = ` (\${lab.values.slice(1, 3).join(" / ")})`;
      
                                  const tooltip = document.createElement("div");
                                  tooltip.className = "custom-tooltip";

                                  lab.values.forEach((val, i) => {
                                      const rowEl = document.createElement("div");
                                      const valueEl = document.createElement("strong");
                                      valueEl.textContent = val;

                                      const dateEl = document.createElement("strong");
                                      dateEl.style.color = "#36454F";
                                      dateEl.textContent = lab.dates[i];
                                      rowEl.append(valueEl, document.createTextNode(" "), dateEl);
                                      tooltip.appendChild(rowEl);
                                  });
                                  tooltip.style.position = "absolute";
                                  tooltip.style.background = "#fefefe";
                                  tooltip.style.border = "1px solid #ccc";
                                  tooltip.style.padding = "6px 8px";
                                  tooltip.style.boxShadow = "2px 2px 6px rgba(0,0,0,0.2)";
                                  tooltip.style.borderRadius = "4px";
                                  tooltip.style.whiteSpace = "nowrap";
                                  tooltip.style.zIndex = "1000";
                                  tooltip.style.display = "none";
                                  tooltip.style.fontSize = "12px";
      
                                  document.body.appendChild(tooltip);
      
                                  span.addEventListener("mouseover", (e) => {
                                      tooltip.style.left = (e.pageX + 10) + "px";
                                      tooltip.style.top = (e.pageY + 10) + "px";
                                      tooltip.style.display = "block";
                                  });
      
                                  span.addEventListener("mousemove", (e) => {
                                      tooltip.style.left = (e.pageX + 10) + "px";
                                      tooltip.style.top = (e.pageY + 10) + "px";
                                  });
      
                                  span.addEventListener("mouseout", () => {
                                      tooltip.style.display = "none";
                                  });
      
                                  resultCell.appendChild(span);
                              }
                          }
                      }
                  });
              });
          });
      }
      
    </script>

    <script src="${pageContext.request.contextPath}/share/javascript/labFiling.js"></script>
</head>

<body onLoad="javascript:matchMe(); loadHL7hx(); showUnlinkNotice();">
<% if (!versionChainReliable) { %>
<div class="alert alert-warning" role="alert" data-carlos-hl7-chain-warning="unavailable"><fmt:message key="cml.versionChain.unavailable"/></div>
<% } %>

<!-- form forwarding of the lab -->
<%
    // In the All view show the report's follow-ups once, alongside the selected version.
    int ticklerIndex = Arrays.asList(segmentIDs).indexOf(segmentID);
    for (int idx = 0; idx < segmentIDs.length; ++idx) {

        if (remoteFacilityIdString == null) {
            segmentID = segmentIDs[idx];
            ackList = AcknowledgementData.getAcknowledgements(segmentID);
            handler = handlers.get(idx);
        }

        boolean notBeenAcked = ackList.size() == 0;
        boolean ackFlag = false;
        String labStatus = "";
        if (ackList != null) {
            for (int i = 0; i < ackList.size(); i++) {
                ReportStatus reportStatus = ackList.get(i);
                if (providerNo.equals(reportStatus.getOscarProviderNo())) {
                    labStatus = reportStatus.getStatus();
                    if (labStatus.equals("A")) {
                        ackFlag = true;//lab has been ack by this providers.
                        break;
                    }
                }
            }
        }

        Hl7TextInfoDao hl7TextInfoDao = (Hl7TextInfoDao) SpringUtils.getBean(Hl7TextInfoDao.class);
        int lab_no = Integer.parseInt(segmentID);
        Hl7TextInfo hl7Lab = hl7TextInfoDao.findLabId(lab_no);
        String label = "";
        if (hl7Lab != null && hl7Lab.getLabel() != null) label = hl7Lab.getLabel();

        boolean offerFiling = versionChainReliable && remoteFacilityIdString == null
                && SpringUtils.getBean(ProviderManager2.class).isHl7OfferFileForOthers(
                        loggedInInfo, loggedInInfo.getLoggedInProviderNo());
        java.util.Set<String> filingProviders = new java.util.HashSet<>();
        PropertyDao filingProperties = SpringUtils.getBean(PropertyDao.class);
        String ackLabFunc;
        if (offerFiling) {
            ackLabFunc = "openLabFilingDialog('" + SafeEncode.forJavaScriptAttribute(segmentID) + "',true);";
        } else if (skipComment) {
            ackLabFunc = "handleLab('acknowledgeForm_" + SafeEncode.forJavaScriptAttribute(segmentID) + "','" + SafeEncode.forJavaScriptAttribute(segmentID) + "','ackLab');";
        } else {
            ackLabFunc = "getComment('ackLab', " + SafeEncode.forJavaScriptAttribute(segmentID) + ");";
        }

%>
<script type="text/javascript">

    document.addEventListener('DOMContentLoaded', function () {
        var btn = document.getElementById('createLabel_<carlos:encode value='<%= segmentID %>' context="javaScript"/>');
        var removeBtn = document.getElementById('removeLabel_<carlos:encode value='<%= segmentID %>' context="javaScript"/>');
        if (btn) {
            btn.addEventListener('click', function () {
                var labelInput = document.getElementById('label_<carlos:encode value='<%= segmentID %>' context="javaScript"/>');
                changeLabel('<%=request.getContextPath()%>/lab/CA/ALL/createLabLabel', labelInput ? labelInput.value : '');
            });
        }
        if (removeBtn) {
            removeBtn.addEventListener('click', function () {
                if (confirm('${carlos:forJavaScript(msgConfirmRemoveLabel)}')) changeLabel('<%=request.getContextPath()%>/lab/CA/ALL/RemoveLabLabel', '');
            });
        }

        // The page shows the change only once the server has stored it.
        function changeLabel(address, label) {
            var labNo = document.getElementById('labNum_<carlos:encode value='<%= segmentID %>' context="javaScript"/>');
            var params = new URLSearchParams();
            if (labNo) params.append('lab_no', labNo.value);
            params.append('label', label);
            var csrfToken = getCsrfToken();
            if (csrfToken) params.append('CSRF-TOKEN', csrfToken);
            fetch(address, {
                method: 'POST',
                headers: {'Content-Type': 'application/x-www-form-urlencoded'},
                body: params.toString()
            })
            .then(function(response) {
                if (!response.ok) {
                    alert(response.status === 400
                        ? '${carlos:forJavaScript(msgLabelRequired)}' : '${carlos:forJavaScript(msgLabelNotSaved)}');
                    return;
                }
                var spanI = document.querySelector('#labelspan_<carlos:encode value='<%= segmentID %>' context="javaScript"/> i');
                if (spanI) spanI.textContent = label || '(not set)';
                if (removeBtn) removeBtn.hidden = !label;
                var ackForm = document.forms['acknowledgeForm_<carlos:encode value='<%= segmentID %>' context="javaScript"/>'];
                if (ackForm && ackForm.label) ackForm.label.value = '';
            })
            .catch(function(error) {
                console.error('Error saving lab label:', error);
                alert('${carlos:forJavaScript(msgLabelNotSaved)}');
            });
        }
    });

    var _in_window = <%= request.getParameter("inWindow") == null || "true".equals(request.getParameter("inWindow")) %><%-- nosemgrep: java.jsp.jsp-scriptlet-xss.jsp-scriptlet-xss --%>;
    var contextpath = "<%=request.getContextPath()%>";

</script>

<script>
    //first check to see if lab is linked, if it is, we can send the demographicNo to the macro
    function runMacro(name, formid, closeOnSuccess) {
        var url = '<%=request.getContextPath()%>/documentManager/InboxManageLabPatient';
        var params = new URLSearchParams({labid: '<carlos:encode value='<%= segmentID %>' context="javaScript"/>'});
        // The macro's link check is a POST too; it must not go out with an empty token either (#1408).
        carlosEnsureCsrfParam(params, '<carlos:encode value='<%= request.getContextPath() %>' context="javaScriptBlock"/>').then(function () {
            return fetch(url, {
                method: 'POST',
                headers: {'Content-Type': 'application/x-www-form-urlencoded'},
                body: params.toString(),
                credentials: 'same-origin'
            });
        })
        .then(function(response) { return response.json(); })
        .then(function(json) {
            if (json != null) {
                var success = json.isLinkedToDemographic;
                var demoid = '';
                if (success) {
                    demoid = json.demoId;
                }
                runMacroInternal(name, formid, closeOnSuccess, demoid);
            }
        })
        .catch(function(error) {
            console.error('Failed to run macro:', error);
            alert('An error occurred while running the macro. Please refresh and try again.');
        });
    }

    function runMacroInternal(name, formid, closeOnSuccess, demographicNo) {
        var url = '<%=request.getContextPath()%>' + "/oscarMDS/RunMacro?name=" + encodeURIComponent(name) + (demographicNo.length > 0 ? "&demographicNo=" + encodeURIComponent(demographicNo) : "");
        var formEl = document.getElementById(formid);
        var params = new URLSearchParams(new FormData(formEl));

        // The form's CSRF-TOKEN input can still be empty here; never post an empty token (#1408).
        carlosEnsureCsrfParam(params, '<carlos:encode value='<%= request.getContextPath() %>' context="javaScriptBlock"/>').then(function () {
            return fetch(url, {
                method: 'POST',
                headers: {'Content-Type': 'application/x-www-form-urlencoded'},
                body: params.toString(),
                credentials: 'same-origin'
            });
        })
        .then(function(response) {
            if (!response.ok) {
                throw new Error('Macro execution failed (HTTP ' + response.status + ')');
            }
            return response.json();
        })
        .then(function(json) {
            if (json && json.success) {
                // Tell the Inboxhub on EVERY macro that ACKNOWLEDGED, not only when the macro
                // is configured to close the window: a macro that acknowledges without
                // closeOnSuccess used to leave the inbox untouched, so the lab it had just
                // acknowledged sat in the list until the clinician reloaded the page.
                //
                // Gated on json.acknowledged rather than json.success, because a macro need
                // not acknowledge anything — one that only files a tickler succeeds and leaves
                // the lab NEW, and telling the inbox to drop it would hide a lab nobody has
                // dealt with.
                if (json.acknowledged) {
                    notifyInboxhubAfterMacro(formid, json.clearedCount, json);
                }
                if (closeOnSuccess) {
                    closeLabAfterMacro(formid, json.acknowledged);
                }
            } else {
                var message = json && json.error ? json.error : 'Macro execution failed. Please try again.';
                alert(message);
            }
        })
        .catch(function(error) {
            console.error('Failed to run macro:', error);
            alert('An error occurred while running the macro. Please refresh and try again.');
        });
    }

    /**
     * Closes or hides the lab window a macro was run from.
     *
     * closeOnSuccess is about this window, not about the inbox: taking the lab out of the
     * inbox is gated on the macro having ACKNOWLEDGED it. A macro that only files a tickler
     * closes its window and leaves the lab in the inbox, where it still belongs — hiding it
     * there would make an unacknowledged result look dealt with.
     *
     * @param {string} formid id of the acknowledge form the macro was run against
     * @param {boolean} acknowledged whether the macro actually acknowledged the lab
     */
    function closeLabAfterMacro(formid, acknowledged) {
        var formEl = document.getElementById(formid);
        var elements = (formEl && formEl.elements) ? formEl.elements : null;
        var segmentId = (elements && elements.segmentID) ? elements.segmentID.value : '';
        var labType = (elements && elements.labType) ? elements.labType.value : 'HL7';

        if (window.frameElement) {
            if (acknowledged) {
                var card = window.frameElement.closest('.document-card.card');
                if (card) {
                    card.style.display = 'none';
                }
            }
            return;
        }

        if (typeof _in_window !== 'undefined' && _in_window) {
            // The row only. The counters were already dealt with by notifyInboxhubAfterMacro,
            // which ran before this and falls back to the opener itself when the broadcast
            // could not be posted — closing the window is not the right thing to hang that on,
            // since a macro with closeOnSuccess:false never gets here at all.
            //
            // removeReport is the last resort for an opener with neither newer function: an
            // acknowledged row left on screen reads as "the acknowledgement did nothing",
            // which is worse than a badge one out that the next page load corrects.
            if (acknowledged && self.opener && segmentId.length > 0) {
                if (typeof self.opener.removeInboxhubRow === 'function') {
                    self.opener.removeInboxhubRow(segmentId, labType);
                } else if (typeof self.opener.removeReport === 'function') {
                    self.opener.removeReport(segmentId, labType);
                }
            }
            window.close();
            return;
        }

        if (acknowledged && segmentId.length > 0) {
            var inlineCard = document.getElementById('labdoc_' + segmentId);
            if (inlineCard) {
                inlineCard.style.display = 'none';
            }
        }
    }

    /**
     * Asks the Inboxhub to refresh, naming the lab that was just acknowledged.
     *
     * The id matters: the inbox re-fetches only the result LIST, while the
     * Documents/Labs/HRMs counters come from the surrounding form page. Without the id
     * the counters keep counting the acknowledged lab until a full page reload, which
     * reads to a clinician as "the acknowledgement did nothing".
     *
     * The type travels with it because segment ids are NOT unique across report types —
     * documents, HRM reports and HL7 labs have independent key sequences — so an id on
     * its own can name a document's inbox row as readily as this lab's.
     *
     * The server's clearedCount travels with it because those counters count ROUTING rows,
     * one per lab VERSION, while the list shows one collapsed row per chain. Acknowledging
     * a two-version lab removes one row and clears two counted rows, and only the server
     * knows the chain — this page never sees it.
     *
     * @param {string} formid id of the acknowledge form the macro was run against
     * @param {number} clearedCount routing rows the server reported clearing
     * @return {boolean} whether the inbox was reached, by either route
     */
    function notifyInboxhubAfterMacro(formid, clearedCount, chain) {
        var segmentId = '';
        var labType = 'HL7';
        if (formid) {
            var formEl = document.getElementById(formid);
            var elements = (formEl && formEl.elements) ? formEl.elements : null;
            if (elements && elements.segmentID) {
                segmentId = elements.segmentID.value;
            }
            if (elements && elements.labType) {
                labType = elements.labType.value;
            }
        }
        try {
            var bc = new BroadcastChannel('inboxhub-refresh');
            bc.postMessage({
                action: 'refresh',
                segmentID: segmentId,
                labType: labType,
                clearedCount: clearedCount,
                retainedVersionIds: chain ? [] : undefined,
                affectedVersionIds: chain?.affectedVersionIds
            });
            bc.close();
            return true;
        } catch (e) {
            // BroadcastChannel unsupported. Reach the inbox window directly instead, HERE
            // rather than in the caller: a macro with closeOnSuccess:false never closes this
            // window, so hanging the fallback off the close path left exactly the macros this
            // PR exists to fix with a stale row and a stale badge.
            return dropFromInboxhubDirectly(segmentId, labType, clearedCount, chain);
        }
    }

    /**
     * Tells the inbox window directly, for browsers with no BroadcastChannel.
     *
     * The inbox is either the window that opened this popup, or — in preview mode — the one
     * this iframe sits in. Both are same-origin; the guard is that window.parent is this
     * window for a top-level page, and that an opener severed by COOP (which is why the
     * broadcast is the primary channel) leaves nothing to call.
     *
     * dropAcknowledgedInboxhubItem is the same function the broadcast listener runs, so those
     * two routes remove the row AND move the counters by the server's count — the whole job,
     * once, guarded against a repeat by the same per-item key.
     *
     * The last two rungs are best-effort compatibility: an Inboxhub loaded before this
     * release has removeReport but none of the newer functions, and it cannot be told how many
     * routing rows were cleared — it drops the row and takes one off the badge. That leaves
     * the badge possibly short of the server's figure until the next page load, which is a
     * great deal better than leaving an acknowledged lab on screen. Both window shapes get
     * that rung: an older inbox can be showing preview cards in an iframe just as readily as
     * it can have opened this window.
     *
     * @return {boolean} whether an inbox window was actually reached
     */
    function dropFromInboxhubDirectly(segmentId, labType, clearedCount, chain) {
        if (!segmentId || segmentId.length === 0) { return false; }
        try {
            var inbox = null;
            var legacyInbox = false;
            if (self.opener && typeof self.opener.dropAcknowledgedInboxhubItem === 'function') {
                inbox = self.opener;
            } else if (window.parent !== window
                    && typeof window.parent.dropAcknowledgedInboxhubItem === 'function') {
                inbox = window.parent;
            } else if (self.opener && typeof self.opener.removeReport === 'function') {
                inbox = self.opener;
                legacyInbox = true;
            } else if (window.parent !== window
                    && typeof window.parent.removeReport === 'function') {
                inbox = window.parent;
                legacyInbox = true;
            }
            if (!inbox) { return false; }
            var handledInPlace = false;
            if (legacyInbox) {
                inbox.removeReport(segmentId, labType);
            } else {
                // Returns whether the inbox dealt with the item AND needs no re-sync. That
                // second half matters here: the inbox pages by offset, so while pages remain
                // unloaded an acknowledgement shifts every later result up a place and the
                // next page would skip one. The condition lives in that function's contract
                // rather than being repeated here, so this route and the BroadcastChannel
                // listener cannot drift apart. An inbox from before that return value
                // existed answers undefined, which falls through to the re-fetch below
                // exactly as it always did.
                handledInPlace = inbox.dropAcknowledgedInboxhubItem(segmentId, labType, clearedCount,
                        chain ? [] : undefined, chain?.affectedVersionIds) === true;
            }
            // Only when the inbox could not deal with the item itself. It drops the row or
            // the preview card and moves the counters in place; re-fetching on top of that
            // re-runs the whole search, costs the clinician their place in the list and, in
            // preview mode, reloads every remaining card's iframe. A legacy inbox has no
            // preview-card removal at all, so it still needs the re-fetch to clear the card
            // — and a macro with closeOnSuccess:false never closes the window that would
            // otherwise have hidden it.
            if (!handledInPlace && typeof inbox.fetchInboxhubData === 'function') {
                inbox.fetchInboxhubData();
            }
            return true;
        } catch (e) {
            // No reachable inbox window; the item is hidden locally either way.
            return false;
        }
    }

    // Fetch CSRF token from CSRFGuard servlet and populate hidden inputs
    fetchCsrfToken('<carlos:encode value='<%= request.getContextPath() %>' context="javaScriptBlock"/>');
</script>

<div id="lab_<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>">

        <c:set var="hasDuplicateInfo" value="${not empty duplicateOfLab}" />
        <c:set var="hasMissingTests" value="${not empty missingTests}" />
        <c:set var="showModal" value="${hasDuplicateInfo or hasMissingTests}" />



    <form name="labLabelForm_<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>" method='POST'
          action="<%=request.getContextPath()%>/lab/CA/ALL/createLabLabel">
        <input type="hidden" id="labellabNum_<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>" name="lab_no" value="<carlos:encode value='<%= String.valueOf(lab_no) %>' context="htmlAttribute"/>">
        <input type="hidden" id="label_<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>" name="label" value="<carlos:encode value='<%= label %>' context="htmlAttribute"/>">
    </form>

    <% if (offerFiling) { %>
    <dialog id="labFiling_<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>"
            data-lab-filing="<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>"
            data-reviewer-provider="<carlos:encode value='<%= loggedInInfo.getLoggedInProviderNo() %>' context="htmlAttribute"/>"
            data-endpoint="${pageContext.request.contextPath}/oscarMDS/FileLabsOnBehalf"
            data-error-message="<fmt:message key="lab.filing.error"/>"
            data-select-message="<fmt:message key="lab.filing.select"/>">
        <form method="post" action="${pageContext.request.contextPath}/oscarMDS/FileLabsOnBehalf">
            <h2><fmt:message key="lab.filing.title"/></h2>
            <label data-filing-comment><fmt:message key="oscarMDS.segmentDisplay.btnComment"/>
                <textarea name="comment" maxlength="2000" class="form-control"></textarea>
            </label>
            <details>
                <summary><fmt:message key="lab.filing.fileFor"/></summary>
                <p><fmt:message key="lab.filing.olderVersions"/></p>
                <% for (ReportStatus candidate : ackList) {
                    String target = candidate.getOscarProviderNo();
                    if (!"N".equals(candidate.getStatus()) || target == null || "0".equals(target)
                            || loggedInInfo.getLoggedInProviderNo().equals(target) || !filingProviders.add(target)) continue;
                    boolean allowed = filingProperties.isActiveBooleanProperty(
                            Property.PROPERTY_KEY.hl7_allow_others_file_for_you, target);
                %>
                <label class="d-block">
                    <input type="checkbox" name="providerNo"
                           value="<carlos:encode value='<%= target %>' context="htmlAttribute"/>" <%= allowed ? "" : "disabled" %>>
                    <carlos:encode value='<%= candidate.getProviderName() %>'/>
                    <% if (!allowed) { %> (<fmt:message key="lab.filing.optedOut"/>) <% } %>
                </label>
                <% } %>
            </details>
            <p data-filing-error role="alert" class="text-danger"></p>
            <button type="submit" class="btn btn-primary"><fmt:message key="global.btnSubmit"/></button>
            <button type="button" data-filing-cancel class="btn btn-secondary"><fmt:message key="global.btnCancel"/></button>
        </form>
    </dialog>
    <% } %>

    <fieldset <%= versionChainReliable ? "" : "disabled" %>>
    <form name="acknowledgeForm_<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>"
          id="acknowledgeForm_<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>" method="post" onsubmit="return false;"
          action="javascript:void(0);">
        <input type="hidden" name="CSRF-TOKEN" value="">

        <table style="width:100%;">
            <tr>
                <td style="vertical-align:top;">
                    <table class="MainTableTopRowRightColumn" style="width:100%;">
                        <tr>
                            <td>
                                <input type="hidden" name="segmentID"
                                       value="<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>">
                                <input type="hidden" name="multiID" value="<carlos:encode value='<%= multiLabId %>' context="htmlAttribute"/>">
                                <input type="hidden" name="providerNo" id="providerNo"
                                       value="<carlos:encode value='<%= providerNo %>' context="htmlAttribute"/>">
                                <input type="hidden" name="status" value="<carlos:encode value='<%= labStatus %>' context="htmlAttribute"/>"
                                       id="labStatus_<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>">
                                <input type="hidden" name="comment" value="">
                                <input type="hidden" name="labType" value="HL7">
                                <%
                                    if (!ackFlag && versionChainReliable) {
                                %>

                                <%
                                    UserPropertyDAO upDao = SpringUtils.getBean(UserPropertyDAO.class);
                                    UserProperty up = upDao.getProp(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), UserProperty.LAB_MACRO_JSON);

                                %>
<div class="d-flex align-items-center input-group-sm">
                                <%
                                    if (versionChainReliable && up != null && !StringUtils.isEmpty(up.getValue())) {

                                %>
                                <div class="dropdown macro-dropdown" style="display:inline-block;position:relative;">
                                    <button class="btn btn-outline-primary btn-sm dropdown-toggle" type="button" id="dropdownMenuButton1" data-bs-toggle="dropdown" aria-expanded="false">Macros</button>
                                    <ul class="dropdown-menu" aria-labelledby="dropdownMenuButton1">
                                        <%
                                            try {
                                                ObjectMapper mapper = new ObjectMapper();
                                                JsonNode macros = mapper.readTree(up.getValue());
                                                if (macros != null && macros.isArray()) {
                                                    for (int x = 0; x < macros.size(); x++) {
                                                        JsonNode macro = macros.get(x);
                                                        String name = macro.get("name").asText();
                                                        boolean closeOnSuccess = macro.has("closeOnSuccess") && macro.get("closeOnSuccess").asBoolean();

                                        %><li><a class="dropdown-item" href="javascript:void(0);"
                                             onClick="runMacro('<carlos:encode value='<%= name %>' context="javaScriptAttribute"/>','acknowledgeForm_<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/>',<%=closeOnSuccess%>)"><carlos:encode value='<%= name %>' context="html"/>
                                    </a></li><%
                                                }
                                            }
                                        } catch (Exception e) {
                                            MiscUtils.getLogger().warn("Invalid JSON for lab macros", e);
                                        }
                                    %>
                                      </ul>
                                    </div>
                                <% } %>

                                <input type="button" class="btn btn-sm btn-outline-primary"
                                       value="<fmt:message key="oscarMDS.segmentDisplay.btnAcknowledge"/>"
                                       onclick="<carlos:encode value='<%= ackLabFunc %>' context="htmlAttribute"/>">
                                <% } %>
                                <% if (offerFiling) { %>
                                <button type="button" class="btn btn-sm btn-outline-secondary" data-file-for="<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>"
                                        onclick="openLabFilingDialog('<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/>',false);"><fmt:message key="lab.filing.fileFor"/></button>
                                <% } %>
                                <% if (versionChainReliable) { %>
                                <input type="button" class="btn btn-sm btn-outline-secondary" value="<fmt:message key="oscarMDS.segmentDisplay.btnComment"/>"
                                       onclick="return getComment('addComment',<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/>);">
                                <input type="button" class="btn btn-sm btn-outline-secondary"
                                       value="<fmt:message key="oscarMDS.index.btnForward"/>"
                                       onClick="ForwardSelectedRows(<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/> + ':HL7', '', '')">
                                <% } %>
                                <input type="button" class="btn btn-sm btn-outline-secondary" value=" <fmt:message key="global.btnClose"/> "
                                       onClick="window.close()">
                                <input type="button" class="btn btn-sm btn-outline-secondary" value=" <fmt:message key="global.btnPrint"/> "
                                       onClick="printPDF('<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/>')" <%= versionChainReliable ? "" : "disabled" %>>

                                <input type="button" class="btn btn-sm btn-outline-secondary" value="Msg"
                                       onclick="handleLab('','<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/>','msgLab');">
                                <input type="button" class="btn btn-sm btn-outline-secondary" value="Tickler"
                                       onclick="handleLab('','<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/>','ticklerLab');">
                                <% if (versionChainReliable && remoteFacilityIdString == null) {
                                    pageContext.setAttribute("reportNo", segmentID);
                                    pageContext.setAttribute("reportRevision", SpringUtils.getBean(io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService.class)
                                            .hl7Revision(Integer.parseInt(segmentID)));
                                %>
                                <c:url var="reviewUrl" value="/oscarMDS/ViewPatientSearch"><c:param name="labNo" value="${reportNo}"/><c:param name="labType" value="HL7"/></c:url>
                                <a class="btn btn-sm btn-outline-secondary" target="_blank" rel="noopener"
                                   href="${carlos:forHtmlAttribute(reviewUrl)}"><fmt:message key="lab.assignment.review"/></a>
                                <input type="button" class="btn btn-sm btn-outline-secondary" value="<fmt:message key="oscarMDS.segmentDisplay.btnUnlinkDemo"/>"
                                       data-lab-no="${carlos:forHtmlAttribute(reportNo)}" data-assignment-revision="${carlos:forHtmlAttribute(reportRevision)}"
                                       onclick="unlinkDemographic(this.dataset.labNo, this.dataset.assignmentRevision)">
                                <% } %>

                                <% if (versionChainReliable && searchProviderNo != null) { // null if we were called from e-chart%>
                                <c:set var="__enc_1"><carlos:encode value='<%= segmentID %>' context="uriComponent"/></c:set>
                                <input type="button" class="btn btn-sm btn-outline-secondary" value=" <fmt:message key="oscarMDS.segmentDisplay.btnEChart"/>"
                                       onClick="popupStart(360, 680, '<%= request.getContextPath() %>/oscarMDS/SearchPatient?labType=HL7&segmentID=<carlos:encode value='${__enc_1}' context="javaScriptAttribute"/>&name=<carlos:encode value='<%= java.net.URLEncoder.encode(handler.getLastName()+", "+handler.getFirstName(), StandardCharsets.UTF_8) %>' context="javaScriptAttribute"/>', 'encounter')">
                                <% } %>
                                <input type="button" class="btn btn-sm btn-outline-secondary" value="Req# <carlos:encode value='<%= reqTableID %>' context="htmlAttribute"/>" title="Link to Requisition"
                                       onclick="linkreq('<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= reqID %>' context="javaScriptAttribute"/>');">


                                <% if (bShortcutForm) { %>
                                <c:set var="__enc_2"><carlos:encode value='<%= formName %>' context="uriComponent"/></c:set>
                                <c:set var="__enc_3"><carlos:encode value='<%= StringUtils.defaultString(demographicID) %>' context="uriComponent"/></c:set>
                                <input type="button" class="btn btn-sm btn-outline-secondary" value="<carlos:encode value='<%= formNameShort %>' context="htmlAttribute"/>"
                                       onClick="popupStart(700, 1024, ctx + '/form/forwardshortcutname?formname=<carlos:encode value='${__enc_2}' context="javaScriptAttribute"/>&demographic_no=<carlos:encode value='${__enc_3}' context="javaScriptAttribute"/>', '<carlos:encode value='<%= formNameShort %>' context="javaScriptAttribute"/>')">
                                <% } %>
                                <% if (bShortcutForm2) { %>
                                <c:set var="__enc_4"><carlos:encode value='<%= formName2 %>' context="uriComponent"/></c:set>
                                <c:set var="__enc_5"><carlos:encode value='<%= StringUtils.defaultString(demographicID) %>' context="uriComponent"/></c:set>
                                <input type="button" class="btn btn-sm btn-outline-secondary" value="<carlos:encode value='<%= formName2Short %>' context="htmlAttribute"/>"
                                       onClick="popupStart(700, 1024, ctx + '/form/forwardshortcutname?formname=<carlos:encode value='${__enc_4}' context="javaScriptAttribute"/>&demographic_no=<carlos:encode value='${__enc_5}' context="javaScriptAttribute"/>', '<carlos:encode value='<%= formName2Short %>' context="javaScriptAttribute"/>')">
                                <% } %>

                                <% if (recall) {%>
                                <input type="button" class="btn btn-sm btn-outline-secondary" value="Recall"
                                       onclick="handleLab('','<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/>','msgLabRecall');">
                                <%}%>
                                <%
                                    if (remoteLabKey == null || remoteLabKey.isEmpty()) {
                                %>

                                <% if (!label.equals(null) && !label.equals("")) { %>
                                <button type="button" class="btn btn-sm btn-outline-secondary" id="createLabel_<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>"
                                        value="Label"
                                        onclick="submitLabel(this, '<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/>');">Label
                                </button>
                                <%} else { %>
                                <button type="button" class="btn btn-sm btn-outline-secondary" id="createLabel_<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>"
                                        value="Label"
                                        onclick="submitLabel(this, '<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/>');">Label
                                </button>
                                <%} %>
                                <button type="button" class="btn btn-sm btn-outline-secondary" id="removeLabel_<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>"
                                        <% if (label.isEmpty()) { %>hidden<% } %>><fmt:message key="oscarMDS.segmentDisplay.btnRemoveLabel"/>
                                </button>
                                <input type="hidden" id="labNum_<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>" name="lab_no"
                                       value="<carlos:encode value='<%= String.valueOf(lab_no) %>' context="htmlAttribute"/>">
                                <input type="text" class="form-control form-control-sm" style="width: 140px; margin-top: 0px;" id="acklabel_<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>" name="label"
                                       value="">

                                <% String labelval = "";
                                    if (label != "" && label != null) {
                                        labelval = label;
                                    } else {
                                        labelval = "(not set)";

                                    } %>
                                <span id="labelspan_<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>"
                                      ><i><carlos:encode value='<%= labelval %>' context="html"/> </i></span>

                                <% } %>
</div>
                            <% if (remoteFacilityIdString == null && hl7Lab != null && "ExcellerisON".equals(handler.getMsgType())
                                        && StringUtils.isNotBlank(hl7Lab.getDiscipline())) { %>
                                <div class="text-break" data-testid="lab-discipline">
                                    <strong><fmt:message key="oscarMDS.index.msgDiscipline"/></strong>
                                    <span><carlos:encode value='<%= hl7Lab.getDiscipline() %>' context="html"/></span>
                                </div>
                                <% } %>
                                </td>
                        </tr>
                        <tr>
                            <td>


                            </td>

                        </tr>
                    </table>
                    <table style="width:100%; background-color:#9999CC;">
                        <%
                            if (multiLabId != null) {
                                String[] multiID = multiLabId.split(",");
                                if (multiID.length > 1) {
                        %>
                        <tr>
                            <td class="Cell" colspan="2" >
                                <div class="Field2">
                                    Version:&#160;&#160;
                                    <%
                                        for (int i = 0; i < multiID.length; i++) {
                                            if (multiID[i].equals(segmentID)) {
                                    %>v<%= i + 1 %>&#160;<%
                                } else {
                                    if (searchProviderNo != null) { // null if we were called from e-chart
                                %><a href="${pageContext.request.contextPath}/lab/CA/ALL/ViewLabDisplay?segmentID=<carlos:encode value='<%= multiID[i] %>' context="uriComponent"/>&multiID=<carlos:encode value='<%= multiLabId %>' context="uriComponent"/>&providerNo=<carlos:encode value='<%= providerNo %>' context="uriComponent"/>&searchProviderNo=<carlos:encode value='<%= searchProviderNo %>' context="uriComponent"/>">v<%= i + 1 %>
                                </a>&#160;<%
                                } else {
                                %><a href="${pageContext.request.contextPath}/lab/CA/ALL/ViewLabDisplay?segmentID=<carlos:encode value='<%= multiID[i] %>' context="uriComponent"/>&multiID=<carlos:encode value='<%= multiLabId %>' context="uriComponent"/>&providerNo=<carlos:encode value='<%= providerNo %>' context="uriComponent"/>">v<%= i + 1 %>
                                </a>&#160;<%
                                            }
                                        }
                                    }
//                                                if( multiID.length > 1 ) {
                                    if (searchProviderNo != null) { // null if we were called from e-chart
                                %><a href="${pageContext.request.contextPath}/lab/CA/ALL/ViewLabDisplay?segmentID=<carlos:encode value='<%= segmentID %>' context="uriComponent"/>&multiID=<carlos:encode value='<%= multiLabId %>' context="uriComponent"/>&providerNo=<carlos:encode value='<%= providerNo %>' context="uriComponent"/>&searchProviderNo=<carlos:encode value='<%= searchProviderNo %>' context="uriComponent"/>&all=true">All</a>&#160;<%
                                } else {
                                %><a href="${pageContext.request.contextPath}/lab/CA/ALL/ViewLabDisplay?segmentID=<carlos:encode value='<%= segmentID %>' context="uriComponent"/>&multiID=<carlos:encode value='<%= multiLabId %>' context="uriComponent"/>&providerNo=<carlos:encode value='<%= providerNo %>' context="uriComponent"/>&all=true">All</a>&#160;<%
                                    }
//                                                }
                                %>
                                </div>
                            </td>
                        </tr>
                        <%
                                }
                            }
                        %>
                        <tr>
                            <td style="width:66%;"  class="Cell">
                                <div class="Field2">
                                    <fmt:message key="oscarMDS.segmentDisplay.formDetailResults"/>
                                </div>
                            </td>
                            <td style="width:33%;"  class="Cell">
                                <div class="Field2">
                                    <fmt:message key="oscarMDS.segmentDisplay.formResultsInfo"/>
                                </div>
                            </td>
                        </tr>
                        <tr>
                            <td style="background-color:white; vertical-align:top; ">
                                <table style="width:100%; vertical-align:top;">
                                    <tr style="vertical-align:top; ">
                                        <td style="width:33%; text-align:left; vertical-align:top; ">
                                            <table style="width:100%; vertical-align:top; <% if (!isLinkedToDemographic) { %>
                                                   background-color:orange;<% } %>"
                                                   id="DemoTable<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>">
                                                <tr>
                                                    <td style="vertical-align:top;  text-align:left;">
                                                        <table style="width:100%; vertical-align:top; ">
                                                            <tr>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formPatientName"/>: </strong>
                                                                    </div>
                                                                </td>
                                                                <td style="white-space:nowrap;">
                                                                    <c:set var="__enc_6"><carlos:encode value='<%= segmentID %>' context="uriComponent"/></c:set>
                                                                    <div class=                                                                            
"FieldData">
                                                                        <% if (!versionChainReliable || searchProviderNo == null) { // no patient matching with an unverified chain%>
                                                                        <a href="javascript:window.close()">
                                                                                <% } else { // we were called from lab module%>
                                                                            <a href="${pageContext.request.contextPath}/oscarMDS/SearchPatient?labType=HL7&amp;segmentID=<carlos:encode value='${__enc_6}' context="htmlAttribute"/>&amp;name=<carlos:encode value='<%= java.net.URLEncoder.encode(handler.getLastName()+", "+handler.getFirstName(), StandardCharsets.UTF_8) %>' context="htmlAttribute"/>" onclick="popupStart(360, 680, this.href, 'searchPatientWindow'); return false;">
                                                                                <% } %>
                                                                                <carlos:encode value='<%= handler.getPatientName() %>' context="html"/>
                                                                            </a>
                                                                    </div>
                                                                </td>
                                                                <td colspan="2"></td>
                                                            </tr>
                                                            <tr>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formDateBirth"/>: </strong>
                                                                    </div>
                                                                </td>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <carlos:encode value='<%= handler.getDOB() %>' context="html"/>
                                                                    </div>
                                                                </td>
                                                                <td colspan="2"></td>
                                                            </tr>
                                                            <tr>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formAge"/>: </strong>
                                                                    </div>
                                                                </td>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <carlos:encode value='<%= handler.getAge() %>' context="html"/>
                                                                    </div>
                                                                </td>

                                                            </tr>
                                                            <tr>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <strong>
                                                                            <fmt:message key="oscarMDS.segmentDisplay.formHealthNumber"/>
                                                                        </strong>
                                                                    </div>
                                                                </td>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <carlos:encode value='<%= handler.getHealthNum() %>' context="html"/>
                                                                    </div>
                                                                </td>
                                                                <td colspan="2"></td>
                                                            </tr>
                                                            <% if (!isLinkedToDemographic && handler instanceof OlisHl7DisplayHandler) {
                                                                   pageContext.setAttribute("olisPatientOpen", SpringUtils.getBean(OlisPatientResolver.class)
                                                                           .openElements(((OlisHl7DisplayHandler) handler).getNormalizedReport().patient())); %>
                                                            <c:if test="${not empty olisPatientOpen}">
                                                            <tr>
                                                                <td colspan="4">
                                                                    <div class="FieldData" data-testid="olis-patient-open">
                                                                        <c:set var="olisPatientDetails"><c:forEach items="${olisPatientOpen}" var="element" varStatus="position"><c:if test="${!position.first}">, </c:if><fmt:message key="olis.patient.element.${element}"/></c:forEach></c:set>
                                                                        <fmt:message key="oscarMDS.segmentDisplay.msgOlisPatientOpen"><fmt:param value="${olisPatientDetails}"/></fmt:message>
                                                                    </div>
                                                                </td>
                                                            </tr>
                                                            </c:if>
                                                            <% } %>
                                                            <% if (isLinkedToDemographic && demoI > 0) { %>
                                                            <tr>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <strong>
                                                                            <fmt:message key="oscarMDS.segmentDisplay.formNextAppointment"/>
                                                                        </strong>
                                                                    </div>
                                                                </td>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData" id="labNextAppointment<carlos:encode value='<%= segmentID %>' context="htmlAttribute"/>">
                                                                        <oscar:nextAppt demographicNo="<%=String.valueOf(demoI)%>"/>
                                                                    </div>
                                                                </td>
                                                                <td colspan="2"></td>
                                                            </tr>
                                                            <% } %>
                                                        </table>
                                                    </td>
                                                    <td style="width:33%;vertical-align:top; ">
                                                        <table style="width:100%;vertical-align:top; ">
                                                            <tr>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formHomePhone"/>: </strong>
                                                                    </div>
                                                                </td>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <carlos:encode value='<%= handler.getHomePhone() %>' context="html"/>
                                                                    </div>
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formWorkPhone"/>: </strong>
                                                                    </div>
                                                                </td>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <carlos:encode value='<%= handler.getWorkPhone() %>' context="html"/>
                                                                    </div>
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formSex"/>: </strong>
                                                                    </div>
                                                                </td>
                                                                <td style="text-align:left; white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <carlos:encode value='<%= handler.getSex() %>' context="html"/>
                                                                    </div>
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <% if ("ExcellerisON".equals(handler.getMsgType())) { %>
                                                                        <strong>Reported by:</strong>
                                                                        <% } else { %>
                                                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formPatientLocation"/>: </strong>
                                                                        <% } %>
                                                                    </div>
                                                                </td>
                                                                <td style="white-space:nowrap;">
                                                                    <div class="FieldData">
                                                                        <carlos:encode value='<%= handler.getPatientLocation() %>' context="html"/>
                                                                    </div>
                                                                </td>
                                                            </tr>
                                                        </table>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                            <td style="background-color:white; vertical-align:top; ">
                                <table style="width:100%;">
                                    <tr>
                                        <td>
                                            <div class="FieldData">
                                                <% if ("CLS".equals(handler.getMsgType())) { %>
                                                <strong><fmt:message key="oscarMDS.segmentDisplay.formDateServiceCLS"/>:</strong>
                                                <% } else { %>
                                                <strong><fmt:message key="oscarMDS.segmentDisplay.formDateService"/>:</strong>
                                                <% } %>
                                            </div>
                                        </td>
                                        <td>
                                            <div class="FieldData">
                                                <carlos:encode value='<%= handler.getServiceDate() %>' context="html"/>
                                            </div>
                                        </td>
                                    </tr>

                                    <% if ("ExcellerisON".equals(handler.getMsgType())) { %>
                                        <tr>
                                            <td>
                                                <div class="FieldData">
                                                    <strong>Reported on:</strong>
                                                </div>
                                            </td>
                                            <td>
                                                <div class="FieldData">
                                                    <carlos:encode value='<%= ((ExcellerisOntarioHandler) handler).getReportStatusChangeDate() %>' context="html"/>
                                                </div>
                                            </td>
                                        </tr>
                                    <% } %>

                                    <tr>
                                        <td>
                                            <div class="FieldData">
                                                <strong>Date of Request:</strong>

                                            </div>
                                        </td>
                                        <td>
                                            <div class="FieldData">
                                                <carlos:encode value='<%= handler.getRequestDate(0) %>' context="html"/>
                                            </div>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <div class="FieldData">
                                                <strong><fmt:message key="oscarMDS.segmentDisplay.formDateReceivedCLS"/>:</strong>

                                            </div>
                                        </td>
                                        <td>
                                            <div class="FieldData">
                                                <carlos:encode value='<%= dateLabReceived %>' context="html"/>
                                            </div>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <div class="FieldData">
                                                <strong><fmt:message key="oscarMDS.segmentDisplay.formReportStatus"/>:</strong>
                                            </div>
                                        </td>
                                        <td>
                                            <div class="FieldData">
                                                <carlos:encode value='<%= handler.getOrderStatus() %>' context="html"/>
                                            </div>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td></td>
                                    </tr>
                                    <tr>
                                        <td style="white-space:nowrap;">
                                            <div class="FieldData">
                                                <strong><fmt:message key="oscarMDS.segmentDisplay.formClientRefer"/>:</strong>
                                            </div>
                                        </td>
                                        <td style="white-space:nowrap;">
                                            <div class="FieldData">
                                                <carlos:encode value='<%= handler.getClientRef() %>' context="html"/>
                                            </div>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <div class="FieldData">
                                                <strong><fmt:message key="oscarMDS.segmentDisplay.formAccession"/>:</strong>
                                            </div>
                                        </td>
                                        <td>
                                            <div class="FieldData">
                                                <carlos:encode value='<%= handler.getAccessionNum() %>' context="html"/>
                                            </div>
                                        </td>
                                    </tr>
                                    <% if (handler.getMsgType().equals("ExcellerisON") && !((ExcellerisOntarioHandler) handler).getAlternativePatientIdentifier().isEmpty()) { %>
                                    <tr>
                                        <td>
                                            <div class="FieldData">
                                                <strong>Reference #:</strong>
                                            </div>
                                        </td>
                                        <td>
                                            <div class="FieldData">
                                                <carlos:encode value='<%= ((ExcellerisOntarioHandler) handler).getAlternativePatientIdentifier() %>' context="html"/>
                                            </div>
                                        </td>
                                    </tr>
                                    <% } %>
                                    <%
                                        String comment = handler.getNteForPID();
                                        if (comment != null && !comment.equals("")) {%>
                                    <tr>
                                        <td>
                                            <div class="FieldData">
                                                <strong>Remarks:</strong>
                                            </div>
                                        </td>
                                        <td>
                                            <div class="FieldData">
                                                <carlos:encode value='<%= comment %>' context="htmlWithBreakMarkers"/>
                                            </div>
                                        </td>
                                    </tr>
                                    <%} %>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td style="background-color:white;" colspan="2">
                                <table style="width:100%; border-color:#CCCCCC;">
                                    <tr>
                                        <td style="background-color:white;">
                                            <div class="FieldData">
                                                <strong><fmt:message key="oscarMDS.segmentDisplay.formRequestingClient"/>: </strong>
                                                <carlos:encode value='<%= handler.getDocName() %>' context="html"/>
                                            </div>
                                        </td>
                                        <%-- <td style="background-color:white;">
                                <div class="FieldData">
                                    <strong><fmt:message key="oscarMDS.segmentDisplay.formReportToClient"/>: </strong>
                                        <%= No admitting Doctor for CML messages%>
                                </div>
                            </td> --%>
                                        <td style="background-color:white; text-align:right">
                                            <div class="FieldData">
                                                <strong><fmt:message key="oscarMDS.segmentDisplay.formCCClient"/>: </strong>
                                                <carlos:encode value='<%= handler.getCCDocs() %>' context="html"/>

                                            </div>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td style="background-color:white; padding:0px; text-align:center;" colspan="2">
                                <%
                                    String[] multiID = multiLabId.split(",");
                                    if (idx == ticklerIndex && isLinkedToDemographic) {
                                        List<Tickler> labTicklers = ticklerManager.getTicklersForLabDisplay(loggedInInfo,
                                                Integer.parseInt(segmentID), resolvedLabIds, demoI);
                                        if (!labTicklers.isEmpty()) {
                                %>
                            <div id="ticklerWrap" class="DoNotPrint">
							    <h4 style="color:#fff"><a href="javascript:void(0)" id="open-ticklers" onclick="showHideItem('ticklerDisplay')">View Ticklers</a> Linked to this Lab</h4>
                                <div id="ticklerDisplay" style="display:none">
                                        <%
                                            String flag;
                                            String ticklerClass;
                                            String ticklerStatus;
                                            for (Tickler tickler : labTicklers) {

                                                ticklerStatus = tickler.getStatus().toString();
                                                if (!ticklerStatus.equals("C") && tickler.getPriority().toString().equals("High")) {
                                                    flag = "<span style='color:red'>&#9873;</span>";
                                                } else if (ticklerStatus.equals("C") && tickler.getPriority().toString().equals("High")) {
                                                    flag = "<span>&#9873;</span>";
                                                } else {
                                                    flag = "";
                                                }

                                                if (ticklerStatus.equals("C")) {
                                                    ticklerClass = "completedTickler";
                                                } else {
                                                    ticklerClass = "";
                                                }
                                        %>
                                        <div style="text-align:left;background-color:#fff;padding:5px; width:600px;"
                                             class="<%=ticklerClass%>">
                                            <table style="width:100%;">
                                                <tr>
                                                    <td><b>Priority:</b> <%=flag%> <carlos:encode value='<%= tickler.getPriority().toString() %>' context="html"/>
                                                    </td>
                                                    <td><b>Service Date:</b> <carlos:encode value='<%= String.valueOf(tickler.getServiceDate()) %>' context="html"/>
                                                    </td>
                                                    <td><b>Assigned
                                                        To:</b> <%=tickler.getAssignee() != null ? SafeEncode.forHtml(tickler.getAssignee().getLastName() + ", " + tickler.getAssignee().getFirstName()) : "N/A"%>
                                                    </td>
                                                    <td style="width:90px;">
                                                        <b>Status:</b> <%=ticklerStatus.equals("C") ? "Completed" : "Active" %>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td colspan="4"><carlos:encode value='<%= tickler.getMessage() %>' context="html"/>
                                                    </td>
                                                </tr>
                                            </table>
                                        </div>
                                        <br>
                                        <%
                                            }
                                        %>
                                </div><!-- end ticklerDisplay-->
                            </div><!-- end ticklerWrap-->
                                <%
                                        }
                                    }
                                %>
<security:oscarSec roleName="<%=roleName$%>" objectName="_tickler" rights="r">
    <% if (numTickler > 0 && !searchProviderNo.isEmpty() ) {%>
        <table style="width:100%;">
            <tr>
                <td class="alert alert-info alert-dismissible fade show"><button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                    <strong>INFO</strong> The following <%=numTickler%> <a class="alert-link" onclick="popup(450, 1200, '<%=request.getContextPath()%>/tickler/ViewTicklerDemoMain?demoview=<carlos:encode value='<%= demographicID %>' context="uriComponent"/>', 'openTicklers')">ticklers</a>
                    are marked pending:
                    <c:forEach items="${pendingTicklers}" var="tickler" varStatus="loop">
                    <c:if test="${not loop.first}">, </c:if>
                    <a class="alert-link"
                       href="${pageContext.request.contextPath}/tickler/ViewTicklerEdit?tickler_no=${carlos:forUriComponent(tickler.id)}"
                       target="_blank" rel="noopener noreferrer">${carlos:forHtml(tickler.message)}</a>
                    </c:forEach>
                </td>
            </tr>
         </table>
    <% } %>
</security:oscarSec>

            <c:if test="${hasDuplicateInfo}">
                <table style="width:100%; height:20px">
                    <tr>
                        <td class="alert alert-info alert-dismissible fade show"><button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                                    <!-- Duplicate Information Section -->
                                    <div class="info-section">
                                        <p><b>Warning:</b> You are viewing a version of a lab result that is a duplicate of previously received version <b>v${carlos:forHtml(duplicateOfLab)}</b>.</p>
                                    </div>
                        </td>
                    </tr>
                </table>
            </c:if>
<%

                                    ReportStatus report;
                                    boolean startFlag = false;
                                    for (int j = multiID.length - 1; j >= 0; j--) {
                                        ackList = AcknowledgementData.getAcknowledgements(multiID[j]);
                                        if (multiID[j].equals(segmentID))
                                            startFlag = true;
                                        if (startFlag) {
                                            //if (ackList.size() > 0){{
                                %>
                                <table style="width:100%" >
                                    <tr>
                                        <% if (multiID.length > 1) { %>
                                        <td style="background-color:white; text-align:center; width:20%">
                                            <div class="FieldData">
                                                <b>Version:</b> v<%= j + 1 %>
                                            </div>
                                        </td>
                                        <td style="background-color:white; text-align:left; width:80%;" >
                                                <% }else{ %>
                                        <td style="background-color:white; text-align:center;">
                                            <% } %>
                                            <div class="FieldData">
                                                <!--center-->
                                                <% for (int i = 0; i < ackList.size(); i++) {
                                                    report = ackList.get(i); %>
                                                <carlos:encode value='<%= report.getProviderName() %>' context="html"/> :

                                                <% String ackStatusCode = report.getStatus(); %>
                                                <span style="color:red">
                                                    <% if (ackStatusCode.equals("A")) { %><fmt:message key="oscarMDS.segmentDisplay.statusAcknowledged"/>
                                                    <% } else if (ackStatusCode.equals("F")) { %><fmt:message key="oscarMDS.segmentDisplay.statusFiledNotAcknowledged"/>
                                                    <% } else { %><fmt:message key="oscarMDS.segmentDisplay.statusNotAcknowledged"/>
                                                    <% } %>
                                                </span>
                                                <% if (ackStatusCode.equals("A")) { %>
                                                <carlos:encode value='<%= report.getTimestamp() %>' context="html"/>,
                                                <% } %>
                                                <span id="<carlos:encode value='<%= report.getOscarProviderNo() + "_" + segmentID %>' context="htmlAttribute"/>commentLabel"><%=report.getComment() == null || report.getComment().equals("") ? "no comment" : "comment : "%></span><span
                                                    id="<carlos:encode value='<%= report.getOscarProviderNo() + "_" + segmentID %>' context="htmlAttribute"/>commentText"><%=report.getComment() == null ? "" : SafeEncode.forHtml(report.getComment())%></span>
                                                <br>
                                                <% }
                                                    if (ackList.size() == 0) {
                                                %><span style="color:red">N/A</span><%
                                                }
                                            %>
                                                <!--/center-->
                                            </div>
                                        </td>
                                    </tr>
                                </table>

                                <%
                                            //}
                                        }
                                    }
                                %>

                            </td>
                        </tr>
                    </table>

                    <% int i = 0;
                        int j = 0;
                        int k = 0;
                        int l = 0;
                        int linenum = 0;
                        String highlight = "silver";

                        ArrayList<String> headers = handler.getHeaders();
                        int OBRCount = handler.getOBRCount();

                        %>
        <%

            for (i = 0; i < headers.size(); i++) {
                linenum = 0;
                boolean isUnstructuredDoc = false;
                boolean isVIHARtf = false;
                boolean isSGorCDC = false;

                //Checks to see if the PATHL7 lab is an unstructured document, a VIHA RTF pathology report, or if the patient location is SG/CDC
                //labs that fall into any of these categories have certain requirements per Excelleris
                if (handler.getMsgType().equals("PATHL7")) {
                    isUnstructuredDoc = ((PATHL7Handler) handler).unstructuredDocCheck(headers.get(i));
                    isVIHARtf = ((PATHL7Handler) handler).vihaRtfCheck(headers.get(i));
                    if (handler.getPatientLocation().equals("SG") || handler.getPatientLocation().equals("CDC")) {
                        isSGorCDC = true;
                    }

                } else if (handler.getMsgType().equals("CLS")) {
                    isUnstructuredDoc = ((CLSHandler) handler).isUnstructured();
                }


                if (handler.getMsgType().equals("MEDITECH")) {
                    isUnstructuredDoc = ((MEDITECHHandler) handler).isNarrative(headers.get(i));
                } %>

        <table style="page-break-inside:avoid; width:100%;">
            <tr>
                <td colspan="4">&nbsp;</td>
            </tr>
            <tr>
                <td style="background-color:#FFCC00; width:300px; vertical-align: bottom">
                    <div class="Title2">
                        <carlos:encode value='<%= StringUtils.removeEnd(headers.get(i), OlisHl7DisplayHandler.ORDER_INFORMATION) %>' context="html"/>
                        <% if (headers.get(i).endsWith(OlisHl7DisplayHandler.ORDER_INFORMATION)) { %>- <fmt:message key="oscarMDS.segmentDisplay.orderInformation"/><% } %>
                    </div>
                </td>
                <%--<td style="text-align:right" style="background-color:#FFCC00; width:100px">&nbsp;</td>--%>
                <td style="width:9px">&nbsp;</td>
                <td style="width:9px">&nbsp;</td>
                <td>&nbsp;</td>
            </tr>
        </table>
        <% if (handler.getMsgType().equals("MEDITECH") && isUnstructuredDoc) { %>
        <table style="width:100%;border-collapse:collapse; border-color:#9966FF;"
               id="tblDiscs2">
            <tr>
                <td colspan="4" style="padding-left:10px;">

                        <%} else if( isUnstructuredDoc){%>
                    <table style="width:100%; border-color:#9966FF;" id="tblDiscs3">

                        <tr class="Field2">

                            <td style="width:20%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formTestName"/></td>
                            <td style="width:60%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formResult"/></td>
                            <% if ("CLS".equals(handler.getMsgType())) { %>
                            <td style="width:20%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompletedCLS"/></td>
                            <% } else { %>
                            <td style="width:20%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompleted"/></td>
                            <% } %>
                        </tr>
                            <%
						} else {%>
                        <table style="width:100%; border-color:#9966FF;" id="tblDiscs4">

                                <% if( handler instanceof MEDITECHHandler && "MIC".equals( ((MEDITECHHandler) handler).getSendingApplication() ) ) { %>
                            <tr>
                                <td colspan="9"></td>
                            </tr>
                            <tr>
                                <td style="padding-left:20px;font-weight:bold; vertical-align:top; text-align:left;">SPECIMEN
                                    SOURCE:
                                </td>
                                <td style="font-weight:bold;vertical-align:top;text-align:left;"
                                    colspan="7"><carlos:encode value='<%= ((MEDITECHHandler) handler).getSpecimenSource(i) %>' context="html"/>
                                </td>
                            </tr>
                            <tr>
                                <td style="padding-left:20px;font-weight:bold;vertical-align:top;">SPECIMEN
                                    DESCRIPTION:
                                </td>
                                <td style="font-weight:bold;vertical-align:top;text-align:left;"
                                    colspan="7"><carlos:encode value='<%= ((MEDITECHHandler) handler).getSpecimenDescription(i) %>' context="html"/>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="9"></td>
                            </tr>
                                <% }%>

                            <tr class="Field2">
                                <td style="width:25%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formTestName"/></td>
                                <td style="width:15%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formResult"/></td>
                                <td style="width:5%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formAbn"/></td>
                                <td style="width:15%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formReferenceRange"/></td>
                                <td style="width:10%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formUnits"/></td>
                                <% if ("CLS".equals(handler.getMsgType())) { %>
                                <td style="width:15%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompletedCLS"/></td>
                                <% } else { %>
                                <td style="width:15%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompleted"/></td>
                                <% } %>
                                <td style="width:6%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formNew"/></td>
                                <% if ("ExcellerisON".equals(handler.getMsgType())) { %>
                                <td style="width:6%;  vertical-align:bottom" class="Cell">License #</td>
                            </tr>
                                <% } %>
            <!--</tr>-->

            <%
                } // end else / if isUnstructured

                for (j = 0; j < OBRCount; j++) {

                    String lastObxSetId = "0";
                    boolean obrFlag = false;
                    int obxCount = handler.getOBXCount(j);

                    if (handler.getMsgType().equals("ExcellerisON") && handler.getObservationHeader(j, 0).equals(headers.get(i))) {
                        String orderRequestStatus = ((ExcellerisOntarioHandler) handler).getOrderStatus(j);
                        int obrCommentCount = handler.getOBRCommentCount(j);
                        if (orderRequestStatus.equals(ExcellerisOntarioHandler.OrderStatus.DELETED.getDescription())) { continue; }

                        if (obxCount > 0 || !orderRequestStatus.isEmpty() || obrCommentCount > 0) {
                            obrFlag = true;
                            %>
                                <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;" >
                                    <td style="vertical-align:top;  text-align:left;"><span style="font-size:16px;font-weight: bold;"><carlos:encode value='<%= handler.getOBRName(j) %>' context="html"/></span></td>
                                    <td colspan="1"><carlos:encode value='<%= orderRequestStatus %>' context="html"/></td>
                                </tr>
                            <%
                        }
                    }

                    for (k = 0; k < obxCount; k++) {

                        // Blank for a row that the parser hides on purpose; a result without a name shows its code.
                        String obxName = MessageHandler.displayName(handler, j, k, (String) pageContext.getAttribute("unnamedTest"));
                        String nameLong = handler.getOBXNameLong(j, k);
                        if (StringUtils.isNotEmpty(nameLong)) {
                            nameLong = ": " + nameLong;
                        }

                        boolean isAllowedDuplicate = false;
                        if (handler.getMsgType().equals("PATHL7")) {
                            //if the obxidentifier and result name are any of the following, they must be displayed (they are the Excepetion to Excelleris TX/FT duplicate result name display rules)
                            if ((handler.getOBXName(j, k).equals("Culture") && handler.getOBXIdentifier(j, k).equals("6463-4")) ||
                                    (handler.getOBXName(j, k).equals("Organism") && (handler.getOBXIdentifier(j, k).equals("X433") || handler.getOBXIdentifier(j, k).equals("X30011")))) {
                                isAllowedDuplicate = true;
                            }
                        }
                        boolean b1 = false, b2 = false, b3 = false;

                        boolean fail = true;
                        try {
                            b1 = !handler.getOBXResultStatus(j, k).equals("DNS");
                            b2 = !obxName.equals("");
                            b3 = headers.get(i).equals(MessageHandler.headingOf(handler, j, k));
                            fail = false;
                        } catch (Exception e) {
                            //logger.info("ERROR :"+e);
                        }

                        if (handler.getMsgType().equals("MEDITECH")) {
                            b2 = true;
                        }
                        if (handler.getMsgType().equals("EPSILON")) {
                            b2 = true;
                            b3 = true; //Because Observation header can never be the same as the header. Observation header = OBX-4.2 and header= OBX-4.1
                        } else if (handler.getMsgType().equals("CML") || handler.getMsgType().equals("HHSEMR")) {
                            b2 = true;
                        }

                        if (!fail && b1 && b2 && b3) { // <<--  DNS only needed for MDS messages

                            String obrName = handler.getOBRName(j);
                            b1 = !obrFlag && !obrName.equals("");
                            b2 = !(obxName.contains(obrName));
                            b3 = !(obxCount < 2 && !isUnstructuredDoc);
                            if (b1 && b2 && b3 && !handler.getMsgType().equals("ExcellerisON")) {
            %>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;">
                <td style="vertical-align:top;  text-align:left;"><span style="font-size:16px;font-weight: bold;"><carlos:encode value='<%= obrName %>' context="html"/></span></td>
                <td colspan="6">&nbsp;</td>
            </tr>
            <%
                    obrFlag = true;
                }

                String lineClass = "NormalRes";
                String abnormal = MessageHandler.measurementFlag(handler, j, k, handler.getOBXAbnormalFlag(j, k));
                if ("L".equals(abnormal)) {
                    lineClass = "HiLoRes";
                } else if ("A".equals(abnormal)) {
                    lineClass = "AbnormalRes";
                }

                // An HL7 ED OBX (any lab type) whose payload is a PDF gets a Download PDF link and an inline
                // preview row (#3977). A payload declared as text is shown as the result value.
                // The legacy PATHL7 shape is detected server-side, so the URLs carry no legacy flag.
                EmbeddedLabDocumentLoader.Inspection embeddedDocument = handler.isOBXEmbeddedDocument(j, k)
                        ? EmbeddedLabDocumentLoader.inspect(handler, j, k, labPdfPreviewSettings.maxBytes())
                        : null;
                boolean isEmbeddedDocumentResult = embeddedDocument != null && embeddedDocument.isPdf();
                // A binary ED payload that is not a PDF (an image, say) cannot be served or usefully printed.
                boolean isUndisplayableEmbeddedDocument = embeddedDocument != null && embeddedDocument.isUndisplayable();
                String embeddedDocumentQuery = "?labNo=" + URLEncoder.encode(segmentID == null ? "" : segmentID, StandardCharsets.UTF_8)
                        + "&segment=" + j
                        + "&group=" + k;
                String embeddedDocumentHref = request.getContextPath() + "/lab/DownloadEmbeddedDocumentFromLab" + embeddedDocumentQuery;
                String embeddedDocumentViewHref = request.getContextPath() + "/lab/ViewEmbeddedDocumentFromLab" + embeddedDocumentQuery;
                // A real URL, opened in the popup by onclick. As a javascript: URL the browser percent-decoded it
                // first, so a test name with & or ' reached ViewLabValues cut short or broke the link.
                String labValuesUrl = request.getContextPath()
                        + "/lab/CA/ON/ViewLabValues?testName=" + URLEncoder.encode(obxName, StandardCharsets.UTF_8)
                        + "&demo=" + (demographicID != null ? URLEncoder.encode(demographicID, StandardCharsets.UTF_8) : "")
                        + "&labType=HL7&identifier=" + URLEncoder.encode(handler.getOBXIdentifier(j, k), StandardCharsets.UTF_8);
                String observationHref = isEmbeddedDocumentResult ? embeddedDocumentHref : labValuesUrl;
                pageContext.setAttribute("labPdfPreview", null);

                String loincCode = null;
                try {
                    List<MeasurementMap> mmapList = measurementMapDao.getMapsByIdent(handler.getOBXIdentifier(j, k));
                    if (mmapList.size() > 0) {
                        MeasurementMap mmap = mmapList.get(0);
                        loincCode = mmap.getLoincCode();
                    }
                } catch (Exception e) {
                    MiscUtils.getLogger().error("loincProb", e);
                }

                if (handler.getMsgType().equals("EPSILON")) {
                    // Epsilon rows are filtered by header here, so ED rows are rendered in this branch rather
                    // than the shared row below: a PDF gets the Download PDF link and the preview row, other
                    // binary payloads the "not a PDF" note, and a text ED value its ED.5 text (#3977, #4124).
                    if (handler.getOBXIdentifier(j, k).equals(headers.get(i)) && !obxName.equals("")) {
                        io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabEmbeddedPdfPreviewModel labPdfPreview =
                                io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabEmbeddedPdfPreviewModel.prepare(
                                        embeddedDocument, embeddedDocumentViewHref, labPdfPreviewSettings,
                                        labPdfPreviewColspan, labPdfPreviewCount, request);
                        pageContext.setAttribute("labPdfPreview", labPdfPreview);
                        if (labPdfPreview.rendersFrame()) {
                            labPdfPreviewCount++;
                        }
            %>

            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;" class="<%=lineClass%>">
                <td style="vertical-align:top;  text-align:left;"><%= obrFlag ? "&nbsp; &nbsp; &nbsp;" : "&nbsp;" %><a
                        href="<%= SafeEncode.forHtmlAttribute(observationHref) %>"<% if (!isEmbeddedDocumentResult) { %> onclick="popupStart('660','900',this.href); return false;"<% } %>><carlos:encode value='<%= obxName %>' context="html"/>
                </a>
                    &nbsp;<%if (loincCode != null) { %>
                    <a href="javascript:popupStart('660','1000','https://apps.nlm.nih.gov/medlineplus/services/mpconnect.cfm?mainSearchCriteria.v.cs=2.16.840.1.113883.6.1&mainSearchCriteria.v.c=<%= URLEncoder.encode(loincCode, "UTF-8") %>&informationRecipient.languageCode.c=en')">
                        info</a>
                    <%} %>
                </td>
                <td style="text-align:right">
                    <% if (isEmbeddedDocumentResult) { %>
                    <a href="<%= SafeEncode.forHtmlAttribute(embeddedDocumentHref) %>" class="lab-embedded-pdf-download"><fmt:message key="lab.embeddedPdf.download"/></a>
                    <% } else if (isUndisplayableEmbeddedDocument) { %>
                    <em class="lab-embedded-document-unsupported"><fmt:message key="lab.embeddedPdf.notPdf"/></em>
                    <% } else { %>
                    <carlos:encode value='<%= embeddedDocument != null && embeddedDocument.status() == EmbeddedLabDocumentLoader.Status.TEXT ? handler.getOBXEmbeddedDocumentText(j, k) : handler.getOBXResult(j, k) %>' context="htmlWithBreakMarkers"/>
                    <% } %>
                    <%= handler.isTestResultBlocked(j, k) ? "<a href='#' title='Do Not Disclose Without Explicit Patient Consent'>(BLOCKED)</a>" : ""%>
                </td>

                <td style="text-align:center">
                    <carlos:encode value='<%= handler.getOBXAbnormalFlag(j, k) %>' context="html"/>
                </td>
                <td style="text-align:left"><carlos:encode value='<%= handler.getOBXReferenceRange(j, k) %>' context="htmlWithBreakMarkers"/>
                </td>
                <td style="text-align:left"><carlos:encode value='<%= handler.getOBXUnits(j, k) %>' context="html"/>
                </td>
                <td style="text-align:center"><carlos:encode value='<%= handler.getTimeStamp(j, k) %>' context="html"/>
                </td>
                <td style="text-align:center"><carlos:encode value='<%= handler.getOBXResultStatus(j, k) %>' context="html"/>
                </td>
            </tr>
            <%@ include file="/WEB-INF/jspf/lab-embedded-pdf-preview.jspf" %>
            <% } else if (handler.getOBXIdentifier(j, k).equals(headers.get(i)) && obxName.equals("")) {
                io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabEmbeddedPdfPreviewModel labPdfPreview =
                        io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabEmbeddedPdfPreviewModel.prepare(
                                embeddedDocument, embeddedDocumentViewHref, labPdfPreviewSettings,
                                labPdfPreviewColspan, labPdfPreviewCount, request);
                pageContext.setAttribute("labPdfPreview", labPdfPreview);
                if (labPdfPreview.rendersFrame()) {
                    labPdfPreviewCount++;
                } %>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;" class="NormalRes">
                <td style="vertical-align:top;  text-align:left;" colspan="9">
                    <% if (isEmbeddedDocumentResult) { %>
                    <a href="<%= SafeEncode.forHtmlAttribute(embeddedDocumentHref) %>" class="lab-embedded-pdf-download" style="margin-left:100px;"><fmt:message key="lab.embeddedPdf.download"/></a>
                    <% } else if (isUndisplayableEmbeddedDocument) { %>
                    <em class="lab-embedded-document-unsupported" style="margin-left:100px;"><fmt:message key="lab.embeddedPdf.notPdf"/></em>
                    <% } else { %>
                    <pre style="margin:0px 0px 0px 100px;"><carlos:encode value='<%= embeddedDocument != null && embeddedDocument.status() == EmbeddedLabDocumentLoader.Status.TEXT ? handler.getOBXEmbeddedDocumentText(j, k) : handler.getOBXResult(j, k) %>' context="htmlWithBreakMarkers"/><%=handler.isTestResultBlocked(j, k) ? "<a href='#' title='Do Not Disclose Without Explicit Patient Consent'>(BLOCKED)</a>" : ""%></pre>
                    <% } %>
                </td>

            </tr>
            <%@ include file="/WEB-INF/jspf/lab-embedded-pdf-preview.jspf" %>
            <% }

            } else if (embeddedDocument == null && (handler.getMsgType().equals("HHSEMR") || handler.getMsgType().equals("CML"))) {
                // ED rows (embeddedDocument != null) skip this and the Spire branch below for the shared
                // rendering further down, which owns the Download PDF link, the text/unsupported value
                // and the inline preview row (#3977).
                if (!obxName.equals("")) { %>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;" class="<%=lineClass%>">
                <td style="vertical-align:top;  text-align:left;"><%= obrFlag ? "&nbsp; &nbsp; &nbsp;" : "&nbsp;" %><a
                        href="${pageContext.request.contextPath}/lab/CA/ON/ViewLabValues?testName=<%= URLEncoder.encode(obxName, "UTF-8") %>&amp;demo=<%= demographicID != null ? URLEncoder.encode(demographicID, "UTF-8") : "" %>&amp;labType=HL7&amp;identifier=<%= URLEncoder.encode(handler.getOBXIdentifier(j, k), "UTF-8") %>" onclick="popupStart('660','900',this.href); return false;"><carlos:encode value='<%= obxName %>' context="html"/>
                </a>
                    &nbsp;
                    <%if (loincCode != null) { %>
                    <a href="javascript:popupStart('660','1000','https://apps.nlm.nih.gov/medlineplus/services/mpconnect.cfm?mainSearchCriteria.v.cs=2.16.840.1.113883.6.1&mainSearchCriteria.v.c=<%= URLEncoder.encode(loincCode, "UTF-8") %>&informationRecipient.languageCode.c=en')">
                        info</a>
                    <%} %></td>
                <td style="text-align:right">
                    <carlos:encode value='<%= handler.getOBXResult(j, k) %>' context="htmlWithBreakMarkers"/>
                    <%=handler.isTestResultBlocked(j, k) ? "<a href='#' title='Do Not Disclose Without Explicit Patient Consent'>(BLOCKED)</a>" : ""%>
                </td>

                <td style="text-align:center">
                    <carlos:encode value='<%= handler.getOBXAbnormalFlag(j, k) %>' context="html"/>
                </td>
                <td style="text-align:left"><carlos:encode value='<%= handler.getOBXReferenceRange(j, k) %>' context="htmlWithBreakMarkers"/>
                </td>
                <td style="text-align:left"><carlos:encode value='<%= handler.getOBXUnits(j, k) %>' context="html"/>
                </td>
                <td style="text-align:center"><carlos:encode value='<%= handler.getTimeStamp(j, k) %>' context="html"/>
                </td>
                <td style="text-align:center"><carlos:encode value='<%= handler.getOBXResultStatus(j, k) %>' context="html"/>
                </td>
            </tr>

            <%} else { %>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;" class="NormalRes">
                <td style="vertical-align:top;  text-align:left;" colspan="9">
                    <pre style="margin:0px 0px 0px 100px;"><carlos:encode value='<%= handler.getOBXResult(j, k) %>' context="htmlWithBreakMarkers"/><%=handler.isTestResultBlocked(j, k) ? "<a href='#' title='Do Not Disclose Without Explicit Patient Consent'>(BLOCKED)</a>" : ""%></pre>
                </td>

            </tr>
            <%
                }
                if (!handler.getNteForOBX(j, k).equals("") && handler.getNteForOBX(j, k) != null) {
            %>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;" class="NormalRes">
                <td style="vertical-align:top;  text-align:left;" colspan="9">
                    <pre style="margin:0px 0px 0px 100px;"><carlos:encode value='<%= handler.getNteForOBX(j, k) %>' context="html"/></pre>
                </td>
            </tr>
            <% }
                for (l = 0; l < handler.getOBXCommentCount(j, k); l++) {%>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;" class="NormalRes">
                <td style="vertical-align:top;  text-align:left;" colspan="9">
                    <pre style="margin:0px 0px 0px 100px;"><carlos:encode value='<%= handler.getOBXComment(j, k, l) %>' context="htmlWithBreakMarkers"/></pre>
                </td>
            </tr>
            <%
                }

            } else if (embeddedDocument == null && handler.getMsgType().equals("Spire")) {
            %>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;" class="<%=lineClass%>">
                <td style="vertical-align:top;  text-align:left;"><%= obrFlag ? "&nbsp; &nbsp; &nbsp;" : "&nbsp;" %><a
                        href="${pageContext.request.contextPath}/lab/CA/ON/ViewLabValues?testName=<%= URLEncoder.encode(obxName, "UTF-8") %>&amp;demo=<%= demographicID != null ? URLEncoder.encode(demographicID, "UTF-8") : "" %>&amp;labType=HL7&amp;identifier=<%= URLEncoder.encode(handler.getOBXIdentifier(j, k), "UTF-8") %>" onclick="popupStart('660','900',this.href); return false;"><carlos:encode value='<%= obxName %>' context="html"/>
                </a>
                    &nbsp;<%if (loincCode != null) { %>
                    <a href="javascript:popupStart('660','1000','https://apps.nlm.nih.gov/medlineplus/services/mpconnect.cfm?mainSearchCriteria.v.cs=2.16.840.1.113883.6.1&mainSearchCriteria.v.c=<%= URLEncoder.encode(loincCode, "UTF-8") %>&informationRecipient.languageCode.c=en')">
                        info</a>
                    <%} %></td>
                <% if (handler.getOBXResult(j, k).length() > 20) {
                %>

                <td style="text-align:left" colspan="4">
                    <carlos:encode value='<%= handler.getOBXResult(j, k) %>' context="htmlWithBreakMarkers"/>
                    <%=handler.isTestResultBlocked(j, k) ? "<a href='#' title='Do Not Disclose Without Explicit Patient Consent'>(BLOCKED)</a>" : ""%>
                </td>

                <% String abnormalFlag =SafeEncode.forHtml(handler.getOBXAbnormalFlag(j, k));
                    if (abnormalFlag != null && abnormalFlag.length() > 0) {
                %>
                <td style="text-align:center">
                    <%= abnormalFlag%>
                </td>
                <% } %>

                <% String refRange = SafeEncode.forHtmlContentWithBreakMarkers(handler.getOBXReferenceRange(j, k));
                    if (refRange != null && refRange.length() > 0) {
                %>
                <td style="text-align:left"><%=refRange%>
                </td>
                <% } %>

                <% String units =SafeEncode.forHtml(handler.getOBXUnits(j, k));
                    if (units != null && units.length() > 0) {
                %>
                <td style="text-align:left"><%=units %>
                </td>
                <% } %>
                <%
                } else {
                %>
                <td style="text-align:right" colspan="1">
                    <carlos:encode value='<%= handler.getOBXResult(j, k) %>' context="htmlWithBreakMarkers"/>
                    <%=handler.isTestResultBlocked(j, k) ? "<a href='#' title='Do Not Disclose Without Explicit Patient Consent'>(BLOCKED)</a>" : ""%>
                </td>
                <td style="text-align:center"><carlos:encode value='<%= handler.getOBXAbnormalFlag(j, k) %>' context="html"/>
                </td>
                <td style="text-align:left"><carlos:encode value='<%= handler.getOBXReferenceRange(j, k) %>' context="htmlWithBreakMarkers"/>
                </td>
                <td style="text-align:left"><carlos:encode value='<%= handler.getOBXUnits(j, k) %>' context="html"/>
                </td>
                <%
                    }
                %>

                <td style="text-align:center"><carlos:encode value='<%= handler.getTimeStamp(j, k) %>' context="html"/>
                </td>
                <td style="text-align:center"><carlos:encode value='<%= handler.getOBXResultStatus(j, k) %>' context="html"/>
                </td>

            </tr>

            <%for (l = 0; l < handler.getOBXCommentCount(j, k); l++) {%>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;" class="NormalRes">
                <td style="vertical-align:top;  text-align:left;" colspan="9">
                    <pre style="margin:0px 0px 0px 100px;"><carlos:encode value='<%= handler.getOBXComment(j, k, l) %>' context="htmlWithBreakMarkers"/></pre>
                </td>
            </tr>
            <%
                }


            } else if (!handler.getMsgType().equals("EPSILON")) {
                io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabEmbeddedPdfPreviewModel labPdfPreview =
                        io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabEmbeddedPdfPreviewModel.prepare(
                                embeddedDocument, embeddedDocumentViewHref, labPdfPreviewSettings,
                                labPdfPreviewColspan, labPdfPreviewCount, request);
                pageContext.setAttribute("labPdfPreview", labPdfPreview);
                if (labPdfPreview.rendersFrame()) {
                    labPdfPreviewCount++;
                }
                // A line of text between the measured results of a MEDITECH report has nothing for the other columns.
                boolean narrativeLine = embeddedDocument == null && handler instanceof MEDITECHHandler && obxName.isEmpty();

                // A PDF or other binary ED row in an unstructured report (PATHL7 CELLPATH, MEDITECH
                // narrative) takes the structured row below for its Download PDF link and preview;
                // text keeps the narrative layout (and the CELLPATHR RTF rendering).
                if (isUnstructuredDoc && !isEmbeddedDocumentResult && !isUndisplayableEmbeddedDocument) {
                    // The lines of a named text stand below its name.
                    if (handler instanceof MEDITECHHandler && k == 0 && !obxName.isEmpty()) {
            %>
            <tr class="NarrativeRes">
                <td colspan="2" style="text-align:left"><a href="<carlos:encode value='<%= labValuesUrl %>' context="htmlAttribute"/>"
                        onclick="popupStart('660','900',this.href); return false;"><carlos:encode value='<%= obxName %>' context="html"/></a></td>
            </tr>
            <%      }
            %>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;" class="<%="NarrativeRes"%>"><%
                                   			if(MessageHandler.isSameTestAsRowBefore(handler, j, k, (String) pageContext.getAttribute("unnamedTest")) && (obxCount>1) && ! handler.getMsgType().equals("MEDITECH") ){%>
                <td style="vertical-align:top;  text-align:left;"><%= obrFlag ? "&nbsp; &nbsp; &nbsp;" : "&nbsp;" %><a
                        href="${pageContext.request.contextPath}/lab/CA/ON/ViewLabValues?testName=<%= URLEncoder.encode(obxName, "UTF-8") %>&amp;demo=<%= demographicID != null ? URLEncoder.encode(demographicID, "UTF-8") : "" %>&amp;labType=HL7&amp;identifier=<%= URLEncoder.encode(handler.getOBXIdentifier(j, k), "UTF-8")%>" onclick="popupStart('660','900',this.href); return false;"></a><%
                                   			}else if(! handler.getMsgType().equals("MEDITECH") ) {%>
                <td style="vertical-align:top;  text-align:left;"><%= obrFlag ? "&nbsp; &nbsp; &nbsp;" : "&nbsp;" %><a
                        href="${pageContext.request.contextPath}/lab/CA/ON/ViewLabValues?testName=<%= URLEncoder.encode(obxName, "UTF-8") %>&amp;demo=<%= demographicID != null ? URLEncoder.encode(demographicID, "UTF-8") : "" %>&amp;labType=HL7&amp;identifier=<%= URLEncoder.encode(handler.getOBXIdentifier(j, k), "UTF-8") %>" onclick="popupStart('660','900',this.href); return false;"><carlos:encode value='<%= obxName %>' context="html"/>
                </a>
                        <%}%>
                        <%if(isVIHARtf){

											    //create bytes from the rtf string
										    	byte[] rtfBytes = handler.getOBXResult(j, k).getBytes();
										    	ByteArrayInputStream rtfStream = new ByteArrayInputStream(rtfBytes);

										    	//Use RTFEditor Kit to get plaintext from RTF
										    	RTFEditorKit rtfParser = new RTFEditorKit();
										    	javax.swing.text.Document doc = rtfParser.createDefaultDocument();
										    	rtfParser.read(rtfStream, doc, 0);
										    	// IMPORTANT: HTML-encode FIRST (XSS prevention), then convert newlines to <br>.
										    	String rtfText = SafeEncode.forHtml(doc.getText(0, doc.getLength())).replaceAll("\n", "<br>");
										    	String disclaimer = "<br>IMPORTANT DISCLAIMER: You are viewing a PREVIEW of the original report. The rich text formatting contained in the original report may convey critical information that must be considered for clinical decision making. Please refer to the ORIGINAL report, by clicking 'Print', prior to making any decision on diagnosis or treatment.";%>
                <td style="text-align:left"><%= rtfText + disclaimer %>
                </td>
                    <%}else{%>
                <td style="text-align:left">
                    <span><carlos:encode value='<%= embeddedDocument != null && embeddedDocument.status() == EmbeddedLabDocumentLoader.Status.TEXT ? handler.getOBXEmbeddedDocumentText(j, k) : handler.getOBXResult(j, k) %>' context="htmlWithBreakMarkers"/><%=handler.isTestResultBlocked(j, k) ? "<a href='#' title='Do Not Disclose Without Explicit Patient Consent'>(BLOCKED)</a>" : ""%></span>
                </td>
                    <%} %>

                    <% if(handler.getTimeStamp(j, k).equals(handler.getTimeStamp(j, k-1)) && (obxCount>1)){ %>
                <td style="text-align:center"></td>
                    <%} else {%>
                <td style="text-align:center"><carlos:encode value='<%= handler.getTimeStamp(j, k) %>' context="html"/>
                </td>
                    <%}%>
            </tr>
                    <%
                                       		} else if (narrativeLine) { %>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;" class="NarrativeRes">
                <td colspan="5" style="text-align:left">
                    <span><carlos:encode value='<%= handler.getOBXResult(j, k) %>' context="htmlWithBreakMarkers"/><%=handler.isTestResultBlocked(j, k) ? "<a href='#' title='Do Not Disclose Without Explicit Patient Consent'>(BLOCKED)</a>" : ""%></span>
                </td>
                <td style="text-align:center"><carlos:encode value='<%= handler.getTimeStamp(j, k) %>' context="html"/>
                </td>
                <td style="text-align:center"><carlos:encode value='<%= handler.getOBXResultStatus(j, k) %>' context="html"/>
                </td>
            </tr>
                    <%
                                       		} else {//if it isn't a PATHL7 doc %>

            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;" class="<%=lineClass%>">

                    <% if(handler.getMsgType().equals("PATHL7") && !isAllowedDuplicate && (obxCount>1) && MessageHandler.isSameTestAsRowBefore(handler, j, k, (String) pageContext.getAttribute("unnamedTest")) && (handler.getOBXValueType(j, k).equals("TX") || handler.getOBXValueType(j, k).equals("FT"))){%>
                <td style="vertical-align:top;  text-align:left;"><%= obrFlag ? "&nbsp; &nbsp; &nbsp;" : "&nbsp;" %><a
                        href="${pageContext.request.contextPath}/lab/CA/ON/ViewLabValues?testName=<%= URLEncoder.encode(obxName, "UTF-8") %>&amp;demo=<%= demographicID != null ? URLEncoder.encode(demographicID, "UTF-8") : "" %>&amp;labType=HL7&amp;identifier=<%= URLEncoder.encode(handler.getOBXIdentifier(j, k), "UTF-8") %>" onclick="popupStart('660','900',this.href); return false;"></a><%
                                   			} else {


                               					if(handler instanceof AlphaHandler && lastObxSetId.equals(((AlphaHandler)handler).getObxSetId(j, k))) {
								%>
                <td></td>
                    <% } else { %>
                <td style="vertical-align:top;  text-align:left;"><%= obrFlag ? "&nbsp; &nbsp; &nbsp;" : "&nbsp;" %><a
                        href="<%= SafeEncode.forHtmlAttribute(observationHref) %>"<% if (!isEmbeddedDocumentResult) { %> onclick="popupStart('660','900',this.href); return false;"<% } %>><carlos:encode value='<%= obxName %>' context="html"/>
                </a>

                    <% if (loincCode != null) { %>
                    <a href="javascript:popupStart('660','1000','https://apps.nlm.nih.gov/medlineplus/services/mpconnect.cfm?mainSearchCriteria.v.cs=2.16.840.1.113883.6.1&mainSearchCriteria.v.c=<%= URLEncoder.encode(loincCode, "UTF-8") %>&informationRecipient.languageCode.c=en')">
                        info</a>
                    <%} %>

                </td>
                    <% }


                               				}%>


                    <% if(handler instanceof AlphaHandler && "FT".equals(handler.getOBXValueType(j, k)) && org.apache.commons.lang3.StringUtils.isBlank(handler.getOBXAbnormalFlag(j, k))) { %>
                <td colspan="4">
                    <pre style="font-family:Courier New, monospace;">       <carlos:encode value='<%= handler.getOBXResult(j, k) %>' context="htmlWithBreakMarkers"/><%=handler.isTestResultBlocked(j, k) ? "<a href='#' title='Do Not Disclose Without Explicit Patient Consent'>(BLOCKED)</a>" : ""%></pre>
                </td>
                    <%
                                       			lastObxSetId = ((AlphaHandler)handler).getObxSetId(j,k);

                                           } else if(handler instanceof PATHL7Handler && "FT".equals(handler.getOBXValueType(j, k)) && org.apache.commons.lang3.StringUtils.isBlank(handler.getOBXAbnormalFlag(j, k)) && (handler.getOBXReferenceRange(j,k).isEmpty() && handler.getOBXUnits(j,k).isEmpty())){
                                        	  %>
                <td colspan="4">
                    <carlos:encode value='<%= handler.getOBXResult(j, k) %>' context="htmlWithBreakMarkers"/>
                    <%=handler.isTestResultBlocked(j, k) ? "<a href='#' title='Do Not Disclose Without Explicit Patient Consent'>(BLOCKED)</a>" : ""%>
                </td>
                    <%
                                           } else { %>
                    <%
                                           	String align = "right";
                                          	//for pathl7, if it is an SG/CDC result greater than 100 characters, left justify it; so is long text of MEDITECH
                                           	if((handler.getOBXResult(j, k) != null && handler.getOBXResult(j, k).length() > 100) && (isSGorCDC || handler instanceof MEDITECHHandler)){
                                           		align="left";
                                           	}
                                           	if(handler instanceof PATHL7Handler && "FT".equals(handler.getOBXValueType(j, k))) {
                                           		align="left";
                                           	}
                                           	%>

                    <%
                                           		//CLS textual results - use 4 columns. Never for an ED row: the shared cell below
                                           		//renders it (isUnstructured() already requires every OBX to be TX; the guard keeps
                                           		//a document row from getting two result cells if that ever changes).
                                           		if(embeddedDocument == null && handler instanceof CLSHandler && ( (CLSHandler) handler).isUnstructured()) {
                                           	%>
                <td style="text-align:left" colspan="4">
                    <carlos:encode value='<%= handler.getOBXResult(j, k) %>' context="htmlWithBreakMarkers"/>
                    <%=handler.isTestResultBlocked(j, k) ? "<a href='#' title='Do Not Disclose Without Explicit Patient Consent'>(BLOCKED)</a>" : ""%>
                </td>

                    <%
                                           		}
                // else {
            %>

            <%
                // for Excelleris Embedded Content - ie: PDF, RTF, etc...
                if (isEmbeddedDocumentResult) {
            %>
            <td style="text-align:<%=align%>"><a
                    href="<%= SafeEncode.forHtmlAttribute(embeddedDocumentHref) %>" class="lab-embedded-pdf-download"><fmt:message key="lab.embeddedPdf.download"/></a></td>
            <%
            } else {
            %>
            <td style="text-align:<%=align%>">
                <% if (isUndisplayableEmbeddedDocument) { %>
                <em class="lab-embedded-document-unsupported"><fmt:message key="lab.embeddedPdf.notPdf"/></em>
                <% } else if (embeddedDocument != null && embeddedDocument.status() == EmbeddedLabDocumentLoader.Status.TEXT) { %>
                <%-- Sender-declared text (ED.4 A): a standards-compliant value keeps it in ED.5, which
                     getOBXResult does not read; getOBXEmbeddedDocumentText falls back to it when ED.5 is empty
                     and normalises \.br\ like getOBXResult. An Excelleris OBX-4 sub-ID keeps its "A)" label. --%>
                <% if (handler.getMsgType().equals("ExcellerisON") && !((ExcellerisOntarioHandler) handler).getOBXSubId(j, k).isEmpty()) { %>
                <em><carlos:encode value='<%= ((ExcellerisOntarioHandler) handler).getOBXSubIdWithEmbeddedDocumentText(j, k) %>' context="htmlWithBreakMarkers"/></em>
                <% } else { %>
                <carlos:encode value='<%= handler.getOBXEmbeddedDocumentText(j, k) %>' context="htmlWithBreakMarkers"/>
                <% } %>
                <% } else if (handler.getMsgType().equals("ExcellerisON") && !((ExcellerisOntarioHandler) handler).getOBXSubId(j, k).isEmpty()) { %>
                <em><carlos:encode value='<%= ((ExcellerisOntarioHandler) handler).getOBXSubIdWithObservationValue(j, k) %>' context="htmlWithBreakMarkers"/></em>
                <% } else { %>
                <carlos:encode value='<%= handler.getOBXResult(j, k) %>' context="htmlWithBreakMarkers"/>
                <% } %>
                <%=handler.isTestResultBlocked(j, k) ? "<a href='#' title='Do Not Disclose Without Explicit Patient Consent'>(BLOCKED)</a>" : ""%>
            </td>

            <% } %>
            <td style="text-align:center">
                <carlos:encode value='<%= handler.getOBXAbnormalFlag(j, k) %>' context="html"/>
            </td>
            <td style="text-align:left"><carlos:encode value='<%= handler.getOBXReferenceRange(j, k) %>' context="htmlWithBreakMarkers"/>
            </td>
            <td style="text-align:left"><carlos:encode value='<%= handler.getOBXUnits(j, k) %>' context="html"/>
            </td>

            <%}%>

            <td style="text-align:center"><carlos:encode value='<%= handler.getTimeStamp(j, k) %>' context="html"/>
            </td>
            <td style="text-align:center">
                <%
                    String status =SafeEncode.forHtml(handler.getOBXResultStatus(j, k));
                    if ("GDML".equals(handler.getMsgType()) && ((GDMLHandler) handler).isTestResultBlocked(j, k)) {
                        if (!StringUtils.isEmpty(status)) {
                            status += "/";
                        }
                        status += "BLOCKED";
                    }
                %>
                <%=status %>

            </td>

            <% if ("ExcellerisON".equals(handler.getMsgType())) {
                lastLicenseNo = currentLicenseNo;
                currentLicenseNo = ((ExcellerisOntarioHandler) handler).getLabLicenseNo(j, k);
                String licenseName = ((ExcellerisOntarioHandler) handler).getLabLicenseName(j, k);
                if (!allLicenseNames.contains(licenseName)) {
                    allLicenseNames.add(licenseName);
                }
            %>
            <td><%=!currentLicenseNo.equals(lastLicenseNo) ? SafeEncode.forHtml(currentLicenseNo) : ""%>
            </td>
            <% } %>
            </tr>
            <%@ include file="/WEB-INF/jspf/lab-embedded-pdf-preview.jspf" %>

            <%
                }

                for (l = 0; l < handler.getOBXCommentCount(j, k); l++) {
            %>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;" class="NormalRes">
                <td style="vertical-align:top;  text-align:left;" colspan="9">
                    <pre style="margin:0px 0px 0px 100px;"><carlos:encode value='<%= handler.getOBXComment(j, k, l) %>' context="htmlWithBreakMarkers"/></pre>
                </td>
            </tr>
            <%
                }


            } else {
            %>
            <%
                for (l = 0; l < handler.getOBXCommentCount(j, k); l++) {
                    if (!handler.getOBXComment(j, k, l).equals("")) {
            %>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;">
                <td style="vertical-align:top;  text-align:left;" colspan="9">
                    <pre style="margin:0px 0px 0px 100px;"><carlos:encode value='<%= handler.getOBXComment(j, k, l) %>' context="htmlWithBreakMarkers"/></pre>
                </td>
            </tr>
            <%
                    }
                } // end for loop
            %>

            <% }

            }

            }


                // Epsilon narrative comments already appear inline with their OBX rows.
                if (!"EPSILON".equals(handler.getMsgType()) && headers.get(i).equals(handler.getOBRCommentHeader(j))) {
            %>
            <%
                for (k = 0; k < handler.getOBRCommentCount(j); k++) {
                    // the obrName should only be set if it has not been
                    // set already which will only have occured if the
                    // obx name is "" or if it is the same as the obr name
                    if (!obrFlag && MessageHandler.displayName(handler, j, 0, "unnamed").isEmpty()) {
            %>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;">
                <td style="vertical-align:top;  text-align:left;"><carlos:encode value='<%= handler.getOBRName(j) %>' context="html"/>
                </td>
                <td colspan="6">&nbsp;</td>
            </tr>
            <%
                    obrFlag = true;
                }
            %>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;" class="NormalRes">
                <td style="vertical-align:top;  text-align:left;" colspan="1"></td>
                <td style="vertical-align:top;  text-align:left;" colspan="7">
                    <pre style="margin:0px 0px 0px 0px;"><carlos:encode value='<%= handler.getOBRComment(j, k) %>' context="htmlWithBreakMarkers"/></pre>
                </td>
            </tr>
            <% if (!handler.getMsgType().equals("HHSEMR") && !handler.getMsgType().equals("TRUENORTH")
                    && !handler.getMsgType().equals("MEDITECH")) { // its lines of text stand above, each once
                if (MessageHandler.displayName(handler, j, k, "unnamed").isEmpty()) {
                    String result = handler.getOBXResult(j, k);%>
            <tr style="background-color:<%=(linenum % 2 == 1 ? highlight : "white")%>;">
                <td colspan="7" style="vertical-align:top; text-align:left;"><carlos:encode value='<%= result %>' context="htmlWithBreakMarkers"/>
                </td>
            </tr>
            <%
                                        }
                                    }
                                }//end for k=0


                            }//end if handler.getObservation..

                    } //end for j=0; j<obrCount;
                } // // end for headersfor i=0... (headers) line 625

                if (handler.getMsgType().equals("Spire")) {

                    int numZDS = ((SpireHandler) handler).getNumZDSSegments();
                    String lineClass = "NormalRes";
                    int lineNumber = 0;
                    MiscUtils.getLogger().info("HERE: " + numZDS);

                    if (numZDS > 0) {
            %>
            <tr class="Field2">
                <td width="25%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formTestName"/></td>
                <td width="15%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formResult"/></td>
                <td width="15%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formProvider"/></td>
                <td width="15%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompleted"/></td>
                <td width="6%;  vertical-align:bottom" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formNew"/></td>
            </tr>
            <%
                }

                for (int m = 0; m < numZDS; m++) {
            %>
            <tr style="background-color:<%=(lineNumber % 2 == 1 ? highlight : "white")%>;" class="<%=lineClass%>">
                <td style="vertical-align:top;  text-align:left;"><carlos:encode value='<%= ((SpireHandler) handler).getZDSName(m) %>' context="html"/>
                </td>
                <td style="text-align:right"><carlos:encode value='<%= ((SpireHandler) handler).getZDSResult(m) %>' context="html"/>
                </td>
                <td style="text-align:center"><carlos:encode value='<%= ((SpireHandler) handler).getZDSProvider(m) %>' context="html"/>
                </td>
                <td style="text-align:center"><carlos:encode value='<%= ((SpireHandler) handler).getZDSTimeStamp(m) %>' context="html"/>
                </td>
                <td style="text-align:center"><carlos:encode value='<%= ((SpireHandler) handler).getZDSResultStatus(m) %>' context="html"/>
                </td>
            </tr>
            <%
                        lineNumber++;
                    }
                }

            %>
        </table>
        <%
        %>
        <%-- FOOTER --%>
        <table style="width:100%" class="MainTableBottomRowRightColumn">
            <tr>
                <td style="text-align:left; width:50%">
                    <% if (!ackFlag && versionChainReliable) { %>
                    <input type="button" class="btn btn-sm btn-outline-primary" value="<fmt:message key="oscarMDS.segmentDisplay.btnAcknowledge"/>"
                           onclick="<carlos:encode value='<%= ackLabFunc %>' context="htmlAttribute"/>">
                    <% } %>
                    <% if (versionChainReliable) { %>
                    <input type="button" class="btn btn-sm btn-outline-secondary" value="<fmt:message key="oscarMDS.segmentDisplay.btnComment"/>"
                           onclick="return getComment('addComment',<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/>);">
                    <input type="button" class="btn btn-sm btn-outline-secondary" value="<fmt:message key="oscarMDS.index.btnForward"/>"
                           onClick="ForwardSelectedRows(<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/> + ':HL7', '', '')">
                    <% } %>
                    <input type="button" class="btn btn-sm btn-outline-secondary" value=" <fmt:message key="global.btnClose"/> " onClick="window.close()">
                    <input type="button" class="btn btn-sm btn-outline-secondary" value=" <fmt:message key="global.btnPrint"/> "
                           onClick="printPDF('<carlos:encode value='<%= segmentID %>' context="javaScriptAttribute"/>')" <%= versionChainReliable ? "" : "disabled" %>>
                    <% if (versionChainReliable && searchProviderNo != null) { // we were called from e-chart %>
                    <input type="button" class="btn btn-sm btn-outline-secondary" value=" <fmt:message key="oscarMDS.segmentDisplay.btnEChart"/> "
                           onClick="popupStart(360, 680, '${pageContext.request.contextPath}/oscarMDS/SearchPatient?labType=HL7&segmentID=<carlos:encode value='<%= segmentID %>' context="javaScript"/>&name=<%=java.net.URLEncoder.encode(handler.getLastName()+", "+handler.getFirstName(), StandardCharsets.UTF_8)%>', 'encounter')">

                    <% } %>
                </td>
                <td style="vertical-align:top; text-align:left; width:50%;">
                    <% if ("CLS".equals(handler.getMsgType())) { %>
                    <span class="Field2"><i><fmt:message key="oscarMDS.segmentDisplay.msgReportEndCLS"/></i></span>
                    <% } else { %>
                    <span class="Field2"><i><fmt:message key="oscarMDS.segmentDisplay.msgReportEnd"/></i></span>
                    <% } %>
                </td>
            </tr>
        </table>

        <br/>
        <table>
                    <c:if test="${hasMissingTests}">
                        <tr><td class="alert alert-info">
                        <!-- Missing Tests Information Section -->
                        <div class="info-section">
                            <p>&nbsp;&nbsp;<b>Info:</b> The following tests were not included in this version of the lab results:</p>
                            <table class="test-list" >
                                <c:forEach var="entry" items="${missingTests}">
                                    <tr>
                                        <td><span>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;${carlos:forHtml(entry.key)}</span></td>
                                        <td><b>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;<span class="status">${carlos:forHtml(entry.value.description)}</span></b></td>
                                    </tr>
                                </c:forEach>
                                    <tr>
                                        <td><span>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;If items are *reported under separate cover* see v1</span></td>
                                        <td></td>
                                    </tr>
                            </table>
                        </div>
                        </td></tr>
                    </c:if>
            <%
                for (String lName : allLicenseNames) {
            %>
            <tr>
                <td><carlos:encode value='<%= lName %>' context="html"/>
                </td>
            </tr>

            <% } %>
        </table>
        </td>
        </tr>
        </table>

    </form>
    </fieldset>

    <%String s = "" + System.currentTimeMillis();%>
    <a style="color:lightgrey;" href="javascript: void(0);" onclick="showHideItem('rawhl7<%=s%>');">show</a>
    <pre id="rawhl7<%=s%>" style="display:none;"><carlos:encode value='<%= hl7 %>' context="html"/></pre>
</div>
<%} %>

<script type="text/javascript"
        src="${pageContext.servletContext.contextPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>
<script type="text/javascript"
        src="${pageContext.servletContext.contextPath}/js/demographicProviderAutocomplete.js"></script>
<script type="text/javascript"
        src="${pageContext.servletContext.contextPath}/js/carlosAutocomplete.js"></script>
<script type="text/javascript"
        src="${pageContext.servletContext.contextPath}/library/dompurify/purify.min.js"></script>
<script src="${pageContext.servletContext.contextPath}/js/documentImageLoader.js"></script>
    <%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
<carlos:script src="/js/carlosPage.js"/>
<script type="text/javascript"
        src="${pageContext.servletContext.contextPath}/share/javascript/oscarMDSIndex.js"></script>

</body>
</html>
<%--
   AD Address
   CE Coded Entry
   CF Coded Element With Formatted Values
   CK Composite ID With Check Digit
   CN Composite ID And Name
   CP Composite Price
   CX Extended Composite ID With Check Digit
   DT Date
   ED Encapsulated Data
   FT Formatted Text (Display)
   MO Money
   NM Numeric
   PN Person Name
   RP Reference Pointer
   SN Structured Numeric
   ST String Data.
   TM Time
   TN Telephone Number
   TS Time Stamp (Date & Time)
   TX Text Data (Display)
   XAD Extended Address
   XCN Extended Composite Name And Number For Persons
   XON Extended Composite Name And Number For Organizations
   XPN Extended Person Number
   XTN Extended Telecommunications Number
--%>
