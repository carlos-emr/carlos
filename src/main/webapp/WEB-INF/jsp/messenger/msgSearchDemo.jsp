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
  msgSearchDemo.jsp - Demographic search popup hand-over for Messenger.

  Rendered via /demographic/DemographicLinkMsg (DemographicSearchController#choosePatientForMessage).
  Client behavior lives in /js/messenger/msgSearchDemo.js.

  @since 2003
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Demographic Search</title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/messenger/messengerCommon.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/messenger/msgSearchDemo.js" defer="defer"/>
</head>
<body>
<div data-start="messenger.msgSearchDemo"
     data-first-search="${carlos:forHtmlAttribute(param.firstSearch)}"
     data-demographic-no="${carlos:forHtmlAttribute(param.demographic_no)}"
     data-keyword="${carlos:forHtmlAttribute(param.keyword)}">
    <form method="post" name="titlesearch" action="${pageContext.request.contextPath}/demographic/DemographicSearch">
        <table class="msg-search-outer" role="presentation">
            <tr>
                <td colspan="6" class="RowTop"><b><fmt:message key="demographic.zdemographicfulltitlesearch.msgSearch"/></b></td>
            </tr>
            <tr>
                <td>
                    <table class="msg-search-inner" role="presentation">
                        <tr>
                            <td class="msg-search-pad-col"></td>
                            <td class="msg-search-nowrap"></td>
                            <td class="msg-search-nowrap"></td>
                            <td class="valign-middle align-left" rowspan="2">
                                <input type="text"
                                       name="keyword"
                                       value="${carlos:forHtmlAttribute(param.keyword)}"
                                       size="17"
                                       maxlength="100"/>
                                <input type="hidden" name="outofdomain" value=""/>
                                <input type="hidden" name="search_mode" value="${carlos:forHtmlAttribute(empty param.search_mode ? 'search_name' : param.search_mode)}"/>
                                <input type="hidden" name="orderby" value="last_name, first_name"/>
                                <input type="hidden" name="limit1" value="0"/>
                                <input type="hidden" name="limit2" value="10"/>
                                <input type="hidden" name="ptstatus" value="active"/>
                                <input type="hidden" name="fromMessenger" value="true"/>
                                <input type="submit"
                                       value="<fmt:message key="demographic.zdemographicfulltitlesearch.msgSearch"/>"
                                       title="<fmt:message key="demographic.zdemographicfulltitlesearch.tooltips.searchActive"/>"/>
                                &nbsp;&nbsp;&nbsp;
                                <input type="button"
                                       data-on-click="messenger.searchInactive"
                                       title="<fmt:message key="demographic.zdemographicfulltitlesearch.tooltips.searchInactive"/>"
                                       value="<fmt:message key="demographic.search.Inactive"/>"/>
                                <input type="button"
                                       data-on-click="messenger.searchAll"
                                       title="<fmt:message key="demographic.zdemographicfulltitlesearch.tooltips.searchAll"/>"
                                       value="<fmt:message key="demographic.search.All"/>"/>
                            </td>
                        </tr>
                        <tr>
                            <td class="msg-search-nowrap"></td>
                            <td class="msg-search-nowrap"></td>
                            <td class="msg-search-nowrap"></td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
    </form>
</div>
</body>
</html>
