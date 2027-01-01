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
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/provider/providerDisplayMyGroup.js" defer="defer"/>
        <title><fmt:message key="provider.providerdisplaymygroup.title"/></title>
    </head>

    <body>
    <div class="container-fluid p-3" data-start="provider.displayMyGroup">

        <div class="page-header-bar">
            <h4 class="page-header-title">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" viewBox="0 0 16 16" class="page-header-icon" aria-hidden="true">
                    <path d="M7 14s-1 0-1-1 1-4 5-4 5 3 5 4-1 1-1 1zm4-6a3 3 0 1 0 0-6 3 3 0 0 0 0 6m-5.784 6A2.24 2.24 0 0 1 5 13c0-1.355.68-2.75 1.936-3.72A6.3 6.3 0 0 0 5 9c-4 0-5 3-5 4s1 1 1 1zM4.5 8a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5"/>
                </svg>
                &nbsp;<fmt:message key="provider.providerdisplaymygroup.msgTitle"/>
            </h4>
        </div>

    <%-- provider/DeleteMyGroupMembers leads back to this list. Each checkbox is named
         <mygroup_no><provider_no> with the value <mygroup_no>; see MyGroupMembershipService. --%>
    <form name="UPDATEPRE" method="post" action="${pageContext.request.contextPath}/provider/DeleteMyGroupMembers">
        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>">

        <table class="table table-sm table-bordered mb-0">
            <thead class="table-light">
            <tr>
                <th scope="col" style="width:10%" class="text-center" colspan="2"><fmt:message key="provider.providerdisplaymygroup.msgGroupNo"/></th>
                <th scope="col" class="text-center"><fmt:message key="provider.providerdisplaymygroup.msgProvider"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${page.members}" var="member">
            <tr class="${member.highlighted ? '' : 'table-light'}">
                <td style="width:10%" class="text-center">
                    <input type="checkbox" class="form-check-input"
                           name="${carlos:forHtmlAttribute(member.checkboxName)}"
                           value="${carlos:forHtmlAttribute(member.groupNo)}"
                           aria-label="${carlos:forHtmlAttribute(member.providerName)}">
                </td>
                <td class="text-center"><carlos:encode value="${member.groupNo}" context="html"/></td>
                <td class="text-center"><carlos:encode value="${member.providerName}" context="html"/></td>
            </tr>
            </c:forEach>
            </tbody>
        </table>

        <div class="d-flex align-items-center mt-3">
            <fmt:message key="provider.providerdisplaymygroup.confirmDelete" var="confirmDeleteMsg"/>
            <fmt:message key="provider.providerdisplaymygroup.btnDelete" var="btnDeleteLabel"/>
            <fmt:message key="provider.providerdisplaymygroup.btnNew" var="btnNewLabel"/>
            <fmt:message key="global.btnBack" var="btnBackLabel"/>
            <input type="submit" class="btn btn-danger btn-sm"
                   value="${carlos:forHtmlAttribute(btnDeleteLabel)}"
                   data-on-click="provider.confirmDeleteGroup"
                   data-confirm-message="${carlos:forHtmlAttribute(confirmDeleteMsg)}">
            <%-- Opening the new-group form changes nothing, so it is a plain link. --%>
            <a class="btn btn-primary btn-sm ms-2"
               href="${pageContext.request.contextPath}/provider/ViewProviderNewGroup"><carlos:encode value="${btnNewLabel}"/></a>
            <input type="button" class="btn btn-secondary btn-sm ms-2"
                   value="${carlos:forHtmlAttribute(btnBackLabel)}"
                   data-on-click="provider.closeOrBack">
        </div>

    </form>
    </div>

    </body>
</html>
