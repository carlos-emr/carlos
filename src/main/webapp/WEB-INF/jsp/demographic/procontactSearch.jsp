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
    Search popup for professional contacts, opened by the Contacts editor
    (ManageContacts.jsp) and by the Health Care Team panel (manageHealthCareTeam.jsp).
    Features: name search over external professional contacts (or, with list=all,
    professional specialists too) and "Add/Edit Professional Contact".
    Parameters: form, elementName and elementId name the opener's fields that a
    picked result fills (or the popUpData callback when the opener has one);
    keyword and contactRole prefill the add form; contactType is the kind of
    contact the opener is choosing: 2 (DemographicContact.TYPE_CONTACT) from the
    Contacts editor's External row, which creates an external professional contact;
    anything else, including no value, is treated as 3
    (TYPE_PROFESSIONALSPECIALIST), the Health Care Team panel's choice.
    The Add link hands form/elementName/elementId on to the add form as
    parentForm/parentElementName/parentElementId so it can fill the row.
    @since 2026.08 (#4987)
--%>

<!--
/*
*
* This software is published under the GPL GNU General Public License.
* This program is free software; you can redistribute it and/or
* modify it under the terms of the GNU General Public License
* as published by the Free Software Foundation; either version 3
* of the License, or (at your option) any later version. *
* This program is distributed in the hope that it will be useful,
* but WITHOUT ANY WARRANTY; without even the implied warranty of
* MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
* GNU General Public License for more details.
* You should have received a copy of the GNU General Public License
* along with this program; if not, write to the Free Software
* Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA. *
*
* <OSCAR TEAM>
*/
-->
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="demographic.contactSearch.titleProfessional"/></title>
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/demographic/procontact-search.js" defer="defer"/>
        <style>
            .procontact-results {
                width: 100%;
                text-align: left;
                border-collapse: separate;
                border-spacing: 1px;
                background-color: #ABABAB;
            }
            .procontact-results th,
            .procontact-results td {
                padding: 2px;
            }
            .procontact-results-heading {
                background-color: white;
            }
            .procontact-row-even {
                background-color: #EEEEFF;
            }
            .procontact-row-odd {
                background-color: ivory;
            }
            .procontact-row:hover {
                cursor: pointer;
                background-color: pink;
            }
            .procontact-add-link {
                font: inherit;
                display: block;
                margin: 10px;
            }
        </style>
    </head>
    <body class="BodyStyle">

    <form method="post" name="titlesearch"
          action="${pageContext.request.contextPath}/demographic/ViewProContactSearch"
          data-start="procontact-search"
          data-settings="${carlos:forJsonAttribute(page.settings)}">

        <table class="MainTable" role="presentation">

            <tr class="MainTableTopRow">
                <td class="MainTableTopRowLeftColumn" style="width:20%"><fmt:message key="demographic.contactSearch.titleProfessional"/></td>
                <td class="MainTableTopRowRightColumn">
                    <table class="TopStatusBar" role="presentation">
                        <tr>
                            <td>&nbsp;</td>
                            <td>&nbsp;</td>
                            <td style="text-align: right"><a
                                    href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                                    href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
                        </tr>
                    </table>
                </td>
            </tr>

            <tr id="procontactSearch_searchTools"${page.listAll ? ' hidden' : ''}>
                <td class="blueText">
                    <label for="keyword"><fmt:message key="demographic.contactSearch.searchByName"/></label>
                </td>
                <td style="vertical-align:middle;text-align:left;" rowspan="2">
                    <input type="text" id="keyword" name="keyword" value="" size="17" maxlength="100" data-start="focus-and-select">
                    <input type="submit" value="<fmt:message key='demographic.contactSearch.search'/>">
                </td>
            </tr>
        </table>

        <input type="hidden" name="form" value="${carlos:forHtmlAttribute(page.form)}"/>
        <input type="hidden" name="elementName" value="${carlos:forHtmlAttribute(page.elementName)}"/>
        <input type="hidden" name="elementId" value="${carlos:forHtmlAttribute(page.elementId)}"/>
        <input type="hidden" name="contactType" value="${carlos:forHtmlAttribute(page.contactType)}"/>
        <c:if test="${page.listAll}"><input type="hidden" name="list" value="all"/></c:if>

    </form>

    <table class="procontact-results">

        <tr class="procontact-results-heading">
            <td colspan="3">
                <strong><fmt:message key="demographic.contactSearch.resultsBasedOnKeywords"/></strong> <carlos:encode value="${page.keyword}"/>
            </td>
        </tr>

        <tr class="title">
            <th scope="col"><strong><fmt:message key="demographic.contactSearch.lastName"/></strong></th>
            <th scope="col"><strong><fmt:message key="demographic.contactSearch.firstName"/></strong></th>
            <th scope="col"><strong><fmt:message key="demographic.contactSearch.phone"/></strong></th>
        </tr>

        <c:forEach var="contact" items="${page.contacts}" varStatus="i">
            <tr class="procontact-row ${i.index % 2 eq 0 ? 'procontact-row-even' : 'procontact-row-odd'}"
                tabindex="0"
                data-on-click="procontact-search.select"
                data-on-keydown="procontact-search.key"
                data-contact-key="${carlos:forHtmlAttribute(contact.selectionKey)}"
                data-contact-name="${carlos:forHtmlAttribute(contact.selectionName)}">
                <td><carlos:encode value="${contact.lastName}"/></td>
                <td><carlos:encode value="${contact.firstName}"/></td>
                <td><carlos:encode value="${contact.residencePhone}"/></td>
            </tr>
        </c:forEach>

        <c:if test="${page.searched and empty page.contacts}">
        <tr>
            <td colspan="3"><fmt:message key="demographic.search.noResultsWereFound"/></td>
        </tr>
        </c:if>

    </table>
    <table role="presentation">
        <tr>
            <td>
                <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.addContactUrl)}"
                   class="procontact-add-link">
                    Add/Edit Professional Contact
                </a>
            </td>
        </tr>
    </table>

    </body>
</html>
