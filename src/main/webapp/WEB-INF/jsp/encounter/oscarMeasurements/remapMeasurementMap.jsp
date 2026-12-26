<%--

    SPDX-License-Identifier: GPL-3.0-or-later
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

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>


<%@ page
        import="java.util.List, io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementMapConfig" %>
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
      href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/oscarMDS/encounterStyles.css">

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/global.js" integrity="sha384-fN13EUrYXZkbgbPSDU5hWZG8zBI2EHSoHj5OJGWyMTO+MqbTug8sZw1T1UfHsWAq"></script>
    <title>Measurement Mapping Configuration</title>

    <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/measurementMapPopup.js" integrity="sha384-l+9vAF+/9ZyvraebrCzNEZXL15pU6HG8i7C6l/kEaTRQoQGmzPxkat9WMmMAzAJl"></script>
    <link rel="stylesheet" type="text/css" media="all" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/extractedFromPages.css"/>
</head>

<body>
<form id="measurementMapForm" data-outcome="${carlos:forHtmlAttribute(param.outcome)}"
      method="post" name="CONFIG" action="RemapMeasurementMap">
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
                                                id="closeMapping"></td>
                        <td align="right"><a
                                href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                                href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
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
                                       value="<carlos:encode value='<%= searchstring %>' context="htmlAttribute"/>"/> <input type="submit" value="Search" id="searchCodes"/></td>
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
                                    type="button" value=" Add New Loinc Code " id="addCode">
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2" class="Cell" align="center">NOTE: <a
                                    href="https://loinc.org" target="RELMA" rel="noopener">It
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
