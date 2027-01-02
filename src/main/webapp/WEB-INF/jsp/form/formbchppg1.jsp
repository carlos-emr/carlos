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
        <title><fmt:message key='form.bchp.title'/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/${page.styleSheet}"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <fmt:message key="global.javascript.calendar" var="calendarTexts"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcPerinatalOther.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcPerinatalPdfPrint.js" defer="defer"/>
    </head>

    <body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1">

    <div id="comment1Div" class="comment"
         style="top: 956px; left: 135px; width: 300px; height: 17px;">
        <center>1 dose &#64; &ge; 65; 1 Booster &#64; &ge; 5 yrs if
            chronic dz* &amp; &uArr; risk
        </center>
    </div>
    <div id="comment2Div" class="comment"
         style="top: 981px; left: 135px; width: 300px; height: 17px;">
        <center><fmt:message key='form.bchp.repeatEvery10Years'/></center>
    </div>
    <div id="comment3Div" class="comment"
         style="top: 1006px; left: 135px; width: 300px; height: 17px;">
        <center>2 doses* &#64; 6 - 12 months or in combo B vaccine</center>
    </div>
    <div id="comment4Div" class="comment"
         style="top: 1031px; left: 135px; width: 300px; height: 17px;">
        <center>3 doses* &#64; 0, 1 &amp; 6 months</center>
    </div>

    <c:if test="${page.preventionsUnreadable}">
    <div class="prevention-unreadable" role="alert"
         style="color:#842029; background:#f8d7da; border:1px solid #f5c2c7; padding:6px 10px; margin:4px;"><fmt:message key="prevention.unreadable.formPrefill"/></div>
    </c:if>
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
          data-calendars="${carlos:forJsonAttribute(page.calendars)}">
    <input type="hidden" name="c_lastVisited" value="pg1"/>
        <input type="hidden" name="demographic_no"
               value="${carlos:forHtmlAttribute(page.values.getOrDefault('demographic_no', '0'))}"/>
        <input type="hidden" name="formCreated"
               value="${carlos:forHtmlAttribute(page.values.formCreated)}"/>
        <input type="hidden" name="form_class" value="BCHP"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="provider_no"
               value="${carlos:forHtmlAttribute(page.provNoParam)}"/>
        <input type="hidden" name="provNo"
               value="${carlos:forHtmlAttribute(page.provNoParam)}"/>
        <input type="hidden" name="printPageSize" value="PageSize.HALFLETTER"/>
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
                    <input type="submit" value="${carlos:forHtmlAttribute(btnPrint)}"
                           data-on-click="bcPerinatal.printPdf"/>
                </td>
                <c:if test="${!page.viewOnly}">
                    <td align="right"><b><fmt:message key='form.bchp.edit'/></b>HP <font size=-2>(pg.1)</font> | <a
                            href="form/formbchppg2?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">HP
                        <font size=-2>(pg.2)</font></a></td>
                </c:if>
            </tr>
        </table>
        <br/>
        <table width="90%" border="1" cellspacing="0" cellpadding="0"
               align="center">

            <tr>
                <td>

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr align="left">
                            <th><c:choose><c:when test="${page.viewOnly}"><font color="yellow"><fmt:message key="form.bchp.viewPage"/></font></c:when><c:otherwise><fmt:message key="form.bchp.viewPage"/></c:otherwise></c:choose>
                                <fmt:message key='form.bchp.title'/>
                            </th>
                        </tr>
                    </table>
                    <br/>
                    <table width="100%" border="0" cellpadding="0" cellspacing="2">
                        <tr>
                            <td width="25%"><fmt:message key='form.bchp.patientName'/></td>
                            <td><input type="text" name="pg1_patientName"
                                       id="pg1_patientName" style="width: 100%" size="30" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_patientName'])}"/></td>
                            <td><fmt:message key='form.bchp.date'/></td>
                            <td><input type="text" name="pg1_formDate" id="pg1_formDate"
                                       style="width: 100%" size="10" maxlength="15"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_formDate'])}"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bchp.phn'/></td>
                            <td><input type="text" name="pg1_phn" id="pg1_phn"
                                       style="width: 100%" size="20" maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_phn'])}"/>
                            </td>
                            <td><fmt:message key='form.bchp.tel'/></td>
                            <td><input type="text" name="pg1_phone" id="pg1_phone"
                                       style="width: 100%" size="15" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_phone'])}"/>
                            </td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bchp.emergencyContactName'/></td>
                            <td><input type="text" name="pg1_emergContact"
                                       id="pg1_emergContact" style="width: 100%" size="30" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_emergContact'])}"/></td>
                            <td><fmt:message key='form.bchp.tel'/></td>
                            <td><input type="text" name="pg1_emergContactPhone"
                                       id="pg1_emergContactPhone" style="width: 100%" size="15"
                                       maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_emergContactPhone'])}"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bchp.allergies'/></td>
                            <td colspan="3"><input type="text" name="pg1_allergies"
                                                   id="pg1_allergies" style="width: 100%" size="60" maxlength="90"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_allergies'])}"/></td>
                        </tr>
                        <tr>
                            <td colspan="2"><fmt:message key='form.bchp.md'/> <input type="text" name="pg1_md"
                                                       id="pg1_md" style="width: 60%" size="30" maxlength="40"
                                                       value="${carlos:forHtmlAttribute(page.values['pg1_md'])}"/>
                                <fmt:message key='form.bchp.mspForLabCc'/> <input type="text" name="pg1_msp" id="pg1_msp"
                                                       style="width: 15%" size="10" maxlength="9"
                                                       value="${carlos:forHtmlAttribute(page.values['pg1_msp'])}"/>
                            </td>
                            <td><fmt:message key='form.bchp.tel'/></td>
                            <td><input type="text" name="pg1_mdPhone" id="pg1_mdPhone"
                                       style="width: 100%" size="15" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_mdPhone'])}"/>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4"><fmt:message key='form.bchp.livingWill'/>
                                &nbsp;&nbsp;<fmt:message key='global.yes'/> <input type="checkbox" name="pg1_livingWillY"
                                                       id="pg1_livingWillY"
                                        ${page.checked('pg1_livingWillY')}/> &nbsp;&nbsp;No <input type="checkbox"
                                                                                                   name="pg1_livingWillN"
                                                                                                   id="pg1_livingWillN"
                                        ${page.checked('pg1_livingWillN')}/>
                                &nbsp;&nbsp;<fmt:message key='form.bchp.ifDnr'/>
                            </td>
                        </tr>
                    </table>
                    <br/>
                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr align="left">
                            <th><fmt:message key='form.bchp.medicalConditions'/></th>
                        </tr>
                    </table>
                    <table width="100%" border="0" cellpadding="0" cellspacing="2">
                        <tr>
                            <td width="1%"><input type="checkbox" name="pg1_diabetes"
                                                  id="pg1_diabetes"
                                    ${page.checked('pg1_diabetes')}/></td>
                            <td width="24%"><fmt:message key='form.bchp.diabetes'/></td>
                            <td width="1%"><input type="checkbox" name="pg1_atrialFib"
                                                  id="pg1_atrialFib"
                                    ${page.checked('pg1_atrialFib')}/></td>
                            <td width="24%"><fmt:message key='form.bchp.atrialFibrillation'/></td>
                            <td width="1%"><input type="checkbox" name="pg1_coronary"
                                                  id="pg1_coronary"
                                    ${page.checked('pg1_coronary')}/></td>
                            <td width="34%"><fmt:message key='form.bchp.coronaryHeartDisease'/></td>
                            <td width="1%"><input type="checkbox" name="pg1_highBP"
                                                  id="pg1_highBP"
                                    ${page.checked('pg1_highBP')}/></td>
                            <td width="14%"><fmt:message key='form.bchp.highBp'/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="pg1_chf" id="pg1_chf"
                                    ${page.checked('pg1_chf')}/></td>
                            <td><fmt:message key='form.bchp.chf'/></td>
                            <td><input type="checkbox" name="pg1_stroke" id="pg1_stroke"
                                    ${page.checked('pg1_stroke')}/></td>
                            <td><fmt:message key='form.bchp.stroke'/></td>
                            <td><input type="checkbox" name="pg1_kidneyDisease"
                                       id="pg1_kidneyDisease"
                                    ${page.checked('pg1_kidneyDisease')}/></td>
                            <td><fmt:message key='form.bchp.kidneyDiseaseLowGfr'/> <input type="text"
                                                                name="pg1_lowGFR" id="pg1_lowGFR" size="5"
                                                                maxlength="10"
                                                                value="${carlos:forHtmlAttribute(page.values['pg1_lowGFR'])}"/>
                            </td>
                            <td><input type="checkbox" name="pg1_asthma" id="pg1_asthma"
                                    ${page.checked('pg1_asthma')}/></td>
                            <td><fmt:message key='form.bchp.asthma'/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="pg1_copd" id="pg1_copd"
                                    ${page.checked('pg1_copd')}/></td>
                            <td><fmt:message key='form.bchp.copd'/></td>
                            <td><input type="checkbox" name="pg1_co2retainer"
                                       id="pg1_co2retainer"
                                    ${page.checked('pg1_co2retainer')}/></td>
                            <td><fmt:message key='form.bchp.co2Retainer'/></td>
                            <td><input type="checkbox" name="pg1_cancer" id="pg1_cancer"
                                    ${page.checked('pg1_cancer')}/></td>
                            <td colspan="3"><fmt:message key='form.bchp.cancer'/> <input type="text"
                                                          name="pg1_cancerSpec" id="pg1_cancerSpec" size="48"
                                                          maxlength="40"
                                                          value="${carlos:forHtmlAttribute(page.values['pg1_cancerSpec'])}"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="pg1_other" id="pg1_other"
                                    ${page.checked('pg1_other')}/></td>
                            <td colspan="7"><fmt:message key='form.bchp.other'/> <input type="text" name="pg1_otherSpec"
                                                         id="pg1_otherSpec" size="108" maxlength="90"
                                                         value="${carlos:forHtmlAttribute(page.values['pg1_otherSpec'])}"/></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="pg1_majorSurg"
                                       id="pg1_majorSurg"
                                    ${page.checked('pg1_majorSurg')}/></td>
                            <td colspan="7"><fmt:message key='form.bchp.majorSurg'/> <input type="text"
                                                                     name="pg1_majorSurgSpec" id="pg1_majorSurgSpec"
                                                                     size="103"
                                                                     maxlength="80"
                                                                     value="${carlos:forHtmlAttribute(page.values['pg1_majorSurgSpec'])}"/></td>
                        </tr>
                    </table>
                    <table width="100%" border="0" cellpadding="0" cellspacing="10">
                        <tr>
                <td width="96%" style="border-bottom: 1px solid black;"><br/>
                </td>
            </tr>
            <tr>
                <td><br/>
                </td>
            </tr>
        </table>
        <table width="100%" border="1" cellpadding="0" cellspacing="0">
            <tr>
                <th><fmt:message key='form.bchp.dateHeader'/></th>
                <th><fmt:message key='form.bchp.medicationName'/></th>
                <th><fmt:message key='form.bchp.dose'/></th>
                <th><fmt:message key='form.bchp.howOften'/></th>
                <th><fmt:message key='form.bchp.reason'/></th>
            </tr>
            <tr>
                <td><input type="text" name="pg1_date1" id="pg1_date1"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_date1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_date1_cal" alt="">
                </td>
                <td><input type="text" name="pg1_medName1" id="pg1_medName1"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_medName1'])}"/>
                </td>
                <td><input type="text" name="pg1_dose1" id="pg1_dose1"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_dose1'])}"/>
                </td>
                <td><input type="text" name="pg1_howOften1" id="pg1_howOften1"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_howOften1'])}"/></td>
                <td><input type="text" name="pg1_reason1" id="pg1_reason1"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_reason1'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_date2" id="pg1_date2"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_date2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_date2_cal" alt="">
                </td>
                <td><input type="text" name="pg1_medName2" id="pg1_medName2"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_medName2'])}"/>
                </td>
                <td><input type="text" name="pg1_dose2" id="pg1_dose2"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_dose2'])}"/>
                </td>
                <td><input type="text" name="pg1_howOften2" id="pg1_howOften2"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_howOften2'])}"/></td>
                <td><input type="text" name="pg1_reason2" id="pg1_reason2"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_reason2'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_date3" id="pg1_date3"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_date3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_date3_cal" alt="">
                </td>
                <td><input type="text" name="pg1_medName3" id="pg1_medName3"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_medName3'])}"/>
                </td>
                <td><input type="text" name="pg1_dose3" id="pg1_dose3"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_dose3'])}"/>
                </td>
                <td><input type="text" name="pg1_howOften3" id="pg1_howOften3"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_howOften3'])}"/></td>
                <td><input type="text" name="pg1_reason3" id="pg1_reason3"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_reason3'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_date4" id="pg1_date4"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_date4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_date4_cal" alt="">
                </td>
                <td><input type="text" name="pg1_medName4" id="pg1_medName4"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_medName4'])}"/>
                </td>
                <td><input type="text" name="pg1_dose4" id="pg1_dose4"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_dose4'])}"/>
                </td>
                <td><input type="text" name="pg1_howOften4" id="pg1_howOften4"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_howOften4'])}"/></td>
                <td><input type="text" name="pg1_reason4" id="pg1_reason4"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_reason4'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_date5" id="pg1_date5"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_date5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_date5_cal" alt="">
                </td>
                <td><input type="text" name="pg1_medName5" id="pg1_medName5"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_medName5'])}"/>
                </td>
                <td><input type="text" name="pg1_dose5" id="pg1_dose5"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_dose5'])}"/>
                </td>
                <td><input type="text" name="pg1_howOften5" id="pg1_howOften5"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_howOften5'])}"/></td>
                <td><input type="text" name="pg1_reason5" id="pg1_reason5"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_reason5'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_date6" id="pg1_date6"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_date6'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_date6_cal" alt="">
                </td>
                <td><input type="text" name="pg1_medName6" id="pg1_medName6"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_medName6'])}"/>
                </td>
                <td><input type="text" name="pg1_dose6" id="pg1_dose6"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_dose6'])}"/>
                </td>
                <td><input type="text" name="pg1_howOften6" id="pg1_howOften6"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_howOften6'])}"/></td>
                <td><input type="text" name="pg1_reason6" id="pg1_reason6"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_reason6'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_date7" id="pg1_date7"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_date7'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_date7_cal" alt="">
                </td>
                <td><input type="text" name="pg1_medName7" id="pg1_medName7"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_medName7'])}"/>
                </td>
                <td><input type="text" name="pg1_dose7" id="pg1_dose7"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_dose7'])}"/>
                </td>
                <td><input type="text" name="pg1_howOften7" id="pg1_howOften7"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_howOften7'])}"/></td>
                <td><input type="text" name="pg1_reason7" id="pg1_reason7"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_reason7'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_date8" id="pg1_date8"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_date8'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_date8_cal" alt="">
                </td>
                <td><input type="text" name="pg1_medName8" id="pg1_medName8"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_medName8'])}"/>
                </td>
                <td><input type="text" name="pg1_dose8" id="pg1_dose8"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_dose8'])}"/>
                </td>
                <td><input type="text" name="pg1_howOften8" id="pg1_howOften8"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_howOften8'])}"/></td>
                <td><input type="text" name="pg1_reason8" id="pg1_reason8"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_reason8'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_date9" id="pg1_date9"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_date9'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_date9_cal" alt="">
                </td>
                <td><input type="text" name="pg1_medName9" id="pg1_medName9"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_medName9'])}"/>
                </td>
                <td><input type="text" name="pg1_dose9" id="pg1_dose9"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_dose9'])}"/>
                </td>
                <td><input type="text" name="pg1_howOften9" id="pg1_howOften9"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_howOften9'])}"/></td>
                <td><input type="text" name="pg1_reason9" id="pg1_reason9"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_reason9'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_date10" id="pg1_date10"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_date10'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_date10_cal" alt="">
                </td>
                <td><input type="text" name="pg1_medName10" id="pg1_medName10"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_medName10'])}"/></td>
                <td><input type="text" name="pg1_dose10" id="pg1_dose10"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_dose10'])}"/>
                </td>
                <td><input type="text" name="pg1_howOften10"
                           id="pg1_howOften10" style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_howOften10'])}"/></td>
                <td><input type="text" name="pg1_reason10" id="pg1_reason10"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_reason10'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_date11" id="pg1_date11"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_date11'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_date11_cal" alt="">
                </td>
                <td><input type="text" name="pg1_medName11" id="pg1_medName11"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_medName11'])}"/></td>
                <td><input type="text" name="pg1_dose11" id="pg1_dose11"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_dose11'])}"/>
                </td>
                <td><input type="text" name="pg1_howOften11"
                           id="pg1_howOften11" style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_howOften11'])}"/></td>
                <td><input type="text" name="pg1_reason11" id="pg1_reason11"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_reason11'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_date12" id="pg1_date12"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_date12'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_date12_cal" alt="">
                </td>
                <td><input type="text" name="pg1_medName12" id="pg1_medName12"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_medName12'])}"/></td>
                <td><input type="text" name="pg1_dose12" id="pg1_dose12"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_dose12'])}"/>
                </td>
                <td><input type="text" name="pg1_howOften12"
                           id="pg1_howOften12" style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_howOften12'])}"/></td>
                <td><input type="text" name="pg1_reason12" id="pg1_reason12"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_reason12'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_date13" id="pg1_date13"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_date13'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_date13_cal" alt="">
                </td>
                <td><input type="text" name="pg1_medName13" id="pg1_medName13"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_medName13'])}"/></td>
                <td><input type="text" name="pg1_dose13" id="pg1_dose13"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_dose13'])}"/>
                </td>
                <td><input type="text" name="pg1_howOften13"
                           id="pg1_howOften13" style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_howOften13'])}"/></td>
                <td><input type="text" name="pg1_reason13" id="pg1_reason13"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_reason13'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_date14" id="pg1_date14"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_date14'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_date14_cal" alt="">
                </td>
                <td><input type="text" name="pg1_medName14" id="pg1_medName14"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_medName14'])}"/></td>
                <td><input type="text" name="pg1_dose14" id="pg1_dose14"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_dose14'])}"/>
                </td>
                <td><input type="text" name="pg1_howOften14"
                           id="pg1_howOften14" style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_howOften14'])}"/></td>
                <td><input type="text" name="pg1_reason14" id="pg1_reason14"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_reason14'])}"/>
                </td>
            </tr>
        </table>
        <table width="100%" border="0" cellpadding="0" cellspacing="10">
            <tr>
                <td width="96%" style="border-bottom: 1px solid black;"><br/>
                </td>
            </tr>
            <tr>
                <td><br/>
                </td>
            </tr>
        </table>
        <table width="100%" border="1" cellpadding="0" cellspacing="0">
            <tr>
                <th width="10%"><fmt:message key='form.bchp.vaccines'/></th>
                <th width="13%"><fmt:message key='form.bchp.dateHeader'/></th>
                <th width="13%"><fmt:message key='form.bchp.dateHeader'/></th>
                <th width="13%"><fmt:message key='form.bchp.dateHeader'/></th>
                <th width="13%"><fmt:message key='form.bchp.dateHeader'/></th>
                <th width="13%"><fmt:message key='form.bchp.dateHeader'/></th>
                <th width="13%"><fmt:message key='form.bchp.dateHeader'/></th>
                <th width="13%"><fmt:message key='form.bchp.dateHeader'/></th>
            </tr>
            <tr>
                <td><fmt:message key='form.bchp.flu'/></td>
                <td><input type="text" name="pg1_fluDate1" id="pg1_fluDate1"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_fluDate1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg1_fluDate1_cal" alt=""></td>
                <td><input type="text" name="pg1_fluDate2" id="pg1_fluDate2"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_fluDate2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg1_fluDate2_cal" alt=""></td>
                <td><input type="text" name="pg1_fluDate3" id="pg1_fluDate3"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_fluDate3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg1_fluDate3_cal" alt=""></td>
                <td><input type="text" name="pg1_fluDate4" id="pg1_fluDate4"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_fluDate4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg1_fluDate4_cal" alt=""></td>
                <td><input type="text" name="pg1_fluDate5" id="pg1_fluDate5"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_fluDate5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg1_fluDate5_cal" alt=""></td>
                <td><input type="text" name="pg1_fluDate6" id="pg1_fluDate6"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_fluDate6'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg1_fluDate6_cal" alt=""></td>
                <td><input type="text" name="pg1_fluDate7" id="pg1_fluDate7"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_fluDate7'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg1_fluDate7_cal" alt=""></td>
            </tr>
            <tr data-on-mouseenter="bcPerinatal.showComment" data-on-mouseleave="bcPerinatal.hideComment" data-comment-target="comment1Div">
                <td><fmt:message key='form.bchp.pneumoVacc'/></td>
                <td><input type="text" name="pg1_pneumoVaccDate1"
                           id="pg1_pneumoVaccDate1" style="width: 75%" size="10"
                           maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_pneumoVaccDate1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_pneumoVaccDate1_cal" alt=""></td>
                <td><input type="text" name="pg1_pneumoVaccDate2"
                           id="pg1_pneumoVaccDate2" style="width: 75%" size="10"
                           maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_pneumoVaccDate2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_pneumoVaccDate2_cal" alt=""></td>
                <td><input type="text" name="pg1_pneumoVaccDate3"
                           id="pg1_pneumoVaccDate3" style="width: 75%" size="10"
                           maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_pneumoVaccDate3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_pneumoVaccDate3_cal" alt=""></td>
                <td><input type="text" name="pg1_pneumoVaccDate4"
                           id="pg1_pneumoVaccDate4" style="width: 75%" size="10"
                           maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_pneumoVaccDate4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_pneumoVaccDate4_cal" alt=""></td>
                <td><input type="text" name="pg1_pneumoVaccDate5"
                           id="pg1_pneumoVaccDate5" style="width: 75%" size="10"
                           maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_pneumoVaccDate5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_pneumoVaccDate5_cal" alt=""></td>
                <td><input type="text" name="pg1_pneumoVaccDate6"
                           id="pg1_pneumoVaccDate6" style="width: 75%" size="10"
                           maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_pneumoVaccDate6'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_pneumoVaccDate6_cal" alt=""></td>
                <td><input type="text" name="pg1_pneumoVaccDate7"
                           id="pg1_pneumoVaccDate7" style="width: 75%" size="10"
                           maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_pneumoVaccDate7'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_pneumoVaccDate7_cal" alt=""></td>
            </tr>
            <tr data-on-mouseenter="bcPerinatal.showComment" data-on-mouseleave="bcPerinatal.hideComment" data-comment-target="comment2Div">
                <td><fmt:message key='form.bchp.td'/></td>
                <td><input type="text" name="pg1_tdDate1" id="pg1_tdDate1"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_tdDate1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_tdDate1_cal" alt="">
                </td>
                <td><input type="text" name="pg1_tdDate2" id="pg1_tdDate2"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_tdDate2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_tdDate2_cal" alt="">
                </td>
                <td><input type="text" name="pg1_tdDate3" id="pg1_tdDate3"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_tdDate3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_tdDate3_cal" alt="">
                </td>
                <td><input type="text" name="pg1_tdDate4" id="pg1_tdDate4"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_tdDate4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_tdDate4_cal" alt="">
                </td>
                <td><input type="text" name="pg1_tdDate5" id="pg1_tdDate5"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_tdDate5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_tdDate5_cal" alt="">
                </td>
                <td><input type="text" name="pg1_tdDate6" id="pg1_tdDate6"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_tdDate6'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_tdDate6_cal" alt="">
                </td>
                <td><input type="text" name="pg1_tdDate7" id="pg1_tdDate7"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_tdDate7'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_tdDate7_cal" alt="">
                </td>
            </tr>
            <tr data-on-mouseenter="bcPerinatal.showComment" data-on-mouseleave="bcPerinatal.hideComment" data-comment-target="comment3Div">
                <td><fmt:message key='form.bchp.hepA'/></td>
                <td><input type="text" name="pg1_hepaDate1" id="pg1_hepaDate1"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_hepaDate1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_hepaDate1_cal" alt=""></td>
                <td><input type="text" name="pg1_hepaDate2" id="pg1_hepaDate2"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_hepaDate2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_hepaDate2_cal" alt=""></td>
                <td><input type="text" name="pg1_hepaDate3" id="pg1_hepaDate3"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_hepaDate3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_hepaDate3_cal" alt=""></td>
                <td><input type="text" name="pg1_hepaDate4" id="pg1_hepaDate4"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_hepaDate4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_hepaDate4_cal" alt=""></td>
                <td><input type="text" name="pg1_hepaDate5" id="pg1_hepaDate5"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_hepaDate5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_hepaDate5_cal" alt=""></td>
                <td><input type="text" name="pg1_hepaDate6" id="pg1_hepaDate6"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_hepaDate6'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_hepaDate6_cal" alt=""></td>
                <td><input type="text" name="pg1_hepaDate7" id="pg1_hepaDate7"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_hepaDate7'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_hepaDate7_cal" alt=""></td>
            </tr>
            <tr data-on-mouseenter="bcPerinatal.showComment" data-on-mouseleave="bcPerinatal.hideComment" data-comment-target="comment4Div">
                <td><fmt:message key='form.bchp.hepB'/></td>
                <td><input type="text" name="pg1_hepbDate1" id="pg1_hepbDate1"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_hepbDate1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_hepbDate1_cal" alt=""></td>
                <td><input type="text" name="pg1_hepbDate2" id="pg1_hepbDate2"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_hepbDate2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_hepbDate2_cal" alt=""></td>
                <td><input type="text" name="pg1_hepbDate3" id="pg1_hepbDate3"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_hepbDate3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_hepbDate3_cal" alt=""></td>
                <td><input type="text" name="pg1_hepbDate4" id="pg1_hepbDate4"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_hepbDate4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_hepbDate4_cal" alt=""></td>
                <td><input type="text" name="pg1_hepbDate5" id="pg1_hepbDate5"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_hepbDate5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_hepbDate5_cal" alt=""></td>
                <td><input type="text" name="pg1_hepbDate6" id="pg1_hepbDate6"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_hepbDate6'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_hepbDate6_cal" alt=""></td>
                <td><input type="text" name="pg1_hepbDate7" id="pg1_hepbDate7"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_hepbDate7'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_hepbDate7_cal" alt=""></td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_otherVac" id="pg1_otherVac"
                           style="width: 100%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_otherVac'])}"/></td>
                <td><input type="text" name="pg1_otherDate1"
                           id="pg1_otherDate1" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_otherDate1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_otherDate1_cal" alt=""></td>
                <td><input type="text" name="pg1_otherDate2"
                           id="pg1_otherDate2" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_otherDate2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_otherDate2_cal" alt=""></td>
                <td><input type="text" name="pg1_otherDate3"
                           id="pg1_otherDate3" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_otherDate3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_otherDate3_cal" alt=""></td>
                <td><input type="text" name="pg1_otherDate4"
                           id="pg1_otherDate4" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_otherDate4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_otherDate4_cal" alt=""></td>
                <td><input type="text" name="pg1_otherDate5"
                           id="pg1_otherDate5" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_otherDate5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_otherDate5_cal" alt=""></td>
                <td><input type="text" name="pg1_otherDate6"
                           id="pg1_otherDate6" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_otherDate6'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_otherDate6_cal" alt=""></td>
                <td><input type="text" name="pg1_otherDate7"
                           id="pg1_otherDate7" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg1_otherDate7'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg1_otherDate7_cal" alt=""></td>
            </tr>
        </table>
        <table align="right">
            <tr>
                <td>* verify with health unit which chronic dz covered for
                    free vaccine &amp;/or booster
                </td>
            </tr>
        </table>
        </td>
        </tr>
        </table>

        <br/>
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
                    <input type="submit" value="${carlos:forHtmlAttribute(btnPrint)}"
                           data-on-click="bcPerinatal.printPdf"/>
                </td>
                <c:if test="${!page.viewOnly}">
                    <td align="right"><b><fmt:message key='form.bchp.edit'/></b>HP <font size=-2>(pg.1)</font> | <a
                            href="form/formbchppg2?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">HP
                        <font size=-2>(pg.2)</font></a></td>
                </c:if>
            </tr>
        </table>

    </form>
    </body>
</html>
