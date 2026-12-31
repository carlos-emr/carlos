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
<security:oscarSec roleName="<%=roleName$%>" objectName="_report,_admin.reporting" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_report&type=_admin.reporting");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
    boolean showScheduleNav = "1".equals(request.getParameter("scheduleNav"));
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<%@ page import="java.util.List" %>
<%@ page import="io.github.carlos_emr.carlos.report.pageUtil.RptDemographicReport2Form" %>
<%@ page import="io.github.carlos_emr.carlos.report.service.DemographicReportFavouriteService" %>
<%@ page import="io.github.carlos_emr.carlos.report.service.DemographicReportLoader" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%!
    // Helper method to check if a value exists in an array
    private boolean containsValue(String[] array, String value) {
        if (array == null || value == null) return false;
        for (String s : array) {
            if (value.equals(s)) return true;
        }
        return false;
    }

    // Helper to safely get string value with HTML encoding
    private String safeValue(String value) {
        return value == null ? "" : SafeEncode.forHtmlAttribute(value);
    }
%>

<jsp:useBean id="providerBean" class="java.util.Properties" scope="session"/>
<%
    DemographicReportLoader.Choices choices = (DemographicReportLoader.Choices) request.getAttribute("choices");
    @SuppressWarnings("unchecked")
    List<DemographicReportFavouriteService.Favourite> savedQueries =
            (List<DemographicReportFavouriteService.Favourite>) request.getAttribute("savedQueries");
    // The values of the last request or of the saved query, to fill in the form
    RptDemographicReport2Form formBean = (RptDemographicReport2Form) request.getAttribute("formBean");
