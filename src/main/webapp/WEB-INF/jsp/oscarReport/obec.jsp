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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
    obec.jsp
    Purpose: Overnight Batch Eligibility Checking report form and generated file download link.
    Data (from ObecController):
    - xmlVdate, numDays (String): form field values with server-side defaults
    - obectxt (String, optional): generated file name when a batch file was created
    - actionErrors (Collection, optional): validation error messages
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Overnight Batch Eligibility Checking Report</title>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/report/obec.js" defer="defer"/>
</head>
<body>
<div data-start="report.obec">
    <div class="pb-2 mt-4 mb-3 border-bottom">
        <h4>
            Overnight Batch Eligibility Checking Report
            <div class="float-end">
                <button type="button" name="print" data-on-click="print-page" class="btn btn-secondary">
                    <i class="fa-solid fa-print"></i>
                    <fmt:message key="global.btnPrint"/>
                </button>
            </div>
        </h4>
    </div>

    <c:if test="${not empty actionErrors}">
        <div class="alert alert-danger">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if>

    <form action="${pageContext.request.contextPath}/oscarReport/obec" method="post"
          class="card card-body bg-body-tertiary" id="obecForm">
        <fieldset>
            <h4>
                OBEC Report <br> <small>Please select the service begin date and number of days.</small>
            </h4>
            <div class="row">
                <div class="mb-3">
                    <label class="form-label" for="xml_vdate">Begin Date</label>
                    <div>
                        <input id="xml_vdate" type="text" name="xml_vdate"
                               value="${carlos:forHtmlAttribute(xmlVdate)}" placeholder="Service Begin Date">
                    </div>
                </div>
                <div class="mb-3" id="providerDiv">
                    <label class="form-label" for="numDays">Days</label>
                    <div>
                        <input type="text" id="numDays" name="numDays" value="${carlos:forHtmlAttribute(numDays)}"
                               class="form-control form-control-sm d-inline-block w-auto">
                    </div>
                </div>
                <div class="mb-3">
                    <div>
                        <input type="submit" name="Submit" value="Create Report" class="btn btn-primary">
                    </div>
                </div>
            </div>
        </fieldset>
    </form>

    <c:if test="${obectxt != null}">
        <c:choose>
            <c:when test="${obectxt ne '0' and obectxt ne ''}">
                <div class="alert alert-success">
                    <h4>Success!</h4>
                    <a href="${pageContext.request.contextPath}/oscarReport/ObecDownload?filename=${carlos:forUriComponent(obectxt)}">File
                        Created ${carlos:forHtmlContent(obectxt)}
                    </a>
                </div>
            </c:when>
            <c:otherwise>
                <div class="alert">
                    <h4>Warning!</h4>
                    File not created!
                </div>
            </c:otherwise>
        </c:choose>
    </c:if>
</div>
</body>
</html>
