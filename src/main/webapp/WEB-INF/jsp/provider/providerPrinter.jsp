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

<%--
    The printers on which the documents of the provider come out, by the names that the computer gives them.

    @since 2026-09-17
--%>

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<html>
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/encounter/encounterStyles.css">

        <title><fmt:message key="provider.setDefaultPrinter.title"/></title>

        <style>
            .alert-box {
                color: #555;
                border-radius: 10px;
                font-family: Tahoma, Geneva, Arial, sans-serif;
                font-size: 11px;
                padding: 10px 10px 10px 36px;
                margin: 10px;
            }

            .alert-box span {
                font-weight: bold;
                text-transform: uppercase;
            }

            .warning {
                background: #fff8c4;
                border: 1px solid #f2c779;
            }

        </style>
    </head>

    <body class="BodyStyle" vlink="#0000FF">
    <table class="MainTable" id="scrollNumber1" name="encounterTable">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn"><fmt:message key="provider.setDefaultPrinter.msgPrefs"/></td>
            <td style="color: white" class="MainTableTopRowRightColumn"><fmt:message key="provider.setDefaultPrinter.msgdefaulPrinter"/></td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn">&nbsp;</td>
            <td class="MainTableRightColumn">
                <c:choose>
                    <c:when test="${saved}">
                        <fmt:message key="provider.setDefaultPrinter.msgSuccess"/>
                    </c:when>
                    <c:otherwise>
                        <c:if test="${not labelPrintingEnabled}">
                            <div class="alert-box warning"><span><fmt:message key="global.warning"/> </span><fmt:message key="provider.setDefaultPrinter.warningText"/></div>
                        </c:if>
                        <form action="${pageContext.request.contextPath}/EditPrinter" method="post">
                            <fieldset<c:if test="${not labelPrintingEnabled}"> disabled</c:if>>
                            <fmt:message key="provider.setDefaultPrinter.setDefaultPrinterFor"/>:<br>
                            <table>
                                <tr>
                                    <td><label for="defaultPrinterName0"><fmt:message key="provider.setDefaultPrinter.appointmentReceipt"/></label></td>
                                    <td><input type="text" id="defaultPrinterName0" name="defaultPrinterNameAppointmentReceipt"
                                               value="${carlos:forHtmlAttribute(printers.defaultPrinterNameAppointmentReceipt)}" size="40">
                                        <label><input type="checkbox" name="silentPrintAppointmentReceipt" value="true"<c:if test="${printers.silentPrintAppointmentReceipt}"> checked</c:if>><fmt:message key="provider.setDefaultPrinter.silentPrint"/></label>
                                    </td>
                                </tr>
                                <tr>
                                    <td><label for="defaultPrinterName1"><fmt:message key="provider.setDefaultPrinter.PDFEnvelope"/></label></td>
                                    <td><input type="text" id="defaultPrinterName1" name="defaultPrinterNamePDFEnvelope"
                                               value="${carlos:forHtmlAttribute(printers.defaultPrinterNamePDFEnvelope)}" size="40">
                                        <label><input type="checkbox" name="silentPrintPDFEnvelope" value="true"<c:if test="${printers.silentPrintPDFEnvelope}"> checked</c:if>><fmt:message key="provider.setDefaultPrinter.silentPrint"/></label>
                                    </td>
                                </tr>
                                <tr>
                                    <td><label for="defaultPrinterName2"><fmt:message key="provider.setDefaultPrinter.PDFLabel"/></label></td>
                                    <td><input type="text" id="defaultPrinterName2" name="defaultPrinterNamePDFLabel"
                                               value="${carlos:forHtmlAttribute(printers.defaultPrinterNamePDFLabel)}" size="40">
                                        <label><input type="checkbox" name="silentPrintPDFLabel" value="true"<c:if test="${printers.silentPrintPDFLabel}"> checked</c:if>><fmt:message key="provider.setDefaultPrinter.silentPrint"/></label>
                                    </td>
                                </tr>
                                <tr>
                                    <td><label for="defaultPrinterName3"><fmt:message key="provider.setDefaultPrinter.PDFAddressLabel"/></label></td>
                                    <td><input type="text" id="defaultPrinterName3" name="defaultPrinterNamePDFAddressLabel"
                                               value="${carlos:forHtmlAttribute(printers.defaultPrinterNamePDFAddressLabel)}" size="40">
                                        <label><input type="checkbox" name="silentPrintPDFAddressLabel" value="true"<c:if test="${printers.silentPrintPDFAddressLabel}"> checked</c:if>><fmt:message key="provider.setDefaultPrinter.silentPrint"/></label>
                                    </td>
                                </tr>
                                <tr>
                                    <td><label for="defaultPrinterName4"><fmt:message key="provider.setDefaultPrinter.PDFChartLabel"/></label></td>
                                    <td><input type="text" id="defaultPrinterName4" name="defaultPrinterNamePDFChartLabel"
                                               value="${carlos:forHtmlAttribute(printers.defaultPrinterNamePDFChartLabel)}" size="40">
                                        <label><input type="checkbox" name="silentPrintPDFChartLabel" value="true"<c:if test="${printers.silentPrintPDFChartLabel}"> checked</c:if>><fmt:message key="provider.setDefaultPrinter.silentPrint"/></label>
                                    </td>
                                </tr>
                                <tr>
                                    <td><label for="defaultPrinterName5"><fmt:message key="provider.setDefaultPrinter.ClientLabLabel"/></label></td>
                                    <td><input type="text" id="defaultPrinterName5" name="defaultPrinterNameClientLabLabel"
                                               value="${carlos:forHtmlAttribute(printers.defaultPrinterNameClientLabLabel)}" size="40">
                                        <label><input type="checkbox" name="silentPrintClientLabLabel" value="true"<c:if test="${printers.silentPrintClientLabLabel}"> checked</c:if>><fmt:message key="provider.setDefaultPrinter.silentPrint"/></label>
                                    </td>
                                </tr>
                                <tr>
                                    <td colspan="2"><p><fmt:message key="provider.setDefaultPrinter.manualEntryHelp"/></p></td>
                                </tr>
                                <tr>
                                    <td colspan="2">
                                        <c:if test="${labelPrintingEnabled}">
                                            <input type="submit" value="<fmt:message key="provider.setDefaultPrinter.btnSave"/>"/>
                                            <br><br>
                                        </c:if>
                                        <fmt:message key="provider.setDefaultPrinter.requirement"/> <br>
                                        <fmt:message key="provider.setDefaultPrinter.requirementSilentPrint"/>
                                    </td>
                                </tr>
                            </table>
                            </fieldset>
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
