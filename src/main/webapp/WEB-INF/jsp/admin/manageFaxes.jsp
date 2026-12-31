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
    The search for sent and received faxes. The script of the page puts the table that is found (faxStatusResults.jsp)
    below the form, shows the pages of a fax, and sends what the user does with it. See ManageFaxesController.
    The page draws a ManageFaxesViewModel.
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
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>

    <title><fmt:message key="admin.manageFaxes.title"/></title>
    <meta name="viewport" content="width=device-width,initial-scale=1.0">
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>

    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>

    <fmt:message key="admin.manageFaxes.searchFailed" var="manageFaxesSearchFailedText"/>
    <fmt:message key="admin.manageFaxes.resendPrompt" var="manageFaxesResendPromptText"/>
    <fmt:message key="phone.faxExtensionNotDialled" var="manageFaxesExtensionText"/>
    <fmt:message key="admin.manageFaxes.resendFailed" var="manageFaxesResendFailedText"/>
    <fmt:message key="admin.manageFaxes.resendUnconfirmed" var="manageFaxesResendUnconfirmedText"/>
    <fmt:message key="admin.manageFaxes.faxNumbersInvalid" var="manageFaxesFaxNumbersInvalidText"/>
    <fmt:message key="admin.manageFaxes.cancelConfirm" var="manageFaxesCancelConfirmText"/>
    <fmt:message key="admin.manageFaxes.localCancelConfirm" var="manageFaxesLocalCancelConfirmText"/>
    <fmt:message key="admin.manageFaxes.cancelFailed" var="manageFaxesCancelFailedText"/>
    <fmt:message key="admin.manageFaxes.completeConfirm" var="manageFaxesCompleteConfirmText"/>
    <fmt:message key="admin.manageFaxes.completeUnconfirmed" var="manageFaxesCompleteUnconfirmedText"/>
    <fmt:message key="admin.manageFaxes.resentLabel" var="manageFaxesResentLabelText"/>
    <fmt:message key="admin.manageFaxes.errorLabel" var="manageFaxesErrorLabelText"/>
    <fmt:message key="admin.manageFaxes.status.RESENT" var="manageFaxesResentStatusLabelText"/>
    <fmt:message key="admin.manageFaxes.status.CANCELLED" var="manageFaxesCancelledStatusLabelText"/>
    <fmt:message key="admin.manageFaxes.status.RESOLVED" var="manageFaxesResolvedStatusLabelText"/>
    <carlos:script src="/js/manageFaxes.js" defer="defer"
            data-context-path="${pageContext.request.contextPath}"
            data-search-failed="${manageFaxesSearchFailedText}"
            data-extension-notice="${manageFaxesExtensionText}"
            data-resend-prompt="${manageFaxesResendPromptText}"
            data-resend-failed="${manageFaxesResendFailedText}"
            data-resend-unconfirmed="${manageFaxesResendUnconfirmedText}"
            data-fax-numbers-invalid="${manageFaxesFaxNumbersInvalidText}"
            data-cancel-confirm="${manageFaxesCancelConfirmText}"
            data-local-cancel-confirm="${manageFaxesLocalCancelConfirmText}"
            data-cancel-failed="${manageFaxesCancelFailedText}"
            data-complete-confirm="${manageFaxesCompleteConfirmText}"
            data-complete-unconfirmed="${manageFaxesCompleteUnconfirmedText}"
            data-resent-label="${manageFaxesResentLabelText}"
            data-error-label="${manageFaxesErrorLabelText}"
            data-resent-status-label="${manageFaxesResentStatusLabelText}"
            data-cancelled-status-label="${manageFaxesCancelledStatusLabelText}"
            data-resolved-status-label="${manageFaxesResolvedStatusLabelText}"/>
    <style type="text/css">
        form {
            border: none;
            margin: 0px;
            padding: 0px;
        }
    </style>

</head>
<body>
<%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>

<jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>

