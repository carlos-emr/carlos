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
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/appointment/appointmentviewrecordcard.js" defer="defer"/>
        <style type="text/css" media="print">
            .DoNotPrint {
                display: none;
            }
        </style>
    </head>
    <body background="${pageContext.request.contextPath}/images/gray_bg.jpg"
          bgproperties="fixed">
    <center>
        <div class="DoNotPrint">
            <table border="0" cellspacing="0" cellpadding="0" width="90%">
                <tr bgcolor="#486ebd">
                    <th align="CENTER"><font face="Helvetica" color="#FFFFFF">
                        Appointment Card</font></th>
                </tr>
            </table>
            <p>
        </div>

        <table border="1" bgcolor="white">
            <tr>
                <td style="padding: 10px 10px 10px 10px">
                    <table>
                        <tr>
                            <c:if test="${page.showClinicLogo}">
                                <td style="padding-right: 10px">
                                    <img src="${pageContext.request.contextPath}/appointment/ClinicLogo" width="200" alt=""/>
                                </td>
                            </c:if>
                            <td colspan="${page.showClinicLogo ? 1 : 2}">
                                <b style="font-size:14pt"><carlos:encode value="${page.firstLine}"/></b><br/>
                                <carlos:encode value="${page.specialty}"/><br/>
                                <br/>
                                <carlos:encode value="${page.clinicAddress}"/><br/>
                                <carlos:encode value="${page.clinicCity}"/>
                                , <carlos:encode value="${page.clinicProvince}"/>  <carlos:encode value="${page.clinicPostal}"/>
                                <br/>
                                <carlos:encode value="${page.phone}"/><br/>
                                Fax <carlos:encode value="${page.fax}"/> <br/>
                            </td>
                        </tr>

                        <tr> <!-- patient name -->
                            <td colspan="2">
                                <b>Name</b>: <span
                                    style="text-decoration: underline;"><carlos:encode value="${page.patientName}"/></span>
                            </td>
                        </tr>

                        <tr> <!-- appt date and time-->
                            <td colspan="2">
                                <b>Appointment Date</b>: <span
                                    style="text-decoration: underline;"><carlos:encode value="${page.appointmentDate}"/> at <carlos:encode value="${page.appointmentTime}"/></span>
                            </td>
                        </tr>

                    </table>
                </td>
            </tr>
        </table>

        <div class="DoNotPrint">
            <input type="button" value="<fmt:message key="global.btnClose"/>" data-on-click="close-window">
            &nbsp;
            <input type="button" value="<fmt:message key="global.btnPrint"/>" data-on-click="print-page">
        </div>
    </center>
    </body>
</html>
