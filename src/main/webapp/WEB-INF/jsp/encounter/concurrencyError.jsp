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
<%--
    Legacy encounter concurrency recovery page. Displays the encounter text the refused save
    submitted (the unsavedEncounter request attribute set by EctSaveEncounterController) as encoded,
    soft-wrapped text for the authorized user to recover without adding line breaks. It used to
    show the login-wide EctSessionBean's text, which follows whichever chart was entered last in
    any window (issue #4673). No request parameters; requires the authenticated session and
    _eChart read permission.
    @since 2026-09-27 (soft-wrap and save-order documentation)
--%>

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>

<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <meta charset="UTF-8">
        <carlos:script src="/js/global.js" defer="defer"/>
        <title><fmt:message key="encounter.concurrencyError.title"/></title>
    </head>
    <body>
    <h1><fmt:message key="encounter.concurrencyError.errorMsg"/></h1>
    <fmt:message key="encounter.noteBrowser.encounterNote" var="noteLabel"/>
    <textarea name="encounterTextarea" aria-label="${carlos:forHtmlAttribute(noteLabel)}" wrap="soft" cols="99" rows="20"><carlos:encode value="${unsavedEncounter}" context="htmlContent"/></textarea>
    </body>
</html>
