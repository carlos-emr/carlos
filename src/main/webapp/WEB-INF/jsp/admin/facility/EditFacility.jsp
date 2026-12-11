<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

<%@ include file="/taglibs.jsp" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%-- Messages written into JavaScript strings. Each is captured here (var= writes nothing) and
     encoded where it is used: a translation may contain a quote (French "Nom de l'installation"),
     which ended the string, so the validation script failed to parse in that language. --%>
<fmt:message key="admin.facility.edit.validation.name" var="facilityNameLabel"/>
<fmt:message key="admin.facility.edit.validation.description" var="facilityDescriptionLabel"/>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>


<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>

<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="r" reverse="<%=true%>">
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin");%>
    <%authed = false; %>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.facility.edit.title"/></title>
        <link rel="stylesheet" type="text/css" href='${pageContext.request.contextPath}/css/tigris.css'/>
        <link rel="stylesheet" type="text/css" href='${pageContext.request.contextPath}/css/displaytag.css'/>

        <script type="text/javascript"
                src="<%=request.getContextPath()%>/js/validation.js">
        </script>
        <script type="text/javascript">
            function validateForm() {
                if (bCancel) return bCancel;

                var isOk = false;
                isOk = validateRequiredField('facilityName', '${carlos:forJavaScript(facilityNameLabel)}', 32);
                if (isOk) isOk = validateRequiredField('facilityDesc', '${carlos:forJavaScript(facilityDescriptionLabel)}', 70);
                return isOk;
            }
        </script>
        <!-- don't close in 1 statement, will break IE7 -->

    </head>
    <body>
    <h1><fmt:message key="admin.facility.edit.heading"/></h1>
    <form action="${pageContext.request.contextPath}/FacilityManager" method="post"
               onsubmit="return validateForm();">
        <input type="hidden" name="method" value="save"/>
        <input type="hidden" name="facility.id" value="${carlos:forHtmlAttribute(requestScope.id)}"/>
        <input type="hidden" name="facility.orgId" id="orgId" value="${carlos:forHtmlAttribute(facility.orgId)}"/>
        <input type="hidden" name="facility.sectorId" id="sectorId" value="${carlos:forHtmlAttribute(facility.sectorId)}"/>
        <table width="100%" border="1" cellspacing="2" cellpadding="3">
            <tr class="b">
                <td><fmt:message key="admin.facility.edit.label.id"/>:</td>
                <td>${carlos:forHtml(requestScope.id)}</td>
            </tr>
            <tr class="b">
                <td><label for="facilityName"><fmt:message key="admin.facility.edit.label.name"/>: *</label></td>
                <td><input type="text" name="facility.name" size="32" maxlength="32" id="facilityName" value="${carlos:forHtmlAttribute(facility.name)}"/></td>
            </tr>
            <tr class="b">
                <td><label for="facilityDesc"><fmt:message key="admin.facility.edit.label.description"/>: *</label></td>
                <td><input type="text" name="facility.description" size="60" maxlength="70" id="facilityDesc" value="${carlos:forHtmlAttribute(facility.description)}"/></td>
            </tr>
            <tr class="b">
                <td width="20%"><label for="facilityEnableDigitalSignatures"><fmt:message key="admin.facility.edit.label.digitalSignatures"/>:</label></td>
                <td><input type="checkbox" name="facility.enableDigitalSignatures" id="facilityEnableDigitalSignatures" <c:if test="${facility.enableDigitalSignatures}">checked</c:if>/></td>
            </tr>

            <tr class="b">
                <td><label for="facilityRxInteractionWarningLevel"><fmt:message key="admin.facility.edit.label.rxWarningLevel"/>:</label></td>
                <td>
                    <select name="facility.rxInteractionWarningLevel" id="facilityRxInteractionWarningLevel">
                        <option value="0" <c:if test="${facility.rxInteractionWarningLevel == '0'}">selected</c:if>><fmt:message key="admin.facility.edit.option.notSpecified"/></option>
                        <option value="1" <c:if test="${facility.rxInteractionWarningLevel == '1'}">selected</c:if>><fmt:message key="admin.facility.edit.option.low"/></option>
                        <option value="2" <c:if test="${facility.rxInteractionWarningLevel == '2'}">selected</c:if>><fmt:message key="admin.facility.edit.option.medium"/></option>
                        <option value="3" <c:if test="${facility.rxInteractionWarningLevel == '3'}">selected</c:if>><fmt:message key="admin.facility.edit.option.high"/></option>
                        <option value="4" <c:if test="${facility.rxInteractionWarningLevel == '4'}">selected</c:if>><fmt:message key="admin.facility.edit.option.none"/></option>
                    </select>
                </td>
            </tr>
            <tr>
                <td colspan="2"><fmt:message key="admin.facility.edit.msgMandatory"/></td>
            <tr>
                <td colspan="2">
                    <input type="submit" name="submit" value="<fmt:message key='global.btnSave'/>" onclick="bCancel=false;" />
                    <button type="button" onclick="window.history.back();"><fmt:message key="global.btnCancel"/></button></td>
            </tr>
        </table>
    </form>
    </body>
</html>
