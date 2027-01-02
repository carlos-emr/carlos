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
        <title>Flowsheet Manager</title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/flowsheet/carlosFlowsheetManager.js" defer="defer"/>
    </head>

    <body data-start="encounter.flowsheetManager" data-settings="${carlos:forJsonAttribute(page.settings())}">
    <h2>Manage Flowsheets</h2>
    <p id="refresh-pending" role="status" hidden><fmt:message key="flowsheet.refreshPending"/></p>
    <br/>

    <h4>System Flowsheets</h4>
    <table id="systemFsTable" name="systemFsTable"
           class="table table-bordered table-striped table-hover table-sm">
        <thead>
        <tr>
            <th></th>
            <th style="width:20%">Display Name</th>
            <th style="width:20%">Name (Template)</th>
            <th>Trigger(s)</th>
        </tr>
        </thead>
        <tbody>
        </tbody>
    </table>
    <br/>
    <br/>

    <h4>Custom Flowsheets</h4>
    <br/><br/>
    <h6>Clinic-level</h6>
    <table id="clinicTable" name="fsTable" class="table table-bordered table-striped table-hover table-sm">
        <thead>
        <tr>
            <th></th>
            <th>Name</th>
            <th>System Template</th>
            <th>Trigger(s)</th>
            <th>Date Created</th>
            <th>Created By</th>
            <th></th>
        </tr>
        </thead>
        <tbody>
        </tbody>
    </table>
    <input type="button" class="btn btn-primary" value="Add New Custom Flowsheet for the clinic"
           data-on-click="encounter.flowsheetManager.add" data-scope="clinic"/>


    <br/><br/>
    <h6>Provider-level</h6>
    <table id="providerTable" name="fsTable" class="table table-bordered table-striped table-hover table-sm">
        <thead>
        <tr>
            <th></th>
            <th>Name</th>
            <th>System Template</th>
            <th>Trigger(s)</th>
            <th>Date Created</th>
            <th>Created By</th>
            <th>Provider</th>
        </tr>
        </thead>
        <tbody>
        </tbody>
    </table>
    <input type="button" class="btn btn-primary" value="Add New Custom Flowsheet for a Provider"
           data-on-click="encounter.flowsheetManager.add" data-scope="provider"/>


    <br/><br/>
    <h6>Patient-level</h6>
    <table id="patientTable" name="fsTable" class="table table-bordered table-striped table-hover table-sm">
        <thead>
        <tr>
            <th></th>
            <th>Name</th>
            <th>System Template</th>
            <th>Trigger(s)</th>
            <th>Date Created</th>
            <th>Created By</th>
            <th>Patient</th>
        </tr>
        </thead>
        <tbody>
        </tbody>
    </table>
    <input type="button" class="btn btn-primary" value="Add New Custom Flowsheet for a Patient"
           data-on-click="encounter.flowsheetManager.add" data-scope="patient"/>

    </body>
</html>