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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
  Purpose: Render the patient-by-appointment report form in administration.
  Features: Provider selection, a date range and external date-picker/validation initialization.
  @since 2027-01-01
--%>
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
    <title>Patient List Report</title>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/report/patientListReport.js" defer="defer"/>
</head>
<body>

<div class="pb-2 mt-4 mb-3 border-bottom">
    <h4>Patient List</h4>
</div>

<form id="plForm" method="post" action="${pageContext.request.contextPath}/patientlistbyappt"
      class="card card-body bg-body-tertiary" data-start="report.patientList">
    <fieldset>
        <h4>
            <fmt:message key="admin.admin.exportPatientbyAppt"/> <br> <small>Please select
            the provider and appointment date from &amp; to.</small>
        </h4>
        <div class="row">
            <div class="mb-3">
                <label class="form-label" for="provider_no">Doctor</label>
                <div>
                    <select id="provider_no" name="provider_no" class="form-select">
                        <option value="all">All Doctors</option>
                        <c:forEach var="doc" items="${page.doctors}">
                            <option value="${carlos:forHtmlAttribute(doc.providerNo)}"><carlos:encode value="${doc.name}"/></option>
                        </c:forEach>
                    </select>
                </div>
            </div>
            <div class="mb-3">
                <label class="form-label" for="date_from">Date From</label>
                <div>
                    <input id="date_from" name="date_from" size="10"
                           type="text" required pattern="[0-9]{4}-[0-9]{2}-[0-9]{2}"
                           title="Enter a date in YYYY-MM-DD format"/>
                </div>
            </div>
            <div class="mb-3">
                <label class="form-label" for="date_to">Date To</label>
                <div>
                    <input id="date_to" name="date_to" size="10"
                           type="text" required pattern="[0-9]{4}-[0-9]{2}-[0-9]{2}"
                           title="Enter a date in YYYY-MM-DD format"/>
                </div>
            </div>
            <div class="mb-3">
                <div>
                    <button type="submit" class="btn btn-primary">
                        <i class="fa-solid fa-download"></i> Export
                    </button>
                </div>
            </div>
        </div>
    </fieldset>
</form>

</body>
</html>
