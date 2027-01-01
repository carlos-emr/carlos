<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

    View template for a registration that DemographicAddRecordController saved. A refused one comes
    back as the Add Patient form (add.jsp).
    Model attribute: result (RegistrationResultViewModel).

    @since 2026-04-04
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
<head>
    <meta charset="UTF-8">
    <%@ include file="record-policy.jspf" %>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:stylesheet href="/web.css"/>
    <carlos:script src="/js/demographic/registration-result.js" defer="defer"/>
</head>
<body data-record-load="start" bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0">
<div class="container">
    <table border="0" cellspacing="0" cellpadding="0" width="100%">
        <tr bgcolor="#486ebd">
            <th align="CENTER"><font face="Helvetica" color="#FFFFFF">
                <fmt:message key="demographic.demographicaddarecord.title"/></font></th>
        </tr>
    </table>

    <%-- Appointment return form (JS-driven redirect back to appointment booking) --%>
    <c:if test="${result.appointmentReturn}">
    <form method="post" name="addappt">
        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
        <carlos:script src="/js/demographic/schedule-appointment.js"
                       data-context-path="${pageContext.request.contextPath}"
                       data-appointment-url="${pageContext.request.contextPath}${result.appointmentUrl}"/>
    </form>
    </c:if>

    <%-- Success message and links --%>
    <h2><fmt:message key="demographic.demographicaddarecord.msgSuccessful"/></h2>

    <p>
        <a href="DemographicEdit?demographic_no=${carlos:forUriComponent(result.demographicNo)}">
            <fmt:message key="demographic.demographicaddarecord.goToRecord"/></a>
    </p>

    <%@ include file="/WEB-INF/jsp/demographic/footer.jsp" %>
</div>
</body>
</html>
