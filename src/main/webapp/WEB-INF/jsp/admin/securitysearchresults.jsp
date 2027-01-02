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
<%-- The list of the login records, with the search that made it. --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
        <title><fmt:message key="admin.securitysearchresults.title"/></title>
        <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/dataTable.js" defer="defer"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    </head>
    <body>
    <h4><i class="fa-solid fa-magnifying-glass" title=""></i>&nbsp;<fmt:message key="admin.securitysearchresults.description"/></h4>
    <div name="alert" style="display:none;" class="alert alert-danger"></div>
    <div class="card card-body bg-body-tertiary">
        <form method="post" action="${ctx}/admin/SecuritySearchResults" name="searchprovider">
            <table role="presentation" style="width:100%">
                <tr>
                    <td style="text-align:right; vertical-align:middle"><b id="criteria"><i><fmt:message key="admin.securitysearchrecordshtm.msgCriteria"/></i></b>&nbsp;&nbsp;
                    </td>
                    <td style="white-space: nowrap;">
                        <input type="radio" name="search_mode" value="search_username" aria-labelledby="by-user-name">
                        <span id="by-user-name"><fmt:message key="admin.securityrecord.formUserName"/></span></td>
                    <td style="white-space: nowrap;">
                        <input type="radio" checked name="search_mode"
                               value="search_providerno" aria-labelledby="by-provider-no"> <span id="by-provider-no"><fmt:message key="admin.securityrecord.formProviderNo"/></span></td>
                    <td style="vertical-align:middle; text-align:left">
                        <div class="input-group" name="keywordwrap">
                            <input type="text" name="keyword" class="form-control" maxlength="100" aria-labelledby="criteria" data-start="focus-and-select">
                            <button type="submit" name="button" class="btn input-group-text" style="height:30px; width:30px;">
                                <i class="fa-solid fa-magnifying-glass"
                                   title="<fmt:message key="admin.securitysearchrecordshtm.btnSearch"/>"></i></button>
                        </div>
                        <input type="hidden" name="orderby" value="user_name">
                        <input type="hidden" name="limit1" value="0">
                        <input type="hidden" name="limit2" value="10000">
                    </td>
                </tr>
            </table>
        </form>
    </div>
    <table role="presentation" style="width:100%">
        <tr>
            <td style="text-align:left"><i><fmt:message key="admin.search.keywords"/></i>:
                <carlos:encode value="${page.keyword}"/>
            </td>
        </tr>
    </table>
    <table style="width:100%" id="tblResults" class="table table-hover table-striped table-sm" data-start="data-table"
           data-language='{"url": "${ctx}/library/DataTables/i18n/<fmt:message key="global.i18n.datatablescode"/>.json"}'>
        <thead>
        <tr>
            <th style="text-align:center; width:20%"><b><fmt:message key="admin.securityrecord.formUserName"/></b></th>
            <th style="text-align:center; width:40%"><b><fmt:message key="admin.securityrecord.formPassword"/></b></th>
            <th style="text-align:center; width:20%"><b><fmt:message key="admin.securityrecord.formProviderNo"/></b></th>
            <th style="text-align:center; width:20%"><b><fmt:message key="admin.securityrecord.formPIN"/></b></th>
        </tr>
        </thead>
        <c:forEach items="${page.logins}" var="login">
        <tr>
            <td>
                <a href="${ctx}/admin/ViewSecurityUpdateSecurity?keyword=${carlos:forUriComponent(login.number)}"><carlos:encode value="${login.userName}"/>
                </a></td>
            <td style="text-align:center">*********</td>
            <td style="text-align:center"><carlos:encode value="${login.providerNo}"/></td>
            <td style="text-align:center">****</td>
        </tr>
        </c:forEach>
    </table>
    <br>
    <p><fmt:message key="admin.securitysearchresults.msgClickForDetail"/></p>
    </body>
</html>
