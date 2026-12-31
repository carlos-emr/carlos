<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%@ page contentType="text/html; charset=UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js"></script>
        <title><fmt:message key="billing.billingCalendarPopup.title"/></title>
        <script language="JavaScript">
            <!--

            function typeInDate(year1, month1, day1) {
                self.close();
                opener.document.serviceform.xml_vdate.value = year1 + "-" + month1 + "-" + day1;


            }

            function typeSrvDate(year1, month1, day1) {
                self.close();
                opener.document.serviceform.xml_appointment_date.value = year1 + "-" + month1 + "-" + day1;

            }

            // Writes the picked day into the opener's field: the named form's element, or else the first field with
            // that name.
            function typeCaisiDate(form_name, element_name, year1, month1, day1) {
                var doc = opener && !opener.closed ? opener.document : null;
                var form = doc ? doc.forms.namedItem(form_name) : null;
                var field = form ? form.elements.namedItem(element_name) : null;
                if (!field && doc) {
                    field = doc.getElementsByName(element_name)[0] || null;
                }
                if (field) {
                    field.value = year1 + "-" + month1 + "-" + day1;
                }
                self.close();
            }

            //-->
        </script>
    </head>
    <body bgcolor="ivory" onLoad="setfocus()">
    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
        <tr>
            <td BGCOLOR="#FFD7C4" width="50%" align="center"><a
                    href="${pageContext.request.contextPath}/calendar/oscarCalendarPopup?year=${year}&month=${month}&delta=-1&type=${carlos:forUriComponent(param.type)}&openerForm=${carlos:forUriComponent(param.openerForm)}&openerElement=${carlos:forUriComponent(param.openerElement)}">
                &nbsp;&nbsp;<img src="${pageContext.request.contextPath}/images/previous.gif" WIDTH="10" HEIGHT="9"
                                 BORDER="0" ALT="View Last Month" vspace="2"> <fmt:message key="billing.billingCalendarPopup.btnLast"/>&nbsp;&nbsp; </a> <b><span
                    CLASS=title>${year}-${month}</span></b> <a
                    href="${pageContext.request.contextPath}/calendar/oscarCalendarPopup?year=${year}&month=${month}&delta=1&type=${carlos:forUriComponent(param.type)}&openerForm=${carlos:forUriComponent(param.openerForm)}&openerElement=${carlos:forUriComponent(param.openerElement)}">
                &nbsp;&nbsp;<fmt:message key="billing.billingCalendarPopup.btnNext"/>
                <img src="${pageContext.request.contextPath}/images/next.gif" WIDTH="10" HEIGHT="9" BORDER="0"
                     ALT="View Next Month" vspace="2">&nbsp;&nbsp;</a></td>
        </TR>
    </table>
    <p>
    <table width="100%" border="1" cellspacing="0" cellpadding="2"
           bgcolor="silver">
        <tr bgcolor="#FOFOFO" align="center">
            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"
                                    color="red"><fmt:message key="billing.billingCalendarPopup.msgSun"/></font></td>
            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="billing.billingCalendarPopup.msgMon"/></font></td>
            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="billing.billingCalendarPopup.msgTue"/></font></td>
            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="billing.billingCalendarPopup.msgWed"/></font></td>
            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="billing.billingCalendarPopup.msgThu"/></font></td>
            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"><fmt:message key="billing.billingCalendarPopup.msgFri"/></font></td>
            <td width="12.5%"><font FACE="VERDANA,ARIAL,HELVETICA" SIZE="2"
                                    color="green"><fmt:message key="billing.billingCalendarPopup.msgSat"/></font></td>
        </tr>

        <c:forEach var="week" items="${weeks}">
            <tr>
                <c:forEach var="day" items="${week}">
                    <c:choose>
                        <c:when test="${day == 0}"><td></td></c:when>
                        <c:when test="${param.type eq 'admission'}">
                            <td align="center" bgcolor='#FBECF3'><a href="#"
                                    onClick="typeInDate(${year},${month},${day})">${day}</a></td>
                        </c:when>
                        <c:when test="${param.type eq 'caisi'}">
                            <td align="center" bgcolor='#FBECF3'><a href="#"
                                    onClick="typeCaisiDate('${carlos:forJavaScriptAttribute(param.openerForm)}','${carlos:forJavaScriptAttribute(param.openerElement)}',${year},${month},${day})">${day}</a></td>
                        </c:when>
                        <c:otherwise>
                            <td align="center" bgcolor='#FBECF3'><a href="#"
                                    onClick="typeSrvDate(${year},${month},${day})">${day}</a></td>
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
            <td bgcolor="#FFD7C4">
                <div align="center"><input type="button" name="Cancel"
                                           value=" <fmt:message key="billing.billingCalendarPopup.btnExit"/> "
                                           onClick="window.close()"></div>
            </td>
        </tr>
    </table>

    </body>
</html>
