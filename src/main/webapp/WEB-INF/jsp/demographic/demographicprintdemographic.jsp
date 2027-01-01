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

    Modifications by CARLOS Contributors, 2026.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<!DOCTYPE html>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.btnPrint" var="printLabel"/>
<fmt:message key="global.btnBack" var="backLabel"/>

<html lang="${pageContext.request.locale.language}">
<head>
    <carlos:scriptPolicy/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="demographic.demographicprintdemographic.title"/></title>
    <carlos:stylesheet href="/css/demographic/demographicprintdemographic.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/demographic/demographicprintdemographic.js" defer="defer"/>
</head>
<body class="print-label-sheet">
<c:forEach items="${page.blocks}" var="block">
    <div class="label-block"
         style="left:${carlos:forCssString(block.leftPx)}px;top:${carlos:forCssString(block.topPx)}px;">
        <table role="presentation">
            <tr>
                <td>
                    <c:choose>
                        <c:when test="${block.kind eq 1}">
                            <b><carlos:encode value="${page.lastName}"/>,&nbsp;<carlos:encode value="${page.firstName}"/></b><br/>
                            &nbsp;&nbsp;&nbsp;&nbsp;<carlos:encode value="${page.hin}"/><br/>
                            &nbsp;&nbsp;&nbsp;&nbsp;<carlos:encode value="${page.dob}"/>&nbsp;<carlos:encode value="${page.sex}"/><br/>
                            <br/>
                            <b><carlos:encode value="${page.lastName}"/>,&nbsp;<carlos:encode value="${page.firstName}"/></b><br/>
                            &nbsp;&nbsp;&nbsp;&nbsp;<carlos:encode value="${page.hin}"/><br/>
                            &nbsp;&nbsp;&nbsp;&nbsp;<carlos:encode value="${page.dob}"/>&nbsp;<carlos:encode value="${page.sex}"/><br/>
                        </c:when>
                        <c:when test="${block.kind eq 2}">
                            <b><carlos:encode value="${page.lastName}"/>,&nbsp;<carlos:encode value="${page.firstName}"/>&nbsp;<carlos:encode value="${page.chartNo}"/></b><br/>
                            <carlos:encode value="${page.address}"/><br/>
                            <carlos:encode value="${page.city}"/>,&nbsp;<carlos:encode value="${page.province}"/>,&nbsp;<carlos:encode value="${page.postal}"/><br/>
                            <fmt:message key="demographic.demographiclabelprintsetting.msgHome"/>:&nbsp;<carlos:encode value="${page.phone}"/><br/>
                            <carlos:encode value="${page.dob}"/>&nbsp;<carlos:encode value="${page.sex}"/><br/>
                            <carlos:encode value="${page.hin}"/><br/>
                            <fmt:message key="demographic.demographiclabelprintsetting.msgBus"/>:<carlos:encode value="${page.phone2}"/>&nbsp;
                            <fmt:message key="demographic.demographiclabelprintsetting.msgDr"/>&nbsp;<carlos:encode value="${page.providerName}"/><br/>
                        </c:when>
                        <c:when test="${block.kind eq 3}">
                            <carlos:encode value="${page.lastName}"/>,&nbsp;<carlos:encode value="${page.firstName}"/><br/>
                            <carlos:encode value="${page.address}"/><br/>
                            <carlos:encode value="${page.city}"/>,&nbsp;<carlos:encode value="${page.province}"/>,&nbsp;<carlos:encode value="${page.postal}"/><br/>
                        </c:when>
                        <c:when test="${block.kind eq 4}">
                            <carlos:encode value="${page.firstName}"/>&nbsp;<carlos:encode value="${page.lastName}"/><br/>
                            <carlos:encode value="${page.address}"/><br/>
                            <carlos:encode value="${page.city}"/>,&nbsp;<carlos:encode value="${page.province}"/>,&nbsp;<carlos:encode value="${page.postal}"/><br/>
                        </c:when>
                        <c:when test="${block.kind eq 5}">
                            <carlos:encode value="${page.chartNo}"/>&nbsp;&nbsp;<carlos:encode value="${page.lastName}"/>,&nbsp;<carlos:encode value="${page.firstName}"/><br/>
                            <carlos:encode value="${page.address}"/><br/>
                            <carlos:encode value="${page.city}"/>,&nbsp;<carlos:encode value="${page.province}"/>,&nbsp;<carlos:encode value="${page.postal}"/><br/>
                            <carlos:encode value="${page.dob}"/>&nbsp;&nbsp;<carlos:encode value="${page.age}"/>&nbsp;<carlos:encode value="${page.sex}"/>&nbsp;<carlos:encode value="${page.hin}"/><br/>
                            <carlos:encode value="${page.phone}"/>&nbsp;&nbsp;<carlos:encode value="${page.phone2}"/><br/>
                        </c:when>
                    </c:choose>
                </td>
            </tr>
        </table>
    </div>
</c:forEach>
<div class="print-controls">
    <input type="button" value="${carlos:forHtmlAttribute(printLabel)}" data-on-click="label-print.print"/>
    <input type="button" value="${carlos:forHtmlAttribute(backLabel)}" data-on-click="label-print.back"/>
</div>
</body>
</html>
