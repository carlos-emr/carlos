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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">

    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="form.lateLifeFDI.disability.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosRehabPartB.js" defer="defer"/>
    </head>

    <body style="margin: 0" data-start="rehabPartB.visualAid" data-resize="640x768">
    <!--
    @oscar.formDB Table="formAdf"
    @oscar.formDB Field="ID" Type="int(10)" Null="NOT NULL" Key="PRI" Default="" Extra="auto_increment"
    @oscar.formDB Field="demographic_no" Type="int(10)" Null="NOT NULL" Default="'0'"
    @oscar.formDB Field="provider_no" Type="int(10)" Null="" Default="NULL"
    @oscar.formDB Field="formCreated" Type="date" Null="" Default="NULL"
    @oscar.formDB Field="formEdited" Type="timestamp"
    -->
    <table border="0" cellspacing="1" cellpadding="0" width="600px"
           height="95%">
        <tr>
            <td valign="top" colspan="2">
                <table border="0" cellspacing="0" cellpadding="0" width="600px"
                       height="10%">
                    <tr>
                        <th class="subject"><fmt:message key="form.lateLifeFDI.disability.heading"/></th>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td>
                <table border="0" cellspacing="0" cellpadding="0" height="100%"
                       width="100%">
                    <tr>
                        <td valign="top">
                            <table border="0" cellspacing="0" cellpadding="0" height="85%"
                                   width="100%" id="visualAid1">
                                <tr>
                                    <td valign="top" colspan="2">
                                        <table width="100%" height="650px" border="0" cellspacing="1"
                                               cellpadding="2">
                                            <tr class="title">
                                                <th colspan="5"><fmt:message key="form.lateLifeFDI.disability.visualAid2"/></th>
                                            </tr>
                                            <tr>
                                                <td class="question" colspan="5"><fmt:message key="form.lateLifeFDI.disability.limitedQuestion"/> <br>
                                                    <br>
                                                </td>
                                            </tr>
                                            <tr bgcolor="white" height="80px">
                                                <td align="center" valign="middle" width="10%"><fmt:message key="form.lateLifeFDI.disability.noLimitations"/></td>
                                                <td align="center" valign="middle" width="20%"><fmt:message key="form.lateLifeFDI.disability.slightLimitations"/></td>
                                                <td align="center" valign="middle" width="25%"><fmt:message key="form.lateLifeFDI.disability.moderateLimitations"/></td>
                                                <td align="center" valign="middle" width="31%"><fmt:message key="form.lateLifeFDI.disability.heavyLimitations"/></td>
                                                <td align="center" valign="middle" width="34%"><fmt:message key="form.lateLifeFDI.disability.totalLimitation"/> <br>
                                                    <fmt:message key="form.lateLifeFDI.disability.cannotDo"/>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>&nbsp;</td>
                                            </tr>
                                            <tr>
                                                <td style="border: 1px solid #000000" colspan="4">
                                                    <table>
                                                        <tr>
                                                            <td width="3%"></td>
                                                            <td><span style="text-decoration: underline"><fmt:message key="form.lateLifeFDI.disability.examplesTitle"/></span> <br>
                                                                <ul>
                                                                    <li><fmt:message key="form.lateLifeFDI.disability.example.energy"/></li>
                                                                    <li><fmt:message key="form.lateLifeFDI.disability.example.effort"/></li>
                                                                    <li><fmt:message key="form.lateLifeFDI.disability.example.socialEconomic"/></li>
                                                                    <li><fmt:message key="form.lateLifeFDI.disability.example.transportation"/></li>
                                                                    <li><fmt:message key="form.lateLifeFDI.disability.example.accessibility"/></li>
                                                                    <li><fmt:message key="form.lateLifeFDI.disability.example.health"/></li>
                                                                </ul>
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td colspan="3">
                                                    <table height="8px">
                                                        <tr>
                                                            <td></td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                    <tr>
                        <td valign="top">
                            <table class="Head" width="100%" height="15%"
                                   id="copyRight">
                                <tr>
                                    <td><span style="font-size: 70%">&copy; <fmt:message key="form.lateLifeFDI.disability.copyright"/></span></td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
    </body>
</html>
