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
    Purpose: Administration > Unlock Account page (/admin/UnLock, /admin/UnLockAccount).
    Access is enforced by UnLockController (read to list, write to unlock).
    DEF-014: Unlock button is rendered only when canUnlock is true (write privilege).
    Model: lockList, canUnlock, result, entry.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <title><fmt:message key="admin.admin.unlockAcct"/></title>
    </head>
    <body>
    <div>
        <div id="header"><h4><i class="fa-solid fa-unlock"></i>&nbsp;<fmt:message key="admin.admin.unlockAcct"/></h4>
        </div>
    </div>

    <form method="post" name="baseurl" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/UnLockAccount">
        <c:if test="${not empty result}">
        <div class="alert alert-success">
            <fmt:message key="${result}" var="resultText"><fmt:param value="${entry}"/></fmt:message>
            <carlos:encode value="${resultText}" context="html"/>
        </div>
        </c:if>
        <div class="card card-body bg-body-tertiary">
            <label for="locked-account"><fmt:message key="admin.providersearchresults.ID"/></label>
            <select id="locked-account" name="userName">
                <c:forEach var="lockedAccount" items="${lockList}">
                <option value="${carlos:forHtmlAttribute(lockedAccount)}"><carlos:encode value="${lockedAccount}"/></option>
                </c:forEach>
            </select>
            <c:if test="${canUnlock}">
            <input type="submit" class="btn btn-primary" value="<fmt:message key='admin.admin.unlockAcct'/>"/>
            </c:if>
        </div>
    </form>

    </body>
</html>