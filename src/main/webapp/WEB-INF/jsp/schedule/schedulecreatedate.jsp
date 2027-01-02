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
<%-- A month of a provider's schedule. A click on a day opens the window in which that date is set by hand. --%>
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
        <carlos:script src="/js/schedule/schedulecreatedate.js" defer="defer"/>
        <title><fmt:message key="schedule.schedulecreatedate.title"/></title>
        <carlos:stylesheet href="/web.css"/>
    </head>
    <body bgcolor="ivory" bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0"
          data-start="schedule.createDate"
          data-shown-month-url="${carlos:forHtmlAttribute(shownMonthUrl)}">
    <form method="get" name="schedule" action="${pageContext.request.contextPath}/schedule/DateFinal">

        <table border="0" width="100%">
            <tr>
                <td width="128" bgcolor="#009966"><!--left column-->
                    <table border="0" cellspacing="0" cellpadding="0" width="100%">
                        <tr bgcolor="#486ebd">
                            <th align="CENTER" bgcolor="#009966">
                                <p>&nbsp;</p>
                                <p><font face="Helvetica" color="#FFFFFF"><fmt:message key="schedule.schedulecreatedate.msgMainLabel"/></font></p>
                            </th>
                        </tr>
                    </table>
                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td>
                                <p>&nbsp;</p>
                                <p><font size="-1"><fmt:message key="schedule.schedulecreatedate.msgStepOne"/></font></p>
                                <p><font size="-1"><fmt:message key="schedule.schedulecreatedate.msgStepTwo"/></font></p>
                                <p><font size="-1"><fmt:message key="schedule.schedulecreatedate.msgStepThree"/></font></p>
                                <p><font size="-1"><fmt:message key="schedule.schedulecreatedate.msgStepFour"/></font></p>
                                <p><font size="-1"><fmt:message key="schedule.schedulecreatedate.msgStepFive"/></font></p>
                                <p>&nbsp;</p>
                                <p>&nbsp;</p>
                            </td>
                        </tr>
                    </table>

                </td>
                <td><br>
                    <b><carlos:encode value="${providerName}"/>
                    </b> &nbsp; &nbsp; <font size="-1"><fmt:message key="schedule.schedulecreatedate.msgEffective"/>&nbsp;<b>(<carlos:encode value="${firstDate}"/> - <carlos:encode value="${lastDate}"/>
                        )</b></font>
                    <center>
                        <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
                            <c:if test="${overlaps}">
                            <tr>
                                <td style="color: red"><fmt:message key="schedule.schedulecreatedate.msgConflict"/></td>
                            </tr>
                            </c:if>
                            <tr>
                                <td BGCOLOR="#CCFFCC" width="50%" align="center"><a
                                        href="${carlos:forHtmlAttribute(prevMonthUrl)}">
                                    &nbsp;&nbsp;<img src="${pageContext.request.contextPath}/images/previous.gif" WIDTH="10" HEIGHT="9"
                                                     BORDER="0"
                                                     ALT='<fmt:message key="schedule.schedulecreatedate.btnLastMonthTip"/>'
                                                     vspace="2"> <fmt:message key="schedule.schedulecreatedate.btnLastMonth"/>&nbsp;&nbsp; </a> <b><span
                                        CLASS=title><carlos:encode value="${month.year}"/>-<carlos:encode value="${month.monthValue}"/></span></b> <a
                                        href="${carlos:forHtmlAttribute(nextMonthUrl)}">
                                    &nbsp;&nbsp;<fmt:message key="schedule.schedulecreatedate.btnNextMonth"/><img
                                        src="${pageContext.request.contextPath}/images/next.gif" WIDTH="10" HEIGHT="9" BORDER="0"
                                        ALT='<fmt:message key="schedule.schedulecreatedate.btnNextMonthTip"/>'
                                        vspace="2">&nbsp;&nbsp;</a></td>
                            </tr>
                        </table>
                        <p>
                        <table width="100%" border="1" cellspacing="0" cellpadding="1"
                               bgcolor="silver">
                            <tr bgcolor="#FOFOFO" align="center">
                                <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"
                                                        color="red"><fmt:message key="schedule.schedulecreatedate.msgSunday"/></font></td>
                                <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="schedule.schedulecreatedate.msgMonday"/></font></td>
                                <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="schedule.schedulecreatedate.msgTuesday"/></font></td>
                                <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="schedule.schedulecreatedate.msgWednesday"/></font></td>
                                <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="schedule.schedulecreatedate.msgThursday"/></font></td>
                                <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="schedule.schedulecreatedate.msgFriday"/></font></td>
                                <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"
                                                        color="green"><fmt:message key="schedule.schedulecreatedate.msgSaturday"/></font></td>
                            </tr>

                            <c:forEach var="week" items="${weeks}">
                            <tr>
                                <c:forEach var="day" items="${week}">
                                <c:choose>
                                <c:when test="${empty day}"><td></td></c:when>
                                <c:otherwise>
                                <td bgcolor="${carlos:forHtmlAttribute(day.colour)}"><a
                                        href="${pageContext.request.contextPath}/schedule/DatePopup?provider_no=${carlos:forUriComponent(providerNo)}&amp;day=${carlos:forUriComponent(day.number)}&amp;year=${carlos:forUriComponent(month.year)}&amp;month=${carlos:forUriComponent(month.monthValue)}"
                                        data-on-click="schedule.openDatePopup">
                                    <font color="red"><carlos:encode value="${day.number}"/></font>
                                    <font size="-3" color="blue"><carlos:encode value="${day.holiday}"/></font> <br>
                                    <font size="-2">&nbsp;<carlos:encode value="${day.template}"/> <br>
                                        &nbsp;<c:choose><c:when test="${empty day.siteColour}"><carlos:encode value="${day.site}"/></c:when><c:otherwise><span style="background-color:${carlos:forHtmlAttribute(carlos:forCssString(day.siteColour))}"><carlos:encode value="${day.site}"/></span></c:otherwise></c:choose>
                                    </font></a></td>
                                </c:otherwise>
                                </c:choose>
                                </c:forEach>
                            </tr>
                            </c:forEach>

                        </table>
                        <table width="100%" border="0" cellspacing="0" cellpadding="0">
                            <tr>
                                <td>&nbsp;</td>
                            </tr>
                            <tr>
                                <td bgcolor="#CCFFCC">
                                    <div align="right">
                                        <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(providerNo)}">
                                        <input type="submit"
                                               value='<fmt:message key="schedule.schedulecreatedate.btnNext"/>'>
                                    </div>
                                </td>
                            </tr>
                        </table>
                        <p>
                        <p>&nbsp;</p>
                    </center>
                </td>
            </tr>
        </table>

    </form>

    </body>
</html>
