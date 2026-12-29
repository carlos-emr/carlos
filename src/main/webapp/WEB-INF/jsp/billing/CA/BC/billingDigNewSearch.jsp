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
    <style>
        body { margin: 0; }
        .search-title { font-family: Helvetica, sans-serif; color: #000; }
        .selection-limit { font-family: Arial, Helvetica, sans-serif; color: #f00; }
        td { font: small Arial, Helvetica, sans-serif; }
        td form { margin: 0; }
    </style>
</head>
<body bgcolor="#FFFFFF" text="#000000">
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr>
        <th align="center" nowrap bgcolor="#CCCCFF"><span class="search-title">Diagnostic Code Search ICD9</span>
            <span class="selection-limit">(Maximum 3 selections)</span></th>
    </tr>
</table>
<form id="selection" method="post" action="${context}/billing/CA/BC/BillingDigNewConfirm">
    <input type="hidden" name="formName" value="<carlos:encode value='${billingCodeSearchForm.formName}' context='htmlAttribute'/>">
    <input type="hidden" name="formElement" value="<carlos:encode value='${billingCodeSearchForm.formElement}' context='htmlAttribute'/>">
</form>
<div style="height: 600px; overflow: auto">
    <table width="800" border="1">
        <tr bgcolor="#CCCCFF">
            <td><b>Code</b></td>
            <td><b>Description</b></td>
        </tr>
        <c:forEach items="${diagnoses}" var="diagnosis" varStatus="row">
            <c:set var="code" value="${diagnosis.diagnosticCode}"/>
            <tr bgcolor="${row.index % 2 == 0 ? '#FFFFFF' : '#EEEEFF'}">
                <td><label><input type="checkbox" form="selection" name="selected" value="<carlos:encode value='${code}' context='htmlAttribute'/>"
                        ${code == billingCodeSearchForm.name or code == billingCodeSearchForm.name1 or code == billingCodeSearchForm.name2 ? 'checked' : ''}>
                    <carlos:encode value="${code}"/></label></td>
                <td>
                    <form method="post" action="${context}/billing/CA/BC/BillingDigNewUpdate">
                        <input type="hidden" name="code" value="<carlos:encode value='${code}' context='htmlAttribute'/>">
                        <input type="text" name="description" size="80" aria-label="Description for <carlos:encode value='${code}' context='htmlAttribute'/>"
                               value="<carlos:encode value='${fn:trim(diagnosis.description)}' context='htmlAttribute'/>">
                        <input type="submit" value="update <carlos:encode value='${code}' context='htmlAttribute'/>">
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
</div>
<input type="submit" form="selection" value="Confirm">
<input type="button" value="Cancel" onclick="window.close()">
</body>
</html>
