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
    billingReportControl.jsp - British Columbia billing report selection and results.
    Features: provider/date filters and independent, default-off No-Show and
    Cancelled opt-ins for unbilled appointments. Lowercase custom statuses remain eligible.
    Request parameters: reportAction, providerview, xml_vdate, xml_appointment_date,
    includeNoShow and includeCancelled. Each status opt-in requires one true value;
    missing or repeated values preserve the exclusion default.
    @since 2026-09-26 (status opt-ins)
--%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>


<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_report,_admin.reporting,_admin" rights="r"
                   reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_report&type=_admin.reporting&type=_admin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%
    String user_no = (String) session.getAttribute("user");
    int nItems = 0;
    String strLimit1 = "0";
    String strLimit2 = "5";
    if (request.getParameter("limit1") != null) strLimit1 = request.getParameter("limit1");
    if (request.getParameter("limit2") != null) strLimit2 = request.getParameter("limit2");
    String providerview = request.getParameter("providerview") == null ? "all" : request.getParameter("providerview");
%>
<% java.util.Properties oscarVariables = CarlosProperties.getInstance(); %>
<%@ page import="java.math.*,java.util.*, java.sql.*, io.github.carlos_emr.*, java.net.*" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>

<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ReportProviderDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.projection.ReporterRow" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Billing" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.BillingDao" %>
<%@ page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%@ page import="io.github.carlos_emr.carlos.billing.CA.model.BillingDetail" %>
<%@ page import="io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Appointment" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.report.UnbilledReportStatusParameters" %>
<%
    ReportProviderDao reportProviderDao = SpringUtils.getBean(ReportProviderDao.class);
    BillingDao billingDao = SpringUtils.getBean(BillingDao.class);
    BillingDetailDao billingDetailDao = SpringUtils.getBean(BillingDetailDao.class);
    OscarAppointmentDao appointmentDao = SpringUtils.getBean(OscarAppointmentDao.class);
%>
<%
    GregorianCalendar now = new GregorianCalendar();
    int curYear = now.get(Calendar.YEAR);
    int curMonth = (now.get(Calendar.MONTH) + 1);
    int curDay = now.get(Calendar.DAY_OF_MONTH);
%>
<%
    int flag = 0, rowCount = 0;
    String reportAction = request.getParameter("reportAction") == null ? "" : request.getParameter("reportAction");
    String xml_vdate = request.getParameter("xml_vdate") == null ? "" : request.getParameter("xml_vdate");
    String xml_appointment_date = request.getParameter("xml_appointment_date") == null ? "" : request.getParameter("xml_appointment_date");
%>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <script type="text/javascript" src="<%= request.getContextPath() %>/share/javascript/carlosCsrfForm.js"></script>
    <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
    <title>Billing Report</title>

    <script language="JavaScript">
        <!--

        function selectprovider(s) {
            if (self.location.href.lastIndexOf("&providerview=") > 0) a = self.location.href.substring(0, self.location.href.lastIndexOf("&providerview="));
            else a = self.location.href;
            self.location.href = a + "&providerview=" + s.options[s.selectedIndex].value;
        }

        function openBrWindow(theURL, winName, features) { //v2.0
            window.open(theURL, winName, features);
        }

        // The flu report's -B (unbill) link: the delete takes only a form post, so post into the popup
        // (opened in the click so popup blockers allow it); carlosPostForm adds the CSRF token.
        function unbillFluBill(billingNo, billCode) {
            var popup = window.open('', 'unbill_popup', 'height=700,width=720,location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,top=0,left=0');
            carlosPostForm('<%= SafeEncode.forJavaScript(request.getContextPath()) %>/billing/CA/BC/BillingDeleteNoAppt',
                {billing_no: billingNo, billCode: billCode, hotclick: '0'}, {target: 'unbill_popup', popup: popup});
        }

        function refresh() {
            history.go(0);

        }

        //-->
    </script>


</head>

<body bgcolor="#FFFFFF" text="#000000" leftmargin="0" rightmargin="0"
      topmargin="10">
<table width="100%" border="0" cellspacing="0" cellpadding="0">
    <tr bgcolor="#FFFFFF">
        <div align="right"><a href=#
                              onClick="popupPage(700,720,'<%= request.getContextPath() %>/oscarReport/ViewManageProvider?action=billingreport'); return false;"><span
                style="font-family: Arial, Helvetica, sans-serif; font-size: xx-small">Manage Provider
            List </span></a></div>
    </tr>
</table>
<table width="100%" border="0" cellspacing="0" cellpadding="0">
    <tr bgcolor="#000000">
        <td height="40" width="10%"></td>
        <td width="90%" align="left">
            <p><font face="Verdana, Arial, Helvetica, sans-serif"
                     color="#FFFFFF"><b><font
                    face="Arial, Helvetica, sans-serif" size="4">oscar<font
                    size="3">Billing</font></font></b></font></p>
        </td>
    </tr>
</table>

