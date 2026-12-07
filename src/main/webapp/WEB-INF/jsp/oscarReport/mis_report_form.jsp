<!DOCTYPE html>
<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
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

<%@page import="io.github.carlos_emr.carlos.utility.WebUtils" %>
<%@page import="io.github.carlos_emr.carlos.web.MisReportUIBean" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.FunctionalCentreDao" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="java.util.List" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.FunctionalCentre" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="java.util.GregorianCalendar" %>
<%@page import="java.text.DateFormatSymbols" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.model.Program" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.service.ProgramFacilityScopeResolver" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.Set" %>
<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    FunctionalCentreDao functionalCentreDao = (FunctionalCentreDao) SpringUtils.getBean(FunctionalCentreDao.class);
    ProgramDao programDao = (ProgramDao) SpringUtils.getBean(ProgramDao.class);
    ProgramProviderDAO programProviderDAO = SpringUtils.getBean(ProgramProviderDAO.class);

    Integer currentFacilityId = ProgramFacilityScopeResolver.requireCurrentFacilityId(loggedInInfo);
    Set<Integer> authorizedProgramIds = ProgramFacilityScopeResolver.resolveAuthorizedProgramIds(
            loggedInInfo, programProviderDAO, programDao);
    List<FunctionalCentre> functionalCentres = functionalCentreDao.findInUseByFacility(currentFacilityId);
    List<Program> programs = new ArrayList<>();
    for (Program program : programDao.getProgramsByFacilityId(currentFacilityId)) {
        if (ProgramFacilityScopeResolver.isProgramAuthorized(program, currentFacilityId, authorizedProgramIds)) {
            programs.add(program);
        }
    }
%>

<%@ include file="/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.misRpt"/></title>
</head>

<body>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>

<h3><fmt:message key="admin.admin.misRpt"/></h3>

<form action="${ctx}/oscarReport/ViewMisReportForm" class="card card-body bg-body-tertiary" id="misForm">

    <div class="mb-3">
        <label class="form-label">Report By</label>
        <div>
            <div class="form-check form-check-inline">
                <input class="form-check-input"
                        type="radio" id="reportByFn" name="reportBy" value="functionalCentre"
                        checked="checked" onclick="toggleDivs()">
                <label class="form-check-label" for="reportByFn">Functional Centre</label>
            </div>
            <div class="form-check form-check-inline">
                <input class="form-check-input" type="radio" id="reportByPr" name="reportBy"
                       value="programs" onclick="toggleDivs()">
                <label class="form-check-label" for="reportByPr">Programs</label>
            </div>
        </div>
    </div>
    <div class="mb-3">
        <label class="form-label"></label>
        <div>
            <div class="toggleDiv">

                <%if (functionalCentres.size() > 0) {%>
                <select id="functionalCentreId" name="functionalCentreId" class="form-select d-inline-block w-auto">
                    <%
                        for (FunctionalCentre functionalCentre : functionalCentres) {
                    %>
                    <option value="<%=functionalCentre.getAccountId()%>"><carlos:encode value='<%= functionalCentre.getAccountId() + ", " + functionalCentre.getDescription() %>' context="html"/>
                    </option>
                    <%
                        }
                    %>
                </select>
                <%} else {%>
                <div class="alert col-md-6">
                    No function centre in use by facility
                </div>

                <%}%>

            </div>
            <div class="toggleDiv" style="display: none;">
                <select id="programIds" name="programIds" multiple='multiple' class="form-select">
                    <%
                        for (Program program : programs) {
                            if ("Service".equalsIgnoreCase(program.getType())) {
                    %>
                    <option value="<%=program.getId()%>"><carlos:encode value='<%= program.getName() + " (" + program.getType() + ")" %>' context="html"/>
                    </option>
                    <%
                            }
                        }
                    %>
                </select>
                <div class="form-check">
                    <input type="checkbox" class="form-check-input" name="reportProgramsIndividually" id="reportProgramsIndividually">
                    <label class="form-check-label" for="reportProgramsIndividually">Report Programs Separately</label>
                </div>

            </div>
        </div>
    </div>
    <hr style="border-bottom:1px solid #e5e5e5; width:100%;">
    <div class="mb-3">
        <label class="form-label">Date Range Start</label>
        <div>
            <select name="startYear" class="form-select d-inline-block w-auto">
                <%
                    GregorianCalendar cal = new GregorianCalendar();
                    int year = cal.get(GregorianCalendar.YEAR);
                    for (int i = 0; i < 10; i++) {
                %>
                <option value="<%=year-i%>"><%=year - i%>
                </option>
                <%
                    }
                %>
            </select>
            <select name="startMonth" class="form-select form-select-sm d-inline-block w-auto">
                <%
                    DateFormatSymbols dateFormatSymbols = DateFormatSymbols.getInstance();
                    String[] months = dateFormatSymbols.getShortMonths();

                    for (int i = 1; i < 13; i++) {
                %>
                <option value="<%=i%>" title="<%=months[i-1]%>"><%=i%>
                </option>
                <%
                    }
                %>
            </select>
        </div>
    </div>
    <div class="mb-3">
        <label class="form-label">Date Range End (inclusive)</label>
        <div>
            <select name="endYear" class="form-select d-inline-block w-auto">
                <%
                    for (int i = 0; i < 10; i++) {
                %>
                <option value="<%=year-i%>"><%=year - i%>
                </option>
                <%
                    }
                %>
            </select> <select name="endMonth" class="form-select form-select-sm d-inline-block w-auto">
            <%
                for (int i = 1; i < 13; i++) {
            %>
            <option value="<%=i%>" title="<%=months[i-1]%>"><%=i%>
            </option>
            <%
                }
            %>
        </select>
        </div>
    </div>
    <div class="mb-3">
        <div>
            <input type="submit" value="View Report" class="btn btn-primary"/>
        </div>
    </div>
