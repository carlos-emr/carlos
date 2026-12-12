<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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
  Purpose: Display cumulative laboratory values for the selected patient.
  Features: Lab-type selection and an asynchronous row-display refresh that waits
  for CSRF readiness. Readiness/token failures display an alert; CarlosAjax.updater
  renders successful and failed response bodies in the new row container.
  Parameters: demographic_no identifies the patient; the row-display request also
  carries the selected lab type and display options. Session roles control lab access.
  @since 2026-09-17
--%>


<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.lab.service.LabPatientAccess" %>
<%@ page import="java.util.Objects" %>
<%@page
        import="java.util.*, io.github.carlos_emr.carlos.lab.ca.on.*, io.github.carlos_emr.carlos.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="encounter.LeftNavBar.msgLoading" var="labLoadingMessage"/>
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

    //int demographic_no = Integer.parseInt(request.getParameter("demographic_no"));
    String demographic_no = request.getParameter("demographic_no");

    Map<CommonLabTestValues.LabTestKey, List<CommonLabTestValues.PendingObservation>> pendingNotes = new HashMap<>();
    ArrayList prevList = CommonLabTestValues.findUniqueLabsForPatient(demographic_no, pendingNotes,
            LabPatientAccess.readableHl7Reports(LoggedInInfo.getLoggedInInfoFromSession(request)));

%>


<!DOCTYPE html >


