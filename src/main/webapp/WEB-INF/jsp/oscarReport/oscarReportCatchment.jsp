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

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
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
<%-- Declared before <head> so the document <title> can use the same message as the heading. --%>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html>
<head>
    <%-- Defensive: this shell injects report pages into #dynamic-content with
         .load(), and CSRFGuard does not tokenise a form nested inside an
         inserted container. Loading the helper here covers any POST form such a
         panel contains, now or later, without each panel having to (#4130). --%>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/carlosCsrfForm.js"></script>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.pcnReport"/></title>
    <link rel="stylesheet" href="<%=request.getContextPath() %>/css/fontawesome-all.min.css">
    <link rel="stylesheet" href="<%=request.getContextPath() %>/css/report-print.css">
</head>
<body>

<%@ include file="/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"
       scope="request"/>

<%
    String user_no = (String) session.getAttribute("user");
    int nItems = 0;
    final int MAX_CATCHMENT_LIMIT1 = 1_000_000;
    final int MAX_CATCHMENT_LIMIT2 = 500;
    int parsedLimit1 = 0;
    int parsedLimit2 = 30;
    try {
        if (request.getParameter("limit1") != null) {
            parsedLimit1 = Integer.parseInt(request.getParameter("limit1").trim());
        }
        if (request.getParameter("limit2") != null) {
            parsedLimit2 = Integer.parseInt(request.getParameter("limit2").trim());
        }
    } catch (NumberFormatException e) {
        response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid pagination parameters");
        return;
    }
    if (parsedLimit1 < 0 || parsedLimit1 > MAX_CATCHMENT_LIMIT1
            || parsedLimit2 < 1 || parsedLimit2 > MAX_CATCHMENT_LIMIT2) {
        response.sendError(HttpServletResponse.SC_BAD_REQUEST,
                "Pagination limit2 must be between 1 and " + MAX_CATCHMENT_LIMIT2);
        return;
    }
    String strLimit1 = String.valueOf(parsedLimit1);
    String strLimit2 = String.valueOf(parsedLimit2);
    String providerview = request.getParameter("providerview") == null ? "all"
            : request.getParameter("providerview");
%>
<%@ page
        import="java.util.*, io.github.carlos_emr.*" %>
<%@ include file="/WEB-INF/jsp/admin/dbconnection.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.DemographicDao" %>
<%
    DemographicDao demographicDao = SpringUtils
            .getBean(DemographicDao.class);
%>
<%
    GregorianCalendar now = new GregorianCalendar();
    int curYear = now.get(Calendar.YEAR);
    int curMonth = (now.get(Calendar.MONTH) + 1);
    int curDay = now.get(Calendar.DAY_OF_MONTH);
    String clinic = "";
    String clinicview = oscarVariables.getProperty("clinic_view");

    int[] itemp1 = new int[2];
    itemp1[0] = Integer.parseInt(strLimit1);
    itemp1[1] = Integer.parseInt(strLimit2);
%>
<%
    int flag = 0, rowCount = 0;
    String reportAction = request.getParameter("reportAction") == null ? ""
            : request.getParameter("reportAction");
    String xml_vdate = request.getParameter("xml_vdate") == null ? ""
            : request.getParameter("xml_vdate");
    String xml_appointment_date = request
            .getParameter("xml_appointment_date") == null ? ""
            : request.getParameter("xml_appointment_date");
%>

<div class="pb-2 mt-4 mb-3 border-bottom">
    <h4>
        <fmt:message key="admin.admin.pcnReport"/>
        <div class="float-end">
            <button name='print' onClick='window.print()' class="btn btn-secondary d-print-none report-print-hide">
                <i class="fa-solid fa-print"></i>
                <fmt:message key="global.btnPrint"/>
            </button>
        </div>
    </h4>
</div>

<table class="table table-bordered table-striped table-sm table-hover report-print-table" id="pcnReportTable">
    <thead>
    <tr>
        <th><fmt:message key="oscarReport.oscarReportCatchment.msgDemographic"/></th>
        <th><fmt:message key="oscarReport.oscarReportCatchment.msgSex"/>
        </th>
        <th><fmt:message key="oscarReport.oscarReportCatchment.msgDOB"/>
        </th>
        <th><fmt:message key="oscarReport.oscarReportCatchment.msgCity"/>
        </th>
        <th><fmt:message key="oscarReport.oscarReportCatchment.msgProvince"/></th>
        <th><fmt:message key="oscarReport.oscarReportCatchment.msgPostal"/></th>
        <th><fmt:message key="oscarReport.oscarReportCatchment.msgStatus"/></th>
    </tr>
    </thead>
    <%
        for (Demographic d : demographicDao.search_catchment("RO",
                Integer.parseInt(strLimit1), Integer.parseInt(strLimit2))) {
            nItems++;
    %>
    <tr>
        <td><carlos:encode value='<%= d.getLastName() %>' context="html"/>,<carlos:encode value='<%= d.getFirstName() %>' context="html"/>
        </td>
        <td><carlos:encode value='<%= d.getSex() %>' context="html"/>
        </td>
        <td><carlos:encode value='<%= d.getDateOfBirth() %>' context="html"/>-<carlos:encode value='<%= d.getMonthOfBirth() %>' context="html"/>-<carlos:encode value='<%= d.getYearOfBirth() %>' context="html"/>
        </td>
        <td><carlos:encode value='<%= d.getCity() %>' context="html"/>
        </td>
        <td><carlos:encode value='<%= d.getProvince() %>' context="html"/>
        </td>
        <td><carlos:encode value='<%= d.getPostal() %>' context="html"/>
        </td>
        <td><carlos:encode value='<%= d.getPatientStatus() %>' context="html"/>
        </td>
    </tr>
    <%
        }
    %>
</table>

<%
    int nLastPage = 0, nNextPage = 0;
    nNextPage = Integer.parseInt(strLimit2)
            + Integer.parseInt(strLimit1);
    nLastPage = Integer.parseInt(strLimit1)
            - Integer.parseInt(strLimit2);
%>

<nav class="d-print-none report-print-hide" id="pcnPagination">
<ul class="pagination justify-content-between">
    <li class="page-item <%=nLastPage >= 0 ? "" : "disabled"%>"><a
            href="${ctx}/oscarReport/ViewOscarReportCatchment?limit1=<%=nLastPage%>&limit2=<carlos:encode value='<%= strLimit2 %>' context="uriComponent"/>"
            class="page-link contentLink"> &larr; Previous Page
    </a></li>
    <li
            class="page-item <%=nItems == Integer.parseInt(strLimit2) ? "" : "disabled"%>">
        <a
                href="${ctx}/oscarReport/ViewOscarReportCatchment?limit1=<%=nNextPage%>&limit2=<carlos:encode value='<%= strLimit2 %>' context="uriComponent"/>"
                class="page-link contentLink"> <fmt:message key="oscarReport.oscarReportCatchment.msgNextPage"/> &rarr;
        </a>
    </li>
</ul>
</nav>

<script>
    $(document).ready(function () {
        $("a.contentLink").click(function (e) {
            //alert('link click')
            e.preventDefault();
            //alert("You clicked the link");
            $("#dynamic-content").load($(this).attr("href"),
                function (response, status, xhr) {
                    if (status == "error") {
                        var msg = "Sorry but there was an error: ";
                        $("#dynamic-content").html(msg + xhr.status + " " + xhr.statusText);
                    }
                }
            );
        });
    });
</script>
</body>
</html>