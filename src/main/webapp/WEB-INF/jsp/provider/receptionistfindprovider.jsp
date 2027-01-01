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
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="receptionist.receptionistfindprovider.btnExit" var="btnExitLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="receptionist.receptionistfindprovider.title"/></title>
    <carlos:stylesheet href="/web.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/provider/receptionistFindProvider.js" defer="defer"/>
</head>
<body bgcolor="ivory" bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0">

<div data-start="provider.findProvider" data-config="${carlos:forJsonAttribute(page.config)}">
<input type="hidden" id="providerSelectionCsrfToken"
       name="<csrf:tokenname/>" value="<csrf:tokenvalue/>">

<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr>
        <th NOWRAP bgcolor="#CCCCFF"><font face="Helvetica"><fmt:message key="receptionist.receptionistfindprovider.2ndtitle"/></font></th>
    </tr>
</table>

<table width="100%" border="0">
    <tr>
        <td align="left"><i><fmt:message key="receptionist.receptionistfindprovider.keywords"/></i> <carlos:encode value="${page.keywords}"/>
        </td>
        <td align="right"><input type="button" name="displaymode"
                                 value="${carlos:forHtmlAttribute(btnExitLabel)}"
                                 size="17" data-on-click="close-window"></td>
    </tr>
</table>

<center>
    <table width="100%" border="1" bgcolor="#ffffff" cellspacing="1" cellpadding="0">
        <tr bgcolor="#CCCCFF">
            <th width="20%"><fmt:message key="receptionist.receptionistfindprovider.no"/></th>
            <th width="40%"><fmt:message key="receptionist.receptionistfindprovider.lastname"/></th>
            <th width="40%"><fmt:message key="receptionist.receptionistfindprovider.firstname"/></th>
        </tr>
        <c:forEach var="row" items="${page.rows}">
            <c:choose>
                <c:when test="${row.groupRow}">
                    <tr bgcolor="#CCCCFF">
                        <td colspan="3">
                            <a href="#" data-on-click="provider.selectFound"
                               data-provider-id="${carlos:forHtmlAttribute(row.id)}"
                               data-provider-name=""><carlos:encode value="${row.id}"/></a>
                        </td>
                    </tr>
                </c:when>
                <c:otherwise>
                    <tr bgcolor="${row.shaded ? '#EEEEFF' : 'white'}">
                        <td>
                            <a href="#" data-on-click="provider.selectFound"
                               data-provider-id="${carlos:forHtmlAttribute(row.id)}"
                               data-provider-name="${carlos:forHtmlAttribute(row.displayName)}"><carlos:encode value="${row.id}"/></a>
                        </td>
                        <td><carlos:encode value="${row.lastName}"/></td>
                        <td><carlos:encode value="${row.firstName}"/></td>
                    </tr>
                </c:otherwise>
            </c:choose>
        </c:forEach>
    </table>
    <br>

    <p><fmt:message key="receptionist.receptionistfindprovider.msgSelect"/></p>
</center>
</div>
</body>
</html>
