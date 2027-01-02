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
<%--
    Prints one revision of a patient's legacy chart: the split chart, the eChart history report and
    the messenger's encounter attachment open it with echartid and demographic_no. A revision that
    is missing or belongs to another patient prints only the patient's header. Prepared by
    EncounterWindowController and CarlosEchartHistoryPrintViewModelAssembler. Also rendered to PDF
    without JavaScript, so all clinical content is visible immediately using CSS 2.1 styles.
    @since 2026-10-16 (request-owned print model, issue #4673)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="encounter.historicalChart.title"/></title>
        <carlos:stylesheet href="/encounter/print.css" media="print"/>
        <carlos:stylesheet href="/encounter/encounterPrintStyles.css"/>
        <carlos:stylesheet href="/css/encounter/encounterPrint.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/carlosEchartHistoryPrint.js" defer="defer"/>
    </head>
    <body class="encounter-print-body" data-start="encounter.history-print">
    <c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if>

    <p><strong><fmt:message key="encounter.historicalChart.title"/></strong><br/>
        <fmt:message key="encounter.historicalChart.notice"/>
        <carlos:encode value="${page.eChartTimeStamp}"/>
    </p>

    <table class="Header" role="presentation">
        <tr>
            <td class="encounter-print-actions">
                <input type="button" value="<fmt:message key='global.btnPrint'/>" data-on-click="print-page"/>
                <input type="button" value="<fmt:message key='global.btnClose'/>" data-on-click="close-window"/>
            </td>
        </tr>
    </table>

    <table class="encounter-print-table" role="presentation">
        <tr>
            <td class="encounter-print-header-left">
                <span><carlos:encode value="${page.patientLastName}"/>, <carlos:encode value="${page.patientFirstName}"/>
                <carlos:encode value="${page.patientSex}"/> <carlos:encode value="${page.patientAge}"/></span>
            </td>
            <td class="encounter-print-header-right">
                <span>Dr. <carlos:encode value="${page.familyDoctorName}"/></span>
            </td>
        </tr>
    </table>
    <table class="encounter-print-table" role="presentation">
        <tr>
            <td colspan="2" class="encounter-print-frame">
                <table class="encounter-print-full" role="presentation">
                    <tr>
                        <td>
                            <table class="encounter-print-full" role="presentation">
                                <tr>
                                    <td class="encounter-print-third">
                                        <div class="RowTop"><fmt:message key="encounter.echarthistoryprint.socialHistory"/></div>
                                    </td>
                                    <td class="encounter-print-third">
                                        <div class="RowTop"><fmt:message key="encounter.echarthistoryprint.familyHistory"/></div>
                                    </td>
                                    <td class="encounter-print-third">
                                        <div class="RowTop"><fmt:message key="encounter.echarthistoryprint.medicalHistory"/></div>
                                    </td>
                                </tr>
                                <tr>
                                    <td class="TableWithBorder encounter-print-cell">
                                        <pre name="shTextarea" class="encounter-print-pre"><carlos:encode value="${page.socialHistory}"/>&nbsp;</pre>
                                    </td>
                                    <td class="TableWithBorder encounter-print-cell-top">
                                        <pre name="fhTextarea" class="encounter-print-pre"><carlos:encode value="${page.familyHistory}"/>&nbsp;</pre>
                                    </td>
                                    <td class="TableWithBorder encounter-print-cell-top">
                                        <pre name="mhTextarea" class="encounter-print-pre"><carlos:encode value="${page.medicalHistory}"/>&nbsp;</pre>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <table class="encounter-print-full" role="presentation">
                                <tr>
                                    <td class="encounter-print-half">
                                        <div class="RowTop"><fmt:message key="encounter.echarthistoryprint.ongoingConcerns"/></div>
                                    </td>
                                    <td class="encounter-print-half">
                                        <div class="RowTop"><fmt:message key="encounter.echarthistoryprint.reminders"/></div>
                                    </td>
                                </tr>
                                <tr>
                                    <td class="TableWithBorder encounter-print-cell-top">
                                        <pre name="ocTextarea" class="encounter-print-pre"><carlos:encode value="${page.ongoingConcerns}"/>&nbsp;</pre>
                                    </td>
                                    <td class="TableWithBorder encounter-print-cell-top">
                                        <pre name="reTextarea" class="encounter-print-pre"><carlos:encode value="${page.reminders}"/>&nbsp;</pre>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td>
                            <table class="encounter-print-full" role="presentation">
                                <tr>
                                    <td class="encounter-print-full">
                                        <div class="RowTop"><fmt:message key="encounter.echarthistoryprint.encounter"/></div>
                                    </td>
                                </tr>
                                <tr>
                                    <td class="TableWithBorder encounter-print-cell encounter-print-full">
                                        <pre name="enTextarea" class="encounter-print-pre"><carlos:encode value="${page.encounterText}"/></pre>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>

    <table class="Header" role="presentation">
        <tr>
            <td class="encounter-print-actions">
                <input type="button" value="<fmt:message key='global.btnPrint'/>" data-on-click="print-page"/>
                <input type="button" value="<fmt:message key='global.btnClose'/>" data-on-click="close-window"/>
            </td>
        </tr>
    </table>

    </body>
</html>
