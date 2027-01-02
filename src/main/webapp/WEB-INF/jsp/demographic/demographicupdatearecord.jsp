<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

    View template for DemographicUpdateController results.
    All business logic is in DemographicUpdateController; this JSP only renders output
    using request attributes set by that action.

    @since 2026-04-04
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
<head>
    <meta charset="UTF-8">
    <%@ include file="record-policy.jspf" %>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
</head>
<body>
<center>
    <table border="0" cellspacing="0" cellpadding="0" width="100%">
        <tr bgcolor="#486ebd">
            <th align="CENTER"><font face="Helvetica" color="#FFFFFF">
                <fmt:message key="demographic.demographicupdatearecord.title"/></font></th>
        </tr>
    </table>

    <c:choose>
        <c:when test="${invalidConsent eq true}">
            <p role="alert"><fmt:message key="demographic.consent.invalidChoice"/></p>
            <button type="button" data-record-click="back"><fmt:message key="global.btnBack"/></button>
        </c:when>
        <c:when test="${invalidWaitingListDate eq true}">
            <p role="alert"><fmt:message key="oscarwaitinglist.displayWaitingList.invalidDate"/></p>
            <button type="button" data-record-click="back"><fmt:message key="global.btnBack"/></button>
        </c:when>
        <c:when test="${not empty fieldLengthValidationErrors}">
            <span style="color:red;">One or more demographic fields exceed the maximum allowed length.</span><br><br>
            <ul>
                <c:forEach var="validationError" items="${fieldLengthValidationErrors}">
                    <li><carlos:encode value="${validationError}"/></li>
                </c:forEach>
            </ul>
            <a href="#" data-record-click="back"><b>&lt;- <fmt:message key="global.btnBack"/></b></a>
        </c:when>
        <c:when test="${hinDuplicateDemo != null}">
            <span style="color:red;">
                <fmt:message key="demographic.demographicupdatearecord.msgDuplicatedHINError"/></span><br>
            <fmt:message key="demographic.msgDuplicatedHINDetail"/>
            <a href="DemographicEdit?demographic_no=${carlos:forUriComponent(hinDuplicateDemo.demographicNo)}">
                <carlos:encode value="${hinDuplicateDemo.lastName}"/>, <carlos:encode value="${hinDuplicateDemo.firstName}"/></a><br><br>
            <a href="#" data-record-click="back"><b>&lt;- <fmt:message key="global.btnBack"/></b></a>
        </c:when>
        <c:when test="${addToWl eq true}">
            <%-- Waiting list form: rendered when the controller determined an add-to-WL is needed --%>
            <form name="add2WLFrm" action="${pageContext.request.contextPath}/waitinglist/Add2WaitingList" method="post">
                <input type="hidden" name="listId" value="${carlos:forHtmlAttribute(wlListId)}"/>
                <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(wlDemoNo)}"/>
                <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(wlDemoNo)}"/>
                <input type="hidden" name="waitingListNote" value="${carlos:forHtmlAttribute(wlNote)}"/>
                <input type="hidden" name="onListSince" value="${carlos:forHtmlAttribute(wlReferralDate)}"/>
                <input type="hidden" name="displaymode" value="edit"/>
                <input type="hidden" name="dboperation" value="search_detail"/>

                <c:choose>
                    <c:when test="${needsWlConfirm eq true}">
                        <carlos:script src="/js/demographic/waiting-list-confirm.js"
                                       data-context-path="${pageContext.request.contextPath}"
                                       data-patient="${wlDemoNo}"/>
                    </c:when>
                    <c:otherwise>
                        <carlos:script src="/js/demographic/waiting-list-submit.js"
                                       data-context-path="${pageContext.request.contextPath}"/>
                    </c:otherwise>
                </c:choose>
            </form>
        </c:when>
        <c:otherwise>
            <%-- The update committed, but the chart could not be resolved for automatic reopening. --%>
            <h1><fmt:message key="demographic.demographicupdatearecord.msgSuccessful"/></h1>
            <p><output><fmt:message key="demographic.demographicupdatearecord.reopenUnavailable"/></output></p>
            <p>
                <a href="DemographicEdit?demographic_no=${carlos:forUriComponent(demographicNo)}">
                    <carlos:encode value="${demographicNo}"/></a>
            </p>
        </c:otherwise>
    </c:choose>
</center>
</body>
</html>
