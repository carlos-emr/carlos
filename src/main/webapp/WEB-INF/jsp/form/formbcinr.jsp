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
        <title>INR</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/bcArStyle.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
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
    @oscar.formDB Table="formBCINR"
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
        <input type="hidden" name="form_class" value="BCINR"/>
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

        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr>
                <td width="50%" valign="top">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <th><font size="+2"><fmt:message key="form.bcINR.title"/></font></th>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="1">
                        <tr>
                            <td><fmt:message key="form.bcINR.givenName"/> <input type="text" name="c_givenName"
                                                   size="12" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values.c_givenName)}"/>
                                <fmt:message key="form.bcINR.surname"/> <input type="text" name="c_surname" size="12"
                                                maxlength="30"
                                                value="${carlos:forHtmlAttribute(page.values.c_surname)}"/> <br/>
                                <fmt:message key="form.bcINR.phone1"/> <input type="text" name="c_phone1" size="20"
                                                 maxlength="40"
                                                 value="${carlos:forHtmlAttribute(page.values.c_phone1)}"/> <br/>
                                <fmt:message key="form.bcINR.phone2"/> <input type="text" name="c_phone2" size="20"
                                                 maxlength="40"
                                                 value="${carlos:forHtmlAttribute(page.values.c_phone2)}"/> <br/>
                                <fmt:message key="form.bcINR.phone3"/> <input type="text" name="c_phone3" size="20"
                                                 maxlength="20"
                                                 value="${carlos:forHtmlAttribute(page.values.c_phone3)}"/> <br/>
                                <b><font size="+1"><fmt:message key="form.bcINR.indication"/></font></b> <input type="text"
                                                                                 name="indication" size="20"
                                                                                 maxlength="30"
                                                                                 value="${carlos:forHtmlAttribute(page.values.indication)}"/>
                                <br/>
                                <fmt:message key="form.bcINR.targetInrRange"/><br>
                                <input type="checkbox" name="targetINR1" ${page.checked('targetINR1')}/> 2.0-3.0 &nbsp;&nbsp;
                                <input type="checkbox" name="targetINR2" ${page.checked('targetINR2')}/> 2.5-3.5 &nbsp;&nbsp;
                                <input type="checkbox" name="targetINR3" ${page.checked('targetINR3')}/> <fmt:message key="form.bcINR.other"/>
                                <input type="text" name="targetINROther" size="6" maxlength="30"
                                       value="${carlos:forHtmlAttribute(page.values.targetINROther)}"/> <br/>
                                <fmt:message key="form.bcINR.duration"/>
                                <input type="checkbox" name="duration1" ${page.checked('duration1')}/> <fmt:message key="form.bcINR.duration3Months"/> &nbsp;&nbsp;
                                <input type="checkbox" name="duration2" ${page.checked('duration2')}/> <fmt:message key="form.bcINR.durationLifelong"/> &nbsp;&nbsp;
                                <input type="checkbox" name="duration3" ${page.checked('duration3')}/> <fmt:message key="form.bcINR.other"/>
                                <input type="text" name="durationOther" size="10" maxlength="30"
                                       value="${carlos:forHtmlAttribute(page.values.durationOther)}"/> <br/>
                                <fmt:message key="form.bcINR.dateStarted"/>
                                <input type="text" name="dateStart" id="dateStart" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values.dateStart)}"/>
                                <img src="${pageContext.request.contextPath}/images/cal.gif" id="dateStart_cal" alt=""/>
                                <br/>
                                <fmt:message key="form.bcINR.coumadinStrengthOnHand"/>
                                <input type="text" name="coumadin" size="20" maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.values.coumadin)}"/>
                                <br/>
                                <fmt:message key="form.bcINR.otherAnticoagulant"/>
                                <input type="text" name="anticoagulant" size="20" maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.values.anticoagulant)}"/> <br/>
                                <fmt:message key="form.bcINR.tabletStrengths"/> <br/>
                                1-pink &nbsp; 2-lavender &nbsp; 2.5-green &nbsp; 3-tan &nbsp;
                                4-blue &nbsp; <br/>
                                5-peach &nbsp; 6-teal &nbsp; 7-yellow &nbsp; 10-white
                            </td>
                        </tr>
                    </table>

                </td>
                <td valign="top">

                    <table width="100%" border="1" cellspacing="0" cellpadding="2">
                        <tr>
                            <th valign="top" colspan="2"><fmt:message key="form.bcINR.dosageAdjustmentsForWarfarin"/>
                                <fmt:message key="form.bcINR.maintenanceTargetInr"/>
                            </th>
                        </tr>
                        <tr>
                            <th width="20%">INR</th>
                            <th><fmt:message key="form.bcINR.dosageAdjustment"/></th>
                        </tr>
                        <tr>
                            <td>&nbsp; &lt; 1.5</td>
                            <td><fmt:message key="form.bcINR.increase20"/></td>
                        </tr>
                        <tr>
                            <td>&nbsp; 1.5 - 1.9</td>
                            <td><fmt:message key="form.bcINR.increase10"/></td>
                        </tr>
                        <tr>
                            <td>&nbsp; 2.0 - 3.0</td>
                            <td><fmt:message key="form.bcINR.noChange"/></td>
                        </tr>
                        <tr>
                            <td>&nbsp; 3.1 - 3.9</td>
                            <td><fmt:message key="form.bcINR.noChangeRecheckOneWeek"/><br/>
                                <fmt:message key="form.bcINR.decrease10to20"/>
                            </td>
                        </tr>
                        <tr>
                            <td>&nbsp; 4.0 - 5.0</td>
                            <td><fmt:message key="form.bcINR.omitOneDose"/></td>
                        </tr>
                        <tr>
                            <td>&nbsp; &gt; 5.0</td>
                            <td><fmt:message key="form.bcINR.see"/> <br/>
                                <a href="http://www.healthservices.gov.bc.ca/msp/protoguides/gps/overanticoag.pdf"
                                   data-on-click="bcPerinatal.popup">
                                    http://www.healthservices.gov.bc.ca/msp/<br/>
                                    protoguides/gps/overanticoag.pdf</a></td>
                        </tr>
                        <tr>
                            <td colspan="2"><fmt:message key="form.bcINR.note"/></td>
                        </tr>
                    </table>

                </td>
            </tr>
        </table>

        <center>
            <table width="80%" border="1" cellspacing="0" cellpadding="1">
                <tr>
                    <th><fmt:message key="form.bcINR.date"/></th>
                    <th>INR</th>
                    <th><fmt:message key="form.bcINR.wasOn"/></th>
                    <th><fmt:message key="form.bcINR.changeTo"/></th>
                    <th><fmt:message key="form.bcINR.repeat"/></th>
                    <th><fmt:message key="form.bcINR.notified"/></th>
                    <th><fmt:message key="form.bcINR.bill"/></th>
                </tr>

                <c:forEach items="${page.inrRows}" var="row">
                    <tr align="center" style="${row.highlighted ? 'background-color: pink;' : ''}">
                        <td><input type="text"
                                   name="date${carlos:forHtmlAttribute(row.rowNumber)}"
                                   id="date${carlos:forHtmlAttribute(row.rowNumber)}"
                                   class="spe"
                                   data-on-dblclick="bcPerinatal.calToday"
                                   size="10" maxlength="10"
                                   value="${carlos:forHtmlAttribute(row.labDate)}"
                                   readonly="readonly"/>
                            <img src="${pageContext.request.contextPath}/images/cal.gif"
                                 id="date${carlos:forHtmlAttribute(row.rowNumber)}_cal" alt=""/></td>
                        <td><input type="text"
                                   name="inr${carlos:forHtmlAttribute(row.rowNumber)}"
                                   style="width: 100%"
                                   size="6" maxlength="6"
                                   value="${carlos:forHtmlAttribute(row.inr)}"/></td>
                        <td><input type="text"
                                   name="wason${carlos:forHtmlAttribute(row.rowNumber)}"
                                   style="width: 100%"
                                   size="10" maxlength="20"
                                   value="${carlos:forHtmlAttribute(row.wasOn)}"/></td>
                        <td><input type="text"
                                   name="changeto${carlos:forHtmlAttribute(row.rowNumber)}"
                                   style="width: 100%"
                                   size="10" maxlength="20"
                                   value="${carlos:forHtmlAttribute(row.changeTo)}"/></td>
                        <td><input type="text"
                                   name="repeat${carlos:forHtmlAttribute(row.rowNumber)}"
                                   id="repeat${carlos:forHtmlAttribute(row.rowNumber)}"
                                   size="10" maxlength="10"
                                   value="${carlos:forHtmlAttribute(row.repeatDate)}"/>
                            <img src="${pageContext.request.contextPath}/images/cal.gif"
                                 id="repeat${carlos:forHtmlAttribute(row.rowNumber)}_cal" alt=""/></td>
                        <td><input type="checkbox"
                                   name="notified${carlos:forHtmlAttribute(row.rowNumber)}"
                                   ${row.notifiedChecked ? 'checked' : ''}/></td>
                        <td><input type="text"
                                   name="bill${carlos:forHtmlAttribute(row.rowNumber)}"
                                   style="width: 100%"
                                   size="10" maxlength="20"
                                   value="${carlos:forHtmlAttribute(row.bill)}"/></td>
                    </tr>
                </c:forEach>
            </table>
        </center>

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
    <br>
    <br>
    <br>
    <br>
    <br>
    <br>
    </body>
</html>
