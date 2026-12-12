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
  Purpose: Render the provider visit-report controls and report navigation.
  Features: Provider/date selection and submission using the actual visitForm,
  with links for paging through available report entries.
  Parameters: limit1, limit2 and providerview select the view; reportAction,
  xml_vdate and xml_appointment_date carry report selections. Session roles gate access.
  @since 2026-09-17
--%>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed2 = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_report,_admin.reporting" rights="r" reverse="<%=true%>">
    <%authed2 = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_report&type=_admin.reporting");%>
</security:oscarSec>
<%
    if (!authed2) {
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
<%@ page
        import="java.math.*, java.util.*, java.sql.*, io.github.carlos_emr.*" %>

<%@ include file="/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"
       scope="request"/>

<%@ include file="/WEB-INF/jsp/admin/dbconnection.jsp" %>

<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao" %>

<%@page import="io.github.carlos_emr.carlos.commn.dao.ReportProviderDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.ReportProvider" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao" %>

<%@page import="io.github.carlos_emr.carlos.util.ConversionUtils" %>
<%
    ClinicLocationDao clinicLocationDao = (ClinicLocationDao) SpringUtils.getBean(ClinicLocationDao.class);
    ReportProviderDao reportProviderDao = SpringUtils.getBean(ReportProviderDao.class);
    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
    BillingONCHeader1Dao billingOnCHeaderDao = SpringUtils.getBean(BillingONCHeader1Dao.class);
%>
<%
    GregorianCalendar now = new GregorianCalendar();
    int curYear = now.get(Calendar.YEAR);
    int curMonth = (now.get(Calendar.MONTH) + 1);
    int curDay = now.get(Calendar.DAY_OF_MONTH);
    String clinic = "";
    String clinicview = oscarVariables.getProperty("clinic_view");

    String visitLocation = clinicLocationDao.searchVisitLocation(clinicview);
    if (visitLocation != null) {
        clinic = visitLocation;
    }

    int flag = 0, rowCount = 0;
    String reportAction = request.getParameter("reportAction") == null ? "" : request.getParameter("reportAction");
    String xml_vdate = request.getParameter("xml_vdate") == null ? "" : request.getParameter("xml_vdate");
    String xml_appointment_date = request.getParameter("xml_appointment_date") == null ? "" : request.getParameter("xml_appointment_date");
%>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Reports</title>
    <script type="text/javascript">

        function popupPage(height, width, url) {
            window.open(url, "manageProviders", "height=" + height + ",width=" + width + ",scrollbars=yes");

        }
    </script>
    <link rel="stylesheet" href="<%=request.getContextPath() %>/css/fontawesome-all.min.css">
    <link href="<%=request.getContextPath() %>/library/flatpickr/flatpickr.min.css" rel="stylesheet">
    <link rel="stylesheet" href="<%=request.getContextPath() %>/css/report-print.css">
    <script src="<%=request.getContextPath() %>/library/flatpickr/flatpickr.min.js"></script>
</head>
<body>
<div class="d-print-none report-print-hide" style="float:right;">
    <a style="font-size:10px" href="#"
       onclick="popupPage(700,720,'<%= request.getContextPath() %>/oscarReport/ViewManageProvider?action=visitreport')">Manage Visit Report
        Providers</a>
</div>

<div class="pb-2 mt-4 mb-3 border-bottom">
    <h3>
        <fmt:message key="oscarReport.oscarReportVisitControl.title"/>
        <div class="float-end">
            <button name="print" onclick="window.print()" class="btn d-print-none report-print-hide">
                <i class="fa-solid fa-print"></i>
                <fmt:message key="global.btnPrint"/>
            </button>
        </div>
    </h3>
</div>

<form action="${ctx}/oscarReport/ViewOscarReportVisitControl"
      class="card card-body bg-body-tertiary d-print-none report-print-hide" id="visitForm">
    <fieldset>
        <h4>
            <fmt:message key="oscarReport.oscarReportVisitControl.title"/>
            <br> <small>Please select the report type, provider and
            service begin and end dates.</small>
        </h4>
        <div class="mb-3">
            <label class="form-label">Select Report</label>
            <div>
                <div class="form-check form-check-inline">
                    <input class="form-check-input" type="radio" id="reportActionLk"
                           name="reportAction" onClick="toggleDivs();" value="lk"
                        <%=reportAction.equals("lk")?"checked":""%>>
                    <label class="form-check-label" for="reportActionLk"><fmt:message key="oscarReport.oscarReportVisitControl.msgLarryKainReport"/></label>
                </div>
                <div class="form-check form-check-inline">
                    <input class="form-check-input" type="radio" id="reportActionVr"
                           name="reportAction" onClick="toggleDivs();" value="vr"
                        <%=reportAction.equals("vr") || reportAction.equals("")?"checked":""%>>
                    <label class="form-check-label" for="reportActionVr"><fmt:message key="oscarReport.oscarReportVisitControl.msgVisitReport"/></label>
                </div>
            </div>
        </div>
        <div class="mb-3" id="providerDiv">
            <label class="form-label">Provider</label>

            <div>
                <select id="providerview" name="providerview"
                        <%=reportAction.equals("lk") ? "disabled" : ""%>>
                    <option value="%">
                        <fmt:message key="oscarReport.oscarReportVisitControl.msgSelectProviderAll"/>
                    </option>
                    <%
                        for (ReportProvider rps : reportProviderDao.findByAction("visitreport")) {
                            Provider p = providerDao.getProvider(rps.getProviderNo());
                            if (p.getStatus().equals("1")) {
                    %>
                    <option value="<%=p.getProviderNo()%>"><%=p.getFormattedName()%>
                    </option>
                    <%
                            }
                        }
                    %>
                </select>
            </div>
        </div>

        </div>

        <div class="mb-3">
            <label class="form-label">Service Date Begin</label>
            <div>
                <input type="text" id="xml_vdate" name="xml_vdate"
                       value="<carlos:encode value='<%= xml_vdate %>' context="htmlAttribute"/>">
            </div>
        </div>
        <div class="mb-3">
            <label class="form-label">Service Date End</label>
            <div>

                <input type="text" id="xml_appointment_date"
                       name="xml_appointment_date" value="<carlos:encode value='<%= xml_appointment_date %>' context="htmlAttribute"/>">
            </div>
        </div>
        <div class="mb-3">
            <div>
                <button type="submit" class="btn btn-primary">
                    <fmt:message key="oscarReport.oscarReportVisitControl.btnCreateReport"/>
                </button>
            </div>
        </div>
    </fieldset>
</form>
<%
    if (reportAction.compareTo("") == 0 || reportAction == null) {
%>
<p>&nbsp;</p>
<%
} else {
    // The filter form is hidden in print, so print the criteria it carried.
    // The provider filter only applies to the Visit Report ("vr").
    String printProviderLabel = "All";
    if (reportAction.equals("vr") && providerview != null && !providerview.equals("%") && !providerview.equals("all")) {
        Provider printProvider = providerDao.getProvider(providerview);
        printProviderLabel = printProvider != null ? printProvider.getFormattedName() : providerview;
    }
%>
<div class="report-print-only" id="visitReportPrintCriteria">
    <% if (reportAction.equals("lk")) { %>
    <strong>Larry Kain Report</strong> &mdash;
    <% } else { %>
    <strong>Provider:</strong> <carlos:encode value='<%= printProviderLabel %>' context="html"/> &mdash;
    <% } %>
    <strong>Service dates:</strong>
    <carlos:encode value='<%= xml_vdate.isEmpty() ? "earliest" : xml_vdate %>' context="html"/>
    to
    <carlos:encode value='<%= xml_appointment_date.isEmpty() ? "today" : xml_appointment_date %>' context="html"/>
</div>
<%
    if (reportAction.compareTo("lk") == 0) {
%>
<%@ include file="oscarReportVisit_lk.jspf" %>
<%
    }
    if (reportAction.compareTo("vr") == 0) {
%>
<%@ include file="oscarReportVisit_vr.jspf" %>
<%
        }

    }
%>

<script>
    flatpickr("#xml_vdate", {dateFormat: "Y-m-d", allowInput: true});
    flatpickr("#xml_appointment_date", {dateFormat: "Y-m-d", allowInput: true});

    // The administration shell supplies validation and panel submission.
    // The standalone popup uses the browser's form submission.
    if (typeof window.registerFormSubmit === 'function') {
        const adminJQuery = window.jQuery;
        adminJQuery(document).ready(function () {
            adminJQuery('#visitForm').validate({
                rules: {
                    xml_vdate: {
                        required: false,
                        oscarDate: true
                    },
                    xml_appointment_date: {
                        required: false,
                        oscarDate: true
                    }
                }
            });
        });
        window.registerFormSubmit('visitForm', 'dynamic-content');
    }

    function toggleDivs() {
        if (document.querySelector('input[name=reportAction]:checked').value == 'vr')
            document.getElementById('providerview').disabled = false;
        else
            document.getElementById('providerview').disabled = true;
    }
</script>
</body>
</html>
