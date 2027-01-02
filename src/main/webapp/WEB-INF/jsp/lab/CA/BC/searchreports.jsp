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

<%@ page import="io.github.carlos_emr.carlos.utility.ScreenInput" %>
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

<%@page import="java.util.List" %>
<%@page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%@page import="java.util.Date" %>
<%@page import="io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>

<%@ page import="io.github.carlos_emr.Misc" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%
    if (!io.github.carlos_emr.CarlosProperties.getInstance().isBritishColumbiaBillingRegion()) {
        ScreenInput.badRequest(response, out, "PathNET reports require a BC installation.");
        return;
    }
    Hl7LinkDao dao = SpringUtils.getBean(Hl7LinkDao.class);

    String startParam = Misc.check(request.getParameter("start"), "").trim();
    String endParam = Misc.check(request.getParameter("end"), "").trim();
    Date start = ConversionUtils.fromDateString(startParam);
    Date end = ConversionUtils.fromDateString(endParam);

    String provider_no = Misc.check(request.getParameter("provider_no"), "");
    String orderby = Misc.check(request.getParameter("orderby"), "pid_id");

    String command = Misc.check(request.getParameter("cmd_search"), "");

    String url = request.getContextPath() + "/lab/CA/BC/ViewSearchReports?cmd_search=search&provider_no="
            + SafeEncode.forUriComponent(provider_no);
    if (!startParam.isEmpty()) {
        url += "&start=" + SafeEncode.forUriComponent(startParam);
    }
    if (!endParam.isEmpty()) {
        url += "&end=" + SafeEncode.forUriComponent(endParam);
    }
%>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title>CARLOS PathNET - Search Lab Reports</title>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/share/css/oscar.css">
    <script language="JavaScript">
        var labReport;

        function PopupLab(pid) {
            labReport = window.open('<%= request.getContextPath() %>/lab/CA/BC/ViewReport?pid=' + encodeURIComponent(pid), 'LabSearchReport', 'height=500,width=900,scrollbars=1,toolbar=0,status=1,menubar=0,location=0,directories=0,resizable=1');
            if (labReport) {
                labReport.focus();
            }
        }
    </script>
</head>
<body>
<form action="<%= request.getContextPath() %>/lab/CA/BC/ViewSearchReports" method="post">
    <table width="100%" class="DarkBG">
        <tr>
            <td height="40" width="25"></td>
            <td width="50%" align="left"><font color="#4D4D4D"><b><font
                    size="4">oscar<font size="3">PathNET - Search Lab
                Reports</font></font></b></font></td>
            <td class="Text" align="right"><a href="<%= request.getContextPath() %>/lab/CA/BC/ViewIndex">Patient
                Linking</a>&nbsp;
            </td>
        </tr>
    </table>
    <table width="100%">
        <tr bgcolor="E6E6E6">
            <td class="Text"><label for="provider_no">Provider No</label></td>
            <td class="Text"><label for="start">Start Date</label></td>
            <td class="Text"><label for="end">End Date</label></td>
            <td>&nbsp;</td>
        </tr>
        <tr>
            <td class="Text"><select name="provider_no" id="provider_no"
                                     size=1>
                <option value="-APL"
                        <%=(provider_no.equals("-APL") ? "selected" : "")%>>Linked
                    Labs
                </option>
                <option value="-ULL"
                        <%=(provider_no.equals("-ULL") ? "selected" : "")%>>Unlinked
                    Labs
                </option>
                <option value="-UAP"
                        <%=(provider_no.equals("-UAP") ? "selected" : "")%>>Unassigned
                    Patients
                </option>

                <%

                    for (Object[] o : dao.findProvidersWithReports()) {
                        String providerNo = o[0] == null ? "" : String.valueOf(o[0]);
                        String lastName = o[1] == null ? "" : String.valueOf(o[1]);
                        String firstName = o[2] == null ? "" : String.valueOf(o[2]);

                        out.println("<option value='" + SafeEncode.forHtmlAttribute(providerNo) + "'" + (providerNo.equals(provider_no) ? "selected" : "") + ">" + SafeEncode.forHtml(lastName) + ", " + SafeEncode.forHtml(firstName) + "</option>");
                    }
                %>
            </select></td>
            <td class="Text"><input id="start" name="start" value="<carlos:encode value='<%= startParam %>' context="htmlAttribute"/>"/></td>
            <td class="Text"><input id="end" name="end" value="<carlos:encode value='<%= endParam %>' context="htmlAttribute"/>"/></td>
            <td class="Text"><input type="submit" name="cmd_search"
                                    value="Search"/></td>
        </tr>
    </table>
