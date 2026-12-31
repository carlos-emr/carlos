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
    Purpose:
      Displays CARLOS EMR logging reports for authorized administrators.

    Features:
      - Selects a report date and report type.

    Model:
      - reportDate: The day in YYYY-MM-DD format.
      - reportType: "general" or "mysql".
      - logText: The log of this day; absent if none was asked for or there is none.
      - problem: Why no log can be shown; absent if there is none.

    @since 2026
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.oscarLogging.title"/></title>
    <link rel="stylesheet" href="${pageContext.request.contextPath}/css/fontawesome-all.min.css">
    <link href="${pageContext.request.contextPath}/library/flatpickr/flatpickr.min.css" rel="stylesheet">
    <script src="${pageContext.request.contextPath}/library/flatpickr/flatpickr.min.js"></script>
</head>
<body>


<div class="pb-2 mt-4 mb-3 border-bottom">
    <h4>
        <fmt:message key="admin.oscarLogging.heading"/>
    </h4>
</div>

<form id="logForm" action="${pageContext.request.contextPath}/admin/ViewOscarLogging" class="card card-body bg-body-tertiary">

    <fieldset>
        <h4>
            <fmt:message key="admin.oscarLogging.viewHeading"/> <br>
            <small><fmt:message key="admin.oscarLogging.subheading"/></small>
        </h4>
        <div class="mb-3">
            <label class="form-label"><fmt:message key="admin.oscarLogging.date"/></label>
            <div>
                <input type="text" id="reportDate" name="reportDate" class="form-control"
                       size="10" value="<carlos:encode value='${reportDate}' context="htmlAttribute"/>">
            </div>
        </div>
        <div class="mb-3">
            <label class="form-label"><fmt:message key="admin.oscarLogging.selectReport"/></label>
            <div>
                <select name="reportType" id="reportType" class="form-select">
                    <option value="general" <c:if test="${reportType eq 'general'}">selected</c:if>><fmt:message key="admin.oscarLogging.generalReport"/></option>
                    <option value="mysql" <c:if test="${reportType eq 'mysql'}">selected</c:if>><fmt:message key="admin.oscarLogging.mysqlReport"/></option>
                </select>
            </div>
        </div>
        <div class="mb-3">
            <div>
                <button type="submit" class="btn btn-primary">
                    <i class="fa-solid fa-download"></i> <fmt:message key="admin.oscarLogging.getReport"/>
                </button>
            </div>
        </div>
    </fieldset>
</form>

<c:if test="${not empty problem}">
<div class="alert alert-danger"><carlos:encode value="${problem}"/></div>
</c:if>
<c:if test="${logText ne null}">
<pre id="log-results"><carlos:encode value="${logText}"/></pre>
</c:if>

<script>
    flatpickr("#reportDate", {dateFormat: "Y-m-d", allowInput: true});
    flatpickr("#endDate", {dateFormat: "m/Y", allowInput: true});

    $(document).ready(function () {
        $('#logForm').validate(
            {
                rules: {
                    reportDate: {
                        required: true,
                        oscarDate: true
                    }
                }
            });
    });

    registerFormSubmit('logForm', 'dynamic-content');

</script>
</body>
</html>