</form>
<%
    if (request.getParameter("reportBy") != null) {
        // The month lists number months 1 to 12; ReportPeriod converts them (issue #4846). Only a
        // crafted request has a missing, non-numeric or out-of-range value (NumberFormatException
        // is an IllegalArgumentException); it gets the message below instead of an error page.
        MisReportUIBean.ReportPeriod period = null;
        try {
            period = MisReportUIBean.ReportPeriod.ofMonths(
                    Integer.parseInt(request.getParameter("startYear")), Integer.parseInt(request.getParameter("startMonth")),
                    Integer.parseInt(request.getParameter("endYear")), Integer.parseInt(request.getParameter("endMonth")));
        } catch (IllegalArgumentException e) {
            period = null;
        }
        if (period == null) {
%>
<div class="alert alert-warning col-md-6"><fmt:message key="oscarReport.misReport.msgInvalidPeriod"/></div>
<%
        } else {
        GregorianCalendar startDate = period.start();
        GregorianCalendar actualEndDate = period.endExclusive(); // the first day of the month after the end month

        MisReportUIBean misReportUIBean = null;
        String reportBy = request.getParameter("reportBy");

        if ("functionalCentre".equals(reportBy)) {
            String functionalCentreId = request.getParameter("functionalCentreId");
            misReportUIBean = new MisReportUIBean(loggedInInfo, functionalCentreId, startDate, actualEndDate);
        } else if ("programs".equals(reportBy)) {
            String[] programIds = request.getParameterValues("programIds");
            boolean reportProgramsIndividually = WebUtils.isChecked(request, "reportProgramsIndividually");

            if (!reportProgramsIndividually) {
                misReportUIBean = new MisReportUIBean(loggedInInfo, programIds, startDate, actualEndDate);
            } else {
                misReportUIBean = MisReportUIBean.getSplitProgramReports(loggedInInfo, programIds, startDate, actualEndDate);
            }
        } else {
            throw (new IllegalStateException("missed a case : reportBy=" + reportBy));
        }
%>

<p id="misReportPeriod"><fmt:message key="oscarReport.misReport.msgDatesCovered">
    <fmt:param><carlos:encode value='<%= period.firstDay() %>'/></fmt:param>
    <fmt:param><carlos:encode value='<%= period.lastDay() %>'/></fmt:param>
</fmt:message></p>
<table class="table table-bordered table-striped table-sm table-hover">
    <thead>
    <tr>
        <%
            for (String header : misReportUIBean.getHeaderRow()) {
        %>
        <th><%=header%>
        </th>
        <%
            }
        %>
    </tr>
    </thead>
    <tbody>
    <%
        for (MisReportUIBean.DataRow dataRow : misReportUIBean.getDataRows()) {
    %>
    <tr>
        <td><%=dataRow.dataReportId%>
        </td>
        <td><%=dataRow.dataReportDescription%>
        </td>
        <%
            for (Integer tempResult : dataRow.dataReportResult) {
        %>
        <td><%=tempResult == null ? "-" : tempResult%>
        </td>
        <%
            }
        %>
    </tr>
    <%
        }
    %>
    </tbody>
</table>

<%
        }
    }
%>

<script type="text/javascript">
    var oldRadioVal = document.querySelector("input[type=radio][name=reportBy]:checked").value;

    function toggleDivs() {
        var newVal = document.querySelector("input[type=radio][name=reportBy]:checked").value;

        if (oldRadioVal != newVal)
            document.querySelectorAll('.toggleDiv').forEach(function (el) {
                el.style.display = el.style.display === 'none' ? '' : 'none';
            });

        oldRadioVal = newVal;
    }

    $(document).ready(function () {
        $('#misForm').validate(
            {
                rules: {
                    functionalCentreId: {
                        required: function (element) {
                            return $('#reportByFn').prop('checked');
                        }
                    },
                    programIds: {
                        required: function (element) {
                            return $('#reportByPr').prop('checked');
                        }
                    }
                }
            });
    });
    registerFormSubmit('misForm', 'dynamic-content');
</script>

</body>
</html>
