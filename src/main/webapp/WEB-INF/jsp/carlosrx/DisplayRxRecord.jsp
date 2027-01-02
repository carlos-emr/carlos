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
    Displays the medication, dates, prescriber and indications for id. The controller provides
    rxRecordDetails and page after checking read access to its owner.

    @since 2026-12-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN">
<html lang="${pageContext.request.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    <title><fmt:message key="oscarRx.DisplayRxRecord.title"/></title>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
    <carlos:stylesheet href="/css/rx/displayRxRecord.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/rx/displayRxRecord.js" defer="defer"/>
</head>
<body data-start="rx.displayRecord"
      data-update-form-url="${carlos:forHtmlAttribute(page.updateFormUrl)}"
      data-window-name="${carlos:forHtmlAttribute(page.windowName)}">
<table role="presentation" class="rx-report">
    <tr>
        <td>
            <table role="presentation" class="rx-report-header">
                <tr>
                    <td class="Cell rx-report-title-cell">
                        <div class="Field2 rx-report-title"><fmt:message key="oscarMDS.segmentDisplay.formDetailResults"/></div>
                    </td>
                    <td class="rx-report-actions">
                        <input type="button" value="<fmt:message key="global.btnClose"/>" data-on-click="close-window"/>
                        <input type="button" value="<fmt:message key="global.btnPrint"/>" data-on-click="print-page"/>
                    </td>
                </tr>
            </table>

            <br/>

            <%@ include file="/WEB-INF/jsp/common/rxRecordDetails.jspf" %>
        </td>
    </tr>
</table>
</body>
</html>
