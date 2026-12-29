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
<!DOCTYPE html>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>






<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>

<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    Provider provider = loggedInInfo.getLoggedInProvider();
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Flowsheet Manager</title>
        <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <script src="<%=request.getContextPath() %>/js/global.js"></script>
        <script src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js"></script>
        <script src="<%=request.getContextPath() %>/share/javascript/Oscar.js"></script>


        <script>
            document.addEventListener('DOMContentLoaded', function () {
                const pending = new URLSearchParams(location.search).get('refreshPending') === '1';
                document.getElementById('refresh-pending').hidden = !pending;
                listSystemFlowsheets();
                listFlowsheets1();
            });

            function triggerCell(labels) {
                const cell = jQuery('<td>');
                for (const [index, label] of (labels || []).entries()) {
                    if (index > 0) cell.append(document.createElement('br'));
                    cell.append(document.createTextNode(label));
                }
                return cell;
            }

            function listSystemFlowsheets() {
                jQuery.getJSON("<%=request.getContextPath()%>/admin/Flowsheet?method=listSystem", {},
                    function (xml) {
                        var tbody = jQuery('#systemFsTable tbody');
                        tbody.empty();
                        var arr = [];
                        if (Array.isArray(xml.results)) {
                            arr = xml.results;
                        } else if (xml.results) {
                            arr = [xml.results];
                        }

                        for (var i = 0; i < arr.length; i++) {
                            var fs = arr[i];
                            if (!fs) {
                                continue;
                            }
                            var $tr = jQuery('<tr>');
                            $tr.append(jQuery('<td>'));
                            $tr.append(jQuery('<td>').text(fs.displayName != null ? fs.displayName : ''));
                            $tr.append(jQuery('<td>').text(fs.name != null ? fs.name : ''));
                            $tr.append(triggerCell(fs.triggers));
                            tbody.append($tr);
                        }
                    });
            }

            function listFlowsheets1() {
                listFlowsheets('clinic');
                listFlowsheets('provider');
                listFlowsheets('patient');
            }

            function listFlowsheets(scope) {
                jQuery.getJSON("<%=request.getContextPath()%>/admin/Flowsheet?method=list&scope=" + encodeURIComponent(scope), {},
                    function (xml) {
                        var tbody = jQuery('#' + scope + 'Table tbody');
                        tbody.empty();
                        var arr = [];
                        if (Array.isArray(xml.results)) {
                            arr = xml.results;
                        } else if (xml.results) {
                            arr = [xml.results];
                        }

                        for (var i = 0; i < arr.length; i++) {
                            (function (fs) {
                                if (!fs) {
                                    return;
                                }
                                var $tr = jQuery('<tr>');
                                var $deleteLink = jQuery('<a>')
                                    .attr({
                                        href: 'javascript:void(0)',
                                        title: 'Remove',
                                        'aria-label': 'Remove'
                                    })
                                    .on('click', function () { deleteFlowsheet(fs.id); })
                                    .append(
                                        '<svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 16 16" fill="currentColor" aria-hidden="true" style="color:#dc3545;vertical-align:middle;">' +
                                        '<path d="M4.646 4.646a.5.5 0 0 1 .708 0L8 7.293l2.646-2.647a.5.5 0 0 1 .708.708L8.707 8l2.647 2.646a.5.5 0 0 1-.708.708L8 8.707l-2.646 2.647a.5.5 0 0 1-.708-.708L7.293 8 4.646 5.354a.5.5 0 0 1 0-.708z"/>' +
                                        '</svg>'
                                    );
                                $tr.append(jQuery('<td>').append($deleteLink));

                                var $editLink = jQuery('<a>')
                                    .attr('href', 'javascript:void(0)')
                                    .text(fs.displayName != null ? fs.displayName : '')
                                    .on('click', function () { editFlowsheet(fs.id); });
                                $tr.append(jQuery('<td>').append(jQuery('<u>').append($editLink)));
                                $tr.append(jQuery('<td>').text(fs.template != null ? fs.template : ''));
                                $tr.append(triggerCell(fs.triggers));
                                $tr.append(jQuery('<td>').text(fs.dateCreated != null ? fs.dateCreated : ''));
                                $tr.append(jQuery('<td>').text(fs.createdBy != null ? fs.createdBy : ''));
                                $tr.append(jQuery('<td>').text(fs.details != null ? fs.details : ''));
                                tbody.append($tr);
                            })(arr[i]);
                        }
                    });
            }

            function addNewFlowsheet(scope) {
                location.href = '<%=request.getContextPath()%>/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetAdd?scope=' + encodeURIComponent(scope);
            }

            function editFlowsheet(id) {
                location.href = '<%=request.getContextPath()%>/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetEditor?id=' + encodeURIComponent(id);
            }

            function deleteFlowsheet(id) {
                if (confirm('Are you sure you would like to delete this flowhseet?')) {
                    jQuery.post("<%=request.getContextPath()%>/admin/Flowsheet",
                        {method: "deleteFlowsheet", id: id},
                        function (xml) {
                            document.getElementById('refresh-pending').hidden = !xml.refreshPending;
                            listSystemFlowsheets();
                            listFlowsheets1();
                        }, 'json'
                    );
                }
            }
        </script>
    </head>

    <body>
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
           onClick="addNewFlowsheet('clinic')"/>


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
           onClick="addNewFlowsheet('provider')"/>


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
           onClick="addNewFlowsheet('patient')"/>

    </body>
</html>