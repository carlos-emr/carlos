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

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.provideraddrole.msgyoumusttype" var="msgTypeRole"/>
<fmt:message key="admin.provideraddrole.confirmSave" var="msgConfirmSave"/>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${ctx}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.addRole"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
        <carlos:stylesheet href="/css/admin/providerAddRole.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/providerAddRole.js" defer="defer"/>
    </head>
    <body>
    <div data-start="admin.providerAddRole"
         data-roles="${carlos:forJsonAttribute(rolePage.names)}"
         data-msg-type-role="${carlos:forHtmlAttribute(msgTypeRole)}"
         data-msg-confirm-save="${carlos:forHtmlAttribute(msgConfirmSave)}">
        <h4><fmt:message key="admin.admin.addRole"/></h4>

        <span class="alert provider-add-role-alert">
            <c:if test="${rolePage.saved}"><carlos:encode value="${rolePage.name}"/> </c:if>
            <fmt:message key="${rolePage.message}"/>
            <c:if test="${rolePage.saved}"><br><fmt:message key="admin.provideraddrole.title2"/></c:if>
        </span>
        <br><br>
        <div class="card card-body bg-body-tertiary">
            <form method="post" name="baseurl" action="${ctx}/admin/ProviderAddRoleSearch">
                <div class="mb-3">
                    <label class="form-label" for="role_name"><fmt:message key="admin.provideraddrole.rolename"/></label>
                    <div>
                        <input type="text" name="role_name" id="role_name"
                               value="${carlos:forHtmlAttribute(rolePage.name)}"
                               maxlength="30">
                        <%-- The first button of the form: Enter in the field searches. --%>
                        <button type="submit" class="btn btn-secondary search-role"
                                data-on-click="admin.providerAddRole.search"><fmt:message key="admin.provideraddrole.search"/></button>
                    </div>
                </div>
                <div class="mb-3">
                    <div>
                        <c:if test="${rolePage.addable or rolePage.renamable}">
                        <input type="hidden" name="searchedName" value="${carlos:forHtmlAttribute(rolePage.name)}"/>
                        <button type="submit" class="btn btn-primary save-role"
                                formaction="${ctx}/admin/${rolePage.addable ? 'ProviderAddRoleAdd' : 'ProviderAddRoleSave'}"
                                data-on-click="admin.providerAddRole.save"><fmt:message key="admin.resourcebaseurl.btnSave"/></button>
                        </c:if>
                    </div>
                </div>
            </form>
        </div>
    </div>
    </body>
</html>