<div id="bodyrow" class="container-fluid">
    <div id="bodycolumn">

        <form id="reportForm" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/ManageFaxesSearch" method="post">

            <div class="row">
                <legend><fmt:message key="admin.manageFaxes.searchLegend"/></legend>
                <div class="input-group col-md-3">

                    <input class="form-control" type="text" pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$"
                           placeholder="<fmt:message key='admin.manageFaxes.from'/>" id="dateBegin" name="dateBegin" required/>
                    <span class="input-group-text">
                		<i class="fa-solid fa-calendar"></i>
                	</span>
                </div>

                <div class="input-group col-md-3">

                    <input class="form-control" type="text" pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$"
                           placeholder="<fmt:message key='admin.manageFaxes.to'/>" id="dateEnd" name="dateEnd" required/>
                    <span class="input-group-text">
                		<i class="fa-solid fa-calendar"></i>
                	</span>
                </div>
                <div class="col-md-6">
                    <input class="form-control" type="text" placeholder="<fmt:message key='admin.manageFaxes.patientPlaceholder'/>" id="autocompletedemo"/>
                    <input type="hidden" id="demographic_no" name="demographic_no" value="">
                </div>

            </div>

            <div class="row">
                <div class="col-md-5">
                    <select class="form-select" name="oscarUser">
                        <option value="-1"><fmt:message key="admin.manageFaxes.provider"/></option>
                        <c:forEach items="${page.providers}" var="provider">
                            <option value="${carlos:forHtmlAttribute(provider.number)}"><carlos:encode value="${provider.name}"/></option>
                        </c:forEach>
                    </select>
                </div>
                <div class="col-md-5">
                    <select class="form-select" name="team">
                        <option value="-1"><fmt:message key="admin.manageFaxes.team"/></option>
                        <c:forEach items="${page.accounts}" var="account">
                            <option value="${carlos:forHtmlAttribute(account)}"><carlos:encode value="${account}"/></option>
                        </c:forEach>
                    </select>
                </div>
                <div class="col-md-2">
                    <select class="form-select" name="status">
                        <option value="-1"><fmt:message key="admin.manageFaxes.statusLabel"/></option>
                        <c:forEach items="${page.statuses}" var="status">
                            <fmt:message key="admin.manageFaxes.status.${status}" var="statusLabel"/>
                            <option value="${carlos:forHtmlAttribute(status)}"><carlos:encode value="${statusLabel}"/></option>
                        </c:forEach>
                    </select>
                </div>
            </div>

            <div class="row">
                <div class="col-md-12">
                    <input class="btn btn-secondary" type="submit" value="<fmt:message key='admin.manageFaxes.fetch'/>"/>
                    <input class="btn btn-secondary" type="button" value="<fmt:message key='global.reset'/>" id="resetFaxes"/>
                </div>
            </div>

        </form>

        <div class="row">
            <div class="col-md-12">
                <div id="results" style="margin-top:20px;">
                    <!-- container -->
                </div>
            </div>
        </div>
        <div>
            <p><fmt:message key="admin.manageFaxes.statusDefinitions"/></p>
            <dl class="row">
                <dt><fmt:message key="admin.manageFaxes.status.RECEIVED"/></dt>
                <dd><fmt:message key="admin.manageFaxes.statusDescription.RECEIVED"/></dd>
                <dt><fmt:message key="admin.manageFaxes.status.CANCELLED"/></dt>
                <dd><fmt:message key="admin.manageFaxes.statusDescription.CANCELLED"/></dd>
                <dt><fmt:message key="admin.manageFaxes.status.UNKNOWN"/></dt>
                <dd><fmt:message key="admin.manageFaxes.statusDescription.UNKNOWN"/></dd>
                <dt><fmt:message key="admin.manageFaxes.status.WAITING"/></dt>
                <dd><fmt:message key="admin.manageFaxes.statusDescription.WAITING"/></dd>
                <dt><fmt:message key="admin.manageFaxes.status.SENT"/></dt>
                <dd><fmt:message key="admin.manageFaxes.statusDescription.SENT"/></dd>
                <dt><fmt:message key="admin.manageFaxes.status.COMPLETE"/></dt>
                <dd><fmt:message key="admin.manageFaxes.statusDescription.COMPLETE"/></dd>
                <dt><fmt:message key="admin.manageFaxes.status.ERROR"/></dt>
                <dd><fmt:message key="admin.manageFaxes.statusDescription.ERROR"/></dd>
                <dt><fmt:message key="admin.manageFaxes.status.RESENT"/></dt>
                <dd><fmt:message key="admin.manageFaxes.statusDescription.RESENT"/></dd>
                <dt><fmt:message key="admin.manageFaxes.status.RESOLVED"/></dt>
                <dd><fmt:message key="admin.manageFaxes.statusDescription.RESOLVED"/></dd>
            </dl>
        </div>

    </div>    <!-- body column -->
</div> <!-- body row -->

</body>
</html>
