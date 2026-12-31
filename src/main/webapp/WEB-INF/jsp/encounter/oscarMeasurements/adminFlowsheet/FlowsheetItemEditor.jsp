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
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN"
"http://www.w3.org/TR/html4/loose.dtd">
<%-- This JSP is the first page you see when you enter 'report by template' --%>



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




<%@ taglib uri="carlos" prefix="carlos" %>



<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    Provider provider = loggedInInfo.getLoggedInProvider();
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title>CARLOS Jobs</title>
        <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <script src="<%=request.getContextPath() %>/js/global.js"></script>
        <script src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js"></script>
        <script src="<%=request.getContextPath() %>/share/javascript/Oscar.js"></script>

        <style>
            .red {
                color: red
            }

        </style>
        <%
            String flowsheetId = request.getParameter("flowsheetId");
            // The kind of the item, because a measurement and a prevention can have the same name.
            String kind = request.getParameter("kind");
            String measurementType = request.getParameter("measurementType");
        %>
        <script>
            document.addEventListener('DOMContentLoaded', function () {

                loadValidations();
                loadWarnings();
                loadTargets();
            });

            function loadItem() {
                <c:set var="__enc_1"><carlos:encode value='<%= flowsheetId %>' context="uriComponent"/></c:set>
                <c:set var="__enc_2"><carlos:encode value='<%= measurementType %>' context="uriComponent"/></c:set>
                jQuery.getJSON("<%=request.getContextPath()%>/admin/FlowsheetItemDetails?flowsheetId=<carlos:encode value='${__enc_1}' context="javaScript"/>&kind=<carlos:encode value='<%= kind %>' context="uriComponent"/>&measurementType=<carlos:encode value='${__enc_2}' context="javaScript"/>", {},
                    function (xml) {
                        document.getElementById('displayName').value = xml.displayName;
                        document.getElementById('guideline').value = xml.guideline;
                        document.getElementById('graphable').value = xml.graphable;
                        document.getElementById('measuringInstruction').value = xml.measuringInstruction;
                        document.getElementById('validations').value = xml.validationId ?? '';
                    });
            }

            function loadValidations() {
                jQuery.getJSON("<%=request.getContextPath()%>/admin/FlowsheetValidations", {},
                    function (xml) {
                        var arr = [];
                        if (Array.isArray(xml.results)) {
                            arr = xml.results;
                        } else if (xml.results) {
                            arr = [xml.results];
                        }

                        var $select = jQuery('#validations');
                        for (var i = 0; i < arr.length; i++) {
                            if (!arr[i]) {
                                continue;
                            }
                            $select.append(jQuery('<option>')
                                .val(arr[i].id != null ? arr[i].id : '')
                                .text(arr[i].displayName != null ? arr[i].displayName : ''));
                        }

                        loadItem();
                    });
            }

            function loadWarnings() {
                <c:set var="__enc_3"><carlos:encode value='<%= flowsheetId %>' context="uriComponent"/></c:set>
                <c:set var="__enc_4"><carlos:encode value='<%= measurementType %>' context="uriComponent"/></c:set>
                jQuery.getJSON("<%=request.getContextPath()%>/admin/FlowsheetItemWarnings?flowsheetId=<carlos:encode value='${__enc_3}' context="javaScript"/>&kind=<carlos:encode value='<%= kind %>' context="uriComponent"/>&measurementType=<carlos:encode value='${__enc_4}' context="javaScript"/>", {},
                    function (xml) {
                        var tbody = jQuery("#warningTable tbody");
                        tbody.empty();

                        var rules = Array.isArray(xml.rules) ? xml.rules : [];
                        for (var x = 0; x < rules.length; x++) {
                            (function (rule) {
                                if (!rule) {
                                    return;
                                }
                                var $tr = jQuery('<tr>');
                                var $removeLink = jQuery('<a>')
                                    .attr({
                                        href: 'javascript:void(0)',
                                        title: 'Remove',
                                        'aria-label': 'Remove'
                                    })
                                    .on('click', function () { removeWarning(rule.hash); })
                                    .append(
                                        '<svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 16 16" fill="currentColor" aria-hidden="true" style="color:#dc3545;vertical-align:middle;">' +
                                        '<path d="M4.646 4.646a.5.5 0 0 1 .708 0L8 7.293l2.646-2.647a.5.5 0 0 1 .708.708L8.707 8l2.647 2.646a.5.5 0 0 1-.708.708L8 8.707l-2.646 2.647a.5.5 0 0 1-.708-.708L7.293 8 4.646 5.354a.5.5 0 0 1 0-.708z"/>' +
                                        '</svg>'
                                    );
                                $tr.append(jQuery('<td>').append($removeLink));
                                $tr.append(jQuery('<td>').text(rule.strength != null ? rule.strength : ''));
                                $tr.append(jQuery('<td>').text(rule.type != null ? rule.type : ''));
                                $tr.append(jQuery('<td>').text(rule.param != null ? rule.param : ''));
                                $tr.append(jQuery('<td>').text(rule.value != null ? rule.value : ''));
                                tbody.append($tr);
                            })(rules[x]);
                        }
                    });
            }

            function loadTargets() {
                <c:set var="__enc_5"><carlos:encode value='<%= flowsheetId %>' context="uriComponent"/></c:set>
                <c:set var="__enc_6"><carlos:encode value='<%= measurementType %>' context="uriComponent"/></c:set>
                jQuery.getJSON("<%=request.getContextPath()%>/admin/FlowsheetItemTargets?flowsheetId=<carlos:encode value='${__enc_5}' context="javaScript"/>&kind=<carlos:encode value='<%= kind %>' context="uriComponent"/>&measurementType=<carlos:encode value='${__enc_6}' context="javaScript"/>", {},
                    function (xml) {
                        var tbody = jQuery("#targetTable tbody");
                        tbody.empty();

                        var rules = Array.isArray(xml.rules) ? xml.rules : [];
                        for (var x = 0; x < rules.length; x++) {
                            (function (rule) {
                                if (!rule) {
                                    return;
                                }
                                var $tr = jQuery('<tr>');
                                var $removeLink = jQuery('<a>')
                                    .attr({
                                        href: 'javascript:void(0)',
                                        title: 'Remove',
                                        'aria-label': 'Remove'
                                    })
                                    .on('click', function () { removeTarget(rule.hash); })
                                    .append(
                                        '<svg xmlns="http://www.w3.org/2000/svg" width="14" height="14" viewBox="0 0 16 16" fill="currentColor" aria-hidden="true" style="color:#dc3545;vertical-align:middle;">' +
                                        '<path d="M4.646 4.646a.5.5 0 0 1 .708 0L8 7.293l2.646-2.647a.5.5 0 0 1 .708.708L8.707 8l2.647 2.646a.5.5 0 0 1-.708.708L8 8.707l-2.646 2.647a.5.5 0 0 1-.708-.708L7.293 8 4.646 5.354a.5.5 0 0 1 0-.708z"/>' +
                                        '</svg>'
                                    );
                                $tr.append(jQuery('<td>').append($removeLink));
                                $tr.append(jQuery('<td>').text(rule.indicator != null ? rule.indicator : ''));
                                $tr.append(jQuery('<td>').text(rule.type != null ? rule.type : ''));
                                $tr.append(jQuery('<td>').text(rule.param != null ? rule.param : ''));
                                $tr.append(jQuery('<td>').text(rule.value != null ? rule.value : ''));
                                tbody.append($tr);
                            })(rules[x]);
                        }
                    });
            }

            function saveItem() {
                jQuery.post('<%=request.getContextPath()%>/admin/FlowsheetItemSave',
                    jQuery('#theForm').serialize(),
                    function (data) {
                        <c:set var="__enc_7"><carlos:encode value='<%= flowsheetId %>' context="uriComponent"/></c:set>
                        location.href = '<%=request.getContextPath()%>/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetEditor?id=<carlos:encode value='${__enc_7}' context="javaScript"/>';
                    }).fail(function () {
                        document.getElementById('save-error').hidden = false;
                    });
            }

            function addNewWarning() {
                <c:set var="__enc_8"><carlos:encode value='<%= flowsheetId %>' context="uriComponent"/></c:set>
                <c:set var="__enc_9"><carlos:encode value='<%= measurementType %>' context="uriComponent"/></c:set>
                location.href = '<%=request.getContextPath()%>/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetAddWarning?flowsheetId=<carlos:encode value='${__enc_8}' context="javaScript"/>&kind=<carlos:encode value='<%= kind %>' context="uriComponent"/>&measurementType=<carlos:encode value='${__enc_9}' context="javaScript"/>';
            }

            function addNewTarget() {
                <c:set var="__enc_10"><carlos:encode value='<%= flowsheetId %>' context="uriComponent"/></c:set>
                <c:set var="__enc_11"><carlos:encode value='<%= measurementType %>' context="uriComponent"/></c:set>
                location.href = '<%=request.getContextPath()%>/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetAddTarget?flowsheetId=<carlos:encode value='${__enc_10}' context="javaScript"/>&kind=<carlos:encode value='<%= kind %>' context="uriComponent"/>&measurementType=<carlos:encode value='${__enc_11}' context="javaScript"/>';
            }

            function removeWarning(hash) {
                jQuery.post('<%=request.getContextPath()%>/admin/FlowsheetItemWarningRemove', {
                        flowsheetId: '<carlos:encode value='<%= flowsheetId %>' context="javaScriptBlock"/>',
                        kind: '<carlos:encode value='<%= kind %>' context="javaScriptBlock"/>',
                        type: '<carlos:encode value='<%= measurementType %>' context="javaScriptBlock"/>',
                        hash: hash
                    },
                    function (data) {
                        loadWarnings();
                    });
            }

            function removeTarget(hash) {
                jQuery.post('<%=request.getContextPath()%>/admin/FlowsheetItemTargetRemove', {
                        flowsheetId: '<carlos:encode value='<%= flowsheetId %>' context="javaScriptBlock"/>',
                        kind: '<carlos:encode value='<%= kind %>' context="javaScriptBlock"/>',
                        type: '<carlos:encode value='<%= measurementType %>' context="javaScriptBlock"/>',
                        hash: hash
                    },
                    function (data) {
                        loadTargets();
                    });
            }

        </script>
    </head>

    <body>
    <h2>Flowsheet Item Editor</h2>
    <br/>
    <p id="save-error" role="alert" hidden><fmt:message key="flowsheet.itemSaveError"/></p>
    <form name="theForm" id="theForm">
        <input type="hidden" name="flowsheetId" value="<carlos:encode value='<%= flowsheetId %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="kind" value="<carlos:encode value='<%= kind %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="measurementType" value="<carlos:encode value='<%= measurementType %>' context="htmlAttribute"/>"/>

        <table style="width:20%">
            <tr>
                <td><b>Display Name:</b></td>
                <td><input type="text" name="displayName" id="displayName" value=""/></td>
            </tr>
            <tr>
                <td><b>Guidelines:</b></td>
                <td><input type="text" name="guideline" id="guideline" value=""/></td>
            </tr>
            <tr>
                <td><b>Graphable:</b></td>
                <td>
                    <select name="graphable" id="graphable">
                        <option value="yes">Yes</option>
                        <option value="no">No</option>
                    </select>
                </td>
            </tr>
            <tr>
                <td><b>Measuring Instruction:</b></td>
                <td><input type="text" name="measuringInstruction" id="measuringInstruction" value=""/></td>
            </tr>
            <tr>
                <td><b>Validation:</b></td>
                <td>
                    <select id="validations" name="validations">
                        <option value="">Select Below</option>
                    </select>
                    <br/><small><fmt:message key="flowsheet.validationNote"/></small>
                </td>
            </tr>
            <tr>
                <td colspan="2">
                    <input type="button" value="Save" onClick="saveItem()"/>
                </td>
            </tr>
        </table>
    </form>

    <br/>
    <br/>

    <b>Recommendations/Warnings:</b>
    <table id="warningTable" class="table table-bordered table-striped table-hover table-sm" style="width:70%">
        <thead>
        <th></th>
        <th>Type</th>
        <th>Condition</th>
        <th>Parameter</th>
        <th>Value</th>
        </thead>
        <tbody>
        </tbody>
    </table>
    <input type="button" class="btn btn-primary" value="Add New" onClick="addNewWarning()"/>
    <br/>
    <br/>

    <b>Targets:</b>
    <table id="targetTable" class="table table-bordered table-striped table-hover table-sm" style="width:70%">
        <thead>
        <th></th>
        <th>Indicator</th>
        <th>Type</th>
        <th>Parameter</th>
        <th>Value</th>

        </thead>
        <tbody>
        </tbody>
    </table>
    <input type="button" class="btn btn-primary" value="Add New" onClick="addNewTarget()"/>
    </body>
</html>
