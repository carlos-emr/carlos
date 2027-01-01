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

<%-- Successful encounter-form Save and Exit: refresh only the owning patient's chart
     or Forms list, preserving an unsaved encounter draft, then close the popup. --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>

        <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/form/form-completion.js?v=3" integrity="sha384-vU0vntY7QfcnOlPBu5SXKj/K3ERd1w+gde/tcIlsWRuB1IJmFPKYNXUkgLKaRDrg"></script>
        <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/completeEncounterPopup.js?v=2" integrity="sha384-wPcXAl44u57aWw22419aWKvP3RPqYAf2ifTW+vx//A1nCEsyUfMty2D0lAsi00oz"></script>
    </head>
    <body>
    <fmt:message key="encounter.close.msgClick1"/>
    <button type="button" id="closeEncounterPopup"
            data-demographic-no="${carlos:forHtmlAttribute(not empty param.demographic_no ? param.demographic_no : param.demographicNo)}"><fmt:message key="encounter.close.btnHere"/></button>
    </body>
</html>
