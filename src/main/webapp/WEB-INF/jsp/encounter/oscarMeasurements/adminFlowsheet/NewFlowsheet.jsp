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
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
    NewFlowsheet.jsp — administration form for creating a clinic flowsheet.
    Rendered by FlowsheetWindowController#newFlowsheet and FlowsheetCreateController using CarlosNewFlowsheetViewModel.
    @since 2027-01-02
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title>Create New Flowsheet</title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/flowsheet/carlosNewFlowsheet.js" defer="defer"/>
</head>
<body data-start="newFlowsheet.init"
      data-settings="${carlos:forJsonAttribute(page.settings)}">
    <div class="navbar" id="demoHeader">
        <div class="container-fluid">
            <span class="navbar-brand">New Flowsheet</span>
        </div>
    </div>
    <c:choose>
        <c:when test="${not empty page.createdFlowsheetName}">
            <p class="alert alert-success" role="status">Created flowsheet <carlos:encode value="${page.createdFlowsheetName}"/>.</p>
        </c:when>
        <c:otherwise>
            <c:if test="${not empty page.errorMessage}">
                <p class="alert alert-danger" role="alert"><carlos:encode value="${page.errorMessage}"/></p>
            </c:if>
            <form action="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.formAction)}"
                  method="post" data-on-submit="newFlowsheet.check">
                <input type="hidden"
                       name="${carlos:forHtmlAttribute(page.formSubmissionParameter)}"
                       value="${carlos:forHtmlAttribute(page.formSubmissionToken)}"/>
                <table border="0">
                    <tr>
                        <td><label for="displayName">Name: </label></td>
                        <td><input type="text" name="displayName" id="displayName"/></td>
                    </tr>
                    <tr>
                        <td><label for="dxcodeTriggers">Trigger: </label></td>
                        <td><input type="text" name="dxcodeTriggers" id="dxcodeTriggers"/> (eg icd9:250)</td>
                    </tr>
                    <tr>
                        <td><label for="warningColour">Warning Colour: </label></td>
                        <td><input type="text" name="warningColour" id="warningColour"/> (eg red or #E00000)</td>
                    </tr>
                    <tr>
                        <td><label for="recommendationColour">Recommendation Colour: </label></td>
                        <td><input type="text" name="recommendationColour" id="recommendationColour"/> (eg yellow)</td>
                    </tr>
                </table>
                <input type="submit" name="Submit" value="Create"/>
            </form>
        </c:otherwise>
    </c:choose>
</body>
</html>
