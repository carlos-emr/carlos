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




<%@ taglib uri="carlos" prefix="carlos" %>



<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    Provider provider = loggedInInfo.getLoggedInProvider();
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Flowsheet Editor</title>
        <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <script src="<%=request.getContextPath() %>/js/global.js"></script>
        <script src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js"></script>
        <script src="<%=request.getContextPath() %>/share/javascript/Oscar.js"></script>


        <%
            String id = request.getParameter("id");
        %>
        <script>
            document.addEventListener('DOMContentLoaded', function () {
                loadFlowsheet();
                loadTypes();
                loadPreventionTypes();
            });

            function editItem(flowsheetId, item) {
                location.href = '<%=request.getContextPath()%>/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetItemEditor?flowsheetId=' + encodeURIComponent(flowsheetId) + '&kind=' + encodeURIComponent(item.kind) + '&measurementType=' + encodeURIComponent(item.type);
            }

            function removeItem(item) {
                jQuery.post('<%=request.getContextPath()%>/admin/FlowsheetItemRemove', {
                        flowsheetId: '<carlos:encode value='<%= id %>' context="javaScriptBlock"/>',
                        kind: item.kind,
                        id: item.type
                    },
                    function (data) {
                        loadFlowsheet();
                    });
            }

            function sortItem(id, direction) {
                alert('sort ' + direction);
            }

            function loadFlowsheet() {
                jQuery.getJSON("<%=request.getContextPath()%>/admin/FlowsheetDetails?id=<carlos:encode value='<%= id %>' context="uriComponent"/>", {},
                    function (xml) {
                        $("#itemTable tbody").empty();
                        document.getElementById('name').textContent = xml.name;
                        document.getElementById('template').textContent = xml.template;
                        document.getElementById('createdBy').textContent = xml.createdBy;
                        document.getElementById('createdDate').textContent = xml.createdDate;
                        document.getElementById('dxCodeTriggers').innerText = xml.triggers.join('\n');
                        document.getElementById('recommendationColour').textContent = xml.recommendationColour;
                        document.getElementById('warningColour').textContent = xml.warningColour;


                        for (var x = 0; x < xml.items.length; x++) {
                            (function(i) {
                                var $tr = $('<tr>');
                                var $tdActions = $('<td>');
                                var $removeLink = $('<a>')
                                    .attr({href: 'javascript:void(0)', title: 'Remove', 'aria-label': 'Remove'})
                                    .on('click', function() { removeItem(i); });
                                $removeLink.append(
                                    '<svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 16 16" fill="currentColor" aria-hidden="true" style="color:#dc3545;vertical-align:middle;">' +
                                    '<path d="M4.646 4.646a.5.5 0 0 1 .708 0L8 7.293l2.646-2.647a.5.5 0 0 1 .708.708L8.707 8l2.647 2.646a.5.5 0 0 1-.708.708L8 8.707l-2.646 2.647a.5.5 0 0 1-.708-.708L7.293 8 4.646 5.354a.5.5 0 0 1 0-.708z"/>' +
                                    '</svg>'
                                );
                                var $editLink = $('<a>').attr('href', 'javascript:void(0)').on('click', function() { editItem('<carlos:encode value='<%= id %>' context="javaScriptBlock"/>', i); });
                                $editLink.append($('<img>').attr({src: '<%=request.getContextPath()%>/images/edit.png', border: '0'}));
                                var $upLink = $('<a>').attr('href', 'javascript:void(0)').on('click', function() { sortItem(i.type, 'up'); });
                                $upLink.append($('<img>').attr({src: '<%=request.getContextPath()%>/images/icon_up_sort_arrow.png', border: '0'}));
                                var $downLink = $('<a>').attr('href', 'javascript:void(0)').on('click', function() { sortItem(i.type, 'down'); });
                                $downLink.append($('<img>').attr({src: '<%=request.getContextPath()%>/images/icon_down_sort_arrow.png', border: '0'}));
                                $tdActions.append($removeLink).append('\u00a0').append($editLink).append('\u00a0').append($upLink).append('\u00a0').append($downLink);
                                $tr.append($tdActions);
                                $tr.append($('<td>').text(i.type));
                                $tr.append($('<td>').text(i.displayName));
                                $tr.append($('<td>').text(i.guideline));
                                $tr.append($('<td>').text(i.graphable));
                                $tr.append($('<td>').text(i.measuringInstruction));
                                $tr.append($('<td>').text(i.validation));
                                $("#itemTable tbody").append($tr);
                            })(xml.items[x]);
                        }
                    });
            }

            function loadTypes() {
                jQuery.getJSON("<%=request.getContextPath()%>/admin/FlowsheetMeasurementTypes", {},
                    function (xml) {
                        var arr = new Array();
                        if (xml.results instanceof Array) {
                            arr = xml.results;
                        } else {
                            arr[0] = xml.results;
                        }

                        for (var i = 0; i < arr.length; i++) {
                            jQuery('#types').append($('<option>').attr('value', arr[i].id).text(arr[i].displayName));
                        }
                    });
            }


            function loadPreventionTypes() {
                jQuery.getJSON("<%=request.getContextPath()%>/admin/FlowsheetPreventionTypes", {},
                    function (xml) {
                        var arr = new Array();
                        if (xml.results instanceof Array) {
                            arr = xml.results;
                        } else {
                            arr[0] = xml.results;
                        }

                        for (var i = 0; i < arr.length; i++) {
                            jQuery('#preventionTypes').append($('<option>').attr('value', arr[i].id).text(arr[i].displayName));
                        }
                    });
            }


            function addMeasurement() {
                var typeId = document.getElementById('types').value;
                if (typeId === '') return;

                $.post('<%=request.getContextPath()%>/admin/FlowsheetAddMeasurement', {
                    flowsheetId:'<carlos:encode value='<%= id %>' context="javaScriptBlock"/>',
                    measurementTypeId: typeId
                }, function (data) {
                    loadFlowsheet();
                });
            }

            function addPrevention() {
                var typeId = document.getElementById('preventionTypes').value;
                if (typeId === '') return;

                $.post('<%=request.getContextPath()%>/admin/FlowsheetAddPrevention', {
                    flowsheetId:'<carlos:encode value='<%= id %>' context="javaScriptBlock"/>',
                    preventionType: typeId
                }, function (data) {
                    loadFlowsheet();
                });
            }


        </script>
    </head>

    <body>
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

    <select id="types" onChange="addMeasurement()">
        <option value="">Select Below</option>
    </select>

    &nbsp;&nbsp;&nbsp;

    <select id="preventionTypes" onChange="addPrevention()">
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