<html>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="lab.cumulativeLab.title"/></title>
        <!--I18n-->
        <%@ include file="/WEB-INF/jspf/bootstrap-css.jspf" %>
        <link rel="stylesheet" type="text/css"
              href="<%= request.getContextPath() %>/share/css/OscarStandardLayout.css"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/Oscar.js"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/carlos-ajax.js"></script>


        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>

        <link rel="stylesheet" type="text/css"
              href="<%= request.getContextPath() %>/share/css/niftyCorners.css"/>
        <link rel="stylesheet" type="text/css"
              href="<%= request.getContextPath() %>/share/css/niftyPrint.css" media="print"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/nifty.js"></script>
        <script type="text/javascript">
            window.onload = function () {
                if (!NiftyCheck())
                    return;

//Rounded("div.news","all","transparent","#FFF","small border #999");
                Rounded("div.headPrevention", "all", "#CCF", "#efeadc", "small border blue");
                Rounded("div.preventionProcedure", "all", "transparent", "#F0F0E7", "small border #999");

                Rounded("div.leftBox", "top", "transparent", "#CCCCFF", "small border #ccccff");
                Rounded("div.leftBox", "bottom", "transparent", "#EEEEFF", "small border #ccccff");

            }
        </script>


        <script type="text/javascript">
            //<!--
            //if (document.all || document.layers)  window.resizeTo(790,580);
            function newWindow(file, window) {
                msgWindow = open(file, window, 'scrollbars=yes,width=760,height=520,screenX=0,screenY=0,top=0,left=10');
                if (msgWindow.opener == null) msgWindow.opener = self;
            }

            //-->
        </script>


        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>

        <script language="JavaScript">


            function addLabToProfile(labType, testName) {

                alert("calling addLabToProfile");
                var url = "<%= request.getContextPath() %>/lab/ViewDisplayLabValue";
                var ran_number = Math.round(Math.random() * 1000000);
                <c:set var="__enc_1"><carlos:encode value='<%= StringUtils.noNull(demographic_no) %>' context="uriComponent"/></c:set>
                var params = "demographicNo=<carlos:encode value='${__enc_1}' context="javaScript"/>&rand=" + ran_number + "&labType=" + encodeURIComponent(labType) + "&testName=" + encodeURIComponent(testName);  //hack to get around ie caching the page
                alert(params);
                CarlosAjax.updater('dd', url + '?' + params, {
                    method: 'GET',
                    evalScripts: true,
                    onComplete: addLabToList
                });
            }


            async function addLabToProfile2(labType, testName, identCode) {
                try {
                    if (window.csrfTokenReady) await window.csrfTokenReady;
                    var token = document.querySelector('input[name="CSRF-TOKEN"]');
                    if (!token || !token.value) throw new Error('Missing request token');
                } catch (error) {
                    alert('Unable to load the lab values. Reload this window and try again.');
                    return;
                }

                var newNode = document.createElement('div');
                var img = document.createElement('img');
                img.setAttribute('src', '${carlos:forJavaScript(pageContext.request.contextPath)}/images/spinner.jpg');
                img.width = 100;
                img.height = 77;
                img.alt = '';

                newNode.appendChild(img);
                var loadingStatus = document.createElement('span');
                loadingStatus.setAttribute('role', 'status');
                newNode.appendChild(loadingStatus);
                var ran_number = Math.round(Math.random() * 1000000);
                newNode.setAttribute('id', 'd' + ran_number);
                document.getElementById('cumulativeLab').appendChild(newNode);
                loadingStatus.textContent = '${carlos:forJavaScript(labLoadingMessage)}';

                var url = "<%= request.getContextPath() %>/lab/ViewDisplayLabValue";
                var ran_number = Math.round(Math.random() * 1000000);
                <c:set var="__enc_2"><carlos:encode value='<%= StringUtils.noNull(demographic_no) %>' context="uriComponent"/></c:set>
                var params = "demographicNo=<carlos:encode value='${__enc_2}' context="javaScript"/>&rand=" + ran_number + "&labType=" + encodeURIComponent(labType) + "&testName=" + encodeURIComponent(testName) + "&identCode=" + encodeURIComponent(identCode);  //hack to get around ie caching the page
                CarlosAjax.updater(newNode, url, {
                    method: 'POST',
                    parameters: params,
                    evalScripts: true
                });
            }

            function reRound() {
                Rounded("div.headPrevention", "all", "#CCF", "#efeadc", "small border blue");
                Rounded("div.preventionProcedure", "all", "transparent", "#F0F0E7", "small border #999");
            }


            function addLabToList(req) {
                var newText = document.createTextNode(req.responseText);
                var newNode = document.createElement("div");
                var ran_number = Math.round(Math.random() * 1000000);
                newNode.setAttribute("id", "d" + ran_number);
                document.getElementById('cumulativeLab').appendChild(newText);
                alert(req.responseText);
            }

        </script>


    </head>

    <body class="BodyStyle">
    <%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
    <!--  -->
    <table class="MainTable" id="scrollNumber1">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn"><fmt:message key="lab.cumulativeLab.title"/></td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td><oscar:nameage demographicNo="<%=demographic_no%>"/></td>
                        <td>&nbsp;</td>
                        <td style="text-align: right"><a
                                href="<%=request.getContextPath()%>/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                                href="<%=request.getContextPath()%>/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn" valign="top">


                <div class="leftBox">
                    <h3>&nbsp;<fmt:message key="lab.cumulativeLab.labs"/></h3>
                    <div style="background-color: #EEEEFF;">
                        <ul class="list-group">
                            <%
                                for (int i = 0; i < prevList.size(); i++) {
                                    Hashtable h = (Hashtable) prevList.get(i);
                                    String prevName = Objects.toString(h.get("testName"), "");
                                    String labType = Objects.toString(h.get("labType"), "");
                                    String identCode = Objects.toString(h.get("identCode"), "");
                                    // Preserve legacy "_amp_" normalization: downstream consumers
                                    // (CommonLabTestValues.findValuesForTest) reverse this on the
                                    // server side, so '&' must be encoded the same way here.
                                    String identCodeEsc = identCode.replaceAll("&", "_amp_");
                                    String prevNameHtmlAttr = SafeEncode.forHtmlAttribute(prevName);
                                    String prevNameJsAttr = SafeEncode.forJavaScriptAttribute(prevName);
                                    String labTypeJsAttr = SafeEncode.forJavaScriptAttribute(labType);
                                    String identCodeJsAttr = SafeEncode.forJavaScriptAttribute(identCodeEsc);
                                    String displayNameHtml = SafeEncode.forHtmlContent(StringUtils.maxLenString(prevName, 13, 8, "..."));
                            %>
                            <li class="list-group-item py-1 px-2"><%-- a title="fade=[on] header=[<%=prevName%>] body=[]"      href="javascript: function myFunction() {return false; }"  onclick="javascript:addLabToProfile2('<%=h.get("labType")%>','<%= java.net.URLEncoder.encode(prevName, StandardCharsets.UTF_8) %>');" --%>
                                <button type="button"
                                        class="btn btn-link p-0 text-start focus-ring"
                                        aria-label="<%=prevNameHtmlAttr%>"
                                        onclick="addLabToProfile2('<%=labTypeJsAttr%>','<%=prevNameJsAttr%>','<%= identCodeJsAttr %>');">

                                     <%=displayNameHtml%>
                                </button>
                                <% if ("HL7".equals(labType)) {
                                    for (CommonLabTestValues.PendingObservation note : pendingNotes.getOrDefault(new CommonLabTestValues.LabTestKey(prevName, identCode), List.of())) { %>
                                <p class="small mb-1 text-wrap text-break" data-carlos-pending-report="<%=SafeEncode.forHtmlAttribute(note.report())%>"
                                   data-carlos-observation="<%=SafeEncode.forHtmlAttribute(note.position())%>">
                                    <carlos:encode value='<%=note.observed()%>' context="html"/> <fmt:message key="lab.measurementHistory.pending"/>
                                </p>
                                <% } } %>
                            </li>
                            <%}%>
                        </ul>
                    </div>
                </div>

            </td>
            <td valign="top" class="MainTableRightColumn">
                <div id="cumulativeLab"></div>

                <div style="display: none;">
                    <div id="dd"/>
                </div>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
            <td class="MainTableBottomRowRightColumn" valign="top">&nbsp;</td>
        </tr>
    </table>
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/boxover.js"></script>
    </body>
</html>
<%!
    String refused(Object re) {
        String ret = "Given";
        if (re instanceof java.lang.String) {

            if (re != null && re.equals("1")) {
                ret = "Refused";
            }
        }
        return ret;
    }

    String r(Object re) {
        String ret = "";
        if (re instanceof java.lang.String) {
            if (re != null && re.equals("1")) {
                ret = "style=\"background: #FFDDDD;\"";
            } else if (re != null && re.equals("2")) {
                ret = "style=\"background: #FFCC24;\"";
            }
        }
        return ret;
    }
%>
