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
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key='form.bcbirthsummo.title'/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/bcArStyle.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/formTicks.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <fmt:message key="global.javascript.calendar" var="calendarTexts"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcPerinatalOther.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcPerinatalPdfPrint.js" defer="defer"/>
    </head>

    <body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1">
    <!--
    @oscar.formDB Table="formBCBirthSumMo"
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
        <input type="hidden" name="form_class" value="BCBrithSumMo"/>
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
                    <input type="submit" value="${carlos:forHtmlAttribute(btnPrint)}"
                           data-on-click="bcPerinatal.printPdf"/>
                </td>

            </tr>
        </table>

        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="50%" valign="top">

                    <table class="headline" width="100%" border="0" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <th><c:choose><c:when test="${page.viewOnly}"><font color="yellow"><fmt:message key="form.bcbirthsummo.viewPage"/></font></c:when><c:otherwise><fmt:message key="form.bcbirthsummo.viewPage"/></c:otherwise></c:choose>
                                <fmt:message key='form.bcbirthsummo.recordTitle'/>
                            </th>
                        </tr>
                    </table>

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <th align="left"><fmt:message key='form.bcbirthsummo.sectionIdentification'/></th>
                        </tr>
                        <tr>
                            <td>

                                <table width="100%" border="1" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td width="40%" rowspan="2" valign="top"><fmt:message key='form.bcbirthsummo.newbornIdNumber'/><br>
                                            <input type="text" name="c_newBornID" style="width: 100%"
                                                   size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['c_newBornID'])}"/></td>
                                        <td width="20%" valign="top"><input type="checkbox"
                                                                            name="singleton"
                                                ${page.checked('singleton')}/> <fmt:message key='form.bcbirthsummo.singleton'/>
                                        </td>
                                        <td valign="top"><input type="checkbox" name="twinA"
                                                ${page.checked('twinA')}/> <fmt:message key='form.bcbirthsummo.twinA'/><br>
                                            <input type="checkbox" name="twinB"
                                                    ${page.checked('twinB')}/> <fmt:message key='form.bcbirthsummo.twinB'/>
                                        </td>
                                        <td><input type="checkbox" name="tripletA"
                                                ${page.checked('tripletA')}/> <fmt:message key='form.bcbirthsummo.tripletA'/><br>
                                            <input type="checkbox" name="tripletB"
                                                    ${page.checked('tripletB')}/> <fmt:message key='form.bcbirthsummo.tripletB'/><br>
                                            <input type="checkbox" name="tripletC"
                                                    ${page.checked('tripletC')}/> <fmt:message key='form.bcbirthsummo.tripletC'/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="3"><fmt:message key='form.bcbirthsummo.gestAge'/><input type="text" name="gestAge"
                                                                          size="5" maxlength="5"
                                                                          value="${carlos:forHtmlAttribute(page.values['gestAge'])}"/>
                                            <fmt:message key='form.bcbirthsummo.weeksShort'/> <input type="text" name="gestWks" size="5" maxlength="5"
                                                        value="${carlos:forHtmlAttribute(page.values['gestWks'])}"/>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td><I>(status prior to this delivery as on Antenatal
                                Record, Part 1)</I><br>
                                <br>
                                <b>G</b><span class="small8">ravida</span> <input type="text"
                                                                                  name="pg1_gravida" size="4"
                                                                                  maxlength="4"
                                                                                  value="${carlos:forHtmlAttribute(page.values['pg1_gravida'])}"/>
                                <b>T</b><span class="small8">erm</span> <input type="text"
                                                                               name="pg1_term" size="3" maxlength="4"
                                                                               value="${carlos:forHtmlAttribute(page.values['pg1_term'])}"/>
                                <b>P</b><span class="small8">reterm</span> <input type="text"
                                                                                  name="pg1_preterm" size="3"
                                                                                  maxlength="4"
                                                                                  value="${carlos:forHtmlAttribute(page.values['pg1_preterm'])}"/>
                                <b>A</b><span class="small8">bortion</span> <input type="text"
                                                                                   name="pg1_abortion" size="3"
                                                                                   maxlength="3"
                                                                                   value="${carlos:forHtmlAttribute(page.values['pg1_abortion'])}"/>
                                <b>L</b><span class="small8">iving</span> <input type="text"
                                                                                 name="pg1_living" size="3"
                                                                                 maxlength="3"
                                                                                 value="${carlos:forHtmlAttribute(page.values['pg1_living'])}"/>

                            </td>
                        </tr>
                    </table>

                </td>
                <td>

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="55%">DATE <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                      id="pg1_formDate_cal" alt=""> <c:if test="${page.syncAvailable}"><b><a href="#" data-on-click="bcPerinatal.syncDemo"><font color="red">Synchronize</font></a></b></c:if>
                                <br>
                                <input type="text" name="pg1_formDate" id="pg1_formDate"
                                       style="width: 100%" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_formDate'])}"/></td>
                            <td><fmt:message key='form.bcbirthsummo.motherIdNumber'/><br>
                                <input type="text" name="pg1_motherID" style="width: 100%"
                                       size="15" maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_motherID'])}"/>
                            </td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcbirthsummo.surname'/><br>
                                <input type="text" name="c_surname" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_surname'])}"/></td>
                            <td><fmt:message key='form.bcbirthsummo.givenName'/><br>
                                <input type="text" name="c_givenName" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_givenName'])}"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcbirthsummo.address'/><br>
                                <input type="text" name="c_address" style="width: 100%" size="50"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_address'])}"/> <input type="text" name="c_city"
                                                              style="width: 100%" size="50" maxlength="60"
                                                              value="${carlos:forHtmlAttribute(page.values['c_city'])}"/> <input
                                        type="text" name="c_province" size="18" maxlength="50"
                                        value="${carlos:forHtmlAttribute(page.values['c_province'])}"/>
                                <input type="text" name="c_postal" size="7" maxlength="8"
                                       value="${carlos:forHtmlAttribute(page.values['c_postal'])}"/>
                            </td>
                            <td valign="top"><fmt:message key='form.bcbirthsummo.phoneNumber'/><br>
                                <input type="text" name="c_phone" style="width: 100%" size="60"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phone'])}"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcbirthsummo.personalHealthNumber'/><br>
                                <input type="text" name="c_phn" style="width: 100%" size="20"
                                       maxlength="20" value="${carlos:forHtmlAttribute(page.values['c_phn'])}"/></td>
                            <td><span class="small9"> <a href="form/formbcarpg1namepopup?fieldname=c_phyMid&amp;demographic_no=${carlos:forUriComponent(page.demographicNo)}" data-on-click="bcPerinatal.popupFixed" data-popup-height="600" data-popup-width="300">PHYSICIAN
					/ MIDWIFE NAME</a></span><br>
                                <input type="text" name="c_phyMid" style="width: 100%" size="30"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phyMid'])}"/></td>
                        </tr>
                    </table>

                </td>
            </tr>
        </table>


        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <th align="left"><fmt:message key='form.bcbirthsummo.sectionLabour'/></th>
            </tr>
            <tr>
                <td>

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="45%" nowrap><span class="small9"> <input
                                    type="checkbox" name="labSpontaneous1"
                                    ${page.checked('labSpontaneous1')}/> <fmt:message key='form.bcbirthsummo.spontaneous'/>&nbsp;&nbsp; <input
                                    type="checkbox" name="labAugmented1"
                                    ${page.checked('labAugmented1')}/> <fmt:message key='form.bcbirthsummo.augmented'/>&nbsp;&nbsp; <input
                                    type="checkbox" name="labArm1"
                                    ${page.checked('labArm1')}/> <fmt:message key='form.bcbirthsummo.arm'/>&nbsp;&nbsp; <input type="checkbox"
                                                                                  name="labOxytocin1"
                                    ${page.checked('labOxytocin1')}/> <fmt:message key='form.bcbirthsummo.oxytocin'/>&nbsp;&nbsp; </span>
                            </td>
                            <td nowrap><span class="small9"> <input type="checkbox"
                                                                    name="labOtherChk1"
                                    ${page.checked('labOtherChk1')}/> <fmt:message key='form.bcbirthsummo.other'/> </span></td>
                            <td width="10%"><input type="text" name="labOther1"
                                                   style="width: 100%" size="15" maxlength="60"
                                                   value="${carlos:forHtmlAttribute(page.values['labOther1'])}"/>
                            </td>
                            <td nowrap><span class="small9"> &nbsp;<fmt:message key='form.bcbirthsummo.indication'/></td>
                            <td width="30%"><input type="text" name="labIndication1"
                                                   style="width: 100%" size="50" maxlength="80"
                                                   value="${carlos:forHtmlAttribute(page.values['labIndication1'])}"/> </span></td>
                        </tr>
                        <tr>
                            <td nowrap><span class="small8"> <input type="checkbox"
                                                                    name="labInduced2"
                                    ${page.checked('labInduced2')}/> <fmt:message key='form.bcbirthsummo.induced'/>&nbsp;&nbsp; <input
                                    type="checkbox"
                                    name="labArm2"
                                    ${page.checked('labArm2')}/> <fmt:message key='form.bcbirthsummo.armColon'/>&nbsp;&nbsp; <input type="checkbox"
                                                                                   name="labFoley2"
                                    ${page.checked('labFoley2')}/> <fmt:message key='form.bcbirthsummo.foley'/>&nbsp;&nbsp; <input
                                    type="checkbox"
                                    name="labProstaglandin2"
                                    ${page.checked('labProstaglandin2')}/> <fmt:message key='form.bcbirthsummo.prostaglandin'/>&nbsp;&nbsp; <input
                                    type="checkbox" name="labOxytocin2"
                                    ${page.checked('labOxytocin2')}/> <fmt:message key='form.bcbirthsummo.oxytocin'/>&nbsp;&nbsp; </span></td>
                            <td nowrap><input type="checkbox" name="labOtherChk2"
                                    ${page.checked('labOtherChk2')}/> <span class="small9"> <fmt:message key='form.bcbirthsummo.other'/> </span></td>
                            <td><input type="text" name="labOther2" style="width: 100%"
                                       size="15" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['labOther2'])}"/>
                            </td>
                            <td><span class="small9"> &nbsp;INDICATION </span></td>
                            <td><input type="text" name="labIndication2"
                                       style="width: 100%" size="50" maxlength="80"
                                       value="${carlos:forHtmlAttribute(page.values['labIndication2'])}"/></td>
                        </tr>
                    </table>

                </td>
            </tr>
            <tr>
                <td>

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td><span class="small9"> <B><fmt:message key='form.bcbirthsummo.membraneRupture'/></B> <input
                                    type="checkbox" name="labMemRupSpont"
                                    ${page.checked('labMemRupSpont')}/> <fmt:message key='form.bcbirthsummo.spontaneous'/>&nbsp;&nbsp; <input
                                    type="checkbox" name="labMemRupObv"
                                    ${page.checked('labMemRupObv')}/> <fmt:message key='form.bcbirthsummo.obvious'/>&nbsp;&nbsp; <input type="checkbox"
                                                                                      name="labMemRupQuer"
                                    ${page.checked('labMemRupQuer')}/> <fmt:message key='form.bcbirthsummo.queried'/>&nbsp;&nbsp; <input
                                    type="checkbox"
                                    name="labMemRupConf"
                                    ${page.checked('labMemRupConf')}/> <fmt:message key='form.bcbirthsummo.confirmed'/>&nbsp;&nbsp; </span></td>
                        </tr>
                        <tr>
                            <td><span class="small9"> <B><fmt:message key='form.bcbirthsummo.amnioticFluid'/></B> <input
                                    type="checkbox" name="labAmnFluClear"
                                    ${page.checked('labAmnFluClear')}/> <fmt:message key='form.bcbirthsummo.clear'/>&nbsp;&nbsp; <input type="checkbox"
                                                                                    name="labAmnFluBloody"
                                    ${page.checked('labAmnFluBloody')}/> <fmt:message key='form.bcbirthsummo.bloody'/>&nbsp;&nbsp; <input
                                    type="checkbox"
                                    name="labAmnFluMeco"
                                    ${page.checked('labAmnFluMeco')}/> <fmt:message key='form.bcbirthsummo.meconium'/>&nbsp;&nbsp; <fmt:message key='form.bcbirthsummo.timeMeconiumNoted'/><input
                                    type="text" name="labAmnFluTimeMeco" size="10" maxlength="10"
                                    value="${carlos:forHtmlAttribute(page.values['labAmnFluTimeMeco'])}"/> <fmt:message key='form.bcbirthsummo.hoursShort'/> </span></td>
                        </tr>
                    </table>

                </td>
            </tr>
            <tr>
                <td>

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td><span class="small9"> <B><fmt:message key='form.bcbirthsummo.fetalSurveillance'/></B> <input
                                    type="checkbox" name="labInterAusc"
                                    ${page.checked('labInterAusc')}/> <fmt:message key='form.bcbirthsummo.intermittentAuscultation'/>&nbsp;&nbsp; <input
                                    type="checkbox" name="labExtEfm"
                                    ${page.checked('labExtEfm')}/> <fmt:message key='form.bcbirthsummo.externalEfm'/>&nbsp;&nbsp; <input
                                    type="checkbox" name="labFetalEcg"
                                    ${page.checked('labFetalEcg')}/> <fmt:message key='form.bcbirthsummo.fetalEcg'/>&nbsp;&nbsp; <input
                                    type="checkbox" name="labIupc"
                                    ${page.checked('labIupc')}/> IUPC <br>
					<B><fmt:message key='form.bcbirthsummo.fetalBloodSampling'/></B> <fmt:message key='form.bcbirthsummo.noOfTimes'/><input type="text"
                                                                     name="labFetalBldNo" size="5" maxlength="5"
                                                                     value="${carlos:forHtmlAttribute(page.values['labFetalBldNo'])}"/> <fmt:message key='form.bcbirthsummo.lowestPh'/><input type="text"
                                                                                                       name="labFetalBldPh"
                                                                                                       size="10"
                                                                                                       maxlength="10"
                                                                                                       value="${carlos:forHtmlAttribute(page.values['labFetalBldPh'])}"/> B.E. <input
                                        type="text" name="labFetalBldBe"
                                        size="10" maxlength="10"
                                        value="${carlos:forHtmlAttribute(page.values['labFetalBldBe'])}"/> </span></td>
                            <td width="30%"><B><fmt:message key='form.bcbirthsummo.intrapartumAntibiotics'/></B><br>
                                <input type="checkbox" name="labIntAntibioN"
                                        ${page.checked('labIntAntibioN')}/> <fmt:message key='global.no'/>&nbsp;&nbsp; <input type="checkbox"
                                                                                    name="labIntAntibioY"
                                        ${page.checked('labIntAntibioY')}/> <fmt:message key='global.yes'/> <I>(<fmt:message key='form.bcbirthsummo.specify'/>)</I>:
                                <input type="text"
                                       name="labIntAntibio" size="30" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['labIntAntibio'])}"/></td>
                        </tr>
                    </table>


                </td>
            </tr>
        </table>


        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="45%" valign="top">

                    <table class="small8" width="100%" border="0" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <td colspan="4"><B>
                                <div class="small10"><fmt:message key='form.bcbirthsummo.sectionDelivery'/></div>
                            </B></td>
                        </tr>
                        <tr>
                            <td colspan="4" nowrap><input type="checkbox" name="delSvd"
                                    ${page.checked('delSvd')}/> SVD &nbsp;FETAL POSITION IN LABOUR:
                                <fmt:message key='form.bcbirthsummo.fetalPositionInLabour'/>
                                <input
                                        type="text" name="delFetalPosLab" size="30" maxlength="60"
                                        value="${carlos:forHtmlAttribute(page.values['delFetalPosLab'])}"/> <br>
                                &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;<fmt:message key='form.bcbirthsummo.fetalPositionAtDelivery'/>&nbsp;&nbsp;&nbsp; <input type="text"
                                                                   name="delFetalPosDel" size="30" maxlength="60"
                                                                   value="${carlos:forHtmlAttribute(page.values['delFetalPosDel'])}"/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="delAssiDel"
                                    ${page.checked('delAssiDel')}/> <fmt:message key='form.bcbirthsummo.assistedDelivery'/>
                            </td>
                            <td valign="top"><input type="checkbox" name="delVacuum"
                                    ${page.checked('delVacuum')}/> <fmt:message key='form.bcbirthsummo.vacuum'/><br>
                                <input type="checkbox" name="delForceps"
                                        ${page.checked('delForceps')}/> <fmt:message key='form.bcbirthsummo.forceps'/>
                            </td>
                            <td valign="top"><input type="checkbox" name="delOutlet"
                                    ${page.checked('delOutlet')}/> <fmt:message key='form.bcbirthsummo.outlet'/><br>
                                <input type="checkbox" name="delLow"
                                        ${page.checked('delLow')}/> <fmt:message key='form.bcbirthsummo.low'/><br>
                                <input type="checkbox" name="delMid"
                                        ${page.checked('delMid')}/> <fmt:message key='form.bcbirthsummo.mid'/>
                            </td>
                            <td valign="top"><input type="checkbox" name="delEasy"
                                    ${page.checked('delEasy')}/> <fmt:message key='form.bcbirthsummo.easy'/><br>
                                <input type="checkbox" name="delModDiff"
                                        ${page.checked('delModDiff')}/> <fmt:message key='form.bcbirthsummo.modDifficult'/><br>
                                <input type="checkbox" name="delDiff"
                                        ${page.checked('delDiff')}/> <fmt:message key='form.bcbirthsummo.difficult'/>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2"></td>
                            <td colspan="2"><input type="checkbox" name="delForcRot"
                                    ${page.checked('delForcRot')}/> <fmt:message key='form.bcbirthsummo.forcepsRotation'/>
                            </td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="delVBACAttep"
                                    ${page.checked('delVBACAttep')}/> <fmt:message key='form.bcbirthsummo.vbacAttempted'/>
                            </td>
                            <td colspan="2"><input type="checkbox" name="delVBACDecl"
                                    ${page.checked('delVBACDecl')}/> <fmt:message key='form.bcbirthsummo.vbacDeclined'/>
                            </td>
                            <td><input type="checkbox" name="delNotCandi"
                                    ${page.checked('delNotCandi')}/> <fmt:message key='form.bcbirthsummo.notCandidate'/>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2"><input type="checkbox" name="delCesSect"
                                    ${page.checked('delCesSect')}/> <fmt:message key='form.bcbirthsummo.cesarianSection'/> <input type="text"
                                                                                                   name="delCesSectNo"
                                                                                                   size="6"
                                                                                                   maxlength="20"
                                                                                                   value="${carlos:forHtmlAttribute(page.values['delCesSectNo'])}"/>
                            </td>
                            <td><input type="checkbox" name="delPrim"
                                    ${page.checked('delPrim')}/> <fmt:message key='form.bcbirthsummo.primary'/>
                            </td>
                            <td><input type="checkbox" name="delElect"
                                    ${page.checked('delElect')}/> <fmt:message key='form.bcbirthsummo.elective'/>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2"></td>
                            <td><input type="checkbox" name="delRepeat"
                                    ${page.checked('delRepeat')}/> <fmt:message key='form.bcbirthsummo.repeat'/>
                            </td>
                            <td><input type="checkbox" name="delEmergy"
                                    ${page.checked('delEmergy')}/> <fmt:message key='form.bcbirthsummo.emergency'/>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2"></td>
                            <td colspan="2"><input type="checkbox" name="delLowTranInc"
                                    ${page.checked('delLowTranInc')}/> <fmt:message key='form.bcbirthsummo.lowTransverseIncision'/>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2"></td>
                            <td colspan="2"><input type="checkbox" name="delOther"
                                    ${page.checked('delOther')}/> <fmt:message key='form.bcbirthsummo.other'/> (<I><fmt:message key='form.bcbirthsummo.specify'/></I>) <input type="text"
                                                                                                       name="delOtherSpec"
                                                                                                       size="20"
                                                                                                       maxlength="60"
                                                                                                       value="${carlos:forHtmlAttribute(page.values['delOtherSpec'])}"/>
                            </td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="delBreech"
                                    ${page.checked('delBreech')}/> <fmt:message key='form.bcbirthsummo.breech'/>
                            </td>
                            <td colspan="2" valign="top"><input type="checkbox"
                                                                name="delFrank"
                                    ${page.checked('delFrank')}/> <fmt:message key='form.bcbirthsummo.frank'/><br>
                                <input type="checkbox" name="delComplete"
                                        ${page.checked('delComplete')}/> <fmt:message key='form.bcbirthsummo.complete'/><br>
                                <input type="checkbox" name="delIncomplete"
                                        ${page.checked('delIncomplete')}/> <fmt:message key='form.bcbirthsummo.incomplete'/><br>
                                <input type="checkbox" name="delFootling"
                                        ${page.checked('delFootling')}/> <fmt:message key='form.bcbirthsummo.footling'/><br>
                            </td>
                            <td valign="top"><input type="checkbox" name="delSpont"
                                    ${page.checked('delSpont')}/> <fmt:message key='form.bcbirthsummo.spontaneous'/><br>
                                <input type="checkbox" name="delAssit"
                                        ${page.checked('delAssit')}/> <fmt:message key='form.bcbirthsummo.assisted'/><br>
                                <input type="checkbox" name="delForHead"
                                        ${page.checked('delForHead')}/> <fmt:message key='form.bcbirthsummo.forcepsToHead'/><br>
                                <input type="checkbox" name="delExtracted"
                                        ${page.checked('delExtracted')}/> <fmt:message key='form.bcbirthsummo.extracted'/><br>
                                <input type="checkbox" name="delVersion"
                                        ${page.checked('delVersion')}/> <fmt:message key='form.bcbirthsummo.version'/>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" valign="top"><input type="checkbox"
                                                                name="delOtherPres"
                                    ${page.checked('delOtherPres')}/> <fmt:message key='form.bcbirthsummo.otherPresentation'/> (<I><fmt:message key='form.bcbirthsummo.specify'/></I>)
                                <input
                                        type="text" name="delOtherPresSpec" size="20" maxlength="60"
                                        value="${carlos:forHtmlAttribute(page.values['delOtherPresSpec'])}"/></td>
                        </tr>
                    </table>

                </td>
                <td valign="top">

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td colspan="2" width="55%" valign="top">

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td colspan="3"><B><fmt:message key='form.bcbirthsummo.analgesiaAnesthesia'/></B></td>
                                    </tr>
                                    <tr>
                                        <td width="33%"><input type="checkbox" name="delAnaNone"
                                                ${page.checked('delAnaNone')}/> <fmt:message key='form.bcbirthsummo.none'/>
                                        </td>
                                        <td width="33%"><input type="checkbox"
                                                               name="delAnaNarcotics"
                                                ${page.checked('delAnaNarcotics')}/> <fmt:message key='form.bcbirthsummo.narcotics'/>
                                        </td>
                                        <td width="33%"><input type="checkbox" name="delAnaEpidu"
                                                ${page.checked('delAnaEpidu')}/> <fmt:message key='form.bcbirthsummo.epidural'/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="delAnaN2O2"
                                                ${page.checked('delAnaN2O2')}/> <fmt:message key='form.bcbirthsummo.n2o2o2'/>
                                        </td>
                                        <td><input type="checkbox" name="delAnaLocal"
                                                ${page.checked('delAnaLocal')}/> <fmt:message key='form.bcbirthsummo.local'/>
                                        </td>
                                        <td><input type="checkbox" name="delAnaSpinal"
                                                ${page.checked('delAnaSpinal')}/> <fmt:message key='form.bcbirthsummo.spinal'/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="delAnaCSE"
                                                ${page.checked('delAnaCSE')}/> <fmt:message key='form.bcbirthsummo.cse'/>
                                        </td>
                                        <td><input type="checkbox" name="delAnaPudendal"
                                                ${page.checked('delAnaPudendal')}/> <fmt:message key='form.bcbirthsummo.pudendal'/>
                                        </td>
                                        <td><input type="checkbox" name="delAnaGen"
                                                ${page.checked('delAnaGen')}/> <fmt:message key='form.bcbirthsummo.general'/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="3"><input type="checkbox" name="delAnaOther"
                                                ${page.checked('delAnaOther')}/> <fmt:message key='form.bcbirthsummo.other'/> (<I><fmt:message key='form.bcbirthsummo.specify'/></I>) <input
                                                type="text"
                                                name="delAnaOtherSpec" size="20" maxlength="60"
                                                value="${carlos:forHtmlAttribute(page.values['delAnaOtherSpec'])}"/></td>
                                    </tr>
                                </table>

                            </td>
                            <td>

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td><B><fmt:message key='form.bcbirthsummo.oxytocinPostpartum'/></B></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="delOxyIV"
                                                ${page.checked('delOxyIV')}/> <fmt:message key='form.bcbirthsummo.iv'/> <input type="checkbox" name="delOxyIM"
                                                ${page.checked('delOxyIM')}/> <fmt:message key='form.bcbirthsummo.imDoses'/>
                                            <input type="text"
                                                   name="delOxyIMDose" size="20" maxlength="60"
                                                   value="${carlos:forHtmlAttribute(page.values['delOxyIMDose'])}"/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="delOxyOther"
                                                ${page.checked('delOxyOther')}/> <fmt:message key='form.bcbirthsummo.other'/> (<I><fmt:message key='form.bcbirthsummo.specify'/></I>) <input type="text"
                                                                                                       name="delOxyOtherSpec"
                                                                                                       size="15"
                                                                                                       maxlength="60"
                                                                                                       value="${carlos:forHtmlAttribute(page.values['delOxyOtherSpec'])}"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><fmt:message key='form.bcbirthsummo.signature'/> <input type="text" name="delOxySign"
                                                              size="20" maxlength="60"
                                                              value="${carlos:forHtmlAttribute(page.values['delOxySign'])}"/>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td colspan="3">

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td colspan="4"><B><fmt:message key='form.bcbirthsummo.placentaAndCord'/></B></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="delPlaSpont"
                                                ${page.checked('delPlaSpont')}/> <fmt:message key='form.bcbirthsummo.spontaneous'/>&nbsp;&nbsp; <input
                                                type="checkbox" name="delPlaAssis"
                                                ${page.checked('delPlaAssis')}/> <fmt:message key='form.bcbirthsummo.assisted'/>
                                        </td>
                                        <td align="right"><fmt:message key='form.bcbirthsummo.complete'/></td>
                                        <td><input type="checkbox" name="delPlaCompN"
                                                ${page.checked('delPlaCompN')}/> <fmt:message key='global.no'/>
                                        </td>
                                        <td><input type="checkbox" name="delPlaCompY"
                                                ${page.checked('delPlaCompY')}/> <fmt:message key='global.yes'/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"><input type="checkbox" name="delPlaManOper"
                                                ${page.checked('delPlaManOper')}/> <fmt:message key='form.bcbirthsummo.manualOperativeRemoval'/>
                                        </td>
                                        <td align="right"><fmt:message key='form.bcbirthsummo.cordVessels'/></td>
                                        <td><input type="checkbox" name="delPla2"
                                                ${page.checked('delPla2')}/> 2
                                        </td>
                                        <td><input type="checkbox" name="delPla3"
                                                ${page.checked('delPla3')}/> 3
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"><fmt:message key='form.bcbirthsummo.abnormalities'/></td>
                                        <td align="right"><fmt:message key='form.bcbirthsummo.cordGasesSent'/></td>
                                        <td><input type="checkbox" name="delPlaCGSN"
                                                ${page.checked('delPlaCGSN')}/> <fmt:message key='global.no'/>
                                        </td>
                                        <td><input type="checkbox" name="delPlaCGSY"
                                                ${page.checked('delPlaCGSY')}/> <fmt:message key='global.yes'/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"><input type="text" name="delPlaAbnormal"
                                                               style="width: 100%" size="30" maxlength="60"
                                                               value="${carlos:forHtmlAttribute(page.values['delPlaAbnormal'])}"/></td>
                                        <td align="right"><fmt:message key='form.bcbirthsummo.placentaSentToPathology'/></td>
                                        <td><input type="checkbox" name="delPlaPSPN"
                                                ${page.checked('delPlaPSPN')}/> <fmt:message key='global.no'/>
                                        </td>
                                        <td><input type="checkbox" name="delPlaPSPY"
                                                ${page.checked('delPlaPSPY')}/> <fmt:message key='global.yes'/>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td width="40%" rowspan="2" valign="top">

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td colspan="2"><B><fmt:message key='form.bcbirthsummo.perineumVaginaCervix'/></B></td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"><input type="checkbox" name="delPerIntact"
                                                ${page.checked('delPerIntact')}/> <fmt:message key='form.bcbirthsummo.intact'/><br>
                                            <input type="checkbox" name="delPerLaceration"
                                                    ${page.checked('delPerLaceration')}/> <fmt:message key='form.bcbirthsummo.laceration'/><br>
                                            &nbsp;&nbsp;&nbsp; <input type="checkbox" name="delPer1"
                                                    ${page.checked('delPer1')}/> 1st <input type="checkbox"
                                                                                                       name="delPer2"
                                                    ${page.checked('delPer2')}/>
                                            2nd <input type="checkbox" name="delPer3"
                                                    ${page.checked('delPer3')}/> 3rd <input type="checkbox" name="delPer4"
                                                    ${page.checked('delPer4')}/> 4th <br>
                                            <input type="checkbox" name="delPerCerTear"
                                                    ${page.checked('delPerCerTear')}/> <fmt:message key='form.bcbirthsummo.cervicalTear'/><br>
                                            <input type="checkbox" name="delPerOthTrau"
                                                    ${page.checked('delPerOthTrau')}/> <fmt:message key='form.bcbirthsummo.otherTrauma'/> <input type="text"
                                                                                             name="delPerOthTrauSpec"
                                                                                             size="12" maxlength="60"
                                                                                             value="${carlos:forHtmlAttribute(page.values['delPerOthTrauSpec'])}"/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="delPerEpisio"
                                                ${page.checked('delPerEpisio')}/> <fmt:message key='form.bcbirthsummo.episiotomy'/>
                                        </td>
                                        <td><input type="checkbox" name="delPerMidline"
                                                ${page.checked('delPerMidline')}/> <fmt:message key='form.bcbirthsummo.midline'/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td></td>
                                        <td><input type="checkbox" name="delPerMedio"
                                                ${page.checked('delPerMedio')}/> <fmt:message key='form.bcbirthsummo.mediolateral'/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"><fmt:message key='form.bcbirthsummo.suturedBy'/> <input type="text"
                                                                           name="delPerSutu" size="12" maxlength="60"
                                                                           value="${carlos:forHtmlAttribute(page.values['delPerSutu'])}"/>
                                            MD/RM
                                        </td>
                                    </tr>
                                </table>

                            </td>
                            <td colspan="2" valign="top">

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td><B><fmt:message key='form.bcbirthsummo.estimatedBloodLoss'/></B></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="delEstBld1"
                                                ${page.checked('delEstBld1')}/> &lt;500 cc &nbsp;&nbsp; <input
                                                type="checkbox" name="delEstBld2"
                                                ${page.checked('delEstBld2')}/> &lt;500-1000 cc &nbsp;&nbsp; <input
                                                type="checkbox" name="delEstBld3"
                                                ${page.checked('delEstBld3')}/> &gt;1000 cc <BR>
                                            <fmt:message key='form.bcbirthsummo.bloodTransfusion'/><BR>
                                            <input type="checkbox" name="delEstBldN"
                                                    ${page.checked('delEstBldN')}/> <fmt:message key='global.no'/> <input type="checkbox"
                                                                                   name="delEstBldY"
                                                    ${page.checked('delEstBldY')}/> <fmt:message key='global.yes'/> &nbsp;&nbsp;
                                            <fmt:message key='form.bcbirthsummo.noOfUnits'/> <input
                                                    type="text" name="delEstBldUnit" size="6" maxlength="8"
                                                    value="${carlos:forHtmlAttribute(page.values['delEstBldUnit'])}"/> <BR>
                                            <input type="checkbox" name="delEstBldOther"
                                                    ${page.checked('delEstBldOther')}/> <fmt:message key='form.bcbirthsummo.other'/> (<fmt:message key='form.bcbirthsummo.specify'/>): <input type="text"
                                                                                                 name="delEstBldOtherSpec"
                                                                                                 size="15"
                                                                                                 maxlength="30"
                                                                                                 value="${carlos:forHtmlAttribute(page.values['delEstBldOtherSpec'])}"/></td>
                                    </tr>
                                </table>


                            </td>
                        </tr>
                        <tr>
                            <td colspan="2">

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td></td>
                                        <td>NO</td>
                                        <td>YES</td>
                                        <td>INITIALS:</td>
                                    </tr>
                                    <tr>
                                        <td align="right">SPONGE COUNT CORRECT</td>
                                        <td><input type="checkbox" name="delEstSpoN1"
                                                ${page.checked('delEstSpoN1')}/></td>
                                        <td><input type="checkbox" name="delEstSpoY1"
                                                ${page.checked('delEstSpoY1')}/></td>
                                        <td><input type="text" name="delEstSpoInit1" size="10"
                                                   maxlength="50"
                                                   value="${carlos:forHtmlAttribute(page.values['delEstSpoInit1'])}"/></td>
                                    </tr>
                                    <tr>
                                        <td align="right">NEEDLE COUNT CORRECT</td>
                                        <td><input type="checkbox" name="delEstSpoN2"
                                                ${page.checked('delEstSpoN2')}/></td>
                                        <td><input type="checkbox" name="delEstSpoY2"
                                                ${page.checked('delEstSpoY2')}/></td>
                                        <td><input type="text" name="delEstSpoInit2" size="10"
                                                   maxlength="50"
                                                   value="${carlos:forHtmlAttribute(page.values['delEstSpoInit2'])}"/></td>
                                    </tr>
                                </table>


                            </td>
                        </tr>
                    </table>

                </td>
            </tr>
            <tr>
                <td colspan="2">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td colspan="2"><B><fmt:message key='form.bcbirthsummo.indicationForOperativeDelivery'/></B></td>
                        </tr>
                        <tr>
                            <td width="50%"><fmt:message key='form.bcbirthsummo.principal'/> <input type="text"
                                                             name="delIndPrinc" style="width: 100%" size="60"
                                                             maxlength="80"
                                                             value="${carlos:forHtmlAttribute(page.values['delIndPrinc'])}"/>
                            </td>
                            <td><fmt:message key='form.bcbirthsummo.other'/> <input type="text" name="delIndOther"
                                              style="width: 100%" size="60" maxlength="80"
                                              value="${carlos:forHtmlAttribute(page.values['delIndOther'])}"/>
                            </td>
                        </tr>
                    </table>

                </td>
            </tr>
        </table>


        <table width="100%" border="1" cellspacing="0" cellpadding="2">
            <tr>
                <td width="50%" valign="top">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td colspan="2"><B>
                                <div class="small10"><fmt:message key='form.bcbirthsummo.sectionBirthAndNewborn'/></div>
                            </B></td>
                        </tr>
                        <tr>
                            <td width="60%" valign="top">

                                <table class="small8" width="100%" border="0" cellspacing="0"
                                       cellpadding="2">
                                    <tr>
                                        <th colspan="3"><fmt:message key='form.bcbirthsummo.timeSummary'/></th>
                                    </tr>
                                    <tr>
                                        <td width="20%" valign="top"></td>
                                        <th width="30%" valign="top"><fmt:message key='form.bcbirthsummo.hoursMins'/></th>
                                        <th><fmt:message key='form.bcbirthsummo.dayMonthYear'/></th>
                                    </tr>
                                    <tr>
                                        <td align="right"><fmt:message key='form.bcbirthsummo.membranesRuptured'/></td>
                                        <td><input type="text" name="birTimeHour1"
                                                   style="width: 100%" size="5" maxlength="5"
                                                   value="${carlos:forHtmlAttribute(page.values['birTimeHour1'])}"/></td>
                                        <td><input type="text" name="birTimeDate1" id="birTimeDate1"
                                                   size="10" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['birTimeDate1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                                      id="birTimeDate1_cal" alt=""></td>
                                    </tr>
                                    <tr>
                                        <td align="right"><fmt:message key='form.bcbirthsummo.firstStageStarted'/></td>
                                        <td><input type="text" name="birTimeHour2"
                                                   style="width: 100%" size="5" maxlength="5"
                                                   value="${carlos:forHtmlAttribute(page.values['birTimeHour2'])}"/></td>
                                        <td><input type="text" name="birTimeDate2" id="birTimeDate2"
                                                   size="10" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['birTimeDate2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                                      id="birTimeDate2_cal" alt=""></td>
                                    </tr>
                                    <tr>
                                        <td align="right"><fmt:message key='form.bcbirthsummo.secondStageStarted'/></td>
                                        <td><input type="text" name="birTimeHour3"
                                                   style="width: 100%" size="5" maxlength="5"
                                                   value="${carlos:forHtmlAttribute(page.values['birTimeHour3'])}"/></td>
                                        <td><input type="text" name="birTimeDate3" id="birTimeDate3"
                                                   size="10" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['birTimeDate3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                                      id="birTimeDate3_cal" alt=""></td>
                                    </tr>
                                    <tr>
                                        <td align="right"><fmt:message key='form.bcbirthsummo.newbornDelivered'/></td>
                                        <td><input type="text" name="birTimeHour4"
                                                   style="width: 100%" size="5" maxlength="5"
                                                   value="${carlos:forHtmlAttribute(page.values['birTimeHour4'])}"/></td>
                                        <td><input type="text" name="birTimeDate4" id="birTimeDate4"
                                                   size="10" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['birTimeDate4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                                      id="birTimeDate4_cal" alt=""></td>
                                    </tr>
                                    <tr>
                                        <td align="right"><fmt:message key='form.bcbirthsummo.placentaDelivered'/></td>
                                        <td><input type="text" name="birTimeHour5"
                                                   style="width: 100%" size="5" maxlength="5"
                                                   value="${carlos:forHtmlAttribute(page.values['birTimeHour5'])}"/></td>
                                        <td><input type="text" name="birTimeDate5" id="birTimeDate5"
                                                   size="10" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['birTimeDate5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                                      id="birTimeDate5_cal" alt=""></td>
                                    </tr>
                                </table>

                            </td>
                            <td align="center">

                                <table class="small8" width="70%" border="0" cellspacing="0"
                                       cellpadding="2">
                                    <tr>
                                        <th colspan="3"><fmt:message key='form.bcbirthsummo.duration'/></th>
                                    </tr>
                                    <tr>
                                        <td width="33%"></td>
                                        <th><fmt:message key='form.bcbirthsummo.hoursShort'/></th>
                                        <th><fmt:message key='form.bcbirthsummo.mins'/></th>
                                    </tr>
                                    <tr>
                                        <td align="right"><fmt:message key='form.bcbirthsummo.firstStage'/></td>
                                        <td><input type="text" name="birDurHour1"
                                                   data-on-dblclick="bcPerinatal.calc1" class="spe" size="2" maxlength="2"
                                                   value="${carlos:forHtmlAttribute(page.values['birDurHour1'])}"/></td>
                                        <td><input type="text" name="birDurMin1" size="2"
                                                   maxlength="2" value="${carlos:forHtmlAttribute(page.values['birDurMin1'])}"/></td>
                                    </tr>
                                    <tr>
                                        <td align="right"><fmt:message key='form.bcbirthsummo.secondStage'/></td>
                                        <td><input type="text" name="birDurHour2"
                                                   data-on-dblclick="bcPerinatal.calc2" class="spe" size="2" maxlength="2"
                                                   value="${carlos:forHtmlAttribute(page.values['birDurHour2'])}"/></td>
                                        <td><input type="text" name="birDurMin2" size="2"
                                                   maxlength="2" value="${carlos:forHtmlAttribute(page.values['birDurMin2'])}"/></td>
                                    </tr>
                                    <tr>
                                        <td align="right"><fmt:message key='form.bcbirthsummo.thirdStage'/></td>
                                        <td><input type="text" name="birDurHour3"
                                                   data-on-dblclick="bcPerinatal.calc3" class="spe" size="2" maxlength="2"
                                                   value="${carlos:forHtmlAttribute(page.values['birDurHour3'])}"/></td>
                                        <td><input type="text" name="birDurMin3" size="2"
                                                   maxlength="2" value="${carlos:forHtmlAttribute(page.values['birDurMin3'])}"/></td>
                                    </tr>
                                    <tr>
                                        <td align="right" colspan="2" rowspan="2"><fmt:message key='form.bcbirthsummo.durationOfRupturedMembranes'/></td>
                                        <td><fmt:message key='form.bcbirthsummo.hoursShort'/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="text" name="birDurRupHour"
                                                   data-on-dblclick="bcPerinatal.calcRup" class="spe" style="width: 100%" size="5"
                                                   maxlength="5"
                                                   value="${carlos:forHtmlAttribute(page.values['birDurRupHour'])}"/> <input type="hidden" name="birDurRupMin"/></td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td colspan="2">

                                <table class="small8" width="100%" border="1" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td width="20%" rowspan="2" nowrap><input type="checkbox"
                                                                                  name="birMale"
                                                ${page.checked('birMale')}/> <fmt:message key='form.bcbirthsummo.male'/><BR>
                                            <input type="checkbox" name="birFemale"
                                                    ${page.checked('birFemale')}/> <fmt:message key='form.bcbirthsummo.female'/><BR>
                                            <input type="checkbox" name="birAmbiguous"
                                                    ${page.checked('birAmbiguous')}/> <fmt:message key='form.bcbirthsummo.ambiguous'/>
                                        </td>
                                        <td width="33%" colspan="3"><fmt:message key='form.bcbirthsummo.apgar'/> <I>(<fmt:message key='form.bcbirthsummo.seeCriteriaOnNewbornRecord'/>)</I></td>
                                        <td width="10%" rowspan="2" nowrap><fmt:message key='form.bcbirthsummo.weightGrams'/><BR>
                                            <input type="text" name="birWeight" style="width: 100%" size="5"
                                                   maxlength="6" value="${carlos:forHtmlAttribute(page.values['birWeight'])}"/></td>
                                        <td align="center" rowspan="2"><B><fmt:message key='form.bcbirthsummo.stillbirth'/></B>
                                            (dd/mm/yyyy)<br>
                                            <fmt:message key='form.bcbirthsummo.lastFhr'/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="birFHR_cal" alt=""> <input
                                                    type="text" name="birFHR" id="birFHR" size="10" maxlength="10"
                                                    value="${carlos:forHtmlAttribute(page.values['birFHR'])}"/></td>
                                    </tr>
                                    <tr>
                                        <td width="10%"><fmt:message key='form.bcbirthsummo.at1Min'/><br>
                                            <input type="text" name="birApgar1" size="6" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['birApgar1'])}"/>
                                        </td>
                                        <td width="10%"><fmt:message key='form.bcbirthsummo.at5Min'/><br>
                                            <input type="text" name="birApgar5" size="6" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['birApgar5'])}"/>
                                        </td>
                                        <td width="20%"><fmt:message key='form.bcbirthsummo.at10Min'/><br>
                                            <input type="text" name="birApgar10" size="10" maxlength="20"
                                                   value="${carlos:forHtmlAttribute(page.values['birApgar10'])}"/>
                                        </td>
                                    </tr>
                                </table>


                            </td>
                        </tr>
                    </table>


                </td>
                <td valign="top">

                    <table class="small8" width="100%" border="0" cellspacing="0"
                           cellpadding="2">
                        <tr>
                            <td width="10%"><fmt:message key='form.bcbirthsummo.deliveredBy'/><br>
                            </td>
                            <td><input type="text" name="birDelBy" style="width: 100%"
                                       size="60" maxlength="80"
                                       value="${carlos:forHtmlAttribute(page.values['birDelBy'])}"/>
                            </td>
                        </tr>
                        <tr>
                            <td></td>
                            <td><input type="checkbox" name="birDelMD"
                                    ${page.checked('birDelMD')}/> <fmt:message key='form.bcbirthsummo.md'/>&nbsp;&nbsp; <input type="checkbox"
                                                                                    name="birDelRM"
                                    ${page.checked('birDelRM')}/> <fmt:message key='form.bcbirthsummo.rm'/>&nbsp;&nbsp;
                                <input type="checkbox"
                                       name="birDelRN"
                                        ${page.checked('birDelRN')}/> <fmt:message key='form.bcbirthsummo.rn'/>&nbsp;&nbsp; <input type="checkbox"
                                                                                    name="birDelOther"
                                        ${page.checked('birDelOther')}/> <fmt:message key='form.bcbirthsummo.other'/> <I>(<fmt:message key='form.bcbirthsummo.specify'/>):</I>
                                <input type="text"
                                       name="birDelOtherSpec" size="6" maxlength="15"
                                       value="${carlos:forHtmlAttribute(page.values['birDelOtherSpec'])}"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcbirthsummo.mdRms'/><br>
                                <fmt:message key='form.bcbirthsummo.present'/>
                            </td>
                            <td><textarea name="birMDPres" style="width: 100%" cols="30"
                                          rows="3"><carlos:encode value="${page.values['birMDPres']}"/></textarea>
                            </td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcbirthsummo.nurses'/><br>
                                <fmt:message key='form.bcbirthsummo.present'/>
                            </td>
                            <td><textarea name="birNurPres" style="width: 100%" cols="30"
                                          rows="3"><carlos:encode value="${page.values['birNurPres']}"/></textarea>
                            </td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcbirthsummo.others'/><br>
                                <fmt:message key='form.bcbirthsummo.present'/>
                            </td>
                            <td><textarea name="birOtherPres" style="width: 100%"
                                          cols="30" rows="3"><carlos:encode value="${page.values['birOtherPres']}"/></textarea>
                            </td>
                        </tr>
                    </table>

                </td>
            </tr>
        </table>


        <table class="small8" width="100%" border="0" cellspacing="0"
               cellpadding="0">
            <tr>
                <td width="60%"><B><fmt:message key='form.bcbirthsummo.commentsOnLabourAndBirth'/></B> <input
                        type="checkbox" name="comLabNormal"
                        ${page.checked('comLabNormal')}/> <fmt:message key='form.bcbirthsummo.normal'/>&nbsp;&nbsp; <fmt:message key='form.bcbirthsummo.ifNotSpecify'/> <input
                        type="text" name="comLabNormalSpec" size="10" maxlength="20"
                        value="${carlos:forHtmlAttribute(page.values['comLabNormalSpec'])}"/></td>
                <td><fmt:message key='form.bcbirthsummo.placeOfBirth'/> <input type="checkbox" name="comLabPlaHosp"
                        ${page.checked('comLabPlaHosp')}/> <fmt:message key='form.bcbirthsummo.hospital'/>&nbsp;&nbsp; <input type="checkbox"
                                                                                              name="comLabPlaHome"
                        ${page.checked('comLabPlaHome')}/> <fmt:message key='form.bcbirthsummo.home'/>
                    &nbsp;&nbsp; <input type="checkbox"
                                        name="comLabPlaTran"
                            ${page.checked('comLabPlaTran')}/> <fmt:message key='form.bcbirthsummo.transferInLabour'/>
                </td>
            </tr>
            <tr>
                <td colspan="2"><textarea name="comLabBirth" style="width: 100%"
                                          cols="100" rows="2"><carlos:encode value="${page.values['comLabBirth']}"/></textarea>
                </td>
            </tr>
        </table>

        <hr>
        <table class="small8" width="100%" border="0" cellspacing="0"
               cellpadding="0">
            <tr>
                <td colspan="2" nowrap><B><fmt:message key='form.bcbirthsummo.consultTo'/></B> <input type="text"
                                                                 name="consultTo" size="30" maxlength="120"
                                                                 value="${carlos:forHtmlAttribute(page.values['consultTo'])}"/>
                    &nbsp;| <fmt:message key='form.bcbirthsummo.admission'/> <input type="text" name="admisDateTime"
                                             id="admisDateTime" size="12" maxlength="16"
                                             value="${carlos:forHtmlAttribute(page.values['admisDateTime'])}"/>
                    <img src="${pageContext.request.contextPath}/images/cal.gif" id="admisDateTime_cal" alt=""></td>
                <td width="20%"><fmt:message key='form.bcbirthsummo.signature'/></td>
                <td width="20%"><fmt:message key='form.bcbirthsummo.signature'/></td>
            </tr>
            <tr>
                <td width="15%"><input type="checkbox" name="conObste"
                        ${page.checked('conObste')}/> <fmt:message key='form.bcbirthsummo.obstetrician'/>
                </td>
                <td><input type="checkbox" name="conPedia"
                        ${page.checked('conPedia')}/> <fmt:message key='form.bcbirthsummo.pediatrician'/>&nbsp;&nbsp;&nbsp; | <fmt:message key='form.bcbirthsummo.discharge'/> <input
                        type="text" name="dischargeDateTime" id="dischargeDateTime"
                        size="12" maxlength="16"
                        value="${carlos:forHtmlAttribute(page.values['dischargeDateTime'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                             id="dischargeDateTime_cal" alt=""> | PP LOS <input type="text"
                                                                                         name="ppLos"
                                                                                         data-on-dblclick="bcPerinatal.calcPPLOS"
                                                                                         class="spe" size="3"
                                                                                         maxlength="3"
                                                                                         value="${carlos:forHtmlAttribute(page.values['ppLos'])}"/> <fmt:message key='form.bcbirthsummo.hoursShort'/>
                </td>
                <td><input type="text" name="conRmSignat" style="width: 100%"
                           size="30" maxlength="60"
                           value="${carlos:forHtmlAttribute(page.values['conRmSignat'])}"/>
                </td>
                <td><input type="text" name="conMdSignat" style="width: 100%"
                           size="30" maxlength="60"
                           value="${carlos:forHtmlAttribute(page.values['conMdSignat'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="checkbox" name="conFamPhy"
                        ${page.checked('conFamPhy')}/> <fmt:message key='form.bcbirthsummo.familyPhysician'/>
                </td>
                <td nowrap>
                    <table class="small8" width="100%" border="0" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <td nowrap><input type="checkbox" name="conOther"
                                    ${page.checked('conOther')}/> <fmt:message key='form.bcbirthsummo.other'/> <input type="text"
                                                                                  name="conOtherTxt" size="20"
                                                                                  maxlength="30"
                                                                                  value="${carlos:forHtmlAttribute(page.values['conOtherTxt'])}"/>
                            </td>
                            <td align="right" nowrap><fmt:message key='form.bcbirthsummo.los'/> <input type="text"
                                                                   name="conLos" data-on-dblclick="bcPerinatal.calcLOS" class="spe"
                                                                   size="3"
                                                                   maxlength="3"
                                                                   value="${carlos:forHtmlAttribute(page.values['conLos'])}"/> hr
                            </td>
                        </tr>
                    </table>

                </td>
                <td align="right"><fmt:message key='form.bcbirthsummo.rmRn'/></td>
                <td align="right"><fmt:message key='form.bcbirthsummo.mdRm'/></td>
            </tr>
        </table>

        <table class="small8" width="100%" border="1" cellspacing="0"
               cellpadding="0">
            <tr>
                <td><fmt:message key='form.bcbirthsummo.footer'/><br>
                    * <fmt:message key='form.bcbirthsummo.dateFormatNote'/> <span class="small8">(dd/mm/yyyy)</span></td>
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
                    <input type="submit" value="${carlos:forHtmlAttribute(btnPrint)}"
                           data-on-click="bcPerinatal.printPdf"/>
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
