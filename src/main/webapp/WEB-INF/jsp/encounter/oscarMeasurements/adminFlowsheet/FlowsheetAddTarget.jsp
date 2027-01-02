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
<html lang="${pageContext.request.locale.language}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Flowsheet Editor</title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/flowsheet/carlosFlowsheetAddTarget.js" defer="defer"/>
    </head>

    <!--
    <rule indicationColor="LOW">
    <condition type="getDataAsDouble" param="WAIS" value="&gt;102" />
    <condition type="isMale" value="true" />
    </rule>
    -->
    <body data-start="encounter.flowsheetAddTarget" data-settings="${carlos:forJsonAttribute(page.settings())}">
    <h2>Flowsheet Target Editor</h2>
    <br/>
    <p id="rule-save-error" role="alert" hidden><fmt:message key="flowsheet.ruleSaveError"/></p>
    <form name="theForm" id="theForm">
        <input type="hidden" name="flowsheetId" value="${carlos:forHtmlAttribute(page.flowsheetId())}"/>
        <input type="hidden" name="kind" value="${carlos:forHtmlAttribute(page.kind())}"/>
        <input type="hidden" name="measurementType" value="${carlos:forHtmlAttribute(page.measurementType())}"/>

        <table style="width:20%">
            <tr>
                <td><b>Indicator:</b></td>
                <td>
                    <select name="indicator" id="indicator">
                    </select>
                </td>
            </tr>
            <tr>
                <td><b>Type:</b></td>
                <td>
                    <select name="type" id="type">
                        <option value="">Select Below</option>
                        <option value="getDataAsDouble">getDataAsDouble</option>
                        <option value="isMale">isMale</option>
                        <option value="isFemale">isFemale</option>
                        <option value="isDataEqualTo">isDataEqualTo</option>
                    </select>
                </td>
            </tr>
            <tr>
                <td><b>Parameter:</b></td>
                <td><input type="text" id="param" name="param"/></td>
            </tr>
            <tr>
                <td><b>Value:</b></td>
                <td><input type="text" id="value" name="value"/></td>
            </tr>
            <tr>
                <td colspan="2">
                    <input type="button" value="Save" class="btn btn-primary" data-on-click="encounter.flowsheetAddTarget.save"/>
                </td>
            </tr>
        </table>
    </form>

    </body>
</html>