<!DOCTYPE html>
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

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.billing,_billing" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_billing&type=_admin.billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%
    if (session.getAttribute("user") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");
    String user_no = (String) session.getAttribute("user");
%>

<%@ page
        import="java.util.*, java.sql.*, io.github.carlos_emr.carlos.providers.data.ProviderData, io.github.carlos_emr.carlos.entities.*" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.data.BillActivityDAO" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.TeleplanSubmissionPage" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ProviderDataDao" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.ViewBillingTeleplanGroupReportController" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.service.BcTeleplanAccessValidator" %>
<%@ page import="io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao" %>
<%@ page import="io.github.carlos_emr.carlos.billing.CA.model.BillActivity" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>


<%@ taglib uri="carlos" prefix="carlos" %>
<%
    GregorianCalendar now = new GregorianCalendar();
    int curYear = now.get(Calendar.YEAR);
    now.add(Calendar.DAY_OF_YEAR, -1);
    pageContext.setAttribute("yesterday", now.getTime());


    String[] yearArray = new String[5];
    // The year the Activity List shows: a Show Archive link's, or the one a Send from that year's list posts back, so
    // the batch and its Send again stay on the page that reports the Send. Anything but a four-digit year shows this
    // year's list, as no year does.
    String requestedYear = request.getParameter("year");
    String thisyear = requestedYear != null && requestedYear.matches("\\d{4}") ? requestedYear : String.valueOf(curYear);

    pageContext.setAttribute("thisYear", thisyear);


    String yearColor = "";
    yearArray[0] = String.valueOf(curYear);
    yearArray[1] = String.valueOf(curYear - 1);
    yearArray[2] = String.valueOf(curYear - 2);
    yearArray[3] = String.valueOf(curYear - 3);
    yearArray[4] = String.valueOf(curYear - 4);
    pageContext.setAttribute("yearArray", yearArray);

    if (thisyear.compareTo(yearArray[0]) == 0) yearColor = "#B1D3EF";
    if (thisyear.compareTo(yearArray[1]) == 0) yearColor = "#BBBBBB";
    if (thisyear.compareTo(yearArray[2]) == 0) yearColor = "#CCCCCC";
    if (thisyear.compareTo(yearArray[3]) == 0) yearColor = "#DDDDDD";
    if (thisyear.compareTo(yearArray[4]) == 0) yearColor = "#EEEEEE";

    BillActivityDAO billActDAO = new BillActivityDAO();
    List billList = billActDAO.getBillactivityByYear(Integer.parseInt(thisyear));

    // TeleplanSubmissionPage.publishScopes says what this caller may be offered; with no
    // attribute the page offers nothing. A site- or team-restricted caller is offered only what
    // the generator, DownloadBilling and Send accept from it.
    BcTeleplanAccessValidator.Scope noScope =
            new BcTeleplanAccessValidator.Scope(false, java.util.Set.of(), java.util.Set.of());
    BcTeleplanAccessValidator.Scope readScope = (BcTeleplanAccessValidator.Scope)
            request.getAttribute(ViewBillingTeleplanGroupReportController.SCOPE_ATTRIBUTE);
    if (readScope == null) {
        readScope = noScope;
    }
    BcTeleplanAccessValidator.Scope generateScope = (BcTeleplanAccessValidator.Scope)
            request.getAttribute(ViewBillingTeleplanGroupReportController.GENERATE_SCOPE_ATTRIBUTE);
    if (generateScope == null) {
        generateScope = noScope;
    }
    boolean canGenerateAll = Boolean.TRUE.equals(
            request.getAttribute(ViewBillingTeleplanGroupReportController.CAN_GENERATE_ALL_ATTRIBUTE));

    // List a batch only when the caller may download one of its files, link only those files,
    // and offer Send only for a claim file whose every practitioner the caller may generate for.
    BillActivityDao billActivityDao = SpringUtils.getBean(BillActivityDao.class);
    Map<String, List<BillActivity>> currentByFilename = new HashMap<String, List<BillActivity>>();
    java.util.function.Function<String, List<BillActivity>> currentBatches =
            name -> currentByFilename.computeIfAbsent(name, billActivityDao::findCurrentByFilename);
    List<Billactivity> listedBatches = new ArrayList<Billactivity>();
    Set<String> downloadableMsp = new HashSet<String>();
    Set<String> downloadableHtml = new HashSet<String>();
    Set<String> sendableMsp = new HashSet<String>();
    for (Object row : billList) {
        Billactivity batch = (Billactivity) row;
        String mspFile = batch.getOhipfilename();
        String htmlFile = batch.getHtmlfilename();
        boolean mspPermitted = BcTeleplanAccessValidator.permitsListedDownload(
                mspFile, BcTeleplanAccessValidator.ReportType.MSP, currentBatches, readScope);
        boolean htmlPermitted = BcTeleplanAccessValidator.permitsListedDownload(
                htmlFile, BcTeleplanAccessValidator.ReportType.HTML, currentBatches, readScope);
        if (!mspPermitted && !htmlPermitted) {
            continue;
        }
        listedBatches.add(batch);
        if (mspPermitted) {
            downloadableMsp.add(mspFile);
        }
        if (htmlPermitted) {
            downloadableHtml.add(htmlFile);
        }
        if (generateScope.unrestricted() || BcTeleplanAccessValidator.permitsListedDownload(
                mspFile, BcTeleplanAccessValidator.ReportType.MSP, currentBatches, generateScope)) {
            sendableMsp.add(mspFile);
        }
    }
    pageContext.setAttribute("billActivityList", listedBatches);
    pageContext.setAttribute("downloadableMsp", downloadableMsp);
    pageContext.setAttribute("downloadableHtml", downloadableHtml);
    pageContext.setAttribute("sendableMsp", sendableMsp);

    // An upload whose outcome CARLOS could not confirm is shown beside its batch, with Send again for that upload
    // only (issue #7011). TeleplanBatchSendService refuses any other Send of the batch until it is sent, so a window
    // that never showed this warning cannot upload the claims a second time. An upload that may still be on its way
    // is shown as under way, with no Send at all: Send again is offered only once it has ended.
    Map<Integer, String> unconfirmedAttempt = new HashMap<Integer, String>();
    Map<Integer, String> uploadUnderWay = new HashMap<Integer, String>();
    Map<Integer, String> unconfirmedAt = new HashMap<Integer, String>();
    java.time.format.DateTimeFormatter unconfirmedTime = java.time.format.DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm").withZone(java.time.ZoneId.systemDefault());
    for (Map.Entry<Integer, TeleplanBatchSendService.UnconfirmedSend> unconfirmed
            : SpringUtils.getBean(TeleplanBatchSendService.class).unconfirmedSends().entrySet()) {
        String started = unconfirmedTime.format(unconfirmed.getValue().at());
        if (unconfirmed.getValue().ended()) {
            unconfirmedAttempt.put(unconfirmed.getKey(), String.valueOf(unconfirmed.getValue().attempt()));
        } else {
            uploadUnderWay.put(unconfirmed.getKey(), started);
        }
        unconfirmedAt.put(unconfirmed.getKey(), started);
    }
    pageContext.setAttribute("unconfirmedAttempt", unconfirmedAttempt);
    pageContext.setAttribute("uploadUnderWay", uploadUnderWay);
    pageContext.setAttribute("unconfirmedAt", unconfirmedAt);

%>
<html>
<head>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/carlosCsrfForm.js"></script>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Billing Report</title>
    <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
    <link href="<%=request.getContextPath() %>/css/fontawesome-all.min.css" rel="stylesheet">
    <style>
        /* Send and Send again are buttons (they post, they go nowhere) that read as the links OSCAR 19 showed. */
        .teleplan-send-button { font: inherit; vertical-align: baseline; }
    </style>
    <script language="JavaScript">
        var checkSubmitFlg = false;

        function checkSubmit() {
            if (checkSubmitFlg == true) {
                return false;
            }
            checkSubmitFlg = true;
            document.forms[0].Submit.disabled = true;
            return true;
        }

        function findObj(n, d) { //v4.0
            var p, i, x;
            if (!d) d = document;
            if ((p = n.indexOf("?")) > 0 && parent.frames.length) {
                d = parent.frames[n.substring(p + 1)].document;
                n = n.substring(0, p);
            }
            if (!(x = d[n]) && d.all) x = d.all[n];
            for (i = 0; !x && i < d.forms.length; i++) x = d.forms[i][n];
            for (i = 0; !x && d.layers && i < d.layers.length; i++) x = findObj(n, d.layers[i].document);
            if (!x && document.getElementById) x = document.getElementById(n);
            return x;
        }

        function showHideLayers() { //v3.0
            var i, p, v, obj, args = showHideLayers.arguments;
            for (i = 0; i < (args.length - 2); i += 3) {
                if ((obj = findObj(args[i])) != null) {
                    v = args[i + 2];
                    if (obj.style) {
                        obj = obj.style;
                        v = (v == 'show') ? 'visible' : (v = 'hide') ? 'hidden' : v;
                    }
                    obj.visibility = v;
                }
            }
        }

        //-->
    </script>
    <script>
        // One click sends one upload (issue #7011). The server refuses a batch already sent, and refuses at once a
        // second Send of a batch another Send is still uploading; this only stops a double click from asking twice
        // and shows that the upload is on its way, which can take a while.
        var teleplanSendStarted = false;

        // Send again (reconciledAttempt set) is offered only beside an upload CARLOS could not confirm; it names that
        // upload, and the user first confirms that MSP did not receive it.
        function sendTeleplanFile(id, link, reconciledAttempt) {
            if (teleplanSendStarted) {
                return;
            }
            var question = link ? link.getAttribute('data-confirm') : null;
            if (question && !window.confirm(question)) {
                return;
            }
            teleplanSendStarted = true;
            if (link) {
                link.setAttribute('data-send-label', link.textContent);
                link.textContent = 'Sending\u2026';
                link.setAttribute('aria-disabled', 'true');
            }
            var form = document.createElement('form');
            form.method = 'post';
            form.action = '<%= request.getContextPath() %>/billing/CA/BC/ManageTeleplan';
            // The list's year, so the page that reports the Send shows the same list, the batch and its Send again on it.
            var fields = {id: id, method: 'sendFile', year: '${carlos:forJavaScript(thisYear)}'};
            if (reconciledAttempt) {
                fields.reconciledAttempt = reconciledAttempt;
            }
            for (var key in fields) {
                var input = document.createElement('input');
                input.type = 'hidden';
                input.name = key;
                input.value = fields[key];
                form.appendChild(input);
            }
            document.body.appendChild(form);
            // carlosSubmitForm attaches the CSRF token, which CSRFGuard cannot inject
            // into a runtime-built form in time (#4130). If no token can be had nothing was sent, so Send works again.
            carlosSubmitForm(form).catch(resetTeleplanSend);
        }

        function resetTeleplanSend() {
            teleplanSendStarted = false;
            var links = document.querySelectorAll('[data-send-label]');
            for (var i = 0; i < links.length; i++) {
                links[i].textContent = links[i].getAttribute('data-send-label');
                links[i].removeAttribute('data-send-label');
                links[i].removeAttribute('aria-disabled');
            }
        }

        // Back from the result page can show this page from the browser's cache with the click still recorded. A
        // reload could post a Send again, so the link is restored instead; the server refuses a batch already sent.
        window.addEventListener('pageshow', function (event) {
            if (event.persisted) {
                resetTeleplanSend();
            }
        });
    </script>
</head>

<body>
<h3><fmt:message key="admin.admin.genTeleplanFile2"/></h3>

<div class="container-fluid card card-body bg-body-tertiary">
    <div id="Layer2"
         style="position: absolute; left: 76px; top: 190px; width: 129px; height: 123px; z-index: 2; border: 1px none #000000; visibility: hidden;">
        <table width="100%" border="0" cellspacing="0" cellpadding="0" style="background-color:white">
            <tr bgcolor="#DDDDEE">
                <td align='CENTER'>Last5 Years</td>
            </tr>
            <%-- Each year reopens this page's Activity List for that year: a GET without providers only renders it
                 (#4439 D3). They opened the simulation page, which has no Activity List, and each was listed twice. --%>
            <% for (String year : yearArray) { %>
            <tr>
                <td align='CENTER'><a
                        href="<%= request.getContextPath() %>/billing/CA/BC/GenerateTeleplanFile?year=<carlos:encode value='<%= year %>' context="uriComponent"/>">YEAR <carlos:encode value='<%= year %>' context="html"/>
                </a></td>
            </tr>
            <% } %>


        </table>
    </div>


    <h4>Teleplan Report - <carlos:encode value='<%= thisyear %>' context="html"/>
    </h4>
    <c:if test="${!empty error}">${carlos:forHtml(error)}</c:if>
    <c:if test="${requestScope.teleplanMoreInvoices}">
        <div class="alert alert-info" role="status"><fmt:message key="billing.bc.teleplan.moreInvoices"/></div>
    </c:if>

    <% if (generateScope.unrestricted() || !generateScope.allowedOhipNos().isEmpty()) { %>
    <p class="form-text"><fmt:message key="billing.bc.teleplan.batchHint"/></p>
    <form action="${pageContext.request.contextPath}/billing/CA/BC/GenerateTeleplanFile" method="post" onsubmit="return checkSubmit();"
               class="d-flex flex-wrap align-items-center gap-2">

        Select provider
        <select name="providers">
            <% if (canGenerateAll) { %>
            <option value="all">All Providers</option>
            <% } %>
            <%
                for (ProviderData provider : TeleplanSubmissionPage.selectedProviders(SpringUtils.getBean(ProviderDataDao.class), "all")) {
                    // Offer only practitioner numbers the generator accepts for this caller.
                    if (!generateScope.permitsOhipNo(provider.getOhip_no())) {
                        continue;
                    }
            %>
            <option value="<carlos:encode value='<%= provider.getOhip_no() %>' context="htmlAttribute"/>"><carlos:encode value='<%= provider.getLast_name() %>' context="html"/>,<carlos:encode value='<%= provider.getFirst_name() %>' context="html"/>
            </option>
            <%}%>
        </select>
        <input class="btn btn-primary" type="submit" name="Submit" value="Create Report">
    </form>
    <% } %>

    Activity List | <a href="#" onClick="showHideLayers('Layer2','','show');">Show Archive</a>
    <button class="btn float-end" type="button" value="Print" onclick="window.print()"/>
    <i class="fa-solid fa-print"></i> Print</button>


    <table class="table table-striped  table-sm">
        <thead>
        <tr style="background-color:<%=yearColor%>">
            <th width="12%">Provider</th>
            <th width="14%">Group Number</th>
            <th width="20%">Creation Date</th>
            <th width="15%">Claims/Records</th>
            <th>Teleplan</th>
            <th width="15%">MSP Filename</th>
            <th>HTML Filename</th>
        </tr>
        </thead>
        <tbody>
        <c:forEach var="billAct" items="${billActivityList}">
            <c:choose>
                <c:when test="${billAct.updatedatetime > yesterday}">
                    <tr bgcolor="#E6F0F7" align="center">
                </c:when>
                <c:otherwise>
                    <tr bgcolor="<%=yearColor%>" align="center">
                </c:otherwise>
            </c:choose>

            <td>${carlos:forHtml(billAct.providerohipno)}&nbsp;</td>
            <td>${carlos:forHtml(billAct.groupno)}&nbsp;</td>
            <td>${carlos:forHtml(billAct.updatedatetime)}&nbsp;</td>
            <td>${carlos:forHtml(billAct.claimrecord)}&nbsp;</td>
            <td><c:choose>
                <c:when test="${billAct.status == 'A' && sendableMsp.contains(billAct.ohipfilename)
                        && not empty unconfirmedAttempt[billAct.id]}">
                    <fmt:message key="billing.bc.manageTeleplan.sendAgainConfirm" var="sendAgainConfirm"/>
                    <span class="text-danger teleplan-unconfirmed"><fmt:message
                            key="billing.bc.manageTeleplan.unconfirmedUpload"/>
                        (<carlos:encode value="${unconfirmedAt[billAct.id]}"/>)</span><br>
                    <button type="button" class="teleplan-send-again btn btn-link p-0 teleplan-send-button"
                       data-confirm="<carlos:encode value='${sendAgainConfirm}' context='htmlAttribute'/>"
                       onclick="sendTeleplanFile('${billAct.id}', this, '<carlos:encode value='${unconfirmedAttempt[billAct.id]}' context='javaScriptAttribute'/>');">
                        <fmt:message key="billing.bc.manageTeleplan.sendAgain"/>
                    </button>
                </c:when>
                <c:when test="${billAct.status == 'A' && sendableMsp.contains(billAct.ohipfilename)
                        && not empty uploadUnderWay[billAct.id]}">
                    <span class="teleplan-in-progress"><fmt:message
                            key="billing.bc.manageTeleplan.uploadInProgress"/>
                        (<carlos:encode value="${uploadUnderWay[billAct.id]}"/>)</span>
                </c:when>
                <c:when test="${billAct.status == 'A' && sendableMsp.contains(billAct.ohipfilename)}">
                    <button type="button" class="btn btn-link p-0 teleplan-send-button"
                            onclick="sendTeleplanFile('${billAct.id}', this);">
                        Send
                    </button>
                </c:when>
                <c:when test="${billAct.status == 'A'}">
                    <span title="Claim file outside your billing scope">&mdash;</span>
                </c:when>
                <c:otherwise>
                    Sent
                </c:otherwise>
            </c:choose></td>

            <%-- DownloadBilling serves only a file a batch in billactivity names, from HOME_DIR (#4439 D5),
                 and only within the caller's billing scope. --%>
            <td><c:choose>
                <c:when test="${downloadableMsp.contains(billAct.ohipfilename)}">
                    <a href="<%= request.getContextPath() %>/billing/CA/BC/DownloadBilling?filename=${carlos:forUriComponent(billAct.ohipfilename)}&amp;type=msp">
                        ${carlos:forHtml(billAct.ohipfilename)}
                    </a>
                </c:when>
                <c:otherwise><span title="Shared claim file outside your billing scope">&mdash;</span></c:otherwise>
            </c:choose></td>
            <td><c:choose>
                <c:when test="${downloadableHtml.contains(billAct.htmlfilename)}">
                    <a href="<%= request.getContextPath() %>/billing/CA/BC/DownloadBilling?filename=${carlos:forUriComponent(billAct.htmlfilename)}&amp;type=html">
                        ${carlos:forHtml(billAct.htmlfilename)}
                    </a>
                </c:when>
                <c:otherwise><span title="Report outside your billing scope">&mdash;</span></c:otherwise>
            </c:choose></td>
            </tr>
        </c:forEach>
        </tbody>
    </table>
</div>
</body>
</html>
