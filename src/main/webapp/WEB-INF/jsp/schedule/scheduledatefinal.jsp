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
<%-- Confirmation page shown at the end of the schedule setting wizard. --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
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
        <carlos:script src="/js/schedule/scheduledatefinal.js" defer="defer"/>
        <title><fmt:message key="schedule.scheduledatefinal.title"/></title>
        <carlos:stylesheet href="/web.css"/>
    </head>
    <body bgcolor="ivory" bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0"
          data-start="schedule.dateFinal">
        <table border="0" width="100%">
            <tr>
                <td width="150" bgcolor="#009966"><!--left column-->
                    <table border="0" cellspacing="0" cellpadding="0" width="100%">
                        <tr bgcolor="#486ebd">
                            <th align="CENTER" bgcolor="#009966">
                                <p>&nbsp;</p>
                                <p><font face="Helvetica" color="#FFFFFF"><fmt:message key="schedule.scheduledatefinal.msgMainLabel"/></font></p>
                            </th>
                        </tr>
                    </table>
                    <table width="98%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td>
                                <p>&nbsp;</p>
                                <p><font size="-1"><fmt:message key="schedule.scheduledatefinal.msgStepOne"/></font></p>
                                <p><font size="-1"><fmt:message key="schedule.scheduledatefinal.msgStepTwo"/></font></p>
                                <p>&nbsp;</p>
                                <p>&nbsp;</p>
                                <p>&nbsp;</p>
                                <p>&nbsp;</p>
                                <p>&nbsp;</p>
                            </td>
                        </tr>
                    </table>

                </td>
                <td><br>
                    <center>
                        <p>
                        <table width="95%" border="0" cellspacing="0" cellpadding="0">
                            <tr>
                                <td><fmt:message key="schedule.scheduledatefinal.msgSettingFinished"/></td>
                            </tr>
                            <tr>
                                <td>&nbsp;</td>
                            </tr>
                            <tr>
                                <td>&nbsp;</td>
                            </tr>
                            <tr>
                                <td>&nbsp;</td>
                            </tr>
                            <tr>
                                <td bgcolor="#CCFFCC">
                                    <div align="right"><input type="button" name="Button"
                                                              value='<fmt:message key="schedule.scheduledatefinal.btnDoAgain"/>'
                                                              data-on-click="schedule.doAgain"
                                                              data-href="${pageContext.request.contextPath}/schedule/TemplateSetting">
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
    </body>
</html>
