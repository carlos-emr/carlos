<%--

    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_search" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_search");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="carlos" prefix="carlos" %>

<%
    String curProvider_no = request.getParameter("provider_no");

    String strOffset = "0";
    String strLimit = "10";
    StringBuilder bufChart = null, bufName = null, bufNo = null, bufDoctorNo = null;

    String keyword = request.getParameter("keyword");
    if (request.getParameter("limit1") != null) strOffset = request.getParameter("limit1");
    if (request.getParameter("limit2") != null) strLimit = request.getParameter("limit2");

    int limit;
    try {
        limit = Integer.parseInt(strLimit);
    } catch (NumberFormatException e) {
        limit = 10;
    }
    int offset;
    try {
        offset = Integer.parseInt(strOffset);
    } catch (NumberFormatException e) {
        offset = 0;
    }
    // Sanitize: replace raw request strings with parsed integer values to prevent XSS
    strLimit = String.valueOf(limit);
    strOffset = String.valueOf(offset);

    boolean caisi = Boolean.valueOf(request.getParameter("caisi")).booleanValue();

    // Validate originalpage to prevent open redirect: must be a relative URL.
    // Note: getParameter() auto-decodes URL-encoded values, so %2F%2F decodes to // and is
    // caught by startsWith("//"). Backslash bypass (/\) is also rejected explicitly.
    String originalpage = request.getParameter("originalpage");
    if (originalpage == null || originalpage.isEmpty() || !originalpage.startsWith("/") || originalpage.startsWith("//") || originalpage.startsWith("/\\")) {
        originalpage = request.getContextPath() + "/appointment/addappointment";
    }

%>

<%@ page import="java.util.*, java.net.*, io.github.carlos_emr.*" %>


<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.DemographicDao" %>

<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ page import="io.github.carlos_emr.Misc" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ page import="io.github.carlos_emr.carlos.providers.ProviderNameResolver" %>

<%
    List<Demographic> demoList = null;
    DemographicDao demographicDao = (DemographicDao) SpringUtils.getBean(DemographicDao.class);

    String[] statusArray = {"IN", "DE", "IC", "ID", "MO", "FI"};
    List<String> statusList = Arrays.asList(statusArray);
    String statusString = "'IN','DE','IC','ID','MO','FI'";

%>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title><fmt:message key="demographic.demographicsearch2apptresults.title"/>(demographicsearch2reportresults)</title>

    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
</head>
<body style="background-color: white; background-attachment: fixed; margin: 0">

<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr class="subject">
        <th><fmt:message key="demographic.demographicsearch2apptresults.patientsRecord"/></th>
    </tr>
</table>
<table border="0" cellpadding="1" cellspacing="0" width="100%"
       bgcolor="#CCCCFF">
</table>

<table width="95%" border="0">
    <tr>
        <td align="left"><fmt:message key="demographic.demographicsearch2apptresults.msgKeywords"/> <carlos:encode value='<%= StringUtils.noNull(request.getParameter("keyword")) %>' context="html"/>
        </td>
    </tr>
</table>

