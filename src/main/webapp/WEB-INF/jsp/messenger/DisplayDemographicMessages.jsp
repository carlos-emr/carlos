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
  DisplayDemographicMessages.jsp - Displays messages associated with a specific patient
  
  This JSP page shows all messages linked to a particular patient demographic record.
  It provides a filtered view of the messaging system focused on patient-related
  communications, useful for reviewing clinical correspondence and care coordination.
  
  Main features:
  - Lists all messages associated with a demographic ID
  - Sortable columns (date, subject, sender, status)
  - Pagination support for large message lists
  - Integration with patient encounter workflow
  - Quick access to message details and actions
  
  Security:
  - Requires "_msg" object with read ("r") permissions
  - Session validation through msgSessionBean
  
  Request parameters:
  - demographic_no: Patient ID to filter messages
  - orderby: Validated sort column and direction; defaults to !date
  - moreMessages: Pagination flag
  
  Session attributes:
  - msgSessionBean: Message display session state
  
  Display settings:
  - Initial display: 20 messages
  - Expandable to show all messages
  
  @since 2002-11-08
--%>

<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>


<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicData" %>
<%@ page import="io.github.carlos_emr.carlos.messenger.pageUtil.MsgSessionBean" %>
<%@ page import="io.github.carlos_emr.carlos.messenger.data.MsgDisplayMessage" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:message key="messenger.ViewMessage.msgAttachments" var="attachmentLabel"/>
<%
    // Build role string for security check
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

<%
    // Handle sorting logic - toggle between ascending and descending
    // Prefix with "!" indicates descending order
    String orderby = request.getParameter("orderby");
    if (orderby == null || !orderby.matches("!?(status|from|subject|date|sentto|linked)")) {
        orderby = "!date";
    }


    // Handle pagination - show more messages beyond initial display
    String moreMessages = "false";
    if (request.getParameter("moreMessages") != null) {
        moreMessages = request.getParameter("moreMessages");
    }
    // Initial number of messages to display
    final int INITIAL_DISPLAY = 20;
%>

<c:if test="${empty sessionScope.msgSessionBean}">
    <c:redirect url="/index"/>
</c:if>
<c:if test="${not empty sessionScope.msgSessionBean}">
    <c:set var="bean" value="${sessionScope.msgSessionBean}" scope="page"/>
    <c:if test="${bean.valid == false}">
        <c:redirect url="/index"/>
    </c:if>
</c:if>
<%
    MsgSessionBean bean = (MsgSessionBean) pageContext.findAttribute("bean");
    // The patient this list is for comes from the request only; every link here names it. It used
    // to fall back to the patient stored on the login-wide message bean, i.e. the patient whose
    // list created that bean, whichever window asked (issue #4673).
    String demographic_no = request.getParameter("demographic_no") == null ? "" : request.getParameter("demographic_no");

    String demographic_name = "";
    if (demographic_no != null) {
        DemographicData demographic_data = new DemographicData();
        Demographic demographic = demographic_data.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), demographic_no);
        if (demographic != null) {
            demographic_name = demographic.getLastName() + ", " + demographic.getFirstName();
        }
    }

%>
<jsp:useBean id="DisplayMessagesBeanId" scope="request"
             class="io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayMessagesBean"/>
<% 
    if (bean == null) {
        bean = (MsgSessionBean) request.getSession().getAttribute("msgSessionBean");
        if (bean == null) {
            response.sendRedirect(request.getContextPath() + "/errorpage?message=Session expired");
            return;
        }
    }

    DisplayMessagesBeanId.setProviderNo(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo());
%>


