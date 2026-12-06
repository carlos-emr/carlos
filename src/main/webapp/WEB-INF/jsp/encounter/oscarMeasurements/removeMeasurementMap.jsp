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

        // Search only reads: it reloads this page by GET, carrying just the search fields, so the
        // action renders it instead of writing (a write needs the form's POST). Re-submitting the
        // mapping form used to POST to a GET-only view gate (HTTP 405), and the form's CSRF token
        // must not end up in a URL (issue #3335).
        function reloadPage() {
            window.location.href = '<%= request.getContextPath() %>/encounter/oscarMeasurements/RemoveMeasurementMap'
                + '?searchstring=' + encodeURIComponent(document.CONFIG.elements['searchstring'].value);
            return false;
        }

        function deleteMapping(id) {
            var answer = confirm("Are you sure you want to delete the mapping?")
            if (answer) {
                document.CONFIG.id.value = id;
                return true;
            } else {
                return false;
            }

        }

        function remap(id, identifier, name, type) {
            popupStart(300, 1000, '<%= request.getContextPath() %>/encounter/oscarMeasurements/ViewRemapMeasurementMap?id=' + encodeURIComponent(id) + '&identifier=' + encodeURIComponent(identifier) + '&name=' + encodeURIComponent(name) + '&type=' + encodeURIComponent(type), 'Remap Measurement')
        }

        <%String outcome = request.getParameter("outcome");
        if (outcome != null){
            if (outcome.equals("success")){
                %>
        alert("Successfully deleted the mapping");
        <%
    }else{
        %>
        alert("Failed to delete the mapping");
        <%
    }
}%>

    </script>
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
</head>

<body>
<form method="post" name="CONFIG" action="RemoveMeasurementMap">
    <input type="hidden" name="id" value=""> <input type="hidden"
                                                    name="identifier" value=""> <input type="hidden" name="name"
                                                                                       value=""> <input type="hidden"
                                                                                                        name="type"
                                                                                                        value=""> <input
        type="hidden" name="provider_no"
        value="<%= session.getAttribute("user") %>">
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
                    <table width="100%">
                        <tr>
                            <td colspan="6" valign="bottom" class="Header">Measurement
                                Mapping Table
                            </td>
                        </tr>
                        <tr>
                            <td class="Cell" colspan="6">
                                <%
                                    String searchstring = request.getParameter("searchstring");
                                    if (searchstring == null)
                                        searchstring = "";
                                %> Search
                                table for name: <input type="text" size="30" name="searchstring"
                                                       value="<carlos:encode value='<%= searchstring %>' context="htmlAttribute"/>"/> <input type="submit" value="Search"
                                                                                            onclick="return reloadPage()"/>
                            </td>
                        <tr>
                        <tr>
                            <td><br/>
                            </td>
                        </tr>
                        <tr>
                            <th width="5%"></th>
                            <th width="5%"></th>
                            <th class="HeaderCell" width="15%">Identifier</th>
                            <th class="HeaderCell" width="15%">Loinc Code</th>
                            <th class="HeaderCell" width="45%">Name</th>
                            <th class="HeaderCell" width="15%">Lab Type</th>
                        </tr>
                        <%
                            MeasurementMapConfig mmc = new MeasurementMapConfig();
                            List<MeasurementMap> mappings = mmc.getMeasurementMap(searchstring);
                            for (MeasurementMap mapping : mappings) {
                        %>
                        <tr>
                            <td class="ButtonCell"><input type="submit" value="DELETE"
                                                          onclick="return deleteMapping(<%= mapping.getId() %>)"></td>
                            <td class="ButtonCell"><input type="button" value="REMAP"
                                                          onclick="remap('<carlos:encode value='<%= String.valueOf(mapping.getId()) %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= mapping.getIdentCode() %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= mapping.getName() %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= mapping.getLabType() %>' context="javaScriptAttribute"/>')">
                            </td>
                            <td class="TableCell"><carlos:encode value='<%= mapping.getIdentCode() %>' context="html"/>
                            </td>
                            <td class="TableCell"><carlos:encode value='<%= mapping.getLoincCode() %>' context="html"/>
                            </td>
                            <td class="TableCell"><carlos:encode value='<%= mapping.getName() %>' context="html"/>
                            </td>
                            <td class="TableCell"><carlos:encode value='<%= mapping.getLabType() %>' context="html"/>
                            </td>
                        </tr>
                        <%}%>

                    </table>
                </center>
            </td>
        </tr>
    </table>
</form>
</body>
</html>
