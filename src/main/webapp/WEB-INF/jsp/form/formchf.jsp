<%--

    Copyright (c) 2007 Peter Hutten-Czapski based on OSCAR general requirements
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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarTexts"/>
<fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
<fmt:message key="global.msgNotSave" var="msgNotSave"/>
<fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDatePrefix"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Congestive Heart Failure Record</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <style type="text/css" media="print">
            .hideprint {
                display: none;
            }

            body {
                font-size: 100%;
            }

            td {
                font-family: Arial, Verdana, Helvetica, sans-serif;
                font-size: 60%;
            }

            input {
                font-family: Arial, Verdana, Helvetica, sans-serif;
                font-size: 90%;
            }
        </style>
        <style type="text/css" media="screen">
            body {
                font-size: 100%;
            }

            td {
                font-family: Arial, Verdana, Helvetica, sans-serif;
                font-size: 90%;
            }

            .fine {
                font-family: Arial, Verdana, Helvetica, sans-serif;
                font-size: 80%;
            }

            input {
                border: 2px solid #ccc;
            }

            input:focus {
                border: 2px solid #000;
            }
        </style>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosChfForm.js" defer="defer"/>
    </head>
    <body bgproperties="fixed" class="chfform" bgcolor="#EEEEFF" topmargin="0" leftmargin="0" rightmargin="0">
        <c:if test="${page.sexMismatch}">
            <div role="alert" data-chf-sex-discrepancy="true"
                 style="background-color: #fff3cd; border: 1px solid #856404; color: #533f03; padding: 8px 12px; margin: 6px; font-family: Arial, Verdana, Helvetica, sans-serif; font-size: 90%;">
                <strong>Sex mismatch warning:</strong>
                The sex saved on this CHF record (<carlos:encode value="${empty page.recordSex ? 'missing' : page.recordSex}" context="html"/>) does not match the patient's chart sex (<carlos:encode value="${page.normalizedChartSex}" context="html"/>).
                Older CHF forms could overwrite sex to F when calculating eGFR. Saved eGFR values are shown unchanged; confirm the patient's sex before recalculating or saving.
            </div>
        </c:if>
        <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
              data-start="chf-form"
              data-chart-sex="${carlos:forHtmlAttribute(page.chartSex)}"
              data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
              data-msg-not-save="${carlos:forHtmlAttribute(msgNotSave)}"
              data-msg-invalid-date-prefix="${carlos:forHtmlAttribute(msgInvalidDatePrefix)}">
            <input type="hidden" name="demographic_no"
                   value="${carlos:forHtmlAttribute(page.valueOrDefault('demographic_no', '0'))}"/>
            <input type="hidden" name="ID"
                   value="${carlos:forHtmlAttribute(page.valueOrDefault('ID', '0'))}"/>
            <input type="hidden" name="provider_no"
                   value="${carlos:forHtmlAttribute(page.providerNo)}"/>
            <input type="hidden" name="form_class" value="chf"/>
            <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
            <input type="hidden" name="sex"
                   value="${carlos:forHtmlAttribute(page.valueOrDefault('sex', ''))}"/>
            <input type="hidden" name="formCreated"
                   value="${carlos:forHtmlAttribute(page.valueOrDefault('formCreated', ''))}"/>

            <table class="hideprint" bgcolor="#778899" width="100%">
                <!-- hideprint class is defined in our CSS not to display on print, color is slate grey -->
                <tr>
                    <td align="left">
                        <input type="hidden" name="submit" value="exit"/>
                        <input type="submit" value="<fmt:message key='global.save'/>"
                               data-on-click="chf.save"/>
                        <input type="submit" value="<fmt:message key='global.saveExit'/>"
                               data-on-click="chf.save-exit"/>
                        <input type="submit" value="<fmt:message key='global.btnExit'/>"
                               data-on-click="chf.exit"/>
                        <input type="button" value="<fmt:message key='global.btnPrint'/>"
                               data-on-click="chf.print"/>
                    </td>
                    <td>
                        <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/form/chf"
                           data-on-click="open-window"
                           data-window="planner"
                           data-window-size="960x700">Tips</a>&nbsp;&nbsp;
                        <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/form/formlabreq07?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=0&amp;provNo=${carlos:forUriComponent(page.providerNo)}&amp;labType=CHF"
                           data-on-click="open-window"
                           data-window="LabReq"
                           data-window-size="960x700">LAB</a>
                    </td>
                </tr>
            </table>

            <div align="left">
            <table width="0" border="2" cellspacing="0">
                <tr valign="top">
                    <td width="100%" colspan="6">
                        <table border="0">
                            <tr valign="top">
                                <td width="33%">Patient Name: <input type="hidden"
                                                                     name="pName"
                                                                     value="${carlos:forHtmlAttribute(page.valueOrDefault('pName', ''))}"/><carlos:encode value="${page.valueOrDefault('pName', '')}" context="html"/>
                                    <br>
                                    DOB: <input type="hidden" name="birthDate"
                                                value="${carlos:forHtmlAttribute(page.valueOrDefault('birthDate', '0'))}"/><carlos:encode value="${page.valueOrDefault('birthDate', '0')}" context="html"/>
                                </td>
                                <td width="33%">Diagnosis: <input tabindex="1" type="checkbox"
                                                                  name="SHFDx"
                                                                  id="SHFDx" ${page.checked('SHFDx')}><label
                                        for="SHFDx"> Systolic Heart Failure</label><BR>
                                    (LVEF&lt;40% - consider ICD if &lt;30%)
                                </td>
                                <td width="33%"><input tabindex="2" type="checkbox"
                                                       name="PSFDx"
                                                       id="PSFDx" ${page.checked('PSFDx')}><label
                                        for="PSFDx"> Heart Failure with Preserved Systolic
                                    Function (PSF)</label></td>
                            </tr>
                        </table>

                        Annual Influenza Vaccine: <input tabindex="3" type="text"
                                                         class="CHFInput" name="dateFlu" id="dateFlu"
                                                         data-on-change="chf.check-pattern" data-pattern="^20\d{2}/\d{2}/\d{2}$" data-message="The immunisation date should be in the format 20YY/MM/DD"
                                                         size="10" value="${carlos:forHtmlAttribute(page.valueOrDefault('dateFlu', ''))}"/>
                        <img
                                src="${pageContext.request.contextPath}/images/cal.gif" class="hideprint" id="dateFlu_cal" alt="Calendar">

                        Pneumococcal Vaccine: <input tabindex="4" type="text"
                                                     class="CHFInput" name="datePneumo" id="datePneumo"
                                                     data-on-change="chf.check-pattern" data-pattern="^\d{4}/\d{2}/\d{2}$" data-message="The immunisation date should be in the format YYYY/MM/DD"
                                                     size="10" value="${carlos:forHtmlAttribute(page.valueOrDefault('datePneumo', ''))}"/> <img
                            src="${pageContext.request.contextPath}/images/cal.gif" class="hideprint" id="datePneumo_cal" alt="Calendar">
                        <span class="fine"> (A single re-immunization is appropriate
			after 5 years.)</span></td>
                </tr>


                <tr valign="top">
                    <td width="100%" bgcolor="#F3F3F3" colspan="6"><b>Initial
                        Investigations</b></td>
                </tr>
                <tr valign="top">
                    <td colspan="6">
                        <table border="0">
                            <tr valign="top">
                                <td width="47%"><u>Laboratory Testing to Assist Diagnosis:</u>
                                    <br>
                                    Echocardiography: <input tabindex="5" type="text" class="CHFInput"
                                                             name="dateEcho" id="dateEcho"
                                                             data-on-change="chf.check-pattern" data-pattern="^(19|20)\d{2}/\d{2}/\d{2}$" data-message="The echocardiography date should be in the format YYYY/MM/DD"
                                                             size="10"
                                                             value="${carlos:forHtmlAttribute(page.valueOrDefault('dateEcho', ''))}"/> <img
                                            src="${pageContext.request.contextPath}/images/cal.gif" class="hideprint" id="dateEcho_cal" alt="Calendar"><br>
                                    <span class="fine">consider echo within first yr of
					diagnosis</span> <br>
                                    Chest radiograph: <input tabindex="6" type="text" class="CHFInput"
                                                             name="dateCXR" id="dateCXR"
                                                             data-on-change="chf.check-pattern" data-pattern="^(19|20)\d{2}/\d{2}/\d{2}$" data-message="The radiography date should be in the format YYYY/MM/DD"
                                                             size="10" value="${carlos:forHtmlAttribute(page.valueOrDefault('dateCXR', ''))}"/>
                                    <img
                                            src="${pageContext.request.contextPath}/images/cal.gif" class="hideprint" id="dateCXR_cal" alt="Calendar">
                                    <br>
                                    <input tabindex="7" type="checkbox" name="CXRedema" id="CXRedema"
                                            ${page.checked('CXRedema')}> <label
                                            for="CXRedema"> interstitial edema </label> <input tabindex="8"
                                                                                               type="checkbox"
                                                                                               name="CXRcardiomegaly"
                                                                                               id="CXRcardiomegaly"
                                            ${page.checked('CXRcardiomegaly')}> <label
                                            for="CXRcardiomegaly"> cardiomegaly </label> <input tabindex="9"
                                                                                                type="checkbox"
                                                                                                name="CXReffusion"
                                                                                                id="CXReffusion"
                                            ${page.checked('CXReffusion')}> <label
                                            for="CXReffusion"> pleural effusion</label> Electrocardiogram: <input
                                            tabindex="10" type="text" class="CHFInput" name="dateEKG"
                                            id="dateEKG"
                                            data-on-change="chf.check-pattern" data-pattern="^(19|20)\d{2}/\d{2}/\d{2}$" data-message="The electrocardiography date should be in the format YYYY/MM/DD"
                                            size="10" value="${carlos:forHtmlAttribute(page.valueOrDefault('dateEKG', ''))}"/> <img
                                            src="${pageContext.request.contextPath}/images/cal.gif" class="hideprint" id="dateEKG_cal" alt="Calendar">
                                </td>
                                <td width="6%">&nbsp;</td>
                                <td width="47%"><u>Laboratory Testing to Identify Systemic
                                    Disorders:</u> <br>
                                    <i>If diagnostic suspicion is high consider:</i> <br>
                                    <input tabindex="11" type="checkbox" name="CBC" id="CBC"
                                            ${page.checked('CBC')}><label for="CBC">
                                        CBC </label> <input tabindex="12" type="checkbox" name="lytes" id="lytes"
                                            ${page.checked('lytes')}><label for="lytes">
                                        electrolytes </label> <input tabindex="13" type="checkbox" name="creat"
                                                                     id="creat" ${page.checked('creat')}><label
                                            for="creat"> renal function </label> <input tabindex="14"
                                                                                        type="checkbox" name="ua"
                                                                                        id="ua"
                                            ${page.checked('ua')}><label for="ua">
                                        urinalysis </label> <br>
                                    <input tabindex="15" type="checkbox" name="RBS" id="RBS"
                                            ${page.checked('RBS')}><label for="RBS">
                                        glucose </label> <input tabindex="16" type="checkbox" name="lipids"
                                                                id="lipids" ${page.checked('lipids')}><label
                                            for="lipids"> lipids </label> <input tabindex="17" type="checkbox"
                                                                                 name="LFT"
                                                                                 id="LFT" ${page.checked('LFT')}><label
                                            for="LFT"> liver enzymes </label> <input tabindex="18"
                                                                                     type="checkbox" name="TSH" id="TSH"
                                            ${page.checked('TSH')}><label for="TSH">
                                        thyroid </label></td>
                            </tr>
                        </table>
                    </td>
                </tr>


                <tr valign="top">
                    <td width="26%" bgcolor="#D9D9D9" colspan="3"><b>Required
                        Elements of Care</b></td>
                    <td width="23%" bgcolor="#D9D9D9">Date:<input tabindex="19"
                                                                  type="text" class="CHFInput" name="date1" id="date1"
                                                                  size="10"
                                                                  value="${carlos:forHtmlAttribute(page.valueOrDefault('date1', ''))}"/> <img
                            src="${pageContext.request.contextPath}/images/cal.gif" class="hideprint" id="date1_cal" alt="Calendar"></td>
                    <td width="24%" bgcolor="#D9D9D9">Date:<input tabindex="119"
                                                                  type="text" class="CHFInput" name="date2" id="date2"
                                                                  size="10"
                                                                  value="${carlos:forHtmlAttribute(page.valueOrDefault('date2', ''))}"/> <img
                            src="${pageContext.request.contextPath}/images/cal.gif" class="hideprint" id="date2_cal" alt="Calendar"></td>
                    <td width="25%" bgcolor="#D9D9D9">Date:<input tabindex="219"
                                                                  type="text" class="CHFInput" name="date3" id="date3"
                                                                  size="10"
                                                                  value="${carlos:forHtmlAttribute(page.valueOrDefault('date3', ''))}"/> <img
                            src="${pageContext.request.contextPath}/images/cal.gif" class="hideprint" id="date3_cal" alt="Calendar"></td>
                </tr>
                <tr valign="top">
                    <td width="5%" bgcolor="#E6E6E6" rowspan="8"><b>Physical
                        Examination *</b></td>
                    <td width="21%" colspan="2">Weight</td>
                    <td width="23%"><span class="hideprint"><input
                            tabindex="20" type="text" style="background: #eeeeff"
                            data-on-change="chf.weight-convert" data-target="weight1" size="3" maxlength="5">&nbsp;lb
			&rarr; &nbsp;</span> <input tabindex="21" type="text" class="CHFTextarea"
                                        name="weight1"
                                        data-on-change="chf.check-pattern" data-pattern="^\d{2,3}(\.\d)?$" data-message="Adult weight in kilograms is usually between 40 and 150 (enter just the number)"
                                        size="3" maxlength="5"
                                        value="${carlos:forHtmlAttribute(page.valueOrDefault('weight1', ''))}"/>kg
                    </td>
                    <td width="24%"><span class="hideprint"><input
                            tabindex="120" type="text" style="background: #eeeeff"
                            data-on-change="chf.weight-convert" data-target="weight2" size="3" maxlength="4">&nbsp;lb
			&rarr; &nbsp;</span> <input tabindex="121" type="text" class="CHFTextarea"
                                        name="weight2"
                                        data-on-change="chf.check-pattern" data-pattern="^\d{2,3}(\.\d)?$" data-message="Adult weight in kilograms is usually between 40 and 150 (enter just the number)"
                                        size="3" maxlength="5"
                                        value="${carlos:forHtmlAttribute(page.valueOrDefault('weight2', ''))}"/>kg
                    </td>
                    <td width="25%"><span class="hideprint"><input
                            tabindex="220" type="text" style="background: #eeeeff"
                            data-on-change="chf.weight-convert" data-target="weight3" size="3" maxlength="4">&nbsp;lb
			&rarr; &nbsp;</span> <input tabindex="221" type="text" class="CHFTextarea"
                                        name="weight3"
                                        data-on-change="chf.check-pattern" data-pattern="^\d{2,3}(\.\d)?$" data-message="Adult weight in kilograms is usually between 40 and 150 (enter just the number)"
                                        size="3" maxlength="5"
                                        value="${carlos:forHtmlAttribute(page.valueOrDefault('weight3', ''))}"/>kg
                    </td>
                </tr>

                <tr valign="top">
                    <td width="21%" colspan="2">Symptoms of Heart Failure</td>
                    <td width="23%"><input tabindex="22" type="checkbox"
                                           name="fatigue1" id="fatigue1" data-on-click="chf.set-nyha" data-visit="1"
                            ${page.checked('fatigue1')}><label
                            for="fatigue1"> Fatigue</label> <br>
                        <input tabindex="23" type="checkbox" name="dizzy1" id="dizzy1"
                               data-on-click="chf.set-nyha" data-visit="1" ${page.checked('dizzy1')}><label
                                for="dizzy1"> Dizziness</label> <br>
                        <input tabindex="24" type="checkbox" name="SOBOE1" id="SOBOE1"
                               data-on-click="chf.set-nyha" data-visit="1" ${page.checked('SOBOE1')}><label
                                for="SOBOE1"> Dyspnea on exertion</label> <br>
                        <input tabindex="25" type="checkbox" name="SOBresting1"
                               id="SOBresting1" data-on-click="chf.set-nyha" data-visit="1"
                        ${page.checked('SOBresting1')}><label
                                for="SOBresting1"> Dyspnea at rest</label> <br>
                        <input tabindex="26" type="checkbox" name="orthopnea1"
                               id="orthopnea1" data-on-click="chf.set-nyha" data-visit="1"
                                ${page.checked('orthopnea1')}><label
                                for="orthopnea1"> Orthopnea</label> <br>
                        <input tabindex="27" type="checkbox" name="PND1" id="PND1"
                               data-on-click="chf.set-nyha" data-visit="1" ${page.checked('PND1')}><label
                                for="PND1"> PND</label></td>

                    <td width="24%"><input tabindex="122" type="checkbox"
                                           name="fatigue2" id="fatigue2" data-on-click="chf.set-nyha" data-visit="2"
                            ${page.checked('fatigue2')}><label
                            for="fatigue2"> Fatigue</label> <br>
                        <input tabindex="123" type="checkbox" name="dizzy2" id="dizzy2"
                               data-on-click="chf.set-nyha" data-visit="2" ${page.checked('dizzy2')}><label
                                for="dizzy2"> Dizziness</label> <br>
                        <input tabindex="124" type="checkbox" name="SOBOE2" id="SOBOE2"
                               data-on-click="chf.set-nyha" data-visit="2" ${page.checked('SOBOE2')}><label
                                for="SOBOE2"> Dyspnea on exertion</label> <br>
                        <input tabindex="125" type="checkbox" name="SOBresting2"
                               id="SOBresting2" data-on-click="chf.set-nyha" data-visit="2"
                        ${page.checked('SOBresting2')}><label
                                for="SOBresting2"> Dyspnea at rest</label> <br>
                        <input tabindex="126" type="checkbox" name="orthopnea2"
                               id="orthopnea2" data-on-click="chf.set-nyha" data-visit="2"
                                ${page.checked('orthopnea2')}><label
                                for="orthopnea2"> Orthopnea</label> <br>
                        <input tabindex="127" type="checkbox" name="PND2" id="PND2"
                               data-on-click="chf.set-nyha" data-visit="2" ${page.checked('PND2')}><label
                                for="PND2"> PND</label></td>

                    <td width="25%"><input tabindex="222" type="checkbox"
                                           name="fatigue3" id="fatigue3" data-on-click="chf.set-nyha" data-visit="3"
                            ${page.checked('fatigue3')}><label
                            for="fatigue3"> Fatigue</label> <br>
                        <input tabindex="223" type="checkbox" name="dizzy3" id="dizzy3"
                               data-on-click="chf.set-nyha" data-visit="3" ${page.checked('dizzy3')}><label
                                for="dizzy3"> Dizziness</label> <br>
                        <input tabindex="224" type="checkbox" name="SOBOE3" id="SOBOE3"
                               data-on-click="chf.set-nyha" data-visit="3" ${page.checked('SOBOE3')}><label
                                for="SOBOE3"> Dyspnea on exertion</label> <br>
                        <input tabindex="225" type="checkbox" name="SOBresting3"
                               id="SOBresting3" data-on-click="chf.set-nyha" data-visit="3"
                        ${page.checked('SOBresting3')}><label
                                for="SOBresting3"> Dyspnea at rest</label> <br>
                        <input tabindex="226" type="checkbox" name="orthopnea3"
                               id="orthopnea3" data-on-click="chf.set-nyha" data-visit="3"
                                ${page.checked('orthopnea3')}><label
                                for="orthopnea3"> Orthopnea</label> <br>
                        <input tabindex="227" type="checkbox" name="PND3" id="PND3"
                               data-on-click="chf.set-nyha" data-visit="3" ${page.checked('PND3')}><label
                                for="PND3"> PND</label></td>

                </tr>

                <tr valign="top">
                    <td width="21%" colspan="2">NYHA Functional Capacity
                        Classification &sigma;
                    </td>
                    <td width="23%"><input tabindex="28" type="checkbox"
                                           name="NYHAI1" id="NYHAI1"
                                           data-on-click="chf.exclusive-group" data-clear="NYHAII1,NYHAIII1,NYHAIV1"
                            ${page.checked('NYHAI1')}><label for="NYHAI1">
                        Class I </label> <input tabindex="29" type="checkbox" name="NYHAII1"
                                                id="NYHAII1"
                                                data-on-click="chf.exclusive-group" data-clear="NYHAI1,NYHAIII1,NYHAIV1"
                            ${page.checked('NYHAII1')}><label for="NYHAII1">
                        Class II </label> <br>
                        <input tabindex="30" type="checkbox" name="NYHAIII1" id="NYHAIII1"
                               data-on-click="chf.exclusive-group" data-clear="NYHAI1,NYHAII1,NYHAIV1"
                                ${page.checked('NYHAIII1')}><label
                                for="NYHAIII1"> Class III </label> <input tabindex="31"
                                                                          type="checkbox" name="NYHAIV1" id="NYHAIV1"
                                                                          data-on-click="chf.exclusive-group" data-clear="NYHAI1,NYHAII1,NYHAIII1"
                                ${page.checked('NYHAIV1')}><label for="NYHAIV1">
                            Class IV </label></td>
                    <td width="24%"><input tabindex="128" type="checkbox"
                                           name="NYHAI2" id="NYHAI2"
                                           data-on-click="chf.exclusive-group" data-clear="NYHAII2,NYHAIII2,NYHAIV2"
                            ${page.checked('NYHAI2')}><label for="NYHAI2">
                        Class I </label> <input tabindex="129" type="checkbox" name="NYHAII2"
                                                id="NYHAII2"
                                                data-on-click="chf.exclusive-group" data-clear="NYHAI2,NYHAIII2,NYHAIV2"
                            ${page.checked('NYHAII2')}><label for="NYHAII2">
                        Class II </label> <br>
                        <input tabindex="130" type="checkbox" name="NYHAIII2" id="NYHAIII2"
                               data-on-click="chf.exclusive-group" data-clear="NYHAI2,NYHAII2,NYHAIV2"
                                ${page.checked('NYHAIII2')}><label
                                for="NYHAIII2"> Class III </label> <input tabindex="131"
                                                                          type="checkbox" name="NYHAIV2" id="NYHAIV2"
                                                                          data-on-click="chf.exclusive-group" data-clear="NYHAI2,NYHAII2,NYHAIII2"
                                ${page.checked('NYHAIV2')}><label for="NYHAIV2">
                            Class IV </label></td>

                    <td width="25%"><input tabindex="228" type="checkbox"
                                           name="NYHAI3" id="NYHAI3"
                                           data-on-click="chf.exclusive-group" data-clear="NYHAII3,NYHAIII3,NYHAIV3"
                            ${page.checked('NYHAI3')}><label for="NYHAI3">
                        Class I </label> <input tabindex="229" type="checkbox" name="NYHAII3"
                                                id="NYHAII3"
                                                data-on-click="chf.exclusive-group" data-clear="NYHAI3,NYHAIII3,NYHAIV3"
                            ${page.checked('NYHAII3')}><label for="NYHAII3">
                        Class II </label> <br>
                        <input tabindex="230" type="checkbox" name="NYHAIII3" id="NYHAIII3"
                               data-on-click="chf.exclusive-group" data-clear="NYHAI3,NYHAII3,NYHAIV3"
                                ${page.checked('NYHAIII3')}><label
                                for="NYHAIII3"> Class III </label> <input tabindex="231"
                                                                          type="checkbox" name="NYHAIV3" id="NYHAIV3"
                                                                          data-on-click="chf.exclusive-group" data-clear="NYHAI3,NYHAII3,NYHAIII3"
                                ${page.checked('NYHAIV3')}><label for="NYHAIV3">
                            Class IV </label></td>

                </tr>

                <tr valign="top">
                    <td width="21%" colspan="2">Blood Pressure</td>
                    <td width="23%"><input tabindex="41" type="text"
                                           class="CHFTextarea" name="BP1"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,3}/\d{2,3}$" data-message="BPs should be numbers in the format NNN/NN"
                                           maxlength="7" size="6" value="${carlos:forHtmlAttribute(page.valueOrDefault('BP1', ''))}"/>
                        mmHg
                    </td>
                    <td width="24%"><input tabindex="141" type="text"
                                           class="CHFTextarea" name="BP2"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,3}/\d{2,3}$" data-message="BPs should be numbers in the format NNN/NN"
                                           maxlength="7" size="6" value="${carlos:forHtmlAttribute(page.valueOrDefault('BP2', ''))}"/>
                        mmHg
                    </td>
                    <td width="25%"><input tabindex="241" type="text"
                                           class="CHFTextarea" name="BP3"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,3}/\d{2,3}$" data-message="BPs should be numbers in the format NNN/NN"
                                           maxlength="7" size="6" value="${carlos:forHtmlAttribute(page.valueOrDefault('BP3', ''))}"/>
                        mmHg
                    </td>
                </tr>

                <tr valign="top">
                    <td width="21%" colspan="2">JVP Elevation</td>
                    <td width="23%"><!-- toggling the peer checkbox mimics radiobutton behavior, though clearing rather than toggling avoids accidental selection when JVP was not assessed --> <input
                            tabindex="42" type="checkbox" name="JVPyes1" id="JVPyes1"
                            data-on-click="chf.toggle-pair" data-peer="JVPno1"
                            ${page.checked('JVPyes1')}><label for="JVPyes1">
                        yes </label> <input tabindex="43" type="checkbox" name="JVPno1" id="JVPno1"
                                            data-on-click="chf.toggle-pair" data-peer="JVPyes1"
                            ${page.checked('JVPno1')}><label for="JVPno1">
                        no</label></td>
                    <td width="24%"><input tabindex="142" type="checkbox"
                                           name="JVPyes2" id="JVPyes2"
                                           data-on-click="chf.toggle-pair" data-peer="JVPno2"
                            ${page.checked('JVPyes2')}><label for="JVPyes2">
                        yes </label> <input tabindex="143" type="checkbox" name="JVPno2" id="JVPno2"
                                            data-on-click="chf.toggle-pair" data-peer="JVPyes2"
                            ${page.checked('JVPno2')}><label for="JVPno2">
                        no</label></td>
                    <td width="25%"><input tabindex="242" type="checkbox"
                                           name="JVPyes3" id="JVPyes3"
                                           data-on-click="chf.toggle-pair" data-peer="JVPno3"
                            ${page.checked('JVPyes3')}><label for="JVPyes3">
                        yes </label> <input tabindex="243" type="checkbox" name="JVPno3" id="JVPno3"
                                            data-on-click="chf.toggle-pair" data-peer="JVPyes3"
                            ${page.checked('JVPno3')}><label for="JVPno3">
                        no</label></td>
                </tr>

                <tr valign="top">
                    <td width="21%" colspan="2">Pitting Edema</td>
                    <td width="23%"><input tabindex="44" type="checkbox"
                                           name="edemayes1" id="edemayes1"
                                           data-on-click="chf.toggle-pair" data-peer="edemano1"
                            ${page.checked('edemayes1')}><label
                            for="edemayes1"> yes </label> <input tabindex="45" type="checkbox"
                                                                 name="edemano1" id="edemano1"
                                                                 data-on-click="chf.toggle-pair" data-peer="edemayes1"
                            ${page.checked('edemano1')}><label
                            for="edemano1"> no</label> <br>
                        <input tabindex="46" type="text" class="CHFTextarea" name="edema1"
                               maxlength="30" size="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('edema1', ''))}"/></td>
                    <td width="24%"><input tabindex="144" type="checkbox"
                                           name="edemayes2" id="edemayes2"
                                           data-on-click="chf.toggle-pair" data-peer="edemano2"
                            ${page.checked('edemayes2')}><label
                            for="edemayes2"> yes </label> <input tabindex="145" type="checkbox"
                                                                 name="edemano2" id="edemano2"
                                                                 data-on-click="chf.toggle-pair" data-peer="edemayes2"
                            ${page.checked('edemano2')}><label
                            for="edemano2"> no</label> <br>
                        <input tabindex="146" type="text" class="CHFTextarea" name="edema2"
                               maxlength="30" size="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('edema2', ''))}"/></td>
                    <td width="25%"><input tabindex="244" type="checkbox"
                                           name="edemayes3" id="edemayes3"
                                           data-on-click="chf.toggle-pair" data-peer="edemano3"
                            ${page.checked('edemayes3')}><label
                            for="edemayes3"> yes </label> <input tabindex="245" type="checkbox"
                                                                 name="edemano3" id="edemano3"
                                                                 data-on-click="chf.toggle-pair" data-peer="edemayes3"
                            ${page.checked('edemano3')}><label
                            for="edemano3"> no</label> <br>
                        <input tabindex="246" type="text" class="CHFTextarea" name="edema3"
                               maxlength="30" size="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('edema3', ''))}"/></td>
                </tr>

                <tr valign="top">
                    <td width="21%" colspan="2">Lung Crackles and/or wheezing</td>
                    <td width="23%"><input tabindex="51" type="checkbox"
                                           name="cracklesyes1" id="cracklesyes1"
                                           data-on-click="chf.toggle-pair" data-peer="cracklesno1"
                            ${page.checked('cracklesyes1')}><label
                            for="cracklesyes1"> yes </label> <input tabindex="52"
                                                                    type="checkbox" name="cracklesno1" id="cracklesno1"
                                                                    data-on-click="chf.toggle-pair" data-peer="cracklesyes1"
                            ${page.checked('cracklesno1')}><label
                            for="cracklesno1"> no</label> <br>
                        <input tabindex="53" type="text" class="CHFTextarea" name="crackles1"
                               maxlength="30" size="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('crackles1', ''))}"/></td>
                    <td width="24%"><input tabindex="151" type="checkbox"
                                           name="cracklesyes2" id="cracklesyes2"
                                           data-on-click="chf.toggle-pair" data-peer="cracklesno2"
                            ${page.checked('cracklesyes2')}><label
                            for="cracklesyes2"> yes </label> <input tabindex="152"
                                                                    type="checkbox" name="cracklesno2" id="cracklesno2"
                                                                    data-on-click="chf.toggle-pair" data-peer="cracklesyes2"
                            ${page.checked('cracklesno2')}><label
                            for="cracklesno2"> no</label> <br>
                        <input tabindex="153" type="text" class="CHFTextarea"
                               name="crackles2" maxlength="30" size="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('crackles2', ''))}"/></td>
                    <td width="25%"><input tabindex="251" type="checkbox"
                                           name="cracklesyes3" id="cracklesyes3"
                                           data-on-click="chf.toggle-pair" data-peer="cracklesno3"
                            ${page.checked('cracklesyes3')}><label
                            for="cracklesyes3"> yes </label> <input tabindex="252"
                                                                    type="checkbox" name="cracklesno3" id="cracklesno3"
                                                                    data-on-click="chf.toggle-pair" data-peer="cracklesyes3"
                            ${page.checked('cracklesno3')}><label
                            for="cracklesno3"> no</label> <br>
                        <input tabindex="253" type="text" class="CHFTextarea"
                               name="crackles3" maxlength="30" size="30"
                               value="${carlos:forHtmlAttribute(page.valueOrDefault('crackles3', ''))}"/></td>
                </tr>

                <tr valign="top">
                    <td width="21%" colspan="2">Signs of Pharmacological Intolerance</td>
                    <td width="23%"><input tabindex="61" type="text"
                                           class="CHFTextarea" name="PI1" maxlength="60" size="30"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('PI1', ''))}"/></td>
                    <td width="24%"><input tabindex="161" type="text"
                                           class="CHFTextarea" name="PI2" maxlength="60" size="30"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('PI2', ''))}"/></td>
                    <td width="25%"><input tabindex="261" type="text"
                                           class="CHFTextarea" name="PI3" maxlength="60" size="30"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('PI3', ''))}"/></td>
                </tr>

                <tr valign="top">
                    <td width="5%" bgcolor="#E6E6E6" rowspan="4"><b>Lab *</b></td>
                    <td width="21%" colspan="2">Na+</td>
                    <td width="23%"><input tabindex="62" type="text"
                                           class="CHFTextarea" name="Na1"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,3}(\.\d)?$" data-message="Sodium normal range is 137-145!&#10;Please use just numbers in the format NNN"
                                           maxlength="3" size="4" value="${carlos:forHtmlAttribute(page.valueOrDefault('Na1', ''))}"/>
                        mmol/L
                    </td>
                    <td width="24%"><input tabindex="162" type="text"
                                           class="CHFTextarea" name="Na2"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,3}(\.\d)?$" data-message="Sodium normal range is 137-145!&#10;Please use just numbers in the format NNN"
                                           maxlength="3" size="4" value="${carlos:forHtmlAttribute(page.valueOrDefault('Na2', ''))}"/>
                        mmol/L
                    </td>
                    <td width="25%"><input tabindex="262" type="text"
                                           class="CHFTextarea" name="Na3"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,3}(\.\d)?$" data-message="Sodium normal range is 137-145!&#10;Please use just numbers in the format NNN"
                                           maxlength="3" size="4" value="${carlos:forHtmlAttribute(page.valueOrDefault('Na3', ''))}"/>
                        mmol/L
                    </td>
                </tr>

                <tr valign="top">
                    <td width="21%" colspan="2">K+</td>
                    <td width="23%"><input tabindex="63" type="text"
                                           class="CHFTextarea" name="K1"
                                           data-on-change="chf.check-pattern" data-pattern="^\d(\.\d)?$" data-message="Potassium is usually between 3.5-5.1!&#10;Please use just numbers in the format N or N.N"
                                           maxlength="3" size="4" value="${carlos:forHtmlAttribute(page.valueOrDefault('K1', ''))}"/>
                        mmol/L
                    </td>
                    <td width="24%"><input tabindex="163" type="text"
                                           class="CHFTextarea" name="K2"
                                           data-on-change="chf.check-pattern" data-pattern="^\d(\.\d)?$" data-message="Potassium is usually between 3.5-5.1!&#10;Please use just numbers in the format N or N.N"
                                           maxlength="3" size="4" value="${carlos:forHtmlAttribute(page.valueOrDefault('K2', ''))}"/>
                        mmol/L
                    </td>
                    <td width="25%"><input tabindex="263" type="text"
                                           class="CHFTextarea" name="K3"
                                           data-on-change="chf.check-pattern" data-pattern="^\d(\.\d)?$" data-message="Potassium is usually between 3.5-5.1!&#10;Please use just numbers in the format N or N.N"
                                           maxlength="3" size="4" value="${carlos:forHtmlAttribute(page.valueOrDefault('K3', ''))}"/>
                        mmol/L
                    </td>
                </tr>

                <tr valign="top">
                    <td width="21%" colspan="2">Serum Creatinine &uarr; <span
                            class="fine"> <br>
			male &lt;114 female &lt;90 umol/L</span></td>

                    <td width="23%"><input tabindex="64" type="text"
                                           class="CHFTextarea" name="creat1"
                                           data-on-change="chf.creatinine-change" data-target="eGFR1" data-pattern="^\d{2,3}$" data-message="Creatinine is usually between 62-115!&#10; Please use just numbers in the format NN or NNN"
                                           maxlength="3" size="4"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('creat1', ''))}"/> &micro;mol/L
                    </td>
                    <td width="24%"><input tabindex="164" type="text"
                                           class="CHFTextarea" name="creat2"
                                           data-on-change="chf.creatinine-change" data-target="eGFR2" data-pattern="^\d{2,3}$" data-message="Creatinine is usually between 62-115!&#10; Please use just numbers in the format NN or NNN"
                                           maxlength="3" size="4"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('creat2', ''))}"/> &micro;mol/L
                    </td>
                    <td width="25%"><input tabindex="264" type="text"
                                           class="CHFTextarea" name="creat3"
                                           data-on-change="chf.creatinine-change" data-target="eGFR3" data-pattern="^\d{2,3}$" data-message="Creatinine is usually between 62-115!&#10; Please use just numbers in the format NN or NNN"
                                           maxlength="3" size="4"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('creat3', ''))}"/> &micro;mol/L
                    </td>
                </tr>
                <tr valign="top">
                    <td width="21%" colspan="2">eGFR <span class="fine">(+/-
			refer if &lt; 60mL/min)</span></td>
                    <td width="23%"><input tabindex="65" type="text"
                                           class="CHFTextarea" name="eGFR1"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,3}$" data-message="The glomerular filtration rate is usually between 30-100!&#10;Please type just numbers"
                                           maxlength="3" size="4" value="${carlos:forHtmlAttribute(page.valueOrDefault('eGFR1', ''))}"/>
                        mL/min
                    </td>
                    <td width="24%"><input tabindex="165" type="text"
                                           class="CHFTextarea" name="eGFR2"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,3}$" data-message="The glomerular filtration rate is usually between 30-100!&#10;Please type just numbers"
                                           maxlength="3" size="4" value="${carlos:forHtmlAttribute(page.valueOrDefault('eGFR2', ''))}"/>
                        mL/min
                    </td>
                    <td width="25%"><input tabindex="265" type="text"
                                           class="CHFTextarea" name="eGFR3"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,3}$" data-message="The glomerular filtration rate is usually between 30-100!&#10;Please type just numbers"
                                           maxlength="3" size="4" value="${carlos:forHtmlAttribute(page.valueOrDefault('eGFR3', ''))}"/>
                        mL/min
                    </td>
                </tr>

                <tr valign="top">
                    <td width="5%" bgcolor="#E6E6E6" rowspan="5"><b>Patient Self
                        Management*</b></td>
                    <td width="21%" colspan="2"># ER visits for HF<span class="fine">
			since last assessment</span></td>
                    <td width="23%"><input tabindex="66" type="text"
                                           class="CHFTextarea" name="ervisits1" maxlength="20" size="4"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('ervisits1', ''))}"/> visits
                    </td>
                    <td width="24%"><input tabindex="166" type="text"
                                           class="CHFTextarea" name="ervisits2" maxlength="20" size="4"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('ervisits2', ''))}"/> visits
                    </td>
                    <td width="25%"><input tabindex="266" type="text"
                                           class="CHFTextarea" name="ervisits3" maxlength="20" size="4"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('ervisits3', ''))}"/> visits
                    </td>
                </tr>

                <tr valign="top">
                    <td width="21%" colspan="2">Education / self management training
                    </td>
                    <td width="23%"><input tabindex="71" type="checkbox"
                                           name="compliance1" ${page.checked('compliance1')}>
                        Patient medication use <br>
                        <input tabindex="72" type="checkbox" name="fluids1"
                                ${page.checked('fluids1')}> Salt / fluid
                        vigilance &and; <br>
                        <input tabindex="73" type="checkbox" name="weights1"
                                ${page.checked('weights1')}> Daily weight
                        monitoring &and; <br>
                        <input tabindex="74" type="checkbox" name="exercise1"
                                ${page.checked('exercise1')}> Exercise /
                        activity
                    </td>

                    <td width="23%"><input tabindex="171" type="checkbox"
                                           name="compliance2" ${page.checked('compliance2')}>
                        Patient medication use <br>
                        <input tabindex="172" type="checkbox" name="fluids2"
                                ${page.checked('fluids2')}> Salt / fluid
                        vigilance &and; <br>
                        <input tabindex="173" type="checkbox" name="weights2"
                                ${page.checked('weights2')}> Daily weight
                        monitoring &and; <br>
                        <input tabindex="174" type="checkbox" name="exercise2"
                                ${page.checked('exercise2')}> Exercise /
                        activity
                    </td>

                    <td width="23%"><input tabindex="271" type="checkbox"
                                           name="compliance3" ${page.checked('compliance3')}>
                        Patient medication use <br>
                        <input tabindex="272" type="checkbox" name="fluids3"
                                ${page.checked('fluids3')}> Salt / fluid
                        vigilance &and; <br>
                        <input tabindex="273" type="checkbox" name="weights3"
                                ${page.checked('weights3')}> Daily weight
                        monitoring &and; <br>
                        <input tabindex="274" type="checkbox" name="exercise3"
                                ${page.checked('exercise3')}> Exercise /
                        activity
                    </td>
                </tr>

                <tr valign="top">
                    <td width="21%" colspan="2">Target Modifiable Risk Factors for
                        Heart Failure and Coronary Artery Disease
                    </td>
                    <td width="23%"><input tabindex="76" type="checkbox"
                                           name="discussbp1" ${page.checked('discussbp1')}>
                        Hypertension <br>
                        <input tabindex="77" type="checkbox" name="discussdm1"
                                ${page.checked('discussdm1')}> Diabetes <br>
                        <input tabindex="78" type="checkbox" name="discusslipids1"
                                ${page.checked('discusslipids1')}>
                        Hyperlipidemia <br>
                        <input tabindex="79" type="checkbox" name="discusssmoking1"
                                ${page.checked('discusssmoking1')}> Smoking <br>
                        <input tabindex="80" type="checkbox" name="discussweight1"
                                ${page.checked('discussweight1')}> Overweight /
                        Obesity
                    </td>

                    <td width="24%"><input tabindex="176" type="checkbox"
                                           name="discussbp2" ${page.checked('discussbp2')}>
                        Hypertension <br>
                        <input tabindex="177" type="checkbox" name="discussdm2"
                                ${page.checked('discussdm2')}> Diabetes <br>
                        <input tabindex="178" type="checkbox" name="discusslipids2"
                                ${page.checked('discusslipids2')}>
                        Hyperlipidemia <br>
                        <input tabindex="179" type="checkbox" name="discusssmoking2"
                                ${page.checked('discusssmoking2')}> Smoking <br>
                        <input tabindex="180" type="checkbox" name="discussweight2"
                                ${page.checked('discussweight2')}> Overweight /
                        Obesity
                    </td>

                    <td width="25%"><input tabindex="276" type="checkbox"
                                           name="discussbp3" ${page.checked('discussbp3')}>
                        Hypertension <br>
                        <input tabindex="277" type="checkbox" name="discussdm3"
                                ${page.checked('discussdm3')}> Diabetes <br>
                        <input tabindex="278" type="checkbox" name="discusslipids3"
                                ${page.checked('discusslipids3')}>
                        Hyperlipidemia <br>
                        <input tabindex="279" type="checkbox" name="discusssmoking3"
                                ${page.checked('discusssmoking3')}> Smoking <br>
                        <input tabindex="280" type="checkbox" name="discussweight3"
                                ${page.checked('discussweight3')}> Overweight /
                        Obesity
                    </td>
                </tr>

                <tr valign="top">
                    <td width="21%" colspan="2">Collaborative Goal Setting <br>
                        <span class="fine"> Indicate goal &rarr; </span></td>
                    <td width="23%"><input tabindex="81" type="text"
                                           class="CHFTextarea" name="goal1" size="30" maxlength="60"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('goal1', ''))}"/></td>
                    <td width="24%"><input tabindex="181" type="text"
                                           class="CHFTextarea" name="goal2" size="30" maxlength="60"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('goal2', ''))}"/></td>
                    <td width="25%"><input tabindex="281" type="text"
                                           class="CHFTextarea" name="goal3" size="30" maxlength="60"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('goal3', ''))}"/></td>
                </tr>

                <tr valign="top">
                    <td width="21%" colspan="2">Self Management <br>
                        <span class="fine">Indicate challenge &rarr;</span></td>
                    <td width="23%"><input tabindex="82" type="text"
                                           class="CHFTextarea" name="challange1" size="30" maxlength="60"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('challange1', ''))}"/></td>
                    <td width="24%"><input tabindex="182" type="text"
                                           class="CHFTextarea" name="challange2" size="30" maxlength="60"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('challange2', ''))}"/></td>
                    <td width="25%"><input tabindex="282" type="text"
                                           class="CHFTextarea" name="challange3" size="30" maxlength="60"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('challange3', ''))}"/></td>
                </tr>

                <tr valign="top">
                    <td width="5%" bgcolor="#E6E6E6" rowspan="10"><b>Pharmacologic
                        Management *</b>
                        <p align="center"><b>For <u>Systolic</u> Heart Failure</b></p>
                    </td>
                    <td class="hideprint" width="94%" colspan="5"><b>NB: The CCS
                        Guidelines are specific for the treatment of heart failure with
                        systolic dysfunction and do not apply to patients with PSF. However,
                        the following drug agents can be used to treat the <u>underlying
                            cause</u> of heart failure with PSF. See below.</b></td>
                </tr>
                <tr valign="top">
                    <td width="3%" bgcolor="#F3F3F3" rowspan="3">First Line</td>
                    <td width="17%">ACEI<span class="fine">ACE inhibitor</span> <br>
                        <input tabindex="83" type="checkbox" name="ACEintolerant"
                               id="antiACE" ${page.checked('ACEintolerant')}><label
                                for="antiACE" class="fine">Intolerant</label> <br>
                        <input tabindex="84" type="checkbox" name="ACEcontraindicated"
                               id="noACE" ${page.checked('ACEcontraindicated')}><label
                                for="noACE" class="fine">Contraindicated</label></td>
                    <td width="23%"><input tabindex="85" type="text"
                                           class="CHFTextarea" name="ACE1" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('ACE1', ''))}"/> <select
                            name="ACEsel1" size="1" class="hideprint"
                            data-on-change="chf.set-target" data-drug-class="ACE" data-visit="1">
                        <option value="" selected="selected">- pick ACE / dose /
                            frequency -
                        </option>
                        <option value="Captopril 12.5mg tid">Captopril 12.5mg tid</option>
                        <option value="Target">Captopril 25mg tid</option>
                        <option value="Target">Captopril 50mg tid</option>
                        <option value="Enalapril 1.25mg bid">Enalapril 1.25mg bid</option>
                        <option value="Enalapril 2.5mg bid">Enalapril 2.5mg bid</option>
                        <option value="Target">Enalapril 5mg bid</option>
                        <option value="Target">Enalapril 10mg bid</option>
                        <option value="Ramipril 1.25mg bid">Ramipril 1.25mg bid</option>
                        <option value="Ramipril 2.5mg bid">Ramipril 2.5mg bid</option>
                        <option value="Target">Ramipril 5mg bid</option>
                        <option value="Lisinopril 2.5mg od">Lisinopril 2.5mg od</option>
                        <option value="Lisinopril 5mg od">Lisinopril 5mg od</option>
                        <option value="Lisinopril 10mg od">Lisinopril 10mg od</option>
                        <option value="Target">Lisinopril 20mg od</option>
                    </select> At Target Dose? <input tabindex="86" type="checkbox"
                                                     name="ACEtargetY1" id="ACEtargetY1"
                                                     data-on-click="chf.toggle-pair" data-peer="ACEtargetN1"
                            ${page.checked('ACEtargetY1')}><label
                            for="ACEtargetY1"> yes </label> <input tabindex="87" type="checkbox"
                                                                   name="ACEtargetN1" id="ACEtargetN1"
                                                                   data-on-click="chf.toggle-pair" data-peer="ACEtargetY1"
                            ${page.checked('ACEtargetN1')}><label
                            for="ACEtargetN1"> no</label></td>
                    <td width="24%"><input tabindex="185" type="text"
                                           class="CHFTextarea" name="ACE2" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('ACE2', ''))}"/> <select
                            name="ACEsel2" size="1" class="hideprint"
                            data-on-change="chf.set-target" data-drug-class="ACE" data-visit="2">
                        <option value="" selected="selected">- pick ACE / dose /
                            frequency -
                        </option>
                        <option value="Captopril 12.5mg tid">Captopril 12.5mg tid</option>
                        <option value="Target">Captopril 25mg tid</option>
                        <option value="Target">Captopril 50mg tid</option>
                        <option value="Enalapril 1.25mg bid">Enalapril 1.25mg bid</option>
                        <option value="Enalapril 2.5mg bid">Enalapril 2.5mg bid</option>
                        <option value="Target">Enalapril 5mg bid</option>
                        <option value="Target">Enalapril 10mg bid</option>
                        <option value="Ramipril 1.25mg bid">Ramipril 1.25mg bid</option>
                        <option value="Ramipril 2.5mg bid">Ramipril 2.5mg bid</option>
                        <option value="Target">Ramipril 5mg bid</option>
                        <option value="Lisinopril 2.5mg od">Lisinopril 2.5mg od</option>
                        <option value="Lisinopril 5mg od">Lisinopril 5mg od</option>
                        <option value="Lisinopril 10mg od">Lisinopril 10mg od</option>
                        <option value="Target">Lisinopril 20mg od</option>
                    </select> At Target Dose? <input tabindex="186" type="checkbox"
                                                     name="ACEtargetY2" id="ACEtargetY2"
                                                     data-on-click="chf.toggle-pair" data-peer="ACEtargetN2"
                            ${page.checked('ACEtargetY2')}><label
                            for="ACEtargetY2"> yes </label> <input tabindex="187"
                                                                   type="checkbox" name="ACEtargetN2" id="ACEtargetN2"
                                                                   data-on-click="chf.toggle-pair" data-peer="ACEtargetY2"
                            ${page.checked('ACEtargetN2')}><label
                            for="ACEtargetN2"> no</label></td>
                    <td width="25%"><input tabindex="285" type="text"
                                           class="CHFTextarea" name="ACE3" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('ACE3', ''))}"/> <select
                            name="ACEsel3" size="1" class="hideprint"
                            data-on-change="chf.set-target" data-drug-class="ACE" data-visit="3">
                        <option value="" selected="selected">- pick ACE / dose /
                            frequency -
                        </option>
                        <option value="Captopril 12.5mg tid">Captopril 12.5mg tid</option>
                        <option value="Target">Captopril 25mg tid</option>
                        <option value="Target">Captopril 50mg tid</option>
                        <option value="Enalapril 1.25mg bid">Enalapril 1.25mg bid</option>
                        <option value="Enalapril 2.5mg bid">Enalapril 2.5mg bid</option>
                        <option value="Target">Enalapril 5mg bid</option>
                        <option value="Target">Enalapril 10mg bid</option>
                        <option value="Ramipril 1.25mg bid">Ramipril 1.25mg bid</option>
                        <option value="Ramipril 2.5mg bid">Ramipril 2.5mg bid</option>
                        <option value="Target">Ramipril 5mg bid</option>
                        <option value="Lisinopril 2.5mg od">Lisinopril 2.5mg od</option>
                        <option value="Lisinopril 5mg od">Lisinopril 5mg od</option>
                        <option value="Lisinopril 10mg od">Lisinopril 10mg od</option>
                        <option value="Target">Lisinopril 20mg od</option>
                    </select> At Target Dose? <input tabindex="286" type="checkbox"
                                                     name="ACEtargetY3" id="ACEtargetY3"
                                                     data-on-click="chf.toggle-pair" data-peer="ACEtargetN3"
                            ${page.checked('ACEtargetY3')}><label
                            for="ACEtargetY3"> yes </label> <input tabindex="287"
                                                                   type="checkbox" name="ACEtargetN3" id="ACEtargetN3"
                                                                   data-on-click="chf.toggle-pair" data-peer="ACEtargetY3"
                            ${page.checked('ACEtargetN3')}><label
                            for="ACEtargetN3"> no</label></td>
                </tr>

                <tr valign="top">
                    <td width="17%">&beta; Blocker <br>
                        <input tabindex="88" type="checkbox" name="bbintolerant" id="antibb"
                                ${page.checked('bbintolerant')}><label
                                for="antibb" class="fine">Intolerant</label> <br>
                        <input tabindex="89" type="checkbox" name="bbcontraindicated"
                               id="nobb" ${page.checked('bbcontraindicated')}><label
                                for="nobb" class="fine">Contraindicated</label></td>
                    <td width="23%"><input tabindex="90" type="text"
                                           class="CHFTextarea" name="bb1" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('bb1', ''))}"/> <select
                            name="bbsel1" size="1" class="hideprint"
                            data-on-change="chf.set-target" data-drug-class="bb" data-visit="1">
                        <option value="" selected="selected">pick
                            &beta;blocker/dose/frequency
                        </option>
                        <option value="Metoprolol 12.5mg bid">Metoprolol 12.5mg bid</option>
                        <option value="Metoprolol 25mg bid">Metoprolol 25mg bid</option>
                        <option value="Target">Metoprolol 50mg bid</option>
                        <option value="Target">Metoprolol 100mg bid</option>
                        <option value="Bisoprolol 2.5mg od">Bisoprolol 2.5mg od</option>
                        <option value="Bisoprolol 5mg od">Bisoprolol 5mg od</option>
                        <option value="Target">Bisoprolol 10mg od</option>
                        <option value="Carvedilol 3.125mg bid">Carvedilol 3.125mg
                            bid
                        </option>
                        <option value="Carvedilol 6.25mg bid">Carvedilol 6.125mg
                            bid
                        </option>
                        <option value="Carvedilol 12.5mg bid">Carvedilol 12.5mg bid</option>
                        <option value="Target">Carvedilol 25mg bid</option>
                    </select> At Target Dose? <input tabindex="91" type="checkbox"
                                                     name="bbtargetY1" id="bbtargetY1"
                                                     data-on-click="chf.toggle-pair" data-peer="bbtargetN1"
                            ${page.checked('bbtargetY1')}><label
                            for="bbtargetY1"> yes </label> <input tabindex="92" type="checkbox"
                                                                  name="bbtargetN1" id="bbtargetN1"
                                                                  data-on-click="chf.toggle-pair" data-peer="bbtargetY1"
                            ${page.checked('bbtargetN1')}><label
                            for="bbtargetN1"> no</label></td>
                    <td width="24%"><input tabindex="190" type="text"
                                           class="CHFTextarea" name="bb2" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('bb2', ''))}"/> <select
                            name="bbsel2" size="1" class="hideprint"
                            data-on-change="chf.set-target" data-drug-class="bb" data-visit="2">
                        <option value="" selected="selected">pick
                            &beta;blocker/dose/frequency
                        </option>
                        <option value="Metoprolol 12.5mg bid">Metoprolol 12.5mg bid</option>
                        <option value="Metoprolol 25mg bid">Metoprolol 25mg bid</option>
                        <option value="Target">Metoprolol 50mg bid</option>
                        <option value="Target">Metoprolol 100mg bid</option>
                        <option value="Bisoprolol 2.5mg od">Bisoprolol 2.5mg od</option>
                        <option value="Bisoprolol 5mg od">Bisoprolol 5mg od</option>
                        <option value="Target">Bisoprolol 10mg od</option>
                        <option value="Carvedilol 3.125mg bid">Carvedilol 3.125mg
                            bid
                        </option>
                        <option value="Carvedilol 6.25mg bid">Carvedilol 6.125mg
                            bid
                        </option>
                        <option value="Carvedilol 12.5mg bid">Carvedilol 12.5mg bid</option>
                        <option value="Target">Carvedilol 25mg bid</option>
                    </select> At Target Dose? <input tabindex="191" type="checkbox"
                                                     name="bbtargetY2" id="bbtargetY2"
                                                     data-on-click="chf.toggle-pair" data-peer="bbtargetN2"
                            ${page.checked('bbtargetY2')}><label
                            for="bbtargetY2"> yes </label> <input tabindex="192" type="checkbox"
                                                                  name="bbtargetN2" id="bbtargetN2"
                                                                  data-on-click="chf.toggle-pair" data-peer="bbtargetY2"
                            ${page.checked('bbtargetN2')}><label
                            for="bbtargetN2"> no</label></td>
                    <td width="25%"><input tabindex="290" type="text"
                                           class="CHFTextarea" name="bb3" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('bb3', ''))}"/> <select
                            name="bbsel3" size="1" class="hideprint"
                            data-on-change="chf.set-target" data-drug-class="bb" data-visit="3">
                        <option value="" selected="selected">pick
                            &beta;blocker/dose/frequency
                        </option>
                        <option value="Metoprolol 12.5mg bid">Metoprolol 12.5mg bid</option>
                        <option value="Metoprolol 25mg bid">Metoprolol 25mg bid</option>
                        <option value="Target">Metoprolol 50mg bid</option>
                        <option value="Target">Metoprolol 100mg bid</option>
                        <option value="Bisoprolol 2.5mg od">Bisoprolol 2.5mg od</option>
                        <option value="Bisoprolol 5mg od">Bisoprolol 5mg od</option>
                        <option value="Target">Bisoprolol 10mg od</option>
                        <option value="Carvedilol 3.125mg bid">Carvedilol 3.125mg
                            bid
                        </option>
                        <option value="Carvedilol 6.25mg bid">Carvedilol 6.125mg
                            bid
                        </option>
                        <option value="Carvedilol 12.5mg bid">Carvedilol 12.5mg bid</option>
                        <option value="Target">Carvedilol 25mg bid</option>
                    </select> At Target Dose? <input tabindex="291" type="checkbox"
                                                     name="bbtargetY3" id="bbtargetY3"
                                                     data-on-click="chf.toggle-pair" data-peer="bbtargetN3"
                            ${page.checked('bbtargetY3')}><label
                            for="bbtargetY3"> yes </label> <input tabindex="292" type="checkbox"
                                                                  name="bbtargetN3" id="bbtargetN3"
                                                                  data-on-click="chf.toggle-pair" data-peer="bbtargetY3"
                            ${page.checked('bbtargetN3')}><label
                            for="bbtargetN3"> no</label></td>
                </tr>

                <tr valign="top">
                    <td width="17%">ARB <span class="fine">Angiotensin
			Receptor Blocker if ACEI intolerant</span></td>
                    <td width="23%"><input tabindex="93" type="text"
                                           class="CHFTextarea" name="ARB1" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('ARB1', ''))}"/> <select
                            name="ARBsel1" size="1" class="hideprint"
                            data-on-change="chf.set-target" data-drug-class="ARB" data-visit="1">
                        <option value="" selected="selected">- pick ARB / dose /
                            frequency -
                        </option>
                        <option value="Candesartan 4mg od">Candesartan 4mg od</option>
                        <option value="Candesartan 8mg od">Candesartan 8mg od</option>
                        <option value="Candesartan 16mg od">Candesartan 16mg od</option>
                        <option value="Target">Candesartan 32mg od</option>
                        <option value="Valsartan 40mg bid">Valsartan 40mg bid</option>
                        <option value="Valsartan 80mg bid">Valsartan 80mg bid</option>
                        <option value="Target">Valsartan 160mg bid</option>
                    </select> At Target Dose? <input tabindex="94" type="checkbox"
                                                     name="ARBtargetY1" id="ARBtargetY1"
                                                     data-on-click="chf.toggle-pair" data-peer="ARBtargetN1"
                            ${page.checked('ARBtargetY1')}><label
                            for="ARBtargetY1"> yes </label> <input tabindex="95" type="checkbox"
                                                                   name="ARBtargetN1" id="ARBtargetN1"
                                                                   data-on-click="chf.toggle-pair" data-peer="ARBtargetY1"
                            ${page.checked('ARBtargetN1')}><label
                            for="ARBtargetN1"> no</label></td>
                    <td width="24%"><input tabindex="193" type="text"
                                           class="CHFTextarea" name="ARB2" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('ARB2', ''))}"/> <select
                            name="ARBsel2" size="1" class="hideprint"
                            data-on-change="chf.set-target" data-drug-class="ARB" data-visit="2">
                        <option value="" selected="selected">- pick ARB / dose /
                            frequency -
                        </option>
                        <option value="Candesartan 4mg od">Candesartan 4mg od</option>
                        <option value="Candesartan 8mg od">Candesartan 8mg od</option>
                        <option value="Candesartan 16mg od">Candesartan 16mg od</option>
                        <option value="Target">Candesartan 32mg od</option>
                        <option value="Valsartan 40mg bid">Valsartan 40mg bid</option>
                        <option value="Valsartan 80mg bid">Valsartan 80mg bid</option>
                        <option value="Target">Valsartan 160mg bid</option>
                    </select> At Target Dose? <input tabindex="194" type="checkbox"
                                                     name="ARBtargetY2" id="ARBtargetY2"
                                                     data-on-click="chf.toggle-pair" data-peer="ARBtargetN2"
                            ${page.checked('ARBtargetY2')}><label
                            for="ARBtargetY2"> yes </label> <input tabindex="195"
                                                                   type="checkbox" name="ARBtargetN2" id="ARBtargetN2"
                                                                   data-on-click="chf.toggle-pair" data-peer="ARBtargetY2"
                            ${page.checked('ARBtargetN2')}><label
                            for="ARBtargetN2"> no</label></td>
                    <td width="25%"><input tabindex="293" type="text"
                                           class="CHFTextarea" name="ARB3" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('ARB3', ''))}"/> <select
                            name="ARBsel3" size="1" class="hideprint"
                            data-on-change="chf.set-target" data-drug-class="ARB" data-visit="3">
                        <option value="" selected="selected">- pick ARB / dose /
                            frequency -
                        </option>
                        <option value="Candesartan 4mg od">Candesartan 4mg od</option>
                        <option value="Candesartan 8mg od">Candesartan 8mg od</option>
                        <option value="Candesartan 16mg od">Candesartan 16mg od</option>
                        <option value="Target">Candesartan 32mg od</option>
                        <option value="Valsartan 40mg bid">Valsartan 40mg bid</option>
                        <option value="Valsartan 80mg bid">Valsartan 80mg bid</option>
                        <option value="Target">Valsartan 160mg bid</option>
                    </select> At Target Dose? <input tabindex="294" type="checkbox"
                                                     name="ARBtargetY3" id="ARBtargetY3"
                                                     data-on-click="chf.toggle-pair" data-peer="ARBtargetN3"
                            ${page.checked('ARBtargetY3')}><label
                            for="ARBtargetY3"> yes </label> <input tabindex="295"
                                                                   type="checkbox" name="ARBtargetN3" id="ARBtargetN3"
                                                                   data-on-click="chf.toggle-pair" data-peer="ARBtargetY3"
                            ${page.checked('ARBtargetN3')}><label
                            for="ARBtargetN3"> no</label></td>
                </tr>

                <tr valign="top">
                    <td width="3%" bgcolor="#F3F3F3" rowspan="3">Symptom Relief</td>
                    <td width="17%">Loop Diuretic <span class="fine">minimum
			effective dose</span></td>
                    <td width="23%"><input tabindex="96" type="text"
                                           class="CHFTextarea" name="loop1" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('loop1', ''))}"/><BR>
                        Agent / dose
                    </td>
                    <td width="24%"><input tabindex="196" type="text"
                                           class="CHFTextarea" name="loop2" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('loop2', ''))}"/><BR>
                        Agent / dose
                    </td>
                    <td width="25%"><input tabindex="296" type="text"
                                           class="CHFTextarea" name="loop3" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('loop3', ''))}"/><BR>
                        Agent / dose
                    </td>
                </tr>

                <tr valign="top">
                    <td width="17%">Spironolactone <span class="fine">(LVEF&lt;30%)
			Class III - IV Heart Failure</span></td>
                    <td width="23%"><input tabindex="97" type="text"
                                           class="CHFTextarea" name="spironolactone1"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,3}(\.\d)?$" data-message="The daily Spironolactone dose usually is between 12.5 and 200&#10;(enter just the number)"
                                           size="30" maxlength="4"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('spironolactone1', ''))}"/><br>
                        mg/d dose
                    </td>
                    <td width="24%"><input tabindex="197" type="text"
                                           class="CHFTextarea" name="spironolactone2"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,3}(\.\d)?$" data-message="The daily Spironolactone dose usually is between 12.5 and 200&#10;(enter just the number)"
                                           size="30" maxlength="20"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('spironolactone2', ''))}"/><br>
                        mg/d dose
                    </td>
                    <td width="25%"><input tabindex="297" type="text"
                                           class="CHFTextarea" name="spironolactone3"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,3}(\.\d)?$" data-message="The daily Spironolactone dose usually is between 12.5 and 200&#10;(enter just the number)"
                                           size="30" maxlength="20"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('spironolactone3', ''))}"/><br>
                        mg/d dose
                    </td>
                </tr>

                <tr valign="top">
                    <td width="17%">Digoxin <span class="fine">If A-fib or
			advanced HF</span></td>
                    <td width="23%"><input tabindex="98" type="text"
                                           class="CHFTextarea" name="digoxin1"
                                           data-on-change="chf.check-pattern" data-pattern="^0\.\d{3,4}$" data-message="The daily Digoxin dose usually is between 0.0625 and 0.250&#10;(enter just the number)"
                                           size="30" maxlength="6"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('digoxin1', ''))}"/><br>
                        mg/d dose
                    </td>
                    <td width="24%"><input tabindex="198" type="text"
                                           class="CHFTextarea" name="digoxin2"
                                           data-on-change="chf.check-pattern" data-pattern="^0\.\d{3,4}$" data-message="The daily Digoxin dose usually is between 0.0625 and 0.250&#10;(enter just the number)"
                                           size="30" maxlength="6"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('digoxin2', ''))}"/><br>
                        mg/d dose
                    </td>
                    <td width="25%"><input tabindex="298" type="text"
                                           class="CHFTextarea" name="digoxin3"
                                           data-on-change="chf.check-pattern" data-pattern="^0\.\d{3,4}$" data-message="The daily Digoxin dose usually is between 0.0625 and 0.250&#10;(enter just the number)"
                                           size="30" maxlength="6"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('digoxin3', ''))}"/><br>
                        mg/d dose
                    </td>
                </tr>
                <tr valign="top">
                    <td width="3%" bgcolor="#F3F3F3" rowspan="2">Preventive</td>
                    <td width="17%">Consider ASA</td>
                    <td width="23%"><input tabindex="99" type="text"
                                           class="CHFTextarea" name="ASA1"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,4}$" data-message="The daily aspirin dose usually is between 80 and 325&#10;(enter just the number)"
                                           size="30" maxlength="4" value="${carlos:forHtmlAttribute(page.valueOrDefault('ASA1', ''))}"/><br>
                        mg/d dose
                    </td>
                    <td width="24%"><input tabindex="199" type="text"
                                           class="CHFTextarea" name="ASA2"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,4}$" data-message="The daily aspirin dose usually is between 80 and 325&#10;(enter just the number)"
                                           size="30" maxlength="4" value="${carlos:forHtmlAttribute(page.valueOrDefault('ASA2', ''))}"/><br>
                        mg/d dose
                    </td>
                    <td width="25%"><input tabindex="299" type="text"
                                           class="CHFTextarea" name="ASA3"
                                           data-on-change="chf.check-pattern" data-pattern="^\d{2,4}$" data-message="The daily aspirin dose usually is between 80 and 325&#10;(enter just the number)"
                                           size="30" maxlength="4" value="${carlos:forHtmlAttribute(page.valueOrDefault('ASA3', ''))}"/><br>
                        mg/d dose
                    </td>
                </tr>
                <tr valign="top">
                    <td width="17%">Anticoagulant <br>
                        <span class="fine">if A-fib present</span></td>
                    <td width="23%"><input tabindex="100" type="text"
                                           class="CHFTextarea" name="anticoagulant1" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('anticoagulant1', ''))}"/> Agent /
                        dose
                    </td>
                    <td width="24%"><input tabindex="200" type="text"
                                           class="CHFTextarea" name="anticoagulant2" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('anticoagulant2', ''))}"/> Agent /
                        dose
                    </td>
                    <td width="25%"><input tabindex="300" type="text"
                                           class="CHFTextarea" name="anticoagulant3" size="30" maxlength="40"
                                           value="${carlos:forHtmlAttribute(page.valueOrDefault('anticoagulant3', ''))}"/> Agent /
                        dose
                    </td>
                </tr>

                <tr valign="top">
                <td width="21%" colspan="2">Signature</td>
                <td width="23%"><input type="text" class="CHFTextarea"
                                       name="sig1" size="30" maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.valueOrDefault('sig1', ''))}"/></td>
                <td width="24%"><input type="text" class="CHFTextarea"
                                       name="sig2" size="30" maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.valueOrDefault('sig2', ''))}"/></td>
                <td width="25%"><input type="text" class="CHFTextarea"
                                       name="sig3" size="30" maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.valueOrDefault('sig3', ''))}"/></td>
                </tr>

                <tr valign="top" class="hideprint">
                    <td width="100%" colspan="6">&sigma; NYHA Classification: Class
                        I - no symptoms; Class II - symptoms with ordinary activity; Class
                        III - symptoms with less than ordinary activity; Class IV - symptoms
                        at rest
                        <p>An increase in serum creatinine up to 30% is not uncommon when
                            an ACEI or ARB is introduced; if stabilizes at &lt;30% above
                            baseline, may continue medication however closer long-term monitoring
                            may be required.</p>
                        <p>&and; Essential for patients with fluid retention or
                            congestion not easily controlled with diuretics, or in patients with
                            significant renal dysfunction</p>
                    </td>
                </tr>
            </table>

        </div>
            </form>
    </body>
</html>
