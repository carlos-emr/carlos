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
    RptByExample.jsp
    ================
    Purpose: Query-by-example report entry page. Allows authorized providers
             to enter or select a saved SQL query and execute it against the
             database, viewing results inline. Queries run as the read-only
             reporting database account, never the application account
             (docs/query-by-example-least-privilege.md).

    Features:
    - Bootstrap 5 / HTML5 compliant layout
    - OWASP encoding for all user-supplied values
    - i18n via oscarResources bundle
    - Links to query history (RptViewAllQueryByExamples) and favorites editor
      (RptByExamplesAllFavorites)
    - Favourite queries loaded from the request scope via ${favorites} attribute

    Parameters (set by backing Action):
    - favorites   — Collection of favourite query objects (query property)
    - results     — HTML string of query results (rendered unescaped; backend-generated)
    - queryReportingUnavailable — the reporting account is not provisioned or was refused;
                                  shown on open and after a submission that did not run
    - queryAccessDenied         — the database refused a table or column the reporting
                                  account is not granted (restricted, hidden or unclassified)
    - queryAccountScopeRefused  — the signed-in account may not use Query by Example (site- or
                                  team-scoped, or no _demographic read); the query did not run
    - queryPatientRestrictedShape — the account is locked out of some patients, and the query is
                                  not a plain query of the demographic table showing demographic_no
    - resultPatientRestricted   — the account has patient lockouts; shown on every result, so the
                                  notice says nothing about whether a locked patient matched
    - resultRowsWithheld        — rows left out because they concern patients the account may not open

    Security:
    - Requires _admin or _admin.reporting read privilege
    - CSRF token auto-injected by CsrfGuardScriptInjectionFilter

    @since 2001-2002
--%>




<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<%
    String roleName$ = session.getAttribute("userrole") + "," + session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.reporting,_admin" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin.reporting&type=_admin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>


<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <title><fmt:message key="oscarReport.RptByExample.MsgQueryByExamples"/></title>

    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <link rel="stylesheet" type="text/css" media="all"
          href="${pageContext.request.contextPath}/share/css/extractedFromPages.css">

    <style type="text/css" media="print">
        .page-header-bar { display: none; }
    </style>

    <script type="text/javascript">
        // Copies the selected favourite query into the SQL textarea.
        function write2TextArea() {
            const form = document.getElementById('queryForm');
            const select = document.getElementById('selectedRecentSearch');
            const selectedValue = select.options[select.selectedIndex].value;
            form.sql.value = selectedValue;
        }
    </script>
</head>
<body>

