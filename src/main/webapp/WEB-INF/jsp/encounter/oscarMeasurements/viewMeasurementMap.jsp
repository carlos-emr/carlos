<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>


<%@ page
        import="java.util.*, io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementMapConfig" %>


<%

%>

<link rel="stylesheet" type="text/css"
      href="<%= request.getContextPath() %>/oscarMDS/encounterStyles.css">

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title>Measurement Mapping Configuration</title>

    <script type="text/javascript" language=javascript>

        function newWindow(varpage, windowname) {
            var page = varpage;
            windowprops = "fullscreen=yes,toolbar=yes,directories=no,resizable=yes,dependent=yes,scrollbars=yes,location=yes,status=yes,menubar=yes";
            var popup = window.open(varpage, windowname, windowprops);
        }

        function addLoinc() {
            var loinc_code = document.LOINC.loinc_code.value;
            var name = document.LOINC.name.value;

            if (loinc_code.length > 0 && name.length > 0) {
                if (modCheck(loinc_code)) {
                    document.LOINC.identifier.value = loinc_code + ',PATHL7,' + name;
                    return true;
                }
            } else {
                alert("Please specify both a loinc code and a name before adding.");
            }

            return false;
        }

        function modCheck(code) {
            if (code.charAt(0) == 'x' || code.charAt(0) == 'X') {
                return true;
            } else {

                var codeArray = new Array();
                codeArray = code.split('-');
                var length = codeArray[0].length;

                var even = false;
                if ((length % 2) == 0) even = true;


                var oddNums = '';
                var evenNums = '';

                length--;
                for (length; length >= 0; length--) {
                    if (even) {
                        even = false;
                        evenNums = evenNums + codeArray[0].charAt(length);
                    } else {
                        even = true;
                        oddNums = oddNums + codeArray[0].charAt(length);
                    }
                }

                oddNums = oddNums * 2;
                var newNum = evenNums + oddNums;
                var sum = 0;


                for (var i = 0; i < newNum.length; i++) {
                    sum = sum + parseInt(newNum.charAt(i));
                }

                var newSum = sum;

                while ((newSum % 10) != 0) {
                    newSum++;
                }

                var checkDigit = newSum - sum;
                if (checkDigit == codeArray[1]) {
                    return true;
                } else {
                    alert("The loinc code specified is not a valid loinc code, please start the code with an 'X' if you would like to make your own.");
                    return false;
                }

            }

        }

        <%String outcome = request.getParameter("outcome");
        if (outcome != null){
            if (outcome.equals("success")){
                %>
        alert("Successfully added loinc code");
        window.opener.location.reload()
        window.close();
        <%
    }else if (outcome.equals("failedcheck")){
        %>
        alert("Unable to add code: The specified code already exists in the database");
        <%
    }else{
        %>
        alert("Failed to add the new code");
        <%
    }
}%>


    </script>
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
    <style type="text/css">


        .even {
            background-color: #ccccff;
        }
    </style>
</head>

