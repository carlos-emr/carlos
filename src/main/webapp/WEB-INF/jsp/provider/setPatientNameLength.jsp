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

<%@page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ include file="/WEB-INF/jsp/casemgmt/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>
<%@page import="java.util.*" %>
<%@ page import="java.util.ResourceBundle, io.github.carlos_emr.carlos.utility.LocaleUtils"%>
<%@ taglib uri="carlos" prefix="carlos" %>
<%
    if (session.getAttribute("user") == null)
        response.sendRedirect(request.getContextPath() + "/logout.htm");

    ResourceBundle bundle = LocaleUtils.getBundle(request.getLocale());

    String providertitle = (String) request.getAttribute("providertitle");
    String providermsgPrefs = (String) request.getAttribute("providermsgPrefs");
    String providermsgProvider = (String) request.getAttribute("providermsgProvider");
    String providermsgEdit = (String) request.getAttribute("providermsgEdit");
    String providermsgSuccess = (String) request.getAttribute("providermsgSuccess");
%>

<!DOCTYPE html>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
        <meta http-equiv="Content-Type" content="text/html; charset=UTF-8">
        <title><%=bundle.getString(providertitle)%></title>
        <script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/provider_form_validations.js"></script>
        <script src="${carlos:forHtmlAttribute(ctx)}/js/global.js"></script>
        <link href="${carlos:forHtmlAttribute(ctx)}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet"> <!-- Bootstrap -->

    </head>

    <body class="BodyStyle">

    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn">
                <h4><%=bundle.getString(providermsgPrefs)%></h4>
            </td>
            <td class="MainTableTopRowRightColumn">
                <h4>&nbsp;&nbsp;<%=bundle.getString(providermsgProvider)%></h4>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn">&nbsp;</td>
            <td class="MainTableRightColumn">
                <%if (request.getAttribute("status") == null) {%>
                <%=bundle.getString(providermsgEdit)%>

                <form id="providerForm" action="${pageContext.request.contextPath}/setProviderStaleDate" method="post">
                    <input type="hidden" name="method" value="${carlos:forHtmlAttribute(method)}">
                    <p id="errorMessage" class="alert alert-danger" style="display: none; color: red;">
                        <fmt:message key="provider.patientNameLength.msgInvalidInput"/>
                    </p>
                    <fmt:message key="provider.patientNameLength.msgProvider"/>
                    <input type="text" id="numericFormField" name="patientNameLength.value" value="${carlos:forHtmlAttribute(length.value)}" />
                    <br/>
                    <input type="submit" name="submit" value="<fmt:message key='provider.patientNameLength.btnSubmit'/>" class="btn btn-primary" />
                </form>

                <%} else {%>
                <div class="alert alert-success" style="width:100%"><%=bundle.getString(providermsgSuccess)%></div>
                <br>
                <%}%>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn"></td>
            <td class="MainTableBottomRowRightColumn"></td>
        </tr>
    </table>
    </body>
</html>
