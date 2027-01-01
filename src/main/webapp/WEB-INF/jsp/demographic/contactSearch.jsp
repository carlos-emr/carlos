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

<%--
Purpose: Search the contact directory and return a selection to the opener.
Features: Punctuation-safe JSON handoff, with a legacy form fallback.
Parameters: form, elementId and elementName identify opener fields; keyword is the
            beginning of a last name, or "last name, first name".
@since 2026.08 punctuation-safe selection handoff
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
        <title><fmt:message key="demographic.contactSearch.title"/></title>
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <carlos:stylesheet href="/css/demographic/contact-search.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/demographic/contact-search.js" defer="defer"/>
    </head>
    <body>

    <form method="post" name="titlesearch"
          action="${pageContext.request.contextPath}/demographic/ViewContactSearch"
          data-start="contact-search"
          data-settings="${carlos:forJsonAttribute(page.settings)}">
        <table class="carlos-contact-search-header" role="presentation">
            <tr>
                <td class="searchTitle" colspan="4"><fmt:message key="demographic.contactSearch.title"/></td>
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
        <table role="presentation">
            <tr>
                <td align="left"><fmt:message key="demographic.contactSearch.resultsBasedOnKeywords"/> <carlos:encode value="${page.keyword}"/>
                </td>
            </tr>
        </table>
        <input type="hidden" name="form" value="${carlos:forHtmlAttribute(page.form)}"/>
        <input type="hidden" name="elementName" value="${carlos:forHtmlAttribute(page.elementName)}"/>
        <input type="hidden" name="elementId" value="${carlos:forHtmlAttribute(page.elementId)}"/>
    </form>

    <table class="carlos-contact-search-results">
        <tr class="title">
            <th scope="col"><fmt:message key="demographic.contactSearch.specialty"/></th>
            <th scope="col"><fmt:message key="demographic.contactSearch.lastName"/></th>
            <th scope="col"><fmt:message key="demographic.contactSearch.firstName"/></th>
            <th scope="col"><fmt:message key="demographic.contactSearch.phone"/></th>
        </tr>

        <c:forEach var="contact" items="${page.contacts}" varStatus="i">
            <tr class="carlos-contact-search-row ${i.index % 2 eq 0 ? 'carlos-contact-search-row-even' : 'carlos-contact-search-row-odd'}"
                tabindex="0"
                data-on-click="contact-search.select"
                data-on-keydown="contact-search.key"
                data-contact-id="${carlos:forHtmlAttribute(contact.id)}"
                data-contact-name="${carlos:forHtmlAttribute(contact.selectionName)}">
                <td></td>
                <td>${carlos:forHtml(contact.lastName)}</td>
                <td>${carlos:forHtml(contact.firstName)}</td>
                <td>${carlos:forHtml(contact.residencePhone)}</td>
            </tr>
        </c:forEach>
    </table>

    <c:if test="${page.searched and empty page.contacts}"><fmt:message key="demographic.search.noResultsWereFound"/></c:if>
    <br>
    <a href="${pageContext.request.contextPath}/demographic/ContactAdd"><fmt:message key="demographic.contactSearch.addEditContact"/></a>
    </body>
</html>
