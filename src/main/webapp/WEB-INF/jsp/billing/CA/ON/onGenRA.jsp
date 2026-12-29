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
<%--
  Purpose: Supports onGenRA in the Ontario billing workflow.
  Expected request model data includes: onGenRAModel.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<!DOCTYPE html>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<jsp:useBean id="documentBean" class="io.github.carlos_emr.DocumentBean" scope="request"/>
<%
    // Defensive top-of-page model resolver. The canonical entrypoint is
    // billing/CA/ON/ViewOnGenRA which assembles the model up front; any
    // forward that lands here directly gets the privilege check + assembler
    // re-run inline so the body can stay 100% EL.
    %>
<fmt:setBundle basename="oscarResources"/>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.btnBillingReconciliation"/></title>
    <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
    <link rel="stylesheet" href="${pageContext.request.contextPath}/css/fontawesome-all.min.css">
    <link rel="stylesheet" href="${pageContext.request.contextPath}/css/report-print.css">
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/carlosCsrfForm.js"></script>

    <script language="JavaScript">
        <!--
        var remote = null;

        function rs(n, u, w, h, x) {
            args = "width=" + w + ",height=" + h + ",resizable=yes,scrollbars=yes,status=0,top=60,left=30";
            remote = window.open(u, n, args);
            if (remote != null) {
                if (remote.opener == null)
                    remote.opener = self;
            }
            if (x == 1) {
                return remote;
            }
        }

        var awnd = null;

        function popPage(url) {
            awnd = rs('', url, 400, 200, 1);
            awnd.focus();
        }

        function postTo(action, rano, target) {
            // carlosPostForm attaches the CSRF token, which CSRFGuard cannot
            // inject into a runtime-built form in time (#4130).
            carlosPostForm(action, {rano: rano}, {target: target});
        }

        function checkReconcile(action, rano) {
            if (confirm("You are about to reconcile the file, are you sure?")) {
                postTo(action, rano);
            } else {
                alert("You have cancel the action!");
            }
        }

        //-->
    </SCRIPT>
</head>

<body>
<%-- No static POST form here, so seed the token the postTo() buttons need. --%>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<h3><fmt:message key="admin.admin.btnBillingReconciliation"/></h3>

<%-- Surface RA-import failures so the operator doesn't see a clean page
     when the import service silently rolled back. The controller sets
     `raImportFailed=true` on the request when OnRaImportService
     returned false (file unreadable / parse failure). --%>
<c:if test="${raImportFailed}">
    <c:choose>
        <c:when test="${raImportOutcome eq 'IMPORT_BUSY'}">
            <div class="alert alert-warning" role="alert"><fmt:message key="billing.on.ra.importBusy"/></div>
        </c:when>
        <c:when test="${raImportOutcome eq 'IMPORT_LOCK_UNAVAILABLE'}">
            <div class="alert alert-danger" role="alert"><fmt:message key="billing.on.ra.importLockUnavailable"/></div>
        </c:when>
        <c:otherwise>
            <div class="alert alert-danger" role="alert">
                RA import failed &#8212; see server log for details. The displayed RA list
                does not reflect the file you just attempted to import.
            </div>
        </c:otherwise>
    </c:choose>
</c:if>
<%-- DocumentUploadServlet sets `raInboxCopyFailed=true` when an uploaded file was
     stored for import but its copy for Ministry file management (ONEDT_INBOX)
     could not be made. The import is unaffected, so this is a warning. --%>
<c:if test="${raInboxCopyFailed}">
    <div class="alert alert-warning" role="alert">
        The uploaded file was stored for import, but it could not be copied to the
        Ministry inbox folder used by MOH file management &#8212; see server log for
        details. Copy it there yourself if you manage Ministry files in CARLOS.
    </div>
</c:if>
<%-- DocumentUploadServlet sets `raInboxNameTaken=true` when an uploaded file was
     stored for import but the Ministry inbox (ONEDT_INBOX) already holds a different
     file under the same name. Nothing was written there: a copy under another name
     would import this RA a second time from the MOH files page, and a copy over the
     inbox file would destroy a Ministry file that may not have been imported yet. --%>
<c:if test="${raInboxNameTaken}">
    <div class="alert alert-warning" role="alert">
        The uploaded file was stored for import, but it was not copied to the Ministry
        inbox folder used by MOH file management, because that folder already holds a
        different file with the same name. Do not replace that file: import it from the
        MOH files page first if it has not been imported.
    </div>
