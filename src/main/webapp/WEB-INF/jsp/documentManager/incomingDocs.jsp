<%--

    Copyright (c) 2012- Centre de Medecine Integree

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
    Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
    as part of the OSCAR McMaster EMR System


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_edoc" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_edoc");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>


<%@page import="io.github.carlos_emr.carlos.commn.model.UserProperty" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO" %>
<%@page import="io.github.carlos_emr.carlos.util.UtilDateUtilities" %>
<%@page import="java.io.File" %>
<%@ page import="java.util.*" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="carlos" prefix="carlos" %>

<%@page import="org.springframework.web.context.support.WebApplicationContextUtils" %>
<%@page import="org.springframework.web.context.WebApplicationContext" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao, io.github.carlos_emr.carlos.commn.dao.DemographicDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.CtlDocClassDao,io.github.carlos_emr.carlos.commn.dao.QueueDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>


<%@page import="io.github.carlos_emr.carlos.documentManager.IncomingDocUtil" %>
<%@ page import="io.github.carlos_emr.carlos.documentManager.EDocUtil" %>
<%@ page import="io.github.carlos_emr.carlos.utility.PathValidationUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>

<jsp:useBean id="LastPatientsBean" class="java.util.ArrayList" scope="session"/>




<%
    String user_no = (String) session.getAttribute("user");

    String imageType = IncomingDocUtil.getAndSetViewDocumentAs(user_no, request.getParameter("imageType"));
    // An explicit read-only retry stays in this window's queue even when another session
    // changes the provider's shared default. Do not persist a retry as a preference change.
    String queueIdStr = request.getParameter("queueId");
    io.github.carlos_emr.carlos.managers.SecurityInfoManager queueSecurity = SpringUtils.getBean(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
    io.github.carlos_emr.carlos.utility.LoggedInInfo queueLogin = io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request);
    try {
        if (queueIdStr == null) {
            String selectedQueue = request.getParameter("defaultQueue");
            if (selectedQueue != null) io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.requireQueueAccess(queueSecurity, queueLogin, selectedQueue);
            queueIdStr = IncomingDocUtil.getAndSetIncomingDocQueue(user_no, selectedQueue);
        }
        io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.requireQueueAccess(queueSecurity, queueLogin, queueIdStr);
    } catch (SecurityException denied) {
        response.sendError(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN);
        return;
    }
    String entryMode = IncomingDocUtil.getAndSetEntryMode(user_no, request.getParameter("entryMode"));

    UserPropertyDAO userPropertyDAO = (UserPropertyDAO) SpringUtils.getBean(UserPropertyDAO.class);
    UserProperty uProp = userPropertyDAO.getProp(user_no, UserProperty.DOCUMENT_DESCRIPTION_TEMPLATE);
    String useDocumentDescriptionTemplateType = UserProperty.CLINIC;
    if (uProp != null && uProp.getValue().equals(UserProperty.USER)) {
        useDocumentDescriptionTemplateType = UserProperty.USER;
    }

    // add to most recent patient list
    int listsize = LastPatientsBean.size();
    String ptid = request.getParameter("lastdemographic_no") == null ? "" : request.getParameter("lastdemographic_no");
    boolean maySearchPatients = queueSecurity.hasPrivilege(queueLogin, "_demographic", "r", null);
    if (!maySearchPatients && "Fast".equals(entryMode)) {
        response.sendError(403);
        return;
    }
    java.util.Set<Integer> recentPatients = new java.util.LinkedHashSet<Integer>();
    for (Object recent : LastPatientsBean) {
        String id = String.valueOf(recent);
        if (io.github.carlos_emr.carlos.utility.PatientRecordAccess.canonicalizePositiveDemographicNo(id) != null) {
            recentPatients.add(Integer.valueOf(id));
        }
    }
    if (io.github.carlos_emr.carlos.utility.PatientRecordAccess.canonicalizePositiveDemographicNo(ptid) != null) {
        recentPatients.add(Integer.valueOf(ptid));
    }
    java.util.Set<Integer> permittedPatients = io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver.withSecurityManager(queueSecurity)
            .filterAllowedDemographics(queueLogin, recentPatients);
    if (maySearchPatients && io.github.carlos_emr.carlos.utility.PatientRecordAccess.canonicalizePositiveDemographicNo(ptid) != null
            && permittedPatients.contains(Integer.valueOf(ptid))) {
        if (LastPatientsBean.contains(ptid) == true) {
            LastPatientsBean.remove(LastPatientsBean.indexOf(ptid));
            LastPatientsBean.add(ptid);
        } else {
            LastPatientsBean.add(ptid);
            if (listsize > 2) {
                LastPatientsBean.remove(0);
            }
        }
    }

    java.util.Locale vLocale = request.getLocale();
    WebApplicationContext ctx = WebApplicationContextUtils.getRequiredWebApplicationContext(getServletConfig().getServletContext());
    ProviderLabRoutingDao providerLabRoutingDao = ctx.getBean(ProviderLabRoutingDao.class);
    DemographicDao demographicDao = ctx.getBean(DemographicDao.class);
    QueueDao queueDao = ctx.getBean(QueueDao.class);

    CtlDocClassDao docClassDao = ctx.getBean(CtlDocClassDao.class);
    List<String> reportClasses = docClassDao.findUniqueReportClasses();
    ArrayList<String> subClasses = new ArrayList<String>();
    ArrayList<String> consultA = new ArrayList<String>();
    ArrayList<String> consultB = new ArrayList<String>();
    for (String reportClass : reportClasses) {
        List<String> subClassList = docClassDao.findSubClassesByReportClass(reportClass);
        if (reportClass.equals("Consultant ReportA")) {
            consultA.addAll(subClassList);
        } else if (reportClass.equals("Consultant ReportB")) {
            consultB.addAll(subClassList);
        } else {
            subClasses.addAll(subClassList);
        }
    }
    for (String partA : consultA) {
        for (String partB : consultB) {
            subClasses.add(partA + " " + partB);
        }
    }

    List<Integer> routingIdList = providerLabRoutingDao.findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(user_no);
    Collections.sort(routingIdList, Collections.reverseOrder());

    List<Hashtable> queues = queueDao.getQueues();
    int queueId = 1;
    if (queueIdStr != null) {
        queueIdStr = queueIdStr.trim();
        queueId = Integer.parseInt(queueIdStr);
    }

    String errorMessage = "";
    String pdfNo = "";
    String pdfDirParam = request.getParameter("pdfDir");
    // Validate pdfDir against whitelist to prevent path traversal (CWE-22)
    String pdfDir = ("Fax".equals(pdfDirParam) || "Mail".equals(pdfDirParam)
            || "File".equals(pdfDirParam) || "Refile".equals(pdfDirParam))
            ? pdfDirParam : "Fax";
    String pdfDirectory = IncomingDocUtil.getIncomingDocumentFilePath(queueIdStr, pdfDir);
    String pdfAction = request.getParameter("pdfAction") == null ? "" : request.getParameter("pdfAction");
    String pdfPageNumber = request.getParameter("pdfPageNumber") == null ? "1" : request.getParameter("pdfPageNumber");
    // Validate pdfName with PathValidationUtils to prevent path traversal (CWE-22)
    String pdfNameParam = request.getParameter("pdfName");
    String pdfName = "";
    if (pdfNameParam != null && !pdfNameParam.isEmpty()) {
        try {
            File allowedPdfDir = new File(pdfDirectory);
            pdfName = PathValidationUtils.validatePath(pdfNameParam, allowedPdfDir).getName();
        } catch (SecurityException e) {
            MiscUtils.getLogger().warn("Path traversal attempt blocked for pdfName in incomingDocs.jsp");
            pdfName = "";
        }
    }
    String pdfExtractPageNumber = request.getParameter("pdfExtractPageNumber") == null ? "" : request.getParameter("pdfExtractPageNumber");

    // pdfAction rotates, deletes or extracts pages of the queued PDF: a mutation. The page
    // is reached through ViewIncomingDocuments2Action and also as ManageDocument's
    // nextIncomingDoc result, which bypasses that gate, so these checks are the shared
    // boundary for both entry paths. CSRFGuard protects only
    // POST/PUT/DELETE/PATCH, so a GET carrying pdfAction from a link, an image tag or a
    // prefetch would otherwise change the file with no token. Refuse it before touching
    // anything; the PdfInfoForm posts, so real operators never see this.
    if (!pdfAction.isEmpty() && !"POST".equals(request.getMethod())) {
        response.setHeader("Allow", "POST");
        response.sendError(jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return;
    }
    // The page itself only needs _edoc read (the gate above and ViewDocumentRead2Action), but
    // a page action rewrites or deletes the queued file. Hold it to the same _edoc write that
    // ManageDocument's addIncomingDocument requires, so a read-only user cannot change the
    // queue with a CSRF-valid POST.
    if (!pdfAction.isEmpty() && !ctx.getBean(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class)
            .hasPrivilege(io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "w", null)) {
        response.sendError(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN);
        return;
    }
    // doPagesAction ignores names it does not know; reject them so a typo or a new verb
    // cannot reach the page without first being added to the supported set.
    if (!pdfAction.isEmpty() && !IncomingDocUtil.isSupportedPageAction(pdfAction)) {
        response.sendError(jakarta.servlet.http.HttpServletResponse.SC_BAD_REQUEST);
        return;
    }

    try {
        String[] observedRevisions = request.getParameterValues("sourceRevision");
        String observedRevision = observedRevisions != null && observedRevisions.length == 1 ? observedRevisions[0] : null;
        IncomingDocUtil.doPagesAction(pdfAction, queueIdStr, pdfDir, pdfName, pdfPageNumber, pdfExtractPageNumber, vLocale, observedRevision);
    } catch (io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision.ConflictException | java.nio.file.NoSuchFileException changed) {
        out.clearBuffer();
        io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.pageSourceChanged(
                request, response, out, queueIdStr, pdfDir, request.getParameter("pdfNo"));
        return;
    } catch (IncomingDocUtil.PageEditAdmissionBusyException busy) {
        out.clearBuffer();
        io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.pageEditBusy(
                request, response, out, queueIdStr, pdfDir, request.getParameter("pdfNo"));
        return;
    } catch (io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask.BusyException busy) {
        errorMessage = io.github.carlos_emr.carlos.utility.LocaleUtils.getBundle(request.getLocale())
                .getString("dms.incomingDocs.editNotApplied");
    } catch (Exception e) {
        errorMessage = e.getMessage();
    }


    IncomingDocUtil myIncomingDocUtil = new IncomingDocUtil();
    List<String> pdfList = myIncomingDocUtil.getDocList(pdfDirectory);
    List<String> pdfListModifiedDate = myIncomingDocUtil.getPdfListModifiedDate();

    pdfNo = request.getParameter("pdfNo") == null ? "1" : request.getParameter("pdfNo");
    int pdfNoInt;
    try { pdfNoInt = Integer.parseInt(pdfNo); } catch (NumberFormatException e) { pdfNoInt = 1; }
    if (pdfNoInt <= 0) {
        pdfNoInt = 1;
    }

    if (pdfList.size() < pdfNoInt) {
        pdfNoInt = pdfList.size();
    }
    pdfNo = String.valueOf(pdfNoInt);

    int PdfIndex = pdfNoInt - 1;
    if (pdfList.size() >= 1 && PdfIndex <= (pdfList.size() - 1)) {
        pdfName = pdfList.get(PdfIndex);
    } else {
        pdfName = "";
    }

    List<String> docTypes = EDocUtil.getIncomingDocTypes();
    String todayDate = UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd");


    int tabIndex = 0;
    int numOfPage = 0;
    String sourceRevision = "";
    if (!pdfName.isEmpty()) {
        try (io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock.Lease viewLease =
                io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock.acquire(
                    new File(IncomingDocUtil.getIncomingDocumentFilePathName(queueIdStr, pdfDir, pdfName)), new File(pdfDirectory))) {
            numOfPage = IncomingDocUtil.getNumOfPages(queueIdStr, pdfDir, pdfName);
            sourceRevision = io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision.sha256(viewLease.source().toPath());
        } catch (io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask.BusyException busy) {
            // This JSP also follows successful POST mutations. Retry a constructed read-only
            // GET, never reload the current request and risk replaying a page edit or filing.
            out.clearBuffer();
            io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.pageCountBusy(
                    request, response, out, queueIdStr, pdfDir, pdfNo, pdfPageNumber, errorMessage);
            return;
        } catch (java.io.IOException unreadable) {
            out.clearBuffer();
            io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.pageCountFailed(
                    request, response, out, queueIdStr, pdfDir, pdfNo, pdfPageNumber, errorMessage);
            return;
        }
    }

    if (Integer.parseInt(pdfPageNumber) > numOfPage) {
        pdfPageNumber = String.valueOf(numOfPage);
    }
%>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
<html lang="${pageContext.request.locale.language}">
<head>
<style>
    .autocomplete_style {
        background: #fff;
        text-align: left;
        z-index: 2;
    }

    .autocomplete_style ul {
        border: 1px solid #aaa;
        margin: 0px;
        padding: 2px;
        list-style: none;
    }

    .autocomplete_style ul li.selected {
        background-color: #ffa;
        text-decoration: underline;
    }

    /* Save & Next stays unmistakably grey until a patient is selected; Bootstrap's
       default disabled state keeps the primary blue and reads as clickable.
       pointer-events must come back on: Bootstrap's .btn:disabled removes hit testing,
       which would silently kill both the tooltip and the not-allowed cursor. The
       disabled attribute still prevents activation, so the button stays unclickable. */
    #save:disabled {
        background-color: #adb5bd;
        border-color: #adb5bd;
        color: #495057;
        opacity: 1;
        cursor: not-allowed;
        pointer-events: auto;
    }

    /* Constrain the left panel so fields don't extend off-page */
    #incoming-docs-wrapper > table { width: 100%; table-layout: fixed; }
    #incoming-docs-wrapper > table > tbody > tr > td:first-child { width: 380px; overflow: hidden; }
    #incoming-docs-wrapper > table > tbody > tr > td:first-child table { width: 100% !important; }
    #incoming-docs-wrapper > table > tbody > tr > td:first-child input[type="text"],
    #incoming-docs-wrapper > table > tbody > tr > td:first-child select {
        max-width: 100%;
        box-sizing: border-box;
    }
    #incoming-docs-wrapper fieldset { border: 1px solid #ddd; border-radius: 4px; padding: 8px; margin-bottom: 8px; }
    #incoming-docs-wrapper legend { font-size: 12px; font-weight: bold; padding: 0 4px; width: auto; float: none; }
    #incoming-docs-wrapper fieldset input[type="button"] {
        font-size: 11px; padding: 2px 6px; margin: 1px;
    }


    .multiPage {
        background-color: #dc3545;
        color: #ffffff;
        font-weight: 600;
        padding: 0.15rem 0.45rem;
        border-radius: 0.25rem;
        font-size: 0.85em;
    }

    .topalign {
        vertical-align: text-top;
    }

    #incoming-docs-wrapper {
        margin: auto 15px;
    }

    * table {
        border-collapse: collapse;
        width: 100%;
    }
