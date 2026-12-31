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
    Modifications by CARLOS Contributors, 2026.

--%>

<%--
  ViewMessage.jsp - Primary message viewing interface

  This comprehensive JSP page displays individual messages with full details,
  attachments, and action options. It supports viewing messages from various
  sources including inbox, sent items, and demographic-specific messages.

  Main features:
  - Full message display with sender, recipients, subject, body
  - Attachment viewing and download capabilities
  - Reply, forward, and delete actions
  - Integration with case management notes
  - PDF attachment preview
  - Markdown rendering via Toast UI Editor viewer mode
  - XSS-safe HTML sanitization for rendered markdown content

  Security:
  - Requires "_msg" object with read ("r") permissions
  - Validates user access to specific messages
  - The rendered HTML goes through carlosPage.clean() to prevent XSS

  Request parameters:
  - messageID: Unique identifier of message to view
  - boxType: Source mailbox (inbox, sent, deleted)
  - demographic_no: Associated patient ID if applicable

  Frontend Dependencies:
  - Bootstrap 5.3.3 (responsive layout and button styles)
  - Font Awesome 6.x (icons for reply, forward, delete, etc.)
  - Toast UI Editor 3.x (viewer mode for markdown-formatted message bodies)

  Integration points:
  - Case management notes for clinical documentation
  - PDF document management
  - Patient encounter system

  @since 2002-11-08
--%>



<%@ page import="io.github.carlos_emr.carlos.carlosrx.RxPageResolver" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicData" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.messenger.pageUtil.MsgAttachmentStaging" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%
    // Retrieve user information from session
    String providerNo = (String) request.getAttribute("providerNo");
    String curUser_no = (String) session.getAttribute("user");
    String userrole = (String) session.getAttribute("userrole");
    String roleName$ = (userrole != null ? userrole : "") + "," + (curUser_no != null ? curUser_no : "");

    boolean authed = true;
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
<%@ include file="messengerScheduleNav.jspf" %>

<%
    // bodyTextAsHTML: the message body content retrieved from session for display.
    String bodyTextAsHTML = (String) request.getAttribute("viewMessageMessage");
    if (bodyTextAsHTML == null) {
        bodyTextAsHTML = "";
    }
    // This message's key for forwarding its chart items: its Attachment window saves the items
    // ticked under "Save Attachments" under it, and every compose page that its Compose link,
    // Reply, Reply All or Forward opens starts with a copy of them under a key of its own. The key
    // is the same on every view of this message in this login, so showing the view again (linking
    // a patient does) keeps what was saved. The items used to wait on the login-wide messenger
    // bean, where the next message sent from any compose window, for any patient, took them
    // (issue #4673).
    int viewedMessageId = ConversionUtils.fromIntString((String) request.getAttribute("viewMessageId"));
    String forwardKey = viewedMessageId > 0
            ? MsgAttachmentStaging.forwardKey(session, viewedMessageId)
            : MsgAttachmentStaging.newKey();
