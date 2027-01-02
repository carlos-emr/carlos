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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%-- Reached only through SchedulePagesController, which accepts just the five tab ids below
     and refuses a tab the user's role cannot see. --%>
<c:choose>
    <c:when test="${page.tab eq 'oscar_new_lab'}">
        <c:choose>
            <c:when test="${page.count gt 0}"><span class='tabalert'>  <fmt:message key="global.lab"/><sup><carlos:encode value="${page.count}"/></sup></span></c:when>
            <c:otherwise><span>  <fmt:message key="global.lab"/></span></c:otherwise>
        </c:choose>
    </c:when>
    <c:when test="${page.tab eq 'oscar_new_msg'}">
        <c:choose>
            <c:when test="${page.count gt 0}"><span class='tabalert'><fmt:message key="global.msg"/><sup><span id='demographicMessageCount' title='New Demographic Messages'><carlos:encode value="${page.demographicCount}"/></span>/<span id='totalMessageCount' title='Total New Messages'><carlos:encode value="${page.count}"/></span></sup></span>  </c:when>
            <c:otherwise><span><fmt:message key="global.msg"/></span>  </c:otherwise>
        </c:choose>
    </c:when>
    <c:when test="${page.tab eq 'oscar_new_tickler'}">
        <c:choose>
            <c:when test="${page.count gt 0}"><span class='tabalert'>  <fmt:message key="global.btntickler"/><sup><carlos:encode value="${page.count}"/></sup></span></c:when>
            <c:otherwise><span>  <fmt:message key="global.btntickler"/></span></c:otherwise>
        </c:choose>
    </c:when>
    <c:when test="${page.tab eq 'oscar_aged_consults'}">
        <c:choose>
            <c:when test="${page.count gt 0}"><span class='tabalert'>  <fmt:message key="global.con"/><sup><carlos:encode value="${page.count}"/></sup></span></c:when>
            <c:otherwise><span>  <fmt:message key="global.con"/></span></c:otherwise>
        </c:choose>
    </c:when>
    <c:when test="${page.tab eq 'oscar_scratch'}">
        <c:choose>
            <c:when test="${page.scratchFilled}"><img src="../images/notepad.gif" border="0" align="absbottom" alt="<fmt:message key='ScratchPad.title'/>" title="<fmt:message key='ScratchPad.title'/>"></c:when>
            <c:otherwise><img src="../images/notepad_blank.gif" border="0" align="absbottom" alt="<fmt:message key='ScratchPad.title'/>" title="<fmt:message key='ScratchPad.title'/>"></c:otherwise>
        </c:choose>
    </c:when>
</c:choose>
