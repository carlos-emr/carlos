<!DOCTYPE html>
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

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>


        <script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="${pageContext.request.contextPath}/library/jquery/jquery-compat.js"></script>
        <script src="${pageContext.request.contextPath}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>

        <script type="text/javascript" src="${pageContext.request.contextPath}/library/flatpickr/flatpickr.min.js"></script>

        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">

        <link href="${pageContext.request.contextPath}/library/flatpickr/flatpickr.min.css" rel="stylesheet" type="text/css">


        <link rel="stylesheet" href="${pageContext.request.contextPath}/css/fontawesome-all.min.css">
        <title><fmt:message key="admin.logReport.title"/></title>
        <script language="JavaScript">

            <!--
            function setfocus() {
                this.focus();
                //  document.titlesearch.keyword.select();
            }

            function onSub() {
                if (document.myform.startDate.value == "" || document.myform.endDate.value == "") {
                    alert("<fmt:message key='admin.logReport.alertDates'/>");
                    return false;
                } else {
                    return true;
                }
            }

            //-->
        </script>

        <style>

            label {
                margin-top: 6px;
                margin-bottom: 0px;
            }
        </style>

    </head>
    <body>
    <form name="myform" class="card card-body bg-body-tertiary" action="${pageContext.request.contextPath}/admin/LogReportRun" method="POST" onSubmit="return(onSub());">
        <fieldset>
            <h3><fmt:message key="admin.logReport.heading"/> <small><fmt:message key="admin.logReport.subheading"/></small></h3>

            <div class="row">
            <div class="col-md-4">
                <label><fmt:message key="admin.logReport.provider"/>:</label>

                <select name="providerNo">
                    <option value="*"><fmt:message key="admin.logReport.all"/></option>
                    <c:forEach var="provider" items="${providers}">
                        <option value="<carlos:encode value='${provider.number}' context="htmlAttribute"/>"
                                <c:if test="${provider.number eq form.providerNo}">selected</c:if>><carlos:encode value='${provider.name}'/></option>
                    </c:forEach>
                </select>
            </div>

            <div class="col-md-4">
                <label><fmt:message key="admin.logReport.contentType"/>:</label>
                <select name="content">
                    <option value="admin"><fmt:message key="admin.logReport.content.admin"/></option>
                    <option value="login" <c:if test="${form.forLogins()}">selected</c:if>><fmt:message key="admin.logReport.content.login"/></option>
                </select>
            </div>

            <div class="col-md-4">
                <label><fmt:message key="admin.logReport.startDate"/>:</label>
                <div class="input-group">
                    <input type="text" name="startDate" id="startDate1" value="<carlos:encode value='${form.startDate}' context="htmlAttribute"/>"
                           pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" autocomplete="off"/>
                    <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                </div>
            </div>

            <div class="col-md-4">
                <label><fmt:message key="admin.logReport.endDate"/>:</label>
                <div class="input-group">
                    <input type="text" name="endDate" id="endDate1" value="<carlos:encode value='${form.endDate}' context="htmlAttribute"/>"
                           pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" autocomplete="off"/>
                    <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                </div>
            </div>


            <div class="col-md-8" style="padding-top:10px;">
                <input class="btn btn-primary" type="submit" name="submit" value="<fmt:message key='admin.logReport.runReport'/>">
            </div>

            </div><!--row-->
        </fieldset>
    </form>
    <c:if test="${not empty dateError}">
    <div class="alert alert-danger" role="alert"><carlos:encode value='${dateError}'/></div>
    </c:if>
    <c:if test="${reportFailed}">
    <div class="alert alert-danger" role="alert"><fmt:message key="admin.logReport.reportFailed"/></div>
    </c:if>
    <c:if test="${not reportFailed}">
    <fmt:message var="chosenProvider" key="admin.logReport.all"/>
    <c:forEach var="provider" items="${providers}">
        <c:if test="${provider.number eq form.providerNo and not empty provider.name}"><c:set var="chosenProvider" value="${provider.name}"/></c:if>
    </c:forEach>
    <h4><carlos:encode value='${chosenProvider}'/> - <fmt:message key="admin.logReport.title"/></h4>

    <button class="btn float-end" onClick="window.print()" style="margin-bottom:4px">
        <i class="fa-solid fa-print"></i> <fmt:message key="admin.logReport.print"/>
    </button>


    <p><fmt:message key="admin.logReport.period"/> ( <carlos:encode value='${form.startDate}'/> ~ <carlos:encode value='${form.endDate}'/>)</p>
    <table class="table table-bordered table-striped table-hover table-sm">
        <tr bgcolor="#CCCC99">
            <TH><fmt:message key="admin.logReport.table.time"/></TH>
            <TH><fmt:message key="admin.logReport.table.action"/></TH>
            <TH><fmt:message key="admin.logReport.table.content"/></TH>
            <TH><fmt:message key="admin.logReport.table.keyword"/></TH>
            <TH><fmt:message key="admin.logReport.table.ip"/></TH>
            <c:if test="${rows ne null and form.forAllProviders()}">
            <TH><fmt:message key="admin.logReport.table.provider"/></TH>
            </c:if>
            <TH><fmt:message key="admin.logReport.table.demo"/></TH>
            <TH><fmt:message key="admin.logReport.table.data"/></TH>
        </tr>
        <c:forEach var="row" items="${rows}">
        <tr bgcolor="white" align="center">
            <td><carlos:encode value='${row.time}'/></td>
            <td><carlos:encode value='${row.action}'/></td>
            <td><carlos:encode value='${row.content}'/></td>
            <td><carlos:encode value='${row.contentId}'/></td>
            <td><carlos:encode value='${row.ip}'/></td>
            <c:if test="${rows ne null and form.forAllProviders()}">
            <td><carlos:encode value='${row.providerName}'/></td>
            </c:if>
            <td><carlos:encode value='${row.demographicNo}'/></td>
            <td>${carlos:forHtmlContentWithBreaks(row.data)}</td>
        </tr>
        </c:forEach>
    </table>
    </c:if>

        <script type="text/javascript">
            flatpickr("#startDate1", {dateFormat: "Y-m-d", allowInput: true});
            flatpickr("#endDate1", {dateFormat: "Y-m-d", allowInput: true});
        </script>
    </body>
</html>
