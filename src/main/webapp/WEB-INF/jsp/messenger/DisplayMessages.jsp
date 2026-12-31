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
    DisplayMessages.jsp - Main message inbox/outbox display interface for the CARLOS EMR messaging system

    Purpose:
    This JSP page displays the list of messages for healthcare providers, supporting
    different views including inbox, sent messages, deleted messages, and demographic-specific
    messages. It provides sorting, pagination, and message management capabilities.

    Key Features:
    - Multiple message box types (inbox, sent, deleted, demographic)
    - Column sorting with ascending/descending toggle
    - Pagination support for large message lists (25 messages per page)
    - Patient demographic filtering
    - Security validation for read permissions
    - Message status indicators (new, read, unread) with bold styling for unread
    - Quick actions (archive, unarchive, mark read, mark unread)
    - Select-all checkbox with single-element handling for bulk operations

    Request Parameters:
    - boxType: Type of message box to display (0=inbox, 1=sent, 2=deleted, 3=demographic)
    - demographic_no: Filter messages for specific patient
    - orderby: Request-scoped sort column and direction, preserved in mailbox navigation links
    - searchString: Request-scoped message search, preserved with sorting and pagination
    - page: Current page number for pagination

    Session Requirements:
    - msgSessionBean: Must be valid for page access (redirects to index.jsp if null)
    - userrole: User's role for security validation

    Frontend Dependencies:
    - Bootstrap 5.3.3 (responsive layout, navigation tabs, table styling)
    - Font Awesome 6 (action icons: trash, folder, undo, search, caret)

    Form Routing:
    - The search goes to DisplayMessages.
    - Each button of the list has an address of its own (MessageListController): ArchiveMessages, MarkMessagesRead and
      MarkMessagesUnread in the inbox, ReDisplayMessages in the archive. All of them lead back to this page.

    @since 2002-11-08
--%>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicData" %>
<%@ page import="io.github.carlos_emr.carlos.messenger.pageUtil.MsgSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.messenger.data.MsgDisplayMessage" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>

<%@ page import="java.util.ResourceBundle, io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
 
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    // Build security role string from session attributes
    String userrole = (String) session.getAttribute("userrole");
    String user = (String) session.getAttribute("user");
    String roleName$ = (userrole != null ? userrole : "") + "," + (user != null ? user : "");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_msg" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_msg");%>
</security:oscarSec>
<%
    // Exit if user is not authorized
    if (!authed) {
        return;
    }
%>
<%@ include file="messengerScheduleNav.jspf" %>

<%
    // Determine which message box to display based on boxType parameter
    // 0 = Inbox (default), 1 = Sent, 2 = Deleted, 3 = Demographic-specific
    int pageType = 0;
    String boxType = request.getParameter("boxType");
    if (boxType == null || boxType.equals("")) {
        pageType = 0;  // Default to inbox
    } else if (boxType.equals("1")) {
        pageType = 1;  // Sent messages
    } else if (boxType.equals("2")) {
        pageType = 2;  // Deleted messages
    } else if (boxType.equals("3")) {
        pageType = 3;  // Demographic-specific messages
    } else {
        pageType = 0;  // Default to inbox for invalid values
    }
    String boxTypeQuerySuffix = pageType > 0 ? "&boxType=" + pageType : "";

    // Handle demographic filtering if specified
    String demographic_no = request.getParameter("demographic_no");
    String demographic_name = "";
    String demographicQuerySuffix = pageType == 3 && demographic_no != null && !demographic_no.trim().isEmpty()
            ? "&demographic_no=" + SafeEncode.forUriComponent(demographic_no)
            : "";
    if (demographic_no != null) {
        // Retrieve patient name for display
        DemographicData demographic_data = new DemographicData();
        Demographic demographic = demographic_data.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), demographic_no);
        if (demographic != null) {
            demographic_name = demographic.getLastName() + ", " + demographic.getFirstName();
        }
    }


    pageContext.setAttribute("pageType", "" + pageType);

    String orderby = request.getParameter("orderby");
    if (orderby == null || !orderby.matches("!?(status|from|subject|date|sentto|linked)")) {
        orderby = "!date";
    }


    int pageNum = 1;
    String pageParam = request.getParameter("page");
    if (pageParam != null) {
        try { pageNum = Integer.parseInt(pageParam); } catch (NumberFormatException e) { pageNum = 1; }
    }
