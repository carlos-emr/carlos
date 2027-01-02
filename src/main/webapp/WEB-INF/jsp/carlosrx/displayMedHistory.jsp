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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <title>Medication history</title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/carlosrx/styles.css"/>
    <carlos:stylesheet href="/carlosrx/forms.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/displayMedHistory.js" defer="defer"/>
</head>
<body>
<c:choose>
    <c:when test="${page.serverError}">
        <div role="alert">Medication history is unavailable.</div>
        <button type="button" class="rx-link" data-on-click="med-history.close">Close</button>
    </c:when>
    <c:when test="${page.renderedHistory}">
        <button type="button" class="rx-link" data-on-click="med-history.close"><img
                src="${pageContext.request.contextPath}/images/close.png" border="0" alt="Close" title="Close"
                style="position: absolute; top: 0.5em; right: 0.5em;"/></button>
        <br/><br/>
        <table class="mhTable">
            <tr>
                <th colspan="3"
                    style="text-align: center; font-style:normal;font-weight:bold;margin:0;font-family:sans-serif;font-size:80%"><carlos:encode value="${page.drugName}"/> Rx Examples
                </th>
            </tr>
            <tr>
                <td style="text-align: center">Instruction</td>
                <td style="text-align: center">Special Instruction</td>
            </tr>
            <c:forEach var="row" items="${page.rows}">
                <tr>
                    <c:choose>
                        <c:when test="${row.hasInstruction and row.hasSpecialInstruction}">
                            <td><button type="button" class="rx-link" id="mhInst_${carlos:forHtmlAttribute(row.rowIndex)}"
                                        data-on-click="med-history.select-instruction"
                                        data-random-id="${carlos:forHtmlAttribute(page.randomId)}"
                                        data-special-id="mhSpecInst_${carlos:forHtmlAttribute(row.rowIndex)}"><carlos:encode value="${row.instruction}"/></button></td>
                            <td><button type="button" class="rx-link" id="mhSpecInst_${carlos:forHtmlAttribute(row.rowIndex)}"
                                        data-on-click="med-history.select-special"
                                        data-random-id="${carlos:forHtmlAttribute(page.randomId)}"><carlos:encode value="${row.specialInstruction}"/></button></td>
                        </c:when>
                        <c:when test="${row.hasInstruction}">
                            <td><button type="button" class="rx-link"
                                        data-on-click="med-history.select-instruction"
                                        data-random-id="${carlos:forHtmlAttribute(page.randomId)}"><carlos:encode value="${row.instruction}"/></button></td>
                            <td>&nbsp;</td>
                        </c:when>
                        <c:when test="${row.hasSpecialInstruction}">
                            <td>&nbsp;</td>
                            <td><button type="button" class="rx-link"
                                        data-on-click="med-history.select-special"
                                        data-random-id="${carlos:forHtmlAttribute(page.randomId)}"><carlos:encode value="${row.specialInstruction}"/></button></td>
                        </c:when>
                    </c:choose>
                </tr>
            </c:forEach>
            <c:if test="${not page.hasVisibleRows}">
                <tr>
                    <td colspan="2"
                        style="text-align: center; font-style:normal;font-family:sans-serif;font-size:80%;padding:0.75em;">
                        No previous instructions recorded for this medication.
                    </td>
                </tr>
            </c:if>
        </table>
    </c:when>
    <c:otherwise>
        <button type="button" class="rx-link" data-on-click="med-history.close"><img
                src="${pageContext.request.contextPath}/images/close.png" border="0" alt="Close" title="Close"
                style="position: absolute; top: 0.5em; right: 0.5em;"/></button>
        <br/><br/>
        <div class="mhTable" style="font-style:normal;font-family:sans-serif;font-size:80%;padding:1em;">
            Medication history is unavailable.
        </div>
    </c:otherwise>
</c:choose>
</body>
</html>
