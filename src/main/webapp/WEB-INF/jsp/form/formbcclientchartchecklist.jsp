<%--

    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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

    SPDX-License-Identifier: GPL-3.0-or-later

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
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Chart Checklist</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/bcArStyle.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:stylesheet href="/form/print.css" media="print"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <fmt:message key="global.javascript.calendar" var="calendarTexts"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcPerinatalOther.js" defer="defer"/>
    </head>

    <body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1">
    <!--
    @oscar.formDB Table="formBCClientChartChecklist"
    @oscar.formDB Field="ID" Type="int(10)" Null="NOT NULL" Key="PRI" Default="" Extra="auto_increment"
    @oscar.formDB Field="demographic_no" Type="int(10)" Null="NOT NULL" Default="'0'"
    @oscar.formDB Field="provider_no" Type="int(10)" Null="" Default="NULL"
    @oscar.formDB Field="formCreated" Type="date" Null="" Default="NULL"
    @oscar.formDB Field="formEdited" Type="timestamp"
    -->
    <fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
    <fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
    <fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDatePrefix"/>
    <fmt:message key="global.save" var="btnSave"/>
    <fmt:message key="global.saveExit" var="btnSaveExit"/>
    <fmt:message key="global.btnExit" var="btnExit"/>
    <fmt:message key="global.btnPrint" var="btnPrint"/>

    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
          data-start="bcPerinatal.form"
          data-date-mode="${carlos:forHtmlAttribute(page.dateMode)}"
          data-print-mode="${carlos:forHtmlAttribute(page.printMode)}"
          data-focus-on-load="${carlos:forHtmlAttribute(page.focusOnLoad)}"
          data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
          data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
          data-msg-invalid-date-prefix="${carlos:forHtmlAttribute(msgInvalidDatePrefix)}"
          data-sync="${carlos:forJsonAttribute(page.syncValues)}"
          data-calendars="${carlos:forJsonAttribute(page.calendars)}">
        <input type="hidden" name="demographic_no"
               value="${carlos:forHtmlAttribute(page.values.getOrDefault('demographic_no', '0'))}"/>
        <input type="hidden" name="formCreated"
               value="${carlos:forHtmlAttribute(page.values.formCreated)}"/>
        <input type="hidden" name="form_class" value="BCClientChartChecklist"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head hidePrint">
            <tr>
                <td align="left">
                    <c:if test="${!page.viewOnly}">
                        <input type="submit" value="${carlos:forHtmlAttribute(btnSave)}"
                               data-on-click="bcPerinatal.save"/>
                        <input type="submit" value="${carlos:forHtmlAttribute(btnSaveExit)}"
                               data-on-click="bcPerinatal.saveExit"/>
                    </c:if>
                    <input type="submit" value="${carlos:forHtmlAttribute(btnExit)}"
                           data-on-click="bcPerinatal.exit"/>
                    <input type="button" value="${carlos:forHtmlAttribute(btnPrint)}"
                           data-on-click="bcPerinatal.print"/>
                </td>
            </tr>
        </table>

        <table width="80%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="50%" valign="top">
                    <table class="headline" width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <th>
                                <c:if test="${page.viewOnly}"><font color="yellow">VIEW PAGE: </font></c:if>
                                <carlos:encode value="${page.values.c_clinicName}"/> <br>
                                Client Chart Checklist
                            </th>
                        </tr>
                    </table>
                    <input type="hidden" name="c_clinicName"
                           value="${carlos:forHtmlAttribute(page.values.c_clinicName)}"/>
                </td>
                <td>
                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td>GIVEN NAME<br>
                                <input type="text" name="c_givenName" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values.c_givenName)}"/></td>
                            <td width="50%">SURNAME<br>
                                <input type="text" name="c_surname" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values.c_surname)}"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>

        <table width="80%" border="1" cellspacing="0" cellpadding="2">
            <tr>
                <th width="20%">Status</th>
                <th width="10%">Date</th>
                <th>Description</th>
                <th>Comments</th>
            </tr>
            <tr>
                <th colspan="4">Consult/Hx/PE visits</th>
            </tr>
            <tr>
                <td><select name="statusCon0"><c:forEach items="${page.statusOptions['statusCon0']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateCon0" name="dateCon0" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateCon0)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateCon0_cal" alt=""/></td>
                <td nowrap>Contact #s/when to call</td>
                <td><input type="text" id="cCon0" name="cCon0" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cCon0)}"/></td>
            </tr>
            <tr>
                <td><select name="statusCon1"><c:forEach items="${page.statusOptions['statusCon1']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateCon1" name="dateCon1" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateCon1)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateCon1_cal" alt=""/></td>
                <td nowrap>Letter to GP completed</td>
                <td><input type="text" id="cCon1" name="cCon1" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cCon1)}"/></td>
            </tr>
            <tr>
                <td><select name="statusCon2"><c:forEach items="${page.statusOptions['statusCon2']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateCon2" name="dateCon2" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateCon2)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateCon2_cal" alt=""/></td>
                <td nowrap>Release of med info form</td>
                <td><input type="text" id="cCon2" name="cCon2" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cCon2)}"/></td>
            </tr>
            <tr>
                <td><select name="statusCon3"><c:forEach items="${page.statusOptions['statusCon3']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateCon3" name="dateCon3" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateCon3)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateCon3_cal" alt=""/></td>
                <td nowrap>Practice booklet</td>
                <td><input type="text" id="cCon3" name="cCon3" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cCon3)}"/></td>
            </tr>
            <tr>
                <td><select name="statusCon4"><c:forEach items="${page.statusOptions['statusCon4']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateCon4" name="dateCon4" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateCon4)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateCon4_cal" alt=""/></td>
                <td nowrap>3 day diet history</td>
                <td><input type="text" id="cCon4" name="cCon4" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cCon4)}"/></td>
            </tr>
            <tr>
                <td><select name="statusCon5"><c:forEach items="${page.statusOptions['statusCon5']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateCon5" name="dateCon5" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateCon5)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateCon5_cal" alt=""/></td>
                <td nowrap>Intake form reviewed</td>
                <td><input type="text" id="cCon5" name="cCon5" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cCon5)}"/></td>
            </tr>
            <tr>
                <td><select name="statusCon6"><c:forEach items="${page.statusOptions['statusCon6']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateCon6" name="dateCon6" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateCon6)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateCon6_cal" alt=""/></td>
                <td nowrap>History to ANI</td>
                <td><input type="text" id="cCon6" name="cCon6" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cCon6)}"/></td>
            </tr>
            <tr>
                <td><select name="statusCon7"><c:forEach items="${page.statusOptions['statusCon7']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateCon7" name="dateCon7" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateCon7)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateCon7_cal" alt=""/></td>
                <td nowrap>Early U/S</td>
                <td><input type="text" id="cCon7" name="cCon7" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cCon7)}"/></td>
            </tr>
            <tr>
                <td><select name="statusCon8"><c:forEach items="${page.statusOptions['statusCon8']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateCon8" name="dateCon8" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateCon8)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateCon8_cal" alt=""/></td>
                <td nowrap>Physical exam</td>
                <td><input type="text" id="cCon8" name="cCon8" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cCon8)}"/></td>
            </tr>
            <tr>
                <td><select name="statusCon9"><c:forEach items="${page.statusOptions['statusCon9']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateCon9" name="dateCon9" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateCon9)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateCon9_cal" alt=""/></td>
                <td nowrap>Pap Discussed</td>
                <td><input type="text" id="cCon9" name="cCon9" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cCon9)}"/></td>
            </tr>
            <tr>
                <td><select name="statusCon10"><c:forEach items="${page.statusOptions['statusCon10']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateCon10" name="dateCon10" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateCon10)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateCon10_cal" alt=""/></td>
                <td nowrap>GC/CT Discussed</td>
                <td><input type="text" id="cCon10" name="cCon10" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cCon10)}"/></td>
            </tr>
            <tr>
                <td><select name="statusCon11"><c:forEach items="${page.statusOptions['statusCon11']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateCon11" name="dateCon11" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateCon11)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateCon11_cal" alt=""/></td>
                <td nowrap>HIV/AIDS</td>
                <td><input type="text" id="cCon11" name="cCon11" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cCon11)}"/></td>
            </tr>
            <tr>
                <td><select name="statusCon12"><c:forEach items="${page.statusOptions['statusCon12']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateCon12" name="dateCon12" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateCon12)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateCon12_cal" alt=""/></td>
                <td nowrap>HPV vaccination</td>
                <td><input type="text" id="cCon12" name="cCon12" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cCon12)}"/></td>
            </tr>
            <tr>
                <td><select name="statusCon13"><c:forEach items="${page.statusOptions['statusCon13']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateCon13" name="dateCon13" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateCon13)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateCon13_cal" alt=""/></td>
                <td nowrap>HSV</td>
                <td><input type="text" id="cCon13" name="cCon13" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cCon13)}"/></td>
            </tr>
            <tr>
                <td colspan="4">Initial Labs</td>
            </tr>
            <tr>
                <td><select name="statusConA0"><c:forEach items="${page.statusOptions['statusConA0']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateConA0" name="dateConA0" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateConA0)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateConA0_cal" alt=""/></td>
                <td nowrap>Type/screen</td>
                <td><input type="text" id="cConA0" name="cConA0" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cConA0)}"/></td>
            </tr>
            <tr>
                <td><select name="statusConA1"><c:forEach items="${page.statusOptions['statusConA1']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateConA1" name="dateConA1" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateConA1)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateConA1_cal" alt=""/></td>
                <td nowrap>Hematology Panel</td>
                <td><input type="text" id="cConA1" name="cConA1" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cConA1)}"/></td>
            </tr>
            <tr>
                <td><select name="statusConA2"><c:forEach items="${page.statusOptions['statusConA2']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateConA2" name="dateConA2" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateConA2)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateConA2_cal" alt=""/></td>
                <td nowrap>Urine culture </td>
                <td><input type="text" id="cConA2" name="cConA2" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cConA2)}"/></td>
            </tr>
            <tr>
                <td><select name="statusConA3"><c:forEach items="${page.statusOptions['statusConA3']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateConA3" name="dateConA3" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateConA3)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateConA3_cal" alt=""/></td>
                <td nowrap>HbSAg </td>
                <td><input type="text" id="cConA3" name="cConA3" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cConA3)}"/></td>
            </tr>
            <tr>
                <td><select name="statusConA4"><c:forEach items="${page.statusOptions['statusConA4']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateConA4" name="dateConA4" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateConA4)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateConA4_cal" alt=""/></td>
                <td nowrap>HIV</td>
                <td><input type="text" id="cConA4" name="cConA4" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cConA4)}"/></td>
            </tr>
            <tr>
                <td><select name="statusConA5"><c:forEach items="${page.statusOptions['statusConA5']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateConA5" name="dateConA5" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateConA5)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateConA5_cal" alt=""/></td>
                <td nowrap>Syph</td>
                <td><input type="text" id="cConA5" name="cConA5" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cConA5)}"/></td>
            </tr>
            <tr>
                <td><select name="statusConA6"><c:forEach items="${page.statusOptions['statusConA6']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateConA6" name="dateConA6" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateConA6)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateConA6_cal" alt=""/></td>
                <td nowrap>Rubella</td>
                <td><input type="text" id="cConA6" name="cConA6" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cConA6)}"/></td>
            </tr>
            <tr>
                <td><select name="statusConA7"><c:forEach items="${page.statusOptions['statusConA7']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateConA7" name="dateConA7" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateConA7)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateConA7_cal" alt=""/></td>
                <td nowrap>Rh Neg FOB blood gp</td>
                <td><input type="text" id="cConA7" name="cConA7" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.cConA7)}"/></td>
            </tr>
            <tr>
                <td><select name="statusConA8"><c:forEach items="${page.statusOptions['statusConA8']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateConA8" name="dateConA8" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateConA8)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateConA8_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="descCon0" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.descCon0)}"/></td>
            </tr>
            <tr>
                <td><select name="statusConA9"><c:forEach items="${page.statusOptions['statusConA9']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateConA9" name="dateConA9" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateConA9)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateConA9_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="descCon1" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.descCon1)}"/></td>
            </tr>
            <tr>
                <td><select name="statusConA10"><c:forEach items="${page.statusOptions['statusConA10']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap><input type="text" id="dateConA10" name="dateConA10" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateConA10)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateConA10_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="descCon2" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.descCon2)}"/></td>
            </tr>
        </table>

        <table width="80%" border="1" cellspacing="0" cellpadding="2">
            <tr>
                <th colspan="4">1st Trimester</th>
            </tr>
            <tr>
                <td width="20%"><select name="status1st0"><c:forEach items="${page.statusOptions['status1st0']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date1st0" name="date1st0" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date1st0)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date1st0_cal" alt=""/></td>
                <td nowrap>Genetic counseling</td>
                <td><input type="text" id="c1st0" name="c1st0" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c1st0)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status1st1"><c:forEach items="${page.statusOptions['status1st1']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date1st1" name="date1st1" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date1st1)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date1st1_cal" alt=""/></td>
                <td nowrap>MSS ordered (16 wk)</td>
                <td><input type="text" id="c1st1" name="c1st1" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c1st1)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status1st2"><c:forEach items="${page.statusOptions['status1st2']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date1st2" name="date1st2" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date1st2)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date1st2_cal" alt=""/></td>
                <td nowrap>Amniocentesis</td>
                <td><input type="text" id="c1st2" name="c1st2" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c1st2)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status1st3"><c:forEach items="${page.statusOptions['status1st3']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date1st3" name="date1st3" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date1st3)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date1st3_cal" alt=""/></td>
                <td nowrap>U/S ordered (16 wk) Gender <input type="checkbox" name="genderYes" ${page.checked('genderYes')}/> yes <input type="checkbox" name="genderNo" ${page.checked('genderNo')}/> no</td>
                <td><input type="text" id="c1st3" name="c1st3" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c1st3)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status1st4"><c:forEach items="${page.statusOptions['status1st4']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date1st4" name="date1st4" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date1st4)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date1st4_cal" alt=""/></td>
                <td nowrap>Teratogens</td>
                <td><input type="text" id="c1st4" name="c1st4" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c1st4)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status1st5"><c:forEach items="${page.statusOptions['status1st5']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date1st5" name="date1st5" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date1st5)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date1st5_cal" alt=""/></td>
                <td nowrap>Toxoplasmosis</td>
                <td><input type="text" id="c1st5" name="c1st5" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c1st5)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status1st6"><c:forEach items="${page.statusOptions['status1st6']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date1st6" name="date1st6" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date1st6)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date1st6_cal" alt=""/></td>
                <td nowrap>Lifestyle/exercise</td>
                <td><input type="text" id="c1st6" name="c1st6" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c1st6)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status1st7"><c:forEach items="${page.statusOptions['status1st7']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date1st7" name="date1st7" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date1st7)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date1st7_cal" alt=""/></td>
                <td nowrap>Nutritional review</td>
                <td><input type="text" id="c1st7" name="c1st7" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c1st7)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status1st8"><c:forEach items="${page.statusOptions['status1st8']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date1st8" name="date1st8" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date1st8)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date1st8_cal" alt=""/></td>
                <td nowrap>Complementary Therapies</td>
                <td><input type="text" id="c1st8" name="c1st8" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c1st8)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status1st9"><c:forEach items="${page.statusOptions['status1st9']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date1st9" name="date1st9" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date1st9)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date1st9_cal" alt=""/></td>
                <td nowrap>Doula info. Given</td>
                <td><input type="text" id="c1st9" name="c1st9" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c1st9)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status1st10"><c:forEach items="${page.statusOptions['status1st10']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date1st10" name="date1st10" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date1st10)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date1st10_cal" alt=""/></td>
                <td nowrap>Lab results</td>
                <td><input type="text" id="c1st10" name="c1st10" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c1st10)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status1st11"><c:forEach items="${page.statusOptions['status1st11']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date1st11" name="date1st11" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date1st11)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date1st11_cal" alt=""/></td>
                <td nowrap>Prenatal classes</td>
                <td><input type="text" id="c1st11" name="c1st11" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c1st11)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status1st12"><c:forEach items="${page.statusOptions['status1st12']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date1st12" name="date1st12" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date1st12)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date1st12_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="desc1st0" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.desc1st0)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status1st13"><c:forEach items="${page.statusOptions['status1st13']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date1st13" name="date1st13" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date1st13)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date1st13_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="desc1st1" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.desc1st1)}"/></td>
            </tr>
        </table>

        <table width="80%" border="1" cellspacing="0" cellpadding="2">
            <tr>
                <th colspan="4">2nd trimester</th>
            </tr>
            <tr>
                <td colspan="4">24 weeks</td>
            </tr>
            <tr>
                <td width="20%"><select name="status2nd0"><c:forEach items="${page.statusOptions['status2nd0']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date2nd0" name="date2nd0" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date2nd0)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date2nd0_cal" alt=""/></td>
                <td nowrap>Review dates (22wks)</td>
                <td><input type="text" id="c2nd0" name="c2nd0" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c2nd0)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status2nd1"><c:forEach items="${page.statusOptions['status2nd1']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date2nd1" name="date2nd1" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date2nd1)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date2nd1_cal" alt=""/></td>
                <td nowrap>Quickening</td>
                <td><input type="text" id="c2nd1" name="c2nd1" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c2nd1)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status2nd2"><c:forEach items="${page.statusOptions['status2nd2']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date2nd2" name="date2nd2" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date2nd2)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date2nd2_cal" alt=""/></td>
                <td nowrap>Gestational diabetes  (20-24 wks)</td>
                <td><input type="text" id="c2nd2" name="c2nd2" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c2nd2)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status2nd3"><c:forEach items="${page.statusOptions['status2nd3']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date2nd3" name="date2nd3" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date2nd3)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date2nd3_cal" alt=""/></td>
                <td nowrap>50 gr/ 2 hr pc glucose</td>
                <td><input type="text" id="c2nd3" name="c2nd3" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c2nd3)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status2nd4"><c:forEach items="${page.statusOptions['status2nd4']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date2nd4" name="date2nd4" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date2nd4)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date2nd4_cal" alt=""/></td>
                <td nowrap>Repeat Hgb</td>
                <td><input type="text" id="c2nd4" name="c2nd4" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c2nd4)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status2nd5"><c:forEach items="${page.statusOptions['status2nd5']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date2nd5" name="date2nd5" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date2nd5)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date2nd5_cal" alt=""/></td>
                <td nowrap>FHT fetoscope (20+ wk)</td>
                <td><input type="text" id="c2nd5" name="c2nd5" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c2nd5)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status2nd6"><c:forEach items="${page.statusOptions['status2nd6']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date2nd6" name="date2nd6" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date2nd6)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date2nd6_cal" alt=""/></td>
                <td nowrap>Work issues (22-24 wk)</td>
                <td><input type="text" id="c2nd6" name="c2nd6" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c2nd6)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status2nd7"><c:forEach items="${page.statusOptions['status2nd7']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date2nd7" name="date2nd7" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date2nd7)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date2nd7_cal" alt=""/></td>
                <td nowrap>Rh Neg Repeat screen (24-26 wks)</td>
                <td><input type="text" id="c2nd7" name="c2nd7" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c2nd7)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status2nd8"><c:forEach items="${page.statusOptions['status2nd8']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date2nd8" name="date2nd8" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date2nd8)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date2nd8_cal" alt=""/></td>
                <td nowrap>Rh Neg WinRho ordered (24-26 wk)</td>
                <td><input type="text" id="c2nd8" name="c2nd8" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c2nd8)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status2nd9"><c:forEach items="${page.statusOptions['status2nd9']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date2nd9" name="date2nd9" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date2nd9)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date2nd9_cal" alt=""/></td>
                <td nowrap>Home birth  pkg / copy of HBDP booklet</td>
                <td><input type="text" id="c2nd9" name="c2nd9" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c2nd9)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status2nd10"><c:forEach items="${page.statusOptions['status2nd10']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date2nd10" name="date2nd10" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date2nd10)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date2nd10_cal" alt=""/></td>
                <td nowrap>Hosp pre-reg (29 wks)</td>
                <td><input type="text" id="c2nd10" name="c2nd10" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c2nd10)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status2nd11"><c:forEach items="${page.statusOptions['status2nd11']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date2nd11" name="date2nd11" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date2nd11)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date2nd11_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="desc2nd0" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.desc2nd0)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status2nd12"><c:forEach items="${page.statusOptions['status2nd12']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date2nd12" name="date2nd12" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date2nd12)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date2nd12_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="desc2nd1" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.desc2nd1)}"/></td>
            </tr>
        </table>

        <table width="80%" border="1" cellspacing="0" cellpadding="2">
            <tr>
                <th colspan="4">3rd trimester</th>
            </tr>
            <tr>
                <td colspan="4">28 weeks</td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd10"><c:forEach items="${page.statusOptions['status3rd10']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd10" name="date3rd10" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd10)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd10_cal" alt=""/></td>
                <td nowrap>home birth consent signed</td>
                <td><input type="text" id="c3rd10" name="c3rd10" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd10)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd11"><c:forEach items="${page.statusOptions['status3rd11']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd11" name="date3rd11" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd11)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd11_cal" alt=""/></td>
                <td nowrap>S/Sx preterm labour</td>
                <td><input type="text" id="c3rd11" name="c3rd11" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd11)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd12"><c:forEach items="${page.statusOptions['status3rd12']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd12" name="date3rd12" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd12)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd12_cal" alt=""/></td>
                <td nowrap>Birth Planning</td>
                <td><input type="text" id="c3rd12" name="c3rd12" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd12)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd13"><c:forEach items="${page.statusOptions['status3rd13']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd13" name="date3rd13" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd13)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd13_cal" alt=""/></td>
                <td nowrap>Optimal Fetal Positioning)</td>
                <td><input type="text" id="c3rd13" name="c3rd13" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd13)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd14"><c:forEach items="${page.statusOptions['status3rd14']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd14" name="date3rd14" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd14)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd14_cal" alt=""/></td>
                <td nowrap>Nutrition review</td>
                <td><input type="text" id="c3rd14" name="c3rd14" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd14)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd15"><c:forEach items="${page.statusOptions['status3rd15']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd15" name="date3rd15" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd15)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd15_cal" alt=""/></td>
                <td nowrap>Kegels/perineal massage</td>
                <td><input type="text" id="c3rd15" name="c3rd15" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd15)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd16"><c:forEach items="${page.statusOptions['status3rd16']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd16" name="date3rd16" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd16)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd16_cal" alt=""/></td>
                <td nowrap>Sibling preparation</td>
                <td><input type="text" id="c3rd16" name="c3rd16" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd16)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd17"><c:forEach items="${page.statusOptions['status3rd17']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd17" name="date3rd17" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd17)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd17_cal" alt=""/></td>
                <td nowrap>Rh Neg  Win Rho given (28 wks)</td>
                <td><input type="text" id="c3rd17" name="c3rd17" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd17)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd18"><c:forEach items="${page.statusOptions['status3rd18']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd18" name="date3rd18" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd18)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd18_cal" alt=""/></td>
                <td nowrap>Iron/anemia information</td>
                <td><input type="text" id="c3rd18" name="c3rd18" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd18)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd19"><c:forEach items="${page.statusOptions['status3rd19']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd19" name="date3rd19" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd19)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd19_cal" alt=""/></td>
                <td nowrap>Hospital - registered</td>
                <td><input type="text" id="c3rd19" name="c3rd19" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd19)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd110"><c:forEach items="${page.statusOptions['status3rd110']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd110" name="date3rd110" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd110)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd110_cal" alt=""/></td>
                <td nowrap>Circumcision info</td>
                <td><input type="text" id="c3rd110" name="c3rd110" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd110)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd111"><c:forEach items="${page.statusOptions['status3rd111']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd111" name="date3rd111" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd111)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd111_cal" alt=""/></td>
                <td nowrap>Blood transfusion info</td>
                <td><input type="text" id="c3rd111" name="c3rd111" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd111)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd112"><c:forEach items="${page.statusOptions['status3rd112']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd112" name="date3rd112" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd112)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd112_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="desc3rd10" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.desc3rd10)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd113"><c:forEach items="${page.statusOptions['status3rd113']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd113" name="date3rd113" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd113)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd113_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="desc3rd11" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.desc3rd11)}"/></td>
            </tr>
        </table>

        <table width="80%" border="1" cellspacing="0" cellpadding="2">
            <tr>
                <td colspan="4">32 - 35 weeks</td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd20"><c:forEach items="${page.statusOptions['status3rd20']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd20" name="date3rd20" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd20)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd20_cal" alt=""/></td>
                <td nowrap>Mother's cordial</td>
                <td><input type="text" id="c3rd20" name="c3rd20" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd20)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd21"><c:forEach items="${page.statusOptions['status3rd21']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd21" name="date3rd21" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd21)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd21_cal" alt=""/></td>
                <td nowrap>GBS</td>
                <td><input type="text" id="c3rd21" name="c3rd21" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd21)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd22"><c:forEach items="${page.statusOptions['status3rd22']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd22" name="date3rd22" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd22)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd22_cal" alt=""/></td>
                <td nowrap>Pain management</td>
                <td><input type="text" id="c3rd22" name="c3rd22" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd22)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd23"><c:forEach items="${page.statusOptions['status3rd23']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd23" name="date3rd23" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd23)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd23_cal" alt=""/></td>
                <td nowrap>Complications - SRM</td>
                <td><input type="text" id="c3rd23" name="c3rd23" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd23)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd24"><c:forEach items="${page.statusOptions['status3rd24']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd24" name="date3rd24" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd24)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd24_cal" alt=""/></td>
                <td nowrap>Breastfeeding</td>
                <td><input type="text" id="c3rd24" name="c3rd24" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd24)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd25"><c:forEach items="${page.statusOptions['status3rd25']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd25" name="date3rd25" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd25)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd25_cal" alt=""/></td>
                <td nowrap>PP preparation / care</td>
                <td><input type="text" id="c3rd25" name="c3rd25" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd25)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd26"><c:forEach items="${page.statusOptions['status3rd26']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd26" name="date3rd26" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd26)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd26_cal" alt=""/></td>
                <td nowrap>Risk of PPD</td>
                <td><input type="text" id="c3rd26" name="c3rd26" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd26)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd27"><c:forEach items="${page.statusOptions['status3rd27']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd27" name="date3rd27" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd27)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd27_cal" alt=""/></td>
                <td nowrap>Home birth - birth papers in chart</td>
                <td><input type="text" id="c3rd27" name="c3rd27" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd27)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd28"><c:forEach items="${page.statusOptions['status3rd28']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd28" name="date3rd28" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd28)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd28_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="desc3rd20" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.desc3rd20)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd29"><c:forEach items="${page.statusOptions['status3rd29']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd29" name="date3rd29" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd29)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd29_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="desc3rd21" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.desc3rd21)}"/></td>
            </tr>
            <tr>
                <td colspan="4">Newborn procedures</td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd2a0"><c:forEach items="${page.statusOptions['status3rd2a0']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd2a0" name="date3rd2a0" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd2a0)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd2a0_cal" alt=""/></td>
                <td>&nbsp;&nbsp;Vit K</td>
                <td><input type="text" id="c3rd2a0" name="c3rd2a0" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd2a0)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd2a1"><c:forEach items="${page.statusOptions['status3rd2a1']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd2a1" name="date3rd2a1" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd2a1)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd2a1_cal" alt=""/></td>
                <td>&nbsp;&nbsp;Eye prophylaxis</td>
                <td><input type="text" id="c3rd2a1" name="c3rd2a1" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd2a1)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd2a2"><c:forEach items="${page.statusOptions['status3rd2a2']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd2a2" name="date3rd2a2" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd2a2)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd2a2_cal" alt=""/></td>
                <td>&nbsp;&nbsp;NB Screen</td>
                <td><input type="text" id="c3rd2a2" name="c3rd2a2" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd2a2)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd2a3"><c:forEach items="${page.statusOptions['status3rd2a3']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd2a3" name="date3rd2a3" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd2a3)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd2a3_cal" alt=""/></td>
                <td>&nbsp;&nbsp;Circumcision</td>
                <td><input type="text" id="c3rd2a3" name="c3rd2a3" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd2a3)}"/></td>
            </tr>
        </table>

        <table width="80%" border="1" cellspacing="0" cellpadding="2">
            <tr>
                <td colspan="4">36 weeks</td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd30"><c:forEach items="${page.statusOptions['status3rd30']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd30" name="date3rd30" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd30)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd30_cal" alt=""/></td>
                <td nowrap>Active mgt 3rd stage</td>
                <td><input type="text" id="c3rd30" name="c3rd30" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd30)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd31"><c:forEach items="${page.statusOptions['status3rd31']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd31" name="date3rd31" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd31)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd31_cal" alt=""/></td>
                <td nowrap>Home birth - home visit</td>
                <td><input type="text" id="c3rd31" name="c3rd31" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd31)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd32"><c:forEach items="${page.statusOptions['status3rd32']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd32" name="date3rd32" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd32)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd32_cal" alt=""/></td>
                <td nowrap>Home birth - supplies checked</td>
                <td><input type="text" id="c3rd32" name="c3rd32" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd32)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd33"><c:forEach items="${page.statusOptions['status3rd33']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd33" name="date3rd33" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd33)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd33_cal" alt=""/></td>
                <td nowrap>Birth preferences review</td>
                <td><input type="text" id="c3rd33" name="c3rd33" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd33)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd34"><c:forEach items="${page.statusOptions['status3rd34']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd34" name="date3rd34" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd34)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd34_cal" alt=""/></td>
                <td nowrap>NB procedures I/C signed</td>
                <td><input type="text" id="c3rd34" name="c3rd34" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd34)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd35"><c:forEach items="${page.statusOptions['status3rd35']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd35" name="date3rd35" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd35)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd35_cal" alt=""/></td>
                <td nowrap>When to call in labour</td>
                <td><input type="text" id="c3rd35" name="c3rd35" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd35)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd36"><c:forEach items="${page.statusOptions['status3rd36']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd36" name="date3rd36" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd36)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd36_cal" alt=""/></td>
                <td nowrap>Chart reviewed / faxed</td>
                <td><input type="text" id="c3rd36" name="c3rd36" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd36)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd37"><c:forEach items="${page.statusOptions['status3rd37']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd37" name="date3rd37" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd37)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd37_cal" alt=""/></td>
                <td nowrap>Review Emergency birth</td>
                <td><input type="text" id="c3rd37" name="c3rd37" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd37)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd38"><c:forEach items="${page.statusOptions['status3rd38']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd38" name="date3rd38" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd38)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd38_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="desc3rd30" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.desc3rd30)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd39"><c:forEach items="${page.statusOptions['status3rd39']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd39" name="date3rd39" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd39)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd39_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="desc3rd31" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.desc3rd31)}"/></td>
            </tr>
        </table>

        <table width="80%" border="1" cellspacing="0" cellpadding="2">
            <tr>
                <td colspan="4">38 - 40 weeks</td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd40"><c:forEach items="${page.statusOptions['status3rd40']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd40" name="date3rd40" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd40)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd40_cal" alt=""/></td>
                <td nowrap>Postdates discussion</td>
                <td><input type="text" id="c3rd40" name="c3rd40" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd40)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd41"><c:forEach items="${page.statusOptions['status3rd41']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd41" name="date3rd41" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd41)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd41_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="desc3rd40" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.desc3rd40)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd42"><c:forEach items="${page.statusOptions['status3rd42']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd42" name="date3rd42" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd42)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd42_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="desc3rd41" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.desc3rd41)}"/></td>
            </tr>
        </table>

        <table width="80%" border="1" cellspacing="0" cellpadding="2">
            <tr>
                <td colspan="4">41+ weeks</td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd50"><c:forEach items="${page.statusOptions['status3rd50']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd50" name="date3rd50" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd50)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd50_cal" alt=""/></td>
                <td nowrap>Sweeps</td>
                <td><input type="text" id="c3rd50" name="c3rd50" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd50)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd51"><c:forEach items="${page.statusOptions['status3rd51']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd51" name="date3rd51" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd51)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd51_cal" alt=""/></td>
                <td nowrap>FM counts</td>
                <td><input type="text" id="c3rd51" name="c3rd51" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd51)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd52"><c:forEach items="${page.statusOptions['status3rd52']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd52" name="date3rd52" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd52)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd52_cal" alt=""/></td>
                <td nowrap>NST scheduled</td>
                <td><input type="text" id="c3rd52" name="c3rd52" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd52)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd53"><c:forEach items="${page.statusOptions['status3rd53']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd53" name="date3rd53" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd53)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd53_cal" alt=""/></td>
                <td nowrap>AFI / U/S scheduled</td>
                <td><input type="text" id="c3rd53" name="c3rd53" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd53)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd54"><c:forEach items="${page.statusOptions['status3rd54']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd54" name="date3rd54" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd54)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd54_cal" alt=""/></td>
                <td nowrap>Induction</td>
                <td><input type="text" id="c3rd54" name="c3rd54" size="40" maxlength="40" value="${carlos:forHtmlAttribute(page.values.c3rd54)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd55"><c:forEach items="${page.statusOptions['status3rd55']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd55" name="date3rd55" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd55)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd55_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="desc3rd50" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.desc3rd50)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="status3rd56"><c:forEach items="${page.statusOptions['status3rd56']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="date3rd56" name="date3rd56" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.date3rd56)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="date3rd56_cal" alt=""/></td>
                <td colspan="2"><input type="text" name="desc3rd51" size="70" maxlength="70" value="${carlos:forHtmlAttribute(page.values.desc3rd51)}"/></td>
            </tr>
        </table>

        <table width="80%" border="1" cellspacing="0" cellpadding="2">
            <tr>
                <th colspan="4">Other</th>
            </tr>
            <tr>
                <td width="20%"><select name="statusOther0"><c:forEach items="${page.statusOptions['statusOther0']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="dateOther0" name="dateOther0" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateOther0)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateOther0_cal" alt=""/></td>
                <td><input type="text" name="descOther0" size="50" maxlength="70" value="${carlos:forHtmlAttribute(page.values.descOther0)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="statusOther1"><c:forEach items="${page.statusOptions['statusOther1']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="dateOther1" name="dateOther1" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateOther1)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateOther1_cal" alt=""/></td>
                <td><input type="text" name="descOther1" size="50" maxlength="70" value="${carlos:forHtmlAttribute(page.values.descOther1)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="statusOther2"><c:forEach items="${page.statusOptions['statusOther2']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="dateOther2" name="dateOther2" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateOther2)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateOther2_cal" alt=""/></td>
                <td><input type="text" name="descOther2" size="50" maxlength="70" value="${carlos:forHtmlAttribute(page.values.descOther2)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="statusOther3"><c:forEach items="${page.statusOptions['statusOther3']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="dateOther3" name="dateOther3" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateOther3)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateOther3_cal" alt=""/></td>
                <td><input type="text" name="descOther3" size="50" maxlength="70" value="${carlos:forHtmlAttribute(page.values.descOther3)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="statusOther4"><c:forEach items="${page.statusOptions['statusOther4']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="dateOther4" name="dateOther4" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateOther4)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateOther4_cal" alt=""/></td>
                <td><input type="text" name="descOther4" size="50" maxlength="70" value="${carlos:forHtmlAttribute(page.values.descOther4)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="statusOther5"><c:forEach items="${page.statusOptions['statusOther5']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="dateOther5" name="dateOther5" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateOther5)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateOther5_cal" alt=""/></td>
                <td><input type="text" name="descOther5" size="50" maxlength="70" value="${carlos:forHtmlAttribute(page.values.descOther5)}"/></td>
            </tr>
            <tr>
                <td width="20%"><select name="statusOther6"><c:forEach items="${page.statusOptions['statusOther6']}" var="opt"><option value="${carlos:forHtmlAttribute(opt.label)}" ${opt.selected ? 'selected' : ''}><carlos:encode value="${opt.label}"/></option></c:forEach></select></td>
                <td nowrap width="10%"><input type="text" id="dateOther6" name="dateOther6" size="10" maxlength="10" value="${carlos:forHtmlAttribute(page.values.dateOther6)}" data-on-dblclick="bcPerinatal.calToday"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateOther6_cal" alt=""/></td>
                <td><input type="text" name="descOther6" size="50" maxlength="70" value="${carlos:forHtmlAttribute(page.values.descOther6)}"/></td>
            </tr>
        </table>

        <table class="Head hidePrint">
            <tr>
                <td align="left">
                    <c:if test="${!page.viewOnly}">
                        <input type="submit" value="${carlos:forHtmlAttribute(btnSave)}"
                               data-on-click="bcPerinatal.save"/>
                        <input type="submit" value="${carlos:forHtmlAttribute(btnSaveExit)}"
                               data-on-click="bcPerinatal.saveExit"/>
                    </c:if>
                    <input type="submit" value="${carlos:forHtmlAttribute(btnExit)}"
                           data-on-click="bcPerinatal.exit"/>
                    <input type="button" value="${carlos:forHtmlAttribute(btnPrint)}"
                           data-on-click="bcPerinatal.print"/>
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>
