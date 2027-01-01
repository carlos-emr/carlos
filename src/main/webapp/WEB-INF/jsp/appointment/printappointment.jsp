<%--

    Copyright (c) 2012- Centre de Medecine Integree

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

    This software was written for
    Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
    as part of the OSCAR McMaster EMR System


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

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
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="report.appointmentReceipt.title"/></title>
    </head>
    <body>
    <c:if test="${not empty page.defaultPrinterName}">
        <c:choose>
            <c:when test="${page.silentPrint}">
                <fmt:message key="report.appointmentReceipt.SilentlyPrintToDefaultPrinter"/>
            </c:when>
            <c:otherwise>
                <fmt:message key="report.appointmentReceipt.DefaultPrinter"/>
            </c:otherwise>
        </c:choose>
        <carlos:encode value="${page.defaultPrinterName}"/>
    </c:if>
    <br>
    <p><a id="appointmentReceiptPdf"
          href="printAppointmentReceiptAction?appointment_no=${carlos:forUriComponent(page.appointmentNo)}"><fmt:message key="report.appointmentReceipt.title"/> (PDF)</a></p>
    <%-- The packaged CSP intentionally blocks object/embed. A same-origin frame
         allows the browser's PDF viewer without weakening that policy. --%>
    <iframe id="apptpdf" title="<fmt:message key="report.appointmentReceipt.title"/>"
            src="printAppointmentReceiptAction?appointment_no=${carlos:forUriComponent(page.appointmentNo)}"
            style="width: 100%; height: 80vh; min-height: 240px; border: 0;"></iframe>
    </body>
</html>
