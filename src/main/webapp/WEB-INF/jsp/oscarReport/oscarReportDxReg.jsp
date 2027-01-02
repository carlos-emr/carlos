<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%-- Disease Registry report and spreadsheet export controls. Preserves the selected
     provider_no (provider, group or *) after searches and status changes.
     Only coding systems backed by JSON autocomplete endpoints are offered (DEF-052).
     @since 2027-01-01 --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.DiseaseRegistry"/></title>
        <meta charset="UTF-8">
        <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css" media="all"/>
        <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css" media="all"/>
        <carlos:stylesheet href="/library/DataTables/Responsive-2.4.1/css/responsive.dataTables.min.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/Responsive-2.4.1/js/dataTables.responsive.min.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/dxRegistryReport.js" defer="defer"/>
        <carlos:script src="/js/dxJSONCodeSearch.js" defer="defer"/>
        <style>
            .ui-autocomplete {
                max-height: 200px;
                overflow-y: auto;
                overflow-x: hidden;
                width: 200px;
            }
        </style>
        <%@ include file="/WEB-INF/jsp/common/carlosTableAssets.jspf" %>
    </head>
    <body>
    <div class="container-fluid" id="dxRegRoot"
         data-start="report.dxRegistry"
         data-ctx="${carlos:forHtmlAttribute(pageContext.request.contextPath)}">
        <div class="navbar">
            <div class="container-fluid">
                <a class="navbar-brand" href="#"><fmt:message key="admin.admin.DiseaseRegistry"/></a>
            </div>
        </div>

        <div class="card card-body bg-body-tertiary">
            <form action="${pageContext.request.contextPath}/report/DxresearchReportAddCode" method="post" accept-charset="UTF-8">
                <div class="row g-2 align-items-end">
                    <div class="col-12 col-md-4 col-xl-3">
                    <label for="dxQuickListName" class="form-label">Add Dx QuickList</label>
                    <%-- One-shot Add control: whatever it holds is posted with every Add, a single
                         code included, so it always renders on the empty placeholder. It reads
                         dxReportQuickLists, which the controller builds for every render; the patient
                         Disease Registry's session allQuickLists marks a default list and must not
                         reach this page (#4547). --%>
                    <select name="quickListName" class="sel form-select" id="dxQuickListName">
                        <option value="">Add Dx QuickList</option>
                        <c:forEach var="quickLists" items="${dxReportQuickLists.dxQuickListBeanVector}">
                            <option value="${carlos:forHtmlAttribute(quickLists.quickListName)}">
                                ${carlos:forHtmlContent(quickLists.quickListName)}
                            </option>
                        </c:forEach>
                    </select>
                    </div>
                    <span class="col-auto pb-2">OR</span>
                    <div class="col-12 col-md-4 col-xl-3">
                    <label for="codingSystem" class="form-label">Coding system</label>
                    <select name="codesystem" class="sel form-select" id="codingSystem">
                        <option value="">Select Coding System</option>
                        <c:forEach var="codingSys" items="${page.searchableCodingSystems}">
                            <option value="${carlos:forHtmlAttribute(codingSys)}">${carlos:forHtmlContent(codingSys)}</option>
                        </c:forEach>
                    </select>
                    </div>
                    <div class="col-12 col-md col-xl-3">
                    <label for="codesearch" class="form-label">Description</label>
                    <input type="text" id="codesearch" placeholder="search description" name="codesearch"
                           class="form-control jsonDxSearch"/>
                    </div>
                    <div class="col-auto d-flex gap-2">
                    <input type="submit" class="btn btn-primary" value="Add" />
                    <input type="submit" class="btn btn-danger" value="Clear"
                           formaction="${pageContext.request.contextPath}/report/DxresearchReportClearCodes"/>
                    </div>
                </div>
            </form>
        </div>

        <h2 class="h5 mt-4">Search all patients with disease codes</h2>

        <form action="${pageContext.request.contextPath}/report/DxresearchReportSearch" method="get" class="mb-4" accept-charset="UTF-8">
            <div class="table-responsive mb-3">
                <c:if test="${not empty codeSearch}">
                <table class="table table-sm table-striped" id="codeSearch" data-carlos-table data-page-size="0" data-default-sort="0" data-default-order="ascending">
                    <thead><tr>
                        <th scope="col">Code System</th>
                        <th scope="col">Code</th>
                        <th scope="col">Description</th>
                    </tr></thead>
                    <tbody>
                    <c:forEach var="codeItem" items="${codeSearch}" varStatus="tableRowStatus">
                        <tr class="${tableRowStatus.count % 2 == 0 ? 'even' : 'odd'}">
                            <td>${carlos:forHtmlContent(codeItem.type)}</td>
                            <td>${carlos:forHtmlContent(codeItem.dxSearchCode)}</td>
                            <td>${carlos:forHtmlContent(codeItem.description)}</td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
                </c:if>
                <c:if test="${empty codeSearch}">
                    <output class="d-block text-body-secondary p-2 border rounded">Nothing found to display.</output>
                </c:if>
            </div>
            <fieldset class="card card-body mb-4">
                <legend class="h6">Status</legend>
                <div class="d-flex flex-wrap gap-2 mb-3">
                    <div class="form-check form-check-inline">
                        <input type="radio" class="form-check-input" name="SearchBy" value="DISTINCT"
                               id="SearchBy_Distincted"<c:if test="${radiostatus == 'DISTINCT'}"> checked</c:if>>
                        <label class="form-check-label" for="SearchBy_Distincted">ALL(distincted)</label>
                    </div>
                    <div class="form-check form-check-inline">
                        <input type="radio" class="form-check-input" name="SearchBy" value="ALL"
                               id="SearchBy_All"<c:if test="${radiostatus == 'ALL'}"> checked</c:if>>
                        <label class="form-check-label" for="SearchBy_All">ALL</label>
                    </div>
                    <div class="form-check form-check-inline">
                        <input type="radio" class="form-check-input" name="SearchBy" value="ACTIVE"
                               id="SearchBy_Active"<c:if test="${radiostatus == 'ACTIVE'}"> checked</c:if>>
                        <label class="form-check-label" for="SearchBy_Active">Active</label>
                    </div>
                    <div class="form-check form-check-inline">
                        <input type="radio" class="form-check-input" name="SearchBy" value="DELETED"
                               id="SearchBy_Deleted"<c:if test="${radiostatus == 'DELETED'}"> checked</c:if>>
                        <label class="form-check-label" for="SearchBy_Deleted">Deleted</label>
                    </div>
                    <div class="form-check form-check-inline">
                        <input type="radio" class="form-check-input" name="SearchBy" value="RESOLVED"
                               id="SearchBy_Resolved"<c:if test="${radiostatus == 'RESOLVED'}"> checked</c:if>>
                        <label class="form-check-label" for="SearchBy_Resolved">Resolved</label>
                    </div>
                </div>
                <div class="row g-2 align-items-center">
                    <label for="provider_no" class="col-auto col-form-label">Provider</label>
                    <div class="col-12 col-sm-6 col-lg-4">
                        <select id="provider_no" name="provider_no" class="sel form-select">
                            <option value="*"<c:if test="${page.allProvidersSelected}"> selected</c:if>><fmt:message key="report.reportindex.formAllProviders"/></option>
                            <option disabled>___________</option>
                            <c:forEach var="option" items="${page.providerOptions}">
                                <option value="${carlos:forHtmlAttribute(option.optionValue)}"<c:if test="${option.selected}"> selected</c:if>>${carlos:forHtmlContent(option.label)}</option>
                            </c:forEach>
                        </select>
                    </div>
                    <div class="col-auto">
                        <input type="submit" class="btn btn-primary" value="Search" />
                    </div>
                </div>
            </fieldset>
        </form>

        <h2 class="h5">Results</h2>
        <c:if test="${dxReportUnknownGroup}">
            <div class="alert alert-warning" role="alert"><fmt:message key="oscarReport.oscarReportDxReg.groupNotFound"/></div>
        </c:if>
        <div class="table-responsive mb-3">
            <table class="table table-striped table-hover table-sm w-100" id="listview">
                <thead><tr>
                    <th scope="col">First Name</th>
                    <th scope="col">Last Name</th>
                    <th scope="col">Sex</th>
                    <th scope="col">DOB</th>
                    <th scope="col">Phone</th>
                    <th scope="col">HIN</th>
                    <th scope="col">Code System</th>
                    <th scope="col">Code</th>
                    <th scope="col">Start Date</th>
                    <th scope="col">Update Date</th>
                    <th scope="col">Status</th>
                </tr></thead>
                <tbody>
                <c:forEach var="row" items="${listview}" varStatus="tableRowStatus">
                    <tr class="${tableRowStatus.count % 2 == 0 ? 'even' : 'odd'}">
                        <td>${carlos:forHtmlContent(row.strFirstName)}</td>
                        <td>${carlos:forHtmlContent(row.strLastName)}</td>
                        <td>${carlos:forHtmlContent(row.strSex)}</td>
                        <td>${carlos:forHtmlContent(row.strDOB)}</td>
                        <td>${carlos:forHtmlContent(row.strPhone)}</td>
                        <td>${carlos:forHtmlContent(row.strHIN)}</td>
                        <td>${carlos:forHtmlContent(row.strCodeSys)}</td>
                        <td>${carlos:forHtmlContent(row.strCode)}</td>
                        <td>${carlos:forHtmlContent(row.strStartDate)}</td>
                        <td>${carlos:forHtmlContent(row.strUpdateDate)}</td>
                        <td>${carlos:forHtmlContent(row.strStatus)}</td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </div>

        <c:if test="${not empty listview}">
            <c:choose>
                <c:when test="${not empty dxExportToken}">
                    <form action="${pageContext.request.contextPath}/report/DxresearchReportDownload" method="post" class="mb-4">
                        <input type="hidden" name="exportToken" value="${carlos:forHtmlAttribute(dxExportToken)}"/>
                        <input type="submit" class="btn btn-secondary" value="Download Excel">
                    </form>
                </c:when>
                <c:otherwise>
                    <div class="alert alert-warning" role="alert">
                        Report export exceeds the configured download size limit. Narrow the report criteria to export.
                    </div>
                </c:otherwise>
            </c:choose>
        </c:if>
    </div>
    </body>
</html>