<body>
<form method="post" name="LOINC" action="encounter/oscarMeasurements/NewMeasurementMap"><input
        type="hidden" name="identifier" value="">
    <table width="100%" height="100%" border="0">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRow" colspan="9" align="left">
                <table width="100%">
                    <tr>
                        <td align="left"><input type="button"
                                                value=" <fmt:message key="global.btnClose"/> "
                                                onClick="window.close()"></td>
                        <td align="right">

                            <a href="<%= request.getContextPath() %>/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> |
                            <a href="<%= request.getContextPath() %>/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td valign="top">

                <table>
                    <tr>
                        <th valign="bottom" class="Header">MEAS</th>
                        <th valign="bottom" class="Header">Loinc Code</th>
                        <th valign="bottom" class="Header">Desc</th>
                        <th valign="bottom" class="Header">--</th>
                        <%
                            MeasurementMapConfig map = new MeasurementMapConfig();
                            List<MeasurementMapConfig.UnmappedLabCode> unmapped = map.getUnmappedMeasurements();
                            Set<String> types = new TreeSet<String>();
                            for (String source : map.getLabTypes()) if (source != null && !source.isBlank()) types.add(source);
                            for (MeasurementMapConfig.UnmappedLabCode code : unmapped) types.add(code.type());
                            types.remove("FLOWSHEET");
                            for (String type : types) {%>
                        <th valign="bottom" class="Header"><carlos:encode value='<%= type %>' context="html"/>
                        </th>
                        <%}%>
                    </tr>
                    <tbody>
                    <%


                        List<String> list = map.getDistinctLoincCodes();
                        boolean odd = true;
                        for (String s : list) {

                            List<HashMap<String, String>> codesHash = map.getMappedCodesFromLoincCodes(s);
                            String desc = "";
                            if (codesHash.size() > 0) {
                                desc = getDesc(codesHash.get(0));
                            }

                            HashMap<String, HashMap<String, String>> h = map.getMappedCodesFromLoincCodesHash(s);

                            String measurement = getDisplay(h, "FLOWSHEET");

                    %>

                    <tr style="background-color:<%=rowColour(odd)%>">
                        <td class="Cell">
                            <% if (measurement != null && !measurement.isEmpty()) {%>
                            <carlos:encode value='<%= measurement %>' context="html"/>
                            <%} else {%>
                            <c:set var="__encMeasurementMapLoinc"><carlos:encode value='<%= s %>' context="uriComponent"/></c:set>
                            <c:set var="__encMeasurementMapUrl" value="${pageContext.request.contextPath}/encounter/oscarMeasurements/ViewAddMeasurementMap2?loinc=${__encMeasurementMapLoinc}" />
                            <a href="<carlos:encode value='${__encMeasurementMapUrl}' context="htmlAttribute"/>">map</a>
                            <%}%>
                        </td>
                        <td class="Cell"><carlos:encode value='<%= s %>' context="html"/>
                        </td>
                        <td class="Cell"><carlos:encode value='<%= desc %>' context="html"/>
                        </td>
                        <td class="Cell">&nbsp;</td>

                        <%for (String type : types) {%>
                        <td class="Cell"><carlos:encode value='<%= getDisplay(h, type) %>' context="html"/>
                        </td>
                        <%}%>


                    </tr>

                    <%
                            odd = !odd;
                        }%>
                    </tbody>
                    <tfoot>
                    <tr>
                        <td colspan="<%=4+types.size()%>" style="background-color:black;color:white" align="center">
                            Unmapped Codes
                        </td>
                    </tr>
                    <tr>
                        <td colspan="4">&nbsp;</td>
                        <%for (String type : types) {%>

                        <td valign="top" style="border: 1px solid black;">

                            <h4 class="Header" style="text-align:center"><carlos:encode value='<%= type %>' context="html"/>
                            </h4>
                            <ul>
                                <%
                                    for (MeasurementMapConfig.UnmappedLabCode code : unmapped) {
                                        if (!type.equals(code.type())) continue;
                                %>
                                <li><carlos:encode value='<%= code.identifier() %>' context="html"/> — <carlos:encode value='<%= code.name() %>' context="html"/></li>
                                <%}%>
                            </ul>
                        </td>
                        <%}%>
                    </tr>
                    </tfoot>
                </table>

            </td>
        </tr>
    </table>
</form>
</body>
</html>
<%!
    String rowColour(Boolean b) {
        if (b.booleanValue()) {
            b = Boolean.valueOf(!b);
            return "#DDDDDD";
        } else {

            return "#FFFFFF";
        }

    }


    String getDesc(HashMap<String, String> h) {
        return h.get("name");
    }

    String getDisplay(HashMap<String, HashMap<String, String>> h, String type) {
        HashMap<String, String> data = h.get(type);
        if (data == null) {
            return "";
        }
        return data.get("name") + ": " + data.get("ident_code");
    }

    String getCodeMap(List<HashMap<String, String>> list) {
        StringBuffer sb = new StringBuffer();

        for (HashMap<String, String> h : list) {
            sb.append(h.get("name") + " : " + h.get("lab_type") + "(" + h.get("ident_code") + ")   |  ");
        }
        return sb.toString();
    }
%>
