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
  Purpose: Render the administrator's prevention lot-number search form.
  Features: Keyword focus/normalization and repeated searches through the results
  action, with a CSRF token for the POST form.
  Parameters: The initial view requires no search parameters. The form submits
  keyword and search_mode to LotNrSearchResults; session roles control access.
  Script: /js/admin/vaccineLot.js.
  @since 2026-09-17
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.lotnrsearch.btnSubmit" var="submitLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.lotnrsearchrecordshtm.title"/></title>
        <carlos:stylesheet href="/web.css"/>
        <carlos:stylesheet href="/css/admin/vaccineLot.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/admin/vaccineLot.js" defer="defer"/>
    </head>

    <body class="lotnr-page">
    <%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
    <div class="lotnr-center">
        <table class="lotnr-banner">
            <tr class="lotnr-banner-primary">
                <th><fmt:message key="admin.lotnrsearchrecordshtm.description"/></th>
            </tr>
        </table>

        <form method="post" action="${pageContext.request.contextPath}/admin/LotNrSearchResults" name="searchlotnr"
              data-start="admin.lotnr.searchForm" data-on-submit="admin.lotnr.lowercaseKeyword">
            <table class="lotnr-search-panel">
                <tr>
                    <td rowspan="2" class="lotnr-search-label"><b><i><fmt:message key="admin.search.formSearchCriteria"/></i></b></td>
                    <td class="lotnr-search-mode">
                        <label>
                            <input type="radio" checked="checked" name="search_mode" value="search_prev"
                                   data-on-click="admin.lotnr.focusKeyword">
                            <fmt:message key="admin.lotnrsearch.prevention"/>
                        </label>
                    </td>
                    <td rowspan="2">
                        <input type="text" name="keyword" size="17" maxlength="100">
                        <input type="hidden" name="orderby" value="prevention_type">
                        <input type="hidden" name="limit1" value="0">
                        <input type="hidden" name="limit2" value="10">
                        <input type="submit" name="button" value="${carlos:forHtmlAttribute(submitLabel)}">
                    </td>
                </tr>
            </table>
        </form>

        <p><fmt:message key="admin.providersearchrecordshtm.msgInstructions"/></p>
    </div>
    </body>
</html>
