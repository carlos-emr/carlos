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
    Adds and lists demographic relationships for an authorized patient.
    Model attribute: page (AddAlternateContactViewModel).
    Access control: DemographicRelationshipController enforces _demographic write access.
    @since 2027-01-01
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="Search" var="searchLabel"/>
<fmt:message key="demographic.addAlternateContact.addRelationship" var="addRelationshipLabel"/>
<fmt:message key="demographic.addAlternateContact.deleteConfirm" var="deleteConfirmMsg"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="demographic.demographiceditdemographic.msgAddRelation"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/demographic/add-alternate-contact.js" defer="defer"/>
</head>
<body class="BodyStyle">
<table class="MainTable" id="scrollNumber1">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn"><fmt:message key="demographic.demographiceditdemographic.msgAddRelation"/></td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar">
                <tr>
                    <td><carlos:encode value="${page.creatorNameAge}"/></td>
                    <td>&nbsp;</td>
                    <td class="align-right">
                        <a href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> |
                        <a href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a>
                    </td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn valign-top">&nbsp;</td>
        <td class="MainTableRightColumn valign-top">
            <form id="ADDAPPT" method="post"
                  action="${pageContext.request.contextPath}/demographic/DemographicSearchChoosePatient">
                <div>
                    <fmt:message key="demographic.addAlternateContact.name"/>
                    <input type="text" name="keyword" size="25" value=""/>
                    <input type="submit" name="Submit" value="${carlos:forHtmlAttribute(searchLabel)}"/>
                    <input type="hidden" name="orderby" value="last_name"/>
                    <input type="hidden" name="search_mode" value="${carlos:forHtmlAttribute(page.searchMode)}"/>
                    <input type="hidden" name="originalpage" value="${pageContext.request.contextPath}/demographic/AddRelation"/>
                    <input type="hidden" name="limit1" value="0"/>
                    <input type="hidden" name="limit2" value="5"/>
                    <input type="hidden" name="appointment_date" value="2002-10-01"/>
                    <input type="hidden" name="status" value="t"/>
                    <input type="hidden" name="start_time" value="10:45"/>
                    <input type="hidden" name="type" value=""/>
                    <input type="hidden" name="duration" value="15"/>
                    <input type="hidden" name="end_time" value="10:59"/>
                    <input type="hidden" name="demographic_no" value=""/>
                    <input type="hidden" name="location" tabindex="4" value=""/>
                    <input type="hidden" name="resources" tabindex="5" value=""/>
                    <input type="hidden" name="user_id" value="oscardoc, doctor"/>
                    <input type="hidden" name="createdatetime" value="2002-10-1 17:53:50"/>
                    <input type="hidden" name="provider_no" value="115"/>
                    <input type="hidden" name="creator" value="oscardoc, doctor"/>
                    <input type="hidden" name="remarks" value="${carlos:forHtmlAttribute(page.creatorDemo)}"/>
                </div>
            </form>

            <c:if test="${not empty page.linkingDemo and not empty page.creatorDemo}">
                <form action="${pageContext.request.contextPath}/demographic/AddRelationSave" method="post">
                    <input type="hidden" name="origDemo" value="${carlos:forHtmlAttribute(page.creatorDemo)}"/>
                    <input type="hidden" name="linkingDemo" value="${carlos:forHtmlAttribute(page.linkingDemo)}"/>
                    <div class="prevention">
                        <fieldset>
                            <legend><fmt:message key="demographic.addAlternateContact.relation"/></legend>
                            <label for="name"><fmt:message key="demographic.addAlternateContact.name"/>:</label>
                            <span id="name"><carlos:encode value="${page.linkingName}"/></span>
                            <br/>
                            <label for="relation"><fmt:message key="demographic.addAlternateContact.relationship"/>:</label>
                            <select name="relation" id="relation">
                                <c:forEach items="${page.relationshipOptions}" var="option">
                                    <option value="${carlos:forHtmlAttribute(option.value)}"><carlos:encode value="${option.label}"/></option>
                                </c:forEach>
                            </select>
                            <input type="checkbox" name="sdm" id="sdm" value="yes"/>
                            <label for="sdm"><fmt:message key="demographic.addAlternateContact.substituteDecisionMaker"/></label>
                            <input type="checkbox" name="emergContact" id="emergContact" value="yes"/>
                            <label for="emergContact"><fmt:message key="demographic.addAlternateContact.emergencyContact"/></label>
                            <br/>
                            <label for="notes"><fmt:message key="demographic.addAlternateContact.notes"/>:</label><br/>
                            <textarea cols="20" rows="3" name="notes" id="notes"></textarea>
                            <input type="submit" value="${carlos:forHtmlAttribute(addRelationshipLabel)}"/>
                        </fieldset>
                    </div>
                </form>
            </c:if>

            <div class="tablelisting">
                <table>
                    <c:if test="${not empty page.relationships}">
                        <tr>
                            <th>Name</th>
                            <th>Relation</th>
                            <th>SDM</th>
                            <th>Notes</th>
                            <th>&nbsp;</th>
                        </tr>
                    </c:if>
                    <c:forEach items="${page.relationships}" var="row">
                        <tr>
                            <td><carlos:encode value="${row.name}"/></td>
                            <td><carlos:encode value="${row.relation}"/></td>
                            <td><carlos:encode value="${row.sdm}"/></td>
                            <td><carlos:encode value="${row.notes}"/></td>
                            <td>
                                <form method="post" action="${pageContext.request.contextPath}/demographic/DeleteRelation" style="display:inline;">
                                    <input type="hidden" name="id" value="${carlos:forHtmlAttribute(row.id)}"/>
                                    <input type="hidden" name="origDemo" value="${carlos:forHtmlAttribute(page.creatorDemo)}"/>
                                    <button type="submit" class="link-button"
                                            data-on-click="add-alternate-contact.confirm-delete"
                                            data-confirm-message="${carlos:forHtmlAttribute(deleteConfirmMsg)}">
                                        <fmt:message key="global.btnDelete"/>
                                    </button>
                                </form>
                            </td>
                        </tr>
                    </c:forEach>
                </table>
            </div>
        </td>
    </tr>
    <tr>
        <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
        <td class="MainTableBottomRowRightColumn valign-top">&nbsp;</td>
    </tr>
</table>
</body>
</html>