%>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title>Demographic Report Tool</title>
        <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>
        <% if (showScheduleNav) { %>
        <%-- mainMenu.jsp is included below when reached via the schedule shell; every other
             page that includes it also links topnav.css directly (it is not pulled in by
             global-head.jspf), so without this the top nav renders with browser defaults. --%>
        <link rel="stylesheet" href="<%= request.getContextPath() %>/css/topnav.css">
        <% } %>

        <script type="text/javascript">
            document.addEventListener('DOMContentLoaded', function () {
                document.getElementById('select_demographic_no').addEventListener('change', function () {
                    updateSetBox();
                });
                updateSetBox();

                var backButton = document.getElementById('demographicReportBackButton');
                if (backButton) {
                    backButton.addEventListener('click', function () {
                        try {
                            // This page is reached by same-window navigation from the Report
                            // index (target="_blank" was removed), so history.back() is what
                            // returns to the Report index. window.opener, when set, points at
                            // whatever page originally opened the popup window (e.g. the
                            // schedule shell several steps back) and is only the right target
                            // when there is no same-window history to unwind.
                            if (window.history.length > 1) {
                                window.history.back();
                            } else if (window.opener && !window.opener.closed) {
                                window.opener.location.reload();
                                window.close();
                            } else {
                                // Direct/bookmarked entry: no history, no opener. window.close()
                                // is a no-op here since browsers block scripted close on tabs
                                // they didn't open, so navigate to the Report index instead.
                                window.location.href = '${pageContext.request.contextPath}/report/ViewReportindex';
                            }
                        } catch (e) {
                            window.history.back();
                        }
                    });
                }
            });

            function updateSetBox() {
                var setBox = document.getElementById('submitPatientSet');
                if (setBox) {
                    setBox.style.display = document.getElementById('select_demographic_no').checked ? '' : 'none';
                }
            }

            function checkQuery(form) {
                var ret = false;
                var chks = form.select;
                for (var i = 0; i < chks.length; i++) {
                    if (chks[i].checked) {
                        ret = true;
                        break;
                    }
                }
                if (!ret) alert("Please select at least one field");
                return ret;
            }
        </script>

        <style type="text/css" media="print">
            .searchBox { display: none; }
        </style>
        <style type="text/css">
            #provider {
                margin: 0; padding: 0;
                list-style: none;
            }
            #provider li {
                display: inline-block;
                padding: 4px 6px;
                border: 1px solid #ddd;
                margin: 0 2px 2px 0;
                border-radius: 3px;
                background: #f9f9f9;
                font-size: 12px;
            }
            .section-header {
                font-weight: bold;
                font-size: 14px;
                padding: 6px 10px;
                background: #eee;
                border-bottom: 1px solid #ddd;
                margin-bottom: 8px;
            }
        </style>
    </head>

    <body>
    <% if (showScheduleNav) { %>
        <jsp:include page="/WEB-INF/jsp/provider/mainMenu.jsp"/>
    <% } %>
    <div class="container">
    <div class="searchBox">

        <div style="background:#f5f5f5; padding:8px 15px; border-bottom:1px solid #ddd; margin-bottom:10px; display:flex; align-items:center; justify-content:space-between;">
            <h4 style="margin:0; font-size:18px;">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" viewBox="0 0 16 16" style="vertical-align:text-bottom">
                    <path d="M1 2.5A1.5 1.5 0 0 1 2.5 1h3A1.5 1.5 0 0 1 7 2.5v3A1.5 1.5 0 0 1 5.5 7h-3A1.5 1.5 0 0 1 1 5.5zM2.5 2a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zm6.5.5A1.5 1.5 0 0 1 10.5 1h3A1.5 1.5 0 0 1 15 2.5v3A1.5 1.5 0 0 1 13.5 7h-3A1.5 1.5 0 0 1 9 5.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zM1 10.5A1.5 1.5 0 0 1 2.5 9h3A1.5 1.5 0 0 1 7 10.5v3A1.5 1.5 0 0 1 5.5 15h-3A1.5 1.5 0 0 1 1 13.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5zm6.5.5A1.5 1.5 0 0 1 10.5 9h3a1.5 1.5 0 0 1 1.5 1.5v3a1.5 1.5 0 0 1-1.5 1.5h-3A1.5 1.5 0 0 1 9 13.5zm1.5-.5a.5.5 0 0 0-.5.5v3a.5.5 0 0 0 .5.5h3a.5.5 0 0 0 .5-.5v-3a.5.5 0 0 0-.5-.5z"/>
                </svg>
                &nbsp;Demographic Report Tool
            </h4>
            <% if (!showScheduleNav) { %>
            <%-- Popup-window entry (default nav mode) has no browser chrome to get back with;
                 the schedule-shell case already gets a way back from the included mainMenu.jsp
                 top nav above, so this button only needs to render outside that mode. Its click
                 handler falls back from history, to opener, to a direct Report-index redirect;
                 see the ordering rationale in the DOMContentLoaded handler above. --%>
            <input type="button" name="button" id="demographicReportBackButton" class="btn btn-sm btn-secondary"
                   value="<fmt:message key="global.btnBack"/>"
                   />
            <% } %>
        </div>

        <%-- A form of its own: a saved query brings its columns, so none has to be ticked to load it. --%>
        <form action="${pageContext.request.contextPath}/report/DemographicReportLoadQuery" method="get">
            <% if (showScheduleNav) { %>
            <input type="hidden" name="scheduleNav" value="1">
            <% } %>
            <div style="margin-bottom:10px; padding:5px 10px; background:#fafafa; border:1px solid #eee; border-radius:3px;">
                <select name="savedQuery" id="savedQuery" class="form-select form-select-sm" style="width:auto;display:inline-block">
                    <% for (DemographicReportFavouriteService.Favourite savedQuery : savedQueries) { %>
                    <option value="<carlos:encode value='<%= String.valueOf(savedQuery.id()) %>' context="htmlAttribute"/>"><carlos:encode value='<%= savedQuery.name() %>' context="html"/></option>
                    <%}%>
                </select>
                <input type="submit" value="Load Query" class="btn btn-sm btn-secondary"/>
                <a href="<%= request.getContextPath() %>/oscarReport/ViewManageDemographicQueryFavourites">manage</a>
            </div>
        </form>

        <form action="${pageContext.request.contextPath}/report/DemographicReportRun" method="post" onsubmit="return checkQuery(this);">
            <% if (showScheduleNav) { %>
            <%-- Query submits rebuild the page; keep scheduleNav so the included top bar does not vanish. --%>
            <input type="hidden" name="scheduleNav" value="1">
            <% } %>

            <div class="row">
                <div class="col-md-4">
                    <div class="section-header">Search For</div>
                    <table class="table table-sm table-striped" style="font-size:13px;">
                        <tr>
                            <td><input type="checkbox" name="select" id="select_demographic_no" value="demographic_no" <%= containsValue(formBean.getSelect(), "demographic_no") ? "checked" : "" %>/></td>
                            <td>Demographic #</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_last_name" value="last_name" <%= containsValue(formBean.getSelect(), "last_name") ? "checked" : "" %>/></td>
                            <td>Last Name</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_first_name" value="first_name" <%= containsValue(formBean.getSelect(), "first_name") ? "checked" : "" %>/></td>
                            <td>First Name</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_address" value="address" <%= containsValue(formBean.getSelect(), "address") ? "checked" : "" %>/></td>
                            <td>Address</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_city" value="city" <%= containsValue(formBean.getSelect(), "city") ? "checked" : "" %>/></td>
                            <td>City</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_province" value="province" <%= containsValue(formBean.getSelect(), "province") ? "checked" : "" %>/></td>
                            <td>Province</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_postal_code" value="postal" <%= containsValue(formBean.getSelect(), "postal") ? "checked" : "" %>/></td>
                            <td>Postal Code</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_phone" value="phone" <%= containsValue(formBean.getSelect(), "phone") ? "checked" : "" %>/></td>
                            <td>Phone</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_phone_2" value="phone2" <%= containsValue(formBean.getSelect(), "phone2") ? "checked" : "" %>/></td>
                            <td>Phone 2</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_email" value="email" <%= containsValue(formBean.getSelect(), "email") ? "checked" : "" %>/></td>
                            <td><fmt:message key="oscarReport.oscarReportscpbDemo.msgEmail"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_year_of_birth" value="year_of_birth" <%= containsValue(formBean.getSelect(), "year_of_birth") ? "checked" : "" %>/></td>
                            <td>Year of Birth</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_month_of_birth" value="month_of_birth" <%= containsValue(formBean.getSelect(), "month_of_birth") ? "checked" : "" %>/></td>
                            <td>Month of Birth</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_date_of_birth" value="date_of_birth" <%= containsValue(formBean.getSelect(), "date_of_birth") ? "checked" : "" %>/></td>
                            <td>Date of Birth</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_hin" value="hin" <%= containsValue(formBean.getSelect(), "hin") ? "checked" : "" %>/></td>
                            <td>HIN</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_ver" value="ver" <%= containsValue(formBean.getSelect(), "ver") ? "checked" : "" %>/></td>
                            <td>Version Code</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_roster_status" value="roster_status" <%= containsValue(formBean.getSelect(), "roster_status") ? "checked" : "" %>/></td>
                            <td>Roster Status</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_patient_status" value="patient_status" <%= containsValue(formBean.getSelect(), "patient_status") ? "checked" : "" %>/></td>
                            <td>Patient Status</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_date_joined" value="date_joined" <%= containsValue(formBean.getSelect(), "date_joined") ? "checked" : "" %>/></td>
                            <td>Date Joined</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_chart_no" value="chart_no" <%= containsValue(formBean.getSelect(), "chart_no") ? "checked" : "" %>/></td>
                            <td>Chart #</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_provider_no" value="provider_no" <%= containsValue(formBean.getSelect(), "provider_no") ? "checked" : "" %>/></td>
                            <td>Provider #</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_provider_name" value="provider_name" <%= containsValue(formBean.getSelect(), "provider_name") ? "checked" : "" %>/></td>
                            <td>Provider Name</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_sex" value="sex" <%= containsValue(formBean.getSelect(), "sex") ? "checked" : "" %>/></td>
                            <td>Sex</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_end_date" value="end_date" <%= containsValue(formBean.getSelect(), "end_date") ? "checked" : "" %>/></td>
                            <td>End Date</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_eff_date" value="eff_date" <%= containsValue(formBean.getSelect(), "eff_date") ? "checked" : "" %>/></td>
                            <td>Eff. Date</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_pcn_indicator" value="pcn_indicator" <%= containsValue(formBean.getSelect(), "pcn_indicator") ? "checked" : "" %>/></td>
                            <td>Pcn Indicator</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_hc_type" value="hc_type" <%= containsValue(formBean.getSelect(), "hc_type") ? "checked" : "" %>/></td>
                            <td>Health Card Type</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_hc_renew_date" value="hc_renew_date" <%= containsValue(formBean.getSelect(), "hc_renew_date") ? "checked" : "" %>/></td>
                            <td>HC Renew Date</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_family_doctor" value="family_doctor" <%= containsValue(formBean.getSelect(), "family_doctor") ? "checked" : "" %>/></td>
                            <td>Family Doctor</td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="select" id="select_newsletter" value="newsletter" <%= containsValue(formBean.getSelect(), "newsletter") ? "checked" : "" %>/></td>
                            <td><fmt:message key="oscarReport.oscarReportDemoReport.frmNewsletter"/></td>
                        </tr>
                    </table>

                    <div style="padding:5px 0;">
                        <security:oscarSec roleName="<%=roleName$%>" objectName="_report" rights="w">
                        <input type="text" name="queryName" id="queryName" class="form-control form-control-sm" style="margin-bottom:5px;" placeholder="Query Name" value="<%= safeValue(formBean.getQueryName()) %>"/>
                        </security:oscarSec>
                        <%-- The first button of the form is also the one for the Enter key. --%>
                        <input type="submit" value="Run Query" class="btn btn-sm btn-primary"/>
                        <security:oscarSec roleName="<%=roleName$%>" objectName="_report" rights="w">
                        <input type="submit" value="Save Query" class="btn btn-sm btn-secondary"
                               formaction="${pageContext.request.contextPath}/report/DemographicReportSaveQuery"/>
                        </security:oscarSec>
                    </div>
                    <security:oscarSec roleName="<%=roleName$%>" objectName="_report" rights="w">
                    <span id="submitPatientSet" style="display:block; margin-top:5px;">
                        <input type="submit" value="Run Query And Save to Patient Set" class="btn btn-sm btn-secondary"
                               formaction="${pageContext.request.contextPath}/report/DemographicReportSavePatientSet"/>
                        <input type="text" name="setName" class="form-control form-control-sm" style="width:auto;display:inline-block;margin-top:3px;" placeholder="Set Name" value="<%= safeValue(formBean.getSetName()) %>"/>
                    </span>
                    </security:oscarSec>
                </div>

                <div class="col-md-8">
                    <div class="section-header">Where</div>
                    <table class="table table-sm table-striped" style="font-size:13px;">
                        <tr>
                            <td style="width:120px;">AGE</td>
                            <td>
                                <select name="age" id="age" class="form-select form-select-sm" style="width:auto;display:inline-block">
                                    <option value="0" <%= "0".equals(formBean.getAge()) || formBean.getAge() == null ? "selected" : "" %>>---NO AGE SPECIFIED---</option>
                                    <option value="1" <%= "1".equals(formBean.getAge()) ? "selected" : "" %>>younger than</option>
                                    <option value="2" <%= "2".equals(formBean.getAge()) ? "selected" : "" %>>older than</option>
                                    <option value="3" <%= "3".equals(formBean.getAge()) ? "selected" : "" %>>equal too</option>
                                    <option value="4" <%= "4".equals(formBean.getAge()) ? "selected" : "" %>>ages between</option>
                                </select>
                                <input type="text" name="startYear" size="4" class="form-control form-control-sm" style="width:60px;display:inline-block" value="<%= safeValue(formBean.getStartYear()) %>"/>
                                <input type="text" name="endYear" size="4" class="form-control form-control-sm" style="width:60px;display:inline-block" value="<%= safeValue(formBean.getEndYear()) %>"/>
                            </td>
                        </tr>
                        <tr>
                            <td>Age Style</td>
                            <td>
                                Exact: <input type="radio" name="ageStyle" value="1" <%= "2".equals(formBean.getAgeStyle()) ? "" : "checked" %>/>
                                &nbsp; In the year: <input type="radio" name="ageStyle" value="2" <%= "2".equals(formBean.getAgeStyle()) ? "checked" : "" %>/>
                                &nbsp; As of: <input type="text" name="asofDate" size="9" id="asofDate" class="form-control form-control-sm" style="width:auto;display:inline-block" value="<%= safeValue(formBean.getAsofDate()) %>"/>
                                <a id="date"><img title="Calendar" src="<%= request.getContextPath() %>/images/cal.gif" alt="Calendar" border="0"/></a>
                            </td>
                        </tr>
                        <tr>
                            <td>First Name</td>
                            <td>
                                <input type="text" name="firstName" id="firstName" class="form-control form-control-sm" style="width:auto;display:inline-block" value="<%= safeValue(formBean.getFirstName()) %>"/>
                                &nbsp; Last Name:
                                <input type="text" name="lastName" id="lastName" class="form-control form-control-sm" style="width:auto;display:inline-block" value="<%= safeValue(formBean.getLastName()) %>"/>
                            </td>
                        </tr>
                        <tr>
                            <td>Roster Status</td>
                            <td>
                                <% for (String ros : choices.rosterStatuses()) { %>
                                <label style="display:inline-block; margin-right:8px; font-weight:normal; font-size:12px;">
                                    <input type="checkbox" name="rosterStatus" value="<carlos:encode value='<%= ros %>' context="htmlAttribute"/>" <%= containsValue(formBean.getRosterStatus(), ros) ? "checked" : "" %>/> <carlos:encode value='<%= ros %>' context="html"/>
                                </label>
                                <%}%>
                            </td>
                        </tr>
                        <tr>
                            <td>Sex</td>
                            <td>
                                <select name="sex" id="sex" class="form-select form-select-sm" style="width:auto;display:inline-block">
                                    <option value="0" <%= "0".equals(formBean.getSex()) || formBean.getSex() == null ? "selected" : "" %>>---NO SEX SPECIFIED---</option>
                                    <option value="1" <%= "1".equals(formBean.getSex()) ? "selected" : "" %>>Female</option>
                                    <option value="2" <%= "2".equals(formBean.getSex()) ? "selected" : "" %>>Male</option>
                                </select>
                            </td>
                        </tr>
                        <tr>
                            <td>Provider No</td>
                            <td>
                                <ul id="provider">
                                    <%
                                        for (String pro : choices.providers()) {
                                            if (pro != null && !"".equals(pro)) {
                                    %>
                                    <li><carlos:encode value='<%= providerBean.getProperty(pro, pro) %>' context="html"/>
                                        <input type="checkbox" name="providerNo" value="<carlos:encode value='<%= pro %>' context="htmlAttribute"/>" <%= containsValue(formBean.getProviderNo(), pro) ? "checked" : "" %>/>
                                    </li>
                                    <%
                                            }
                                        }
                                    %>
                                </ul>
                            </td>
                        </tr>
                        <tr>
                            <td>Patient Status</td>
                            <td>
                                <% for (String pat : choices.patientStatuses()) { %>
                                <label style="display:inline-block; margin-right:8px; font-weight:normal; font-size:12px;">
                                    <input type="checkbox" name="patientStatus" value="<carlos:encode value='<%= pat %>' context="htmlAttribute"/>" <%= containsValue(formBean.getPatientStatus(), pat) ? "checked" : "" %>/> <carlos:encode value='<%= pat %>' context="html"/>
                                </label>
                                <%}%>
                            </td>
                        </tr>
                        <tr>
                            <td>Demographic ID(s)</td>
                            <td>
                                <textarea name="demoIds" class="form-control form-control-sm" rows="3" style="width:100%;"><%= formBean.getDemoIds() != null ? SafeEncode.forHtml(formBean.getDemoIds()) : "" %></textarea>
                            </td>
                        </tr>
                        <tr>
                            <td>Order By</td>
                            <td>
                                <select name="orderBy" id="orderBy" class="form-select form-select-sm" style="width:auto;display:inline-block">
                                    <option value="0" <%= "0".equals(formBean.getOrderBy()) || formBean.getOrderBy() == null || formBean.getOrderBy().isEmpty() ? "selected" : "" %>>---NO ORDER---</option>
                                    <option value="Demographic #" <%= "Demographic #".equals(formBean.getOrderBy()) ? "selected" : "" %>>Demographic #</option>
                                    <option value="Last Name" <%= "Last Name".equals(formBean.getOrderBy()) ? "selected" : "" %>>Last Name</option>
                                    <option value="First Name" <%= "First Name".equals(formBean.getOrderBy()) ? "selected" : "" %>>First Name</option>
                                    <option value="Address" <%= "Address".equals(formBean.getOrderBy()) ? "selected" : "" %>>Address</option>
                                    <option value="City" <%= "City".equals(formBean.getOrderBy()) ? "selected" : "" %>>City</option>
                                    <option value="Province" <%= "Province".equals(formBean.getOrderBy()) ? "selected" : "" %>>Province</option>
                                    <option value="Postal Code" <%= "Postal Code".equals(formBean.getOrderBy()) ? "selected" : "" %>>Postal Code</option>
                                    <option value="Phone" <%= "Phone".equals(formBean.getOrderBy()) ? "selected" : "" %>>Phone</option>
                                    <option value="Phone 2" <%= "Phone 2".equals(formBean.getOrderBy()) ? "selected" : "" %>>Phone 2</option>
                                    <option value="Year of Birth" <%= "Year of Birth".equals(formBean.getOrderBy()) ? "selected" : "" %>>Year of Birth</option>
                                    <option value="Month of Birth" <%= "Month of Birth".equals(formBean.getOrderBy()) ? "selected" : "" %>>Month of Birth</option>
                                    <option value="Date of Birth" <%= "Date of Birth".equals(formBean.getOrderBy()) ? "selected" : "" %>>Date of Birth</option>
                                    <option value="HIN" <%= "HIN".equals(formBean.getOrderBy()) ? "selected" : "" %>>HIN</option>
                                    <option value="Version Code" <%= "Version Code".equals(formBean.getOrderBy()) ? "selected" : "" %>>Version Code</option>
                                    <option value="Roster Status" <%= "Roster Status".equals(formBean.getOrderBy()) ? "selected" : "" %>>Roster Status</option>
                                    <option value="Patient Status" <%= "Patient Status".equals(formBean.getOrderBy()) ? "selected" : "" %>>Patient Status</option>
                                    <option value="Date Joined" <%= "Date Joined".equals(formBean.getOrderBy()) ? "selected" : "" %>>Date Joined</option>
                                    <option value="Chart #" <%= "Chart #".equals(formBean.getOrderBy()) ? "selected" : "" %>>Chart #</option>
                                    <option value="Provider #" <%= "Provider #".equals(formBean.getOrderBy()) ? "selected" : "" %>>Provider #</option>
                                    <option value="Sex" <%= "Sex".equals(formBean.getOrderBy()) ? "selected" : "" %>>Sex</option>
                                    <option value="End Date" <%= "End Date".equals(formBean.getOrderBy()) ? "selected" : "" %>>End Date</option>
                                    <option value="Eff. Date" <%= "Eff. Date".equals(formBean.getOrderBy()) ? "selected" : "" %>>Eff. Date</option>
                                    <option value="Pcn indicator" <%= "Pcn indicator".equals(formBean.getOrderBy()) ? "selected" : "" %>>Pcn indicator</option>
                                    <option value="HC Type" <%= "HC Type".equals(formBean.getOrderBy()) ? "selected" : "" %>>HC Type</option>
                                    <option value="HC Renew Date" <%= "HC Renew Date".equals(formBean.getOrderBy()) ? "selected" : "" %>>HC Renew Date</option>
                                    <option value="Family Doctor" <%= "Family Doctor".equals(formBean.getOrderBy()) ? "selected" : "" %>>Family Doctor</option>
                                    <option value="Random" <%= "Random".equals(formBean.getOrderBy()) ? "selected" : "" %>>Random</option>
                                </select>
                            </td>
                        </tr>
                        <tr>
                            <td>Limit Results to</td>
                            <td>
                                <select name="resultNum" id="resultNum" class="form-select form-select-sm" style="width:auto;display:inline-block">
                                    <option value="0" <%= "0".equals(formBean.getResultNum()) || formBean.getResultNum() == null || formBean.getResultNum().isEmpty() ? "selected" : "" %>>---NO LIMIT---</option>
                                    <option value="10" <%= "10".equals(formBean.getResultNum()) ? "selected" : "" %>>10</option>
                                    <option value="50" <%= "50".equals(formBean.getResultNum()) ? "selected" : "" %>>50</option>
                                    <option value="100" <%= "100".equals(formBean.getResultNum()) ? "selected" : "" %>>100</option>
                                    <option value="150" <%= "150".equals(formBean.getResultNum()) ? "selected" : "" %>>150</option>
                                    <option value="200" <%= "200".equals(formBean.getResultNum()) ? "selected" : "" %>>200</option>
                                    <option value="250" <%= "250".equals(formBean.getResultNum()) ? "selected" : "" %>>250</option>
                                    <option value="300" <%= "300".equals(formBean.getResultNum()) ? "selected" : "" %>>300</option>
                                </select>
                            </td>
                        </tr>
                    </table>
                </div>
            </div>
        </form>

    <%
        @SuppressWarnings("unchecked") List<String> titles = (List<String>) request.getAttribute("titles");
        @SuppressWarnings("unchecked") List<List<String>> rows = (List<List<String>>) request.getAttribute("rows");
        if (rows != null) {
    %>
        <div style="margin-top:15px;">
            <div class="section-header">Search Returned: <%=rows.size()%> Results</div>
            <table class="table table-sm table-striped table-bordered" style="font-size:13px;">
                <tr>
                    <%for (String title : titles) {%>
                    <th><carlos:encode value='<%= title %>' context="html"/></th>
                    <%}%>
                </tr>
                <% for (List<String> row : rows) { %>
                <tr>
                    <%
                        for (String str : row) {
                            boolean isEmpty = (str == null || str.equals(""));
                    %>
                    <td><%= isEmpty ? "&nbsp;" : SafeEncode.forHtml(str) %></td>
                    <%}%>
                </tr>
                <%}%>
            </table>
        </div>
    <%}%>

    </div>
    </div>

    <script type="text/javascript">
        Calendar.setup({
            inputField: "asofDate",
            ifFormat: "%Y-%m-%d",
            showsTime: false,
            button: "date",
            singleClick: true,
            step: 1
        });
    </script>
    </body>
</html>
