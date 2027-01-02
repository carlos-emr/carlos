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
<fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
<fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
<fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDatePrefix"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key='form.bcnewborn.title'/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    <carlos:stylesheet href="/form/${page.viewOnly ? 'bcArStyleView.css' : 'bcArStyle.css'}"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/formTicks.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcNewborn.js" defer="defer"/>
    </head>
    <body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1">

    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
              data-start="bcNewborn"
              data-settings="${carlos:forJsonAttribute(page.settings)}"
              data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
              data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
              data-msg-invalid-date-prefix="${carlos:forHtmlAttribute(msgInvalidDatePrefix)}">

    <input type="hidden" name="commonField" value="ar2_"/>
        <input type="hidden" name="c_lastVisited" value="pg2"/>
        <input type="hidden" name="demographic_no"
               value="${carlos:forHtmlAttribute(page.values.getOrDefault('demographic_no', '0'))}"/>
        <input type="hidden" name="formCreated"
               value="${carlos:forHtmlAttribute(page.values['formCreated'])}"/>
        <input type="hidden" name="form_class" value="BCNewBorn"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
        
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head" class="hidePrint">
            <tr>
                <td align="left">
                    <c:if test="${not page.viewOnly}"> <input type="submit" value="<fmt:message key='global.save'/>"
                              data-on-click="bcNewborn.save"/> <input type="submit"
                                                                             value="<fmt:message key='global.saveExit'/>"
                                                                             data-on-click="bcNewborn.saveExit"/> </c:if> <input type="submit" value="<fmt:message key='global.btnExit'/>"
                          data-on-click="bcNewborn.exit"/> <input type="submit"
                                                                         value="<fmt:message key='global.btnPrint'/>"
                                                                         data-on-click="bcNewborn.print"/></td>
                <c:if test="${not page.viewOnly}">

                <td align="right"></td>
                <td align="right"><b>Edit:</b> <a
                        href="form/formbcnewbornpg1?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}">Part1</a>
                    | Part2 <font size=-2>(pg.1)</font> | <a
                            href="form/formbcnewbornpg3?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}">Part2
                        <font size=-2>(pg.2)</font></a> |
                </td>
                </c:if>
            </tr>
        </table>


        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="60%">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <th><c:if test="${page.viewOnly}"><font color="yellow"><fmt:message key="form.bcnewborn.viewPage"/> </font></c:if>
                                <fmt:message key='form.bcnewborn.recordTitlePart2'/>
                            </th>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td style="width: 15%; white-space: nowrap"><fmt:message key='form.bcnewborn.dateDone'/><br>
                                &nbsp;&nbsp;&nbsp;dd/mm/yyyy
                            </td>
                            <td rowspan="2" valign="bottom"><input type="checkbox"
                                                                   name="ar2_9Test1"
                                    ${page.checked('ar2_9Test1')} @oscar.formDB
                                                                   dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.dateDoneDetail'/> &nbsp;
                                <input
                                        type="checkbox" name="ar2_9Test1a"
                                        ${page.checked('ar2_9Test1a')} @oscar.formDB
                                        dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.deferred'/> &nbsp;&nbsp; <fmt:message key='form.bcnewborn.time'/>: <input
                                        type="text" name="ar2_9Test1Time" size="5" maxlength="5"
                                        value="${carlos:forHtmlAttribute(page.values['ar2_9Test1Time'])}"
                                        @oscar.formDB dbType="time"/></td>
                        </tr>
                        <tr>
                            <td nowrap><input type="text" name="ar2_9Date1"
                                              id="ar2_9Date1" size="8" maxlength="10"
                                              value="${carlos:forHtmlAttribute(page.values['ar2_9Date1'])}" @oscar.formDB
                                              dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_9Date1_cal" data-calendar-field="ar2_9Date1" alt="">
                            </td>
                        </tr>
                        <tr>
                            <td nowrap><input type="text" name="ar2_9Date2"
                                              id="ar2_9Date2" size="8" maxlength="10"
                                              value="${carlos:forHtmlAttribute(page.values['ar2_9Date2'])}" @oscar.formDB
                                              dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_9Date2_cal" data-calendar-field="ar2_9Date2" alt="">
                            </td>
                            <td><input type="checkbox" name="ar2_9Test2"
                                    ${page.checked('ar2_9Test2')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.positiveMaternalHbsAgStatus'/>
                            </td>
                        </tr>
                        <tr>
                            <td nowrap><input type="text" name="ar2_9Date3"
                                              id="ar2_9Date3" size="8" maxlength="10"
                                              value="${carlos:forHtmlAttribute(page.values['ar2_9Date3'])}" @oscar.formDB
                                              dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_9Date3_cal" data-calendar-field="ar2_9Date3" alt="">
                            </td>
                            <td>&nbsp;&nbsp;&nbsp;<input type="checkbox" name="ar2_9Test3"
                                    ${page.checked('ar2_9Test3')} @oscar.formDB
                                                         dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.hbigGiven'/>
                            </td>
                        </tr>
                        <tr>
                            <td nowrap><input type="text" name="ar2_9Date4"
                                              id="ar2_9Date4" size="8" maxlength="10"
                                              value="${carlos:forHtmlAttribute(page.values['ar2_9Date4'])}" @oscar.formDB
                                              dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_9Date4_cal" data-calendar-field="ar2_9Date4" alt="">
                            </td>
                            <td>&nbsp;&nbsp;&nbsp;<input type="checkbox" name="ar2_9Test4"
                                    ${page.checked('ar2_9Test4')} @oscar.formDB
                                                         dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.hepatitisBVaccineGiven'/>
                            </td>
                        </tr>
                        <tr>
                            <td nowrap><input type="text" name="ar2_9Date5"
                                              id="ar2_9Date5" size="8" maxlength="10"
                                              value="${carlos:forHtmlAttribute(page.values['ar2_9Date5'])}" @oscar.formDB
                                              dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_9Date5_cal" data-calendar-field="ar2_9Date5" alt="">
                            </td>
                            <td><input type="checkbox" name="ar2_9Test5"
                                    ${page.checked('ar2_9Test5')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.positiveMaternalHivStatus'/>
                            </td>
                        </tr>
                        <tr>
                            <td nowrap><input type="text" name="ar2_9Date6"
                                              id="ar2_9Date6" size="8" maxlength="10"
                                              value="${carlos:forHtmlAttribute(page.values['ar2_9Date6'])}" @oscar.formDB
                                              dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_9Date6_cal" data-calendar-field="ar2_9Date6" alt="">
                            </td>
                            <td><input type="checkbox" name="ar2_9Test6"
                                    ${page.checked('ar2_9Test6')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.other'/>
                        </tr>
                    </table>


                </td>
                <td>

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="55%"><fmt:message key='form.bcnewborn.hospitalName'/><br>
                                <input type="text" name="c_hospitalName" style="width: 100%"
                                       size="30" maxlength="80"
                                       value="${carlos:forHtmlAttribute(page.values['c_hospitalName'])}"/></td>
                            <td><fmt:message key='form.bcnewborn.date'/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_formDate_cal" data-calendar-field="pg2_formDate" alt="">
                                <c:if test="${page.syncRequired}"><b><a href="#" data-on-click="bcNewborn.syncDemo"><font color="red">Synchronize</font></a></b></c:if>
                                <br>
                                <%-- A cleared date is SQL NULL and absent from props on reload. Keep it empty; falling back to page one's
                                     date would fill it again and the next Save would store the substituted date. --%>
                                <input type="text" name="pg2_formDate" id="pg2_formDate"
                                       style="width: 100%" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg2_formDate'])}" @oscar.formDB
                                       dbType="date"/></td>
                        </tr>
                        <tr>
                            <td width="55%"><fmt:message key='form.bcnewborn.surname'/><br>
                                <input type="text" name="c_surname" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_surname'])}"/>
                            </td>
                            <td><fmt:message key='form.bcnewborn.givenName'/><br>
                                <input type="text" name="c_givenName" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_givenName'])}"/>
                            </td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.address'/><br>
                                <input type="text" name="c_address" style="width: 100%" size="50"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_address'])}"/>
                                <input type="text" name="c_city" style="width: 100%" size="50"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_city'])}"/>
                                <input type="text" name="c_province" size="18" maxlength="50"
                                       value="${carlos:forHtmlAttribute(page.values['c_province'])}"/> <input
                                        type="text" name="c_postal" size="7" maxlength="8"
                                        value="${carlos:forHtmlAttribute(page.values['c_postal'])}"/></td>
                            <td valign="top"><fmt:message key='form.bcnewborn.phoneNumber'/><br>
                                <input type="text" name="c_phone" style="width: 100%" size="60"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phone'])}"/>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2"><span class="small9"><fmt:message key='form.bcnewborn.physicianMidwifeName'/></span><br>
                                <input type="text" name="c_phyMid" style="width: 100%" size="30"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phyMid'])}"/>
                            </td>
                        </tr>
                    </table>

                </td>
            </tr>
        </table>


        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="10%"><B>10.</B> Date</td>
                <td width="80%"><B><fmt:message key='form.bcnewborn.problemList'/></B></td>
                <td><span class="small8"><fmt:message key='form.bcnewborn.date'/> RESOLVED</span></td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="ar2_10Date1"
                                  id="ar2_10Date1" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['ar2_10Date1'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_10Date1_cal" data-calendar-field="ar2_10Date1" alt="">
                </td>
                <td><input type="text" name="ar2_10List1" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['ar2_10List1'])}" @oscar.formDB/>
                </td>
                <td nowrap><input type="text" name="ar2_10DateRes1"
                                  id="ar2_10DateRes1" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['ar2_10DateRes1'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                       id="ar2_10DateRes1_cal" data-calendar-field="ar2_10DateRes1" alt=""></td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="ar2_10Date2"
                                  id="ar2_10Date2" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['ar2_10Date2'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_10Date2_cal" data-calendar-field="ar2_10Date2" alt="">
                </td>
                <td><input type="text" name="ar2_10List2" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['ar2_10List2'])}" @oscar.formDB/>
                </td>
                <td nowrap><input type="text" name="ar2_10DateRes2"
                                  id="ar2_10DateRes2" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['ar2_10DateRes2'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                       id="ar2_10DateRes2_cal" data-calendar-field="ar2_10DateRes2" alt=""></td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="ar2_10Date3"
                                  id="ar2_10Date3" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['ar2_10Date3'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_10Date3_cal" data-calendar-field="ar2_10Date3" alt="">
                </td>
                <td><input type="text" name="ar2_10List3" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['ar2_10List3'])}" @oscar.formDB/>
                </td>
                <td nowrap><input type="text" name="ar2_10DateRes3"
                                  id="ar2_10DateRes3" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['ar2_10DateRes3'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                       id="ar2_10DateRes3_cal" data-calendar-field="ar2_10DateRes3" alt=""></td>
            </tr>
        </table>

        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="10%"><B>11.</B> Date</td>
                <td><B><fmt:message key='form.bcnewborn.progressNotes'/></B></td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg2_11Date1"
                                  id="pg2_11Date1" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg2_11Date1'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_11Date1_cal" data-calendar-field="pg2_11Date1" alt="">
                </td>
                <td><input type="text" name="pg2_11List1" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['pg2_11List1'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg2_11Date2"
                                  id="pg2_11Date2" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg2_11Date2'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_11Date2_cal" data-calendar-field="pg2_11Date2" alt="">
                </td>
                <td><input type="text" name="pg2_11List2" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['pg2_11List2'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg2_11Date3"
                                  id="pg2_11Date3" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg2_11Date3'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_11Date3_cal" data-calendar-field="pg2_11Date3" alt="">
                </td>
                <td><input type="text" name="pg2_11List3" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['pg2_11List3'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg2_11Date4"
                                  id="pg2_11Date4" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg2_11Date4'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_11Date4_cal" data-calendar-field="pg2_11Date4" alt="">
                </td>
                <td><input type="text" name="pg2_11List4" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['pg2_11List4'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg2_11Date5"
                                  id="pg2_11Date5" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg2_11Date5'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_11Date5_cal" data-calendar-field="pg2_11Date5" alt="">
                </td>
                <td><input type="text" name="pg2_11List5" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['pg2_11List5'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg2_11Date6"
                                  id="pg2_11Date6" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg2_11Date6'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_11Date6_cal" data-calendar-field="pg2_11Date6" alt="">
                </td>
                <td><input type="text" name="pg2_11List6" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['pg2_11List6'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg2_11Date7"
                                  id="pg2_11Date7" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg2_11Date7'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_11Date7_cal" data-calendar-field="pg2_11Date7" alt="">
                </td>
                <td><input type="text" name="pg2_11List7" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['pg2_11List7'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg2_11Date8"
                                  id="pg2_11Date8" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg2_11Date8'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_11Date8_cal" data-calendar-field="pg2_11Date8" alt="">
                </td>
                <td><input type="text" name="pg2_11List8" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['pg2_11List8'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg2_11Date9"
                                  id="pg2_11Date9" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg2_11Date9'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_11Date9_cal" data-calendar-field="pg2_11Date9" alt="">
                </td>
                <td><input type="text" name="pg2_11List9" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['pg2_11List9'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg2_11Date10"
                                  id="pg2_11Date10" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg2_11Date10'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_11Date10_cal" data-calendar-field="pg2_11Date10" alt="">
                </td>
                <td><input type="text" name="pg2_11List10" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['pg2_11List10'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg2_11Date11"
                                  id="pg2_11Date11" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg2_11Date11'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_11Date11_cal" data-calendar-field="pg2_11Date11" alt="">
                </td>
                <td><input type="text" name="pg2_11List11" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['pg2_11List11'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg2_11Date12"
                                  id="pg2_11Date12" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg2_11Date12'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_11Date12_cal" data-calendar-field="pg2_11Date12" alt="">
                </td>
                <td><input type="text" name="pg2_11List12" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['pg2_11List12'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg2_11Date13"
                                  id="pg2_11Date13" size="8" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg2_11Date13'])}" @oscar.formDB
                                  dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_11Date13_cal" data-calendar-field="pg2_11Date13" alt="">
                </td>
                <td><input type="text" name="pg2_11List13" style="width: 100%"
                           size="90" maxlength="200"
                           value="${carlos:forHtmlAttribute(page.values['pg2_11List13'])}" @oscar.formDB/>
                </td>
            </tr>
        </table>

        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr>
                <td width="10%"><B>12.</B> Date</td>
                <td width="12%" nowrap><B><fmt:message key='form.bcnewborn.circumcision'/></B> <input
                        type="checkbox" name="ar2_12Done"
                        ${page.checked('ar2_12Done')} @oscar.formDB
                        dbType="tinyint(1)"/></td>
                <td colspan="3%"><fmt:message key='form.bcnewborn.done'/></td>
            </tr>
            <tr>
                <td colspan="2%"><input type="text" name="ar2_12Date"
                                        id="ar2_12Date" size="8" maxlength="10"
                                        value="${carlos:forHtmlAttribute(page.values['ar2_12Date'])}" @oscar.formDB
                                        dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_12Date_cal" data-calendar-field="ar2_12Date" alt="">
                </td>
                <td width="22%" nowrap><span class="small8"><fmt:message key='form.bcnewborn.method'/></span> <input
                        type="text" name="ar2_12Method" size="20" maxlength="30"
                        value="${carlos:forHtmlAttribute(page.values['ar2_12Method'])}" @oscar.formDB/>
                </td>
                <td width="28%" nowrap><span class="small8"><fmt:message key='form.bcnewborn.analgesiaUsed'/></span> <input type="text" name="ar2_12Analg" size="20" maxlength="30"
                               value="${carlos:forHtmlAttribute(page.values['ar2_12Analg'])}" @oscar.formDB/>
                </td>
                <td nowrap><span class="small8"><fmt:message key='form.bcnewborn.signature'/> <input
                        type="text" name="ar2_12Signature" size="20" maxlength="60"
                        value="${carlos:forHtmlAttribute(page.values['ar2_12Signature'])}"
                        @oscar.formDB/> MD</span></td>
            </tr>
        </table>


        <table class="small9" width="100%" border="1" cellspacing="0"
               cellpadding="0">
            <tr>
                <td width="60%" rowspan="3" valign="top">

                    <table class="small8" width="100%" border="1" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <td colspan="4">

                                <table class="small9" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td width="40%"><B>13. <fmt:message key='form.bcnewborn.dischargeExamination'/></B><br>
                                            Date <input type="text" name="ar2_13ExamDate" id="ar2_13ExamDate"
                                                        size="10" maxlength="10"
                                                        value="${carlos:forHtmlAttribute(page.values['ar2_13ExamDate'])}"
                                                        @oscar.formDB dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                                           id="ar2_13ExamDate_cal" data-calendar-field="ar2_13ExamDate" alt=""></td>
                                        <td width="18%" nowrap><fmt:message key='form.bcnewborn.weight'/><br>
                                            <input type="text" name="ar2_13Weight" size="6" maxlength="6"
                                                   value="${carlos:forHtmlAttribute(page.values['ar2_13Weight'])}"
                                                   @oscar.formDB/>g
                                        </td>
                                        <td><fmt:message key='form.bcnewborn.headCircumference'/><br>
                                            <input type="text" name="ar2_13HeadLen" size="6" maxlength="6"
                                                   value="${carlos:forHtmlAttribute(page.values['ar2_13HeadLen'])}"
                                                   @oscar.formDB/>cm
                                        </td>
                                    </tr>
                                </table>


                            </td>
                        </tr>
                        <tr>
                            <td style="width: 20%"><fmt:message key='form.bcnewborn.generalAppearance'/></td>
                            <td width="8%"><fmt:message key='form.bcnewborn.normal'/><br>
                                <input type="checkbox" name="ar2_13Normal1"
                                        ${page.checked('ar2_13Normal1')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td width="10%"><fmt:message key='form.bcnewborn.abnormal'/><br>
                                <input type="checkbox" name="ar2_13Abnormal1"
                                        ${page.checked('ar2_13Abnormal1')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><fmt:message key='form.bcnewborn.comments'/><br>
                                <input type="text" name="ar2_13Comment1" style="width: 100%"
                                       size="40" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_13Comment1'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.skin'/></td>
                            <td><input type="checkbox" name="ar2_13Normal2"
                                    ${page.checked('ar2_13Normal2')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="ar2_13Abnormal2"
                                    ${page.checked('ar2_13Abnormal2')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="text" name="ar2_13Comment2"
                                       style="width: 100%" size="40" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_13Comment2'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.head'/></td>
                            <td><input type="checkbox" name="ar2_13Normal3"
                                    ${page.checked('ar2_13Normal3')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="ar2_13Abnormal3"
                                    ${page.checked('ar2_13Abnormal3')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="text" name="ar2_13Comment3"
                                       style="width: 100%" size="40" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_13Comment3'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.eent'/></td>
                            <td><input type="checkbox" name="ar2_13Normal4"
                                    ${page.checked('ar2_13Normal4')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="ar2_13Abnormal4"
                                    ${page.checked('ar2_13Abnormal4')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="text" name="ar2_13Comment4"
                                       style="width: 100%" size="40" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_13Comment4'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.respiratory'/></td>
                            <td><input type="checkbox" name="ar2_13Normal5"
                                    ${page.checked('ar2_13Normal5')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="ar2_13Abnormal5"
                                    ${page.checked('ar2_13Abnormal5')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="text" name="ar2_13Comment5"
                                       style="width: 100%" size="40" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_13Comment5'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.cvs'/></td>
                            <td><input type="checkbox" name="ar2_13Normal6"
                                    ${page.checked('ar2_13Normal6')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="ar2_13Abnormal6"
                                    ${page.checked('ar2_13Abnormal6')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="text" name="ar2_13Comment6"
                                       style="width: 100%" size="40" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_13Comment6'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.abdomen'/></td>
                            <td><input type="checkbox" name="ar2_13Normal7"
                                    ${page.checked('ar2_13Normal7')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="ar2_13Abnormal7"
                                    ${page.checked('ar2_13Abnormal7')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="text" name="ar2_13Comment7"
                                       style="width: 100%" size="40" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_13Comment7'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.umbilicalCord'/></td>
                            <td><input type="checkbox" name="ar2_13Normal8"
                                    ${page.checked('ar2_13Normal8')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="ar2_13Abnormal8"
                                    ${page.checked('ar2_13Abnormal8')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="text" name="ar2_13Comment8"
                                       style="width: 100%" size="40" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_13Comment8'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.genitorectal'/></td>
                            <td><input type="checkbox" name="ar2_13Normal9"
                                    ${page.checked('ar2_13Normal9')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="ar2_13Abnormal9"
                                    ${page.checked('ar2_13Abnormal9')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="text" name="ar2_13Comment9"
                                       style="width: 100%" size="40" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_13Comment9'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.musculoskeletal'/></td>
                            <td><input type="checkbox" name="ar2_13Normal10"
                                    ${page.checked('ar2_13Normal10')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="ar2_13Abnormal10"
                                    ${page.checked('ar2_13Abnormal10')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="text" name="ar2_13Comment10"
                                       style="width: 100%" size="40" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_13Comment10'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.neurological'/></td>
                            <td><input type="checkbox" name="ar2_13Normal11"
                                    ${page.checked('ar2_13Normal11')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="ar2_13Abnormal11"
                                    ${page.checked('ar2_13Abnormal11')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="text" name="ar2_13Comment11"
                                       style="width: 100%" size="40" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_13Comment11'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.examOther'/></td>
                            <td><input type="checkbox" name="ar2_13Normal12"
                                    ${page.checked('ar2_13Normal12')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="ar2_13Abnormal12"
                                    ${page.checked('ar2_13Abnormal12')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="text" name="ar2_13Comment12"
                                       style="width: 100%" size="40" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_13Comment12'])}"
                                       @oscar.formDB/></td>
                        </tr>
                    </table>

                </td>
                <td colspan="2"><B>14. <fmt:message key='form.bcnewborn.statusAtDischarge'/></B> <textarea
                        name="ar2_14" style="width: 100%" cols="30" rows="3" @oscar.formDB
                        dbType="varchar(255)"><carlos:encode value="${page.values['ar2_14']}"/></textarea>
                </td>
            </tr>
            <tr>
                <td colspan="2"><fmt:message key='form.bcnewborn.problemsRequiringFollowup'/><br>
                    <textarea name="ar2_14Problem" style="width: 100%" cols="30" rows="3"
                              @oscar.formDB
                              dbType="varchar(255)"><carlos:encode value="${page.values['ar2_14Problem']}"/></textarea>
                    <fmt:message key='form.bcnewborn.feeding'/>: <input type="checkbox" name="ar2_14Breast"
                            ${page.checked('ar2_14Breast')} @oscar.formDB
                                    dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.breast'/>&nbsp;&nbsp;&nbsp; <input
                            type="checkbox" name="ar2_14VitD"
                            ${page.checked('ar2_14VitD')} @oscar.formDB
                            dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.vitD'/><br>
                    &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;
                    <input type="checkbox" name="ar2_14Formula"
                            ${page.checked('ar2_14Formula')} @oscar.formDB
                           dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.formula'/>
                </td>
            </tr>
            <tr>
                <td width="12%"><B>15. <fmt:message key='form.bcnewborn.discharged'/></B><br>
                    <input type="checkbox" name="ar2_15Home"
                            ${page.checked('ar2_15Home')} @oscar.formDB
                           dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.home'/><br>
                    <input type="checkbox" name="ar2_15Adoption"
                            ${page.checked('ar2_15Adoption')} @oscar.formDB
                           dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.adoption'/><br>
                    <input type="checkbox" name="ar2_15Foster"
                            ${page.checked('ar2_15Foster')} @oscar.formDB
                           dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.fosterHome'/><br>
                    <input type="checkbox" name="ar2_15OtherHosp"
                            ${page.checked('ar2_15OtherHosp')} @oscar.formDB
                           dbType="tinyint(1)"/> <span class="small8"><fmt:message key='form.bcnewborn.otherHospital'/></span><br>
                    &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;<I>(specify)</I><br>
                    <textarea name="ar2_15OtherHospSpec" style="width: 100%" cols="15"
                              rows="2" @oscar.formDB
                              dbType="varchar(200)"><carlos:encode value="${page.values['ar2_15OtherHospSpec']}"/></textarea>
                </td>
                <td>

                    <table class="small8" width="100%" border="0" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <td colspan="2"><B>16. <fmt:message key='form.bcnewborn.followUpBy'/></B></td>
                            <td><I>(when?)</I></td>
                        </tr>
                        <tr>
                            <td width="2%"><input type="checkbox" name="ar2_16FamPhy"
                                    ${page.checked('ar2_16FamPhy')} @oscar.formDB
                                                  dbType="tinyint(1)"/></td>
                            <td width="60%"><fmt:message key='form.bcnewborn.familyPhysician'/></td>
                            <td><input type="text" name="ar2_16FamPhyWhen" size="10"
                                       maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_16FamPhyWhen'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="ar2_16Midwife"
                                    ${page.checked('ar2_16Midwife')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><fmt:message key='form.bcnewborn.midwife'/></td>
                            <td><input type="text" name="ar2_16MidwifeWhen" size="10"
                                       maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_16MidwifeWhen'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="ar2_16Pediat"
                                    ${page.checked('ar2_16Pediat')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><fmt:message key='form.bcnewborn.pediatrician'/></td>
                            <td><input type="text" name="ar2_16PediatWhen" size="10"
                                       maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_16PediatWhen'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="ar2_16OtherConsul"
                                    ${page.checked('ar2_16OtherConsul')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><fmt:message key='form.bcnewborn.otherConsultant'/></td>
                            <td><input type="text" name="ar2_16OtherConsulWhen" size="10"
                                       maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_16OtherConsulWhen'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="ar2_16ComNurse"
                                    ${page.checked('ar2_16ComNurse')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><fmt:message key='form.bcnewborn.communityHealthNurse'/></td>
                            <td><input type="text" name="ar2_16ComNurseWhen" size="10"
                                       maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_16ComNurseWhen'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="ar2_16Ministry"
                                    ${page.checked('ar2_16Ministry')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><fmt:message key='form.bcnewborn.ministryFor'/></td>
                            <td><input type="text" name="ar2_16MinistryWhen" size="10"
                                       maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_16MinistryWhen'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td></td>
                            <td colspan="2"><fmt:message key='form.bcnewborn.childrenAndFamilyDevelopment'/></td>
                        </tr>
                    </table>


                </td>
            </tr>
        </table>


        <table class="small9" width="100%" border="1" cellspacing="0"
               cellpadding="0">
            <tr>
                <td width="20%"><fmt:message key='form.bcnewborn.hlth'/></td>
                <td width="40%"><fmt:message key='form.bcnewborn.signature'/><br>
                    <input type="text" name="pg2_Signature" size="30" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_Signature'])}" @oscar.formDB/>
                    <fmt:message key='form.bcnewborn.mdRm'/>
                </td>
                <td><input type="checkbox" name="ar2_NeoDeath"
                        ${page.checked('ar2_NeoDeath')} @oscar.formDB
                           dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.neonatalDeath'/> &nbsp;&nbsp;&nbsp; <input
                        type="checkbox" name="ar2_Autopsy"
                        ${page.checked('ar2_Autopsy')} @oscar.formDB
                        dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.autopsyPerformed'/>
                </td>
            </tr>
        </table>


        <table class="Head" class="hidePrint">
            <tr>
                <td align="left">
                    <c:if test="${not page.viewOnly}"> <input type="submit" value="<fmt:message key='global.save'/>"
                              data-on-click="bcNewborn.save"/> <input type="submit"
                                                                             value="<fmt:message key='global.saveExit'/>"
                                                                             data-on-click="bcNewborn.saveExit"/> </c:if> <input type="submit" value="<fmt:message key='global.btnExit'/>"
                          data-on-click="bcNewborn.exit"/> <input type="submit"
                                                                         value="<fmt:message key='global.btnPrint'/>"
                                                                         data-on-click="bcNewborn.print"/></td>
                <c:if test="${not page.viewOnly}">

                <td align="right"></td>
                <td align="right"><b>Edit:</b> <a
                        href="form/formbcnewbornpg1?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}">Part1</a>
                    | Part2 <font size=-2>(pg.1)</font> | <a
                            href="form/formbcnewbornpg3?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}">Part2
                        <font size=-2>(pg.2)</font></a> |
                </td>
                </c:if>
            </tr>
        </table>


    </form>
    
    </body>
</html>
