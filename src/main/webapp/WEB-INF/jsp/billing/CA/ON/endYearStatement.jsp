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
  Purpose: Supports endYearStatement in the Ontario billing workflow.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ page language="java" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri='jakarta.tags.core' prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.endYearStatement"/></title>

    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/endYearStatement.js" defer="defer"/>

    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css" type="text/css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>

    <style>
        .card-body {
            padding-left: 8px;
            padding-right: 8px;
        }
    </style>
</head>


<body>
<h3><fmt:message key="admin.admin.endYearStatement"/></h3>

<div class="container-fluid">

    <div class="row card card-body bg-body-tertiary">
        <form action="${pageContext.request.contextPath}/billing/CA/ON/endYearStatement/search" method="post">
            <input type="hidden" name="demographicNoParam" id="demographicNoParam"
                   value="${carlos:forHtmlAttribute(demographicNoParamEcho)}"/>

            <div class="col-md-5">
                Patient Name: <br>
                <div class="input-group">
                    <input class="form-control" id="nameForlooksOnly" type="text"
                           value="${carlos:forHtmlAttribute(not empty patientNameDisplay ? patientNameDisplay : (not empty requestScope.summary.patientName ? requestScope.summary.patientName : ''))}">
                    <button class="btn btn-primary" type="button" value="Search" data-on-click="billing.endYearStatement.searchPatient"><i
                            class="fa-solid fa-magnifying-glass"></i></button>
                </div>
            </div>

            <input type="hidden" name="firstNameParam" id="fname" value="${carlos:forHtmlAttribute(firstNameParamEcho)}"/>
            <input type="hidden" name="lastNameParam" id="lname" value="${carlos:forHtmlAttribute(lastNameParamEcho)}"/>


            <div class="col-md-2">
                <label>Start Date:</label>
                <div class="input-group">
                    <input type="text" class="form-control" style="width:90px" name="fromDateParam" id="fromDateParam"
                           value="${carlos:forHtmlAttribute(empty fromDateParam ? '' : fromDateParam)}"
                           pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" autocomplete="off"/>
                    <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                </div>
            </div>


            <div class="col-md-2">
                <label>End Date:</label>
                <div class="input-group">
                    <input type="text" class="form-control" style="width:90px" name="toDateParam" id="toDateParam"
                           value="${carlos:forHtmlAttribute(empty toDateParam ? '' : toDateParam)}"
                           pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" autocomplete="off"/>
                    <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                </div>
            </div>

            <%-- The statement shown below, which Print PDF prints: the dates above can be changed in
                 place without pressing Create Statement again (issue #4673). --%>
            <c:if test="${not empty requestScope.statementDemographicNo}">
                <input type="hidden" name="statementDemographicNo"
                       value="${carlos:forHtmlAttribute(requestScope.statementDemographicNo)}"/>
                <input type="hidden" name="statementFromDate"
                       value="${carlos:forHtmlAttribute(requestScope.statementFromDate)}"/>
                <input type="hidden" name="statementToDate"
                       value="${carlos:forHtmlAttribute(requestScope.statementToDate)}"/>
            </c:if>

            <div class="col-md-10">
                <input class="btn btn-secondary" type="submit" value="Create Statement"
                       data-on-click="billing.endYearStatement.validate">

                <input class="btn btn-secondary" type="submit" value="Print PDF"
                       formaction="${pageContext.request.contextPath}/billing/CA/ON/endYearStatement/pdf"
                       <c:if test="${empty result}">disabled="disabled"</c:if> >
            </div>
        </form>
    </div>

    <div class="row">

        <div style="color:red">
            <c:if test="${not empty actionErrors}">
                <div class="action-errors">
                    <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
                </div>
            </c:if>
        </div>

    <c:if test="${not empty requestScope.summary}">
        <table class="table table-striped table-sm">
            <tr>
                <td width="50px">&nbsp;</td>
                <td align="left" colspan="2">Patient Information</td>
            </tr>
            <tr>
                <td width="50px">&nbsp;</td>
                <td width="100px">Patient:</td>
                <td>
                    ${carlos:forHtml(requestScope.summary.patientNo)}&nbsp;&nbsp;
                    ${carlos:forHtml(requestScope.summary.patientName)}&nbsp;&nbsp;
                    ${carlos:forHtml(requestScope.summary.hin)}&nbsp;&nbsp;
                </td>
            </tr>
            <tr>
                <td width="50px">&nbsp;</td>
                <td width="100px">Address :</td>
                <td>
                    ${carlos:forHtml(requestScope.summary.address)}
                </td>
            </tr>
            <tr>
                <td width="50px">&nbsp;</td>
                <td width="100px">Phone :</td>
                <td>
                    ${carlos:forHtml(requestScope.summary.phone)}
                </td>
            </tr>
        </table>
    </c:if>

    <br/>

    <c:if test="${not empty result}">
        <table class="table table-striped table-sm">
            <tr bgcolor="#ccffcc">
                <th>INVOICE NUMBER</th>
                <th>INVOICE DATE</th>
                <th>SERVICE CODE</th>
                <th>INVOICED</th>
                <th>PAID</th>
            </tr>
            <c:forEach var="row" items="${result}" varStatus="counter">
                <tr bgcolor="#CEF6CE">
                    <td>${carlos:forHtml(row.invoiceNo)}</td>
                    <td><fmt:formatDate value="${row.invoiceDate}" pattern="yyyy-MM-dd"/></td>
                    <td>&nbsp;</td>
                    <td>${carlos:forHtml(row.invoiced)}</td>
                    <td>${carlos:forHtml(row.paid)}</td>
                </tr>
                <c:forEach var="service" items="${row.services}" varStatus="counterService">
                    <tr bgcolor="${counterService.index % 2 == 0 ? 'ivory' : '#EEEEFF'}">
                        <td>&nbsp;</td>
                        <td>&nbsp;</td>
                        <td>${carlos:forHtml(service.code)}</td>
                        <td>${carlos:forHtml(service.fee)}</td>
                        <td>&nbsp;</td>
                    </tr>
                </c:forEach>
            </c:forEach>
            <tr height="10">
                <td colspan="5" style="border:collapse">&nbsp;</td>
            </tr>
            <tr bgcolor="#99FF66">
                <td>Count: &nbsp;&nbsp;&nbsp;
                    <c:if test="${not empty requestScope.summary}">${carlos:forHtml(requestScope.summary.count)}</c:if>
                </td>
                <td>&nbsp;</td>
                <td align="center">Total:</td>
                <td><c:if test="${not empty requestScope.summary}">${carlos:forHtml(requestScope.summary.invoiced)}</c:if></td>
                <td><c:if test="${not empty requestScope.summary}">${carlos:forHtml(requestScope.summary.paid)}</c:if></td>
            </tr>
        </table>
    </c:if>

</div><!--row-->


</div><!--container-->
<div id="endYearStatementConfig" hidden
     data-start="billing.endYearStatement"
     data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"></div>
</body>
</html>
