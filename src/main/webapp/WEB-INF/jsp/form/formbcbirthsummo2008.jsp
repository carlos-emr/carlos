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
    @oscar.formDB Table="formBCBirthSumMo2008"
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
        <input type="hidden" name="form_class" value="BCBirthSumMo2008"/>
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
                            <th><c:if test="${page.viewOnly}"><font color="yellow"><fmt:message key="form.bcbirthsummo.viewPage"/> </font></c:if>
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
                                                ${page.checked('twinA')}/> <fmt:message key='form.bcbirthsummo.twinA'/> <br>
                                            <input type="checkbox" name="twinB"
                                                    ${page.checked('twinB')}/> <fmt:message key='form.bcbirthsummo.twinB'/>
                                        </td>
                                        <td><input type="checkbox" name="tripletA"
                                                ${page.checked('tripletA')}/> <fmt:message key='form.bcbirthsummo.tripletA'/> <br>
                                            <input type="checkbox" name="tripletB"
                                                    ${page.checked('tripletB')}/> <fmt:message key='form.bcbirthsummo.tripletB'/> <br>
                                            <input type="checkbox" name="tripletC"
                                                    ${page.checked('tripletC')}/> <fmt:message key='form.bcbirthsummo.tripletC'/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="3"><fmt:message key='form.bcbirthsummo.gestAge'/> <input type="text" name="gestAge"
                                                                          size="5" maxlength="5"
                                                                          value="${carlos:forHtmlAttribute(page.values['gestAge'])}"/>
                                            <fmt:message key='form.bcbirthsummo.wks'/> <input type="text" name="gestWks" size="5" maxlength="5"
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
                                <b>G&nbsp;</b><input type="text"
                                                     name="pg1_gravida" size="4" maxlength="4"
                                                     value="${carlos:forHtmlAttribute(page.values['pg1_gravida'])}"/>
                                <b>T&nbsp;</b><input type="text"
                                                     name="pg1_term" size="3" maxlength="4"
                                                     value="${carlos:forHtmlAttribute(page.values['pg1_term'])}"/>
                                <b>P&nbsp;</b><input type="text"
                                                     name="pg1_preterm" size="3" maxlength="4"
                                                     value="${carlos:forHtmlAttribute(page.values['pg1_preterm'])}"/>
                                <b>A&nbsp;</b><input type="text"
                                                     name="pg1_abortion" size="3" maxlength="3"
                                                     value="${carlos:forHtmlAttribute(page.values['pg1_abortion'])}"/>
                                <b>L&nbsp;</b><input type="text"
                                                     name="pg1_living" size="3" maxlength="3"
                                                     value="${carlos:forHtmlAttribute(page.values['pg1_living'])}"/><br>
                                <b>EDD&nbsp;</b><input type="text" name="pg1_EDD" id="pg1_EDD" size="11" maxlength="11"
                                                       value="${carlos:forHtmlAttribute(page.values['pg1_EDD'])}"/>
                                <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_EDD_cal" alt="">
                            </td>
                        </tr>
                    </table>

                </td>
                <td>

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="55%"><fmt:message key='form.bcbirthsummo.date'/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                      id="pg1_formDate_cal" alt=""> <c:if test="${page.syncAvailable}"><b><a href="#" data-on-click="bcPerinatal.syncDemo"><font color="red"><fmt:message key="form.bcbirthsummo.synchronize"/></font></a></b></c:if>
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
                            <td width="45%" nowrap><span class="small9">
					   
					   <input type="checkbox" name="labNoLabour1" ${page.checked('labNoLabour1')}/> <fmt:message key='form.bcbirthsummo.noLabour'/> &nbsp;&nbsp; <br>
					   
					   <input type="checkbox" name="labSpontaneous1" ${page.checked('labSpontaneous1')}/> <fmt:message key='form.bcbirthsummo.spontaneous'/> &nbsp;&nbsp; <br>
						
						<input type="checkbox" name="labAugmented1" ${page.checked('labAugmented1')}/> <fmt:message key='form.bcbirthsummo.augmented'/> &nbsp;&nbsp;
						
						<input type="checkbox" name="labArm1" ${page.checked('labArm1')}/> <fmt:message key='form.bcbirthsummo.arm'/> &nbsp;&nbsp;
						
						<input type="checkbox" name="labOxytocin1" ${page.checked('labOxytocin1')}/> <fmt:message key='form.bcbirthsummo.oxytocin'/> &nbsp;&nbsp; </span>

                                <input type="checkbox" name="labOtherChk1" ${page.checked('labOtherChk1')}/> <fmt:message key='form.bcbirthsummo.other'/>

                                <input type="text" name="labOther1" size="15" maxlength="40"
                                value="${carlos:forHtmlAttribute(page.values['labOther1'])}" /> &nbsp;<fmt:message key='form.bcbirthsummo.indication'/>

                                <input type="text" name="labIndication1" size="20" maxlength="40"
                                value="${carlos:forHtmlAttribute(page.values['labIndication1'])}" />

                            </td>
                        </tr>
                        <tr>
                            <td nowrap><span class="small8"> <input type="checkbox"
                                                                    name="labInduced2"
                                    ${page.checked('labInduced2')}/> <fmt:message key='form.bcbirthsummo.induced'/> &nbsp;&nbsp;
						
						<input type="checkbox"
                               name="labFoley2"
                                ${page.checked('labFoley2')}/> <fmt:message key='form.bcbirthsummo.foley'/> &nbsp;&nbsp;


						<input type="checkbox"
                               name="labArm2"
                                ${page.checked('labArm2')}/> <fmt:message key='form.bcbirthsummo.armColon'/> &nbsp;&nbsp;
						
												
						<input
                                type="checkbox" name="labOxytocin2"
                                ${page.checked('labOxytocin2')}/> <fmt:message key='form.bcbirthsummo.oxytocin'/> &nbsp;&nbsp; </span>

                                <input type="checkbox"
                                       name="labProstaglandin2"
                                        ${page.checked('labProstaglandin2')}/> <fmt:message key='form.bcbirthsummo.prostaglandinInserted'/>&nbsp;
                                <input type="text" name="labNumInserted" size="2" maxlength="2"
                                       value="${carlos:forHtmlAttribute(page.values['labNumInserted'])}"/>

                                <input type="checkbox" name="labOtherChk2"
                                        ${page.checked('labOtherChk2')}/> <span class="small9"> <fmt:message key='form.bcbirthsummo.other'/> </span>
                                <input type="text" name="labOther2" size="15" maxlength="60"
                                value="${carlos:forHtmlAttribute(page.values['labOther2'])}" />

                                <span class="small9"> &nbsp;<fmt:message key='form.bcbirthsummo.primaryIndication'/></span>


                                <input type="text" name="labIndication2" size="50" maxlength="80"
                                value="${carlos:forHtmlAttribute(page.values['labIndication2'])}" />

                            </td>
                        </tr>
                    </table>

                </td>
            </tr>
            <tr>
                <td>

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                        <th align="left"><fmt:message key='form.bcbirthsummo.intrapartum'/></th>
                        </tr>


                        <tr>
                            <td><span class="small9"> <B><fmt:message key='form.bcbirthsummo.liquor'/></B> <input
                                    type="checkbox" name="labAmnFluClear"
                                    ${page.checked('labAmnFluClear')}/> <fmt:message key='form.bcbirthsummo.clear'/> &nbsp;&nbsp;

						<input type="checkbox"
                               name="labAmnFluMeco"
                                ${page.checked('labAmnFluMeco')}/> <fmt:message key='form.bcbirthsummo.meconium'/> &nbsp;&nbsp;
						
						<input type="checkbox"
                               name="labAmnFluBloody"
                                ${page.checked('labAmnFluBloody')}/> <fmt:message key='form.bcbirthsummo.bloody'/> &nbsp;&nbsp;

                            </td>
                        </tr>
                        <tr>
                            <td><span class="small9"> <fmt:message key='form.bcbirthsummo.fetalSurveillance'/>&nbsp;&nbsp;<input
                                    type="checkbox" name="labInterAusc"
                                    ${page.checked('labInterAusc')}/> INTERMITTENT AUSCULTATION &nbsp;&nbsp;
						
						<input
                                type="checkbox" name="labExtEfm"
                                ${page.checked('labExtEfm')}/> <fmt:message key='form.bcbirthsummo.externalEfm'/> &nbsp;&nbsp;
						
						<input
                                type="checkbox" name="labIntEfm"
                                ${page.checked('labIntEfm')}/> <fmt:message key='form.bcbirthsummo.internalEfm'/> &nbsp;&nbsp;

						
											
						<input
                                type="checkbox" name="labIupc"
                                ${page.checked('labIupc')}/> <fmt:message key='form.bcbirthsummo.iupc'/> &nbsp;&nbsp;
						
						
						<fmt:message key='form.bcbirthsummo.indicationForEfm'/>
						<input type="text"
                               name="labIndicationEFM" size="20" maxlength="20"
                               value="${carlos:forHtmlAttribute(page.values['labIndicationEFM'])}"/>
								
						
						<br>
					
					
						<input
                                type="checkbox" name="labFetalBld"
                                ${page.checked('labFetalBld')}/>FETAL BLOOD SAMPLING &nbsp;
											
					
						LOWEST: pH <input type="text"
                                          name="labFetalBldPh" size="10" maxlength="10"
                                          value="${carlos:forHtmlAttribute(page.values['labFetalBldPh'])}"/> Base Excess <input type="text" name="labFetalBldBe"
                                                                             size="10" maxlength="10"
                                                                             value="${carlos:forHtmlAttribute(page.values['labFetalBldBe'])}"/> </span></td>
                        </tr>
                        <tr>
                            <table width="100%" border="1" cellspacing="0" cellpadding="0">
                                <td width="33%">

                                <b><fmt:message key='form.bcbirthsummo.fetalPresentation'/></b>

                                    <input type="checkbox"
                                           name="labCephalic" ${page.checked('labCephalic')}/> <fmt:message key='form.bcbirthsummo.cephalic'/> &nbsp;
                                    <input type="checkbox" name="labBreech" ${page.checked('labBreech')}/>Breech &nbsp;
                                    <input type="checkbox" name="labFrank" ${page.checked('labFrank')}/>Frank &nbsp;
                                    <br>
                                    <input type="checkbox"
                                           name="labComplete" ${page.checked('labComplete')}/>Complete &nbsp;
                                    <input type="checkbox"
                                           name="labIncomplete" ${page.checked('labIncomplete')}/>Incomplete &nbsp;
                                    <input type="checkbox"
                                           name="labFootling" ${page.checked('labFootling')}/>Footling &nbsp;
                                    <br>
                                    <fmt:message key='form.bcbirthsummo.otherPresentation'/> (<fmt:message key='form.bcbirthsummo.specify'/>) <input type="text" name="labOtherPresentation"
                                                                         size="50" maxlength="80"
                                    value="${carlos:forHtmlAttribute(page.values['labOtherPresentation'])}" />
                                </td>

                                <td width="33%">
                                    <b><fmt:message key='form.bcbirthsummo.analgesiaAnaesthesia'/></b><br>
                                    <input type="checkbox"
                                           name="AnalgesiaNone" ${page.checked('AnalgesiaNone')}/> <fmt:message key='form.bcbirthsummo.none'/> &nbsp;
                                    <input type="checkbox"
                                           name="AnalgesiaOpioids" ${page.checked('AnalgesiaOpioids')}/> <fmt:message key='form.bcbirthsummo.opioids'/> &nbsp;
                                    <input type="checkbox"
                                           name="AnalgesiaEntonox" ${page.checked('AnalgesiaEntonox')}/> <fmt:message key='form.bcbirthsummo.entonox'/> &nbsp;
                                    <br>
                                    <input type="checkbox"
                                           name="AnalgesiaLocal" ${page.checked('AnalgesiaLocal')}/> <fmt:message key='form.bcbirthsummo.local'/> &nbsp;
                                    <input type="checkbox"
                                           name="AnalgesiaPudendal" ${page.checked('AnalgesiaPudendal')}/> <fmt:message key='form.bcbirthsummo.pudendal'/> &nbsp;
                                    <input type="checkbox"
                                           name="AnalgesiaOther" ${page.checked('AnalgesiaOther')}/> <fmt:message key='form.bcbirthsummo.other'/> &nbsp;
                                    <input type="text" name="AnalgesiaOthertext" size="10" maxlength="10"
                                           value="${carlos:forHtmlAttribute(page.values['AnalgesiaOthertext'])}"/>

                                    <br>
                                    <fmt:message key='form.bcbirthsummo.labour'/> <input type="checkbox"
                                                  name="LabourEpidural" ${page.checked('LabourEpidural')}/> <fmt:message key='form.bcbirthsummo.epidural'/> &nbsp;
                                    <input type="checkbox"
                                           name="LabourSpinal" ${page.checked('LabourSpinal')}/> <fmt:message key='form.bcbirthsummo.spinal'/> &nbsp;
                                    <input type="checkbox"
                                           name="LabourCombined" ${page.checked('LabourCombined')}/> <fmt:message key='form.bcbirthsummo.combined'/> &nbsp;
                                    <br>
                                    CS <input type="checkbox"
                                              name="CSEpidural" ${page.checked('CSEpidural')}/> <fmt:message key='form.bcbirthsummo.epidural'/> &nbsp;
                                    <input type="checkbox" name="CSSpinal" ${page.checked('CSSpinal')}/> <fmt:message key='form.bcbirthsummo.spinal'/> &nbsp;
                                    <input type="checkbox" name="CSCombined" ${page.checked('CSCombined')}/> <fmt:message key='form.bcbirthsummo.combined'/> &nbsp;
                                    <input type="checkbox" name="CSGeneral" ${page.checked('CSGeneral')}/> <fmt:message key='form.bcbirthsummo.general'/> &nbsp;
                                </td>

                                <td width="33%">

                                    <b><fmt:message key='form.bcbirthsummo.prophylacticAntibiotics'/></b>
                                    <br>
                                    <input type="checkbox"
                                           name="ProphylacticNone" ${page.checked('ProphylacticNone')}/> <fmt:message key='form.bcbirthsummo.none'/> &nbsp;<br>
                                    <input type="checkbox"
                                           name="ProphylacticIntrapartum" ${page.checked('ProphylacticIntrapartum')}/> <fmt:message key='form.bcbirthsummo.intrapartumDoses'/> &nbsp;
                                    <input type="text" name="ProphylacticIntrapartumDoses" size="10" maxlength="10"
                                           value="${carlos:forHtmlAttribute(page.values['ProphylacticIntrapartumDoses'])}"/><br>
                                    <input type="checkbox"
                                           name="ProphylacticIntraoperative" ${page.checked('ProphylacticIntraoperative')}/> <fmt:message key='form.bcbirthsummo.intraoperative'/> &nbsp;<br>
                                    <input type="checkbox"
                                           name="ProphylacticOther" ${page.checked('ProphylacticOther')}/> <fmt:message key='form.bcbirthsummo.other'/> &nbsp;
                                    <input type="text" name="ProphylacticOtherText" size="10" maxlength="10"
                                           value="${carlos:forHtmlAttribute(page.values['ProphylacticOtherText'])}"/>
                                </td>

                        </tr>
                    </table>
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
                                <div class="small10">4. DELIVERY</div>
                            </B></td>
                        </tr>
                        <tr>
                            <td colspan="4" nowrap>
                                <fmt:message key='form.bcbirthsummo.fetalPositionAtOnsetOfLabour'/>
                                <input type="text" name="delFetalPosLab" size="30" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['delFetalPosLab'])}"/> <br>
                                <fmt:message key='form.bcbirthsummo.fetalPositionAtDelivery'/>&nbsp;&nbsp;
                                <input type="checkbox" name="delOA" ${page.checked('delOA')}/>OA &nbsp;
                                <input type="checkbox" name="delOP" ${page.checked('delOP')}/>OP &nbsp;
                                <input type="checkbox" name="delOther" ${page.checked('delOther')}/><fmt:message key='form.bcbirthsummo.otherPresentation'/> &nbsp;
                                <input type="text" name="delOtherText" size="20" maxlength="20"
                                       value="${carlos:forHtmlAttribute(page.values['delOtherText'])}"/>
                                <br>
                                <input type="checkbox" name="delSvd" ${page.checked('delSvd')}/> SVD &nbsp;
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" nowrap>
                                <fmt:message key='form.bcbirthsummo.vbacCandidate'/>&nbsp;&nbsp;
                                <input type="checkbox"
                                       name="delVBACCandidateNo" ${page.checked('delVBACCandidateNo')}/><fmt:message key='global.no'/>&nbsp;
                                <input type="checkbox"
                                       name="delVBACCandidateYes" ${page.checked('delVBACCandidateYes')}/><fmt:message key='global.yes'/>&nbsp;&nbsp;
                                <fmt:message key='form.bcbirthsummo.trailOfLabour'/>&nbsp;<input type="checkbox"
                                                            name="delVBACCandidateElective" ${page.checked('delVBACCandidateElective')}/>&nbsp;<fmt:message key='form.bcbirthsummo.elective'/>&nbsp;&nbsp;&nbsp;
                                <fmt:message key='form.bcbirthsummo.cs'/><input type="checkbox"
                                         name="delVBACCandidateCS" ${page.checked('delVBACCandidateCS')}/><br>
                            </td>
                        </tr>

                        <tr>
                            <td width="25%" valign="top">
                                <br>
                                <input type="checkbox" name="delAssiDel" ${page.checked('delAssiDel')}/> <fmt:message key='form.bcbirthsummo.assisted'/>
                            </td>
                            <td width="25%" valign="top">
                                <br>
                                <input type="checkbox" name="delVacuum" ${page.checked('delVacuum')}/> <fmt:message key='form.bcbirthsummo.vacuum'/>
                            </td>
                            <td width="25%" valign="top">
                                <br>
                                &nbsp;&nbsp;<fmt:message key='form.bcbirthsummo.forceps'/><br>
                                <input type="checkbox" name="delOutlet" ${page.checked('delOutlet')}/> Outlet <br>
                                <input type="checkbox" name="delLow" ${page.checked('delLow')}/> Low<br>
                                <input type="checkbox" name="delMid" ${page.checked('delMid')}/> Mid<br>
                                <input type="checkbox" name="delRotation" ${page.checked('delRotation')}/> Rotation<br>
                            </td>
                            <td width="25%" valign="top">
                                <br>
                                &nbsp;&nbsp;Application<br>
                                <input type="checkbox" name="delEasy" ${page.checked('delEasy')}/> Easy <br>
                                <input type="checkbox" name="delModDiff" ${page.checked('delModDiff')}/> Mod. Difficult <br>
                                <input type="checkbox" name="delDiff" ${page.checked('delDiff')}/> Difficult <br>

                            </td>
                        </tr>
                        <tr>
                            <td colspan="4">
                                <input type="checkbox" name="delCesSect" ${page.checked('delCesSect')}/> <fmt:message key='form.bcbirthsummo.cesarean'/>
                                <input type="checkbox" name="delPrim" ${page.checked('delPrim')}/> <fmt:message key='form.bcbirthsummo.primary'/>
                                <input type="checkbox" name="delRepeat" ${page.checked('delRepeat')}/> <fmt:message key='form.bcbirthsummo.repeat'/>:
                                CS #<input type="text" name="delCesSectNo" size="6" maxlength="20"
                                           value="${carlos:forHtmlAttribute(page.values['delCesSectNo'])}"/>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4">
                                <br>
                                &nbsp;&nbsp;<fmt:message key='form.bcbirthsummo.primaryIndication'/> <input type="text" name="delPrimaryIndication" size="30"
                                                                       maxlength="40"
                                                                       value="${carlos:forHtmlAttribute(page.values['delPrimaryIndication'])}"/><br>
                                &nbsp;&nbsp;<input type="checkbox"
                                                   name="delElective" ${page.checked('delElective')}/> <fmt:message key='form.bcbirthsummo.elective'/>
                                <input type="checkbox" name="delUrgent" ${page.checked('delUrgent')}/> <fmt:message key='form.bcbirthsummo.urgent'/>
                                <input type="checkbox" name="delEmergent" ${page.checked('delEmergent')}/> <fmt:message key='form.bcbirthsummo.emergent'/>
                            </td>
                        </tr>

                        <tr>
                            <td nowrap>
                                <fmt:message key='form.bcbirthsummo.decisionAt'/>
                                <input type="text" name="delDecisionDate" id="delDecisionDate" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['delDecisionDate'])}"/><img
                                    src="${pageContext.request.contextPath}/images/cal.gif" id="delDecisionDate_cal" alt="">
                            </td>
                            <td>
                                <input type="text" name="delDecisionHrs" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['delDecisionHrs'])}"/>hrs
                            </td>

                            <td>
                                <input type="text" name="delDecisionCM" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['delDecisionCM'])}"/>cm
                            </td>
                        </tr>
                        <tr>
                            <td align="right" nowrap>
                                <fmt:message key='form.bcbirthsummo.dateFormat'/>
                            </td>
                            <td align="center">
                                <fmt:message key='form.bcbirthsummo.time'/>
                            </td>

                            <td>
                                <fmt:message key='form.bcbirthsummo.cervixDialated'/>
                            </td>

                        </tr>

                        <tr>
                            <td nowrap>
                                <fmt:message key='form.bcbirthsummo.maternalPositionAtDelivery'/>:<br>
                                <input type="text" name="delDecisionMaternalPosition" size="30" maxlength="30"
                                       value="${carlos:forHtmlAttribute(page.values['delDecisionMaternalPosition'])}"/>

                            </td>

                        </tr>


                    </table>

                </td>


                <td colspan="2" valign="top">

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td colspan="3" valign="top">
                                <fmt:message key='form.bcbirthsummo.oxytocin'/>
                                <input type="checkbox" name="delOxyNone" ${page.checked('delOxyNone')}/> <fmt:message key='form.bcbirthsummo.none'/>
                                <input type="checkbox" name="delOxyIM" ${page.checked('delOxyIM')}/> <fmt:message key='form.bcbirthsummo.im'/>
                                <input type="checkbox" name="delOxyIV" ${page.checked('delOxyIV')}/> <fmt:message key='form.bcbirthsummo.iv'/>
                                <input type="checkbox"
                                       name="delOxyInfusion" ${page.checked('delOxyInfusion')}/> <fmt:message key='form.bcbirthsummo.infusion'/>
                            </td>
                        </tr>
                        <tr>
                            <td width="50%" colspan="2">
                                <table class="small8" width="100%" border="0" cellspacing="0" cellpadding="0">


                                    <tr>
                                        <td><B><fmt:message key='form.bcbirthsummo.placenta'/></B></td>
                                    </tr>
                                    <tr>

                                        <td align="left" nowrap>
                                            <fmt:message key='form.bcbirthsummo.complete'/>
                                            <input type="checkbox"
                                                   name="delPlaCompY" ${page.checked('delPlaCompY')}/> <fmt:message key='global.yes'/>
                                            <input type="checkbox"
                                                   name="delPlaCompN" ${page.checked('delPlaCompN')}/> <fmt:message key='global.no'/> <br>
                                            <input type="checkbox"
                                                   name="delPlaMaternalEffort" ${page.checked('delPlaMaternalEffort')}/> <fmt:message key='form.bcbirthsummo.maternalEffort'/> <br>
                                            <input type="checkbox"
                                                   name="delPlaControlledTraction" ${page.checked('delPlaControlledTraction')}/> <fmt:message key='form.bcbirthsummo.controlledTraction'/> <br>
                                            <input type="checkbox"
                                                   name="delPlaManual" ${page.checked('delPlaManual')}/> <fmt:message key='form.bcbirthsummo.manual'/> <br>
                                            <input type="checkbox"
                                                   name="delPlaOperative" ${page.checked('delPlaOperative')}/> <fmt:message key='form.bcbirthsummo.operative'/> <br>

                                            <fmt:message key='form.bcbirthsummo.sentToPathology'/>
                                            <input type="checkbox"
                                                   name="delPlaPSPY" ${page.checked('delPlaPSPY')}/> <fmt:message key='global.yes'/>
                                            <input type="checkbox"
                                                   name="delPlaPSPN" ${page.checked('delPlaPSPN')}/> <fmt:message key='global.no'/>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                            <td width="50%">
                                <table class="small8" width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td>
                                            <B><fmt:message key='form.bcbirthsummo.cord'/></B>
                                        </td>
                                    </tr>
                                    <tr>

                                        <td width="50%" align="left" nowrap>
                                            <fmt:message key='form.bcbirthsummo.cordVessels'/>
                                            <input type="checkbox"
                                                   name="delCord2" ${page.checked('delCord2')}/> 2
                                            <input type="checkbox"
                                                   name="delCord3" ${page.checked('delCord3')}/> 3 <br>
                                            <fmt:message key='form.bcbirthsummo.cordGasses'/>
                                            <input type="checkbox"
                                                   name="delCordGassesYes" ${page.checked('delCordGassesYes')}/> <fmt:message key='global.yes'/> <br>
                                            <input type="checkbox"
                                                   name="delCordGassesNo" ${page.checked('delCordGassesNo')}/> <fmt:message key='global.no'/> <br>
                                            <fmt:message key='form.bcbirthsummo.cordClamped'/>
                                            <input type="checkbox"
                                                   name="delCordClampedEarly" ${page.checked('delCordClampedEarly')}/> <fmt:message key='form.bcbirthsummo.earlyLessThan2Min'/><br>
                                            <input type="checkbox"
                                                   name="delCordClampedLate" ${page.checked('delCordClampedLate')}/> <fmt:message key='form.bcbirthsummo.lateMoreThan2Min'/><br>
                                            <fmt:message key='form.bcbirthsummo.abnormalitiesComplications'/>:<br>
                                            <input type="text" name="delCordAbormalitiesComplications" size="20"
                                                   maxlength="20"
                                                   value="${carlos:forHtmlAttribute(page.values['delCordAbormalitiesComplications'])}"/>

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
                                        <td colspan="2">
                                            <input type="checkbox"
                                                   name="delPerIntact" ${page.checked('delPerIntact')}/> <fmt:message key='form.bcbirthsummo.intact'/> <br>
                                            <input type="checkbox"
                                                   name="delPerLaceration" ${page.checked('delPerLaceration')}/> <fmt:message key='form.bcbirthsummo.laceration'/> <br>
                                            &nbsp;&nbsp;&nbsp;
                                            <input type="checkbox"
                                                   name="delPer1" ${page.checked('delPer1')}/> <fmt:message key='form.bcbirthsummo.first'/>
                                            <input type="checkbox"
                                                   name="delPer2" ${page.checked('delPer2')}/> <fmt:message key='form.bcbirthsummo.second'/>
                                            <input type="checkbox"
                                                   name="delPer3" ${page.checked('delPer3')}/> <fmt:message key='form.bcbirthsummo.third'/>
                                            <input type="checkbox"
                                                   name="delPer4" ${page.checked('delPer4')}/> <fmt:message key='form.bcbirthsummo.fourth'/>
                                            <br>
                                            <input type="checkbox"
                                                   name="delPerEpisio" ${page.checked('delPerEpisio')}/> <fmt:message key='form.bcbirthsummo.episiotomy'/>
                                            <input type="checkbox"
                                                   name="delPerMidline" ${page.checked('delPerMidline')}/> <fmt:message key='form.bcbirthsummo.midline'/>
                                            <input type="checkbox"
                                                   name="delPerMedio" ${page.checked('delPerMedio')}/> <fmt:message key='form.bcbirthsummo.mediolateral'/>
                                            <br>
                                            <input type="checkbox"
                                                   name="delPerCerTear" ${page.checked('delPerCerTear')}/> <fmt:message key='form.bcbirthsummo.cervicalTear'/> <br>
                                            <input type="checkbox"
                                                   name="delPerOthTrau" ${page.checked('delPerOthTrau')}/> <fmt:message key='form.bcbirthsummo.otherTrauma'/>:
                                            <input type="text" name="delPerOthTrauSpec" size="12" maxlength="60"
                                                   value="${carlos:forHtmlAttribute(page.values['delPerOthTrauSpec'])}"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="3" align="right" nowrap>
                                            <fmt:message key='form.bcbirthsummo.initials'/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td nowrap>
                                            <fmt:message key='form.bcbirthsummo.spongeCountCorrect'/>
                                            <input type="checkbox"
                                                   name="delEstSpoY1"    ${page.checked('delEstSpoY1')}/> <fmt:message key='global.yes'/>
                                            <input type="checkbox"
                                                   name="delEstSpoN1" ${page.checked('delEstSpoN1')}/> <fmt:message key='global.no'/>
                                            <input type="text" name="delEstSpoInit1" size="10" maxlength="50"
                                                   value="${carlos:forHtmlAttribute(page.values['delEstSpoInit1'])}"/>
                                        </td>
                                    </tr>


                                    <tr>
                                        <td nowrap>
                                            <fmt:message key='form.bcbirthsummo.needleCountCorrect'/>
                                            <input type="checkbox"
                                                   name="delEstSpoY2" ${page.checked('delEstSpoY2')}/> <fmt:message key='global.yes'/>
                                            <input type="checkbox"
                                                   name="delEstSpoN2" ${page.checked('delEstSpoN2')}/> <fmt:message key='global.no'/>
                                            <input type="text" name="delEstSpoInit2" size="10" maxlength="50"
                                                   value="${carlos:forHtmlAttribute(page.values['delEstSpoInit2'])}"/>
                                        </td>
                                    </tr>

                                    <tr>
                                        <td colspan="2">
                                            <fmt:message key='form.bcbirthsummo.repairedBy'/>:
                                            <input type="text" name="delPerSutu" size="12" maxlength="60"
                                                   value="${carlos:forHtmlAttribute(page.values['delPerSutu'])}"/><fmt:message key='form.bcbirthsummo.mdRm'/>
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
                                        <td nowrap>
                                            <input type="checkbox"
                                                   name="delEstBld1" ${page.checked('delEstBld1')}/> &lt;500 cc &nbsp;&nbsp;
                                            <input type="checkbox"
                                                   name="delEstBld2" ${page.checked('delEstBld2')}/> &lt;500-1000 cc &nbsp;&nbsp;
                                            <input type="checkbox"
                                                   name="delEstBld3" ${page.checked('delEstBld3')}/> &gt;1000 cc <BR>
                                            <fmt:message key='form.bcbirthsummo.interventionRequired'/>
                                            <input type="checkbox"
                                                   name="delEstBldY" ${page.checked('delEstBldY')}/> <fmt:message key='global.yes'/>
                                            <input type="checkbox"
                                                   name="delEstBldN" ${page.checked('delEstBldN')}/> <fmt:message key='global.no'/>
                                            <br>
                                            <fmt:message key='form.bcbirthsummo.ifYes'/><br>
                                            <input type="checkbox"
                                                   name="delEstBldMedication" ${page.checked('delEstBldMedication')}/> <fmt:message key='form.bcbirthsummo.medication'/> <br>
                                            <input type="checkbox"
                                                   name="delEstBldBloodProducts" ${page.checked('delEstBldBloodProducts')}/> <fmt:message key='form.bcbirthsummo.bloodProducts'/> <br>
                                            <input type="checkbox"
                                                   name="delEstBldOther" ${page.checked('delEstBldOther')}/> <fmt:message key='form.bcbirthsummo.otherSpecify'/>:
                                            <input type="text" name="delEstBldOtherSpec" size="15" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['delEstBldOtherSpec'])}"/>
                                        </td>
                                    </tr>
                                </table>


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
                                <div class="small10"><fmt:message key='form.bcbirthsummo.timeSummary'/></div>
                            </B></td>
                        </tr>
                        <tr>
                            <td width="60%" valign="top">

                                <table class="small8" width="100%" border="0" cellspacing="0" cellpadding="2">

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
                                        <td align="right"><fmt:message key='form.bcbirthsummo.firstStage'/></td>
                                        <td><input type="text" name="birTimeHour2"
                                                   style="width: 100%" size="5" maxlength="5"
                                                   value="${carlos:forHtmlAttribute(page.values['birTimeHour2'])}"/></td>
                                        <td><input type="text" name="birTimeDate2" id="birTimeDate2"
                                                   size="10" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['birTimeDate2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                                      id="birTimeDate2_cal" alt=""></td>
                                    </tr>
                                    <tr>
                                        <td align="right"><fmt:message key='form.bcbirthsummo.secondStage'/></td>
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
                                        <th><fmt:message key='form.bcbirthsummo.hours'/></th>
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
                                        <td align="right" colspan="2" rowspan="2"><fmt:message key='form.bcbirthsummo.duration'/> <fmt:message key='form.bcbirthsummo.ofRupturedMembranes'/>
                                        </td>
                                        <td><fmt:message key='form.bcbirthsummo.hours'/></td>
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
                                                    ${page.checked('birAmbiguous')}/> <fmt:message key='form.bcbirthsummo.undifferentiated'/>
                                        </td>
                                        <td width="33%" colspan="3"><fmt:message key='form.bcbirthsummo.apgar'/></td>
                                        <td width="10%" rowspan="2" nowrap><fmt:message key='form.bcbirthsummo.weightGrams'/><BR>
                                            <input type="text" name="birWeight" style="width: 100%" size="5"
                                                   maxlength="6" value="${carlos:forHtmlAttribute(page.values['birWeight'])}"/></td>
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
                            <td width="10%"><fmt:message key='form.bcbirthsummo.deliveredBy'/>
                            </td>
                            <td><input type="text" name="birDelBy" style="width: 100%"
                                       size="60" maxlength="80"
                                       value="${carlos:forHtmlAttribute(page.values['birDelBy'])}"/>
                            </td>
                        </tr>
                        <tr>
                            <td></td>
                            <td><input type="checkbox" name="birDelMD"
                                    ${page.checked('birDelMD')}/> MD &nbsp;&nbsp; <input type="checkbox"
                                                                                    name="birDelRM"
                                    ${page.checked('birDelRM')}/> RM &nbsp;&nbsp;
                                <input type="checkbox"
                                       name="birDelRN"
                                        ${page.checked('birDelRN')}/> RN &nbsp;&nbsp; <input type="checkbox"
                                                                                    name="birDelOther"
                                        ${page.checked('birDelOther')}/> <fmt:message key='form.bcbirthsummo.otherSpecify'/>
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
                        <tr>
                            <td colspan="2" nowrap>
                                <fmt:message key='form.bcbirthsummo.stillbirth'/>:
                                <input type="checkbox"
                                       name="delStillbirthAntepartum" ${page.checked('delStillbirthAntepartum')}/> <fmt:message key='form.bcbirthsummo.antepartum'/>
                                <input type="checkbox"
                                       name="delStillbirthIntrapartum" ${page.checked('delStillbirthIntrapartum')}/> <fmt:message key='form.bcbirthsummo.intrapartum'/>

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
                        ${page.checked('comLabNormal')}/> <fmt:message key='form.bcbirthsummo.normal'/> &nbsp;&nbsp; <fmt:message key='form.bcbirthsummo.ifNotSpecify'/> <input
                        type="text" name="comLabNormalSpec" size="10" maxlength="20"
                        value="${carlos:forHtmlAttribute(page.values['comLabNormalSpec'])}"/></td>
                <td><fmt:message key='form.bcbirthsummo.placeOfBirth'/> <input type="checkbox" name="comLabPlaHosp"
                        ${page.checked('comLabPlaHosp')}/> <fmt:message key='form.bcbirthsummo.hospital'/> &nbsp;&nbsp; <input type="checkbox"
                                                                                              name="comLabPlaHome"
                        ${page.checked('comLabPlaHome')}/> <fmt:message key='form.bcbirthsummo.home'/>
                    &nbsp;&nbsp; <input type="checkbox"
                                        name="comLabPlaTran"
                            ${page.checked('comLabPlaTran')}/> <fmt:message key='form.bcbirthsummo.other'/>
                    <input type="text" name="comLabPlaTranText" size="10" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['comLabPlaTranText'])}"/></td>
            </tr>
            <tr>
                <td colspan="2"><textarea name="comLabBirth" style="width: 100%" cols="100" rows="2"><carlos:encode value="${page.values['comLabBirth']}"/></textarea>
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
                    &nbsp; | <fmt:message key='form.bcbirthsummo.admission'/> <input type="text" name="admisDateTime"
                                              id="admisDateTime" size="12" maxlength="16"
                                              value="${carlos:forHtmlAttribute(page.values['admisDateTime'])}"/>
                    <img src="${pageContext.request.contextPath}/images/cal.gif" id="admisDateTime_cal" alt="">
                <td width="20%"><fmt:message key='form.bcbirthsummo.signature'/></td>
                <td width="20%"><fmt:message key='form.bcbirthsummo.signature'/></td>
            </tr>
            <tr>
                <td width="15%"><input type="checkbox" name="conObste"
                        ${page.checked('conObste')}/> <fmt:message key='form.bcbirthsummo.obstetrician'/>
                </td>
                <td><input type="checkbox" name="conPedia"
                        ${page.checked('conPedia')}/> <fmt:message key='form.bcbirthsummo.pediatrician'/> | <fmt:message key='form.bcbirthsummo.discharge'/> <input
                        type="text" name="dischargeDateTime" id="dischargeDateTime"
                        size="12" maxlength="16"
                        value="${carlos:forHtmlAttribute(page.values['dischargeDateTime'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                             id="dischargeDateTime_cal" alt="">
                    |
                    <fmt:message key='form.bcbirthsummo.ppLos'/> <input type="text" name="ppLos" data-on-dblclick="bcPerinatal.calcPPLOS" class="spe" size="3" maxlength="3"
                                  value="${carlos:forHtmlAttribute(page.values['ppLos'])}"/> <fmt:message key='form.bcbirthsummo.hr'/>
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
                                                                   value="${carlos:forHtmlAttribute(page.values['conLos'])}"/> <fmt:message key='form.bcbirthsummo.hr'/>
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
                <td><fmt:message key='form.bcbirthsummo.preparedByTheBcReproductiveCareProgram'/> <br>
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