<script language="JavaScript">

    var fullname = "";
    <%-- RJ 07/10/2006 Need to pass doctor of patient back to referrer --%>

    function addName(demographic_no, lastname, firstname, chartno, messageID, doctorNo) {
        fullname = decodeURIComponent(lastname) + "," + decodeURIComponent(firstname);
        const form = document.forms.namedItem("addform");
        form.action = "<carlos:encode value='<%= originalpage %>' context="javaScript"/>";
        form.elements.namedItem("demographic_no").value = demographic_no;
        form.elements.namedItem("chart_no").value = decodeURIComponent(chartno);
        form.elements.namedItem("demographicNoParam").value = demographic_no;
        form.elements.namedItem("firstNameParam").value = decodeURIComponent(firstname);
        form.elements.namedItem("lastNameParam").value = decodeURIComponent(lastname);
        form.submit();
        return true;
    }

    <%if(caisi) {%>

    function addNameCaisi(demographic_no, lastname, firstname, chartno, messageID) {
        fullname = decodeURIComponent(lastname) + "," + decodeURIComponent(firstname);
        if (opener.document['<carlos:encode value='<%= StringUtils.noNull(request.getParameter("formName")) %>' context="javaScriptBlock"/>'] != null) {
            if (opener.document['<carlos:encode value='<%= StringUtils.noNull(request.getParameter("formName")) %>' context="javaScriptBlock"/>'].
            elements['<carlos:encode value='<%= StringUtils.noNull(request.getParameter("elementName")) %>' context="javaScriptBlock"/>'] != null
        )
            opener.document
        ['<carlos:encode value='<%= StringUtils.noNull(request.getParameter("formName")) %>' context="javaScriptBlock"/>'].
            elements['<carlos:encode value='<%= StringUtils.noNull(request.getParameter("elementName")) %>' context="javaScriptBlock"/>'].value = fullname;
            if (opener.document['<carlos:encode value='<%= StringUtils.noNull(request.getParameter("formName")) %>' context="javaScriptBlock"/>'].
            elements['<carlos:encode value='<%= StringUtils.noNull(request.getParameter("elementId")) %>' context="javaScriptBlock"/>'] != null
        )
            opener.document
        ['<carlos:encode value='<%= StringUtils.noNull(request.getParameter("formName")) %>' context="javaScriptBlock"/>'].
            elements['<carlos:encode value='<%= StringUtils.noNull(request.getParameter("elementId")) %>' context="javaScriptBlock"/>'].value = demographic_no;
        }
        self.close();
    }

    <%}%>
</SCRIPT>

<CENTER>
    <form method="post" name="addform" action="<%= request.getContextPath() %>/appointment/addappointment">
