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
  Page role: Renders `resultReport.jsp` for the reporting workflow.
  Access checks and the reportResult view model are populated by ReportTemplateRunController (DEF-260).
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
    <head>
        <link rel="icon" href="${ctx}/images/favicon.ico"/>
        <title>Report by Template</title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
        <carlos:stylesheet href="/oscarReport/reportByTemplate/reportByTemplateLayout.css"/>
        <carlos:stylesheet href="/css/report/reportByTemplate.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/reportTemplateResult.js" defer="defer"/>
    </head>

    <body class="rbt-page"
          data-start="rbt.result"
          data-clear-session-url="${ctx}/oscarReport/reportByTemplate/ViewClearSession">

    <%@ include file="rbtTopNav.jspf" %>

    <h3 id="rbtReportHeading">
        ${carlos:forHtml(reportResult.title)}<br>
        <small>${carlos:forHtml(reportResult.description)}</small>
    </h3>

    <c:if test="${not empty errormsg}">
        <div class="alert alert-warning" role="alert">
            <%-- A limit refusal names its limit in the user's language (#5849) and, while an administrator can still
                 raise that limit, the carlos.properties setting to change; other errors keep their English text. --%>
            <c:choose>
                <c:when test="${not empty errormsgKey}"><fmt:message key="${errormsgKey}" var="errormsgText"><fmt:param value="${errormsgArg}"/></fmt:message><carlos:encode value="${errormsgText}" context="html"/><c:if test="${not empty errormsgSetting}"><fmt:message key="report.limit.administratorCanRaise" var="errormsgSettingText"><fmt:param value="${errormsgSetting}"/></fmt:message> <carlos:encode value="${errormsgSettingText}" context="html"/></c:if></c:when>
                <c:otherwise>${carlos:forHtml(errormsg)}</c:otherwise>
            </c:choose>
        </div>
    </c:if>

    <div class="reportBorderDiv row" role="region" aria-labelledby="rbtReportHeading" tabindex="0">
        <c:forEach items="${reportResult.queries}" var="query">
            <%-- Shown above a result whose CSV went over the CSV limit, so its downloads are held back (#5849, D260).
                 In a sequence it names the query, as the export buttons below do. --%>
            <c:if test="${query.csvWithheld}">
                <div class="alert alert-info" role="status"><c:if test="${reportResult.sequenced}"><fmt:message key="report.byTemplate.queryNumber" var="queryNumberText"><fmt:param value="${query.count}"/></fmt:message><strong><carlos:encode value="${queryNumberText}" context="html"/>:</strong> </c:if><fmt:message key="report.byTemplate.csvWithheld" var="csvWithheldText"><fmt:param value="${reportResult.csvWithheldMb}"/></fmt:message><carlos:encode value="${csvWithheldText}" context="html"/><c:if test="${not empty reportResult.csvWithheldSetting}"><fmt:message key="report.limit.administratorCanRaise" var="csvWithheldSettingText"><fmt:param value="${reportResult.csvWithheldSetting}"/></fmt:message> <carlos:encode value="${csvWithheldSettingText}" context="html"/></c:if></div>
            </c:if>
            <c:choose>
                <c:when test="${not query.tableResult}">
                    <div class="alert alert-danger">
                        <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                        ${carlos:forHtml(query.html)}
                    </div>
                </c:when>
                <c:otherwise>
                    <table class="${carlos:forHtmlAttribute(query.table.tableClass)}">
                        <c:if test="${not empty query.table.headerRows}">
                            <thead>
                            <c:forEach var="row" items="${query.table.headerRows}">
                                <c:choose>
                                    <c:when test="${not empty row.cssClass}"><tr class="${carlos:forHtmlAttribute(row.cssClass)}"></c:when>
                                    <c:otherwise><tr></c:otherwise>
                                </c:choose>
                                <c:forEach var="cell" items="${row.cells}">
                                    <c:choose>
                                        <c:when test="${cell.header and not empty cell.cssClass}"><th class="${carlos:forHtmlAttribute(cell.cssClass)}"><carlos:encode value="${cell.text}" context="html"/></th></c:when>
                                        <c:when test="${cell.header}"><th><carlos:encode value="${cell.text}" context="html"/></th></c:when>
                                        <c:when test="${not empty cell.cssClass}"><td class="${carlos:forHtmlAttribute(cell.cssClass)}"><carlos:encode value="${cell.text}" context="html"/></td></c:when>
                                        <c:otherwise><td><carlos:encode value="${cell.text}" context="html"/></td></c:otherwise>
                                    </c:choose>
                                </c:forEach>
                                </tr>
                            </c:forEach>
                            </thead>
                        </c:if>
                        <tbody>
                        <c:forEach var="row" items="${query.table.bodyRows}">
                            <c:choose>
                                <c:when test="${not empty row.cssClass}"><tr class="${carlos:forHtmlAttribute(row.cssClass)}"></c:when>
                                <c:otherwise><tr></c:otherwise>
                            </c:choose>
                            <c:forEach var="cell" items="${row.cells}">
                                <c:choose>
                                    <c:when test="${cell.header and not empty cell.cssClass}"><th class="${carlos:forHtmlAttribute(cell.cssClass)}"><carlos:encode value="${cell.text}" context="html"/></th></c:when>
                                    <c:when test="${cell.header}"><th><carlos:encode value="${cell.text}" context="html"/></th></c:when>
                                    <c:when test="${not empty cell.cssClass}"><td class="${carlos:forHtmlAttribute(cell.cssClass)}"><carlos:encode value="${cell.text}" context="html"/></td></c:when>
                                    <c:otherwise><td><carlos:encode value="${cell.text}" context="html"/></td></c:otherwise>
                                </c:choose>
                            </c:forEach>
                            </tr>
                        </c:forEach>
                        </tbody>
                    </table>
                    <c:if test="${not empty query.trailingText}">
                        <p class="text-danger text-center"><carlos:encode value="${query.trailingText}" context="html"/></p>
                    </c:if>
                </c:otherwise>
            </c:choose>
        </c:forEach>
    </div>

    <div class="noprint form-actions">
        <div class="d-flex gap-2 rbt-actions-row">
            <input type="button" class="btn btn-primary" value="Back"
                   data-on-click="rbt.result.navigate"
                   data-href="${ctx}/oscarReport/reportByTemplate/ViewReportConfiguration?templateid=${carlos:forUriComponent(reportResult.templateId)}"/>
            <input type="button" class="btn btn-primary" value="Print" data-on-click="print-page"/>

            <%-- The export posts only the token of the result kept on the server, the query's index and the
                 template (for the "run the report again" link once the result has expired). --%>
            <c:forEach items="${reportResult.exports}" var="exportItem">
                <form class="rbt-inline-form" action="${ctx}/oscarReport/reportByTemplate/ReportResultExportCsv" method="post">
                    <%-- Every export in a sequence names its query; a query whose CSV is held back has none (#5849). --%>
                    <c:if test="${reportResult.sequenced}">
                        <fmt:message key="report.byTemplate.queryNumber" var="exportQueryNumberText"><fmt:param value="${exportItem.queryNumber}"/></fmt:message>
                        <span class="align-middle"><carlos:encode value="${exportQueryNumberText}" context="html"/></span>
                    </c:if>
                    <input type="hidden" name="resultToken" value="${carlos:forHtmlAttribute(reportResult.csvDownloadToken)}">
                    <input type="hidden" name="resultIndex" value="${carlos:forHtmlAttribute(exportItem.queryIndex)}">
                    <input type="hidden" name="templateid" value="${carlos:forHtmlAttribute(reportResult.templateId)}">
                    <input type="submit" class="btn btn-secondary" name="getCSV" value="Export to CSV">
                    <input type="submit" class="btn btn-secondary" name="getXLS" value="Export to XLSX"
                           formaction="${ctx}/oscarReport/reportByTemplate/ReportResultExportSpreadsheet">
                </form>
            </c:forEach>
        </div>
        <div class="row sub-actions">
            <a href="#" class="showhidequery result-btn" data-on-click="rbt.result.toggle-sql" data-target="sqlDiv">
                Show/Hide Query
            </a>
            <%-- Template changes require _admin or _admin.reporting write. --%>
            <c:if test="${rbtCanAuthor}">
                <a href="${ctx}/oscarReport/reportByTemplate/ViewAddEditTemplate?templateid=${carlos:forUriComponent(reportResult.templateId)}&amp;opentext=1"
                   class="edit result-btn rbt-edit-link">Edit Template</a>
            </c:if>
            <div class="sqlBorderDiv rbt-sql-div" id="sqlDiv">
                <samp class="rbt-sql-samp">
                    <c:forEach items="${reportResult.sqlLines}" var="sqlLine"><carlos:encode value="${sqlLine.lineNumber}" context="html"/>)<carlos:encode value="${sqlLine.text}" context="html"/>
</c:forEach>
                </samp>
            </div>
        </div>
    </div>

    </body>
</html>
