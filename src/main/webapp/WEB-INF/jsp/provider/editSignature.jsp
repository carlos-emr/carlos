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
    Purpose: View and edit the text signature of the signed-in provider.
    Features: Escapes the text; stores it only through a POST to /EnterSignature.
    Parameters: None. ProviderSignatureController hands over stored (whether there is a signature
    already, also an empty one), signature (the text in the box) and tooLong (the typed text was
    refused and stands in the box again). CSRFGuard supplies the token for the protected POST request.
    @since 2026-09-17
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/encounter/encounterStyles.css" type="text/css"/>
        <title><fmt:message key="provider.editSignature.title"/></title>
    </head>

    <body class="BodyStyle">
    <table class="MainTable" id="scrollNumber1" role="presentation">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn"><fmt:message key="provider.editSignature.msgPrefs"/></td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar" role="presentation">
                    <tr>
                        <td><fmt:message key="provider.editSignature.msgProviderSignature"/></td>
                        <td>&nbsp;</td>
                        <td style="text-align: right"><%@ include file="/WEB-INF/jsp/includes/about-license-links.jspf" %></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn">&nbsp;</td>
            <td class="MainTableRightColumn"><form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/EnterSignature" method="post">
                <c:if test="${tooLong}">
                <p role="alert"><fmt:message key="provider.editSignature.msgTooLong"/></p>
                </c:if>
                <%-- No maxlength: a browser clips a pasted text to it without a word. --%>
                <label for="signature"><fmt:message key="${stored ? 'provider.editSignature.msgEdit' : 'provider.editSignature.msgNew'}"/></label>
                <br>
                <input type="text" name="signature" id="signature" size="40" value="<carlos:encode value="${signature}" context="htmlAttribute"/>">
                <br>
                <input type="submit" value="<fmt:message key="${stored ? 'provider.editSignature.btnUpdate' : 'provider.editSignature.btnSubmit'}"/>">
            </form></td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn"></td>
            <td class="MainTableBottomRowRightColumn"></td>
        </tr>
    </table>
    </body>
</html>
