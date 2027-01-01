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
    View for ViewAppointmentWriteController#addWithCard.
    Renders the printable appointment card after saving or updating an appointment.

    Model:
        page (AppointmentAddCardViewModel) - saved flag, patient name, and upcoming card rows

    @since 2027-01-01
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
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <style type="text/css" media="print">
            .DoNotPrint {
                display: none;
            }
        </style>
    </head>
    <body>
    <center>
        <div class="DoNotPrint">
            <table border="0" cellspacing="0" cellpadding="0" width="90%">
                <tr bgcolor="#486ebd">
                    <th align="CENTER"><font face="Helvetica" color="#FFFFFF">
                        <fmt:message key="appointment.addappointment.msgMainLabel"/></font></th>
                </tr>
            </table>
        </div>
        <form>
            <c:choose>
                <c:when test="${page.saved}">
                    <div class="DoNotPrint">
                        <p>
                        <h3><fmt:message key="appointment.addappointment.msgAddSuccess"/></h3>
                    </div>
                    <table border="1" bgcolor="white">
                        <tr>
                            <td>
                                <table style="font-size: 8pt;" align="left" valign="top">
                                    <tr style="font-family: arial, sans-serif; font-size: 6pt;">
                                        <th colspan="3"><carlos:encode value="${page.patientName}"/></th>
                                    </tr>
                                    <tr style="font-family: arial, sans-serif; font-size: 8pt;">
                                        <th style="padding-right: 10px"><fmt:message key="Appointment.formDate"/></th>
                                        <th width="60" style="padding-right: 10px"><fmt:message key="Appointment.formStartTime"/></th>
                                        <th width="120" style="padding-right: 10px"><fmt:message key="appointment.addappointment.msgProvider"/></th>
                                    </tr>
                                    <c:forEach var="row" items="${page.rows}">
                                        <tr bgcolor="#eeeeff">
                                            <td style="padding-right: 10px"><carlos:encode value="${row.date}"/></td>
                                            <td style="padding-right: 10px"><carlos:encode value="${row.time}"/></td>
                                            <td style="padding-right: 10px">
                                                <c:choose>
                                                    <c:when test="${empty row.providerName}">&nbsp;</c:when>
                                                    <c:otherwise><carlos:encode value="${row.providerName}"/></c:otherwise>
                                                </c:choose>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                    <tr class="DoNotPrint">
                                        <td style="padding-left: 10px"><input type="button"
                                                                              value="<fmt:message key="global.btnPrint"/>"
                                                                              data-on-click="print-page"></td>
                                        <td>&nbsp;</td>
                                        <td>&nbsp;</td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </c:when>
                <c:otherwise>
                    <p>
                    <h1><fmt:message key="appointment.addappointment.msgAddFailure"/></h1>
                </c:otherwise>
            </c:choose>
            <div class="DoNotPrint">
                <p></p>
                <hr width="90%"/>
                <input type="button" value="<fmt:message key="global.btnClose"/>" data-on-click="close-window">
            </div>
        </form>
    </center>
    </body>
</html>