</c:if>
<%-- OnRaImportService sets raAlreadyImported when it rolls back a confirmed or possible
     copy of an imported remittance advice. The banner identifies the prior file. --%>
<c:if test="${raAlreadyImported}">
    <div class="alert alert-warning" role="alert">
        Remittance advice not imported:
        <c:choose>
            <c:when test="${raPossiblyAlreadyImported}">CARLOS found a possible duplicate</c:when>
            <c:otherwise>CARLOS already has this remittance advice</c:otherwise>
        </c:choose>
        (payment date
        <carlos:encode value="${raAlreadyImportedPaymentDate}"/>, total
        <carlos:encode value="${raAlreadyImportedTotal}"/>) from the file
        <carlos:encode value="${raAlreadyImportedFile}"/>. Nothing was changed.
        <c:if test="${raPossiblyAlreadyImported}">Compare the two files before recording the remittance.</c:if>
    </div>
</c:if>

<div class="container-fluid card card-body bg-body-tertiary report-print-plain">
    <button class="btn btn-primary float-end d-print-none report-print-hide" type='button' name='print' value='Print'
            onClick='window.print(); return false;'><i class="fa-solid fa-print"></i> Print
    </button>
    <span class="report-print-hide"><br/><br/></span>

    <table class="table table-striped table-hover table-sm report-print-table">
        <thead>
        <tr>
            <th>Read Date</th>
            <th>Payment Date</th>
            <th>Payable</th>
            <th>Records/Claims</th>
            <th>Total</th>
            <th class="report-print-hide">Action</th>
            <th>Status</th>
        </tr>
        </thead>
        <tbody>
        <c:forEach var="row" items="${onGenRAModel.rows}" varStatus="rs">
            <tr class="${rs.index % 2 == 0 ? 'myGreen' : 'myIvory'}">
                <td><carlos:encode value="${row.readDate}" context="html"/></td>
                <td align="center"><carlos:encode value="${row.paymentDate}" context="html"/></td>
                <td><carlos:encode value="${row.payable}" context="html"/></td>
                <td align="center"><carlos:encode value="${row.claimsCount}" context="html"/>/<carlos:encode value="${row.recordsCount}" context="html"/></td>
                <td align="right"><carlos:encode value="${row.total}" context="html"/></td>
                <td align="center" class="report-print-hide">
                    <a href="${pageContext.request.contextPath}/billing/CA/ON/ViewOnGenRAError?rano=<carlos:encode value='${row.raNo}' context='uriComponent'/>&proNo="
                       target="_blank">Error</a>
                    | <button type="button" class="btn btn-link border-0 p-0 align-baseline"
                              onclick="postTo('${pageContext.request.contextPath}/billing/CA/ON/ViewOnGenRASummary','<carlos:encode value="${row.raNo}" context="javaScriptAttribute"/>','_blank');">Summary</button>
                    | <button type="button" class="btn btn-link border-0 p-0 align-baseline"
                              onclick="postTo('${pageContext.request.contextPath}/billing/CA/ON/ViewGenRADesc','<carlos:encode value="${row.raNo}" context="javaScriptAttribute"/>','_blank');">Report</button>
                </td>
                <td>
                    <c:choose>
                        <c:when test="${row.status == 'N'}">
                            <span class="report-print-hide">
                            <button type="button" class="btn btn-link border-0 p-0 align-baseline"
                                    onclick="checkReconcile('${pageContext.request.contextPath}/billing/CA/ON/ViewOnGenRAsettle','<carlos:encode value="${row.raNo}" context="javaScriptAttribute"/>')">Settle</button>
                            <button type="button" class="btn btn-link border-0 p-0 align-baseline"
                                    onclick="checkReconcile('${pageContext.request.contextPath}/billing/CA/ON/ViewOnGenRAsettle35','<carlos:encode value="${row.raNo}" context="javaScriptAttribute"/>')">S35</button>
                            </span>
                        </c:when>
                        <c:when test="${row.status == 'S'}">
                            <span class="report-print-hide">
                            <button type="button" class="btn btn-link border-0 p-0 align-baseline"
                                    onclick="checkReconcile('${pageContext.request.contextPath}/billing/CA/ON/ViewOnGenRAsettle35','<carlos:encode value="${row.raNo}" context="javaScriptAttribute"/>')">S35</button>
                            </span>
                        </c:when>
                        <c:otherwise>
                            Processed
                        </c:otherwise>
                    </c:choose>
                </td>
            </tr>
        </c:forEach>
        </tbody>
    </table>
</div>
</body>
</html>
