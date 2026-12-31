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
/*
 * $RCSfile: AbstractApplication.java,v $ *
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved. *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version. *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details. * * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA. *
 * (your name here)
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
*/
--%>
<%-- The holidays of the clinic in the calendar of a month: ticked days get a name, or lose their holiday. --%>
<%@ page contentType="text/html; charset=UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%-- Read here and encoded where it is used, because a translation may contain a quote. --%>
<fmt:message key="schedule.scheduleholidaysetting.msgCheckInput" var="checkInputMessage"/>
<c:set var="editor" value="${pageContext.request.contextPath}/schedule/HolidaySetting"/>
<c:set var="shownMonth" value="year=${month.year}&month=${month.monthValue}"/>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js"></script>
        <title><fmt:message key="schedule.scheduleholidaysetting.title"/></title>
        <link rel="stylesheet" href="${pageContext.request.contextPath}/web.css"/>

        <script language="JavaScript">
            function setfocus() {
                this.focus();
                document.schedule.holiday_name.focus();
                document.schedule.holiday_name.select();
            }

            function checkInput() {
                if (document.schedule.holiday_name.value == "") {
                    alert('${carlos:forJavaScript(checkInputMessage)}');
                    return false;
                } else {
                    return true;
                }
            }
        </script>
    </head>
    <body bgcolor="ivory" bgproperties="fixed" onLoad="setfocus()"
          topmargin="0" leftmargin="0" rightmargin="0">
    <form method="post" name="schedule" action="${editor}Save">

        <table border="0" width="100%">
            <tr>
                <td width="50" bgcolor="#009966">&nbsp;</td>
                <td align="center">

                    <table width="95%" border="0" cellspacing="0" cellpadding="5">
                        <tr>
                            <td bgcolor="#CCFFCC">
                                <p align="right"><fmt:message key="schedule.scheduleholidaysetting.formHolidayName"/>:</p>
                            </td>
                            <td bgcolor="#CCFFCC"><input type="text" name="holiday_name"></td>
                        </tr>
                    </table>
                    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="95%">
                        <tr>
                            <td width="50%" align="center"><a
                                    href="${editor}?${shownMonth}&delta=-1">
                                &nbsp;&nbsp;<img src="${pageContext.request.contextPath}/images/previous.gif" WIDTH="10" HEIGHT="9"
                                                 BORDER="0"
                                                 ALT='<fmt:message key="schedule.scheduleholidaysetting.btnLastMonthTip"/>'
                                                 vspace="2"> <fmt:message key="schedule.scheduleholidaysetting.btnLastMonth"/>&nbsp;&nbsp; </a>
                                <b><span CLASS=title>${month.year}-${month.monthValue}</span></b> <a
                                        href="${editor}?${shownMonth}&delta=1">
                                    &nbsp;&nbsp;<fmt:message key="schedule.scheduleholidaysetting.btnNextMonth"/> <img
                                        src="${pageContext.request.contextPath}/images/next.gif" WIDTH="10" HEIGHT="9" BORDER="0"
                                        ALT='<fmt:message key="schedule.scheduleholidaysetting.btnNextMonthTip"/>'
                                        vspace="2">&nbsp;&nbsp;</a></td>
                        </TR>
                    </table>

                    <table width="95%" border="1" cellspacing="0" cellpadding="2"
                           bgcolor="silver">
                        <tr bgcolor="#FOFOFO" align="center">
                            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"
                                                    color="red"><fmt:message key="schedule.scheduleholidaysetting.msgSunday"/></font></td>
                            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="schedule.scheduleholidaysetting.msgMonday"/></font></td>
                            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="schedule.scheduleholidaysetting.msgTuesday"/></font></td>
                            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="schedule.scheduleholidaysetting.msgWednesday"/></font></td>
                            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="schedule.scheduleholidaysetting.msgThursday"/></font></td>
                            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="schedule.scheduleholidaysetting.msgFriday"/></font></td>
                            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"
                                                    color="green"><fmt:message key="schedule.scheduleholidaysetting.msgSaturday"/></font></td>
                        </tr>
                        <c:forEach var="week" items="${weeks}">
                        <tr>
                            <c:forEach var="date" items="${week}">
                            <c:choose>
                            <c:when test="${empty date}"><td></td></c:when>
                            <c:otherwise>
                            <td bgcolor='${names.containsKey(date) ? 'pink' : 'ivory'}'><font color="red">${date.dayOfMonth}</font>
                                <input type="checkbox" name="day" value="${date}">
                                <font size="-2"> <br>
                                    &nbsp;<carlos:encode value="${names[date]}"/>
                                </font></td>
                            </c:otherwise>
                            </c:choose>
                            </c:forEach>
                        </tr>
                        </c:forEach>
                    </table>


                    <table width="95%" border="0" cellspacing="0" cellpadding="2"
                           bgcolor="silver">
                        <tr bgcolor="#CCFFCC">
                            <td>
                                <div align="right">
                                    <input type="hidden" name="year" value="${month.year}">
                                    <input type="hidden" name="month" value="${month.monthValue}">
                                    <%-- Enter presses the first button of the form, and that has to be Save. --%>
                                    <input type="submit" onclick="return checkInput();"
                                           value='<fmt:message key="schedule.scheduleholidaysetting.btnSave"/>'>
                                    <input type="button"
                                           value='<fmt:message key="global.btnClose"/>'
                                           onClick="window.close()">
                                    <input type="submit" formaction="${editor}Delete" style="float: left"
                                           value='<fmt:message key="schedule.scheduleholidaysetting.btnDelete"/>'></div>
                            </td>
                        </tr>
                    </table>
                    <p>&nbsp;</p>

                </td>
            </tr>
        </table>

    </form>
    </body>
</html>