%>
<!DOCTYPE html>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="messenger.ViewMessage.title" /></title>
    <!-- js -->
    <script src="<%=request.getContextPath() %>/js/global.js"></script>
    <script src="<%=request.getContextPath() %>/library/dompurify/purify.min.js"></script>
    <carlos:script src="/js/carlosPage.js"/>
    <script src="<%=request.getContextPath() %>/library/toastui/toastui-editor-all.min.js"></script>
    <script src="<%=request.getContextPath() %>/messenger/messenger-common.js"></script>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/carlosCsrfForm.js"></script>
    <!-- css -->
    <link href="<%=request.getContextPath() %>/library/toastui/toastui-editor.min.css" rel="stylesheet">
    <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
    <%-- global.css: CARLOS color overrides for Bootstrap (messenger pages don't use global-head.jspf) --%>
    <link rel="stylesheet" href="<%=request.getContextPath() %>/share/css/global.css">
    <link href="<%=request.getContextPath() %>/css/fontawesome-all.min.css" rel="stylesheet"><!-- fontawesome 6.x -->
    <% if (showScheduleNav) { %>
    <link rel="stylesheet" href="<%=request.getContextPath()%>/css/topnav.css">
    <% } %>
<%
String boxType = request.getParameter("boxType");
String mailboxSearch = request.getParameter("searchString");
if (mailboxSearch == null) mailboxSearch = "";
String mailboxOrder = request.getParameter("orderby");
if (mailboxOrder == null) mailboxOrder = "!date";
String mailboxQuerySuffix = "&amp;searchString=" + SafeEncode.forUriComponent(mailboxSearch)
        + "&amp;orderby=" + SafeEncode.forUriComponent(mailboxOrder);
%>

<script>
// Opens attachment in a popup window; routes to the encounter window if the URL contains IncomingEncounter
function popupViewAttach(vheight,vwidth,varpage) {
  var page = varpage;
  windowprops = "height="+vheight+",width="+vwidth+",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0";
  var winName;

  if( page.indexOf("IncomingEncounter") > -1 ) {
    winName = "encounter";
  }
  else {
    winName = "oscarMVA";
  }

  var popup=window.open(varpage, winName, windowprops);
  if (popup != null) {
    if (popup.opener == null) {
      popup.opener = self;
    }
  }


}

// Handles demographic-related actions: writing message content to encounter notes
// or linking this message to a patient demographic record.
// When action is "writeToEncounter", attempts multiple strategies to paste the
// formatted message into the encounter note editor (direct, Angular, or form POST).
// When action is "linkToDemographic", submits a form to associate the demographic.
function popup(demographicNo, msgId, providerNo, action) {
  var vheight = 700;
  var vwidth = 980;

  if (demographicNo!=null &&  demographicNo!="" ){
      windowprops = "height="+vheight+",width="+vwidth+",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0";
      var page = "";
      var win;
      var txt;

      //note editor in new ui
      var noteEditorId = "noteEditor"+demographicNo;
      var noteEditor;
      var ngApp;
      if (window.parent.opener){
        noteEditor = window.parent.opener.document.getElementById(noteEditorId);
        var ngApp = window.parent.opener.document.body.parentElement.getAttribute("ng-app");
        }

      if ( action == "writeToEncounter") {
          win = window.open("","<fmt:message key="provider.appointmentProviderAdminDay.apptProvider"/>");
          // A popup blocker leaves win null; fall through to the other paths
          // (and the POST below) instead of stopping at a TypeError.
          if ( win && win.pasteToEncounterNote && win.demographicNo == demographicNo ) {
            txt = fmtOscarMsg();
            win.pasteToEncounterNote(txt);
          } else if ( noteEditor != undefined ){
        	if (win) { win.close(); }
        	txt = "\n" + fmtOscarMsg();
        	noteEditor.value = noteEditor.value + txt;
          } else if ( noteEditor == undefined && ngApp != undefined ){
        	  if (win) { win.close(); }
        	  txt = "\n" + fmtOscarMsg();
        	  var openerRef = window.parent.opener || window.opener;
        	  if (openerRef) {
        	      getAngJsPath = openerRef.location.href;
              newAngJsPath = getAngJsPath.substring(0, getAngJsPath.indexOf('#')+2) + "record/" + demographicNo + "/summary?noteEditorText=" + encodeURIComponent(txt);
        	      openerRef.location.href = newAngJsPath;
        	  }
          } else {
              if (win) { win.close(); }
              var writeTarget = "<fmt:message key="provider.appointmentProviderAdminDay.apptProvider"/>";
              // Open the popup inside the click handler (popup blockers), then
              // post into it. carlosPostForm attaches the CSRF token, which
              // CSRFGuard cannot inject into a runtime-built form in time (#4130).
              var popUp = window.open('', writeTarget, windowprops);
              carlosPostForm('WriteToEncounter',
                  {'demographic_no': demographicNo, 'msgId': msgId, 'providerNo': providerNo, 'encType': 'messenger'},
                  {target: writeTarget, popup: popUp});
              if (popUp != null) {
                  if (popUp.opener == null) {
                      popUp.opener = self;
                  }
                  popUp.focus();
              }
          }
      }
      else if ( action == "linkToDemographic"){
          // carlosPostForm attaches the CSRF token (#4130).
          carlosPostForm('LinkMessageToDemographic', {'demographic_no': demographicNo, 'messageID': msgId});
      }
  }

}

function popupStart(vheight,vwidth,varpage,windowname) {
    var page = varpage;
    windowprops = "height="+vheight+",width="+vwidth+",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes";
    var popup=window.open(varpage, windowname, windowprops);
}

// Formats the current message fields (from, to, date, subject, body) into a
// plain text string suitable for pasting into encounter notes
function fmtOscarMsg() {
    txt = "From: ";
    tmp = document.getElementById("sentBy").innerHTML;
    tmp = tmp.replace(/^\s+|\s+$/g,"");
    txt += tmp;
    txt += "\nTo: ";
    tmp = document.getElementById("sentTo").innerHTML;
    tmp = tmp.replace(/^\s+|\s+$/g,"");
    txt += tmp;
    txt += "\nDate: ";
    tmp = document.getElementById("sentDate").innerHTML;
    tmp = tmp.replace(/\s+|\n+/g,"");
    tmp = tmp.replace(/&nbsp;/g," ");
    txt += tmp;
    txt += "\nSubject: ";
    tmp = document.getElementById("msgSubject").innerHTML;
    tmp = tmp.replace(/^\s+|\s+$/g,"");
    txt += tmp;
    txt += "\n\n";
    tmp = document.getElementById("msgBody").innerHTML;
    tmp = tmp.replace(/^\s+|\s+$/g,"");
    txt += tmp;

    return txt;

}

</script>
<style type="text/css">
    .emphasis {
	    font-weight:bold;
	}
    .subheader {
	    background-color:silver;
	}
    blockquote p {
    font-size:14px;
    }
    p.toastui-editor-contents {
    font-size:17px;
    }
    .modal {
      font-size: 11px;
      display: none; /* Hidden by default */
      position: fixed; /* Stay in place */
      z-index: 1; /* Sit on top */
      left: 0;
      top: 0;
      width: 100%; /* Full width */
      height: 100%; /* Full height */
      overflow: auto; /* Enable scroll if needed */
      background-color: rgb(0,0,0); /* Fallback color */
      background-color: rgba(0,0,0,0.4); /* Black w/ opacity */
    }
    #print_helper {
      display: none;
    }
