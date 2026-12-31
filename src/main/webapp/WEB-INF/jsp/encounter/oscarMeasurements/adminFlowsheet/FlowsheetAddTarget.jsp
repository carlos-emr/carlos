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
        <title>Flowsheet Editor</title>
        <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <script src="<%=request.getContextPath() %>/js/global.js"></script>
        <script src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js"></script>
        <script src="<%=request.getContextPath() %>/share/javascript/Oscar.js"></script>


        <%
            String flowsheetId = request.getParameter("flowsheetId");
            // The kind of the item, because a measurement and a prevention can have the same name.
            String kind = request.getParameter("kind");
            String measurementType = request.getParameter("measurementType");
        %>
        <script>
            document.addEventListener('DOMContentLoaded', function () {
                loadIndicators();
            });

            function loadIndicators() {
                <c:set var="__enc_1"><carlos:encode value='<%= flowsheetId %>' context="uriComponent"/></c:set>
                jQuery.getJSON("<%=request.getContextPath()%>/admin/FlowsheetIndicators?flowsheetId=<carlos:encode value='${__enc_1}' context="javaScript"/>", {},
                    function (xml) {
                        var arr = new Array();
                        if (xml.indicators instanceof Array) {
                            arr = xml.indicators;
                        } else {
                            arr[0] = xml.indicators;
                        }

                        for (var i = 0; i < arr.length; i++) {
                            $('#indicator').append($('<option>', {
                                value: arr[i].key,
                                text: arr[i].key
                            }));
                        }

                    });
            }


            function saveItem() {
                jQuery.post('<%=request.getContextPath()%>/admin/FlowsheetItemTargetSave',
                    jQuery('#theForm').serialize(),
                    function (data) {
                                                <c:set var="__enc_2"><carlos:encode value='<%= flowsheetId %>' context="uriComponent"/></c:set>
                        <c:set var="__enc_3"><carlos:encode value='<%= measurementType %>' context="uriComponent"/></c:set>
location.href = '<%=request.getContextPath()%>/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetItemEditor?flowsheetId=<carlos:encode value='${__enc_2}' context="javaScript"/>&kind=<carlos:encode value='<%= kind %>' context="uriComponent"/>&measurementType=<carlos:encode value='${__enc_3}' context="javaScript"/>';
                    }).fail(function () {
                        document.getElementById('rule-save-error').hidden = false;
                    });
            }

        </script>
    </head>

    <!--
    <rule indicationColor="LOW">
    <condition type="getDataAsDouble" param="WAIS" value="&gt;102" />
    <condition type="isMale" value="true" />
    </rule>
    -->
    <body>
    <h2>Flowsheet Target Editor</h2>
    <br/>
    <p id="rule-save-error" role="alert" hidden><fmt:message key="flowsheet.ruleSaveError"/></p>
    <form name="theForm" id="theForm">
        <input type="hidden" name="flowsheetId" value="<carlos:encode value='<%= flowsheetId %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="kind" value="<carlos:encode value='<%= kind %>' context="htmlAttribute"/>"/>
        <input type="hidden" name="measurementType" value="<carlos:encode value='<%= measurementType %>' context="htmlAttribute"/>"/>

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
                    <input type="button" value="Save" class="btn btn-primary" onClick="saveItem()"/>
                </td>
            </tr>
        </table>
    </form>

    </body>
</html>