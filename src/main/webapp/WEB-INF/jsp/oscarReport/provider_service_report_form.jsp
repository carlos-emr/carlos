<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Provider Service Report filter form. Access enforced by ReportPageController (_report read).
    @since 2027-01-01
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Provider Service Report</title>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/report/providerServiceReportForm.js" defer="defer"/>
</head>
<body>

<div class="pb-2 mt-4 mb-3 border-bottom">
    <h4>Provider Service Report Form</h4>
</div>

<form action="${pageContext.request.contextPath}/oscarReport/ViewProviderServiceReportExport"
      class="card card-body bg-body-tertiary" id="psrForm" data-start="report.providerServiceForm" novalidate>

    <fieldset>
        <h4>
            Export to csv <br>
            <small>This will provide a break down of all unique
                encounters of a demographic to a provider, broken down by month and
                for the entire interval as well. This only does the numbers for a
                program of type bed or service.</small>
        </h4>
        <div class="row">
            <div class="mb-3">
                <label class="form-label" for="startDate">Start Date</label>
                <div>
                    <input id="startDate" name="startDate" class="form-control form-control-sm d-inline-block w-auto" size="7"
                           type="text" required pattern="(0[1-9]|1[0-2])/(?!0000)[0-9]{4}" placeholder="MM/YYYY"
                           aria-describedby="startDateError"/>
                    <span id="startDateError" class="text-danger" role="alert" hidden>Please enter a month as MM/YYYY.</span>
                </div>
            </div>
            <div class="mb-3">
                <label class="form-label" for="endDate">End Date (inclusive)</label>
                <div>
                    <input id="endDate" name="endDate" class="form-control form-control-sm d-inline-block w-auto" size="7"
                           type="text" required pattern="(0[1-9]|1[0-2])/(?!0000)[0-9]{4}" placeholder="MM/YYYY"
                           aria-describedby="endDateError"/>
                    <span id="endDateError" class="text-danger" role="alert" hidden>Please enter a month as MM/YYYY.</span>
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