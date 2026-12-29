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
  Page role: Renders `DrilldownDisplay.jsp` for the CARLOS EMR workflow.
  Keep request setup in the paired action and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<%-- Access is enforced by DisplayDrilldownController (_dashboardDrilldown read) before this view is forwarded to.
     The former oscarSec block here redirected users who HELD _dashboardDrilldown write (no reverse),
     so it refused exactly the people the action had admitted. --%>

<!DOCTYPE html >
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Dashboard Drilldown</title>

    <link rel="stylesheet" type="text/css"
          href="${ pageContext.request.contextPath }/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <link rel="stylesheet" type="text/css" href="${ pageContext.request.contextPath }/css/fontawesome-all.min.css"/>
    <link rel="stylesheet" type="text/css" href="${ pageContext.request.contextPath }/web/css/Dashboard.css"/>
    <link rel="stylesheet" type="text/css"
          href="${ pageContext.request.contextPath }/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <script>var ctx = "${pageContext.request.contextPath}"</script>
    <script type="text/javascript"
            src="${ pageContext.request.contextPath }/library/jquery/jquery-3.7.1.min.js"></script>
            <script src="${ pageContext.request.contextPath }/library/jquery/jquery-compat.js"></script>
    <script type="text/javascript"
            src="${ pageContext.request.contextPath }/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
    <script type="text/javascript"
            src="${ pageContext.request.contextPath }/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"></script>
    <script type="text/javascript"
            src="${ pageContext.request.contextPath }/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js"></script>
    <script type="text/javascript"
            src="${ pageContext.request.contextPath }/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <script type="text/javascript" src="${ pageContext.request.contextPath }/library/datetime-sort.js"></script>
    <link rel="stylesheet" type="text/css" href="${ pageContext.request.contextPath }/library/flatpickr/flatpickr.min.css"/>
    <script type="text/javascript" src="${ pageContext.request.contextPath }/library/flatpickr/flatpickr.min.js"></script>
    <script type="text/javascript"
            src="${ pageContext.request.contextPath }/library/dompurify/purify.min.js"></script>
    <script src="${ pageContext.request.contextPath }/web/dashboard/display/dashboard-provider-context.js"></script>
    <script type="text/javascript"
            src="${ pageContext.request.contextPath }/web/dashboard/display/drilldownDisplayController.js"></script>
</head>
<body>
<input type="hidden" id="dashboardProviderNo" value="${carlos:forHtmlAttribute(requestScope.dashboardProviderNo)}">

