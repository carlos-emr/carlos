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

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>


<%@ page
        import="java.util.*, io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementMapConfig" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.MeasurementMap" %>
<%

    MeasurementMapConfig mmc = new MeasurementMapConfig();
    String id = request.getParameter("id");
    String identifier = request.getParameter("identifier");
    String name = request.getParameter("name");
    String type = request.getParameter("type");

    if (identifier == null) identifier = "";
    if (name == null) name = "";
    if (type == null) type = "";

%>

<link rel="stylesheet" type="text/css"
      href="<%= request.getContextPath() %>/oscarMDS/encounterStyles.css">

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title>Measurement Mapping Configuration</title>

    <script type="text/javascript" language=javascript>

        function popupStart(vheight, vwidth, varpage, windowname) {
            var page = varpage;
            windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes";
            var popup = window.open(varpage, windowname, windowprops);
        }

        function newWindow(varpage, windowname) {
            var page = varpage;
            windowprops = "fullscreen=yes,toolbar=yes,directories=no,resizable=yes,dependent=yes,scrollbars=yes,location=yes,status=yes,menubar=yes";
            var popup = window.open(varpage, windowname, windowprops);
        }

        // Search only reads: it reloads this page by GET through the read-only view gate,
        // carrying just the search fields. Re-submitting the mapping form instead would POST to
        // that GET-only gate (HTTP 405), and the form's CSRF token must not end up in a URL
        // (issue #3335).
        function reloadPage() {
            var form = document.CONFIG;
            window.location.href = '<%= request.getContextPath() %>/encounter/oscarMeasurements/ViewRemapMeasurementMap'
                + '?id=' + encodeURIComponent(form.elements['id'].value)
                + '&identifier=' + encodeURIComponent(form.elements['identifier'].value)
                + '&name=' + encodeURIComponent(form.elements['name'].value)
                + '&type=' + encodeURIComponent(form.elements['type'].value)
                + '&searchstring=' + encodeURIComponent(form.elements['searchstring'].value);
            return false;
        }


        <%String outcome = request.getParameter("outcome");
        if (outcome != null){
            if (outcome.equals("success")){
                %>
        // Finish loading the response assets before the successful remap closes its own popup.
        window.addEventListener("load", function () {
            alert("Successfully remapped the measurement");
            window.opener.location.reload();
            window.close();
        }, {once: true});
        <%
    }else if (outcome.equals("failedcheck")){
        %>
        alert("Unable to remap the measurement: A measurement is already mapped to the specified code for that measurement type");
        <%
    }else{
        %>
        alert("Failed to remap the measurement");
        <%
    }
}%>

    </script>
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
</head>

<body>
<form method="post" name="CONFIG" action="RemapMeasurementMap">
    <input type="hidden" name="id" value="<carlos:encode value='<%= id %>' context="htmlAttribute"/>"> <input
        type="hidden" name="identifier" value="<carlos:encode value='<%= identifier %>' context="htmlAttribute"/>"> <input
        type="hidden" name="name" value="<carlos:encode value='<%= name %>' context="htmlAttribute"/>"> <input
        type="hidden" name="type" value="<carlos:encode value='<%= type %>' context="htmlAttribute"/>">
    <table width="100%" height="100%" border="0">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRow" colspan="9" align="left">
                <table width="100%">
                    <tr>
                        <td align="left"><input type="button"
                                                value=" <fmt:message key="global.btnClose"/> "
                                                onClick="window.close()"></td>
                        <td align="right"><a
                                href="<%= request.getContextPath() %>/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                                href="<%= request.getContextPath() %>/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td valign="middle">
                <center>
                    <table width="80%">
                        <tr>
                            <td colspan="2" valign="bottom" class="Header">Remap Identifier
                                Code
                            </td>
                        </tr>
                        <tr>
                            <td class="Cell" width="20%">Identifier:</td>
                            <td class="Cell" width="80%"><carlos:encode value='<%= identifier %>' context="html"/>
                            </td>
                        </tr>
                        <tr>
                            <td class="Cell" width="20%">Name:</td>
                            <td class="Cell" width="80%"><carlos:encode value='<%= name %>' context="html"/>
                            </td>
                        </tr>
                        <tr>
                            <td class="Cell" width="20%">Lab Type:</td>
                            <td class="Cell" width="80%"><carlos:encode value='<%= type %>' context="html"/>
                            </td>
                        </tr>
                        <tr>
                            <td class="Cell" width="20%">Search codes by name:</td>
                            <td class="Cell" width="80%">
                                <%
                                    String searchstring = request.getParameter("searchstring");
                                    if (searchstring == null)
                                        searchstring = "";
                                %>
                                <input type="text" size="30" name="searchstring"
                                       value="<carlos:encode value='<%= searchstring %>' context="htmlAttribute"/>"/> <input type="submit" value="Search"
                                                                            onclick="return reloadPage()"/></td>
                        <tr>
                            <td class="Cell" width="20%">Select code to map to:</td>
                            <td class="Cell" width="80%"><select name="loinc_code">
                                <option value="0">None Selected</option>
                                <%
                                    List<MeasurementMap> loincCodes = mmc.getLoincCodes(searchstring);
                                    for (MeasurementMap loincCode : loincCodes) {
                                        String loincDisplay = loincCode.getLoincCode() + " - " + loincCode.getName();
                                %>
                                <option value="<carlos:encode value='<%= loincCode.getLoincCode() %>' context="htmlAttribute"/>"><carlos:encode value='<%= loincDisplay %>' context="html"/>
                                </option>
                                <% }%>
                            </select></td>
                        </tr>
                        <tr>
                            <td colspan="2" class="Cell" align="center"><input
                                    type="submit" value=" Remap Measurement "> <input
                                    type="button" value=" Add New Loinc Code "
                                    onclick="javascript:popupStart('300','600','<%= request.getContextPath() %>/encounter/oscarMeasurements/ViewNewMeasurementMap','Add New Loinc Code')">
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2" class="Cell" align="center">NOTE: <a
                                    href="javascript:newWindow('http://www.regenstrief.org/medinformatics/loinc/relma','RELMA')">It
                                is suggested that you use the RELMA application to help determine
                                correct loinc codes.</a></td>
                        </tr>
                    </table>
                </center>
            </td>
        </tr>
    </table>
</form>
</body>
</html>
