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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarTexts"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>WHO Growth Charts</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/bcArStyle.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosGrowthForm.js" defer="defer"/>
    </head>
    <body>
    <!--
    @oscar.formDB Table="formGrowthChart"
    @oscar.formDB Field="ID" Type="int(10)" Null="NOT NULL" Key="PRI" Default="" Extra="auto_increment"
    @oscar.formDB Field="demographic_no" Type="int(10)" Null="NOT NULL" Default="'0'"
    @oscar.formDB Field="provider_no" Type="int(10)" Null="" Default="NULL"
    @oscar.formDB Field="formCreated" Type="date" Null="" Default="NULL"
    @oscar.formDB Field="formEdited" Type="timestamp"
    -->
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
          data-start="growth.form"
          data-settings="${carlos:forJsonAttribute(page.settings)}">
        <input type="hidden" name="dateOfBirth" value="${carlos:forHtmlAttribute(page.values.dateOfBirth)}"/>
        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.values.getOrDefault('demographic_no', '0'))}"/>
        <input type="hidden" name="formCreated" value="${carlos:forHtmlAttribute(page.values.formCreated)}"/>
        <input type="hidden" name="form_class" value="GrowthChart"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.provNo)}"/>
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head hidePrint">
            <tr>
                <td align="left">
                    <input type="submit" value="<fmt:message key='global.save'/>" data-on-click="growth.save"/>
                    <input type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="growth.save-exit"/>
                    <input type="submit" value="<fmt:message key='global.btnExit'/>" data-on-click="growth.exit"/>
                </td>
            </tr>
        </table>

        <div style="text-align: center;">
            <table width="100%" border="0" cellspacing="0" cellpadding="0">
                <tr>
                    <td>
                        <table width="100%" border="0" cellspacing="0" cellpadding="0"
                               bgcolor="${page.girl ? '#FFccFF' : '#99CCFF'}">
                            <tr>
                                <th align="left">${page.girl ? 'GIRLS:' : 'BOYS:'} 2 TO 20 YEARS<br/>
                                    WHO GROWTH CHARTS
                                </th>
                            </tr>
                        </table>

                        <table width="100%" border="0" cellspacing="0" cellpadding="0">
                            <tr>
                                <td align="right">
                                    Name <input type="text" name="patientName" size="50" maxlength="80" value="${carlos:forHtmlAttribute(page.values.patientName)}"/>
                                    Record # <input type="text" name="recordNo" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.recordNo)}"/>
                                </td>
                            </tr>
                        </table>

                        <table border="0" cellspacing="0" cellpadding="0">
                            <tr>
                                <td nowrap="nowrap">Mother's Stature</td>
                                <td><input type="text" name="motherStature" size="50" maxlength="80" value="${carlos:forHtmlAttribute(page.values.motherStature)}"/></td>
                            </tr>
                            <tr>
                                <td nowrap="nowrap">Father's Stature</td>
                                <td><input type="text" name="fatherStature" size="50" maxlength="80" value="${carlos:forHtmlAttribute(page.values.fatherStature)}"/></td>
                            </tr>
                        </table>
                    </td>
                </tr>
            </table>

            <table width="100%" border="0" cellspacing="0" cellpadding="1">
                <c:forEach begin="0" end="4" step="2" var="pairStart">
                    <tr>
                        <c:forEach items="${page.rowBlocks}" begin="${pairStart}" end="${pairStart + 1}" var="block">
                            <td width="50%">
                                <table width="100%" border="1" cellspacing="1" cellpadding="0"
                                       bgcolor="${page.girl ? '#FFccFF' : '#99CCFF'}">
                                    <tr>
                                        <th width="10%">Date</th>
                                        <th width="5%">Age</th>
                                        <th width="10%">Stature<br/>(cm)</th>
                                        <th width="10%">Weight<br/>(kg)</th>
                                        <th width="40%">Comment</th>
                                        <th>BMI</th>
                                    </tr>
                                    <c:forEach items="${block.rows}" var="row">
                                        <tr align="center">
                                            <td nowrap="nowrap">
                                                <input type="text" name="date_${carlos:forHtmlAttribute(row.index)}" id="date_${carlos:forHtmlAttribute(row.index)}" readonly="readonly" size="8" maxlength="10" value="${carlos:forHtmlAttribute(row.dateVal)}"/>
                                                <img src="${pageContext.request.contextPath}/images/cal.gif" id="date_${carlos:forHtmlAttribute(row.index)}_cal" alt=""/>
                                            </td>
                                            <td><input type="text" name="age_${carlos:forHtmlAttribute(row.index)}" data-on-dblclick="growth.calc-age" size="1" maxlength="5" value="${carlos:forHtmlAttribute(row.age)}"/></td>
                                            <td><input type="text" name="stature_${carlos:forHtmlAttribute(row.index)}" data-on-dblclick="growth.ht-english-to-metric" size="3" maxlength="6" value="${carlos:forHtmlAttribute(row.length)}"/></td>
                                            <td><input type="text" name="weight_${carlos:forHtmlAttribute(row.index)}" data-on-dblclick="growth.wt-english-to-metric" size="3" maxlength="6" value="${carlos:forHtmlAttribute(row.weight)}"/></td>
                                            <td><input type="text" name="comment_${carlos:forHtmlAttribute(row.index)}" size="20" maxlength="25" value="${carlos:forHtmlAttribute(row.comment)}"/></td>
                                            <td><input type="text" name="bmi_${carlos:forHtmlAttribute(row.index)}" data-on-dblclick="growth.calc-bmi" size="1" maxlength="5" value="${carlos:forHtmlAttribute(row.extra)}"/></td>
                                        </tr>
                                    </c:forEach>
                                    <tr class="Head">
                                        <td align="center" colspan="6">
                                            <input type="submit" value="Print Growth" data-on-click="growth.print-stature-weight" data-print-num="${carlos:forHtmlAttribute(block.blockNumber)}"/>
                                            <input type="submit" value="Print BMI" data-on-click="growth.print-bmi" data-print-num="${carlos:forHtmlAttribute(block.blockNumber)}"/>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </c:forEach>
                    </tr>
                </c:forEach>
            </table>
        </div>

        <table class="Head hidePrint">
            <tr>
                <td align="left">
                    <input type="submit" value="<fmt:message key='global.save'/>" data-on-click="growth.save"/>
                    <input type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="growth.save-exit"/>
                    <input type="submit" value="<fmt:message key='global.btnExit'/>" data-on-click="growth.exit"/>
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