<div class="container">

    <nav class="navbar bg-light fixed-top" data-bs-theme="light">
        <div class="container">

            <button class="btn btn-secondary backtoDashboardBtn" id="getDashboard_${ drilldown.dashboardId }"
                    type="button">
                <span class="fa-solid fa-circle-arrow-left text-center" aria-hidden="true"></span>
                Dashboard
            </button>

            <button class="btn btn-secondary" type="button" onclick="window.print();">
                <span class="fa-solid fa-print text-center" aria-hidden="true"></span>
                Print
            </button>

            <form action="${ pageContext.request.contextPath }/web/dashboard/display/ExportResults" method="POST"
                  class="inlineForm">
                <input type="hidden" name="indicatorId" value="${ drilldown.id }">
                <input type="hidden" name="dashboardProviderNo" value="${carlos:forHtmlAttribute(requestScope.dashboardProviderNo)}">
                <input type="hidden" name="sharedMetricLabel" value="${carlos:forHtmlAttribute(requestScope.sharedMetricLabel)}">
                <button class="btn btn-secondary exportResults" type="submit" id="exportResults_${ drilldown.id }">
                    <span class="fa-solid fa-download text-center" aria-hidden="true"></span>
                    Export
                </button>
            </form>

            <button class="btn btn-secondary" type="button" data-bs-toggle="modal" data-bs-target="#indicatorInfo">
                <span class="fa-solid fa-circle-info text-center" aria-hidden="true"></span>
                Details
            </button>
        </div>

    </nav>

    <div class="row content">

        <h3>
            ${carlos:forHtml(drilldown.name)}
            ${carlos:forHtml(drilldown.metricLabel)}
            <c:if test="${not empty preferredProvider}">
                <b>: ${carlos:forHtml(preferredProvider.fullName)}</b>
            </c:if>
        </h3>
        <hr/>

        <c:set scope="page" value="" var="primaryDataType"/>

        <c:forEach items="${ drilldown.displayColumns }" var="column">
            <c:if test="${ column.primary }">
                <c:set scope="page" value="${ column.name }" var="primaryDataType"/>
            </c:if>
        </c:forEach>

        <!-- Filter customization. Javascript will integrate this into the DataTable. -->
        <form id="datatableFilterGroup" class="d-flex flex-wrap align-items-center gap-2" style="display:none;">
            <div id="datatableFilterGroupBody">
                <div class="mb-3">
                    <select class="form-select" id="datatableFilterColumnSelector">
                        <option value="0">All</option>
                    </select>
                </div>
                <div class="mb-3">
                    <select id="datatableFilterConditionSelector" class="form-select">
                        <option value="all">All</option>
                        <option value="equal">equals</option>
                        <option value="gt">greater than</option>
                        <option value="lt">less than</option>
                        <option value="between">between</option>
                    </select>
                </div>
                <div class="mb-3">
                    <input type="text" class="form-control" placeholder="Parameter"
                           id="datatableFilterConditionGreaterThan"/>
                </div>
                <div class="mb-3 andcondition lessthancondition" style="display:none;">
                    <div class="input-group">
                        <span class="input-group-text andcondition">and</span>
                        <input type="text" class="form-control andcondition lessthancondition"
                               placeholder="Parameter" id="datatableFilterConditionLessThan"/>
                    </div>
                </div>
                <div class="mb-3">
                    <button class="btn btn-secondary" type="button" id="datatableFilterExecuteButton">
                        <span class="fa-solid fa-filter text-center" aria-hidden="true"></span>
                        Filter
                    </button>
                </div>
                <div class="mb-3">
                    <button class="btn btn-secondary" type="button" id="datatableFilterResetButton">
                        <span class="fa-solid fa-arrows-rotate text-center" aria-hidden="true"></span>
                        Reset
                    </button>
                </div>
            </div>
        </form>

        <table class="table table-striped table-sm" id="drilldownTable">
            <c:forEach items="${ drilldown.table }" var="row" varStatus="rowCount">
            <c:choose>
            <c:when test="${ rowCount.index eq 0 }">
            <thead>
            <tr>
                <th class="donotprint" id="0">
                    <div class="dropdown" id="actionMenu">
                        <a href="javascript:void(0)" class="btn btn-secondary dropdown-toggle" data-bs-toggle="dropdown"
                           role="button"
                           aria-haspopup="true" aria-expanded="false" id="actionMenuLink">
                            <span class="fa-solid fa-check"></span>
                            Actions
                        </a>

                        <ul class="dropdown-menu" aria-labelledby="actionMenuLink">
                            <li>
                                <a href="javascript:void(0)" class="dropdown-item" id="selectAllDrilldown"
                                   title="Select all rows in the current view.">
                                    Select All in View
                                </a>
                            </li>
                            <li>
                                <a href="javascript:void(0)" class="dropdown-item" id="selectNoneDrilldown"
                                   title="Deselect all checked rows.">
                                    Select None
                                </a>
                            </li>
                            <li><hr class="dropdown-divider"></li>
                            <li>
                                <a href="${ pageContext.request.contextPath }/web/dashboard/display/AssignTickler" class="dropdown-item"
                                   title="Assign Tickler to Checked Rows." id="assignTicklerChecked">
                                    Assign Tickler
                                </a>
                            </li>

                            <c:if test="${fn:contains(drilldown.actionIds, 'dxUpdate')}">
                                <li>
                                    <a href="${ pageContext.request.contextPath }/web/dashboard/display/BulkPatientAction?method=getICD9Description&amp;dxUpdateICD9Code=${carlos:forUriComponent(drilldown.dxUpdateICD9Code)}"
                                       class="dropdown-item"
                                       title="Add Checked Patients to Disease Registry."
                                       id="addToDiseaseRegistryChecked">
                                        Add To Disease Registry
                                    </a>
                                </li>
                            </c:if>

                            <c:if test="${fn:contains(drilldown.actionIds, 'demoExcl')}">
                                <li>
                                    <a href="javascript:void(0)"
                                       class="dropdown-item"
                                       title="Exclude Checked Patients from Indicator Results."
                                       id="excludePatientsChecked">
                                        Exclude Patients From Indicator Results
                                    </a>
                                </li>
                            </c:if>

                            <c:if test="${fn:contains(drilldown.actionIds, 'patientStatusUpdate')}">
                                <li>
                                    <a href="javascript:void(0)"
                                       class="dropdown-item"
                                       title="Set Checked Patients Status Inactive." id="patientStatusUpdateChecked">
                                        Set Status Inactive
                                    </a>
                                </li>
                            </c:if>
                        </ul>
                    </div>
                </th>
                <th class="placeholder" id="1">&nbsp;</th>
                <c:forEach items="${ row }" var="heading" varStatus="columnCount">
                    <!-- Column count ID is this list plus the first 2 static columns -->
                    <th id="${ columnCount.index + 2 }">
                        ${carlos:forHtml(heading)}
                    </th>
                </c:forEach>
            </tr>
            </thead>
            <tfoot>
            <tr>
                <th id="0"></th>
                <th class="placeholder" id="1"></th>
                <c:forEach items="${ row }" var="heading" varStatus="columnCount">
                    <th class="filter" id="${ columnCount.index + 2 }"></th>
                </c:forEach>
            </tr>
            </tfoot>
            <tbody>
            </c:when>
            <c:otherwise>
                <tr>
                    <c:forEach items="${ row }" var="column" varStatus="columnCount">

                        <c:choose>
                            <c:when test="${ columnCount.index eq 0 }">
                                <td style="text-align:center;">&nbsp;</td>
                                <td class="donotprint">
                                    <c:choose>
                                        <c:when test="${ column eq 'error' }">
                                            ${carlos:forHtml(column)}
                                        </c:when>
                                        <c:otherwise>
                                            <input type="checkbox" id="${carlos:forHtmlAttribute(column)}" class="patientChecked"/>
                                        </c:otherwise>
                                    </c:choose>
                                </td>
                                <td>

                                    <c:choose>
                                        <c:when test="${ fn:containsIgnoreCase( primaryDataType,'demographic_no' ) }">

                                            <a class="donotprint"
                                               href="${ pageContext.request.contextPath }/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(column)}"
                                               target="_blank" title="Open Patient File">
                                                <span class="fa-solid fa-folder-open"
                                                      style="margin-right:10px;"></span>
                                                ${carlos:forHtml(column)}
                                            </a>

                                            <span class="printonly">
									   			${carlos:forHtml(column)}
									   		</span>
                                        </c:when>
                                        <c:otherwise>
                                            ${carlos:forHtml(column)}
                                        </c:otherwise>
                                    </c:choose>

                                </td>
                            </c:when>
                            <c:otherwise>
                                <td>
                                    ${carlos:forHtml(column)}
                                </td>
                            </c:otherwise>
                        </c:choose>

                    </c:forEach>
                </tr>
            </c:otherwise>
            </c:choose>
            </c:forEach>
            </tbody>
        </table>
        <hr/>
        <h3>
            &nbsp;
        </h3>
    </div> <!--  end main content row -->

    <!-- modal panel for displaying this indicators details -->
    <div id="indicatorInfo" class="modal fade" tabindex="-1" aria-labelledby="indicatorInfoTitle">
        <div class="modal-dialog">
            <div class="modal-content">

                <div class="modal-header">
                    <h4 class="modal-title" id="indicatorInfoTitle">
                        ${carlos:forHtml(drilldown.name)}
                    </h4>
                    <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                </div>

                <div class="modal-body">

                    <h4>Category</h4>
                    <p>
                        ${carlos:forHtml(drilldown.category)}
                    </p>
                    <h4>Sub Category</h4>
                    <p>
                        ${carlos:forHtml(drilldown.subCategory)}
                    </p>
                    <h4>Metric Label</h4>
                    <p>
                        ${carlos:forHtml(drilldown.metricLabel)}
                    </p>
                    <h4>Definition</h4>
                    <p>
                        ${carlos:forHtml(drilldown.definition)}
                    </p>
                    <h4>Indicator Framework</h4>
                    <p>
                        ${carlos:forHtml(drilldown.framework)}
                    </p>
                    <h4>Indicator Framework Version</h4>
                    <p>
                        ${carlos:forHtml(drilldown.frameworkVersion)}
                    </p>
                    <h4>Notes</h4>
                    <p>
                        ${carlos:forHtml(drilldown.notes)}
                    </p>

                    <c:if test="${ not empty drilldown.queryString }">
                        <h4>Query</h4>
                        <p>
                            ${carlos:forHtml(drilldown.queryString)}
                        </p>
                    </c:if>
                </div>

                <div class="modal-footer">
                    <button type="button" class="btn btn-secondary" data-bs-dismiss="modal">
                        Close
                    </button>
                </div>
            </div>
            <!-- end modal content -->
        </div>
    </div>
    <!--  end indicator modal  -->

    <!-- modal panel for tickler assignment -->
    <div id="assignTickler" class="modal fade" tabindex="-1" aria-labelledby="assignTicklerTitle">
        <div class="modal-dialog">
            <div class="modal-content">
                <div class="modal-header">
                    <h4 id="assignTicklerTitle">Assign Tickler</h4>
                    <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                </div>
                <div class="modal-body"></div>
                <div class="modal-footer">
                    <button id="saveTicklerBtn" type="submit" class="btn btn-primary">Save</button>
                    <button type="button" class="btn btn-secondary" data-bs-dismiss="modal">Close</button>
                </div>
            </div>
        </div>
    </div>
    <!-- End Tickler assignment modal panel -->

    <!-- modal panel for bulk addition to disease registry -->
    <div id="modalConfirmAddToDiseaseRegistry" class="modal fade" tabindex="-1" aria-labelledby="addToDiseaseRegistryTitle">
        <div class="modal-dialog">
            <div class="modal-content">
                <div class="modal-header">
                    <h4 id="addToDiseaseRegistryTitle">Verify ICD9 Code For Addition To Disease Registry</h4>
                    <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                </div>
                <div class="modal-body">
                    <c:if test="${not empty preferredProvider}">
                        <p>Doctor: ${carlos:forHtml(preferredProvider.fullName)}</p>
                    </c:if>
                    <p>Are you sure you want to bulk add the following to the disease registry of the selected
                        patients?</p>
                    <p>ICD9 Code: <span id="icd9code"></span></p>
                    <p>Description: <span id="icd9description"></span></p>
                </div>
                <div class="modal-footer">
                    <form method="post" action="${ pageContext.request.contextPath }/web/dashboard/display/BulkPatientAction" style="display:inline">
                        <input type="hidden" name="method" value="addToDiseaseRegistry"/>
                        <input type="hidden" name="dxUpdateICD9Code" value="${carlos:forHtmlAttribute(drilldown.dxUpdateICD9Code)}"/>
                        <button type="submit" id="confirmAddToDiseaseRegistry" class="btn btn-primary">Confirm</button>
                    </form>
                    <button type="button" class="btn btn-secondary" data-bs-dismiss="modal">Cancel</button>
                </div>
            </div>
        </div>
    </div>
    <!-- End bulk addition to disease registry modal panel -->

    <!-- modal panel for patient exclusion -->
    <div id="modalConfirmPatientExclusion" class="modal fade" tabindex="-1" aria-labelledby="patientExclusionTitle">
        <div class="modal-dialog">
            <div class="modal-content">
                <div class="modal-header">
                    <h4 id="patientExclusionTitle">Verify Patient Exclusion</h4>
                    <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                </div>
                <div class="modal-body">
                    <c:if test="${not empty preferredProvider}">
                        <p>Doctor: ${carlos:forHtml(preferredProvider.fullName)}</p>
                    </c:if>
                    <p>Are you sure you want to exclude the selected patients from this indicator?</p>
                    <div class="alert alert-warning">
                        Note that you will have to reload the dashboard before patients are excluded from the results
                        you see (such as the drilldown table).
                    </div>
                </div>
                <div class="modal-footer">
                    <form method="post" action="${ pageContext.request.contextPath }/web/dashboard/display/BulkPatientAction" style="display:inline">
                        <input type="hidden" name="method" value="excludePatients"/>
                        <input type="hidden" name="indicatorId" value="${carlos:forHtmlAttribute(drilldown.id)}"/>
                        <button type="submit" id="confirmPatientExclusion" class="btn btn-primary">Confirm</button>
                    </form>
                    <button type="button" class="btn btn-secondary" data-bs-dismiss="modal">Cancel</button>
                </div>
            </div>
        </div>
    </div>
    <!-- End patient exclusion modal panel -->

    <!-- modal panel for patient status update -->
    <div id="modalConfirmPatientStatusUpdate" class="modal fade" tabindex="-1" aria-labelledby="patientStatusUpdateTitle">
        <div class="modal-dialog">
            <div class="modal-content">
                <div class="modal-header">
                    <h4 id="patientStatusUpdateTitle">Verify Patient Status Update</h4>
                    <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                </div>
                <div class="modal-body">
                    <c:if test="${not empty preferredProvider}">
                        <p>Doctor: ${carlos:forHtml(preferredProvider.fullName)}</p>
                    </c:if>
                    <p>Are you sure you want to update the status of the selected patients to inactive?</p>
                </div>
                <div class="modal-footer">
                    <form method="post" action="${ pageContext.request.contextPath }/web/dashboard/display/BulkPatientAction" style="display:inline">
                        <input type="hidden" name="method" value="setPatientsInactive"/>
                        <button type="submit" id="confirmPatientStatusUpdate" class="btn btn-primary">Confirm</button>
                    </form>
                    <button type="button" class="btn btn-secondary" data-bs-dismiss="modal">Cancel</button>
                </div>
            </div>
        </div>
    </div>
    <!-- End patient status update modal panel -->

</div>    <!-- end container -->
</body>
</html>
