<%--
    Copyright (c) 2024. Magenta Health. All Rights Reserved.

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
    Magenta Health
    Toronto, Ontario, Canada

    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="page"/>
<fmt:message key="admin.manageEmails.noData" var="manageEmailsNoDataText"/>
<fmt:message key="admin.manageEmails.fetchFailed" var="manageEmailsFetchFailedText"/>
<fmt:message key="admin.manageEmails.resolveConfirm" var="manageEmailsResolveConfirmText"/>
<fmt:message key="admin.manageEmails.status.RESOLVED" var="manageEmailsResolvedText"/>
<fmt:message key="admin.manageEmails.resolveError" var="manageEmailsResolveErrorText"/>
<fmt:message key="admin.manageEmails.serverError" var="manageEmailsServerErrorText"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>

    <title><fmt:message key="admin.manageEmails.title"/></title>
    <meta name="viewport" content="width=device-width,initial-scale=1.0">
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css" type="text/css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css" type="text/css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css" type="text/css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>

    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery.validate-1.21.0.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/admin/emailStatusResults.js" defer="defer"/>
    <carlos:script src="/js/admin/manageEmails.js" defer="defer"/>

    <style type="text/css">
        .search-email-menu {
            box-shadow: 0 2px 4px rgba(0, 0, 0, 0.1);
            overflow: hidden;
        }

        .email-status-card {
            box-shadow: 0 1px 2px rgba(0, 0, 0, 0.1);
            overflow: hidden;
        }

        .email-status-card table {
            margin-bottom: 0px;
        }

        .email-status-card table th,
        .email-status-card table td {
            padding: 0px;
        }

        .email-info-table th {
            width: 100px;
            font-weight: bold;
            color: #495057;
        }


        .email-info-table td {
            color: #6c757d;
        }

        .email-status-card .vertical-status-divider {
            border-left: 3px solid #008631;
        }

        .email-status-card .vertical-status-divider-success,
        .email-status-card .vertical-status-divider-resolved {
            border-left: 3px solid #008631 !important;
        }

        .email-status-card .vertical-status-divider-failed {
            border-left: 3px solid #c30010 !important;
        }

        .email-status-card .vertical-status-divider-unconfirmed {
            border-left: 3px solid #0747a1 !important;
        }

        .email-status-card .action-menu {
            float: right;
        }

        .email-status-card .status-and-date {
            float: left;
            display: flex;
            align-items: baseline;
            margin-top: 13px;
        }

        .email-status-card .status-tag {
            padding: 4px 6px;
            font-size: 11px;
            font-weight: 700;
            background-color: #cefad0;
            border-radius: 4px;
            color: #008631;
            margin-right: 5px;
            cursor: pointer;
            user-select: none;
        }

        .email-status-card .status-tag-success,
        .email-status-card .status-tag-resolved {
            background-color: #cefad0 !important;
            color: #008631 !important;
        }

        .email-status-card .status-tag-failed {
            background-color: #ffe1e1 !important;
            color: #c30010 !important;
        }

        .email-status-card .status-tag-unconfirmed {
            background-color: #bbdffb !important;
            color: #0747a1 !important;
        }

        .email-status-card .status-tag-resolved:hover,
        .email-status-card .status-tag-success:hover {
            background-color: #abf7b1 !important;
        }

        .email-status-card .status-tag-failed:hover {
            background-color: #ffcbd1 !important;
        }

        .email-status-card .status-tag-unconfirmed:hover {
            background-color: #90cbf9 !important;
        }

        .email-status-card .date-time {
            font-size: 13px;
            font-weight: 600;
        }

        .popover {
            max-width: 600px !important;
        }
    </style>

</head>

<body>
<jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>

