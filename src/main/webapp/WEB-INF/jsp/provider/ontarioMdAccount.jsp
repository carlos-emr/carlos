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

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN"
"http://www.w3.org/TR/html4/loose.dtd">
<html>
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js"></script>
        <title><fmt:message key="provider.setOntarioMD.title"/></title>
        <link rel="stylesheet" type="text/css"
              href="${pageContext.request.contextPath}/encounter/encounterStyles.css">
    </head>

    <body class="BodyStyle" vlink="#0000FF">

    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn"><fmt:message key="provider.setOntarioMD.msgPrefs"/></td>
            <td style="color: white" class="MainTableTopRowRightColumn"><fmt:message key="provider.setOntarioMD.msgProvider"/></td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn">&nbsp;</td>
            <td class="MainTableRightColumn">
                <c:choose>
                    <c:when test="${saved}">
                        <fmt:message key="provider.setOntarioMD.msgSuccess"/>
                    </c:when>
                    <c:otherwise>
                        <form action="${pageContext.request.contextPath}/saveOntarioMDId" method="post">
                            <label for="dateProperty.value"><fmt:message key="provider.setOntarioMD.msgEdit"/></label><br/>
                            <input type="text" id="dateProperty.value" name="dateProperty.value"
                                   value="${carlos:forHtmlAttribute(userName)}"/>
                            <%-- An empty box keeps the stored password. Without new-password the browser fills in the one
                                 for CARLOS. --%>
                            <input type="password" id="dateProperty2.value" name="dateProperty2.value"
                                   autocomplete="new-password" aria-label="<fmt:message key="Logon.passWord"/>"/>
                            <input type="submit" value="<fmt:message key="provider.setOntarioMD.btnSubmit"/>"/>
                        </form>
                    </c:otherwise>
                </c:choose>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn"></td>
            <td class="MainTableBottomRowRightColumn"></td>
        </tr>
    </table>
    </body>
</html>
