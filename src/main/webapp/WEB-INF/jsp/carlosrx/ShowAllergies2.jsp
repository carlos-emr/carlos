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
    Displays active and archived reactions for demographicNo and the requested view. Opens the
    allergen search and reaction dialog and keeps linked records on their owning chart.

    @since 2026-12-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarLang"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <meta name="viewport" content="width=device-width, initial-scale=1"/>
        <title><fmt:message key="EditAllergies.title"/></title>
        <carlos:stylesheet href="/carlosrx/allergies.css"/>
        <carlos:stylesheet href="/css/rx/showAllergies.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <%-- Tags every Rx request from this page with its patient (per-patient Rx state, #3875). --%>
        <carlos:script src="/carlosrx/js/rx-patient-context.js" defer="defer"
                       data-demographic-no="${page.demoNo}"
                       data-chart-context="${page.chartContext}"/>
        <%-- Shows failed dialogue requests and saves in the page, keeping the entered values (#3355, #3488). --%>
        <carlos:script src="/carlosrx/js/rx-allergy-dialog.js" defer="defer"/>
        <%@ include file="allergyDialog.jspf" %>
        <carlos:script src="/share/javascript/rx-allergy-submit.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <c:choose>
            <c:when test="${calendarLang eq 'calendar-fr.js'}">
                <carlos:script src="/share/calendar/lang/calendar-fr.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLang eq 'calendar-es.js'}">
                <carlos:script src="/share/calendar/lang/calendar-es.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLang eq 'calendar-pl.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pl.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLang eq 'calendar-pt.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pt.js" defer="defer"/>
            </c:when>
            <c:otherwise>
                <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
            </c:otherwise>
        </c:choose>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/showAllergies.js" defer="defer"/>
        <carlos:script src="/js/rx/addReaction.js" defer="defer"/>
    </head>
    <body>
        <div><source:cdsSourceFields demographicNo="${carlos:forHtmlAttribute(page.demoNo)}" category="AllergiesAndAdverseReactions"/></div>
        <carlos:messages value="${page.errorMessages}" cssClass="rx-error-messages"/>
        <carlos:messages value="${page.infoMessages}" cssClass="rx-info-messages"/>
        <%@ include file="allergyRecords.jspf" %>
    </body>
</html>