</style>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <link href="<%= request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
    <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/share/css/global.css"/>
    <link href="<%= request.getContextPath() %>/css/fontawesome-all.min.css" rel="stylesheet">
    <!-- main calendar program -->
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>
    <!-- language for the calendar -->
    <script type="text/javascript"
            src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key='global.javascript.calendar'/>"></script>
    <!-- the following script defines the Calendar.setup helper function, which makes
           adding a calendar a matter of 1 or 2 lines of code. -->
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>
    <!-- calendar stylesheet -->
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1"/>
    <script language="javascript" type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/Oscar.js"></script>
    <!-- Prototype.js/effects.js/controls.js removed — using vanilla JS (Phase 1c migration) -->

    <script type="text/javascript" src="<%= request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
    <script type="text/javascript" src="<%= request.getContextPath() %>/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/library/jquery/jquery-ui-1.14.2.min.css"/>

    <script type="text/javascript" src="<%= request.getContextPath() %>/js/demographicProviderAutocomplete.js"></script>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/carlosAutocomplete.js"></script>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/documentDescriptionTypeahead.js"></script>

    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/demographicProviderAutocomplete.css"/>
    <link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/css/autocomplete.css"/>
    <script type="text/javascript">
        var curPage =<carlos:encode value='<%= pdfPageNumber %>' context="javaScript"/>;
        var totalPage =<%=numOfPage%>;
        var ctx = '<%= request.getContextPath() %>';

        function popupPage(vheight, vwidth, varpage) {
            var page = "" + varpage;
            windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=50,screenY=0,top=0,left=0";
            var popup = window.open(page, "PopUp", windowprops);
            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = self;
                }
                popup.focus();
            }
        }

        function loadSelectedPdf(pdfDir) {
            seldocobj = document.getElementById('SelectPdfList');
            pdfNo = seldocobj.selectedIndex;
            if (pdfNo > 0) {
                loadPdf(pdfNo, pdfDir);
            } else {
                alert("<fmt:message key="dms.incomingDocs.nothingSelected"/>");
            }

        }

        function loadSelectedPage(queueId, pdfDir, pdfName) {
            seldocobj = document.getElementById('SelectPageList');
            PageNo = seldocobj.selectedIndex;

            if (PageNo > 0) {
                curPage = PageNo;
                showPageImg(queueId, pdfDir, pdfName, curPage);
            } else {
                alert("<fmt:message key="dms.incomingDocs.nothingSelected"/>");
            }
        }

        function loadPdf(pdfNo, pdfDir) {
            if (parseInt(pdfNo, 10) <= 0) {
                pdfNo = "1";
            }
            document.PdfInfoForm.pdfName.value = "";
            document.PdfInfoForm.pdfNo.value = pdfNo;
            document.PdfInfoForm.pdfDir.value = pdfDir;
            document.PdfInfoForm.submit();
        }

        function setImageType() {
            document.PdfInfoForm.imageType.value = document.getElementById('imageTypeList').options[document.getElementById('imageTypeList').selectedIndex].value;
            document.PdfInfoForm.pdfPageNumber.value = curPage;
            document.PdfInfoForm.submit();
        }

        function setEntryMode() {
            document.PdfInfoForm.entryMode.value = document.getElementById('entryModeList').options[document.getElementById('entryModeList').selectedIndex].value;
            document.PdfInfoForm.pdfPageNumber.value = curPage;
            document.PdfInfoForm.submit();
        }

        function setQueue() {
            document.PdfInfoForm.defaultQueue.value = document.getElementById('queueList').options[document.getElementById('queueList').selectedIndex].value;
            document.PdfInfoForm.submit();
        }

        function rotatePdf(pdfNo, pdfDir, pdfName, degrees) {
            if (totalPage == 0) {
                alert("<fmt:message key="dms.incomingDocs.selectDocumentFirst"/>");
            } else {
                document.PdfInfoForm.pdfNo.value = pdfNo;
                document.PdfInfoForm.pdfDir.value = pdfDir;
                document.PdfInfoForm.pdfName.value = pdfName;
                document.PdfInfoForm.pdfAction.value = "Rotate" + degrees;
                document.PdfInfoForm.pdfPageNumber.value = curPage;
                document.PdfInfoForm.submit();
            }
        }

        function rotateAllPagePdf(pdfNo, pdfDir, pdfName, degrees) {
            if (totalPage == 0) {
                alert("<fmt:message key="dms.incomingDocs.selectDocumentFirst"/>");
            } else {
                document.PdfInfoForm.pdfNo.value = pdfNo;
                document.PdfInfoForm.pdfDir.value = pdfDir;
                document.PdfInfoForm.pdfName.value = pdfName;
                document.PdfInfoForm.pdfAction.value = "RotateAll" + degrees;
                document.PdfInfoForm.pdfPageNumber.value = curPage;
                document.PdfInfoForm.submit();
            }

        }

        function deletePdf(pdfNo, pdfDir, pdfName) {
            if (pdfNo <= 0) {
                alert("<fmt:message key="dms.incomingDocs.selectDocumentFirst"/>");
            } else {
                var answer = confirm("<fmt:message key="dms.incomingDocs.areYouSureToDelete"/>" + pdfName + " ?");
                if (answer) {
                    document.PdfInfoForm.pdfNo.value = pdfNo;
                    document.PdfInfoForm.pdfDir.value = pdfDir;
                    document.PdfInfoForm.pdfName.value = pdfName;
                    document.PdfInfoForm.pdfAction.value = "DeletePDF";
                    document.PdfInfoForm.submit();
                }
            }
        }

        function deletePagePdf(pdfNo, pdfDir, pdfName) {
            if (totalPage == 0) {
                alert("<fmt:message key="dms.incomingDocs.nothingToDelete"/>");
            } else if (totalPage == 1) {
                alert("<fmt:message key="dms.incomingDocs.onlyOneToDeleteUseDeletePDF"/>");
            } else {
                var answer = confirm("<fmt:message key="dms.incomingDocs.areYouSureToDeletePage"/>" + curPage);
                if (answer) {
                    document.PdfInfoForm.pdfNo.value = pdfNo;
                    document.PdfInfoForm.pdfDir.value = pdfDir;
                    document.PdfInfoForm.pdfName.value = pdfName;
                    document.PdfInfoForm.pdfAction.value = "DeletePage";
                    document.PdfInfoForm.pdfPageNumber.value = curPage;
                    document.PdfInfoForm.submit();
                }
            }
        }

        function extractPagePdf(pdfNo, pdfDir, pdfName) {
            if (totalPage <= 1) {
                alert("<fmt:message key="dms.incomingDocs.nothingToExtract"/>");
            } else {
                var range = prompt("<fmt:message key="dms.incomingDocs.enterPagesToExtract"/> ", "1-" + curPage);
                if (range === null) return;
                range = range.trim();
                var validPages = range.length > 0;
                var selectedPages = new Set();
                var ranges = range.split(',');
                for (var i = 0; validPages && i < ranges.length; i++) {
                    var match = /^([0-9]+)(?:-([0-9]+))?$/.exec(ranges[i].trim());
                    if (!match) {
                        validPages = false;
                        break;
                    }
                    var first = Number(match[1]);
                    var last = match[2] === undefined ? first : Number(match[2]);
                    // Check bounds before expanding: user input must never determine
                    // an unbounded loop or allocate a sparse array with a huge index.
                    if (!Number.isSafeInteger(first) || !Number.isSafeInteger(last)
                            || first < 1 || last < first || last > totalPage) {
                        validPages = false;
                        break;
                    }
                    for (var pageNumber = first; pageNumber <= last; pageNumber++) {
                        selectedPages.add(pageNumber);
                    }
                }
                validPages = validPages && selectedPages.size > 0 && selectedPages.size < totalPage;

                if (validPages) {
                    document.PdfInfoForm.pdfNo.value = pdfNo;
                    document.PdfInfoForm.pdfDir.value = pdfDir;
                    document.PdfInfoForm.pdfName.value = pdfName;
                    document.PdfInfoForm.pdfAction.value = "ExtractPagePDF";
                    document.PdfInfoForm.pdfPageNumber.value = curPage;
                    document.PdfInfoForm.pdfExtractPageNumber.value = range;
                    document.PdfInfoForm.submit();
                } else {
                    alert("<fmt:message key="dms.incomingDocs.invalidPages"/>");
                }
            }
        }

        function printPdf(queueId, pdfDir, pdfName) {
            if (totalPage == 0) {
                alert("<fmt:message key="dms.incomingDocs.selectDocumentFirst"/>");
            } else {
                var url = '${carlos:forJavaScript(ctx)}/documentManager/ManageDocument?method=displayIncomingDocs'
                    + '&pdfDir=' + encodeURIComponent(pdfDir) + '&queueId=' + queueId + '&pdfName=' + encodeURIComponent(pdfName);
                popupPage(700, 960, url);
            }
        }

        // The explanation belongs to the disabled state only. checkSave() in
        // demographicProviderAutocomplete.js can re-disable the button when the typed
        // value no longer matches a selected patient, so both the visible help and the
        // tooltip are synchronized after each state change.
        function syncSaveTooltip() {
            var saveObj = document.getElementById('save');
            var saveHelp = document.getElementById('save-disabled-help');
            if (saveObj.disabled) {
                saveObj.setAttribute('title', saveObj.getAttribute('data-disabled-title'));
                saveObj.setAttribute('aria-describedby', 'save-disabled-help');
                saveHelp.hidden = false;
            } else {
                saveObj.removeAttribute('title');
                saveObj.removeAttribute('aria-describedby');
                saveHelp.hidden = true;
            }
        }

        // An MRP on the provider list belongs to the chosen patient and leaves with that patient.
        // Providers picked by hand stay.
        function choosePatient(demographicNo, label, MRPNo, MRPName) {
            var demogObj = document.getElementById('demofind');
            if (demogObj.value !== demographicNo) {
                removeMRP();
            }
            demogObj.value = demographicNo;
            document.getElementById('MRPNo').value = MRPNo;
            document.getElementById('MRPName').value = MRPName;

            document.getElementById('autocompletedemo').value = label;
            selectedDemos.push(label);

            document.getElementById('save').disabled = false;
            syncSaveTooltip();

            if (document.PdfInfoForm.pdfDir.value != "File" && MRPNo.length > 0) {
                flagMRP();
            }
        }

        function removeMRP() {
            document.getElementById('providerList').querySelectorAll('[data-mrp]').forEach(function (line) {
                line.remove();
            });
        }

        function flagMRP() {
            removeMRP();
            var line = addflagprovider(document.getElementById('MRPName').value,
                "(<fmt:message key="dms.incomingDocs.MRP"/>)", document.getElementById('MRPNo').value);
            line.dataset.mrp = 'true';
        }

        function getWidth() {
            var myWidth = 0;
            if (typeof (window.innerWidth) == 'number') {
                //Non-IE
                myWidth = window.innerWidth;
            } else if (document.documentElement && document.documentElement.clientWidth) {
                //IE 6+ in 'standards compliant mode'
                myWidth = document.documentElement.clientWidth;
            } else if (document.body && document.body.clientHeight) {
                //IE 4 compatible
                myWidth = document.body.clientWidth;
            }
            return myWidth;
        }


        function getHeight() {
            var myHeight = 0;
            if (typeof (window.innerHeight) == 'number') {
                //Non-IE
                myHeight = window.innerHeight;
            } else if (document.documentElement && document.documentElement.clientHeight) {
                //IE 6+ in 'standards compliant mode'
                myHeight = document.documentElement.clientHeight;
            } else if (document.body && (document.body.clientHeight)) {
                //IE 4 compatible
                myHeight = document.body.clientHeight;
            }
            return myHeight;
        }

        function showPageImg(queueId, pdfDir, pdfName, pn) {
            var url = "";
            var height = 700;
            if (getHeight() > 750) {
                height = getHeight() - 50;
            }

            var width = 800;
            if (getWidth() > 1250) {
                width = getWidth() - 450;
            }
            console.log("pdfName " + pdfName);
            if (pdfName.length === 0) {
                // No viewable document is selected (or its name failed path validation).
                // Show a clear message rather than an empty <iframe src=""> that just
                // renders as a blank right-hand pane with no explanation.
                document.getElementById('pgnum') ? document.getElementById('pgnum').innerHTML = '' : '';
                document.getElementById('docdisp') ? document.getElementById('docdisp').innerHTML = '<div style="padding:16px;color:#555;">No document is available to preview.</div>' : '';
            } else {
                document.getElementById('pgnum').innerHTML = pn + ' of <span class="<%= numOfPage > 1 ? "multiPage" : "singlePage" %>">' + totalPage + '</span>';

                if (document.PdfInfoForm.imageType.value === "Pdf") {
                    url = '<%=request.getContextPath()%>' + '/documentManager/ManageDocument?method=viewIncomingDocPageAsPdf'
                        + '&curPage=' + pn + '&pdfDir=' + encodeURIComponent(pdfDir) + '&queueId=' + queueId + '&pdfName=' + encodeURIComponent(pdfName) + "#view=fitV";
                } else {
                    url = '<%=request.getContextPath()%>' + '/documentManager/ManageDocument?method=viewIncomingDocPageAsImage'
                        + '&curPage=' + pn + '&pdfDir=' + encodeURIComponent(pdfDir) + '&queueId=' + queueId + '&pdfName=' + encodeURIComponent(pdfName);
                }
                document.getElementById('docdisp').innerHTML = '<iframe	src="' + url + '"  width="' + (width) + '" height="' + (height) + '" ></iframe>';
            }
        }

        function nextPage(queueId, pdfDir, pdfName) {
            curPage++;
            if (curPage >= totalPage) {
                curPage = totalPage;
            }
            showPageImg(queueId, pdfDir, pdfName, curPage);
        }

        function prevPage(queueId, pdfDir, pdfName) {
            curPage--;
            if (curPage < 1) {
                curPage = 1;
            }
            showPageImg(queueId, pdfDir, pdfName, curPage);
        }

        function firstPage(queueId, pdfDir, pdfName) {
            if (totalPage > 0) {
                curPage = 1;
            } else {
                curPage = 0;
            }
            showPageImg(queueId, pdfDir, pdfName, curPage);
        }

        function lastPage(queueId, pdfDir, pdfName) {
            curPage = totalPage;
            showPageImg(queueId, pdfDir, pdfName, curPage);
        }

        function selectDocDesc(desc) {
            var docDescObj = document.getElementById('documentDescription');
            docDescObj.value = desc;
        }

        function selectDocType(num) {
            var selObj = document.getElementById('docType');
            selObj.selectedIndex = num;
            addDocumentDescriptionTemplateButton();
        }


        function trim(stringToTrim) {
            return stringToTrim.replace(/^\s+|\s+$/g, "");
        }

        function checkDocument() {
            var n = "<carlos:encode value='<%= pdfName %>' context="javaScriptBlock"/>";
            if (n.length == 0) {
                alert("<fmt:message key="dms.incomingDocs.nothingToSave"/>");
                return false;
            }


            if (totalPage == 0) {
                alert("<fmt:message key="dms.incomingDocs.nothingToSave"/>");
                return false;
            }

            var selObj = document.getElementById('docType');
            var selIndex = selObj.selectedIndex;
            if (selIndex == 0) {
                alert("<fmt:message key="dms.incomingDocs.missingDocumentType"/>");
                return false;
            }

            var docDescObj = document.getElementById('documentDescription');

            var a = trim(docDescObj.value);
            if (a.length == 0) {
                alert("<fmt:message key="dms.incomingDocs.missingDocumentDescription"/>");
                return false;
            }
            // document.docdesc counts code points (utf8mb4), as Array.from does, so an emoji is one
            // character. ManageDocument2Action refuses a longer description too; that is the check that holds.
            if (Array.from(docDescObj.value.replace(/^[\x00-\x20]+|[\x00-\x20]+$/g, '')).length > <%= io.github.carlos_emr.carlos.commn.model.Document.DESCRIPTION_MAX_LENGTH %>) {
                <fmt:message key="dms.error.descriptionTooLong" var="msgDescriptionTooLongText"/>
                alert('${carlos:forJavaScript(msgDescriptionTooLongText)}');
                docDescObj.focus();
                return false;
            }


            if (!validDate("observationDate")) {
                alert("<fmt:message key="dms.incomingDocs.invalidDate"/>");
                return false;
            }

            if (document.PdfInfoForm.pdfDir.value != "File") {
                var flagproviderObj = document.getElementsByName('flagproviders');
                if (flagproviderObj.length == 0) {
                    if (!confirm("<fmt:message key="dms.incomingDocs.saveWithoutFlagging"/>")) {
                        return false;
                    }
                }
            }


            document.getElementById('lastdemographic_no').value = document.getElementById('demofind').value;
            return true;
        }

        function removeThisProv(th) {
            var parent = th.parentNode;
            var parent1 = parent.parentNode;
            parent1.removeChild(parent);
        }

        function loadMaster() {
            var demogObj = document.getElementById('demofind');
            var demo = demogObj.value;
            if (demo == "-1") {
                alert("<fmt:message key="dms.incomingDocs.selectDemographicFirst"/>");
            } else {
                popupPage(710, 1024, '${carlos:forJavaScript(ctx)}/demographic/DemographicEdit?demographic_no=' + demo + '');
            }
        }

        function loadApptHistory() {
            var demogObj = document.getElementById('demofind');
            var demo = demogObj.value;

            if (demo == "-1") {
                alert("<fmt:message key="dms.incomingDocs.selectDemographicFirst"/>");
            } else {
                popupPage(710, 1024, '${carlos:forJavaScript(ctx)}/demographic/DemographicApptHistory?demographic_no=' + encodeURIComponent(demo) + '&orderby=appttime&dboperation=appt_history&limit1=0&limit2=25');
            }
        }

        function setDescriptionIfEmpty() {
            var docDescObj = document.getElementById('documentDescription');

            var a = trim(docDescObj.value);
            if (a.length == 0) {
                docDescObj.value = document.getElementById('docSubClass').value;
            }

        }

        window.onload = function () {
            // Vanilla autocomplete replacing Autocompleter.Local
            (function() {
                var input = document.getElementById('docSubClass');
                var dropdown = document.getElementById('docSubClass_list');
                if (!input || !dropdown) return;
                input.addEventListener('input', function() {
                    var val = input.value.toLowerCase();
                    while (dropdown.firstChild) { dropdown.removeChild(dropdown.firstChild); }
                    if (val.length === 0) { dropdown.style.display = 'none'; return; }
                    var matches = docSubClassList.filter(function(item) {
                        return item.toLowerCase().indexOf(val) !== -1;
                    });
                    if (matches.length === 0) { dropdown.style.display = 'none'; return; }
                    var ul = document.createElement('ul');
                    matches.forEach(function(match) {
                        var li = document.createElement('li');
                        li.textContent = match;
                        li.style.cursor = 'pointer';
                        li.addEventListener('mousedown', function(e) {
                            e.preventDefault();
                            input.value = match;
                            dropdown.style.display = 'none';
                        });
                        li.addEventListener('mouseover', function() { li.classList.add('selected'); });
                        li.addEventListener('mouseout', function() { li.classList.remove('selected'); });
                        ul.appendChild(li);
                    });
                    dropdown.appendChild(ul);
                    dropdown.style.display = 'block';
                });
                input.addEventListener('blur', function() {
                    setTimeout(function() { dropdown.style.display = 'none'; }, 200);
                });
            })();
            setupDocDescriptionTypeahead(null);
        }

        var docSubClassList = [
            <% for (int i = 0; i < subClasses.size(); i++) {%>
            "<carlos:encode value='<%= subClasses.get(i) %>' context="javaScriptBlock"/>"<%=(i < subClasses.size() - 1) ? "," : ""%>
            <% }%>
        ];

        if (typeof (window.external) != 'undefined') {
            //yes, this is evil browser sniffing, but only IE has this bug
            document.getElementsByName = function (name, tag) {
                if (!tag) {
                    tag = '*';
                }

                var elems = document.getElementsByTagName(tag);
                var res = [];
                var att = "";
                //alert("len:"+elems.length+" "+name);
                for (var i = 0; i < elems.length; i++) {
                    att = elems[i].getAttribute('name');
                    //alert(att);
                    if (att == name) {
                        //      alert("att"+att);
                        res.push(elems[i]);
                        //    alert("elem"+elems[i]);
                    }
                }
                return res;
            }

        }

        renderCalendar = function (id, inputFieldId) {
            Calendar.setup({inputField: inputFieldId, ifFormat: "%Y-%m-%d", showsTime: false, button: id});
        }


        function addMRP() {
            var MRPNo = document.getElementById('MRPNo').value;
            var demo = document.getElementById('demofind').value;
            if (demo == "-1") {
                alert("<fmt:message key="dms.incomingDocs.selectDemographicFirst"/>");
            } else {
                if (MRPNo != null && MRPNo.length > 0) {
                    flagMRP();
                } else {
                    alert("<fmt:message key="dms.incomingDocs.noMRP"/>");
                }
            }
        }

        function addDocumentDescriptionTemplateButton() {
            if (document.PdfInfoForm.entryMode.value == "Fast") {
                var bdoc;
                var docDescriptionList;
                var docType = document.getElementById('docType').options[document.getElementById('docType').selectedIndex].value;

                docDescriptionList = document.getElementById('docDescriptionList');
                while (docDescriptionList.hasChildNodes()) {
                    docDescriptionList.removeChild(docDescriptionList.lastChild);
                }

                var url = "<%=request.getContextPath()%>/DocumentDescriptionTemplate";
                var data = 'method=getDocumentDescriptionFromDocType&doctype=' + encodeURIComponent(docType) + "&providerNo=<carlos:encode value='<%= StringUtils.noNull(user_no) %>' context="javaScript"/>&useDocumentDescriptionTemplateType=<carlos:encode value='<%= useDocumentDescriptionTemplateType %>' context="javaScript"/>";
                var csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
                var csrfToken = csrfEl ? csrfEl.value : '';
                fetch(url, {
                    method: 'POST',
                    headers: {
                        'Content-Type': 'application/x-www-form-urlencoded',
                        'X-Requested-With': 'XMLHttpRequest',
                        'CSRF-TOKEN': csrfToken
                    },
                    credentials: 'same-origin',
                    body: data
                })
                .then(function(response) {
                    if (!response.ok || response.redirected) throw new Error('Description shortcuts request failed');
                    return response.json();
                })
                .then(function(json) {
                    if (json != null) {
                        for (var i = 0; i < json.documentDescriptionTemplate.length; i++) {
                            bdoc = document.createElement('input');
                            bdoc.setAttribute("type", "button");
                            bdoc.setAttribute("value", json.documentDescriptionTemplate[i].descriptionShortcut);
                            var description = json.documentDescriptionTemplate[i].description;
                            bdoc.setAttribute("title", description);
                            bdoc.onclick = (function(desc) {
                                return function() { selectDocDesc(desc); };
                            })(description);
                            document.getElementById('docDescriptionList').appendChild(bdoc);
                        }
                    }
                })
                .catch(function() {
                    // Say so instead of leaving an empty row: a refused or failed read is otherwise
                    // indistinguishable from a type with no shortcuts (issue #5057).
                    var note = document.createElement('span');
                    note.className = 'text-danger small';
                    note.textContent = '<fmt:message key="dms.incomingDocs.descriptionShortcutsUnavailable" var="descriptionShortcutsUnavailable"/><carlos:encode value="${descriptionShortcutsUnavailable}" context="javaScript"/>';
                    document.getElementById('docDescriptionList').appendChild(note);
                });
            }
        }
    </script>
