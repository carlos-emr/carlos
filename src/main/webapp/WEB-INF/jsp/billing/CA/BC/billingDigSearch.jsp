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
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="context" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<html>
<head>
    <link rel="icon" href="${context}/images/favicon.ico"/>
    <title>Diagnostic Code Search</title>
    <script>
        function takeDiagnosis(diagnosis) {
            window.opener.document.forms["serviceform"].elements["xml_diagnostic_detail"].value = diagnosis;
            window.close();
        }
    </script>
    <style>
        body { margin: 0; }
        .search-title { font-family: Helvetica, sans-serif; color: #000; }
        .selection-limit { font-family: Arial, Helvetica, sans-serif; color: #f00; }
        td, p { font: small Arial, Helvetica, sans-serif; }
        td form { margin: 0; }
        .diagnostic-code-button { background: none; border: 0; padding: 0; font: inherit; color: #0000ee; text-decoration: underline; cursor: pointer; }
    </style>
</head>
<body bgcolor="#FFFFFF" text="#000000">
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr>
        <th align="center" nowrap bgcolor="#CCCCFF"><span class="search-title">Diagnostic Code Search</span>
            <span class="selection-limit">(Maximum 3 selections)</span></th>
    </tr>
</table>
<form name="codesearch" method="get" action="${context}/billing/CA/BC/ViewBillingDigSearch">
    <p><b>Refine Search</b><br>
        <label>Code Range: <select name="coderange">
            <option value="0" selected>000-099</option>
            <option value="1">100-199</option>
            <option value="2">200-299</option>
            <option value="3">300-399</option>
            <option value="4">400-499</option>
            <option value="5">500-599</option>
            <option value="6">600-699</option>
            <option value="7">700-799</option>
            <option value="8">800-899</option>
            <option value="9">900-999</option>
        </select></label> OR<br>
        <label>Description: <input type="text" name="codedesc" size="30"></label>
        <input type="submit" value="Search"></p>
</form>
<table width="600" border="1">
    <tr bgcolor="#CCCCFF">
        <td width="12%"><b>Code</b></td>
        <td width="88%"><b>Description</b></td>
    </tr>
    <c:forEach items="${diagnoses}" var="diagnosis" varStatus="row">
        <c:set var="code" value="${diagnosis.diagnosticCode}"/>
        <c:set var="description" value="${fn:trim(diagnosis.description)}"/>
        <tr bgcolor="${row.index % 2 == 0 ? '#FFFFFF' : '#EEEEFF'}">
            <td><button type="button" class="diagnostic-code-button" value="<carlos:encode value='${code}|${description}' context='htmlAttribute'/>"
                        onclick="takeDiagnosis(this.value)"><carlos:encode value="${code}"/></button></td>
            <td>
                <form method="post" action="${context}/billing/CA/BC/ViewBillingDigUpdate">
                    <input type="hidden" name="code" value="<carlos:encode value='${code}' context='htmlAttribute'/>">
                    <input type="text" name="description" size="60" aria-label="Description for <carlos:encode value='${code}' context='htmlAttribute'/>"
                           value="<carlos:encode value='${description}' context='htmlAttribute'/>">
                    <input type="submit" value="Update <carlos:encode value='${code}' context='htmlAttribute'/>">
                </form>
            </td>
        </tr>
    </c:forEach>
    <c:if test="${empty diagnoses}">
        <tr>
            <td colspan="2">No match found.</td>
        </tr>
    </c:if>
</table>
</body>
</html>
