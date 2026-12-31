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

<%@page import="io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated" %>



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
        <title>CARLOS Jobs</title>

        <script src="<%=request.getContextPath()%>/js/global.js"></script>
        <script src="<%=request.getContextPath()%>/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="<%=request.getContextPath()%>/library/jquery/jquery-compat.js"></script>
        <script src="<%=request.getContextPath()%>/share/javascript/Oscar.js"></script>
        <script src="<%=request.getContextPath()%>/library/jquery/jquery-ui-1.14.2.min.js"></script>
        <script src="<%=request.getContextPath()%>/js/demographicProviderAutocomplete.js"></script>
        <script src="<%=request.getContextPath()%>/js/carlosAutocomplete.js"></script>

        <link href="<%=request.getContextPath()%>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
        <link href="<%=request.getContextPath()%>/library/jquery/jquery-ui-1.14.2.min.css" rel="stylesheet">
        <link href="<%=request.getContextPath()%>/share/css/demographicProviderAutocomplete.css" media="all"
              rel="stylesheet">


        <style>
            .red {
                color: red
            }

        </style>
        <%
            String scope = request.getParameter("scope");
        %>
        <script>

            function updateScope() {
                var scopeVal = document.getElementById('scope').value;
                if (scopeVal == "clinic" || scopeVal == "") {
                    document.getElementById('providerTR').style.display = 'none';
                    document.getElementById('patientTR').style.display = 'none';
                }
                if (scopeVal == "provider") {
                    document.getElementById('providerTR').style.display = '';
                    document.getElementById('patientTR').style.display = 'none';
                }
                if (scopeVal == "patient") {
                    document.getElementById('providerTR').style.display = 'none';
                    document.getElementById('patientTR').style.display = '';
                }
            }

            document.addEventListener('DOMContentLoaded', function () {
                updateScope();
                getSystemFlowsheets();
            });

            function getSystemFlowsheets() {
                jQuery.getJSON("<%=request.getContextPath()%>/admin/FlowsheetListSystem", {},
                    function (xml) {
                        var arr = [];
                        if (Array.isArray(xml.results)) {
                            arr = xml.results;
                        } else if (xml.results) {
                            arr = [xml.results];
                        }

                        var $template = $("#template");
                        $template.empty();
                        $template.append($('<option>').val('').text('Select Below'));

                        for (var i = 0; i < arr.length; i++) {
                            var fs = arr[i];
                            if (!fs) {
                                continue;
                            }
                            $template.append($('<option>')
                                .val(fs.name != null ? fs.name : '')
                                .text(fs.displayName != null ? fs.displayName : ''));
                        }
                    });
            }

            function saveFlowsheet() {
                if (!document.getElementById('theForm').reportValidity()) {
                    return;
                }
                jQuery.post('<%=request.getContextPath()%>/admin/FlowsheetAdd',
                    jQuery('#theForm').serialize(),
                    function (data) {
                        const pending = data.refreshPending ? '?refreshPending=1' : '';
                        location.href = '<%=request.getContextPath()%>/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetManager' + pending;
                    }).fail(function () {
                        document.getElementById('save-error').hidden = false;
                    });
            }

            function updateDetails() {
                var template = document.getElementById('template').value;

                if (template != '') {
                    jQuery.getJSON("<%=request.getContextPath()%>/admin/FlowsheetTemplateDetails?template=" + encodeURIComponent(template), {},
                        function (xml) {
                            document.getElementById('recommendationColour').value = xml.recommendationColour;
                            document.getElementById('warningColour').value = xml.warningColour;
                            document.getElementById('triggers').value = xml.dxTriggers;
                        });
                }
            }
        </script>
    </head>

    <body>
    <h2>Add New Custom Flowsheet</h2>
    <br/>
    <p id="save-error" role="alert" hidden><fmt:message key="flowsheet.addError"/></p>
    <form id="theForm">
        <table style="width:30%" class="table table-striped table-hover table-sm">

            <tr>
                <td><b>Name:</b></td>
                <td><input type="text" name="name" value=""/></td>
            </tr>

            <tr>
                <td><b>Template:</b></td>
                <td>
                    <select name="template" id="template" onChange="updateDetails()">
                        <option value="">Select Below</option>
                    </select>
                </td>
            </tr>
            <tr>
                <td><b>Scope:</b></td>
                <td>
                    <select name="scope" id="scope" required onChange="updateScope()">
                        <option value="">Select Below</option>
                        <option value="<%=FlowSheetUserCreated.SCOPE_CLINIC %>" <%="clinic".equals(scope) ? "selected=\"selected\" " : "" %>>
                            Clinic
                        </option>
                        <option value="<%=FlowSheetUserCreated.SCOPE_PROVIDER %>" <%=FlowSheetUserCreated.isProviderScope(scope) ? "selected=\"selected\" " : "" %>>
                            Provider
                        </option>
                        <option value="<%=FlowSheetUserCreated.SCOPE_PATIENT %>" <%="patient".equals(scope) ? "selected=\"selected\" " : "" %>>
                            Patient
                        </option>
                    </select>
                </td>
            </tr>
            <tr style="display:none" id="providerTR">
                <td><b>Provider:</b></td>
                <td>
                    <input type="text" name="providerAC" id="providerAC"/>
                    <div id="provider_choices" class="autocomplete"></div>
                </td>
            </tr>
            <tr style="display:none" id="patientTR">
                <td><b>Patient:</b></td>
                <td>
                    <input type="text" name="demographicAC" id="demographicAC"/>
                    <div id="demographic_choices" class="autocomplete"></div>
                </td>
            </tr>
            <tr>
                <td><b>Triggers:</b></td>
                <td><input type="text" name="triggers" id="triggers" value=""/> (codeSystem:code[,codeSystem:code]+)
                </td>
            </tr>
            <tr>
                <td><b>Recommendation Colour:</b></td>
                <td><input type="text" name="recommendationColour" id="recommendationColour" value=""/></td>
            </tr>
            <tr>
                <td><b>Warning Colour:</b></td>
                <td><input type="text" name="warningColour" id="warningColour" value=""/></td>
            </tr>
            <tr>
                <td colspan="2">
                    <input type="button" class="btn btn-primary" value="Save" onClick="saveFlowsheet();"/>
                </td>
            </tr>
        </table>
        <input type="hidden" name="providerNo" id="providerNo" value=""/>
        <input type="hidden" name="demographicNo" id="demographicNo" value=""/>
    </form>

    <script>
        initDemographicAutocomplete("#demographicAC", "<%= request.getContextPath() %>",
            function (demographicNo, formattedName) {
                document.getElementById('demographicNo').value = demographicNo;
                document.getElementById('demographicAC').value = formattedName;
            });

        initProviderAutocomplete("#providerAC", "<%= request.getContextPath() %>",
            function (providerNo, firstName, lastName) {
                document.getElementById('providerNo').value = providerNo;
                document.getElementById('providerAC').value = lastName + "," + firstName;
            });
    </script>
    </body>
</html>