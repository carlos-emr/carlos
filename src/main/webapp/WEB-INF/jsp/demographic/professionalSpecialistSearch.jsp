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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="demographic.contactSearch.titleProfessional"/></title>
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <carlos:stylesheet href="/css/demographic/contact-search.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/demographic/specialist-search.js" defer="defer"/>
    </head>
    <body class="carlos-contact-search-body">

    <form method="post" name="titlesearch"
          action="${pageContext.request.contextPath}/demographic/ViewProfessionalSpecialistSearch"
          data-start="specialist-search"
          data-settings="${carlos:forJsonAttribute(page.settings)}">
        <table class="carlos-contact-search-header" border="0" cellpadding="1" cellspacing="0" role="presentation">
            <tr>
                <td class="searchTitle" colspan="4"><fmt:message key="demographic.contactSearch.titleProfessional"/></td>
            </tr>
            <tr>
                <td class="blueText" width="10%" nowrap>
                    <label for="keyword"><fmt:message key="demographic.contactSearch.searchByName"/></label>
                </td>
                <td valign="middle" rowspan="2" align="left">
                    <input type="text" id="keyword" name="keyword" value="" size="17" maxlength="100" data-start="focus-and-select">
                    <input type="submit" value="<fmt:message key='demographic.contactSearch.search'/>">
                </td>
            </tr>
        </table>
        <table width="95%" border="0" role="presentation">
            <tr>
                <td align="left"><fmt:message key="demographic.contactSearch.resultsBasedOnKeywords"/> <carlos:encode value="${page.keyword}"/>
                </td>
            </tr>
        </table>
        <input type="hidden" name="form" value="${carlos:forHtmlAttribute(page.form)}"/>
        <input type="hidden" name="elementName" value="${carlos:forHtmlAttribute(page.elementName)}"/>
        <input type="hidden" name="elementId" value="${carlos:forHtmlAttribute(page.elementId)}"/>
    </form>

    <center>
        <table class="carlos-contact-search-results carlos-contact-search-results-specialists">
            <tr class="title">
                <th scope="col" width="25%"><strong><fmt:message key="demographic.contactSearch.lastName"/></strong></th>
                <th scope="col" width="20%"><strong><fmt:message key="demographic.contactSearch.firstName"/></strong></th>
                <th scope="col" width="20%"><strong><fmt:message key="demographic.contactSearch.phone"/></strong></th>
            </tr>

            <c:forEach var="contact" items="${page.contacts}" varStatus="i">
                <tr class="carlos-contact-search-row carlos-contact-search-row-centered ${i.index % 2 eq 0 ? 'carlos-contact-search-row-even' : 'carlos-contact-search-row-odd'}"
                    tabindex="0"
                    data-on-click="specialist-search.select"
                    data-on-keydown="specialist-search.key"
                    data-contact-id="${carlos:forHtmlAttribute(contact.id)}"
                    data-contact-name="${carlos:forHtmlAttribute(contact.selectionName)}">
                    <td>${carlos:forHtml(contact.lastName)}</td>
                    <td>${carlos:forHtml(contact.firstName)}</td>
                    <td>${carlos:forHtml(contact.phoneNumber)}</td>
                </tr>
            </c:forEach>
        </table>

        <c:if test="${page.searched and empty page.contacts}"><fmt:message key="demographic.search.noResultsWereFound"/></c:if>
        <br>
        <a href="${pageContext.request.contextPath}/encounter/oscarConsultationRequest/config/ViewShowAllServices">Add/Edit
            Professional Specialist</a></center>
    </body>
</html>