<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
        <link rel="stylesheet" type="text/css" href="css/encounterStyles.css">
        <title><fmt:message key="messenger.DisplayMessages.title"/>
        </title>
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>

        <style>
            .TopStatusBar {
                width: 100% !important;
                height: 100% !important;
            }
        </style>

        <script type="text/javascript" src="<%= request.getContextPath() %>/messenger/messenger-common.js"></script>
        <script type="text/javascript">
            function unlink() {
                document.forms[0].submit();
            }
        </script>
    </head>

    <body class="BodyStyle" vlink="#0000FF" onload="window.focus()">
    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn"><fmt:message key="messenger.DisplayMessages.msgMessenger"/></td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td>
                            <div class="DivContentTitle"><h2>Messages related to <carlos:encode value='<%= demographic_name %>' context="html"/>
                            </h2></div>
                        </td>
                        <td></td>
                        <td style="text-align: right">

                            <a href="javascript:void(0)"
                               onclick="javascript:popupPage(600,700,'<%= request.getContextPath() %>/encounter/ViewAbout')"><fmt:message key="global.about"/></a>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn">&nbsp;</td>
            <td class="MainTableRightColumn">
                <table width="100%">
                    <tr>
                        <td>
                            <table cellspacing=3>
                                <tr>
                                    <td>
                                        <table class=messButtonsA cellspacing=0 cellpadding=3>
                                            <tr>
                                                <td class="messengerButtonsA"><a
                                                        href="javascript:BackToCarlos()"
                                                        class="messengerButtons"><fmt:message key="messenger.DisplayMessages.btnExit"/></a></td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>


                    <tr>
                        <td>
                            <%
                                String contextPath = request.getContextPath();
                                String listAddress = contextPath + "/messenger/DisplayDemographicMessages?demographic_no=" + SafeEncode.forUriComponent(demographic_no);
                            %>

                            <form action="${pageContext.request.contextPath}/messenger/UnlinkDemographicMessages?demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>" method="post" onsubmit="return false;">

                                <table border="0" width="80%" cellspacing="1">
                                    <tr>
                                        <th bgcolor="#DDDDFF" width="75">&nbsp;</th>
                                        <th align="left" bgcolor="#DDDDFF">
                                            <% if (moreMessages.equals("true")) {%> <a
                                                href="<carlos:encode value='<%= listAddress %>' context="htmlAttribute"/>&amp;orderby=<%= "from".equals(orderby) ? "!from" : "from" %>&amp;moreMessages=true">
                                            <fmt:message key="messenger.DisplayMessages.msgFrom"/>
                                        </a> <%} else {%> <a
                                                href="<carlos:encode value='<%= listAddress %>' context="htmlAttribute"/>&amp;orderby=<%= "from".equals(orderby) ? "!from" : "from" %>&amp;moreMessages=false">
                                            <fmt:message key="messenger.DisplayMessages.msgFrom"/>
                                        </a> <%}%>
                                        </th>
                                        <th align="left" bgcolor="#DDDDFF">
                                            <% if (moreMessages.equals("true")) {%> <a
                                                href="<carlos:encode value='<%= listAddress %>' context="htmlAttribute"/>&amp;orderby=<%= "subject".equals(orderby) ? "!subject" : "subject" %>&amp;moreMessages=true">
                                            <fmt:message key="messenger.DisplayMessages.msgSubject"/>
                                        </a> <%} else {%> <a
                                                href="<carlos:encode value='<%= listAddress %>' context="htmlAttribute"/>&amp;orderby=<%= "subject".equals(orderby) ? "!subject" : "subject" %>&amp;moreMessages=false">
                                            <fmt:message key="messenger.DisplayMessages.msgSubject"/>
                                        </a> <%}%>
                                        </th>
                                        <th align="left" bgcolor="#DDDDFF">
                                            <% if (moreMessages.equals("true")) {%> <a
                                                href="<carlos:encode value='<%= listAddress %>' context="htmlAttribute"/>&amp;orderby=<%= "date".equals(orderby) ? "!date" : "date" %>&amp;moreMessages=true">
                                            <fmt:message key="messenger.DisplayMessages.msgDate"/>
                                        </a> <%} else {%> <a
                                                href="<carlos:encode value='<%= listAddress %>' context="htmlAttribute"/>&amp;orderby=<%= "date".equals(orderby) ? "!date" : "date" %>&amp;moreMessages=false">
                                            <fmt:message key="messenger.DisplayMessages.msgDate"/>
                                        </a> <%}%>
                                        </th>
                                        <th align="left" bgcolor="#DDDDFF">
                                            <% if (moreMessages.equals("true")) {%>
                                            <a
                                                    href="<carlos:encode value='<%= listAddress %>' context="htmlAttribute"/>&amp;orderby=<%= "linked".equals(orderby) ? "!linked" : "linked" %>&amp;moreMessages=true">
                                                <fmt:message key="messenger.DisplayMessages.msgLinked"/>
                                            </a>
                                            <%} else {%>
                                            <a
                                                    href="<carlos:encode value='<%= listAddress %>' context="htmlAttribute"/>&amp;orderby=<%= "linked".equals(orderby) ? "!linked" : "linked" %>&amp;moreMessages=false">
                                                <fmt:message key="messenger.DisplayMessages.msgLinked"/>
                                            </a>
                                            <%}%>
                                        </th>
                                    </tr>
                                    <% //java.util.Vector theMessages = new java.util.Vector() ;
                                        java.util.Vector theMessages2 = new java.util.Vector();
                                        theMessages2 = DisplayMessagesBeanId.estDemographicInbox(orderby, demographic_no);
                                        String msgCount = Integer.toString(theMessages2.size());
                                    %>
                                    <!--   for loop Control Initiliation variabe changed to nextMessage   -->
                                    <%
                                        for (int i = 0; i < theMessages2.size(); i++) {
                                            MsgDisplayMessage dm;
                                            dm = (MsgDisplayMessage) theMessages2.get(i);
                                            String isLastMsg = "false";
                                    %>
                                    <tr>
                                        <td class='<%= dm.getType() == 3 ? "integratedMessage" : "normalMessage" %>'
                                            width="75"><input type="checkbox" name="messageNo" value="<carlos:encode value='<%= dm.getMessageId() %>' context="htmlAttribute"/>"/> <%
                                            String atta = dm.getAttach();
                                            if (atta.equals("1")) {
                                        %><img src="${pageContext.request.contextPath}/messenger/img/clip4.jpg" alt="${carlos:forHtmlAttribute(attachmentLabel)}">
                                            <%
                                                }
                                            %> &nbsp;
                                        </td>

                                        <td class='<%= dm.getType() == 3 ? "integratedMessage" : "normalMessage" %>'><carlos:encode value='<%= dm.getSentby() %>' context="html"/>
                                        </td>
                                        <td class='<%= dm.getType() == 3 ? "integratedMessage" : "normalMessage" %>'><a
                                                href="<%=request.getContextPath()%>/messenger/ViewMessage?from=encounter&demographic_no=<carlos:encode value='<%= demographic_no %>' context="uriComponent"/>&msgCount=<carlos:encode value='<%= msgCount %>' context="uriComponent"/>&orderBy=<carlos:encode value='<%= orderby %>' context="uriComponent"/>&messageID=<carlos:encode value='<%= dm.getMessageId() %>' context="uriComponent"/>&messagePosition=<carlos:encode value='<%= dm.getMessagePosition() %>' context="uriComponent"/>">
                                            <carlos:encode value='<%= dm.getThesubject() %>' context="html"/>
                                        </a></td>
                                        <td class='<%= dm.getType() == 3 ? "integratedMessage" : "normalMessage" %>'><carlos:encode value='<%= dm.getThedate() %>' context="html"/>
                                        </td>
                                        <td class='<%= dm.getType() == 3 ? "integratedMessage" : "normalMessage" %>'>
                                            <oscar:nameage demographicNo="<%= dm.getDemographic_no() %>"></oscar:nameage>
                                        </td>
                                    </tr>
                                    <%}%>
                                </table>
                                <table width="80%">
                                    <tr>
                                        <td><input type="button" value="Unlink Messages"
                                                   onclick="javascript:unlink();"></td>
                                        <%
                                            if (moreMessages.equals("false") && theMessages2.size() >= INITIAL_DISPLAY) {
                                        %>
                                        <td width="60%"></td>
                                        <td align="left"><a
                                                href="<carlos:encode value='<%= listAddress %>' context="htmlAttribute"/>&amp;orderby=<carlos:encode value='<%= orderby %>' context="uriComponent"/>&amp;moreMessages=true">
                                            <fmt:message key="messenger.DisplayMessages.msgAllMessage"/>
                                        </a></td>
                                        <%}%>
                                    </tr>
                                </table>

                            </form></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn"></td>
            <td class="MainTableBottomRowRightColumn"></td>
        </tr>
    </table>
    </body>
</html>
