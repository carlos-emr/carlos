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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_report,_admin.reporting" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_report&type=_admin.reporting");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN"
"http://www.w3.org/TR/html4/loose.dtd">
<%@ page import="java.nio.charset.StandardCharsets" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page
        import="io.github.carlos_emr.carlos.demographic.data.*, java.util.*, io.github.carlos_emr.carlos.report.data.*, java.net.*" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString" %>
<%@ page import="io.github.carlos_emr.carlos.report.data.ManageLetters" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateAccess" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>



<%@ taglib uri="carlos" prefix="carlos" %>
<jsp:useBean id="providerBean" class="java.util.Properties"
             scope="session"/>

<%

    String demographic_no = request.getParameter("demographic_no");

    String[] demos = request.getParameterValues("demos");
    if (demos == null) demos = request.getParameterValues("demo");

%>

<html>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <base href="<%= request.getScheme() + "://" + request.getServerName() + ":" + request.getServerPort() + request.getContextPath() + "/" %>">
        <title><fmt:message key="report.GenerateLetters.title"/></title>
        <!-- i18n -->

        <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/Oscar.js"></script>
        <link rel="stylesheet" type="text/css"
              href="<%= request.getContextPath() %>/share/css/OscarStandardLayout.css">
        <link rel="stylesheet" type="text/css" media="all"
              href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1">

        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>
        <script type="text/javascript"
                src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>
        <!-- Prototype.js removed — using vanilla JS (Phase 1c migration) -->

        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>

        <SCRIPT type="text/javascript">

            function showHideItem(id) {
                if (document.getElementById(id).style.display == 'none')
                    document.getElementById(id).style.display = '';
                else
                    document.getElementById(id).style.display = 'none';
            }

            function showItem(id) {
                document.getElementById(id).style.display = '';
            }

            function hideItem(id) {
                document.getElementById(id).style.display = 'none';
            }

            function showHideNextDate(id, nextDate, neverWarn) {
                if (document.getElementById(id).style.display == 'none') {
                    showItem(id);
                } else {
                    hideItem(id);
                    document.getElementById(nextDate).value = "";
                    document.getElementById(neverWarn).checked = false;

                }
            }

            function disableifchecked(ele, nextDate) {
                if (ele.checked == true) {
                    document.getElementById(nextDate).disabled = true;
                } else {
                    document.getElementById(nextDate).disabled = false;
                }
            }

        </SCRIPT>


        <script type="text/javascript">


            //Function sends AJAX request to action
            function completedProcedure(idval, followUpType, procedure, demographic) {
                var comment = prompt("<fmt:message key='report.GenerateLetters.prompt.addComment'/>", '');
                if (comment != null) {
                    var params = new URLSearchParams({
                        id: idval, followupType: followUpType, followupValue: procedure,
                        demos: demographic, message: comment
                    }).toString();
                    var url = "<%=request.getContextPath()%>/oscarMeasurement/AddShortMeasurement";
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
                        body: params
                    })
                    .then(function(response) { return response.text(); })
                    .then(function(responseText) { followUp(responseText); });
                }
                return false;
            }

            function followUp(responseText) {
                var hash = {};
                responseText.split('&').forEach(function(pair) {
                    var parts = pair.split('=');
                    if (parts.length === 2) {
                        hash[decodeURIComponent(parts[0])] = decodeURIComponent(parts[1]);
                    }
                });
                var lastFollowupTD = document.getElementById(hash['id'] + 'lastFollowup');
                var nextProcedureTD = document.getElementById(hash['id'] + 'nextSuggestedProcedure');
                if (nextProcedureTD) nextProcedureTD.textContent = "----";
                if (lastFollowupTD) lastFollowupTD.textContent = hash['followupValue'] + " " + hash['Date'];
            }
        </script>


        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>

        <style type="text/css" media="print">
            .MainTable {
                display: none;
            }

            .hiddenInPrint {
                display: none;
            }

            .shownInPrint {
                display: block;
            }
        </style>


    </head>

    <body class="BodyStyle" vlink="#0000FF">
    <!--  -->
    <table class="MainTable" id="scrollNumber1">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn" width="100"><fmt:message key="report.GenerateLetters.header.report"/></td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td><fmt:message key="report.GenerateLetters.chooseLetter"/></td>
                        <td>
                            <% if (PatientLetterTemplateAccess.canManage(SpringUtils.getBean(SecurityInfoManager.class),
                                    LoggedInInfo.getLoggedInInfoFromSession(request))) { %>
                            &nbsp; <a href="${pageContext.request.contextPath}/report/ViewManageLetters"><fmt:message key="report.GenerateLetters.manage"/></a>
                            <% } %>
                        </td>
                        <td style="text-align: right">
                            <a
                                    href="<%=request.getContextPath()%>/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                                    href="<%=request.getContextPath()%>/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn" valign="top">&nbsp;</td>
            <td valign="top" class="MainTableRightColumn"><form
                    action="${pageContext.request.contextPath}/report/GenerateLetters" method="POST"
                    id="listDemographic" onsubmit="return hasSelectedPatient()">

                <%-- Set by GenerateLetters / GenerateEnvelopes when the submission named no printable patient. --%>
                <% if (Boolean.TRUE.equals(request.getAttribute("noPatientsSelected"))) { %>
                <div id="noPatientsSelected" role="alert" style="color:#b00020; font-weight:bold; margin-bottom:6px;">
                    <fmt:message key="report.GenerateLetters.noPatientsSelected"/>
                </div>
                <% } %>
                <% if (Boolean.TRUE.equals(request.getAttribute("envelopeGenerationFailed"))) { %>
                <div id="envelopeGenerationFailed" class="alert alert-danger" role="alert"><fmt:message key="report.GenerateLetters.envelopeFailed"/></div>
                <% } %>
                <% if (Boolean.TRUE.equals(request.getAttribute("letterGenerationFailed"))) { %>
                <div id="letterGenerationFailed" class="alert alert-danger" role="alert"><fmt:message key="report.GenerateLetters.generationFailed"/></div>
                <% } %>
                <% if (Boolean.TRUE.equals(request.getAttribute("letterGenerationUncertain"))) { %>
                <div id="letterGenerationUncertain" class="alert alert-danger" role="alert"><fmt:message key="report.GenerateLetters.generationUncertain"/></div>
                <% } %>
                <% if (Boolean.TRUE.equals(request.getAttribute("letterSelectionIncomplete"))) { %>
                <div id="letterSelectionIncomplete" class="alert alert-danger" role="alert"><fmt:message key="report.GenerateLetters.selectionIncomplete"/></div>
                <% } %>
                <%
                    ManageLetters mLetter = new ManageLetters();
                    ArrayList list = mLetter.getActiveReportList();
                    ArrayList usableList = new ArrayList();
                    for (int i = 0; i < list.size(); i++) {
                        Hashtable candidate = (Hashtable) list.get(i);
                        if (Boolean.TRUE.equals(candidate.get("usable"))) {
                            usableList.add(candidate);
                        }
                    }

                    if (usableList.size() > 0) {%>


                <div><fmt:message key="report.GenerateLetters.selectLetter"/> <select name="reportLetter">
                    <%
                        for (int i = 0; i < usableList.size(); i++) {
                            Hashtable h = (Hashtable) usableList.get(i);
                    %>
                    <option value="<carlos:encode value='<%= String.valueOf(h.get("ID")) %>' context="htmlAttribute"/>"><carlos:encode value='<%= String.valueOf(h.get("report_name")) %>' context="html"/>
                    </option>
                    <%}%>
                </select> <%
                    //MARK IN MEASUREMENTS????
                    String followUpType = request.getParameter("followupType");//"FLUF";
                    String followUpValue = request.getParameter("followupValue"); //"L1";
                    String comment = request.getParameter("message");
                    if (followUpType != null && followUpValue != null) { %>
                    <fmt:message key="report.GenerateLetters.markInPatientRecords"/> <input type="checkbox" name="addFollowUp"
                                                     value="ON" checked/> <input type="hidden" name="followupType"
                                                                                 value="<carlos:encode value='<%= followUpType %>' context="htmlAttribute"/>"/> <input
                            type="hidden"
                            name="followupValue" value="<carlos:encode value='<%= followUpValue %>' context="htmlAttribute"/>"/> <%}%>
                </div>

                <input type="submit" value="<fmt:message key='report.GenerateLetters.btnGenerateLetters'/>"/>


                <%} else {%>
                <div><fmt:message key="report.GenerateLetters.noReportsLoaded"/></div>

                <%}%>
                <input type="button" value="<fmt:message key='report.GenerateLetters.btnGenerateEnvelopes'/>"
                       onclick="javascript:genEnvelopes('listDemographic')"/>


                <%if (demos != null) {%>
                <table>

                    <% DemographicNameAgeString deName = DemographicNameAgeString.getInstance();
                        for (int i = 0; i < demos.length; i++) {
                            Map<String, String> h = deName.getNameAgeSexHashtable(LoggedInInfo.getLoggedInInfoFromSession(request), demos[i]);
                            if (h.isEmpty()) continue;
                    %>
                    <tr>
                        <td><%=i + 1%>
                        </td>
                        <td><input type="checkbox" name="demos" value="<carlos:encode value='<%= demos[i] %>' context="htmlAttribute"/>"
                                   checked/></td>
					<td><carlos:encode value='<%= h.get("lastName") %>' context="html"/>, <carlos:encode value='<%= h.get("firstName") %>' context="html"/></td>
					<td><carlos:encode value='<%= h.get("sex") %>' context="html"/></td>
					<td><carlos:encode value='<%= h.get("age") %>' context="html"/></td>
                    </tr>
                    <%}%>
                </table>
                <%}%>

            </form></td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
            <td class="MainTableBottomRowRightColumn" valign="top">&nbsp;</td>
        </tr>
    </table>

    <div>
        <%
            // if ( firstLetter.size() > 0 ) {
            //    String queryStr = getUrlParamList(firstLetter, "demo");
            //
            //&message=<%=java.net.URLEncoder.encode("Letter 1 Reminder Letter sent for :" + request.getAttribute("prevType"), StandardCharsets.UTF_8)
            //&followupType=
            //&followupValue=L1
    %>
    </div>

    <fmt:message key="report.GenerateLetters.noPatientsSelected" var="noPatientsSelectedMessage"/>
    <script type="text/javascript">
        // Calendar.setup( { inputField : "asofDate", ifFormat : "%Y-%m-%d", showsTime :false, button : "date", singleClick : true, step : 1 } );
        // Unchecked boxes are not submitted, so a round trip with nothing selected would come back
        // without the patient list. Catch it here; the actions still reject it server-side.
        function hasSelectedPatient() {
            if (document.querySelector('#listDemographic input[name="demos"]:checked')) {
                return true;
            }
            alert("${carlos:forJavaScript(noPatientsSelectedMessage)}");
            return false;
        }

        function genEnvelopes(form) {
            if (!hasSelectedPatient()) {
                return;
            }
            var formEl = document.getElementById('listDemographic');
            var formData = new FormData(formEl);
            // Envelopes are a GET download; keep the CSRFGuard token out of the URL, history and logs.
            formData.delete('CSRF-TOKEN');
            window.location = "<%=request.getContextPath()%>/report/GenerateEnvelopes?" + new URLSearchParams(formData).toString();
        }

    </script>

    </body>
</html>

<%!
    String getUrlParamList(ArrayList list, String paramName) {
        String queryStr = "";
        for (int i = 0; i < list.size(); i++) {
            String demo = (String) list.get(i);
            if (i == 0) {
                queryStr += paramName + "=" + demo;
            } else {
                queryStr += "&" + paramName + "=" + demo;
            }
        }
        return queryStr;
    }
%>
