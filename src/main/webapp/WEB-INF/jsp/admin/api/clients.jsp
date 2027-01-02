<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Page role: Renders REST (OAuth) client and access token administration for CARLOS EMR.
  Keep request setup in ApiClientController and use CARLOS encoding helpers for dynamic output.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.api.clients.deleteTitle" var="apiClientsDeleteTitleMsg"/>
<fmt:message key="admin.api.clients.revokeTitle" var="apiClientsRevokeTitleMsg"/>
<fmt:message key="admin.api.clients.addClient" var="apiClientsAddClientMsg"/>
<fmt:message key="admin.api.clients.cancel" var="apiClientsCancelMsg"/>
<fmt:message key="admin.api.clients.addNew" var="apiClientsAddNewMsg"/>
<fmt:message key="admin.api.clients.createClient" var="apiClientsCreateClientMsg"/>
<carlos:scriptPolicy/>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN"
"http://www.w3.org/TR/html4/loose.dtd">
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.api.clients.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery.validate-1.21.0.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/admin/apiClients.js" defer="defer"/>
</head>

<body vlink="#0000FF" class="BodyStyle">
<div id="apiClientsPage"
     data-start="admin.apiClients"
     data-list-clients-url="${pageContext.request.contextPath}/admin/api/clientManageList"
     data-list-tokens-url="${pageContext.request.contextPath}/admin/api/clientManageListTokens"
     data-revoke-token-url="${pageContext.request.contextPath}/admin/api/clientManageRevokeToken"
     data-delete-client-url="${pageContext.request.contextPath}/admin/api/clientManageDelete"
     data-add-client-url="${pageContext.request.contextPath}/admin/api/clientManageAdd"
     data-delete-icon-url="${pageContext.request.contextPath}/images/Delete16.gif"
     data-delete-title="${carlos:forHtmlAttribute(apiClientsDeleteTitleMsg)}"
     data-revoke-title="${carlos:forHtmlAttribute(apiClientsRevokeTitleMsg)}"
     data-add-client-label="${carlos:forHtmlAttribute(apiClientsAddClientMsg)}"
     data-cancel-label="${carlos:forHtmlAttribute(apiClientsCancelMsg)}">

    <h4><fmt:message key="admin.api.clients.heading"/></h4>
    <table id="clientTable" name="clientTable" class="table table-bordered table-striped table-hover table-sm">
        <thead>
        <tr>
            <th><fmt:message key="admin.api.clients.table.name"/></th>
            <th><fmt:message key="admin.api.clients.table.clientKey"/></th>
            <th><fmt:message key="admin.api.clients.table.uri"/></th>
            <th><fmt:message key="admin.api.clients.table.tokenTtl"/></th>
            <th><fmt:message key="admin.api.clients.table.actions"/></th>
        </tr>
        </thead>
        <tbody></tbody>
    </table>
    <input type="button" class="btn btn-primary"
           value="${carlos:forHtmlAttribute(apiClientsAddNewMsg)}"
           data-on-click="admin.apiClients.openDialog"/>
    <hr/>
    <h4><fmt:message key="admin.api.clients.tokensHeading"/></h4>
    <table id="tokenTable" name="tokenTable" class="table table-bordered table-striped table-hover table-sm">
        <thead>
        <tr>
            <th><fmt:message key="admin.api.clients.table.id"/></th>
            <th><fmt:message key="admin.api.clients.table.ttlSeconds"/></th>
            <th><fmt:message key="admin.api.clients.table.issued"/></th>
            <th><fmt:message key="admin.api.clients.table.provider"/></th>
            <th><fmt:message key="admin.api.clients.table.actions"/></th>
        </tr>
        </thead>
        <tbody></tbody>
    </table>

    <hr/>
    <%-- The endpoints are shown on the origin the browser used, filled in by apiClients.js. Tomcat's own view of the
         scheme, host and port is the front door's, which behind a port-forward is not the address an
         administrator or a client uses. --%>
    <table class="table table-bordered table-striped table-hover table-sm">
        <tr>
            <td><fmt:message key="admin.api.clients.tempCredentialRequest"/></td>
            <td data-carlos-browser-origin><carlos:encode value="${pageContext.request.contextPath}/ws/oauth/initiate"/></td>
        </tr>
        <tr>
            <td><fmt:message key="admin.api.clients.resourceOwnerAuthorizationUri"/></td>
            <td data-carlos-browser-origin><carlos:encode value="${pageContext.request.contextPath}/ws/oauth/authorize"/></td>
        </tr>
        <tr>
            <td><fmt:message key="admin.api.clients.tokenRequestUri"/></td>
            <td data-carlos-browser-origin><carlos:encode value="${pageContext.request.contextPath}/ws/oauth/token"/></td>
        </tr>
    </table>

    <div id="new-form" title="${carlos:forHtmlAttribute(apiClientsCreateClientMsg)}">
        <p class="validateTips"></p>
        <form>
            <fieldset>
                <div class="mb-3">
                    <label class="form-label" for="clientName"><fmt:message key="admin.api.clients.name"/>:</label>
                    <div>
                        <input type="text" name="clientName" id="clientName"/>
                    </div>
                </div>
                <div class="mb-3">
                    <label class="form-label" for="clientURI"><fmt:message key="admin.api.clients.uri"/>:</label>
                    <div>
                        <input type="text" name="clientURI" id="clientURI"/>
                    </div>
                </div>
                <div class="mb-3">
                    <label class="form-label" for="lifetime"><fmt:message key="admin.api.clients.tokenLifetime"/>:</label>
                    <div>
                        <input type="text" name="lifetime" id="lifetime"/>
                    </div>
                </div>
            </fieldset>
        </form>
    </div>
</div>
</body>
</html>
