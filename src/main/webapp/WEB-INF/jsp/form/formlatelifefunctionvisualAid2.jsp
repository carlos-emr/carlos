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
        <title><fmt:message key="form.lateLifeFDI.function.title"/></title>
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
                        <th class="subject"><fmt:message key="form.lateLifeFDI.function.heading"/></th>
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
                                        <table width="100%" height="590px" border="0" cellspacing="1"
                                               cellpadding="2">
                                            <tr class="title">
                                                <th colspan="5"><fmt:message key="form.lateLifeFDI.function.visualAid2"/> <span
                                                        style="font-size: 80%; font-weight: bold">(For users of
                                                    canes or walkers only)</span></th>
                                            </tr>
                                            <tr>
                                                <td class="question" colspan="5">Currently, how much
                                                    difficulty do you have in doing the activity when you use your
                                                    cane, walker or any other assistive walking device? <br>
                                                    <br>
                                                </td>
                                            </tr>
                                            <tr bgcolor="white">
                                                <td align="center" valign="top" width="10%">You have no
                                                    difficulty doing the activity alone
                                                </td>
                                                <td align="center" valign="top" width="20%">You can do it
                                                    alone with a little bit of difficult
                                                </td>
                                                <td align="center" valign="top" width="25%">You can do it,
                                                    but you have a moderate amount of difficulty doing it alone
                                                </td>
                                                <td align="center" valign="top" width="31%">You can manage
                                                    without help, but you have quite a lot of difficulty doing it
                                                </td>
                                                <td align="center" valign="top" width="34%">It is so
                                                    difficult, that you cannot do it unless you have help
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>&nbsp;</td>
                                            </tr>
                                            <tr>
                                                <td style="border: 1px solid #000000" colspan="3">
                                                    <table>
                                                        <tr>
                                                            <td width="3%"></td>
                                                            <td>Factors that may influence your level of difficulty:
                                                                <br>
                                                                <br>
                                                                Pain <br>
                                                                Fatigue <br>
                                                                Soreness <br>
                                                                Ailments <br>
                                                                Disabilities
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
                                    <td><span style="font-size: 70%">&copy; Copyright 2002
                                        Trustees of Boston University, All Right Reserved</span></td>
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
