<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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
  Purpose: Supports billingValidationError in the Ontario billing workflow.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%--
  Purpose: Surface a BillingValidationException from any Ontario billing controller as an
  actionable message rather than the generic "CARLOS Error 500" page. The
  audit-trail integrity is preserved by the throw site's ERROR log; this
  view is purely user-facing guidance.

  OntarioBillingFailures names it as the answer to that exception for every Ontario
  billing controller, for example when a diagnosis is added for a demographic_no that is no
  number, or when the dates of a corrected bill cannot be read.

  Only fixed public guidance is displayed. Original exception messages and causes
  can contain clinical values and are withheld, including container-error fallbacks.

  @since 2026-04-25
--%>
<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" isErrorPage="true" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%-- Dynamic content is rendered through the CARLOS null-safe encoding wrapper,
     which delegates to the OWASP advanced encoder. Do not add direct e:* usage
     here unless the page actually needs it. --%>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <title>Billing — Submission Rejected</title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
</head>
<body>
<div class="container py-5">
    <div class="alert alert-danger" role="alert">
        <h4 class="alert-heading">Bill submission rejected</h4>
        <p>The submission was rejected because one of the form values failed
           validation. Common causes:</p>
        <ul>
            <li>The chart was reloaded mid-bill — return to the chart and try again.</li>
            <li>A browser auto-fill rewrote a hidden field — clear cached form data and retry.</li>
            <li>A date field was entered in a format the server could not parse
                (use <code>YYYY-MM-DD</code>).</li>
        </ul>
        <c:if test="${not empty billingErrorMessage}">
            <p class="mt-3"><strong>Details:</strong>
                <span><carlos:encode value="${billingErrorMessage}" context="html"/></span>
            </p>
        </c:if>
        <p class="mb-0">No data was saved. Use your browser's <strong>Back</strong>
           button to return to the form and correct the input.</p>
    </div>
    <c:if test="${not empty carlosIncidentId}">
        <p>Incident reference: <carlos:encode value="${carlosIncidentId}" context="html"/></p>
    </c:if>
    <div class="d-flex gap-2">
        <button type="button" class="btn btn-secondary" data-on-click="go-back">Back</button>
    </div>
</div>
</body>
</html>