<table width="100%" border="0" bgcolor="#EEEEFF">
    <form name="serviceform" method="get" action="<%= request.getContextPath() %>/billing/CA/BC/ViewBillingReportControl">
        <tr>
            <td width="30%" align="right"><font size="2" color="#333333"
                                                face="Verdana, Arial, Helvetica, sans-serif"> <input
                    type="radio" name="reportAction" id="reportUnbilled" value="unbilled"
                <%=reportAction.equals("unbilled")?"checked":""%>> <label for="reportUnbilled">Unbilled</label> <input
                    type="radio" name="reportAction" id="reportBilled" value="billed"
                <%=reportAction.equals("billed")?"checked":""%>> <label for="reportBilled"><fmt:message key="billing.bc.report.billed"/></label> <input
                    type="radio" name="reportAction" id="reportUnsettled" value="unsettled"
                <%=reportAction.equals("unsettled")?"checked":""%>> <label for="reportUnsettled"><fmt:message key="billing.bc.report.unsettled"/></label></font>
                <!--<input type="radio" name="reportAction" value="billob"  <%=reportAction.equals("billob")?"checked":""%>>
        OB
          <input type="radio" name="reportAction" value="flu" <%=reportAction.equals("flu")?"checked":""%>>
        FLU--></td>
            <td width="50%">
                <div align="right"></div>
                <div align="center"><font
                        face="Verdana, Arial, Helvetica, sans-serif" size="2" color="#333333"><b>Select
                    provider </b></font> <select name="providerview">
                    <% String proFirst = "";
                        String proLast = "";
                        String proOHIP = "";
                        String specialty_code;
                        String billinggroup_no;
                        int Count = 0;
                        for (ReporterRow result : reportProviderDao.search_reportprovider("billingreport")) {
                            proFirst = result.firstName();
                            proLast = result.lastName();
                            proOHIP = result.providerNo();

                    %>
                    <option value="<carlos:encode value='<%= proOHIP %>' context='htmlAttribute'/>"
                            <%=providerview.equals(proOHIP) ? "selected" : ""%>><carlos:encode value="<%= proLast %>" context="html"/>,
                        <carlos:encode value="<%= proFirst %>" context="html"/>
                    </option>
                    <%
                        }

                    %>
                </select></div>
            </td>
            <td width="20%"><font color="#333333" size="2"
                                  face="Verdana, Arial, Helvetica, sans-serif"> <input
                    type="hidden" name="verCode" value="V03"> <input
                    type="submit" name="Submit" value="Create Report"> </font></td>
        </tr>
        <tr>
            <td width="19%">
                <div align="right"><input type='button' name='print'
                                          value='Print' onClick='window.print()'> <font color="#003366"><font
                        face="Arial, Helvetica, sans-serif" size="2"><b> <font
                        color="#333333">Service Date-Range</font></b></font></font></div>
            </td>
            <td width="41%">
                <div align="center"><input type="text" name="xml_vdate"
                                           value="<carlos:encode value='<%= xml_vdate %>' context="htmlAttribute"/>"> <font size="1"
                                                                         face="Arial, Helvetica, sans-serif"><a href="#"
                                                                                                                onClick="openBrWindow('<%= request.getContextPath() %>/billing/CA/BC/ViewBillingCalendarPopup?type=&returnItem=xml_vdate&returnForm=serviceform&year=<%=curYear%>&month=<%=curMonth%>','','width=300,height=300'); return false;">Begin:</a></font>
                </div>
            </td>
            <td width="40%"><input type="text" name="xml_appointment_date"
                                   value="<carlos:encode value='<%= xml_appointment_date %>' context="htmlAttribute"/>"> <font size="1"
                                                                            face="Arial, Helvetica, sans-serif"><a
                    href="#"
                    onClick="openBrWindow('<%= request.getContextPath() %>/billing/CA/BC/ViewBillingCalendarPopup?type=&returnItem=xml_appointment_date&returnForm=serviceform&year=<%=curYear%>&month=<%=curMonth%>','','width=300,height=300'); return false;">End:</a></font>
            </td>
        </tr>
        <tr>
            <%-- Unbilled report only: No-Show / Cancelled visits stay excluded unless
                 opted in (issue #3960; filter UI from open-osp/Open-O PR #134/#186). --%>
            <td style="width:30%;text-align:right;font-size:small;color:#333;font-family:Verdana,Arial,Helvetica,sans-serif">
                <b><fmt:message key="billing.unbilled.label"/>:</b>
                <label><input type="checkbox" name="includeNoShow" value="true"
                    <%= UnbilledReportStatusParameters.includeNoShow(request) ? "checked" : "" %>><fmt:message key="billing.unbilled.includeNoShow"/></label>
                <label><input type="checkbox" name="includeCancelled" value="true"
                    <%= UnbilledReportStatusParameters.includeCancelled(request) ? "checked" : "" %>><fmt:message key="billing.unbilled.includeCancelled"/></label>
            </td>
            <td></td>
            <td></td>
        </tr>
    </form>
</table>
<% if (reportAction.compareTo("") == 0 || reportAction == null) {%>

<p>&nbsp;</p>
<% } else {
    if (reportAction.compareTo("unbilled") == 0) {
%>
<%@ include file="billingReport_unbilled.jspf" %>
<%
} else {
%>
<%
    if (reportAction.compareTo("billed") == 0) {
%>
<%@ include file="billingReport_billed.jspf" %>
<%
} else {
    if (reportAction.compareTo("unsettled") == 0) {
%>
<%@ include file="billingReport_unsettled.jspf" %>
<%
} else {
    if (reportAction.compareTo("billob") == 0) {
%>
<%@ include file="billingReport_billob.jspf" %>
<% } else {
    if (reportAction.compareTo("flu") == 0) {
%>
<%@ include file="billingReport_flu.jspf" %>
<%

                    }
                }
            }
        }
    }
%>


<%}
%>

</body>
</html>