</head>
<body>
<div class="page-header-bar">
    <h4 class="page-header-title"><fmt:message key="inboxmanager.document.incomingDocs"/></h4>
    <button type="button" class="btn btn-secondary btn-sm" onclick="window.close();">Back</button>
</div>
<div id="incoming-docs-wrapper" class="container-fluid">
    <table>
        <tr style="display: flex;">
            <td align="left" valign="top">
                <form method="post" name="PdfInfoForm" action="<%= request.getContextPath() %>/documentManager/ViewIncomingDocs">
                    <input type="hidden" name="pdfNo" value="<carlos:encode value='<%= pdfNo %>' context="htmlAttribute"/>">
                    <input type="hidden" name="pdfDir" value="<carlos:encode value='<%= pdfDir %>' context="htmlAttribute"/>">
                    <input type="hidden" name="pdfName" value="<carlos:encode value='<%= pdfName %>' context="htmlAttribute"/>">
                    <input type="hidden" name="sourceRevision" value="<carlos:encode value='<%= sourceRevision %>' context="htmlAttribute"/>">
                    <input type="hidden" name="pdfAction" value="">
                    <input type="hidden" name="pdfPageNumber" value="1">
                    <input type="hidden" name="pdfExtractPageNumber" value="">
                    <input type="hidden" name="imageType" value="<carlos:encode value='<%= imageType %>' context="htmlAttribute"/>">
                    <input type="hidden" name="defaultQueue" value="<carlos:encode value='<%= queueIdStr %>' context="htmlAttribute"/>">
                    <input type="hidden" name="entryMode" value="<carlos:encode value='<%= entryMode %>' context="htmlAttribute"/>">
                    <table width="350">
                        <%if (errorMessage.length() > 0) {%>
                        <tr>
                            <td><div class="alert alert-danger py-1 px-2 mb-1" role="alert"><carlos:encode value='<%= errorMessage %>' context="html"/></div></td>
                        </tr>
                        <%}%>
                        <tr>
                            <td><fmt:message key="dms.incomingDocs.queue"/>:
                                <select id="queueList" name="queueList" onchange="setQueue();" class="form-select form-select-sm" style="display:inline-block;width:auto;">
                                    <%
                                        for (Hashtable ht : queues) {
                                            int id = (Integer) ht.get("id");
                                            String qName = (String) ht.get("queue");
                                    %>
                                    <option value="<%=id%>" <%=((id == queueId) ? " selected" : "")%>><carlos:encode value='<%= qName %>' context="html"/>
                                    </option>
                                    <%}%>
                                </select>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <div class="d-flex gap-1 flex-wrap">
                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('1','Fax');"><fmt:message key="dms.incomingDocs.fax"/></button>
                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('1','Mail');"><fmt:message key="dms.incomingDocs.mail"/></button>
                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('1','File');"><fmt:message key="dms.incomingDocs.file"/></button>
                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('1','Refile');"><fmt:message key="dms.incomingDocs.refile"/></button>
                                </div>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <fieldset>
                                    <legend>[<carlos:encode value='<%= pdfDir %>' context="html"/>]: <% if (pdfNoInt <= 0) {%><fmt:message key="dms.incomingDocs.noFile"/><% } else {%> <carlos:encode value='<%= pdfNo %>' context="html"/>/ <%=pdfList.size()%>
                                        <b><carlos:encode value='<%= String.valueOf(pdfList.get(pdfNoInt - 1)) %>' context="html"/>
                                        </b> <%}%></legend>
                                    <table>
                                        <tr>
                                            <td>
                                                <select tabIndex="<%=tabIndex++%>" name="SelectPdfList"
                                                        id="SelectPdfList" onchange="loadSelectedPdf('<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>');">
                                                    <option value=""><fmt:message key="dms.incomingDocs.selectPDF"/></option>
                                                    <%
                                                        for (int p = 0; p < pdfList.size(); p++) {
                                                            String docName = pdfList.get(p);
                                                            String docModifiedDate = pdfListModifiedDate.get(p);
                                                    %>
                                                    <option value="<carlos:encode value='<%= docName %>' context="htmlAttribute"/>" title="<carlos:encode value='<%= docName %>' context="htmlAttribute"/>"><%=p + 1%>
                                                        ) <carlos:encode value='<%= docModifiedDate %>' context="html"/>
                                                    </option>
                                                    <%}%>
                                                </select></td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('1','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.first"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('<%=Integer.parseInt(pdfNo) - 1%>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.previous"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('<%=Integer.parseInt(pdfNo) + 1%>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.next"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="loadPdf('<%=pdfList.size()%>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.last"/></button>
                                                </div>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="printPdf('<carlos:encode value='<%= queueIdStr %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>');"><fmt:message key="global.btnPrint"/></button>
                                                    <button type="button" class="btn btn-outline-danger btn-sm" onclick="deletePdf('<carlos:encode value='<%= pdfNo %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.deletePDF"/></button>
                                                </div>
                                            </td>
                                        </tr>
                                    </table>
                                </fieldset>
                                <fieldset>
                                    <legend><fmt:message key="dms.incomingDocs.page"/></legend>
                                    <table>
                                        <tr>
                                            <td>
                                                <select tabIndex="<%=tabIndex++%>" name="SelectPageList"
                                                        id="SelectPageList"
                                                        onchange="loadSelectedPage('<carlos:encode value='<%= queueIdStr %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>');">
                                                    <option value=""><fmt:message key="dms.incomingDocs.selectPage"/></option>
                                                    <%
                                                        for (int p = 1; p <= numOfPage; p++) {
                                                    %>
                                                    <option value="<%=p%>"><%=p%>
                                                    </option>
                                                    <%}%>
                                                </select>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" id="firstP" class="btn btn-outline-secondary btn-sm" onclick="firstPage('<carlos:encode value='<%= queueIdStr %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.first"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="prevPage('<carlos:encode value='<%= queueIdStr %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.previous"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="nextPage('<carlos:encode value='<%= queueIdStr %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.next"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="lastPage('<carlos:encode value='<%= queueIdStr %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.last"/></button>
                                                </div>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <small class="text-muted"><fmt:message key="dms.incomingDocs.rotateThisPage"/>:</small>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="rotatePdf('<carlos:encode value='<%= pdfNo %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>','180');">180</button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="rotatePdf('<carlos:encode value='<%= pdfNo %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>','90');">+90</button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="rotatePdf('<carlos:encode value='<%= pdfNo %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>','M90');">-90</button>
                                                </div>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <small class="text-muted"><fmt:message key="dms.incomingDocs.rotateAllPages"/>:</small>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="rotateAllPagePdf('<carlos:encode value='<%= pdfNo %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>','180');">180</button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="rotateAllPagePdf('<carlos:encode value='<%= pdfNo %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>','90');">+90</button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="rotateAllPagePdf('<carlos:encode value='<%= pdfNo %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>','M90');">-90</button>
                                                </div>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="d-flex gap-1 flex-wrap">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" onclick="extractPagePdf('<carlos:encode value='<%= pdfNo %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.extractPage"/></button>
                                                    <button type="button" class="btn btn-outline-danger btn-sm" onclick="deletePagePdf('<carlos:encode value='<%= pdfNo %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfDir %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= pdfName %>' context="javaScriptAttribute"/>');"><fmt:message key="dms.incomingDocs.deletePage"/></button>
                                                </div>
                                            </td>
                                        </tr>
                                    </table>
                                </fieldset>
                            </td>
                        </tr>
                    </table>
                </form>
                <fieldset>
                    <legend><fmt:message key="dms.incomingDocs.dataEntryMode"/>:
                        <select tabIndex="<%=tabIndex++%>" name="entryModeList" id="entryModeList"
                                onchange="setEntryMode();">
                            <option value="Normal" <%=entryMode.equals("Normal") ? "selected" : ""%> ><fmt:message key="dms.incomingDocs.normal"/></option>
                            <option value="Fast" <%=entryMode.equals("Fast") ? "selected" : ""%> ><fmt:message key="dms.incomingDocs.fast"/></option>
                        </select>
                    </legend>
                    <fmt:message key="faxAnnotateViewer.status.documentServerBusy" var="incomingWaitMessage"/>
                    <fmt:message key="faxAnnotateViewer.alert.saveUnconfirmed" var="incomingUnconfirmedMessage"/>
                    <fmt:message key="faxAnnotateViewer.status.saving" var="incomingSavingMessage"/>
                    <form id="forms_" method="post" action="ManageDocument" data-incoming-filing="true"
                          data-saving-message="<carlos:encode value='${incomingSavingMessage}' context="htmlAttribute"/>"
                          data-wait-message="<carlos:encode value='${incomingWaitMessage}' context="htmlAttribute"/>"
                          data-unconfirmed-message="<carlos:encode value='${incomingUnconfirmedMessage}' context="htmlAttribute"/>">
                        <input type="hidden" name="method" value="addIncomingDocument"/>
                        <input type="hidden" name="pdfDir" value="<carlos:encode value='<%= pdfDir %>' context="htmlAttribute"/>">
                        <input type="hidden" name="pdfName" value="<carlos:encode value='<%= pdfName %>' context="htmlAttribute"/>">
                    <input type="hidden" name="sourceRevision" value="<carlos:encode value='<%= sourceRevision %>' context="htmlAttribute"/>">
                        <input type="hidden" name="queueId" value="<carlos:encode value='<%= queueIdStr %>' context="htmlAttribute"/>">
                        <input type="hidden" name="pdfNo" value="<carlos:encode value='<%= pdfNo %>' context="htmlAttribute"/>">
                        <input type="hidden" name="queue" value="1">
                        <input type="hidden" name="pdfAction" value="">
                        <input type="hidden" name="lastdemographic_no" id="lastdemographic_no" value="">
                        <input type="hidden" name="entryMode" value="<carlos:encode value='<%= entryMode %>' context="htmlAttribute"/>">
                        <table border="0" width="350">
                            <% if (entryMode.equals("Fast")) {%>
                            <tr>
                                <td colspan="2" width="350">
                                    <%
                                        for (int j = 0; j < docTypes.size(); j++) {
                                            String docType = docTypes.get(j);
                                    %>
                                    <input type="button" value="<carlos:encode value='<%= docType.length()<3?docType:docType.substring(0, 3) %>' context="htmlAttribute"/>"
                                           title="<carlos:encode value='<%= docType %>' context="htmlAttribute"/>" onclick="selectDocType(<%=j%>+1);"> <%}%>
                                </td>
                            </tr>
                            <%}%>
                            <tr>
                                <td><fmt:message key="dms.incomingDocs.type"/>:</td>
                                <td>
                                    <select tabIndex="<%=tabIndex++%>" name="docType" id="docType"
                                            onchange="addDocumentDescriptionTemplateButton()">
                                        <option value=""><fmt:message key="dms.incomingDocs.selectType"/></option>
                                        <%
                                            for (int j = 0; j < docTypes.size(); j++) {
                                                String docType = docTypes.get(j);
                                        %>
                                        <option value="<carlos:encode value='<%= docType %>' context="htmlAttribute"/>"><carlos:encode value='<%= docType %>' context="html"/>
                                        </option>
                                        <%}%>
                                    </select>
                                </td>
                            </tr>
                            <tr>
                                <td><fmt:message key="dms.incomingDocs.class"/>:</td>
                                <td><select name="docClass" id="docClass">
                                    <option value=""><fmt:message key="dms.incomingDocs.selectClass"/></option>
                                    <% boolean consultShown = false;
                                        for (String reportClass : reportClasses) {
                                            if (reportClass.startsWith("Consultant Report")) {
                                                if (consultShown) {
                                                    continue;
                                                }
                                                reportClass = "Consultant Report";
                                                consultShown = true;
                                            }
                                    %>
                                    <option value="<carlos:encode value='<%= reportClass %>' context="htmlAttribute"/>"><carlos:encode value='<%= reportClass %>' context="html"/>
                                    </option>
                                    <% }%>
                                </select>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2"><fmt:message key="dms.incomingDocs.docSubClass"/>:
                                    <input type="text" name="docSubClass" id="docSubClass" style="width:100%;">
                                    <div class="autocomplete_style" id="docSubClass_list"></div>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <div id="docDescriptionList"></div>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2"><label for="documentDescription"><fmt:message key="dms.incomingDocs.description"/>:</label></td>
                            </tr>
                            <tr>
                                <%-- No maxlength: a browser clips a paste to maxlength in UTF-16 units before any check
                                     runs. checkDocument() and ManageDocument2Action refuse a description longer than
                                     Document.DESCRIPTION_MAX_LENGTH code points. --%>
                                <td colspan="2"><input tabIndex="<%=tabIndex++%>" type="text" style="width:100%;"
                                                       id="documentDescription" name="documentDescription" value=""
                                                       onfocus="setDescriptionIfEmpty();"/></td>
                            </tr>
                            <tr>
                                <td><fmt:message key="dms.incomingDocs.obsDate"/>:
                                    <a id="obsdate" onmouseover="renderCalendar(this.id,'observationDate' );"
                                       href="javascript:void(0);"><img title="Calendar"
                                                                       src="<%=request.getContextPath()%>/images/cal.gif"
                                                                       alt="Calendar" border="0"/></a></td>
                                <td>
                                    <input tabIndex="<%=tabIndex++%>" id="observationDate" name="observationDate"
                                           type="text" maxlength="10" size="10" value="<%=todayDate%>">
                                </td>
                            </tr>
                            <% if (entryMode.equals("Fast")) {%>
                            <tr>
                                <td><fmt:message key="dms.incomingDocs.lastPatients"/>:</td>
                            </tr>
                            <tr>
                                <td colspan="2"><%
                                    String valueid = "";
                                    if (!LastPatientsBean.isEmpty()) {
                                        for (int counter = (LastPatientsBean.size() - 1); counter >= 0; counter--) {
                                            valueid = LastPatientsBean.get(counter).toString();
                                            if (io.github.carlos_emr.carlos.utility.PatientRecordAccess.canonicalizePositiveDemographicNo(valueid) == null
                                                    || !permittedPatients.contains(Integer.valueOf(valueid))) continue;
                                            Demographic demo = demographicDao.getDemographic(valueid);
                                            if (demo != null) {
                                                Provider mrp = demo.getProvider();
                                %>
                                    <input type="button"
                                           value="<carlos:encode value='<%= demo.getLastName() + ", " + demo.getFirstName() + " (" + demo.getYearOfBirth() + "-" + demo.getMonthOfBirth() + "-" + demo.getDateOfBirth() + ")" %>' context="htmlAttribute"/>"
                                           id="demvalueid<carlos:encode value='<%= valueid %>' context="htmlAttribute"/>"
                                           onclick="choosePatient('<carlos:encode value='<%= valueid %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= demo.getLastName() + ", " + demo.getFirstName() + " (" + demo.getYearOfBirth() + "-" + demo.getMonthOfBirth() + "-" + demo.getDateOfBirth() + ")" %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= demo.getProviderNo() %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= mrp == null ? "" : mrp.getFormattedName() %>' context="javaScriptAttribute"/>')"/>
                                    <%

                                                }
                                            }
                                        }%>
                                </td>
                            </tr>
                            <%}%>
                            <tr>
                                <td colspan="2"><fmt:message key="dms.incomingDocs.demographic"/>: <input type="button"
                                                                                                           value="M"
                                                                                                           onclick="loadMaster()">
                                    <input type="button" value="H" onclick="loadApptHistory();">
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <input id="saved" type="hidden" name="saved" value="false"/>
                                    <input type="hidden" name="demog" value="-1" id="demofind"/>
                                    <input tabIndex="<%=tabIndex++%>" type="text" id="autocompletedemo"
                                           onchange="checkSave('');syncSaveTooltip();" name="demographicKeyword" style="width:100%;"/>
                                    <div id="autocomplete_choices" class="autocomplete"></div>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2"><input type="button" id="createNewDemo"
                                                       value="<fmt:message key="dms.incomingDocs.createNewDemographic"/>"
                                                       onclick="popupPage(700,960,'<%= request.getContextPath() %>/demographic/ViewDemographicAddARecordHtm','demographic')"/>
                                </td>
                            </tr>
                            <tr>
                                <td valign="top" colspan="2"><fmt:message key="dms.incomingDocs.flagProvider"/>:</td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <input type="hidden" name="provi" id="provfind"/>
                                    <input type="hidden" name="MRPNo" id="MRPNo"/>
                                    <input type="hidden" name="MRPName" id="MRPName"/>
                                    <input type="button" value="MRP" onclick="addMRP();">
                                    <% if (entryMode.equals("Fast")) {
                                        int i = 0;
                                        SortedMap<String, Provider> sm = new TreeMap<String, Provider>();
                                        String pname = "";
                                        for (i = 0; (i < routingIdList.size() && i < 10); i++) {

                                            Integer p1 = routingIdList.get(i);
                                            List<Object[]> searchResult;
                                            searchResult = providerLabRoutingDao.findProviderAndLabRoutingById(p1);

                                            for (Object[] o : searchResult) {
                                                Provider provider = (Provider) o[0];

                                                if (provider != null) {
                                                    pname = provider.getLastName() + " " + provider.getFirstName();
                                                    sm.put(pname, provider);
                                                }
                                            }
                                        }
                                        Set s = sm.entrySet();
                                        Iterator it = s.iterator();

                                        while (it.hasNext()) {
                                            Map.Entry m = (Map.Entry) it.next();

                                            Provider sortedprovider = (Provider) m.getValue();
                                            if (sortedprovider != null) {
                                                pname = (sortedprovider.getLastName() + " " + sortedprovider.getFirstName()).trim();
                                                StringBuilder sbInitials = new StringBuilder();
                                                String[] nameParts = pname.split(" ");
                                                for (String part : nameParts) {
                                                    sbInitials.append(part.charAt(0));
                                                }
                                                String initials = sbInitials.toString();
                                    %>
                                    <input type="button" value="<carlos:encode value='<%= initials %>' context="htmlAttribute"/>"
                                           title="<carlos:encode value='<%= sortedprovider.getFirstName() + " " + sortedprovider.getLastName() %>' context="htmlAttribute"/>"
                                           onclick="addflagprovider('<carlos:encode value='<%= sortedprovider.getFirstName() %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= sortedprovider.getLastName() %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= sortedprovider.getProviderNo() %>' context="javaScriptAttribute"/>');">
                                    <% }
                                    }

                                    }%>

                                    <input tabIndex="<%=tabIndex++%>" type="text" id="autocompleteprov"
                                           name="ProvKeyword" style="width:100%;"/>
                                    <div id="autocomplete_choicesprov" class="autocomplete"></div>
                                    <div id="providerList"></div>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2" align="left">
                                    <fmt:message key="dms.incomingDocs.selectPatientToSave" var="selectPatientToSaveMessage"/>
                                    <button type="submit" onclick="return checkDocument();" name="save"
                                            tabIndex="<%=tabIndex++%>" id="save" disabled class="btn btn-primary btn-sm"
                                            title="<carlos:encode value='${selectPatientToSaveMessage}' context="htmlAttribute"/>"
                                            data-disabled-title="<carlos:encode value='${selectPatientToSaveMessage}' context="htmlAttribute"/>"
                                            aria-describedby="save-disabled-help"><fmt:message key="inboxmanager.document.SaveAndNext"/></button>
                                    <p id="incoming-filing-status" role="status" aria-live="polite"></p>
                                    <div id="save-disabled-help" class="form-text text-muted">
                                        <carlos:encode value='${selectPatientToSaveMessage}' context="html"/>
                                    </div>
                                </td>
                            </tr>
                        </table>
                    </form>
                </fieldset>
            </td>
            <td class="topalign">
                <div>
                    <%if (Integer.parseInt(pdfNo) > 0) {%>Page : <b id="pgnum"><carlos:encode value='<%= pdfPageNumber %>' context="html"/> <fmt:message key="dms.incomingDocs.of"/><span
                        class="<%= numOfPage > 1 ? "multiPage" : "singlePage" %>"> <%=numOfPage%> <%}%></span></b>
                    <fmt:message key="dms.incomingDocs.viewAs"/>:
                    <select tabIndex="<%=tabIndex++%>" name="imageTypeList" id="imageTypeList"
                            onchange="setImageType();">
                        <option value="Pdf" <%=imageType.equals("Pdf") ? "selected" : ""%> ><fmt:message key="dms.incomingDocs.PDF"/></option>
                        <option value="Image" <%=imageType.equals("Image") ? "selected" : ""%> ><fmt:message key="dms.incomingDocs.image"/></option>
                    </select>
                </div>
                <div id="docdisp"></div>
            </td>
        </tr>
        <script type="text/javascript">
            initProviderAutocomplete("#autocompleteprov", "<%= request.getContextPath()%>",
                function (providerNo, firstName, lastName) {
                    document.getElementById('provfind').value = providerNo;
                    addflagprovider(firstName, lastName, providerNo);
                    document.getElementById('autocompleteprov').value = '';
                });

            function addflagprovider(pfirstname, plastname, provider_no) {
                var link = document.createElement('a');
                link.id = "removeProv";
                link.onclick = function () { removeThisProv(this); };
                link.appendChild(document.createTextNode(" -remove- "));

                var wrapper = document.createElement('div');
                wrapper.appendChild(document.createTextNode(pfirstname + " " + plastname));

                var hidden = document.createElement('input');
                hidden.type = "hidden";
                hidden.name = "flagproviders";
                hidden.value = provider_no;

                wrapper.appendChild(hidden);
                wrapper.appendChild(link);
                document.getElementById('providerList').appendChild(wrapper);
                return wrapper;
            }

            if (document.getElementById("autocompletedemo") && document.getElementById("autocomplete_choices")) {
                initDemographicAutocomplete("#autocompletedemo", "<%=request.getContextPath()%>",
                    function (demographicNo, formattedName, formattedDob, status, item) {
                        choosePatient(demographicNo, formattedName + " (" + formattedDob + ")",
                            item.providerNo || '', item.providerName || '');
                    });
            }
        </script>
    </table>
</div>
<script type="text/javascript">
    showPageImg('<carlos:encode value='<%= queueIdStr %>' context="javaScriptBlock"/>', '<carlos:encode value='<%= pdfDir %>' context="javaScriptBlock"/>', '<carlos:encode value='<%= pdfName %>' context="javaScriptBlock"/>', '<carlos:encode value='<%= pdfPageNumber %>' context="javaScriptBlock"/>');
</script>

<script src="<%=request.getContextPath()%>/js/incomingDocumentFiling.js"></script>
</body>
</html>
