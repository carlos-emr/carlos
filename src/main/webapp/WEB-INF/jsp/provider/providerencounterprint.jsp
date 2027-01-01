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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="provider.providerencounterprint.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/provider/providerEncounterPrint.js" defer="defer"/>
    <style>
        body { margin: 0; }
    </style>
</head>
<body>
<div class="align-center" data-start="provider.encounterPrint">
    <table role="presentation" style="border: 0; width: 100%;">
        <tr>
            <td>
                <div style="text-align: right">
                    <input type="button" name="Submit" value="<fmt:message key='provider.providerencounterprint.print'/>"
                           data-on-click="print-page">
                    <input type="button" name="Submit2" value="<fmt:message key='provider.providerencounterprint.cancel'/>"
                           data-on-click="close-window">
                </div>

                <table class="cell-borders" style="width: 100%;">
                    <tr>
                        <td style="width: 65%;"><strong><fmt:message key="provider.providerencounterprint.name"/>: </strong><span><carlos:encode value="${page.name}" context="html"/></span></td>
                        <td><strong><fmt:message key="provider.providerencounterprint.phone"/>: </strong><span><carlos:encode value="${page.phone}" context="html"/></span></td>
                    </tr>
                    <tr>
                        <td colspan="2"><strong><fmt:message key="provider.providerencounterprint.address"/>: </strong><span><carlos:encode value="${page.address}" context="html"/></span></td>
                    </tr>
                    <tr>
                        <td style="width: 50%;"><strong><fmt:message key="provider.providerencounterprint.dob"/></strong>(yyyy/mm/dd): <span><carlos:encode value="${page.dob}" context="html"/></span></td>
                        <td><strong><fmt:message key="provider.providerencounterprint.age"/>: </strong><span><carlos:encode value="${page.age}" context="html"/></span> <span><carlos:encode value="${page.sex}" context="html"/></span></td>
                    </tr>
                    <tr>
                        <td style="width: 50%;"><strong><fmt:message key="provider.providerencounterprint.rosterStatus"/>: </strong><span><carlos:encode value="${page.rosterStatus}" context="html"/></span></td>
                        <td><strong><fmt:message key="provider.providerencounterprint.hin"/>: </strong><span><carlos:encode value="${page.hin}" context="html"/></span> <span><carlos:encode value="${page.hinVersion}" context="html"/></span></td>
                    </tr>
                    <tr>
                        <td colspan="2"><strong><fmt:message key="provider.providerencounterprint.familyDoctor"/>: </strong><span><carlos:encode value="${page.familyDoctor}" context="html"/></span></td>
                    </tr>
                </table>

                <br>
                <table class="cell-borders cell-spacing-0 cell-padding-1" style="width: 100%;">
                    <tr>
                        <td class="valign-top" style="width: 50%;"><strong><fmt:message key="provider.providerencounterprint.problemList"/>:</strong><br>
                            <div><carlos:encode value="${page.problemList}" context="html"/></div>
                        </td>
                        <td class="valign-top"><strong><fmt:message key="provider.providerencounterprint.medication"/>:</strong><br>
                            <div><carlos:encode value="${page.medication}" context="html"/></div>
                        </td>
                    </tr>
                    <tr>
                        <td class="valign-top"><strong><fmt:message key="provider.providerencounterprint.allergyAlert"/>:</strong><br>
                            <div><carlos:encode value="${page.allergyAlert}" context="html"/></div>
                        </td>
                        <td class="valign-top"><strong><fmt:message key="provider.providerencounterprint.familySocialHistory"/>:</strong><br>
                            <div><carlos:encode value="${page.familySocialHistory}" context="html"/></div>
                        </td>
                    </tr>
                </table>

                <br>
                <table class="cell-borders cell-spacing-0 cell-padding-2" style="width: 100%;">
                    <tr>
                        <td><carlos:encode value="${page.encounterDate}" context="html"/> <carlos:encode value="${page.encounterTime}" context="html"/><br>
                            <strong><fmt:message key="provider.providerencounterprint.reason"/>:</strong><carlos:encode value="${page.encounterReason}" context="html"/><br>
                            <strong><fmt:message key="provider.providerencounterprint.content"/>:</strong>
                            <div><carlos:encode value="${page.content}" context="html"/></div>
                        </td>
                    </tr>
                </table>

                <br>
                <table class="cell-spacing-0 cell-padding-0" style="width: 100%; border: 0;">
                    <tr>
                        <td><strong><fmt:message key="provider.providerencounterprint.by"/>: </strong><span><carlos:encode value="${page.username}" context="html"/></span><br></td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
</div>
</body>
</html>
