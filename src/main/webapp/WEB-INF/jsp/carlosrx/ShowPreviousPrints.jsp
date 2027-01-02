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
    Shows the print history for scriptNo in the current Rx patient context, including patient
    identification and the recorded print details.

    @since 2026-12-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="carlosrx.print.history"/></title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/carlosrx/print/workspace.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/carlosrx/js/rx-patient-context.js"
                   data-demographic-no="${page.demographicNo}"
                   data-chart-context="${page.chartContext}"/>
</head>
<body>
<div class="rx-person">
    <span>&#8478; <carlos:encode value="${page.patientSurname}"/>, <carlos:encode value="${page.patientFirstName}"/></span>
    <c:if test="${page.dobPresent}">
        <span><fmt:message key="RxPreview.msgDOB"/> <carlos:encode value="${page.patientDob}"/></span>
    </c:if>
</div>
<header class="rx-title">
    <fmt:message key="carlosrx.print.history"/>
    <button type="button" data-on-click="close-window"><fmt:message key="global.btnClose"/></button>
</header>
<main class="rx-workspace">
    <section class="rx-stage">
        <div class="rx-sheet">
            <table>
                <thead>
                <tr><th colspan="2">
                    <span><carlos:encode value="${page.printedDate}"/></span>
                    <carlos:encode value="${page.patientFirstName}"/> <carlos:encode value="${page.patientSurname}"/>
                    <c:if test="${page.dobPresent}">
                        &nbsp; <fmt:message key="RxPreview.msgDOB"/> <carlos:encode value="${page.patientDob}"/>
                    </c:if>
                </th></tr>
                </thead>
                <tbody>
                <tr>
                    <th scope="col"><fmt:message key="carlosrx.print.date"/></th>
                    <th scope="col"><fmt:message key="appointment.addappointment.msgProvider"/></th>
                </tr>
                <tr>
                    <td><carlos:encode value="${page.originalPrintDate}"/></td>
                    <td><carlos:encode value="${page.originalProviderName}"/></td>
                </tr>
                <c:forEach var="reprint" items="${page.reprints}">
                    <tr>
                        <td><carlos:encode value="${reprint.printDate}"/></td>
                        <td><carlos:encode value="${reprint.providerName}"/></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </div>
    </section>
    <aside>
        <button type="button" class="primary" data-on-click="print-page"><fmt:message key="ViewScript.msgPrint"/></button>
        <button type="button" data-on-click="close-window"><fmt:message key="global.btnClose"/></button>
    </aside>
</main>
</body>
</html>
