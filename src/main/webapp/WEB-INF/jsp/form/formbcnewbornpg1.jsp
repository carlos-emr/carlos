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
        <%--
        @oscar.formDB Table="formBCNewBorn"
        @oscar.formDB Field="ID" Type="int(10)" Null="NOT NULL" Key="PRI" Default="" Extra="auto_increment"
        @oscar.formDB Field="demographic_no" Type="int(10)" Null="NOT NULL" Default="'0'"
        @oscar.formDB Field="provider_no" Type="int(10)" Null="" Default="NULL"
        @oscar.formDB Field="formCreated" Type="date" Null="" Default="NULL"
        @oscar.formDB Field="formEdited" Type="timestamp"
        @oscar.formDB Field="c_lastVisited" Type="char(3)"
        --%>

        <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
              data-start="bcNewborn"
              data-settings="${carlos:forJsonAttribute(page.settings)}"
              data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
              data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
              data-msg-invalid-date-prefix="${carlos:forHtmlAttribute(msgInvalidDatePrefix)}">

        <input type="hidden" name="c_lastVisited" value="pg1"/>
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
                <td align="right"><b>Edit:</b>Part1 | <a
                        href="form/formbcnewbornpg2?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">Part2
                    <font size=-2>(pg.1)</font></a> | <a
                        href="form/formbcnewbornpg3?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">Part2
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
                            <th><c:if test="${page.viewOnly}"><font color="yellow"><fmt:message key="form.bcnewborn.viewPage"/></font></c:if>
                                <fmt:message key='form.bcnewborn.recordTitlePart1'/>
                            </th>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="60%"><b>1.</b> <fmt:message key='form.bcnewborn.motherName'/><br>
                                <input type="text" name="c_motherName" style="width: 100%"
                                       size="50" maxlength="80"
                                       value="${carlos:forHtmlAttribute(page.values['c_motherName'])}" @oscar.formDB/>
                            </td>
                            <td width="8%"><fmt:message key='form.bcnewborn.age'/><br>
                                <input type="text" name="c_motherAge" style="width: 100%" size="2"
                                       maxlength="4" value="${carlos:forHtmlAttribute(page.values['c_motherAge'])}"
                                       @oscar.formDB/></td>
                            <td nowrap><fmt:message key='form.bcnewborn.motherHospitalNo'/><br>
                                <input type="text" name="c_hospitalNo" style="width: 100%"
                                       size="20" maxlength="30"
                                       value="${carlos:forHtmlAttribute(page.values['c_hospitalNo'])}" @oscar.formDB/>
                            </td>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="40%"><fmt:message key='form.bcnewborn.surnameOfNewborn'/><br>
                                <input type="text" name="c_newBornSurname" style="width: 100%"
                                       size="30" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['c_newBornSurname'])}"
                                       @oscar.formDB/></td>
                            <td width="50%"><fmt:message key='form.bcnewborn.partnerName'/><br>
                                <input type="text" name="c_partnerName" style="width: 100%"
                                       size="50" maxlength="80"
                                       value="${carlos:forHtmlAttribute(page.values['c_partnerName'])}"
                                       @oscar.formDB/></td>
                            <td nowrap><fmt:message key='form.bcnewborn.age'/><br>
                                <input type="text" name="c_partnerAge" style="width: 100%" size="2"
                                       maxlength="4" value="${carlos:forHtmlAttribute(page.values['c_partnerAge'])}"
                                       @oscar.formDB/></td>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <th colspan="5">G <input type="text" name="c_g"
                                                     style="width: 100%" size="2" maxlength="4"
                                                     value="${carlos:forHtmlAttribute(page.values['c_g'])}" @oscar.formDB/></th>
                            <th colspan="5">T <input type="text" name="c_t"
                                                     style="width: 100%" size="2" maxlength="4"
                                                     value="${carlos:forHtmlAttribute(page.values['c_t'])}" @oscar.formDB/></th>
                            <th colspan="5">P <input type="text" name="c_p"
                                                     style="width: 100%" size="2" maxlength="4"
                                                     value="${carlos:forHtmlAttribute(page.values['c_p'])}" @oscar.formDB/></th>
                            <th colspan="5">A <input type="text" name="c_a"
                                                     style="width: 100%" size="2" maxlength="4"
                                                     value="${carlos:forHtmlAttribute(page.values['c_a'])}" @oscar.formDB/></th>
                            <th colspan="5">L <input type="text" name="c_l"
                                                     style="width: 100%" size="2" maxlength="4"
                                                     value="${carlos:forHtmlAttribute(page.values['c_l'])}" @oscar.formDB/></th>
                            <td width="20%"><fmt:message key='form.bcnewborn.edd'/> dd/mm/yyyy <input type="text"
                                                                  name="pg1_eddByDate" id="pg1_eddByDate" size="8"
                                                                  maxlength="10"
                                                                  value="${carlos:forHtmlAttribute(page.values['pg1_eddByDate'])}"
                                                                  @oscar.formDB dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                    id="pg1_eddByDate_cal" data-calendar-field="pg1_eddByDate" alt=""></td>
                            <td width="20%" nowrap align="center"><fmt:message key='form.bcnewborn.bloodGroupRh'/><br>
                                
                                <font size="-2"><carlos:encode value="${page.values['pg1_bloodGrpRh']}"/>
                                </font>
                                <select name="pg1_bloodGrpRh">
                                    <option value="" ${empty page.values['pg1_bloodGrpRh'] ? 'selected' : ''}></option>
                                    <option value="O" ${page.values['pg1_bloodGrpRh'] eq 'O' ? 'selected' : ''}>O</option>
                                    <option value="A" ${page.values['pg1_bloodGrpRh'] eq 'A' ? 'selected' : ''}>A</option>
                                    <option value="B" ${page.values['pg1_bloodGrpRh'] eq 'B' ? 'selected' : ''}>B</option>
                                    <option value="AB" ${page.values['pg1_bloodGrpRh'] eq 'AB' ? 'selected' : ''}>AB</option>
                                </select> <select name="pg1_bloodRh" @oscar.formDB>
                                    <option value=""
                                            ${empty page.values['pg1_bloodRh'] ? 'selected' : ''}></option>
                                    <option value="pos"
                                            ${page.values['pg1_bloodRh'] eq 'pos' ? 'selected' : ''}>
                                        pos
                                    </option>
                                    <option value="neg"
                                            ${page.values['pg1_bloodRh'] eq 'neg' ? 'selected' : ''}>
                                        neg
                                    </option>
                                </select></td>
                            <td nowrap><fmt:message key='form.bcnewborn.rhAntib'/><br>
                                
                                <select name="pg1_RhAntib" @oscar.formDB>
                                    <option value=""
                                            ${empty page.values['pg1_RhAntib'] ? 'selected' : ''}></option>
                                    <option value="None"
                                            ${page.values['pg1_RhAntib'] eq 'None' ? 'selected' : ''}>
                                        None
                                    </option>
                                    <option value="+ve"
                                            ${page.values['pg1_RhAntib'] eq '+ve' ? 'selected' : ''}>
                                        +ve
                                    </option>
                                    <option value="-ve"
                                            ${page.values['pg1_RhAntib'] eq '-ve' ? 'selected' : ''}>
                                        -ve
                                    </option>
                                </select> <font size="-2"><carlos:encode value="${page.values['pg1_RhAntib']}"/>
                                </font></td>
                            <td nowrap><fmt:message key='form.bcnewborn.hbsAg'/><br>
                                
                                <select name="pg1_HBsAg" @oscar.formDB>
                                    <option value=""
                                            ${empty page.values['pg1_HBsAg'] ? 'selected' : ''}></option>
                                    <option value="NR"
                                            ${page.values['pg1_HBsAg'] eq 'NR' ? 'selected' : ''}>NR
                                    </option>
                                    <option value="R"
                                            ${page.values['pg1_HBsAg'] eq 'R' ? 'selected' : ''}>R
                                    </option>
                                </select> <font size="-2"><carlos:encode value="${page.values['pg1_HBsAg']}"/>
                                </font></td>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td>RISK FACTORS FOR INFANT (Refer to Antenatal Record, Part
                                2)<br>
                                <textarea name="c_riskFactor" style="width: 100%" cols="50"
                                          rows="2" @oscar.formDB
                                          dbType="varchar(255)"><carlos:encode value="${page.values['c_riskFactor']}"/></textarea>
                            </td>
                        </tr>
                    </table>

                </td>
                <td>

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="55%"><fmt:message key='form.bcnewborn.hospitalName'/><br>
                                <c:choose>
                                    <c:when test="${page.bcarHospital != null}">
                                        <input type="text" name="c_hospitalName" class="spe"
                                               data-on-dblclick="bcNewborn.showDef"
                                               data-default-value="${carlos:forHtmlAttribute(page.bcarHospital)}"
                                               style="width: 100%" size="30" maxlength="80"
                                               value="${carlos:forHtmlAttribute(page.values['c_hospitalName'])}"
                                               @oscar.formDB/>
                                    </c:when>
                                    <c:otherwise>
                                        <input type="text" name="c_hospitalName"
                                               style="width: 100%" size="30" maxlength="80"
                                               value="${carlos:forHtmlAttribute(page.values['c_hospitalName'])}"
                                               @oscar.formDB/>
                                    </c:otherwise>
                                </c:choose></td>
                            <td>DATE <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_formDate_cal" data-calendar-field="pg1_formDate" alt="">
                                <c:if test="${page.syncRequired}"><b><a href="#" data-on-click="bcNewborn.syncDemo"><font color="red">Synchronize</font></a></b></c:if>
                                <br>
                                <input type="text" name="pg1_formDate" id="pg1_formDate" size="10"
                                       maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_formDate'])}" @oscar.formDB
                                       dbType="date"/></td>
                        </tr>
                        <tr>
                            <td width="55%"><fmt:message key='form.bcnewborn.surname'/><br>
                                <input type="text" name="c_surname" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_surname'])}"
                                       @oscar.formDB/></td>
                            <td><fmt:message key='form.bcnewborn.givenName'/><br>
                                <input type="text" name="c_givenName" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_givenName'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.address'/><br>
                                <input type="text" name="c_address" style="width: 100%" size="50"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_address'])}"
                                       @oscar.formDB/> <input type="text" name="c_city"
                                                              style="width: 100%" size="50" maxlength="60"
                                                              value="${carlos:forHtmlAttribute(page.values['c_city'])}"
                                                              @oscar.formDB/> <input
                                        type="text" name="c_province" size="18" maxlength="50"
                                        value="${carlos:forHtmlAttribute(page.values['c_province'])}" @oscar.formDB/>
                                <input type="text" name="c_postal" size="7" maxlength="8"
                                       value="${carlos:forHtmlAttribute(page.values['c_postal'])}" @oscar.formDB/>
                            </td>
                            <td valign="top"><fmt:message key='form.bcnewborn.phoneNumber'/><br>
                                <input type="text" name="c_phone" style="width: 100%" size="60"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phone'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td colspan="2"><span class="small9"> <a href="#" data-on-click="bcNewborn.openNamePopup" data-url="form/formbcarpg1namepopup?fieldname=c_phyMid&amp;demographic_no=${carlos:forUriComponent(page.demographicNo)}"><fmt:message key='form.bcnewborn.physicianMidwifeName'/></a></span><br>
                                <input type="text" name="c_phyMid" style="width: 100%" size="30"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phyMid'])}"
                                       @oscar.formDB/></td>
                        </tr>
                    </table>

                </td>
            </tr>
        </table>


        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="40%" valign="top">

                    <table class="small9" width="100%" border="1" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <th colspan="7" align="left"><fmt:message key='form.bcnewborn.apgarScore'/></th>
                        </tr>
                        <tr align="center">
                            <td width="14%"></td>
                            <td width="14%">0</td>
                            <td width="14%">1</td>
                            <td width="14%">2</td>
                            <td width="14%"><font color="red">1 MIN.</font></td>
                            <td width="14%"><font color="red">5 MIN.</font></td>
                            <td width="14%"><font color="red">10 MIN.</font></td>
                        </tr>
                        <tr align="center">
                            <td><B>HEART RATE</B></td>
                            <td><fmt:message key='form.bcnewborn.absent'/></td>
                            <td><fmt:message key='form.bcnewborn.below100'/></td>
                            <td><fmt:message key='form.bcnewborn.above100'/></td>
                            <td><input type="text" name="pg1_apgarHeart1"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarHeart1'])}"
                                       @oscar.formDB/></td>
                            <td><input type="text" name="pg1_apgarHeart5"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarHeart5'])}"
                                       @oscar.formDB/></td>
                            <td><input type="text" name="pg1_apgarHeart10"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarHeart10'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr align="center">
                            <td><B>RESP. EFFORT</B></td>
                            <td><fmt:message key='form.bcnewborn.absent'/></td>
                            <td><fmt:message key='form.bcnewborn.slowIrregular'/></td>
                            <td><fmt:message key='form.bcnewborn.goodCrying'/></td>
                            <td><input type="text" name="pg1_apgarResp1"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarResp1'])}"
                                       @oscar.formDB/></td>
                            <td><input type="text" name="pg1_apgarResp5"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarResp5'])}"
                                       @oscar.formDB/></td>
                            <td><input type="text" name="pg1_apgarResp10"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarResp10'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr align="center">
                            <td><B>MUSCLE TONE</B></td>
                            <td><fmt:message key='form.bcnewborn.limp'/></td>
                            <td><fmt:message key='form.bcnewborn.someFlexion'/></td>
                            <td><fmt:message key='form.bcnewborn.activeMotion'/></td>
                            <td><input type="text" name="pg1_apgarMuscle1"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarMuscle1'])}"
                                       @oscar.formDB/></td>
                            <td><input type="text" name="pg1_apgarMuscle5"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarMuscle5'])}"
                                       @oscar.formDB/></td>
                            <td><input type="text" name="pg1_apgarMuscle10"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarMuscle10'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr align="center">
                            <td><B>RESPONSE TO STIM.</B></td>
                            <td>NONE</td>
                            <td><fmt:message key='form.bcnewborn.grimace'/></td>
                            <td><fmt:message key='form.bcnewborn.coughOrSneeze'/></td>
                            <td><input type="text" name="pg1_apgarStim1"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarStim1'])}"
                                       @oscar.formDB/></td>
                            <td><input type="text" name="pg1_apgarStim5"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarStim5'])}"
                                       @oscar.formDB/></td>
                            <td><input type="text" name="pg1_apgarStim10"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarStim10'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr align="center">
                            <td><B>COLOUR</B></td>
                            <td><fmt:message key='form.bcnewborn.bluePale'/></td>
                            <td><fmt:message key='form.bcnewborn.bodyPinkBlueExtrem'/></td>
                            <td><fmt:message key='form.bcnewborn.allPink'/></td>
                            <td><input type="text" name="pg1_apgarColor1"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarColor1'])}"
                                       @oscar.formDB/></td>
                            <td><input type="text" name="pg1_apgarColor5"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarColor5'])}"
                                       @oscar.formDB/></td>
                            <td><input type="text" name="pg1_apgarColor10"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarColor10'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr align="center">
                            <td align="right" colspan="4"><b>APGAR TOTAL SCORE</b></td>
                            <td><input type="text" name="pg1_apgarTotal1"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarTotal1'])}"
                                       @oscar.formDB/></td>
                            <td><input type="text" name="pg1_apgarTotal5"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarTotal5'])}"
                                       @oscar.formDB/></td>
                            <td><input type="text" name="pg1_apgarTotal10"
                                       style="width: 100%" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_apgarTotal10'])}"
                                       @oscar.formDB/></td>
                        </tr>
                    </table>


                    <table class="small9" width="100%" border="1" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <th colspan="2" align="left"><fmt:message key='form.bcnewborn.deliveryRoom'/></th>
                        </tr>
                        <tr>
                            <td colspan="2"><fmt:message key='form.bcnewborn.birthdate'/> <input type="text"
                                                             name="pg1_delRomBirthDay" id="pg1_delRomBirthDay" size="10"
                                                             maxlength="10"
                                                             value="${carlos:forHtmlAttribute(page.values['pg1_delRomBirthDay'])}"
                                                             @oscar.formDB dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                                                id="pg1_delRomBirthDay_cal" data-calendar-field="pg1_delRomBirthDay" alt="">
                                <fmt:message key='form.bcnewborn.time'/> <input type="text"
                                            name="pg1_delRomBirthTime" size="5" maxlength="5"
                                            value="${carlos:forHtmlAttribute(page.values['pg1_delRomBirthTime'])}"
                                            @oscar.formDB dbType="time"/></td>
                        </tr>
                        <tr>
                            <td width="50%"><fmt:message key='form.bcnewborn.deliveryType'/><br>
                                
                                <select name="pg1_delRomDelType">
                                    <option value="" ${empty page.values['pg1_delRomDelType'] ? 'selected' : ''}></option>
                                    <option value="SVD" ${page.values['pg1_delRomDelType'] eq 'SVD' ? 'selected' : ''}>SVD</option>
                                    <option value="C-section" ${page.values['pg1_delRomDelType'] eq 'C-section' ? 'selected' : ''}>C-section</option>
                                    <option value="Vacuum" ${page.values['pg1_delRomDelType'] eq 'Vacuum' ? 'selected' : ''}>Vacuum</option>
                                    <option value="Forceps" ${page.values['pg1_delRomDelType'] eq 'Forceps' ? 'selected' : ''}>Forceps</option>
                                    <option value="Vacuum and Forceps" ${page.values['pg1_delRomDelType'] eq 'Vacuum and Forceps' ? 'selected' : ''}>Vacuum and Forceps</option>
                                    <option value="Forceps Trial and C-section" ${page.values['pg1_delRomDelType'] eq 'Forceps Trial and C-section' ? 'selected' : ''}>Forceps Trial and C-section</option>
                                </select></td>
                            <td><fmt:message key='form.bcnewborn.newbornHospitalNo'/><br>
                                <input type="text" name="pg1_delRomHospNo" style="width: 100%"
                                       size="10" maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_delRomHospNo'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td colspan="2"><fmt:message key='form.bcnewborn.identifiedAtBirthBy'/>: <input type="text"
                                                                           name="pg1_delRomBirthBy" size="25"
                                                                           maxlength="60"
                                                                           value="${carlos:forHtmlAttribute(page.values['pg1_delRomBirthBy'])}"
                                                                           @oscar.formDB/> <br>
                                Signature: <input type="text" name="pg1_delRomBirthBySig" size="30"
                                                  maxlength="60"
                                                  value="${carlos:forHtmlAttribute(page.values['pg1_delRomBirthBySig'])}"
                                                  @oscar.formDB/> RN/RM <br>
                                IDENTIFIED AT TRANSFER BY: (if appropriate) <input type="text"
                                                                                   name="pg1_delRomTranBy" size="15"
                                                                                   maxlength="60"
                                                                                   value="${carlos:forHtmlAttribute(page.values['pg1_delRomTranBy'])}"
                                                                                   @oscar.formDB/> <br>
                                Signature: <input type="text" name="pg1_delRomTranBySig" size="30"
                                                  maxlength="60"
                                                  value="${carlos:forHtmlAttribute(page.values['pg1_delRomTranBySig'])}"
                                                  @oscar.formDB/> RN/RM
                            </td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.voided'/><br>
                                <input type="checkbox" name="pg1_delRomVoidN"
                                        ${page.checked('pg1_delRomVoidN')} @oscar.formDB
                                       dbType="tinyint(1)"/> No &nbsp;&nbsp;&nbsp; <input
                                        type="checkbox" name="pg1_delRomVoidY"
                                        ${page.checked('pg1_delRomVoidY')} @oscar.formDB
                                        dbType="tinyint(1)"/> Yes
                            </td>
                            <td><fmt:message key='form.bcnewborn.passedMeconium'/><br>
                                <input type="checkbox" name="pg1_delRomPassN"
                                        ${page.checked('pg1_delRomPassN')} @oscar.formDB
                                       dbType="tinyint(1)"/> No &nbsp;&nbsp;&nbsp; <input
                                        type="checkbox" name="pg1_delRomPassY"
                                        ${page.checked('pg1_delRomPassY')} @oscar.formDB
                                        dbType="tinyint(1)"/> Yes
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2"><fmt:message key='form.bcnewborn.feedingPlan'/> <input type="checkbox"
                                                                name="pg1_delRomBreast"
                                    ${page.checked('pg1_delRomBreast')} @oscar.formDB
                                                                dbType="tinyint(1)"/> Breast &nbsp;&nbsp;&nbsp; <input
                                    type="checkbox" name="pg1_delRomFormula"
                                    ${page.checked('pg1_delRomFormula')} @oscar.formDB
                                    dbType="tinyint(1)"/> Formula <input type="checkbox"
                                                                         name="pg1_delRomDonorMilk"
                                    ${page.checked('pg1_delRomDonorMilk')} @oscar.formDB
                                                                         dbType="tinyint(1)"/> Donor Milk
                            </td>
                        </tr>
                    </table>


                    <table class="small9" width="100%" border="1" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <td colspan="2" align="left"><B>5. ROUTINE PROCEDURES</B><br>
                                CORD BLOOD &nbsp;&nbsp;&nbsp; <input type="checkbox"
                                                                     name="pg1_routProBldRh"
                                        ${page.checked('pg1_routProBldRh')} @oscar.formDB
                                                                     dbType="tinyint(1)"/> Rh &nbsp;&nbsp;&nbsp; <input
                                        type="checkbox" name="pg1_routProBldOther"
                                        ${page.checked('pg1_routProBldOther')} @oscar.formDB
                                        dbType="tinyint(1)"/> Other
                            </td>
                        </tr>
                        <tr>
                            <td>EYE PROPHYLAXIS<BR>
                                <input type="checkbox" name="pg1_routProEyeEryth"
                                        ${page.checked('pg1_routProEyeEryth')} @oscar.formDB
                                       dbType="tinyint(1)"/> Erythromycin &nbsp;&nbsp;&nbsp; <input
                                        type="checkbox" name="pg1_routProEyeOther"
                                        ${page.checked('pg1_routProEyeOther')} @oscar.formDB
                                        dbType="tinyint(1)"/> Other: <input type="text"
                                                                            name="pg1_routProEyeOtherSpec" size="15"
                                                                            maxlength="20"
                                                                            value="${carlos:forHtmlAttribute(page.values['pg1_routProEyeOtherSpec'])}"
                                                                            @oscar.formDB/> Time: <input type="text"
                                                                                                         name="pg1_routProEyeTime"
                                                                                                         size="5"
                                                                                                         maxlength="5"
                                                                                                         value="${carlos:forHtmlAttribute(page.values['pg1_routProEyeTime'])}"
                                                                                                         @oscar.formDB
                                                                                                         dbType="time"/>
                                <BR>
                                Signature <input type="text" name="pg1_routProEyeSig" size="30"
                                                 maxlength="50"
                                                 value="${carlos:forHtmlAttribute(page.values['pg1_routProEyeSig'])}"
                                                 @oscar.formDB/> RN/RM
                            </td>
                        </tr>
                        <tr>
                            <td>VITAMIN K<BR>
                                <input type="checkbox" name="pg1_routProVitIM"
                                        ${page.checked('pg1_routProVitIM')} @oscar.formDB
                                       dbType="tinyint(1)"/> IM &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp; <input
                                        type="checkbox" name="pg1_routProVitPO"
                                        ${page.checked('pg1_routProVitPO')} @oscar.formDB
                                        dbType="tinyint(1)"/> PO &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;
                                Time: <input type="text" name="pg1_routProVitTime" size="5"
                                             maxlength="5"
                                             value="${carlos:forHtmlAttribute(page.values['pg1_routProVitTime'])}"
                                             @oscar.formDB dbType="time"/> <BR>
                                Signature <input type="text" name="pg1_routProVitSig" size="30"
                                                 maxlength="50"
                                                 value="${carlos:forHtmlAttribute(page.values['pg1_routProVitSig'])}"
                                                 @oscar.formDB/> RN/RM
                            </td>
                        </tr>
                    </table>


                    <table class="small9" width="100%" border="1" cellspacing="0"
                           cellpadding="1">
                        <tr>
                            <td colspan="3"><b>6. EVALUATION OF DEVELOPMENT</b><br>
                                <I>(growth chart and curve on reverse)</I></td>
                        </tr>
                        <tr>
                            <td width="30%">BIRTHWEIGHT</td>
                            <td width="35%" align="right"><input type="text"
                                                                 name="pg1_evaBirG" size="6" maxlength="10"
                                                                 value="${carlos:forHtmlAttribute(page.values['pg1_evaBirG'])}"
                                                                 @oscar.formDB/>
                                &nbsp;&nbsp;g
                            </td>
                            <td align="right"><input type="text" name="pg1_evaBirP"
                                                     size="6" maxlength="10"
                                                     value="${carlos:forHtmlAttribute(page.values['pg1_evaBirP'])}" @oscar.formDB/>
                                %
                            </td>
                        </tr>
                        <tr>
                            <td>LENGTH</td>
                            <td align="right"><input type="text" name="pg1_evaLenCm"
                                                     size="6" maxlength="10"
                                                     value="${carlos:forHtmlAttribute(page.values['pg1_evaLenCm'])}"
                                                     @oscar.formDB/>
                                cm
                            </td>
                            <td align="right"><input type="text" name="pg1_evaLenP"
                                                     size="6" maxlength="10"
                                                     value="${carlos:forHtmlAttribute(page.values['pg1_evaLenP'])}" @oscar.formDB/>
                                %
                            </td>
                        </tr>
                        <tr>
                            <td>HEAD CIRCUMFERENCE</td>
                            <td align="right"><input type="text" name="pg1_evaHeadCm"
                                                     size="6" maxlength="10"
                                                     value="${carlos:forHtmlAttribute(page.values['pg1_evaHeadCm'])}"
                                                     @oscar.formDB/> cm
                            </td>
                            <td align="right"><input type="text" name="pg1_evaHeadP"
                                                     size="6" maxlength="10"
                                                     value="${carlos:forHtmlAttribute(page.values['pg1_evaHeadP'])}"
                                                     @oscar.formDB/>
                                %
                            </td>
                        </tr>
                        <tr>
                            <td colspan="3">

                                <table class="small9" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td width="33%"><input type="checkbox" name="pg1_evaPret"
                                                ${page.checked('pg1_evaPret')} @oscar.formDB
                                                               dbType="tinyint(1)"/> PRETERM
                                        </td>
                                        <td width="30%"><input type="checkbox" name="pg1_evaTerm"
                                                ${page.checked('pg1_evaTerm')} @oscar.formDB
                                                               dbType="tinyint(1)"/> TERM
                                        </td>
                                        <td><input type="checkbox" name="pg1_evaPostTerm"
                                                ${page.checked('pg1_evaPostTerm')} @oscar.formDB
                                                   dbType="tinyint(1)"/> POSTTERM
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_evaSga"
                                                ${page.checked('pg1_evaSga')} @oscar.formDB
                                                   dbType="tinyint(1)"/> SGA
                                        </td>
                                        <td><input type="checkbox" name="pg1_evaAga"
                                                ${page.checked('pg1_evaAga')} @oscar.formDB
                                                   dbType="tinyint(1)"/> AGA
                                        </td>
                                        <td><input type="checkbox" name="pg1_evaLga"
                                                ${page.checked('pg1_evaLga')} @oscar.formDB
                                                   dbType="tinyint(1)"/> LGA
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                    </table>


                    <table class="small9" width="100%" border="0" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <td width="60%" colspan="2"><b>7. STILL BIRTH</b></td>
                            <td width="10%">NO</td>
                            <td>YES</td>
                        </tr>
                        <tr>
                            <td width="3%"></td>
                            <td>MACERATED</td>
                            <td><input type="checkbox" name="pg1_stillMaceN"
                                    ${page.checked('pg1_stillMaceN')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="pg1_stillMaceY"
                                    ${page.checked('pg1_stillMaceY')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                        </tr>
                        <tr>
                            <td></td>
                            <td>IUGR</td>
                            <td><input type="checkbox" name="pg1_stillIugrN"
                                    ${page.checked('pg1_stillIugrN')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="pg1_stillIugrY"
                                    ${page.checked('pg1_stillIugrY')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                        </tr>
                        <tr>
                            <td></td>
                            <td>RETROPLACENTAL CLOT</td>
                            <td><input type="checkbox" name="pg1_stillRetroN"
                                    ${page.checked('pg1_stillRetroN')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="pg1_stillRetroY"
                                    ${page.checked('pg1_stillRetroY')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                        </tr>
                        <tr>
                            <td></td>
                            <td>EVIDENCE OF ANEMIA</td>
                            <td><input type="checkbox" name="pg1_stillEvidN"
                                    ${page.checked('pg1_stillEvidN')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="pg1_stillEvidY"
                                    ${page.checked('pg1_stillEvidY')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                        </tr>
                        <tr>
                            <td></td>
                            <td>AUTOPSY CONSENT</td>
                            <td><input type="checkbox" name="pg1_stillAutoN"
                                    ${page.checked('pg1_stillAutoN')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="pg1_stillAutoY"
                                    ${page.checked('pg1_stillAutoY')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                        </tr>
                        <tr>
                            <td></td>
                            <td>OBVIOUS ANOMALY(describe below):</td>
                            <td><input type="checkbox" name="pg1_stillObviN"
                                    ${page.checked('pg1_stillObviN')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><input type="checkbox" name="pg1_stillObviY"
                                    ${page.checked('pg1_stillObviY')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                        </tr>
                        <tr>
                            <td></td>
                            <td colspan="4" style="text-align: right">umbilical cord length <input
                                    type="text" name="pg1_stillUmbCordLen" size="6" maxlength="10"
                                    value="${carlos:forHtmlAttribute(page.values['pg1_stillUmbCordLen'])}"
                                    @oscar.formDB/> cm
                            </td>
                        </tr>
                    </table>


                </td>
                <td valign="top">


                    <table class="small8" width="100%" border="0" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <td colspan="4"><b><span class="small9"><fmt:message key='form.bcnewborn.resuscitationSummary'/></span></b> (Use Hospital Progress Notes if insufficient
                                space for narrative)
                            </td>
                        </tr>
                        <tr>
                            <td width="20%"><fmt:message key='form.bcnewborn.amnioticFluid'/>:</td>
                            <td width="30%"><input type="checkbox" name="pg1_ResAmnClear"
                                    ${page.checked('pg1_ResAmnClear')} @oscar.formDB
                                                   dbType="tinyint(1)"/> CLEAR
                            </td>
                            <td width="30%"><input type="checkbox" name="pg1_ResAmnMeco"
                                    ${page.checked('pg1_ResAmnMeco')} @oscar.formDB
                                                   dbType="tinyint(1)"/> MECONIUM STAINED
                            </td>
                            <td></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.suction'/>:</td>
                            <td><input type="checkbox" name="pg1_ResSucPeri"
                                    ${page.checked('pg1_ResSucPeri')} @oscar.formDB
                                       dbType="tinyint(1)"/> AT PERINEUM
                            </td>
                            <td><input type="checkbox" name="pg1_ResSucOrop"
                                    ${page.checked('pg1_ResSucOrop')} @oscar.formDB
                                       dbType="tinyint(1)"/> OROPHARYNGEAL
                            </td>
                            <td><input type="checkbox" name="pg1_ResSucTrac"
                                    ${page.checked('pg1_ResSucTrac')} @oscar.formDB
                                       dbType="tinyint(1)"/> TRACHEA
                            </td>
                        </tr>
                        <tr>
                            <td></td>
                            <td><input type="checkbox" name="pg1_ResMegCord"
                                    ${page.checked('pg1_ResMegCord')} @oscar.formDB
                                       dbType="tinyint(1)"/> MEC. BELOW CORDS
                            </td>
                            <td><input type="checkbox" name="pg1_ResStoSuct"
                                    ${page.checked('pg1_ResStoSuct')} @oscar.formDB
                                       dbType="tinyint(1)"/> STOMACH SUCTIONED
                            </td>
                            <td></td>
                        </tr>
                    </table>

                    <table class="small8" width="100%" border="0" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <td colspan="2"><input type="checkbox"
                                                   name="pg1_ResDriedPosAsse"
                                    ${page.checked('pg1_ResDriedPosAsse')} @oscar.formDB
                                                   dbType="tinyint(1)"/> DRIED, POSITIONED, ASSESSED
                            </td>
                        </tr>
                        <tr>
                            <td width="20%"><input type="checkbox" name="pg1_ResO2Free"
                                    ${page.checked('pg1_ResO2Free')} @oscar.formDB
                                                   dbType="tinyint(1)"/> O2 FREE FLOW:
                            </td>
                            <td>START <input type="text" name="pg1_ResO2Start" size="6"
                                             maxlength="10"
                                             value="${carlos:forHtmlAttribute(page.values['pg1_ResO2Start'])}"
                                             @oscar.formDB/> STOP <input type="text" name="pg1_ResO2Stop"
                                                                         size="6" maxlength="10"
                                                                         value="${carlos:forHtmlAttribute(page.values['pg1_ResO2Stop'])}"
                                                                         @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="pg1_ResIPPV"
                                    ${page.checked('pg1_ResIPPV')} @oscar.formDB
                                       dbType="tinyint(1)"/> IPPV:
                            </td>
                            <td>START <input type="text" name="pg1_ResIPPVStart" size="6"
                                             maxlength="10"
                                             value="${carlos:forHtmlAttribute(page.values['pg1_ResIPPVStart'])}"
                                             @oscar.formDB/> STOP <input type="text" name="pg1_ResIPPVStop"
                                                                         size="6" maxlength="10"
                                                                         value="${carlos:forHtmlAttribute(page.values['pg1_ResIPPVStop'])}"
                                                                         @oscar.formDB/> <fmt:message key='form.bcnewborn.time'/> TO SPONTANEOUS BREATHING
                                <input type="text"
                                       name="pg1_ResIPPVTimeSpBrea" size="6" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_ResIPPVTimeSpBrea'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td colspan="2" align="right"><fmt:message key='form.bcnewborn.timeToHr100'/> <input
                                    type="text" name="pg1_ResIPPVTimeHR" size="6" maxlength="10"
                                    value="${carlos:forHtmlAttribute(page.values['pg1_ResIPPVTimeHR'])}"
                                    @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td colspan="2"><input type="checkbox" name="pg1_ResFormComp"
                                    ${page.checked('pg1_ResFormComp')} @oscar.formDB
                                                   dbType="tinyint(1)"/> RESUSCITATION FORM COMPLETED<br>
                                (document resuscitation requiring IPPV on separate Neonatal
                                Resuscitation Record)
                            </td>
                        </tr>
                    </table>

                    <table class="small8" width="100%" border="0" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <td width="30%" nowrap><fmt:message key='form.bcnewborn.cordGases'/>: <input type="checkbox"
                                                                      name="pg1_ResCordNotDone"
                                    ${page.checked('pg1_ResCordNotDone')} @oscar.formDB
                                                                      dbType="tinyint(1)"/> NOT DONE
                            </td>
                            <td><input type="checkbox" name="pg1_ResCordUA"
                                    ${page.checked('pg1_ResCordUA')} @oscar.formDB
                                       dbType="tinyint(1)"/> UA &nbsp;&nbsp;&nbsp; pH <input type="text"
                                                                                             name="pg1_ResCordPh"
                                                                                             size="6" maxlength="10"
                                                                                             value="${carlos:forHtmlAttribute(page.values['pg1_ResCordPh'])}"
                                                                                             @oscar.formDB/> pCO2 <input
                                    type="text" name="pg1_ResCordPco2"
                                    size="6" maxlength="10"
                                    value="${carlos:forHtmlAttribute(page.values['pg1_ResCordPco2'])}"
                                    @oscar.formDB/> pO2 <input type="text" name="pg1_ResCordPo2"
                                                               size="6" maxlength="10"
                                                               value="${carlos:forHtmlAttribute(page.values['pg1_ResCordPo2'])}"
                                                               @oscar.formDB/> B.E. <input type="text"
                                                                                           name="pg1_ResCordBe"
                                                                                           size="6" maxlength="10"
                                                                                           value="${carlos:forHtmlAttribute(page.values['pg1_ResCordBe'])}"
                                                                                           @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td></td>
                            <td><input type="checkbox" name="pg1_ResCordUV"
                                    ${page.checked('pg1_ResCordUV')} @oscar.formDB
                                       dbType="tinyint(1)"/> UV &nbsp;&nbsp;&nbsp; pH <input type="text"
                                                                                             name="pg1_ResCordUVPh"
                                                                                             size="6" maxlength="10"
                                                                                             value="${carlos:forHtmlAttribute(page.values['pg1_ResCordUVPh'])}"
                                                                                             @oscar.formDB/> pCO2 <input
                                    type="text" name="pg1_ResCordUVPco2"
                                    size="6" maxlength="10"
                                    value="${carlos:forHtmlAttribute(page.values['pg1_ResCordUVPco2'])}"
                                    @oscar.formDB/> pO2 <input type="text" name="pg1_ResCordUVPo2"
                                                               size="6" maxlength="10"
                                                               value="${carlos:forHtmlAttribute(page.values['pg1_ResCordUVPo2'])}"
                                                               @oscar.formDB/> B.E. <input type="text"
                                                                                           name="pg1_ResCordUVBe"
                                                                                           size="6" maxlength="10"
                                                                                           value="${carlos:forHtmlAttribute(page.values['pg1_ResCordUVBe'])}"
                                                                                           @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td colspan="2"><fmt:message key='form.bcnewborn.comments'/>: <textarea name="pg1_ResComment"
                                                                style="width: 100%" cols="60" rows="2" @oscar.formDB
                                                                dbType="varchar(255)"><carlos:encode value="${page.values['pg1_ResComment']}"/></textarea>
                            </td>

                        </tr>
                    </table>

                    <table class="small8" width="100%" border="1" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <td><fmt:message key='form.bcnewborn.signature'/> <input type="text" name="pg1_ResSig1" size="20"
                                                 maxlength="60" value="${carlos:forHtmlAttribute(page.values['pg1_ResSig1'])}"
                                                 @oscar.formDB/> RM/RN
                            </td>
                            <td><fmt:message key='form.bcnewborn.signature'/> <input type="text" name="pg1_ResSig2" size="20"
                                                 maxlength="60" value="${carlos:forHtmlAttribute(page.values['pg1_ResSig2'])}"
                                                 @oscar.formDB/> RM/RN
                            </td>
                            <td><fmt:message key='form.bcnewborn.signature'/> <input type="text" name="pg1_ResSig3" size="20"
                                                 maxlength="60" value="${carlos:forHtmlAttribute(page.values['pg1_ResSig3'])}"
                                                 @oscar.formDB/> MD
                            </td>
                        </tr>
                    </table>

                    <table class="small8" width="100%" border="1" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <td colspan="2"><b><span class="small9">8. PHYSICAL
					EXAMINATION AT BIRTH </span>(INCLUDING STILLBIRTHS)</td>
                            <td rowspan="2"><input type="checkbox" name="pg1_phyMale"
                                    ${page.checked('pg1_phyMale')} @oscar.formDB
                                                   dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.male'/> <input type="checkbox"
                                                                                     name="pg1_phyFemale"
                                    ${page.checked('pg1_phyFemale')} @oscar.formDB
                                                                                     dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.female'/><br>
                                <input type="checkbox" name="pg1_phyAmbiguous"
                                        ${page.checked('pg1_phyAmbiguous')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.ambiguous'/>
                            </td>
                        </tr>
                        <tr>
                            <td>GESTATIONAL AGE FROM<br>
                                ANTENATAL HISTORY <input type="text" name="pg1_phyHistWk" size="6"
                                                         maxlength="6"
                                                         value="${carlos:forHtmlAttribute(page.values['pg1_phyHistWk'])}"
                                                         @oscar.formDB/> wks.
                            </td>
                            <td>GESTATIONAL AGE<br>
                                BY EXAM <i>(see reverse)</i> <input type="text" name="pg1_phyAgeWk"
                                                                    size="6" maxlength="6"
                                                                    value="${carlos:forHtmlAttribute(page.values['pg1_phyAgeWk'])}"
                                                                    @oscar.formDB/>
                                wks.
                            </td>
                        </tr>
                    </table>

                    <table class="small8" width="100%" border="1" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <td width="80%">

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td width="19%"><fmt:message key='form.bcnewborn.generalAppearance'/></td>
                                        <td width="12%"><fmt:message key='form.bcnewborn.normal'/><br>
                                            <input type="checkbox" name="pg1_phy1Normal"
                                                    ${page.checked('pg1_phy1Normal')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td width="20%"><fmt:message key='form.bcnewborn.abnormal'/><br>
                                            <input type="checkbox" name="pg1_phy1Abnormal"
                                                    ${page.checked('pg1_phy1Abnormal')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td align="center"><fmt:message key='form.bcnewborn.comments'/><br>
                                            <textarea name="pg1_phy1Comm" style="width: 100%" cols="30"
                                                      rows="2" @oscar.formDB
                                                      dbType="varchar(255)"><carlos:encode value="${page.values['pg1_phy1Comm']}"/></textarea>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                            <td>TEMP. <input type="text" name="pg1_phy1Temp" size="5"
                                             maxlength="6" value="${carlos:forHtmlAttribute(page.values['pg1_phy1Temp'])}"
                                             @oscar.formDB/> <br>
                                RR.&nbsp;&nbsp; <input type="text" name="pg1_phy1RR" size="5"
                                                       maxlength="6" value="${carlos:forHtmlAttribute(page.values['pg1_phy1RR'])}"
                                                       @oscar.formDB/> <br>
                                HR.&nbsp;&nbsp; <input type="text" name="pg1_phy1HR" size="5"
                                                       maxlength="6" value="${carlos:forHtmlAttribute(page.values['pg1_phy1HR'])}"
                                                       @oscar.formDB/>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="2">
                        <tr>
                            <td>

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td width="15%"><fmt:message key='form.bcnewborn.skin'/></td>
                                        <td width="10%"><input type="checkbox" name="pg1_phy2Normal"
                                                ${page.checked('pg1_phy2Normal')} @oscar.formDB
                                                               dbType="tinyint(1)"/></td>
                                        <td width="20%"><input type="checkbox" name="pg1_phy2Pallor"
                                                ${page.checked('pg1_phy2Pallor')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Pallor<br>
                                            <input type="checkbox" name="pg1_phy2Bruis"
                                                    ${page.checked('pg1_phy2Bruis')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Bruising<br>
                                            <input type="checkbox" name="pg1_phy2Petec"
                                                    ${page.checked('pg1_phy2Petec')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Petechiae
                                        </td>
                                        <td width="20%"><input type="checkbox" name="pg1_phy2Mec"
                                                ${page.checked('pg1_phy2Mec')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Mec. Stain<br>
                                            <input type="checkbox" name="pg1_phy2Peel"
                                                    ${page.checked('pg1_phy2Peel')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Peeling<br>
                                            <input type="checkbox" name="pg1_phy2Jaun"
                                                    ${page.checked('pg1_phy2Jaun')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Jaundice
                                        </td>
                                        <td><textarea name="pg1_phy2Comm" style="width: 100%"
                                                      cols="30" rows="2" @oscar.formDB
                                                      dbType="varchar(255)"><carlos:encode value="${page.values['pg1_phy2Comm']}"/></textarea>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td>

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td width="15%"><fmt:message key='form.bcnewborn.head'/></td>
                                        <td width="10%"><input type="checkbox" name="pg1_phy3Normal"
                                                ${page.checked('pg1_phy3Normal')} @oscar.formDB
                                                               dbType="tinyint(1)"/></td>
                                        <td width="20%"><input type="checkbox"
                                                               name="pg1_phy3Abnormal"
                                                ${page.checked('pg1_phy3Abnormal')} @oscar.formDB
                                                               dbType="tinyint(1)"/></td>
                                        <td colspan="2"><textarea name="pg1_phy3Comm"
                                                                  style="width: 100%" cols="30" rows="1" @oscar.formDB
                                                                  dbType="varchar(255)"><carlos:encode value="${page.values['pg1_phy3Comm']}"/></textarea>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td>

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td width="15%"><fmt:message key='form.bcnewborn.eent'/></td>
                                        <td width="10%"><input type="checkbox" name="pg1_phy4Eent"
                                                ${page.checked('pg1_phy4Eent')} @oscar.formDB
                                                               dbType="tinyint(1)"/></td>
                                        <td width="20%"><input type="checkbox" name="pg1_phy4Cleft"
                                                ${page.checked('pg1_phy4Cleft')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Cleft Lip/Palate<br>
                                            <input type="checkbox" name="pg1_phy4Micro"
                                                    ${page.checked('pg1_phy4Micro')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Micrognathia
                                        </td>
                                        <td width="20%"><input type="checkbox" name="pg1_phy4Susp"
                                                ${page.checked('pg1_phy4Susp')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Suspected Choanal atresia
                                        </td>
                                        <td><textarea name="pg1_phy4Comm" style="width: 100%"
                                                      cols="30" rows="2" @oscar.formDB
                                                      dbType="varchar(255)"><carlos:encode value="${page.values['pg1_phy4Comm']}"/></textarea>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td>

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td width="15%"><fmt:message key='form.bcnewborn.respiratory'/></td>
                                        <td width="10%"><input type="checkbox" name="pg1_phy5Normal"
                                                ${page.checked('pg1_phy5Normal')} @oscar.formDB
                                                               dbType="tinyint(1)"/></td>
                                        <td width="20%"><input type="checkbox" name="pg1_phy5Grunt"
                                                ${page.checked('pg1_phy5Grunt')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Grunting<br>
                                            <input type="checkbox" name="pg1_phy5Nasal"
                                                    ${page.checked('pg1_phy5Nasal')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Nasal Flaring<br>
                                            <input type="checkbox" name="pg1_phy5Retract"
                                                    ${page.checked('pg1_phy5Retract')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Retracting
                                        </td>
                                        <td width="22%"><input type="checkbox"
                                                               name="pg1_phy5Shallow"
                                                ${page.checked('pg1_phy5Shallow')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Shallow breathing<br>
                                            <input type="checkbox" name="pg1_phy5Tachy"
                                                    ${page.checked('pg1_phy5Tachy')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Tachypnea
                                        </td>
                                        <td><textarea name="pg1_phy5Comm" style="width: 100%"
                                                      cols="30" rows="2" @oscar.formDB
                                                      dbType="varchar(255)"><carlos:encode value="${page.values['pg1_phy5Comm']}"/></textarea>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td>

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td width="15%"><fmt:message key='form.bcnewborn.cvs'/></td>
                                        <td width="10%"><input type="checkbox" name="pg1_phy6Normal"
                                                ${page.checked('pg1_phy6Normal')} @oscar.formDB
                                                               dbType="tinyint(1)"/></td>
                                        <td width="20%"><input type="checkbox" name="pg1_phy6Murmur"
                                                ${page.checked('pg1_phy6Murmur')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Murmur<br>
                                            <input type="checkbox" name="pg1_phy6Central"
                                                    ${page.checked('pg1_phy6Central')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Central Cyanosis
                                        </td>
                                        <td width="30%"><input type="checkbox" name="pg1_phy6Abn"
                                                ${page.checked('pg1_phy6Abn')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Abn./ Delayed femoral pulses<br>
                                            <input type="checkbox" name="pg1_phy6AbnRate"
                                                    ${page.checked('pg1_phy6AbnRate')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Abnormal rate/rhythm
                                        </td>
                                        <td><textarea name="pg1_phy6Comm" style="width: 100%"
                                                      cols="30" rows="2" @oscar.formDB
                                                      dbType="varchar(255)"><carlos:encode value="${page.values['pg1_phy6Comm']}"/></textarea>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td>

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td width="15%"><fmt:message key='form.bcnewborn.abdomen'/></td>
                                        <td width="10%"><input type="checkbox" name="pg1_phy7Normal"
                                                ${page.checked('pg1_phy7Normal')} @oscar.formDB
                                                               dbType="tinyint(1)"/></td>
                                        <td width="20%"><input type="checkbox" name="pg1_phy7Scaph"
                                                ${page.checked('pg1_phy7Scaph')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Scaphoid<br>
                                            <input type="checkbox" name="pg1_phy7Distention"
                                                    ${page.checked('pg1_phy7Distention')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Distention<br>
                                            <input type="checkbox" name="pg1_phy7Hepato"
                                                    ${page.checked('pg1_phy7Hepato')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Hepatomegaly
                                        </td>
                                        <td width="20%"><input type="checkbox" name="pg1_phy7Spleno"
                                                ${page.checked('pg1_phy7Spleno')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Splenomegaly<br>
                                            <input type="checkbox" name="pg1_phy7Abn"
                                                    ${page.checked('pg1_phy7Abn')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Abnormal mass
                                        </td>
                                        <td><textarea name="pg1_phy7Comm" style="width: 100%"
                                                      cols="30" rows="2" @oscar.formDB
                                                      dbType="varchar(255)"><carlos:encode value="${page.values['pg1_phy7Comm']}"/></textarea>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td>

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td width="15%"><fmt:message key='form.bcnewborn.umbilicalCord'/></td>
                                        <td width="10%"><input type="checkbox"
                                                               name="pg1_phy8Umbilical"
                                                ${page.checked('pg1_phy8Umbilical')} @oscar.formDB
                                                               dbType="tinyint(1)"/></td>
                                        <td width="20%"><input type="checkbox" name="pg1_phy8Mec"
                                                ${page.checked('pg1_phy8Mec')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Mec. Stain<br>
                                            <input type="checkbox" name="pg1_phy8Vess"
                                                    ${page.checked('pg1_phy8Vess')} @oscar.formDB
                                                   dbType="tinyint(1)"/> 2 Vessels
                                        </td>
                                        <td width="20%"><input type="checkbox" name="pg1_phy8Thin"
                                                ${page.checked('pg1_phy8Thin')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Thin
                                        </td>
                                        <td><textarea name="pg1_phy8Comm" style="width: 100%"
                                                      cols="30" rows="2" @oscar.formDB
                                                      dbType="varchar(255)"><carlos:encode value="${page.values['pg1_phy8Comm']}"/></textarea>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td>

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td style="width: 15%"><fmt:message key='form.bcnewborn.genitorectal'/></td>
                                        <td width="10%"><input type="checkbox" name="pg1_phy9Genito"
                                                ${page.checked('pg1_phy9Genito')} @oscar.formDB
                                                               dbType="tinyint(1)"/></td>
                                        <td width="20%"><input type="checkbox" name="pg1_phy9Hypos"
                                                ${page.checked('pg1_phy9Hypos')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Hypospadias<br>
                                            <input type="checkbox" name="pg1_phy9Imper"
                                                    ${page.checked('pg1_phy9Imper')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Imperforate anus
                                        </td>
                                        <td width="24%"><input type="checkbox"
                                                               name="pg1_phy9UndesTest"
                                                ${page.checked('pg1_phy9UndesTest')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Undescended testes
                                        </td>
                                        <td><textarea name="pg1_phy9Comm" style="width: 100%"
                                                      cols="30" rows="2" @oscar.formDB
                                                      dbType="varchar(255)"><carlos:encode value="${page.values['pg1_phy9Comm']}"/></textarea>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td>

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td style="width: 15%"><fmt:message key='form.bcnewborn.musculoskeletal'/></td>
                                        <td width="10%"><input type="checkbox" name="pg1_phy10Muscu"
                                                ${page.checked('pg1_phy10Muscu')} @oscar.formDB
                                                               dbType="tinyint(1)"/></td>
                                        <td width="20%"><input type="checkbox" name="pg1_phy10Spine"
                                                ${page.checked('pg1_phy10Spine')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Spine<br>
                                            <input type="checkbox" name="pg1_phy10Hip"
                                                    ${page.checked('pg1_phy10Hip')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Hip abnormality
                                        </td>
                                        <td width="24%"><input type="checkbox" name="pg1_phy10Extre"
                                                ${page.checked('pg1_phy10Extre')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Extremity abnormality
                                        </td>
                                        <td><textarea name="pg1_phy10Comm" style="width: 100%"
                                                      cols="30" rows="2" @oscar.formDB
                                                      dbType="varchar(255)"><carlos:encode value="${page.values['pg1_phy10Comm']}"/></textarea>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td>

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td style="width: 15%"><fmt:message key='form.bcnewborn.neurological'/></td>
                                        <td width="10%"><input type="checkbox" name="pg1_phy11Neuro"
                                                ${page.checked('pg1_phy11Neuro')} @oscar.formDB
                                                               dbType="tinyint(1)"/></td>
                                        <td width="20%"><input type="checkbox" name="pg1_phy11Hypo"
                                                ${page.checked('pg1_phy11Hypo')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Hypotonia<br>
                                            <input type="checkbox" name="pg1_phy11Cry"
                                                    ${page.checked('pg1_phy11Cry')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Cry
                                        </td>
                                        <td width="20%"><input type="checkbox"
                                                               name="pg1_phy11Jittery"
                                                ${page.checked('pg1_phy11Jittery')} @oscar.formDB
                                                               dbType="tinyint(1)"/> Jittery<br>
                                            <input type="checkbox" name="pg1_phy11Reflexes"
                                                    ${page.checked('pg1_phy11Reflexes')} @oscar.formDB
                                                   dbType="tinyint(1)"/> Reflexes
                                        </td>
                                        <td><textarea name="pg1_phy11Comm" style="width: 100%"
                                                      cols="30" rows="2" @oscar.formDB
                                                      dbType="varchar(255)"><carlos:encode value="${page.values['pg1_phy11Comm']}"/></textarea>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td>

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td style="width: 15%"><fmt:message key='form.bcnewborn.examOther'/></td>
                                        <td colspan="4"><textarea name="pg1_phy12Other"
                                                                  style="width: 100%" cols="30" rows="2" @oscar.formDB
                                                                  dbType="varchar(255)"><carlos:encode value="${page.values['pg1_phy12Other']}"/></textarea>
                                        </td>
                                    </tr>
                                </table>

                            </td>

                        </tr>
                    </table>


                </td>
            </tr>
        </table>


        <table class="small8" width="100%" border="1" cellspacing="0"
               cellpadding="0">
            <tr>
                <td width="40%"><fmt:message key='form.bcnewborn.hlth'/></td>
                <td>

                    <table class="small9" width="100%" border="0" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <td width="20%">DATE <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                      id="pg1_Date_cal" data-calendar-field="pg1_Date" alt=""> <br>
                                <input type="text" name="pg1_Date" id="pg1_Date" size="10"
                                       maxlength="10" value="${carlos:forHtmlAttribute(page.values['pg1_Date'])}"
                                       @oscar.formDB dbType="date"/></td>
                            <td width="10%"><fmt:message key='form.bcnewborn.time'/><br>
                                <input type="text" name="pg1_Time" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_Time'])}" @oscar.formDB
                                       dbType="time"/></td>
                            <td><fmt:message key='form.bcnewborn.signature'/><br>
                                <input type="text" name="pg1_Signature" size="50" maxlength="80"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_Signature'])}"
                                       @oscar.formDB/> MD/RM
                            </td>
                        </tr>
                    </table>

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
                <td align="right"><b>Edit:</b>Part1 | <a
                        href="form/formbcnewbornpg2?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">Part2
                    <font size=-2>(pg.1)</font></a> | <a
                        href="form/formbcnewbornpg3?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">Part2
                    <font size=-2>(pg.2)</font></a> |
                </td>
                </c:if>
            </tr>
        </table>

        <br>
        <br>
        <br>
        <br>

    </form>
    
    </body>
</html>
