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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.search.btnSubmit" var="searchBtnLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.providersearchrecordshtm.title"/></title>
        <carlos:stylesheet href="/web.css"/>
        <carlos:stylesheet href="/css/admin/providerSearch.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/providersearchrecordshtm.js" defer="defer"/>
    </head>

    <body class="provider-search-body">
    <div class="provider-search-wrapper">
        <table class="provider-search-banner" role="presentation">
            <tr>
                <th><fmt:message key="admin.providersearchrecordshtm.description"/></th>
            </tr>
        </table>

        <form method="post" action="${pageContext.request.contextPath}/admin/ViewProviderSearchResults"
              name="searchprovider" data-on-submit="admin.providerSearch.lowercaseKeyword">
            <table class="provider-search-criteria-table" role="presentation">
                <tr>
                    <td rowspan="2" class="provider-search-criteria-label">
                        <b><i><fmt:message key="admin.search.formSearchCriteria"/></i></b></td>
                    <td class="provider-search-criteria-option">
                        <input type="radio" checked name="search_mode" value="search_name"
                               data-on-click="admin.providerSearch.focusKeyword">
                        <fmt:message key="admin.providersearch.formLastName"/></td>
                    <td class="provider-search-criteria-option">
                        <input type="radio" name="search_mode" value="search_providerno"
                               data-on-click="admin.providerSearch.focusKeyword">
                        <fmt:message key="admin.providersearch.formNo"/></td>
                    <td class="provider-search-criteria-option">
                        <input type="checkbox" name="search_status" value="1">
                        <fmt:message key="admin.providersearch.formActiveStatus"/><br/>
                        <input type="checkbox" name="search_status" value="0">
                        <fmt:message key="admin.providersearch.formInactiveStatus"/></td>
                    <td rowspan="2" class="provider-search-criteria-input">
                        <input type="text" name="keyword" size="17" maxlength="100" data-start="focus-and-select">
                        <input type="hidden" name="orderby" value="last_name">
                        <input type="hidden" name="limit1" value="0">
                        <INPUT TYPE="hidden" NAME="limit2" VALUE="10000">
                        <input type="submit" name="button"
                               value="${carlos:forHtmlAttribute(searchBtnLabel)}" size="17"></td>
                </tr>
            </table>
        </form>
    </div>
    </body>
</html>
