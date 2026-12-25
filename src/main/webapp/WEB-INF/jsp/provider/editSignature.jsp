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
    Purpose: View and edit the authenticated provider's text signature.
    Features: Escapes stored text, supports an existing NULL signature, and submits
    explicit saves through the POST-only EnterSignature action.
    Parameters: The session user identifies the provider; signature is the form
    value. The request attribute refusedSignature holds a signature that the save
    refused as too long; the form then shows it with the reason. CSRFGuard supplies
    the token for the protected POST request.
    @since 2026-09-17
--%>

<!-- add by caisi -->

<!-- add by caisi end<style>* {border:1px solid black;}</style> -->
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>


<%@ page import="io.github.carlos_emr.carlos.providers.data.*" %>

<%@ page import="io.github.carlos_emr.carlos.providers.data.ProSignatureData" %>
<%@ page import="io.github.carlos_emr.carlos.providers.pageUtil.ProEditSignature2Action" %>

<%
    if (session.getAttribute("user") == null)
        response.sendRedirect(request.getContextPath() + "/logout.htm");
    String curUser_no, userfirstname, userlastname;
    curUser_no = (String) session.getAttribute("user");

    ProSignatureData sig = new ProSignatureData();
    String refusedSignature = (String) request.getAttribute(ProEditSignature2Action.REFUSED_SIGNATURE);
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>

        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
        <link rel="stylesheet" type="text/css"
              href="<%= request.getContextPath() %>/encounter/encounterStyles.css">

        <title><fmt:message key="provider.editSignature.title"/></title>

    </head>

    <body class="BodyStyle" vlink="#0000FF">
    <!-- add by caisi -->

    <!-- add by caisi end-->
    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn"><fmt:message key="provider.editSignature.msgPrefs"/></td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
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
            <td class="MainTableRightColumn"><form action="${pageContext.request.contextPath}/EnterSignature" method="post">
                <% if (refusedSignature != null) { %>
                <p role="alert"><fmt:message key="provider.editSignature.msgTooLong"/></p>
                <% } %>
                <%-- No maxlength: a browser clips a pasted text to it without a word. --%>
                <%
                    if (sig.hasSignature(curUser_no)) {
                %>
                <label for="signature"><fmt:message key="provider.editSignature.msgEdit"/></label>
                <br>
                <input type="text" name="signature" id="signature" size="40" value="<carlos:encode value='<%= refusedSignature != null ? refusedSignature : sig.getSignature(curUser_no) %>' context="htmlAttribute"/>" />
                <br>

                <!-- add by caisi -->

                <!-- add by caisi end-->

                <input type="submit"
                       value="<fmt:message key="provider.editSignature.btnUpdate"/>"/>
                <% } else {%>
                <label for="signature"><fmt:message key="provider.editSignature.msgNew"/></label>
                <br>
                <input type="text" name="signature" id="signature" size="40" value="<carlos:encode value='<%= refusedSignature %>' context="htmlAttribute"/>" /> <%-- NOSONAR Web:S7930 - the page writes either this box or the one above --%>
                <br>
                <!-- add by caisi -->

                <!-- add by caisi end-->
                <input type="submit"
                       value="<fmt:message key="provider.editSignature.btnSubmit"/>"/>
                <%}%>
            </form></td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn"></td>
            <td class="MainTableBottomRowRightColumn"></td>
        </tr>
    </table>
    </body>
</html>