%>

<c:if test="${empty msgSessionBean}">
    <c:redirect url="/index"/>
</c:if>
<c:if test="${not empty msgSessionBean}">
    <c:if test="${msgSessionBean.valid == 'false'}">
        <c:redirect url="/index"/>
    </c:if>
</c:if>
<%
    MsgSessionBean bean = (MsgSessionBean) session.getAttribute("msgSessionBean");
    if (bean == null) {
        response.sendRedirect(request.getContextPath() + "/messenger/DisplayMessages");
        return;
    }
%>
<jsp:useBean id="DisplayMessagesBeanId" scope="request" class="io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayMessagesBean"/>
<%-- Compose attachments are kept per compose window (MsgAttachmentStaging), so opening the inbox
     no longer discards what an open compose window has attached (issue #4673). --%>
<% DisplayMessagesBeanId.setProviderNo(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo());
    if (request.getParameter("btnClearSearch") != null) DisplayMessagesBeanId.clearFilter();
    else if (request.getParameter("searchString") != null) DisplayMessagesBeanId.setFilter(request.getParameter("searchString"));
    String inboxFilterSuffix = "&amp;searchString=" + SafeEncode.forUriComponent(DisplayMessagesBeanId.getFilter());
%>

<!DOCTYPE html>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

        <title>
            <fmt:message key="messenger.DisplayMessages.title"/>
        </title>

        <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <%-- global.css overrides Bootstrap's default blue (#0d6efd) with CARLOS
             primary (#337ab7). Required because messenger pages don't use global-head.jspf. --%>
        <link rel="stylesheet" href="<%=request.getContextPath() %>/share/css/global.css">
        <link rel="stylesheet" href="<%=request.getContextPath() %>/css/fontawesome-all.min.css">
        <% if (showScheduleNav) { %>
            <link rel="stylesheet" href="<%=request.getContextPath() %>/css/topnav.css">
        <% } %>

        <style>
        tr.newMessage td {
             font-weight: bold;
        }

        .TopStatusBar{
        width:100% !important;
        }

        tr.integratedMessage td {
	        background-color: #FFCCCC;
	        color: black;
        }

        span.recipientList:hover{
	        position: relative;
            text-overflow:clip;
            width:auto;
            white-space: normal;
        }
        </style>

        <script type="text/javascript" src="<%= request.getContextPath() %>/messenger/messenger-common.js"></script>

        <script>
            function uload() {
                if (opener && opener.callRefreshTabAlerts) {
                    opener.callRefreshTabAlerts("oscar_new_msg");
                    setTimeout(function() { window.close(); }, 100);
                    return false;
                }
                return true;
            }

            // Toggles all message checkboxes in the form; handles both single-element and NodeList cases
            function checkAll(formId) {
                var f = document.getElementById(formId);
                var val = f.checkA.checked;
                var boxes = f.messageNo;
                if (!boxes) return;
                if (typeof boxes.length === 'undefined') {
                    // Single checkbox (single message in list)
                    boxes.checked = val;
                } else {
                    for (var i = 0; i < boxes.length; i++) {
                        boxes[i].checked = val;
                    }
                }
            }

            // Truncate long recipient lists to 30 chars with ellipsis; full text shown on hover via title attribute
            document.addEventListener("DOMContentLoaded", function () {
                const lengthText = 30;
                const recipientLists = document.querySelectorAll('.recipientList');

                recipientLists.forEach(function (element) {
                    // Use textContent instead of text()
                    let text = element.textContent.trim();

                    if (text.length > lengthText) {
                        // Trim to length, remove partial words
                        let shortText = text.substring(0, lengthText).split(" ").slice(0, -1).join(" ") + "...";
                        element.textContent = shortText;
                    }

                    // Set title attribute
                    element.setAttribute("title", text);
                });

                // Show bulk action controls only when one or more message checkboxes are selected.
                // Skip control groups that have no actionable buttons (e.g. demographic view, pageType == 3)
                // so an empty strip never appears.
                const controlGroups = Array.from(document.querySelectorAll('.action-controls'))
                        .filter(function (el) { return el.querySelector('button'); });
                if (controlGroups.length > 0) {
                    const selectAll = document.getElementById('checkA');
                    function updateControlsVisibility() {
                        // Count only per-message checkboxes, not the select-all toggle,
                        // so controls stay hidden when the list is empty or all rows are unchecked.
                        const anyChecked = document.querySelectorAll('input[name="messageNo"]:checked').length > 0;
                        const displayStyle = anyChecked ? 'inline-block' : 'none';
                        controlGroups.forEach(function (el) { el.style.display = displayStyle; });
                    }
                    // 'change' is the idiomatic event for checkbox state and also covers keyboard toggling.
                    document.addEventListener('change', function (e) {
                        if (e.target && e.target.classList && e.target.classList.contains('chk')) {
                            updateControlsVisibility();
                        }
                    });
                    // checkAll() programmatically sets .checked without firing 'change', so re-sync
                    // after the inline onclick handler has propagated the state to per-message checkboxes.
                    if (selectAll) {
                        selectAll.addEventListener('click', function () {
                            updateControlsVisibility();
                        });
                    }
                    updateControlsVisibility();
                }
            });

        </script>
        <script src="<%=request.getContextPath() %>/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
    </head>

    <body class="BodyStyle" onload="window.focus()" onpagehide="if (!event.persisted) uload()">
    <% if (showScheduleNav) { %>
        <jsp:include page="/WEB-INF/jsp/provider/mainMenu.jsp"/>
    <% } %>
<%-- Page header: uses page-header-bar pattern (matching search.jsp and reportindex.jsp)
     with page-header-bar--flex to place the title and search form side-by-side. The
     search form is capped at 450px via page-header-search-form to avoid dominating
     the header on wide viewports. --%>
<div class="page-header-bar page-header-bar--flex">
    <h4 class="page-header-title">
        <i class="fa-regular fa-envelope page-header-icon" title="<fmt:message key="messenger.DisplayMessages.msgMessenger"/>"></i>
        &nbsp;<% switch(pageType){
            case 0: %>
                <fmt:message key="messenger.DisplayMessages.msgInbox"/>
        <%      break;
            case 1: %>
                <fmt:message key="messenger.DisplayMessages.msgSentTitle"/>
        <%      break;
            case 2: %>
                <fmt:message key="messenger.DisplayMessages.msgArchived"/>
        <%      break;
            case 3: %>
                Messages related to <carlos:encode value='<%= demographic_name %>' context="html"/>
        <%      break;
        }%>
    </h4>
    <form action="${pageContext.request.contextPath}/messenger/DisplayMessages" method="post" class="page-header-search-form">
        <input name="boxType" type="hidden" value="<%=pageType%>">
        <input name="orderby" type="hidden" value="<%=SafeEncode.forHtmlAttribute(orderby)%>">
        <% if (pageType == 3) { %>
            <input name="demographic_no" type="hidden" value="<%=SafeEncode.forHtmlAttribute(demographic_no)%>">
        <% } %>
        <% if (showScheduleNav) { %>
            <%-- Preserve schedule shell state after search submits; otherwise the top bar disappears on the next render. --%>
            <input name="scheduleNav" type="hidden" value="1">
        <% } %>
        <div class="input-group input-group-sm">
            <input name="searchString" type="text" class="form-control" placeholder="<fmt:message key="messenger.DisplayMessages.btnSearch"/>"
                   value="<carlos:encode value='<%= DisplayMessagesBeanId.getFilter() %>' context="htmlAttribute"/>">
            <button name="btnSearch" type="submit" class="btn btn-primary" title="<fmt:message key="messenger.DisplayMessages.btnSearch"/>">
                <i class="fa-solid fa-magnifying-glass"></i>
            </button>
            <button name="btnClearSearch" type="submit" class="btn btn-outline-secondary" title="<fmt:message key="messenger.DisplayMessages.btnClearSearch"/>">
                <i class="fa-solid fa-xmark"></i>
            </button>
        </div>
    </form>
</div>

                    <%
                        // Each button of the list has its own address and keeps the mailbox, the order and the filter.
                        String listAddress = request.getContextPath() + "/messenger/";
                        String listQuery = "?boxType=" + pageType + "&orderby=" + SafeEncode.forUriComponent(orderby)
                                + "&searchString=" + SafeEncode.forUriComponent(DisplayMessagesBeanId.getFilter());
                    %>

                    <form action="<carlos:encode value='<%= listAddress + "DisplayMessages" + listQuery %>' context="htmlAttribute"/>" method="post" id="msgList">
                    <% if (pageType == 3) { %>
                        <input name="demographic_no" type="hidden" value="<%=SafeEncode.forHtmlAttribute(demographic_no)%>">
                    <% } %>
                    <% if (showScheduleNav) { %>
                        <%-- Bulk mailbox actions post back to the list, so carry scheduleNav as form state. --%>
                        <input name="scheduleNav" type="hidden" value="1">
                    <% } %>

                    <c:if test="${not empty updateFailureCount}">
                        <div class="alert alert-warning alert-dismissible fade show" role="alert">
                            <fmt:message key="messenger.DisplayMessages.updatePartialFailure"/>
                            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                        </div>
                    </c:if>

       <table  class="MainTable" id="scrollNumber1" style="width: 100%;">
        <tr>
            <td class="MainTableRightColumn" >
                <table style="width: 100%;">

                    <tr>
                        <td>
                            <ul class="nav nav-tabs">
                                <li class="nav-item">
                                         <a class="nav-link" href="${pageContext.request.contextPath}/messenger/ViewCreateMessage<%=scheduleNavFirstQuerySuffix%>">
                                     <fmt:message key="messenger.DisplayMessages.btnCompose"/></a>
                                    </li>
                                    <li class="nav-item">
                                        <a class="nav-link <% if (pageType == 0) { %>active<% } %>"
                                          href="${pageContext.request.contextPath}/messenger/DisplayMessages?boxType=0<%=scheduleNavQuerySuffix%><%=inboxFilterSuffix%>&amp;orderby=<%=SafeEncode.forUriComponent(orderby)%>">
                                         <fmt:message key="messenger.DisplayMessages.btnRefresh"/></a>
                                    </li>
                                    <li class="nav-item">
                                        <a class="nav-link <% if (pageType == 1) { %>active<% } %>"
                                          href="${pageContext.request.contextPath}/messenger/DisplayMessages?boxType=1<%=scheduleNavQuerySuffix%><%=inboxFilterSuffix%>&amp;orderby=<%=SafeEncode.forUriComponent(orderby)%>">
                                         <fmt:message key="messenger.DisplayMessages.btnSent"/></a><!-- sentMessage link-->

                                    </li>
                                    <li class="nav-item">
                                        <a class="nav-link <% if (pageType == 2) { %>active<% } %>"
                                          href="${pageContext.request.contextPath}/messenger/DisplayMessages?boxType=2<%=scheduleNavQuerySuffix%><%=inboxFilterSuffix%>&amp;orderby=<%=SafeEncode.forUriComponent(orderby)%>">
                                         <fmt:message key="messenger.DisplayMessages.btnDeletedMessage"/></a><!--deletedMessage link-->

                                    </li>
                                    <% if (showMessengerExitButton) { %>
                                        <li class="nav-item">
                                            <a class="nav-link" href="javascript:BackToCarlos()"><fmt:message key="messenger.DisplayMessages.btnExit"/></a>
                                        </li>
                                    <% } %>
                                    </ul>
                        </td>
                    </tr>



                    <%
                           java.util.Vector theMessages2 = new java.util.Vector() ;
                        switch(pageType){
                            case 0:
                                theMessages2 = DisplayMessagesBeanId.estInbox(orderby,pageNum);
                            break;
                            case 1:
                                theMessages2 = DisplayMessagesBeanId.estSentItemsInbox(orderby,pageNum);
                            break;
                            case 2:
                                theMessages2 = DisplayMessagesBeanId.estDeletedInbox(orderby,pageNum);
                            break;
                            case 3:
                                theMessages2 = DisplayMessagesBeanId.estDemographicInbox(orderby,demographic_no);
                            break;
                        }   //messageid
%>
                    <tr>
                        <td style="padding: 10px;" ><span class="action-controls" style="display: none;">
                            <%if (pageType == 0){%>
                                    <button formaction="<carlos:encode value='<%= listAddress + "ArchiveMessages" + listQuery %>' context="htmlAttribute"/>" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.formArchive"/>"><i class="fa-solid fa-box-archive"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.formArchive"/></button>
                                    <button formaction="<carlos:encode value='<%= listAddress + "MarkMessagesRead" + listQuery %>' context="htmlAttribute"/>" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.markRead"/>"><i class="fa-solid fa-envelope-open-text"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.markRead"/></button>
                                    <button formaction="<carlos:encode value='<%= listAddress + "MarkMessagesUnread" + listQuery %>' context="htmlAttribute"/>" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.markUnRead"/>"><i class="fa-solid fa-envelope"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.markUnRead"/></button>
                            <%}else if (pageType == 2){%>
                                    <button formaction="<carlos:encode value='<%= listAddress + "ReDisplayMessages" + listQuery %>' context="htmlAttribute"/>" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.formUnarchive"/>"><i class="fa-solid fa-box-open"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.formUnarchive"/></button>
                            <%}%>
                            &nbsp;</span>
                        <span class="float-end">
		                    <%
		                    int recordsToDisplay = 25;
		                    ResourceBundle msgBundle = LocaleUtils.getBundle(request.getLocale());

		                    String previous = "";
		                    String next = "";
		                    // Keep pagination inside the schedule shell by appending the same request flag used to render the top bar.
		                    String path = request.getContextPath()+"/messenger/DisplayMessages?boxType=" + pageType + scheduleNavQuerySuffix + inboxFilterSuffix + "&amp;orderby=" + SafeEncode.forUriComponent(orderby) + "&amp;page=";
		                    if (pageType != 3){

		                    int totalMsgs = DisplayMessagesBeanId.getTotalMessages(pageType);

		                    int totalPages = totalMsgs / recordsToDisplay + (totalMsgs % recordsToDisplay == 0 ? 0 : 1);

		                    String prevLabel;
		                    String nextLabel;
		                    try {
		                        prevLabel = SafeEncode.forHtml(msgBundle.getString("messenger.DisplayMessages.btnPrevious"));
		                    } catch (java.util.MissingResourceException e) {
		                        MiscUtils.getLogger().debug("Missing resource key: messenger.DisplayMessages.btnPrevious");
		                        prevLabel = "&laquo; Previous";
		                    }
		                    try {
		                        nextLabel = SafeEncode.forHtml(msgBundle.getString("messenger.DisplayMessages.btnNext"));
		                    } catch (java.util.MissingResourceException e) {
		                        MiscUtils.getLogger().debug("Missing resource key: messenger.DisplayMessages.btnNext");
		                        nextLabel = "Next &raquo;";
		                    }

		                    if(pageNum>1){
		                    	previous = "<a href='" + path + (pageNum-1) + "' title='previous page'>" + prevLabel + "</a> ";
		                    	out.print(previous);
							}

		                    if(pageNum<totalPages){
		                    	next = "<a href='" + path + (pageNum+1) + "' title='next page'>" + nextLabel + "</a>";
		                    	out.print(next);
		                    }
		                    }%></span>
                        </td>
                   </tr>
                    <tr>
                        <td>
                            <table class="table table-sm table-striped table-hover">
                                <thead><tr>
                                    <th style="text-align: left;">
                                    <%if( pageType!=1 ) {%>
                                       <input type="checkbox" name="checkA" onclick="checkAll('msgList'); " id="checkA" style="margin-bottom: 10px;" title="<fmt:message key="messenger.DisplayMessages.msgAllMessage"/>">
                                    <%} %>
                                    </th>
                                    <th style="text-align: left; width:120px;">
                                        <a class="nav-link" href="${pageContext.request.contextPath}/messenger/DisplayMessages?orderby=<%= "status".equals(orderby) ? "!status" : "status" %><%=boxTypeQuerySuffix%><%=demographicQuerySuffix%><%=scheduleNavQuerySuffix%><%=inboxFilterSuffix%>"
                                                   >
                                            <fmt:message key="messenger.DisplayMessages.msgStatus"/>
                                            <i class="fa-solid fa-caret-down"></i>
                                        </a>
                                    </th>
                                    <th style="text-align: left;">
                                      <%if( pageType == 1 ) {%>
                                                 <a class="nav-link" href="${pageContext.request.contextPath}/messenger/DisplayMessages?orderby=<%= "sentto".equals(orderby) ? "!sentto" : "sentto" %><%=boxTypeQuerySuffix%><%=demographicQuerySuffix%><%=scheduleNavQuerySuffix%><%=inboxFilterSuffix%>"
                                                    >
                                                    <fmt:message key="messenger.DisplayMessages.msgTo"/>
                                                    <i class="fa-solid fa-caret-down"></i>
                                                </a>
                                       <%} else {%>
                                                <a class="nav-link" href="${pageContext.request.contextPath}/messenger/DisplayMessages?orderby=<%= "from".equals(orderby) ? "!from" : "from" %><%=boxTypeQuerySuffix%><%=demographicQuerySuffix%><%=scheduleNavQuerySuffix%><%=inboxFilterSuffix%>"
                                                   >
                                                    <fmt:message key="messenger.DisplayMessages.msgFrom"/>
                                                    <i class="fa-solid fa-caret-down"></i>
                                                </a>
                                       <% } %>
                                    </th>
                                    <th style="text-align: left;">
                                            <a class="nav-link" href="${pageContext.request.contextPath}/messenger/DisplayMessages?orderby=<%= "subject".equals(orderby) ? "!subject" : "subject" %><%=boxTypeQuerySuffix%><%=demographicQuerySuffix%><%=scheduleNavQuerySuffix%><%=inboxFilterSuffix%>"
                                                   >
                                                <fmt:message key="messenger.DisplayMessages.msgSubject"/>
                                                <i class="fa-solid fa-caret-down"></i>
                                            </a>
                                    </th>
                                    <th style="text-align: left;">
                                            <a class="nav-link" href="${pageContext.request.contextPath}/messenger/DisplayMessages?orderby=<%= "date".equals(orderby) ? "!date" : "date" %><%=boxTypeQuerySuffix%><%=demographicQuerySuffix%><%=scheduleNavQuerySuffix%><%=inboxFilterSuffix%>"
                                                   >
                                                <fmt:message key="messenger.DisplayMessages.msgDate"/>
                                                <i class="fa-solid fa-caret-down"></i>
                                            </a>
                                    </th>
                                    <th style="text-align: left;" >
                                            <a class="nav-link" href="${pageContext.request.contextPath}/messenger/DisplayMessages?orderby=<%= "linked".equals(orderby) ? "!linked" : "linked" %><%=boxTypeQuerySuffix%><%=demographicQuerySuffix%><%=scheduleNavQuerySuffix%><%=inboxFilterSuffix%>"
                                                   >
                                                <fmt:message key="messenger.DisplayMessages.msgLinked"/>
                                                <i class="fa-solid fa-caret-down"></i>
                                            </a>
                                    </th>
                                </tr>
                        </thead>
                        <tbody>
                                <%
                                    // Render each message row; build i18n key from status (e.g., "new" → "msgStatusNew")
                                    for (int i = 0; i < theMessages2.size(); i++) {
                                        MsgDisplayMessage dm;
                                        dm = (MsgDisplayMessage) theMessages2.get(i);
                                        // Guard against null/empty status from data corruption or unarchive edge cases.
                                        // Default to "new" so messages with missing status appear as unread (bold),
                                        // prompting the user to review them rather than silently appearing as read.
                                        String statusStr = dm.getStatus();
                                        if (statusStr == null || statusStr.trim().isEmpty()) {
                                            MiscUtils.getLogger().debug("Message " + dm.getMessageId() + " has null/empty status; defaulting to 'new'");
                                            statusStr = "new";
                                        }
                                        // Build resource bundle key: e.g., "messenger.DisplayMessages.msgStatusNew"
                                        String key = "messenger.DisplayMessages.msgStatus" + statusStr.substring(0, 1).toUpperCase() + statusStr.substring(1);
                                %>

                                <%-- Apply bold styling (newMessage class) for unread messages, and integratedMessage for type 3 --%>
                                <%
                                String rowClass = "";
                                String cellStyle = "";
                                if ("messenger.DisplayMessages.msgStatusNew".equals(key) || "messenger.DisplayMessages.msgStatusUnread".equals(key)) {
                                    cellStyle = "font-weight: bold;";
                                }
                                if (dm.getType() == 3) {
                                    rowClass = "integratedMessage";
                                }
                                %>
                                <tr class="<%=rowClass%>">
                                    <td style="width:25px;">
                                    <%if (pageType != 1){%>
                                       <input type="checkbox" class="chk" name="messageNo" value="<carlos:encode value='<%= dm.getMessageId() %>' context="htmlAttribute"/>">
                                     <% } %>

                                    </td>
                                    <td style="<%=cellStyle%>">
                                     <fmt:message key="<%= key %>"/>
                                    </td>
                                    <td>

                                        <%
                                            if( pageType == 1 ) {
%>
<span class="recipientList">
<%
                                                out.print(SafeEncode.forHtml(dm.getSentto()));
%>
</span>
<%
                                            }
                                            else
                                            {
                                                out.print(SafeEncode.forHtml(dm.getSentby()));
                                            }
                                        %>

                                    </td>
                                    <td>
                                    <a href="<%=request.getContextPath()%>/messenger/ViewMessage?messageID=<carlos:encode value='<%= dm.getMessageId() %>' context="uriComponent"/>&boxType=<%=pageType%>&amp;orderby=<%=SafeEncode.forUriComponent(orderby)%><%=scheduleNavQuerySuffix%><%=inboxFilterSuffix%><%=demographicQuerySuffix%><%=pageType == 3 ? "&amp;from=encounter" : ""%>">
                                        <carlos:encode value='<%= dm.getThesubject() %>' context="html"/>
                                    </a>
                                    <%
                                       String atta = dm.getAttach();
                                       String pdfAtta = dm.getPdfAttach();
                                       if ("1".equals(atta) || "1".equals(pdfAtta) ){ %>
                                            &nbsp;<i class="fa-solid fa-paperclip" title="attachment"></i>
                                    <% } %>
                                    </td>
                                    <td title="<carlos:encode value='<%= dm.getThedate() %>' context="htmlAttribute"/>&nbsp;&nbsp;<carlos:encode value='<%= dm.getThetime() %>' context="htmlAttribute"/>">
                                    	<carlos:encode value='<%= dm.getThedate() %>' context="html"/>

                                    </td>
                                    <td>

                                    <%if(dm.getDemographic_no() != null  && !dm.getDemographic_no().equalsIgnoreCase("null")) {%>
                                        <oscar:nameage demographicNo="<%= dm.getDemographic_no() %>"></oscar:nameage>
                                    <%} %>

                                    </td>
                                </tr>
                            <%}%>

                            <tr><td colspan="6">
                            <span class="action-controls" style="display: none;">
                            <%if (pageType == 0){%>
                                    <button formaction="<carlos:encode value='<%= listAddress + "ArchiveMessages" + listQuery %>' context="htmlAttribute"/>" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.formArchive"/>"><i class="fa-solid fa-box-archive"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.formArchive"/></button>
                                    <button formaction="<carlos:encode value='<%= listAddress + "MarkMessagesRead" + listQuery %>' context="htmlAttribute"/>" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.markRead"/>"><i class="fa-solid fa-envelope-open-text"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.markRead"/></button>
                                    <button formaction="<carlos:encode value='<%= listAddress + "MarkMessagesUnread" + listQuery %>' context="htmlAttribute"/>" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.markUnRead"/>"><i class="fa-solid fa-envelope"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.markUnRead"/></button>
                            <%}else if (pageType == 2){%>
                                    <button formaction="<carlos:encode value='<%= listAddress + "ReDisplayMessages" + listQuery %>' context="htmlAttribute"/>" type="submit" class="btn btn-light" title="<fmt:message key="messenger.DisplayMessages.formUnarchive"/>"><i class="fa-solid fa-box-open"></i>&nbsp;<fmt:message key="messenger.DisplayMessages.formUnarchive"/></button>
                            <%}%>
                            &nbsp;</span>
                        <span class="float-end">
                                    <%
                                    if(pageType!=3){
                                    	out.print(previous + next);
                                    }
                                    %>
</span>
                            </td></tr></tbody>
                            </table>
                        </td>
                    </tr></tbody>
                </table>

            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn">
            </td>
        </tr>
    </table>
</form>
</body>
</html>
