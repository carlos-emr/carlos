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
  Expected request model data includes: onGenRAModel; after an upload also actionErrors, raImportFailed,
  raImportOutcome, raInboxCopyFailed, raInboxNameTaken and the raAlreadyImported values (RaUploadController).
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.btnBillingReconciliation"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/report-print.css"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/onGenRA.js" defer="defer"/>
</head>

<body>
<%-- No static POST form here, so seed the token the postTo() buttons need. --%>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<h3><fmt:message key="admin.admin.btnBillingReconciliation"/></h3>

<%-- The form was refused before a file was read, for example because the file is too large. --%>
<c:if test="${not empty actionErrors}">
    <div class="alert alert-danger" role="alert"><carlos:messages value="${actionErrors}" cssClass="list-unstyled mb-0"/></div>
</c:if>
<%-- Without this the operator would see a clean list after an import that was rolled back,
     or after a file that could not be stored. --%>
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
<%-- raInboxCopyFailed: an uploaded file was
     stored for import but its copy for Ministry file management (ONEDT_INBOX)
     could not be made. The import is unaffected, so this is a warning. --%>
<c:if test="${raInboxCopyFailed}">
    <div class="alert alert-warning" role="alert">
        The uploaded file was stored for import, but it could not be copied to the
        Ministry inbox folder used by MOH file management &#8212; see server log for
        details. Copy it there yourself if you manage Ministry files in CARLOS.
    </div>
</c:if>
<%-- raInboxNameTaken: an uploaded file was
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
<%-- raAlreadyImported: the import was rolled back, because the file is a confirmed or possible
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
            data-on-click="print-page"><i class="fa-solid fa-print"></i> Print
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
                    <a href="${pageContext.request.contextPath}/billing/CA/ON/ViewOnGenRAError?rano=${carlos:forUriComponent(row.raNo)}&amp;proNo="
                       target="_blank">Error</a>
                    | <button type="button" class="btn btn-link border-0 p-0 align-baseline"
                              data-on-click="billing.raList.post"
                              data-action="${pageContext.request.contextPath}/billing/CA/ON/ViewOnGenRASummary"
                              data-rano="${carlos:forHtmlAttribute(row.raNo)}"
                              data-target="_blank">Summary</button>
                    | <button type="button" class="btn btn-link border-0 p-0 align-baseline"
                              data-on-click="billing.raList.post"
                              data-action="${pageContext.request.contextPath}/billing/CA/ON/ViewGenRADesc"
                              data-rano="${carlos:forHtmlAttribute(row.raNo)}"
                              data-target="_blank">Report</button>
                </td>
                <td>
                    <c:choose>
                        <c:when test="${row.status == 'N'}">
                            <span class="report-print-hide">
                            <button type="button" class="btn btn-link border-0 p-0 align-baseline"
                                    data-on-click="billing.raList.reconcile"
                                    data-action="${pageContext.request.contextPath}/billing/CA/ON/ViewOnGenRAsettle"
                                    data-rano="${carlos:forHtmlAttribute(row.raNo)}"
                                    data-confirm-message="You are about to reconcile the file, are you sure?"
                                    data-cancel-message="You have cancel the action!">Settle</button>
                            <button type="button" class="btn btn-link border-0 p-0 align-baseline"
                                    data-on-click="billing.raList.reconcile"
                                    data-action="${pageContext.request.contextPath}/billing/CA/ON/ViewOnGenRAsettle35"
                                    data-rano="${carlos:forHtmlAttribute(row.raNo)}"
                                    data-confirm-message="You are about to reconcile the file, are you sure?"
                                    data-cancel-message="You have cancel the action!">S35</button>
                            </span>
                        </c:when>
                        <c:when test="${row.status == 'S'}">
                            <span class="report-print-hide">
                            <button type="button" class="btn btn-link border-0 p-0 align-baseline"
                                    data-on-click="billing.raList.reconcile"
                                    data-action="${pageContext.request.contextPath}/billing/CA/ON/ViewOnGenRAsettle35"
                                    data-rano="${carlos:forHtmlAttribute(row.raNo)}"
                                    data-confirm-message="You are about to reconcile the file, are you sure?"
                                    data-cancel-message="You have cancel the action!">S35</button>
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
