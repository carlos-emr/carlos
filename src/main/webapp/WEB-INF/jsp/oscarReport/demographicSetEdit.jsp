<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Page role: shows the patients of a patient set, to mark them as not eligible or to take them out of the set.
  Attributes: setNames, the names of all sets; when a set is chosen also setName and its members. Use CARLOS encoding helpers
  for dynamic output rendered by the page.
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
%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgDemographic"/> - <fmt:message key="oscarReport.oscarReportDemoSetEdit.msgSetEdit"/></title>

        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
        <link href="${pageContext.request.contextPath}/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css" rel="stylesheet">

        <script src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="${pageContext.request.contextPath}/js/global.js"></script>
        <script src="${pageContext.request.contextPath}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
        <script src="${pageContext.request.contextPath}/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"></script>
        <script src="${pageContext.request.contextPath}/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js"></script>

        <script>
            document.addEventListener("DOMContentLoaded", function () {
                document.querySelectorAll('[data-bs-toggle="tooltip"]').forEach(function (el) {
                    new bootstrap.Tooltip(el);
                });
            });
        </script>
    </head>

    <body class="preview" id="top">

    <div class="container">

        <div class="pb-2 mt-4 mb-3 border-bottom">
            <h3><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgDemographic"/> - <fmt:message key="oscarReport.oscarReportDemoSetEdit.msgSetEdit"/></h3>
        </div>

        <section id="mainContent">
            <form class="card card-body bg-body-tertiary form-search" method="post" action="${pageContext.request.contextPath}/report/DemographicSetEdit">
                <div><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgPatientSet"/>: <select name="patientSet">
                    <option value="-1"><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgOptionSet"/></option>
                    <c:forEach var="name" items="${setNames}">
                        <option value="${carlos:forHtmlAttribute(name)}">${carlos:forHtmlContent(name)}</option>
                    </c:forEach>
                </select> <input type="submit" class="btn btn-secondary"
                                 value="<fmt:message key="oscarReport.oscarReportDemoSetEdit.btnDisplaySet"/>"/>
                </div>
            </form>
            <c:if test="${members != null}">
                <form method="post" action="${pageContext.request.contextPath}/report/SetEligibility">
                    <input type="submit" class="btn btn-secondary" data-bs-toggle="tooltip"
                           title="<fmt:message key="oscarReport.oscarReportDemoSetEdit.msgIneligible"/>"
                           value="<fmt:message key="oscarReport.oscarReportDemoSetEdit.btnSetIneligible"/>">
                    <input type="submit" class="btn btn-secondary"
                           formaction="${pageContext.request.contextPath}/report/DemographicSetRemovePatients"
                           title="<fmt:message key="oscarReport.oscarReportDemoSetEdit.msgDelete"/>"
                           value="<fmt:message key="oscarReport.oscarReportDemoSetEdit.btnDelete"/>">
                    <input type="hidden" name="setName" value="${carlos:forHtmlAttribute(setName)}">

                    <table id="demoTable" class="ele table table-striped table-sm">
                        <thead>
                        <tr>
                            <th>&nbsp;<input type="checkbox" id="select_all"></th>
                            <th><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgDemo"/></th>
                            <th><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgName"/></th>
                            <th><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgDOB"/></th>
                            <th><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgAge"/></th>
                            <th><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgRoster"/></th>
                            <th><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgDoctor"/></th>
                            <th><fmt:message key="oscarReport.oscarReportDemoSetEdit.msgEligibility"/></th>
                        </tr>
                        </thead>
                        <tbody>
                        <c:forEach var="member" items="${members}">
                            <c:set var="patient" value="${member.patient}"/>
                            <tr>
                                <td><input type="checkbox" name="demoNo" class="form-check-input"
                                           value="${carlos:forHtmlAttribute(member.demographicNo)}"></td>
                                <td>${carlos:forHtmlContent(member.demographicNo)}</td>
                                <td>${carlos:forHtmlContent(patient.lastName)}, ${carlos:forHtmlContent(patient.firstName)}</td>
                                <td><c:if test="${patient.yearOfBirth != null && patient.monthOfBirth != null && patient.dateOfBirth != null}"
                                    >${carlos:forHtmlContent(patient.yearOfBirth)}-${carlos:forHtmlContent(patient.monthOfBirth)}-${carlos:forHtmlContent(patient.dateOfBirth)}</c:if></td>
                                <td>${carlos:forHtmlContent(patient.age)}</td>
                                <td>${carlos:forHtmlContent(patient.rosterStatus)}</td>
                                <td>${carlos:forHtmlContent(sessionScope.providerBean[patient.providerNo])}</td>
                                <td><fmt:message key="oscarReport.oscarReportDemoSetEdit.${member.eligible ? 'msgStatusEligibile' : 'msgStatusIneligibile'}"/></td>
                            </tr>
                        </c:forEach>
                        </tbody>
                    </table>
                </form>
                <script>
                    document.getElementById('select_all').addEventListener('click', function () {
                        document.querySelectorAll('#demoTable input[name="demoNo"]').forEach(box => { box.checked = this.checked; });
                    });

                    jQuery('#demoTable').DataTable({
                        columnDefs: [
                            {
                                searchable: false,
                                orderable: false,
                                targets: 0,
                            },],
                        "order": [[1, 'asc']],
                        "paging": false,
                        "language": {
                            "url": "${pageContext.request.contextPath}/library/DataTables/i18n/<fmt:message key="global.i18n.datatablescode"/>.json"
                        }
                    });
                </script>
            </c:if>
        </section>
    </div>
    </body>
</html>
