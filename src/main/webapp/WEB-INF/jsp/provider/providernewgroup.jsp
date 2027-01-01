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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/provider/providerNewGroup.js" defer="defer"/>
        <title><fmt:message key="provider.providernewgroup.title"/></title>
    </head>

    <body>

    <div class="container-fluid p-3" data-start="provider.newGroup">

        <div class="page-header-bar">
            <h4 class="page-header-title">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" viewBox="0 0 16 16" class="page-header-icon" aria-hidden="true">
                    <path d="M6 8a3 3 0 1 0 0-6 3 3 0 0 0 0 6m2-3a2 2 0 1 1-4 0 2 2 0 0 1 4 0m4 8c0 1-1 1-1 1H1s-1 0-1-1 1-4 6-4 6 3 6 4m-1-.004c-.001-.246-.154-.986-.832-1.664C9.516 10.68 8.289 10 6 10s-3.516.68-4.168 1.332c-.678.678-.83 1.418-.832 1.664z"/>
                    <path fill-rule="evenodd" d="M13.5 5a.5.5 0 0 1 .5.5V7h1.5a.5.5 0 0 1 0 1H14v1.5a.5.5 0 0 1-1 0V8h-1.5a.5.5 0 0 1 0-1H13V5.5a.5.5 0 0 1 .5-.5"/>
                </svg>
                &nbsp;<fmt:message key="provider.providernewgroup.msgTitle"/>
            </h4>
        </div>

    <%-- Saving is provider/SaveMyGroup and deleting members provider/DeleteMyGroupMembers; this page
         only renders the form. --%>
    <fmt:message key="provider.providernewgroup.msgNoGroup" var="noGroupMsg"/>
    <form name="UPDATEPRE" method="post" action="${pageContext.request.contextPath}/provider/SaveMyGroup"
          data-on-submit="provider.checkNewGroupForm"
          data-no-group-msg="${carlos:forHtmlAttribute(noGroupMsg)}">
        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>">

        <div class="bg-light border rounded p-3 mb-3">
            <div class="row mb-3">
                <label class="col-sm-3 col-form-label fw-bold" for="mygroup_no"><fmt:message key="provider.providernewgroup.msgGroupNo"/></label>
                <div class="col-sm-9 d-flex align-items-center gap-2">
                    <input type="text" id="mygroup_no" name="mygroup_no" class="form-control form-control-sm" style="width: 120px;" maxlength="10"
                           data-start="focus-and-select">
                    <small class="text-muted"><fmt:message key="provider.providernewgroup.msgMaxChars"/></small>
                </div>
            </div>

            <table class="table table-sm table-bordered mb-0">
                <thead class="table-light">
                <tr>
                    <th scope="col" style="width: 80px;" class="text-center"><fmt:message key="provider.providernewgroup.select"/></th>
                    <th scope="col"><fmt:message key="provider.providernewgroup.provider"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${page.providers}" var="provider" varStatus="line">
                <tr>
                    <td class="text-center">
                        <input type="checkbox" class="form-check-input provider-check" name="data${line.count}" value="${line.count}"
                               aria-label="${carlos:forHtmlAttribute(provider.lastName)}, ${carlos:forHtmlAttribute(provider.firstName)}">
                        <input type="hidden" name="provider_no${line.count}" value="${carlos:forHtmlAttribute(provider.providerNo)}">
                        <input type="hidden" name="last_name${line.count}" value="${carlos:forHtmlAttribute(provider.lastName)}">
                        <input type="hidden" name="first_name${line.count}" value="${carlos:forHtmlAttribute(provider.firstName)}">
                    </td>
                    <td><carlos:encode value="${provider.lastName}" context="html"/>, <carlos:encode value="${provider.firstName}" context="html"/></td>
                </tr>
                </c:forEach>
                </tbody>
                <tfoot>
                <tr class="table-light">
                    <td class="text-center" colspan="2">
                        <button type="button" class="link-button" data-on-click="provider.checkAllGroupProviders"><fmt:message key="provider.providernewgroup.checkAll"/></button>
                        | <button type="button" class="link-button" data-on-click="provider.clearAllGroupProviders"><fmt:message key="provider.providernewgroup.clearAll"/></button>
                    </td>
                </tr>
                </tfoot>
            </table>
        </div>

        <div class="d-flex align-items-center">
            <input type="submit" class="btn btn-primary btn-sm"
                   value="<fmt:message key="provider.providernewgroup.btnSave"/>">
            <input type="button" class="btn btn-secondary btn-sm ms-2"
                   value="<fmt:message key="global.btnBack"/>"
                   data-on-click="go-back">
        </div>

    </form>
    </div>

    </body>
</html>