<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
<input type="hidden" name="demographic_no" value=""/>
<input type="hidden" name="chart_no" value=""/>
<input type="hidden" name="demographicNoParam" value=""/>
<input type="hidden" name="firstNameParam" value=""/>
<input type="hidden" name="lastNameParam" value=""/>

    <table width="100%" border="0" cellpadding="0" cellspacing="1" bgcolor="#C0C0C0">
            <tr class="title">
                <TH width="20%"><b><fmt:message key="demographic.demographicsearch2apptresults.demographicId"/></b></TH>
                <TH width="20%"><b><fmt:message key="demographic.demographicsearch2apptresults.lastName"/></b></TH>
                <TH width="20%"><b><fmt:message key="demographic.demographicsearch2apptresults.firstName"/></b></TH>
                <TH width="5%"><b><fmt:message key="demographic.demographicsearch2apptresults.age"/></b></TH>
                <TH width="10%"><b><fmt:message key="demographic.demographicsearch2apptresults.rosterStatus"/></b></TH>
                <TH width="5%"><b><fmt:message key="demographic.demographicsearch2apptresults.sex"/></B></TH>
                <TH width="10%"><b><fmt:message key="demographic.demographicsearch2apptresults.DOB"/></B></TH>
                <TH width="10%"><b><fmt:message key="demographic.demographicsearch2apptresults.doctor"/></B></TH>
            </tr>

            <%

                boolean toggleLine = false;
                int nItems = 0;
                int fetched = 0;

                demoList = demographicDao.searchDemographicByNameAndNotStatus(keyword, statusList, limit, offset, curProvider_no, true);



                if (demoList == null) {
                    out.println("failed!!!");
                } else {

                    ProviderNameResolver providerNames = ProviderNameResolver.forPage(request);
                    fetched = demoList.size();
                    java.util.Set<Integer> allowedPatients = io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver.fromSpring()
                            .filterAllowedDemographics(io.github.carlos_emr.carlos.utility.LoggedInInfo.getLoggedInInfoFromSession(request),
                                    demoList.stream().map(Demographic::getDemographicNo).toList());
                    for (Demographic demo : demoList) {
                        if (!allowedPatients.contains(demo.getDemographicNo())) continue;

                        toggleLine = !toggleLine;
                        nItems++;


                        String bgColor = toggleLine ? "#EEEEFF" : "white";
            %>
            <c:set var="__enc_1"><carlos:encode value='<%= StringUtils.noNull(demo.getLastName()) %>' context="uriComponent"/></c:set>
            <c:set var="__enc_2"><carlos:encode value='<%= StringUtils.noNull(demo.getFirstName()) %>' context="uriComponent"/></c:set>
            <c:set var="__enc_3"><carlos:encode value='<%= StringUtils.noNull(demo.getChartNo()) %>' context="uriComponent"/></c:set>

            <tr bgcolor="<%=bgColor%>" align="center"
                onMouseOver="this.style.cursor='hand';this.style.backgroundColor='pink';"
                onMouseout="this.style.backgroundColor='<%=bgColor%>';"
                onClick="<% if(caisi) { out.print("addNameCaisi");}
						else { out.print("addName");} %>('<%=demo.getDemographicNo()%>','<carlos:encode value='${__enc_1}' context="javaScriptAttribute"/>','<carlos:encode value='${__enc_2}' context="javaScriptAttribute"/>','<carlos:encode value='${__enc_3}' context="javaScriptAttribute"/>','<carlos:encode value='<%= StringUtils.noNull(request.getParameter("messageId")) %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= StringUtils.noNull(demo.getProviderNo()) %>' context="javaScriptAttribute"/>')">

                <c:set var="__enc_4"><carlos:encode value='<%= StringUtils.noNull(demo.getLastName()) %>' context="uriComponent"/></c:set>
                <c:set var="__enc_5"><carlos:encode value='<%= StringUtils.noNull(demo.getFirstName()) %>' context="uriComponent"/></c:set>
                <c:set var="__enc_6"><carlos:encode value='<%= StringUtils.noNull(demo.getChartNo()) %>' context="uriComponent"/></c:set>
                <td><input type="button" class="mbttn" name="pick_demographic" value="<%=demo.getDemographicNo()%>"
                           onClick="event.stopPropagation(); <% if(caisi) {out.print("addNameCaisi");}
					else { out.print("addName");} %>('<%=demo.getDemographicNo()%>','<carlos:encode value='${__enc_4}' context="javaScriptAttribute"/>','<carlos:encode value='${__enc_5}' context="javaScriptAttribute"/>','<carlos:encode value='${__enc_6}' context="javaScriptAttribute"/>','<carlos:encode value='<%= StringUtils.noNull(request.getParameter("messageId")) %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= StringUtils.noNull(demo.getProviderNo()) %>' context="javaScriptAttribute"/>')">
                </td>
                <td><carlos:encode value='<%= Misc.toUpperLowerCase(demo.getLastName()) %>' context="html"/>
                </td>
                <td><carlos:encode value='<%= Misc.toUpperLowerCase(demo.getFirstName()) %>' context="html"/>
                </td>
                <td><carlos:encode value='<%= demo.getAge() == null ? "" : String.valueOf(demo.getAge()) %>' context="html"/>
                </td>
                <td><carlos:encode value='<%= demo.getRosterStatus() == null ? "" : demo.getRosterStatus() %>' context="html"/>
                </td>
                <td><carlos:encode value='<%= demo.getSex() == null ? "" : demo.getSex() %>' context="html"/>
                </td>
                <td><carlos:encode value='<%= demo.getFormattedDob() == null ? "" : demo.getFormattedDob() %>' context="html"/>
                </td>
                <td><carlos:encode value='<%= providerNames.label(demo.getProviderNo()) %>' context="html"/>
                </td>
            </tr>
            <%
                        bufName = new StringBuilder(demo.getLastName() + "," + demo.getFirstName());
                        bufNo = new StringBuilder(demo.getDemographicNo());
                        bufChart = new StringBuilder(StringUtils.noNull(demo.getChartNo()));
                        bufDoctorNo = new StringBuilder(StringUtils.noNull(demo.getProviderNo()));
                    }
                }
            %>
            <%
                String temp = null;
                for (Enumeration e = request.getParameterNames(); e.hasMoreElements(); ) {
                    temp = e.nextElement().toString();
                    if (temp.equals("keyword") || temp.equals("dboperation") || temp.equals("displaymode") || temp.equals("submit")
                            || temp.equals(org.owasp.csrfguard.CsrfGuard.getInstance().getTokenName())
                            || java.util.Set.of("demographic_no", "chart_no", "demographicNoParam", "firstNameParam", "lastNameParam").contains(temp))
                        continue;
                    out.println("<input type='hidden' name='" + SafeEncode.forHtmlAttribute(temp) + "' value='" + SafeEncode.forHtmlAttribute(StringUtils.noNull(request.getParameter(temp))) + "'>");
                }

                //should close the pipe connected to the database here!!!
            %>
    </table>
    </form>
    <%
        int nLastPage = 0, nNextPage = 0;
        nNextPage = Integer.parseInt(strLimit) + Integer.parseInt(strOffset);
        nLastPage = Integer.parseInt(strOffset) - Integer.parseInt(strLimit);
    %>

    <%
        if (nItems == 0) {
    %>
    <fmt:message key="demographic.search.noResultsWereFound"/>
    <%
        }
        // A page hidden by chart restrictions does not mean a new record is needed.
        if (demoList != null && fetched == 0 && offset == 0) {
    %>
    <form method="post" action="${pageContext.request.contextPath}/demographic/ViewDemographicAddARecordHtm">
<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
<c:forTokens var="searchField" items="search_mode,keyword" delims=",">
        <input type="hidden" name="${carlos:forHtmlAttribute(searchField)}" value="${carlos:forHtmlAttribute(param[searchField])}"/>
    </c:forTokens>
<button type="submit" class="btn btn-link p-0"><fmt:message key="demographic.search.btnCreateNew"/></button>
</form>
 <%
    }
