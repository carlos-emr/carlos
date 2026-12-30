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
<%@ page
        import="io.github.carlos_emr.carlos.commn.dao.FaxConfigDao, io.github.carlos_emr.carlos.commn.model.FaxConfig, io.github.carlos_emr.carlos.commn.model.FaxJob" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.ProviderDataDao, io.github.carlos_emr.carlos.commn.model.ProviderData" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="java.util.List, java.util.Collections" %>
<%@ page import="java.util.ResourceBundle, io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.fax" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.fax");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%
    ResourceBundle bundle = LocaleUtils.getBundle(request.getLocale());
%>


<!DOCTYPE html>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>

    <title><fmt:message key="admin.manageFaxes.title"/></title>
    <meta name="viewport" content="width=device-width,initial-scale=1.0">
    <link rel="stylesheet" href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" type="text/css"/>
    <link rel="stylesheet" href="<%=request.getContextPath() %>/css/fontawesome-all.min.css" type="text/css"/>
    <link href="<%=request.getContextPath() %>/library/flatpickr/flatpickr.min.css" rel="stylesheet" type="text/css"/>
    <link rel="stylesheet"
          href="<%=request.getContextPath() %>/library/jquery/jquery-ui-1.14.2.min.css"/>

    <script type="text/javascript" src="<%=request.getContextPath() %>/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" integrity="sha384-S6UozSaJNgQ3D6xkw7/BaHA8K8HtFnBVZZTHl7/szX4B0hR+NL+oxT2aUWIHRvWY"></script>
    <script type="text/javascript" src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js" integrity="sha384-rrYZg18h8Kng0xHt9B6RkvjX4SYWmG8jlKHtH2q2PvoEk9S6Y4afq1Y5t9ouXU6b"></script>
    <script type="text/javascript" src="<%=request.getContextPath() %>/library/jquery/jquery-ui-1.14.2.min.js" integrity="sha384-tBcEcHGtNy7/Mx08+YxuvQ6v6s0N2jgehtFiT+bLtGwTj/txXtB/L5GqXfggm5sS"></script>
    <script type="text/javascript" src="<%=request.getContextPath() %>/library/flatpickr/flatpickr.min.js" integrity="sha384-0DtMdCQCFL8O5lXJYl4eGBuRsCtqCfnkUr/L//e5gjGSBLG5U2ITNQ4YJq1pD1mE"></script>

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
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/manageFaxes.js" integrity="sha384-wyxIWCzPvSNbrjzQK60GqASyUsxTQ6x1CfX0Gngv642Z3rbC9yVOzUgwvdMnpUle"
            data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
            data-search-failed="${carlos:forHtmlAttribute(manageFaxesSearchFailedText)}"
            data-extension-notice="${carlos:forHtmlAttribute(manageFaxesExtensionText)}"
            data-resend-prompt="${carlos:forHtmlAttribute(manageFaxesResendPromptText)}"
            data-resend-failed="${carlos:forHtmlAttribute(manageFaxesResendFailedText)}"
            data-resend-unconfirmed="${carlos:forHtmlAttribute(manageFaxesResendUnconfirmedText)}"
            data-fax-numbers-invalid="${carlos:forHtmlAttribute(manageFaxesFaxNumbersInvalidText)}"
            data-cancel-confirm="${carlos:forHtmlAttribute(manageFaxesCancelConfirmText)}"
            data-local-cancel-confirm="${carlos:forHtmlAttribute(manageFaxesLocalCancelConfirmText)}"
            data-cancel-failed="${carlos:forHtmlAttribute(manageFaxesCancelFailedText)}"
            data-complete-confirm="${carlos:forHtmlAttribute(manageFaxesCompleteConfirmText)}"
            data-complete-unconfirmed="${carlos:forHtmlAttribute(manageFaxesCompleteUnconfirmedText)}"
            data-resent-label="${carlos:forHtmlAttribute(manageFaxesResentLabelText)}"
            data-error-label="${carlos:forHtmlAttribute(manageFaxesErrorLabelText)}"
            data-resent-status-label="${carlos:forHtmlAttribute(manageFaxesResentStatusLabelText)}"
            data-cancelled-status-label="${carlos:forHtmlAttribute(manageFaxesCancelledStatusLabelText)}"
            data-resolved-status-label="${carlos:forHtmlAttribute(manageFaxesResolvedStatusLabelText)}"></script>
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

        <form id="reportForm" action="<%=request.getContextPath()%>/admin/ManageFaxes">

            <input type="hidden" name="method" value="fetchFaxStatus"/>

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

                        <%
                            ProviderDataDao providerDataDao = SpringUtils.getBean(ProviderDataDao.class);
                            List<ProviderData> providerDataList = providerDataDao.findAll(false);
                            Collections.sort(providerDataList, ProviderData.LastNameComparator);

                            for (ProviderData providerData : providerDataList) {
                        %>
                        <option value="<carlos:encode value='<%= providerData.getId() %>' context="htmlAttribute"/>"><carlos:encode value='<%= providerData.getLastName() + ", " + providerData.getFirstName() %>'/>
                        </option>

                        <%
                            }
                        %>
                    </select>
                </div>
                <div class="col-md-5">
                    <select class="form-select" name="team">
                        <option value="-1"><fmt:message key="admin.manageFaxes.team"/></option>
                        <%
                            FaxConfigDao faxConfigDao = SpringUtils.getBean(FaxConfigDao.class);
                            List<FaxConfig> faxConfigList = faxConfigDao.findAll(null, null);

                            for (FaxConfig faxConfig : faxConfigList) {
                        %>
                        <option value="<carlos:encode value='<%= faxConfig.getFaxUser() %>' context="htmlAttribute"/>"><carlos:encode value='<%= faxConfig.getFaxUser() %>' context="html"/>
                        </option>
                        <%
                            }
                        %>
                    </select>
                </div>
                <div class="col-md-2">
                    <select class="form-select" name="status">
                        <option value="-1"><fmt:message key="admin.manageFaxes.statusLabel"/></option>

                        <%
                            for (FaxJob.STATUS status : FaxJob.STATUS.values()) {
                                String statusLabel = bundle.getString("admin.manageFaxes.status." + status.name());
                        %>
                        <option value="<carlos:encode value='<%= status.name() %>' context="htmlAttribute"/>"><carlos:encode value='<%= statusLabel %>' context="html"/>
                        </option>
                        <%
                            }
                        %>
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
