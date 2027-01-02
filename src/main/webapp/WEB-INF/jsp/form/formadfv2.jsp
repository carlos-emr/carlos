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
<fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
<fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
<fmt:message key="global.msgNotSave" var="msgNotSave"/>
<fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDatePrefix"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>MEDICAL HISTORY AND ADMISSION EXAMINATION</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/arStyle.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosClinicalPartA.js" defer="defer"/>
    </head>
    <body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1">
        <%--
        @oscar.formDB Table="formAdfV2"
        @oscar.formDB Field="ID" Type="int(10)" Null="NOT NULL" Key="PRI" Default="" Extra="auto_increment"
        @oscar.formDB Field="demographic_no" Type="int(10)" Null="NOT NULL" Default="'0'"
        @oscar.formDB Field="provider_no" Type="int(10)" Null="" Default="NULL"
        @oscar.formDB Field="formCreated" Type="date" Null="" Default="NULL"
        @oscar.formDB Field="formEdited" Type="timestamp"
        --%>
        <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
              data-start="clinical-part-a"
              data-reset-target="_self"
              data-date-fields="sigDate,influDate,pneuDate"
              data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
              data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
              data-msg-not-save="${carlos:forHtmlAttribute(msgNotSave)}"
              data-msg-invalid-date-prefix="${carlos:forHtmlAttribute(msgInvalidDatePrefix)}">
            <input type="hidden" name="demographic_no"
                   value="${carlos:forHtmlAttribute(page.valueOrDefault('demographic_no', '0'))}"/>
            <input type="hidden" name="formCreated"
                   value="${carlos:forHtmlAttribute(page.valueOrDefault('formCreated', ''))}"/>
            <input type="hidden" name="form_class" value="AdfV2"/>
            <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
            <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
            <input type="hidden" name="submit" value="exit"/>

            <table class="Head hidePrint">
                <tr>
                    <td align="left">
                        <c:if test="${not page.viewOnly}">
                            <input type="submit" value="<fmt:message key='global.save'/>"
                                   data-on-click="clinical.save"/>
                            <input type="submit" value="<fmt:message key='global.saveExit'/>"
                                   data-on-click="clinical.save-exit"/>
                        </c:if>
                        <input type="button" value="<fmt:message key='global.btnExit'/>"
                               data-on-click="clinical.exit"/>
                        <input type="button" value="<fmt:message key='global.btnPrint'/>"
                               data-on-click="clinical.print"/>
                    </td>
                    <c:if test="${not page.viewOnly}">
                        <td align="right"><a
                                href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/decision/annualreview/annualreviewplanner?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}"
                                data-on-click="open-window"
                                data-window="planner"
                                data-window-size="950x700">Planner</a>
                        </td>
                    </c:if>
                </tr>
            </table>

            <table border="0" cellspacing="0" cellpadding="0" width="100%">
                <tr>
                    <th>MEDICAL HISTORY AND ADMISSION EXAMINATION Ver. 2 (<font
                            color="blue"><carlos:encode value="${page.valueOrDefault('c_patientname', '')}" context="html"/>
                    </font>)
                        <input type="hidden" name="c_patientname" size="60" maxlength="60"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('c_patientname', ''))}" @oscar.formDB/>
                    </th>
                </tr>
            </table>

            <table width="100%" border="1" cellspacing="0" cellpadding="0">
                <tr>
                    <td width="20%">SENDING FACILITY:</td>
                    <td width="30%"><input type="text" name="sendFacility"
                                           style="width: 100%" size="60" maxlength="80"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('sendFacility', ''))}" @oscar.formDB/>
                    </td>
                    <td width="20%" align="right">POA/SDM:</td>
                    <td width="30%"><input type="text" name="poaSdm"
                                           style="width: 100%" size="60" maxlength="80"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('poaSdm', ''))}" @oscar.formDB/></td>
                </tr>
                <tr>
                    <td colspan="4">CAPABLE for TREATMENT DECISIONS:
                        &nbsp;&nbsp;&nbsp; <input type="radio" name="capTreatDecY"
                                ${page.checked('capTreatDecY')} @oscar.formDB
                                                  dbType="tinyint(1)" data-group="capTreatDec" data-on-click="clinical.check-radio"/> YES
                        &nbsp;&nbsp;&nbsp; <input type="radio" name="capTreatDecN"
                                ${page.checked('capTreatDecN')} @oscar.formDB
                                                  dbType="tinyint(1)" data-group="capTreatDec" data-on-click="clinical.check-radio"/> NO
                    </td>
                </tr>
                <tr>
                    <td>ADVANCE DIRECTIVES:</td>
                    <td colspan="3"><input type="text" name="advDirective"
                                           style="width: 100%" size="100" maxlength="100"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('advDirective', ''))}" @oscar.formDB/>
                    </td>
                </tr>
            </table>

            <table width="100%" border="1" cellspacing="0" cellpadding="0">
                <tr>
                    <td>ACTIVE PROBLEMS: <textarea name="actProblem"
                                                   style="width: 100%" cols="80" rows="3" @oscar.formDB
                                                   dbType="text"><carlos:encode value="${page.valueOrDefault('actProblem', '')}" context="html"/></textarea>
                    </td>
                </tr>
                <tr>
                    <td>PAST/INACTIVE PROBLEMS: <textarea name="inactProblem"
                                                          style="width: 100%" cols="80" rows="3" @oscar.formDB
                                                          dbType="text"><carlos:encode value="${page.valueOrDefault('inactProblem', '')}" context="html"/></textarea>
                    </td>
                </tr>
                <tr>
                    <td>COURSE OVER THE YEAR: <textarea name="courseOverYear"
                                                        style="width: 100%" cols="80" rows="3" @oscar.formDB
                                                        dbType="text"><carlos:encode value="${page.valueOrDefault('courseOverYear', '')}" context="html"/></textarea>
                    </td>
                </tr>
                <tr>
                    <td>MEDICATIONS: <textarea name="medications"
                                               style="width: 100%" cols="80" rows="3" @oscar.formDB
                                               dbType="text"><carlos:encode value="${page.valueOrDefault('medications', '')}" context="html"/></textarea>
                    </td>
                </tr>
                <tr>
                    <td>ALLERGIES: <input type="text" name="allergy"
                                          style="width: 100%" size="100" maxlength="255"
                                          value="${carlos:forHtmlAttribute(page.valueOrDefault('allergy', ''))}" @oscar.formDB/></td>
                </tr>
                <tr>
                    <td>DIET: <input type="text" name="diet" style="width: 100%"
                                     size="100" maxlength="255"
                                     value="${carlos:forHtmlAttribute(page.valueOrDefault('diet', ''))}" @oscar.formDB/></td>
                </tr>
                <tr>
                    <td>IMMUNIZATIONS: INFLUENZA date: <input type="text"
                                                              name="influDate" size="10" maxlength="10"
                                                              value="${carlos:forHtmlAttribute(page.valueOrDefault('influDate', ''))}"
                                                              @oscar.formDB
                                                              dbType="date"/> PNEUMOCOCCAL date: <input type="text"
                                                                                                        name="pneuDate"
                                                                                                        size="10"
                                                                                                        maxlength="10"
                                                                                                        value="${carlos:forHtmlAttribute(page.valueOrDefault('pneuDate', ''))}"
                                                                                                        @oscar.formDB
                                                                                                        dbType="date"/></td>
                </tr>
                <tr>
                    <td>MANTOUX date and response: <input type="text"
                                                          name="mantDateRes" size="30" maxlength="50"
                                                          value="${carlos:forHtmlAttribute(page.valueOrDefault('mantDateRes', ''))}"
                                                          @oscar.formDB/>
                        OTHERS: <input type="text" name="immuOthers" size="30" maxlength="50"
                                       value="${carlos:forHtmlAttribute(page.valueOrDefault('immuOthers', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr>
                    <td>PERTINENT LABS / INVESTIGATIONS: <textarea
                            name="pertLabInvest" style="width: 100%" cols="80" rows="2"
                            @oscar.formDB dbType="text"><carlos:encode value="${page.valueOrDefault('pertLabInvest', '')}" context="html"/></textarea>
                    </td>
                </tr>
            </table>

            <table width="100%" border="1" cellspacing="0" cellpadding="0">
                <tr>
                    <th colspan="2">TARGETTED REVIEW OF SYSTEMS</th>
                </tr>
                <tr>
                    <td width="22%">Communication:</td>
                    <td><input type="text" name="communication" style="width: 100%"
                               size="80" maxlength="100"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('communication', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr>
                    <td><font size="-1"> Appetite/Dysphagia/Weight Loss:</font></td>
                    <td><input type="text" name="appetDysphWeight"
                               style="width: 100%" size="80" maxlength="100"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('appetDysphWeight', ''))}"
                               @oscar.formDB/></td>
                </tr>
                <tr>
                    <td>Sleep / Energy:</td>
                    <td><input type="text" name="sleepEnergy" style="width: 100%"
                               size="80" maxlength="100"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('sleepEnergy', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr>
                    <td>Depressive Symptoms:</td>
                    <td><input type="text" name="depreSymptom" style="width: 100%"
                               size="80" maxlength="100"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('depreSymptom', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr>
                    <td>Problem Behaviours:</td>
                    <td><input type="text" name="problemBehav" style="width: 100%"
                               size="80" maxlength="100"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('problemBehav', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr>
                    <td>Functional Status:</td>
                    <td><input type="text" name="funcStatus" style="width: 100%"
                               size="80" maxlength="100"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('funcStatus', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr>
                    <td>Falls/Fractures:</td>
                    <td><input type="text" name="fallFracture" style="width: 100%"
                               size="80" maxlength="100"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('fallFracture', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr>
                    <td>Pain:</td>
                    <td><input type="text" name="pain" style="width: 100%" size="80"
                               maxlength="100" value="${carlos:forHtmlAttribute(page.valueOrDefault('pain', ''))}"
                               @oscar.formDB/></td>
                </tr>
                <tr>
                    <td>Continence:</td>
                    <td><input type="text" name="continence" style="width: 100%"
                               size="80" maxlength="100"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('continence', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr>
                    <td>Skin:</td>
                    <td><input type="text" name="sysSkin" style="width: 100%"
                               size="80" maxlength="100"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('sysSkin', ''))}" @oscar.formDB/></td>
                </tr>
                <tr>
                    <td>Social/Supports:</td>
                    <td><input type="text" name="socialSupp" style="width: 100%"
                               size="80" maxlength="100"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('socialSupp', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr>
                    <td>Other:</td>
                    <td><input type="text" name="sysOther" style="width: 100%"
                               size="80" maxlength="100"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('sysOther', ''))}" @oscar.formDB/></td>
                </tr>
            </table>

            <table width="100%" border="1" cellspacing="0" cellpadding="0">
                <tr>
                    <th colspan="8">TARGETTED PHYSICAL EXAMINATION:</th>
                </tr>
                <tr>
                    <td width="10%" align="right">Weight (kg):</td>
                    <td width="15%"><input type="text" name="phyWeight"
                                           style="width: 100%" size="10" maxlength="10"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phyWeight', ''))}" @oscar.formDB/>
                    </td>
                    <td width="10%" align="right">Height:</td>
                    <td width="15%"><input type="text" name="phyHeight"
                                           style="width: 100%" size="10" maxlength="10"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phyHeight', ''))}" @oscar.formDB/>
                    </td>
                    <td width="10%" align="right">BP:lying</td>
                    <td width="15%"><input type="text" name="phyBPlying"
                                           style="width: 100%" size="10" maxlength="16"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phyBPlying', ''))}" @oscar.formDB/>
                    </td>
                    <td width="10%" align="right">BP:Standing</td>
                    <td width="15%"><input type="text" name="phyBPStanding"
                                           style="width: 100%" size="10" maxlength="16"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phyBPStanding', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr align="right">
                    <td>General Appearance:</td>
                    <td colspan="7"><input type="text" name="phyGenAppear"
                                           style="width: 100%" size="80" maxlength="100"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phyGenAppear', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr>
                    <td align="right">Eyes:</td>
                    <td colspan="3"><input type="text" name="phyEyes"
                                           style="width: 100%" size="30" maxlength="50"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phyEyes', ''))}" @oscar.formDB/></td>
                    <td align="right">Ears:</td>
                    <td colspan="3"><input type="text" name="phyEars"
                                           style="width: 100%" size="30" maxlength="50"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phyEars', ''))}" @oscar.formDB/></td>
                </tr>
                <tr>
                    <td align="right">Oral hygeine:</td>
                    <td colspan="3"><input type="text" name="phyOralHygeine"
                                           style="width: 100%" size="30" maxlength="50"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phyOralHygeine', ''))}" @oscar.formDB/>
                    </td>
                    <td align="right">Breast:</td>
                    <td colspan="3"><input type="text" name="phyBreast"
                                           style="width: 100%" size="30" maxlength="50"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phyBreast', ''))}" @oscar.formDB/>
                    </td>
                </tr>
            </table>
            <table width="100%" border="1" cellspacing="0" cellpadding="0">
                <tr align="right">
                    <td width="15%">Cardiac: heart sounds:</td>
                    <td width="18%"><input type="text" name="phyCardHeartSound"
                                           style="width: 100%" size="20" maxlength="30"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phyCardHeartSound', ''))}"
                                           @oscar.formDB/></td>
                    <td width="15%">Peripheral pulses / edema</td>
                    <td width="18%"><input type="text" name="phyPeriPulse"
                                           style="width: 100%" size="20" maxlength="30"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phyPeriPulse', ''))}" @oscar.formDB/>
                    </td>
                    <td width="10%">Other</td>
                    <td><input type="text" name="phyOther" style="width: 100%"
                               size="20" maxlength="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('phyOther', ''))}" @oscar.formDB/></td>
                </tr>
                <tr align="right">
                    <td>Respiratory:</td>
                    <td colspan="5"><input type="text" name="phyRespiratory"
                                           style="width: 100%" size="80" maxlength="100"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phyRespiratory', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr align="right">
                    <td>Neurological: Gait/Mobility</td>
                    <td><input type="text" name="phyNeurological"
                               style="width: 100%" size="20" maxlength="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('phyNeurological', ''))}"
                               @oscar.formDB/></td>
                    <td>Reflexes</td>
                    <td><input type="text" name="phyReflexes" style="width: 100%"
                               size="20" maxlength="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('phyReflexes', ''))}" @oscar.formDB/>
                    </td>
                    <td>Babinski</td>
                    <td><input type="text" name="phyBabinski" style="width: 100%"
                               size="20" maxlength="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('phyBabinski', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr align="right">
                    <td>Power</td>
                    <td><input type="text" name="phyPower" style="width: 100%"
                               size="20" maxlength="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('phyPower', ''))}" @oscar.formDB/></td>
                    <td>Tone</td>
                    <td><input type="text" name="phyTone" style="width: 100%"
                               size="20" maxlength="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('phyTone', ''))}" @oscar.formDB/></td>
                    <td>Other</td>
                    <td><input type="text" name="phyPowerOther" style="width: 100%"
                               size="20" maxlength="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('phyPowerOther', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr align="right">
                    <td colspan="2">MMSE: <input type="text" name="phyMMSE"
                                                 size="20" maxlength="20"
                                                 value="${carlos:forHtmlAttribute(page.valueOrDefault('phyMMSE', ''))}" @oscar.formDB/> /
                        30 Comment
                    </td>
                    <td colspan="4"><input type="text" name="phyComment"
                                           style="width: 100%" size="60" maxlength="80"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phyComment', ''))}" @oscar.formDB/>
                    </td>
                </tr>
                <tr align="right">
                    <td>Skin:</td>
                    <td colspan="5"><input type="text" name="phySkin"
                                           style="width: 100%" size="80" maxlength="100"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phySkin', ''))}" @oscar.formDB/></td>
                </tr>
                <tr align="right">
                    <td>Abdomen/Rectal<br>
                        <font size="-2">(if indicated)</font>:
                    </td>
                    <td colspan="5"><input type="text" name="phyAbdomen"
                                           style="width: 100%" size="60" maxlength="80"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('phyAbdomen', ''))}" @oscar.formDB/>
                    </td>
                </tr>
            </table>

            <table width="100%" border="1" cellspacing="0" cellpadding="0">
                <tr>
                    <th colspan="2">IDENTIFICATION OF HIGH RISK PROBLEMS AND PLAN OF
                        CARE:
                    </th>
                </tr>
                <tr>
                    <th width="50%">High Risk Problem:</th>
                    <th>Investigations/ Plan of Care:</th>
                </tr>
                <tr>
                    <td><input type="text" name="highRiskProb1" style="width: 100%"
                               size="60" maxlength="80"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('highRiskProb1', ''))}" @oscar.formDB/>
                    </td>
                    <td><input type="text" name="investPlanCare1"
                               style="width: 100%" size="60" maxlength="80"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('investPlanCare1', ''))}"
                               @oscar.formDB/></td>
                </tr>
                <tr>
                    <td><input type="text" name="highRiskProb2" style="width: 100%"
                               size="60" maxlength="80"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('highRiskProb2', ''))}" @oscar.formDB/>
                    </td>
                    <td><input type="text" name="investPlanCare2"
                               style="width: 100%" size="60" maxlength="80"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('investPlanCare2', ''))}"
                               @oscar.formDB/></td>
                </tr>
                <tr>
                    <td><input type="text" name="highRiskProb3" style="width: 100%"
                               size="60" maxlength="80"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('highRiskProb3', ''))}" @oscar.formDB/>
                    </td>
                    <td><input type="text" name="investPlanCare3"
                               style="width: 100%" size="60" maxlength="80"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('investPlanCare3', ''))}"
                               @oscar.formDB/></td>
                </tr>
                <tr>
                    <td><input type="text" name="highRiskProb4" style="width: 100%"
                               size="60" maxlength="80"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('highRiskProb4', ''))}" @oscar.formDB/>
                    </td>
                    <td><input type="text" name="investPlanCare4"
                               style="width: 100%" size="60" maxlength="80"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('investPlanCare4', ''))}"
                               @oscar.formDB/></td>
                </tr>
            </table>

            <table width="100%" border="1" cellspacing="0" cellpadding="0">
                <tr>
                    <td title="yyyy/mm/dd" width="30%">Date of assessment: <input
                            type="text" name="sigDate" size="10" maxlength="10"
                            value="${carlos:forHtmlAttribute(page.valueOrDefault('sigDate', ''))}" @oscar.formDB
                            dbType="date"/></td>
                    <td>Signature : <input type="text" name="signature" size="50"
                                           maxlength="60" value="${carlos:forHtmlAttribute(page.valueOrDefault('signature', ''))}"
                                           @oscar.formDB/></td>
                    <td>Name : <input type="text" name="sigName" size="50"
                                      maxlength="60" value="${carlos:forHtmlAttribute(page.valueOrDefault('sigName', ''))}"
                                      @oscar.formDB/></td>
                </tr>
            </table>

            <table class="Head hidePrint">
                <tr>
                    <td>
                        <c:if test="${not page.viewOnly}">
                            <input type="submit" value="<fmt:message key='global.save'/>"
                                   data-on-click="clinical.save"/>
                            <input type="submit" value="<fmt:message key='global.saveExit'/>"
                                   data-on-click="clinical.save-exit"/>
                        </c:if>
                        <input type="button" value="<fmt:message key='global.btnExit'/>"
                               data-on-click="clinical.exit"/>
                        <input type="button" value="<fmt:message key='global.btnPrint'/>"
                               data-on-click="clinical.print"/>
                    </td>
                    <c:if test="${not page.viewOnly}">
                        <td align="right"><a
                                href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/decision/annualreview/annualreviewplanner?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}"
                                data-on-click="open-window"
                                data-window="planner"
                                data-window-size="950x700">Planner</a>
                        </td>
                    </c:if>
                </tr>
            </table>
        </form>
    </body>
</html>