%>


    <form method="post" name="nextform" action="<%= request.getContextPath() %>/demographic/ViewDemographicSearch2ReportResults">
<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
<input type="hidden" name="limit2" value="<%= strLimit %>"/>
        <%
            if (nLastPage >= 0) {
        %> <button type="submit" class="btn btn-secondary" id="prevPageButton" name="limit1" value="<%=nLastPage%>"><fmt:message key="demographic.demographicsearch2apptresults.btnPrevPage"/></button> <%
        }
        if (fetched == Integer.parseInt(strLimit)) {
    %> <button type="submit" class="btn btn-secondary" id="nextPageButton" name="limit1" value="<%=nNextPage%>"><fmt:message key="demographic.demographicsearch2apptresults.btnNextPage"/></button> <%
        }
    %> <%
        for (Enumeration e = request.getParameterNames(); e.hasMoreElements(); ) {
            temp = e.nextElement().toString();
            if (temp.equals("limit1") || temp.equals("limit2") || temp.equals(org.owasp.csrfguard.CsrfGuard.getInstance().getTokenName()) || temp.equals("submit") || temp.equals("chart_no")) continue;
            out.println("<input type='hidden' name='" + SafeEncode.forHtmlAttribute(temp) + "' value='" + SafeEncode.forHtmlAttribute(StringUtils.noNull(request.getParameter(temp))) + "'>");

        }
    %>
    </form>
</CENTER>
<a href="#" onClick="history.go(-1);return false;">
    <img src="<%= request.getContextPath() %>/images/leftarrow.gif" border="0" width="25" height="20" align="absmiddle"> Back
</a>
</body>
</html>