</form>
<table width="100%">
    <tr>
        <td class="Header" nowrap><a href="<carlos:encode value='<%= url %>' context="htmlAttribute"/>">Lab Id</a></td>
        <td class="Header" nowrap><a
                href="<carlos:encode value='<%= url + "&orderby=patient_name" %>' context="htmlAttribute"/>">Patient Name</a></td>
        <td class="Header" nowrap><a
                href="<carlos:encode value='<%= url + "&orderby=ordering_provider" %>' context="htmlAttribute"/>">Ordering Provider</a></td>
        <td class="Header" nowrap><a
                href="<carlos:encode value='<%= url + "&orderby=result_copies_to" %>' context="htmlAttribute"/>">Result Copies To</a></td>
        <td class="Header" nowrap><a href="<carlos:encode value='<%= url + "&orderby=status" %>' context="htmlAttribute"/>">Status</a></td>
        <td class="Header" nowrap><a
                href="<carlos:encode value='<%= url + "&orderby=signed_on" %>' context="htmlAttribute"/>">Signed</a></td>
        <td class="Header" nowrap><a
                href="<carlos:encode value='<%= url + "&orderby=last_name" %>' context="htmlAttribute"/>">Signing Provider</a></td>
        <td class="Header" nowrap><a
                href="<carlos:encode value='<%= url + "&orderby=date_time" %>' context="htmlAttribute"/>">Date Received</a></td>
    </tr>
    <%
        if (command != null) {
            List<Object[]> reports = dao.findReports(start, end, provider_no, orderby, command);

            boolean other = true;
            for (Object[] o : reports) {
                String pid_id = o[0] == null ? "" : String.valueOf(o[0]);
                String patient_name = o[1] == null ? "" : String.valueOf(o[1]);
                String ordering_provider = o[2] == null ? "" : String.valueOf(o[2]);
                String result_copies_to = o[3] == null ? "" : String.valueOf(o[3]);
                String status = o[4] == null ? null : String.valueOf(o[4]);
                String signed_on = o[5] == null ? "" : String.valueOf(o[5]);
                String last_name = o[6] == null ? "" : String.valueOf(o[6]);
                String first_name = o[7] == null ? "" : String.valueOf(o[7]);
                String date_time = o[8] == null ? "" : o[8].toString();
    %>
    <tr class="<%=(other? "LightBG" : "WhiteBG")%>">
        <td class="Text"><a href="<%= request.getContextPath() %>/lab/CA/BC/ViewSearchReports"
                            onclick="PopupLab('<carlos:encode value='<%= pid_id %>' context="javaScriptAttribute"/>'); return false;"><carlos:encode value='<%= pid_id %>' context="html"/>
        </a></td>
        <td class="Text" nowrap><carlos:encode value='<%= Misc.check(patient_name, "") %>' context="html"/>
        </td>
        <td class="Text" nowrap><%=SafeEncode.forHtml(Misc.check(ordering_provider, "")).replaceAll("~", ",<br/>")%>
        </td>
        <td class="Text"><%=SafeEncode.forHtml(Misc.check(result_copies_to, "")).replaceAll("~", ",<br/>")%>
        </td>
        <td class="Text" nowrap>
            <%
                if (status != null && !status.isEmpty()) {
                    switch (status.charAt(0)) {
                        case 'S':
                            out.print("Signed");
                            break;
                        case 'P':
                            out.print("Pending");
                            break;
                        case 'A':
                            out.print("Assigned");
                            break;
                        case 'N':
                            out.print("New");
                            break;
                    }
                }
            %>
        </td>
        <td class="Text" nowrap>
            <%
                String signed = Misc.check(signed_on, "");
                out.print(SafeEncode.forHtml((signed.indexOf(" ") > -1) ? signed.substring(0, signed.indexOf(" ")) : signed));
            %>
        </td>
        <td class="Text"
            nowrap><%=((last_name != null && !last_name.equals("")) ? SafeEncode.forHtml(Misc.check(last_name, "")) + ", " + SafeEncode.forHtml(Misc.check(first_name, "")) : "&nbsp;")%>
        </td>
        <td class="Text" style="white-space:nowrap"><carlos:encode value='<%= date_time.contains(" ") ? date_time.substring(0, date_time.indexOf(" ")) : date_time %>' context="html"/>
        </td>
    </tr>
    <%
                other = !other;
            }
        }
    %>
</table>
</body>
</html>