</style>
<style type="text/css" media="print">
    .DoNotPrint {
	    display: none;
    }
    #print_helper {
        display: block;
        overflow: visible;
        font-family: Menlo, "Deja Vu Sans Mono", "Bitstream Vera Sans Mono", Monaco, monospace;
        white-space: pre;
        white-space: pre-wrap;
    }
</style>
</head>
<body>
<% if (showScheduleNav) { %>
    <jsp:include page="/WEB-INF/jsp/provider/mainMenu.jsp"/>
<% } %>
<form action="${pageContext.request.contextPath}/messenger/ReplyToSender" method="post">
    <input type="hidden" name="chartPatientNo" value="<%=SafeEncode.forHtmlAttribute((String) request.getAttribute("chartPatientNo"))%>">
    <input type="hidden" name="searchString" value="<%=SafeEncode.forHtmlAttribute(mailboxSearch)%>">
    <input type="hidden" name="orderby" value="<%=SafeEncode.forHtmlAttribute(mailboxOrder)%>">
    <input type="hidden" name="boxType" value="<%=SafeEncode.forHtmlAttribute(boxType)%>">
    <% if (showScheduleNav) { %>
    <input type="hidden" name="scheduleNav" value="1">
    <% } %>
	<table class="MainTable" id="scrollNumber1" style="width:95%">
		<tr class="MainTableTopRow">
			<td class="MainTableTopRowLeftColumn">
                <h4>&nbsp;<i class="fa-regular fa-envelope" title="<fmt:message key="messenger.ViewMessage.msgMessenger"/>"></i>&nbsp;
                    <fmt:message key="messenger.ViewMessage.msgViewMessage" />
                </h4>
            </td>
			<td class="MainTableTopRowRightColumn">
			</td>
        </tr>
    </table>
    <table style="width:95%">
		<tr style="width:100%;">
			<td class="MainTableLeftColumn">&nbsp;</td>
			<td class="MainTableRightColumn Printable" colspan="2">
			<table style="width:100%">
				<tr class="DoNotPrint">
					<td>
					<table>
						<tr>
							<!-- dont need this button from the encounter view -->
							<c:if test="${ from ne 'encounter' }">
								<td>
								<table class=messButtonsA >
									<tr>
										<td class="messengerButtonsA">
									        <a href="${pageContext.request.contextPath}/messenger/DisplayMessages?boxType=0<%=scheduleNavQuerySuffix%><%=mailboxQuerySuffix%>"
									            class="btn btn-primary">
									            <fmt:message key="messenger.ViewMessage.btnInbox"/>
									        </a>
									    </td>
									</tr>
								</table>
								</td>
							</c:if>

							<!-- prior page is the sent view -->
							<% if( "1".equals(boxType) ) { %>
							<td>
							<table class=messButtonsA >
								<tr>
									<td class="messengerButtonsA">
									    <a href="${pageContext.request.contextPath}/messenger/DisplayMessages?boxType=1<%=scheduleNavQuerySuffix%><%=mailboxQuerySuffix%>"
									        class="btn btn-primary">
									        <fmt:message key="messenger.ViewMessage.btnSent"/>
									    </a>
									</td>
								</tr>
							</table>
							</td>
							<%} %>

							<!-- dont need this button from the encounter view -->
							<c:if test="${ from ne 'encounter' }">
								<td>
								<table class=messButtonsA>
									<tr>
										<td class="messengerButtonsA">
                                            <a href="${pageContext.request.contextPath}/messenger/ViewCreateMessage<%= viewedMessageId > 0 ? "?forwardMessage=" + viewedMessageId + scheduleNavQuerySuffix : scheduleNavFirstQuerySuffix %>"
                                                class="btn btn-outline-secondary">
                                                <fmt:message key="messenger.ViewMessage.btnCompose"/>
                                            </a>
                                        </td>
									</tr>
								</table>
								</td>
							</c:if>

							<td>
							<table class=messButtonsA >
								<tr>
									<td class="messengerButtonsA">
									    <a href="javascript:window.print()" class="btn btn-outline-secondary"><fmt:message key="messenger.ViewMessage.btnPrint" />
									    </a>
									</td>
								</tr>
							</table>
							</td>

							<% if (showMessengerExitButton) { %>
							<td>
							<table class=messButtonsA >
								<tr>
									<td class="messengerButtonsA">
									    <a href="javascript:BackToCarlos()" class="nav-link">
                                        <fmt:message key="messenger.ViewMessage.btnExit" />
									    </a>
									</td>
								</tr>
							</table>
							</td>
							<% } %>
						</tr>
					</table>
					</td>
				</tr>
				<tr>
					<td class="Printable">

					<table valign="top" class="card card-body bg-body-tertiary"  style="width:100%"><!-- the messageblock -->
						<tr>
							<td class="Printable emphasis" ><fmt:message key="messenger.ViewMessage.msgFrom" />:</td>
							<td colspan="2" id="sentBy" class="Printable" >${carlos:forHtml(viewMessageSentby)}
							</td>
						</tr>
						<tr>
							<td class="Printable emphasis" ><fmt:message key="messenger.ViewMessage.msgTo" />:</td>
							<td colspan="2" id="sentTo" class="Printable" >${carlos:forHtml(viewMessageSentto)}
							</td>
						</tr>
						<tr>
							<td class="Printable emphasis" ><fmt:message key="messenger.ViewMessage.msgSubject" />:</td>
							<td colspan="2" id="msgSubject" class="Printable" >${carlos:forHtml(viewMessageSubject)}
							</td>
						</tr>
						<tr>
							<td class="Printable emphasis" ><fmt:message key="messenger.ViewMessage.msgDate" />:</td>
							<td colspan="2" id="sentDate" class="Printable" >
								${carlos:forHtml(viewMessageDate)} ${carlos:forHtml(viewMessageTime)}
							</td>
						</tr>
						<%-- Display file and PDF attachments if present in session --%>
						<%  String attach = (String) request.getAttribute("viewMessageAttach");
                                    String id = (String) request.getAttribute("viewMessageId");
                                    if ( attach != null && attach.equals("1") ){
                                    %>
						<tr class="DoNotPrint">
							<td><fmt:message key="messenger.ViewMessage.msgAttachments" />:</td>
							<td colspan="2"><a
								href="javascript:popupViewAttach(700,960,'ViewAttach?attachId=<carlos:encode value='<%= id %>' context="javaScript"/>&amp;chartPatientNo=<carlos:encode value='<%= (String) request.getAttribute("chartPatientNo") %>' context="javaScript"/>&amp;attachmentKey=<carlos:encode value='<%= forwardKey %>' context="javaScript"/>')">
							<fmt:message key="messenger.ViewMessage.btnAttach" /> </a></td>
						</tr>
						<%
                                    }
                                %>
						<%
                                    String pdfAttach = (String) request.getAttribute("viewMessagePDFAttach");
                                    if ( pdfAttach != null && pdfAttach.equals("1") ){
                                    %>
						<tr class="DoNotPrint">
							<td><fmt:message key="messenger.ViewMessage.msgAttachments" />:</td>
							<td colspan="2"><a
								href="javascript:popupViewAttach(700,960,'ViewPDFAttach?attachId=<carlos:encode value='<%= id %>' context="javaScript"/>&amp;chartPatientNo=<carlos:encode value='<%= (String) request.getAttribute("chartPatientNo") %>' context="javaScript"/>')">
							<fmt:message key="messenger.ViewMessage.btnAttach" /> </a></td>
						</tr>
						<%
                                    }
                                %>

						<%--
						  Message body display: the hidden textarea holds HTML-encoded content
						  that JavaScript reads and passes to the Toast UI viewer for markdown
						  rendering. The print_helper div provides a plain-text fallback for
						  print media.
						  The textarea has no name, so Reply, Reply All, Forward and Delete do
						  not post the body back: MessageController reads it from the database, and
						  ordinary message text sent back through the packaged firewall (a
						  pasted link carrying "&", a line ending "day 3 post op") was refused
						  before it reached CARLOS.
						--%>
						<tr>
							<td></td>
							<td colspan="2" class="Printable"><p>&nbsp;</p>

                            <div id="viewer" class="DoNotPrint"></div>
								<textarea id="msgBody" aria-label="Message" wrap="hard" readonly rows="18" cols="80" class="DoNotPrint" style="display:none; min-width: 100%"><carlos:encode value='<%= bodyTextAsHTML %>' context="html"/></textarea>

                            <div id="print_helper"><carlos:encode value='<%= bodyTextAsHTML %>' context="html"/></div>
							</td>
						</tr>

						<!-- switch views depending on if the request was made from the patient encounter -->

						<c:choose>
						<%-- If view request is from the encounter, display the following: --%>
						<c:when test="${ from eq 'encounter' }">
							<tr>
								<td></td>
								<td>
								<strong>
									<fmt:message key="messenger.ViewMessage.demoLinked" />
								</strong>
								</td>
							</tr>

							<%-- display the list of attached demographics --%>
							<c:choose>
								<c:when test="${ not empty attachedDemographics }">
									<c:forEach items="${ attachedDemographics }" var="demoattached">
										<tr>
										<td></td>
										<td  colspan="2">

											${carlos:forHtml(demoattached.value)} <br />

											<%-- demographic_no: the patient whose message list opened this view
											     (MessageController). The message is viewMessageId; nothing set
											     messageID, so Write to Encounter opened the chart with no message. --%>
											<c:if test="${ demoattached.key eq demographic_no }">
												<input
													onclick="popup('${carlos:forJavaScriptAttribute(demographic_no)}', '${carlos:forJavaScriptAttribute(viewMessageId)}', '${carlos:forJavaScriptAttribute(providerNo)}', 'writeToEncounter');"
													class="btn DoNotPrint" type="button"  name="writeToEncounter"
													value="<fmt:message key="messenger.ViewMessage.writeToE" />">
											 </c:if>
										</td>
										</tr>
									</c:forEach>
								</c:when>

								<%--  or send a message that no demographic is linked --%>
								<c:otherwise>
									<tr>
									<td ></td>
									<td>
										<fmt:message key="messenger.ViewMessage.demoNotLinked" />
									</td>
								</tr>
								</c:otherwise>
							</c:choose>
						</c:when>

						<%-- If view request is from the inbox, display the following --%>
						<c:otherwise>
						<tr class="DoNotPrint">
							<td ></td>
							<td  colspan="2">
								<button type="submit" class="btn btn-primary" formaction="${pageContext.request.contextPath}/messenger/ReplyToSender"
                                    title="<fmt:message key="messenger.ViewMessage.btnReply"/>"><i class="fa-solid fa-reply"></i>&nbsp;<fmt:message key="messenger.ViewMessage.btnReply"/></button>
                                <button type="submit" class="btn btn-primary" formaction="${pageContext.request.contextPath}/messenger/ReplyToAll"
                                    title="<fmt:message key="messenger.ViewMessage.btnReplyAll"/>"><i class="fa-solid fa-reply-all"></i>&nbsp;<fmt:message key="messenger.ViewMessage.btnReplyAll"/></button>
                                <button type="submit" class="btn btn-secondary" formaction="${pageContext.request.contextPath}/messenger/ForwardMessage"
                                    title="<fmt:message key="messenger.ViewMessage.btnForward"/>"><i class="fa-solid fa-share"></i>&nbsp;<fmt:message key="messenger.ViewMessage.btnForward"/></button>
                                <button type="submit" class="btn btn-danger" formaction="${pageContext.request.contextPath}/messenger/DeleteMessage"
                                    title="<fmt:message key="messenger.ViewMessage.btnDelete"/>"><i class="fa-solid fa-trash"></i>&nbsp;<fmt:message key="messenger.ViewMessage.btnDelete"/></button>
                                <input type="hidden" name="messageNo" id="messageNo" value="${carlos:forHtmlAttribute(viewMessageId)}"/>
							</td>
						</tr>
						<tr class="subheader DoNotPrint">
							<td></td>
							<td colspan="2">
							<strong>
								<fmt:message key="messenger.ViewMessage.linkTo" />
							</strong>
							</td>
						</tr>

						<tr class="DoNotPrint">
							<td></td>
							<td><input type="text" name="keyword" id="keyword"
								class="form-control" />
							</td>
							<td>
							<input type="hidden" name="demographic_no">
                            <input type="button"
								class="btn btn-outline-secondary" name="searchDemo"
								value="<fmt:message key="messenger.ViewMessage.searchDemo" />"
								onclick="popupSearchDemo('${pageContext.request.contextPath}', document.forms[0].keyword.value)" >
							</td>

						</tr>
						<tr class="DoNotPrint">
							<td></td>
							<td colspan="2"><strong><fmt:message key="messenger.ViewMessage.selectedDemo" /></strong></td>
						</tr>

                                            <%
                                                // Null-safe session attribute retrieval for use in the link button onclick
                                                String viewMsgId = request.getAttribute("viewMessageId") != null ? (String) request.getAttribute("viewMessageId") : "";
                                                String viewProvNo = request.getAttribute("providerNo") != null ? (String) request.getAttribute("providerNo") : "";

                                                // Demographic search and link section: looks up a patient by
                                                // demographic_no from the request and allows associating (linking)
                                                // that patient with this message.
                                                String demographic_no = request.getParameter("demographic_no");
                                                DemographicData demoData = new DemographicData();
                                                Demographic demo = demoData.getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), demographic_no);
                                                String demoName = "";
                                                String demoLastName = "";
                                                String demoFirstName = "";
                                                if (demo != null) {
                                                    demoName = demo.getLastName() + ", " + demo.getFirstName();
                                                    demoLastName = demo.getLastName();
                                                    demoFirstName = demo.getFirstName();
                                                } %>
						<tr class="DoNotPrint">
							<td></td>
							<td><input type="text"
								name="selectedDemo" class="form-control" readonly
								style="border: none" value="none">
                                <script>
                                if ( "<carlos:encode value='<%= demoName %>' context="javaScriptBlock"/>" != "null" && "<carlos:encode value='<%= demoName %>' context="javaScriptBlock"/>" != "") {
                                    document.forms[0].selectedDemo.value = "<carlos:encode value='<%= demoName %>' context="javaScriptBlock"/>"
                                    document.forms[0].demographic_no.value = "<carlos:encode value='<%= demographic_no %>' context="javaScriptBlock"/>"
                                }
                                </script>
                            </td>
                            <td>
                                <input type="button"
								    class="btn btn-outline-secondary" name="linkDemo"
								    value="<fmt:message key="messenger.ViewMessage.linkToDemo" />"
								    onclick="popup(document.forms[0].demographic_no.value,'<carlos:encode value='<%= viewMsgId %>' context="javaScript"/>','<carlos:encode value='<%= viewProvNo %>' context="javaScript"/>','linkToDemographic')">
							    <input type="button" class="btn btn-outline-secondary"
								    name="clearDemographic" value="<fmt:message key="messenger.ViewMessage.clearDemo" />"
								    onclick='document.forms[0].demographic_no.value = ""; document.forms[0].selectedDemo.value = "none"' />
							</td>
						</tr>
						<tr>
							<td></td>
							<td colspan="2">
								<strong>
									<fmt:message key="messenger.ViewMessage.demoLinked" />
								</strong>
							</td>
						</tr>
                        <%-- Display demographics already linked to this message with
                             encounter (E), prescription (Rx), and appointment shortcuts --%>
                        <c:forEach items="${ attachedDemographics }" var="demographic">
             			<c:set var="demographicNumber" value="${ demographic.key }" />
							<tr>
								<td></td>
								<td>
								<input type="text" readonly
									style="border: none"
									value="${ fn:escapeXml(demographic.value) }"
									title="${ fn:escapeXml(demographic.key) }">
                                <span class="DoNotPrint">
								<%
                                    String demoKeyJs = SafeEncode.forJavaScript((String) (pageContext.getAttribute("demographicNumber")+""));
                                    %>
                                    <a href="javascript:popupViewAttach(700,960,'../demographic/DemographicEdit?demographic_no=<%=demoKeyJs%>')"><fmt:message key="global.M" /></a>
                                    <a href="<%=request.getContextPath()%>/encounter/IncomingEncounter?demographicNo=<carlos:encode value='<%= String.valueOf(pageContext.getAttribute("demographicNumber")) %>' context="uriComponent"/>&amp;curProviderNo=<carlos:encode value='<%= providerNo %>' context="uriComponent"/>"
                                       onclick="popupViewAttach(700,960,this.href);return false;"><fmt:message key="global.E" /></a>
                                    <a href="javascript:popupViewAttach(700,960,'..<%= SafeEncode.forJavaScriptAttribute(RxPageResolver.prescribe(LoggedInInfo.getLoggedInInfoFromSession(request))) %>?providerNo=<carlos:encode value='<%= (String)request.getAttribute("providerNo") %>' context="javaScript"/>&demographicNo=<%=demoKeyJs%>')">Rx</a>
                                </span>
								</td>
								<td class="DoNotPrint">
								<button type="button" class="btn btn-secondary"
									name="writeEncounter"
                                    onclick="popup( '<%=demoKeyJs%>','<carlos:encode value='<%= (String)request.getAttribute("viewMessageId") %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= (String)request.getAttribute("providerNo") %>' context="javaScriptAttribute"/>','writeToEncounter')" >
                                    <i class="fa-solid fa-pen-to-square"></i>
                                    <fmt:message key="messenger.ViewMessage.writeToE"/>
								</button>
								</td>
							</tr>
							<tr>
								<td></td>
								<td><a class="DoNotPrint"
									href="javascript:popupStart(400,850,'../demographic/DemographicApptHistory?demographic_no=<%=demoKeyJs%>&orderby=appointment_date&dboperation=appt_history&limit1=0&limit2=25','ApptHist')"
									title="<fmt:message key="messenger.ViewMessage.clickApptHx" />"><fmt:message key="encounter.oscarConsultationRequest.consultationFormPrint.msgappDate" />   <oscar:nextAppt demographicNo="${ demographic.key }" /></a></td>
								<td></td>
							</tr>
						</c:forEach>

					</c:otherwise>
					</c:choose>  <!-- end view demographic selection block -->

					</table>
					</td>
				</tr>
			</table>
			</td>
		</tr>
		<tr>
			<td class="MainTableBottomRowLeftColumn"></td>
			<td class="MainTableBottomRowRightColumn"></td>
		</tr>
	</table>