<div id="bodyrow" class="container-fluid"
     data-start="admin.manageEmails"
     data-search-demo-url="${ctx}/demographic/SearchDemographic"
     data-resolve-url="${ctx}/admin/ManageEmailsResolve"
     data-no-data="${carlos:forHtmlAttribute(manageEmailsNoDataText)}"
     data-fetch-failed="${carlos:forHtmlAttribute(manageEmailsFetchFailedText)}"
     data-resolve-confirm="${carlos:forHtmlAttribute(manageEmailsResolveConfirmText)}"
     data-resolved="${carlos:forHtmlAttribute(manageEmailsResolvedText)}"
     data-resolve-error="${carlos:forHtmlAttribute(manageEmailsResolveErrorText)}"
     data-server-error="${carlos:forHtmlAttribute(manageEmailsServerErrorText)}">
    <div id="bodycolumn" class="col-sm-12">

        <form id="resendEmailForm" action="${ctx}/admin/ManageEmailsResend" method="post" target="_blank">
            <input type="hidden" name="logId">
        </form>
        <form id="emailSearchForm" action="${ctx}/admin/ManageEmailsSearch" method="post" data-on-submit="admin.manageEmails.search">
            <fieldset class="search-email-menu border px-3 pb-3">
                <legend class="float-none w-auto p-2"><fmt:message key="admin.manageEmails.searchLegend"/></legend>
                <div class="row">
                    <div class="col-sm-3 mb-3">
                        <label for="dateBegin"><fmt:message key="admin.manageEmails.from"/></label>
                        <div class="input-group">
                            <input class="form-control" type="text" pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$"
                                   placeholder="<fmt:message key='admin.manageEmails.datePlaceholder'/>" id="dateBegin" name="dateBegin" required/>
                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                        </div>
                    </div>
                    <div class="col-sm-3 mb-3">
                        <label for="dateEnd"><fmt:message key="admin.manageEmails.to"/></label>
                        <div class="input-group">
                            <input class="form-control" type="text" pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$"
                                   placeholder="<fmt:message key='admin.manageEmails.datePlaceholder'/>" id="dateEnd" name="dateEnd" required/>
                            <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                        </div>
                    </div>
                    <div class="col-sm-6 mb-3">
                        <label for="autocompletedemo"><fmt:message key="admin.manageEmails.patientName"/></label>
                        <input class="form-control" type="text" placeholder="<fmt:message key='admin.manageEmails.patientPlaceholder'/>" id="autocompletedemo"/>
                        <input type="hidden" id="demographic_no" name="demographic_no" value="">
                    </div>
                </div>
                <div class="row mt-3">
                    <div class="col-sm-8 mb-3">
                        <label for="senderEmailAddress"><fmt:message key="admin.manageEmails.sender"/></label>
                        <select class="form-select" name="senderEmailAddress" id="senderEmailAddress">
                            <option value=""><fmt:message key="admin.manageEmails.all"/></option>
                            <c:forEach items="${ senderAccountList }" var="senderAccount">
                                <option value="${carlos:forHtmlAttribute(senderAccount.senderEmail)}">
                                    ${carlos:forHtml(senderAccount.senderFirstName)} ${carlos:forHtml(senderAccount.senderLastName)} (${carlos:forHtml(senderAccount.senderEmail)})
                                </option>
                            </c:forEach>
                        </select>
                    </div>
                    <div class="col-sm-4 mb-3">
                        <label for="emailStatus"><fmt:message key="admin.manageEmails.status"/></label>
                        <select class="form-select" name="emailStatus" id="emailStatus">
                            <option value=""><fmt:message key="admin.manageEmails.all"/></option>
                            <c:forEach items="${ emailStatusList }" var="status">
                                <option value="${carlos:forHtmlAttribute(status)}">
                                    <fmt:message key="admin.manageEmails.status.${status}"/>
                                </option>
                            </c:forEach>
                        </select>
                    </div>
                </div>
                <div class="row mt-3">
                    <div class="col-sm-12">
                        <button type="submit" id="btnFetch" class="btn btn-primary btn-md" value="<fmt:message key='admin.manageEmails.fetch'/>">
                            <span class="btn-label"><i class="fa-solid fa-magnifying-glass"></i></span>
                            <fmt:message key="admin.manageEmails.fetch"/>
                        </button>
                        <button class="btn btn-secondary btn-md" value="<fmt:message key='global.reset'/>" type="reset"
                                data-on-click="admin.manageEmails.reset">
                            <span class="btn-label"><i class="fa-solid fa-repeat"></i></span>
                            <fmt:message key="global.reset"/>
                        </button>
                    </div>
                </div>
            </fieldset>

        </form>

        <div class="row">
            <div class="col-sm-12">
                <div id="results" class="mt-2">
                    <!-- container -->
                </div>
            </div>
        </div>
    </div>    <!-- body column -->
</div> <!-- body row -->

</body>
</html>