<div class="container">

    <!-- Alert banner — hidden by default; surfaced via JS on error -->
    <div id="jsAlertBanner"
         class="alert alert-danger alert-dismissible"
         style="display:none"
         role="alert">
        <span id="jsAlertText"></span>
        <button type="button"
                class="btn-close"
                onclick="this.closest('.alert').style.display='none'"
                aria-label="<fmt:message key='button.close'/>"></button>
    </div>

    <!-- Page header bar -->
    <div class="page-header-bar d-flex align-items-center justify-content-between py-2 mb-3 border-bottom"
         id="header">
        <div class="d-flex align-items-center gap-2">
            <i class="fas fa-search text-secondary" aria-hidden="true"></i>
            <span class="fw-semibold"><fmt:message key="oscarReport.CDMReport.msgReport"/></span>
        </div>
        <span><fmt:message key="oscarReport.RptByExample.MsgQueryByExamples"/></span>
    </div>

    <!-- Main content area -->
    <div class="bg-light border rounded p-2">
        <div class="row g-2">

            <!-- Left sidebar: navigation links -->
            <div class="col-12 col-md-2">
                <nav class="d-flex flex-column gap-2 pt-1">
                    <a href="#"
                       onclick="window.open('RptViewAllQueryByExamples'); return false;">
                        <fmt:message key="oscarReport.RptByExample.MsgViewQueryHistory"/>
                    </a>
                    <a href="#"
                       onclick="window.open('RptByExamplesAllFavorites'); return false;">
                        <fmt:message key="oscarReport.RptByExample.MsgEditMyFavorite"/>
                    </a>
                </nav>
            </div>

            <!-- Right content column: query form and results -->
            <div class="col-12 col-md-10">

                <form id="queryForm"
                      action="${pageContext.request.contextPath}/oscarReport/RptByExample"
                      method="post">

                    <!-- SQL textarea -->
                    <div class="mb-3">
                        <label for="sql" class="form-label form-label-sm">
                            <fmt:message key="oscarReport.RptByExample.MsgEnterAQuery"/>
                        </label>
                        <textarea id="sql" name="sql" rows="4"
                                  class="form-control form-control-sm">${carlos:forHtmlContent(submittedSql)}</textarea>
                    </div>

                    <c:if test="${queryDisabled}">
                        <div class="alert alert-warning" role="alert">
                            <fmt:message key="oscarReport.RptByExample.MsgDisabled"/>
                        </div>
                    </c:if>
                    <%-- Queries run as the read-only reporting database account (issue #3372). --%>
                    <c:if test="${queryReportingUnavailable}">
                        <div class="alert alert-warning" role="alert" id="queryReportingUnavailable">
                            <fmt:message key="oscarReport.RptByExample.MsgReportingUnavailable"/>
                        </div>
                    </c:if>
                    <c:if test="${queryValidationError}">
                        <div class="alert alert-danger" role="alert">
                            <fmt:message key="oscarReport.RptByExample.MsgValidationError"/>
                        </div>
                    </c:if>
                    <c:if test="${queryAccessDenied}">
                        <div class="alert alert-danger" role="alert" id="queryAccessDenied">
                            <fmt:message key="oscarReport.RptByExample.MsgAccessDenied"/>
                        </div>
                    </c:if>
                    <c:if test="${queryAccountScopeRefused}">
                        <div class="alert alert-danger" role="alert" id="queryAccountScopeRefused">
                            <fmt:message key="oscarReport.RptByExample.MsgAccountScopeRefused"/>
                        </div>
                    </c:if>
                    <c:if test="${queryPatientRestrictedShape}">
                        <div class="alert alert-danger" role="alert" id="queryPatientRestrictedShape">
                            <fmt:message key="oscarReport.RptByExample.MsgPatientRestrictedShape"/>
                        </div>
                    </c:if>
                    <c:if test="${queryTimeout}">
                        <div class="alert alert-danger" role="alert">
                            <fmt:message key="oscarReport.RptByExample.MsgTimeout">
                                <fmt:param value="${queryTimeoutSeconds}"/>
                            </fmt:message>
                        </div>
                    </c:if>
                    <c:if test="${queryExecutionError}">
                        <div class="alert alert-danger" role="alert">
                            <fmt:message key="oscarReport.RptByExample.MsgExecutionError"/>
                        </div>
                    </c:if>
                    <c:if test="${queryPreventionDateReview}">
                        <div class="alert alert-warning" role="alert">Prevention timing requires review before this report can run.</div>
                    </c:if>
                    <c:if test="${queryHistoryError}">
                        <div class="alert alert-warning" role="alert">
                            <fmt:message key="oscarReport.RptByExample.MsgHistoryError"/>
                        </div>
                    </c:if>

                    <!-- OR divider -->
                    <div class="mb-2">
                        <span class="form-label form-label-sm text-muted">
                            <fmt:message key="oscarReport.RptByExample.MsgOr"/>
                        </span>
                    </div>

                    <!-- Favourites selector -->
                    <div class="mb-3">
                        <label for="selectedRecentSearch" class="form-label form-label-sm">
                            <fmt:message key="oscarReport.RptByExample.MsgSelectFromMyFavorites"/>
                        </label>
                        <div class="d-flex gap-2 align-items-center">
                            <%-- No name: the picker only fills the textarea above. Posting it would
                                 send the stored SQL a second time, as an argument the controller never
                                 reads and the packaged WAF exclusion (ARGS:sql only) does not cover. --%>
                            <select id="selectedRecentSearch"
                                    class="form-select form-select-sm">
                                <option value="" disabled="disabled" selected="selected">
                                    <fmt:message key="oscarReport.RptByExample.MsgMyFavorites"/>
                                </option>
                                <c:forEach var="favorite" items="${favorites}">
                                    <option value="${carlos:forHtmlAttribute(favorite.query)}">
                                        ${carlos:forHtml(favorite.query)}
                                    </option>
                                </c:forEach>
                            </select>
                            <input type="button"
                                   class="btn btn-outline-secondary btn-sm text-nowrap"
                                   value="<fmt:message key="oscarReport.RptByExample.MsgLoadQuery"/>"
                                   onclick="write2TextArea(); return false;"/>
                        </div>
                    </div>

                    <!-- Submit -->
                    <div class="mb-3">
                        <button type="submit" class="btn btn-primary btn-sm">
                            <fmt:message key="oscarReport.RptByExample.MsgRunQuery"/>
                        </button>
                    </div>

                </form>
            </div><!-- end right column -->

        </div><!-- end .row -->
    </div><!-- end .bg-light -->
                    <!-- Query results — rendered as backend-generated HTML -->
                    <c:if test="${not empty results}">
                        <div class="mt-3">
                            <p class="text-muted small">
                                <fmt:message key="oscarReport.RptByExample.MsgResultLimit">
                                    <fmt:param value="${resultRowCount}"/>
                                    <fmt:param value="${resultLimit}"/>
                                </fmt:message>
                            </p>
                            <c:if test="${resultTruncated}">
                                <div class="alert alert-warning" role="alert">
                                    <fmt:message key="oscarReport.RptByExample.MsgOutputTruncated">
                                        <fmt:param value="${resultCharacterLimit}"/>
                                    </fmt:message>
                                </div>
                            </c:if>
                            <c:if test="${resultRowLimitReached}">
                                <div class="alert alert-warning" role="alert">
                                    <fmt:message key="oscarReport.RptByExample.MsgRowLimitReached">
                                        <fmt:param value="${resultLimit}"/>
                                    </fmt:message>
                                </div>
                            </c:if>
                            <%-- A user with patient lockouts always sees the same notice, whether or
                                 not a row was left out: a count would tell them whether a locked
                                 patient matched the query. --%>
                            <c:choose>
                                <c:when test="${resultPatientRestricted}">
                                    <div class="alert alert-info" role="status" id="resultPatientRestricted">
                                        <fmt:message key="oscarReport.RptByExample.MsgPatientRestricted"/>
                                    </div>
                                </c:when>
                                <c:when test="${resultRowsWithheld > 0}">
                                    <div class="alert alert-warning" role="status" id="resultRowsWithheld">
                                        <fmt:message key="oscarReport.RptByExample.MsgRowsWithheld">
                                            <fmt:param value="${resultRowsWithheld}"/>
                                        </fmt:message>
                                    </div>
                                </c:when>
                            </c:choose>
                            ${results}
                        </div>
                    </c:if>
</div><!-- end .container -->

</body>
</html>