</form>

<script>
    // Initialize Toast UI Editor in read-only viewer mode to render the message
    // body as markdown. carlosPage.clean() takes out of the rendered HTML what could run or work this page.
    // Falls back to showing the plain textarea if the editor library fails to load.
    var content=document.getElementById("msgBody").value;
    content = content.replace(/\r\n/g, "\n");

    var viewer;
    try {
        viewer = new toastui.Editor.factory({
            el: document.getElementById('viewer'),
            usageStatistics: false,
            viewer: true,
            initialEditType: 'wysiwyg',
            initialValue: content,
            height: '500px',
            customHTMLSanitizer: function(html) {
                return carlosPage.clean(html);
            }
        });
        // Print the text the viewer shows, not the stored Markdown: the compose page escapes
        // characters such as "&" with a backslash and the viewer removes
        // that escape again. The server-rendered body stays as the fallback if this fails.
        // Paper has no hover, so a link whose label is not its address is printed with the address.
        var rendered = document.querySelector('#viewer .toastui-editor-contents');
        if (rendered) {
            var printed = rendered.cloneNode(true);
            printed.querySelectorAll('a[href]').forEach(function (link) {
                var address = link.getAttribute('href');
                if (address && link.textContent.trim() !== address) {
                    link.appendChild(document.createTextNode(' (' + address + ')'));
                }
            });
            // innerText needs a laid-out element to keep line breaks: lay the copy out off screen.
            printed.style.position = 'absolute';
            printed.style.left = '-100000px';
            printed.style.top = '0';
            printed.style.width = rendered.offsetWidth + 'px';
            document.body.appendChild(printed);
            document.getElementById('print_helper').textContent = printed.innerText;
            document.body.removeChild(printed);
        }
    } catch (e) {
        console.error('Toast UI viewer failed to initialize:', e);
        document.getElementById('msgBody').style.display = '';
        var warning = document.createElement('div');
        warning.className = 'alert alert-warning mt-2';
        warning.textContent = 'Rich text viewer could not load. Using plain text mode.';
        document.getElementById('viewer').parentNode.insertBefore(warning, document.getElementById('viewer'));
    }

</script>
<script>
    // Initialize keyword autocomplete for inline demographic search
    // Only run when the demographic form fields exist (not in encounter view)
    if (document.forms[0] && document.forms[0].keyword && document.forms[0].demographic_no && document.forms[0].selectedDemo) {
        initDemographicAutocomplete(
            '<%=request.getContextPath()%>',
            document.forms[0].keyword,
            document.forms[0].demographic_no,
            document.forms[0].selectedDemo
        );
    }
</script>
</body>
</html>
