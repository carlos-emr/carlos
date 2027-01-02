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
<%@ taglib uri="carlos" prefix="carlos" %>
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
        <carlos:script src="/js/encounter/flowsheet/carlosFlowsheetEditor.js" defer="defer"/>
    </head>

    <body data-start="encounter.flowsheetEditor" data-settings="${carlos:forJsonAttribute(page.settings())}">
    <h2>Flowsheet Editor</h2>
    <br/>

    <table style="width:20%">
        <tr>
            <td><b>Name:</b></td>
            <td><span id="name"></span></td>
        </tr>
        <tr>
            <td><b>Template:</b></td>
            <td><span id="template"></span></td>
        </tr>
        <tr>
            <td><b>Created By:</b></td>
            <td><span id="createdBy"></span></td>
        </tr>
        <tr>
            <td><b>Date Created:</b></td>
            <td><span id="createdDate"></span></td>
        </tr>
        <tr>
            <td><b>Triggers:</b></td>
            <td><span id="dxCodeTriggers"></span></td>
        </tr>
        <tr>
            <td><b>Recommendation Colour:</b></td>
            <td><span id="recommendationColour"></span></td>
        </tr>
        <tr>
            <td><b>Warning Colour:</b></td>
            <td><span id="warningColour"></span></td>
        </tr>
    </table>
    <br/>

    Add new measurement type to flowsheet :

    <select id="types" data-on-change="encounter.flowsheetEditor.addMeasurement">
        <option value="">Select Below</option>
    </select>

    &nbsp;&nbsp;&nbsp;

    <select id="preventionTypes" data-on-change="encounter.flowsheetEditor.addPrevention">
        <option value="">Select Below</option>
    </select>

    <br/>

    <table id="itemTable" name="itemTable" class="table table-bordered table-striped table-hover table-sm">
        <thead>
        <tr>
            <th></th>
            <th>Type</th>
            <th>Display Name</th>
            <th>Guideline</th>
            <th>Graphable</th>
            <th>Measuring Instruction</th>
            <th>Validation</th>
        </tr>
        </thead>
        <tbody>
        </tbody>
    </table>

    </body>
</html>