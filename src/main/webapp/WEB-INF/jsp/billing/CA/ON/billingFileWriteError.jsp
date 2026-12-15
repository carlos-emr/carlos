<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Surface a BillingFileWriteException (OHIP claim file generation
  failure) as an actionable operator-facing message rather than the generic
  CARLOS Error 500 page. Triggered by the package-level
  <global-exception-mappings> in struts-billing.xml.

  Two wordings share this page. A BillingFileWriteException or a
  BillingDataLoadException raised during claim-file generation
  (duringClaimFileGeneration(): CLAIM_EXTRACT, BATCH_HEADER_LOOKUP) gets the
  "OHIP claim file generation failed" wording. Any other BillingDataLoadException
  (DAO_QUERY, DATE_PARSE: a read path) gets "Billing data could not be loaded".

  Failure scenarios that reach the claim-file wording:
    - HOME_DIR missing, full or not writable (a missing or read-only folder is
      reported before generation starts, so nothing was changed)
    - Path-traversal attempt rejected by PathValidationUtils
    - Mid-loop DAO failure during createBillingFileStr / dbQuery (the
      previously-swallowed catch sites). Some claim headers may already
      have been flipped to billed; an admin should reconcile against the
      OHIP claim record before retrying.

  Only fixed public guidance and the phase enum are displayed. Original messages,
  filenames, causes and diagnostic context are withheld, including container-error fallbacks.

  @since 2026-04-29
--%>
<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" isErrorPage="true" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%
    // Resolve the failure defensively — Struts2 ExceptionMappingInterceptor
    // places the caught exception on the ValueStack and exposes it as the
    // request attribute "exception". Fall back to the JSP errorPage and the
    // container error dispatcher attributes for completeness.
    Throwable __bfwe = null;
    Object __strutsExc = request.getAttribute("exception");
    if (__strutsExc instanceof Throwable) {
        __bfwe = (Throwable) __strutsExc;
    }
    if (__bfwe == null) {
        __bfwe = exception;
    }
    if (__bfwe == null) {
        Object __attr = request.getAttribute("jakarta.servlet.error.exception");
        if (__attr instanceof Throwable) {
            __bfwe = (Throwable) __attr;
        }
    }
    String __bfweMessage = io.github.carlos_emr.carlos.app.PublicExceptionDetails.message(__bfwe);
    request.setAttribute("__bfweMessage", __bfweMessage);

    // The phase is a fixed enum; dynamic context must never be rendered.
    String __phase = "";
    if (__bfwe instanceof io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException) {
        io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException __dle =
                (io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException) __bfwe;
        __phase = __dle.phase().name();
        request.setAttribute("__dataLoadOnly", !__dle.duringClaimFileGeneration());
    }
    request.setAttribute("__phase", __phase);
%>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <c:choose>
        <c:when test="${__dataLoadOnly}"><title>Billing — Data Could Not Be Loaded</title></c:when>
        <c:otherwise><title>Billing — OHIP Claim File Failed</title></c:otherwise>
    </c:choose>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
</head>
<body>
<div class="container py-5">
    <div class="alert alert-danger" role="alert">
        <c:choose>
        <c:when test="${__dataLoadOnly}">
        <h4 class="alert-heading">Billing data could not be loaded</h4>
        <p>The billing records for this request could not be read, so it was stopped. Try again. If it keeps happening, contact your billing administrator and quote the incident reference.</p>
        </c:when>
        <c:otherwise>
        <h4 class="alert-heading">OHIP claim file generation failed</h4>
        <p>The OHIP claim file could not be written or the extraction failed
           partway through. Common causes:</p>
        <ul>
            <li>The configured <code>HOME_DIR</code> billing directory is
                missing, full, or not writable by CARLOS.</li>
            <li>A previous file with the same name is locked by another process.</li>
            <li>An unexpected database error during claim header iteration —
                some headers may already have been flagged <code>billed</code>;
                reconcile against the OHIP claim record before retrying.</li>
        </ul>
        </c:otherwise>
        </c:choose>
        <c:if test="${not empty __bfweMessage}">
            <p class="mt-3"><strong>Details:</strong>
                <span><carlos:encode value="${__bfweMessage}" context="html"/></span>
            </p>
        </c:if>
        <c:if test="${not empty __phase}">
            <p class="mb-1"><strong>Phase:</strong>
                <span><carlos:encode value="${__phase}" context="html"/></span>
            </p>
        </c:if>
        <c:if test="${not __dataLoadOnly}">
        <p class="mb-0">Contact your billing administrator and quote the incident reference. The claim batch was <strong>not</strong>
           submitted.</p>
        </c:if>
    </div>
    <c:if test="${not empty carlosIncidentId}">
        <p>Incident reference: <carlos:encode value="${carlosIncidentId}" context="html"/></p>
    </c:if>
    <div class="d-flex gap-2">
        <a class="btn btn-secondary" href="javascript:history.back()" role="button">Back</a>
    </div>
</div>
</body>
</html>
