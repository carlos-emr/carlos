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
        <title><fmt:message key='form.bcnewborn.title2008Page1'/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    <carlos:stylesheet href="/form/bcArStyle.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/formTicks.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcNewborn.js" defer="defer"/>
    </head>
    <body>
        <%--
    @oscar.formDB Table="formBCNewBorn2008"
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
        <input type="hidden" name="form_class" value="BCNewBorn2008"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
        
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head" class="hidePrint">
            <tr>
                <td align="left">
                    <c:if test="${not page.viewOnly}">
                    <input type="submit" value="<fmt:message key='global.save'/>"
                           data-on-click="bcNewborn.save"/> <input type="submit"
                                                                          value="<fmt:message key='global.saveExit'/>"
                                                                          data-on-click="bcNewborn.saveExit"/>

                    </c:if> <input type="submit" value="<fmt:message key='global.btnExit'/>"
                              data-on-click="bcNewborn.exit"/> <input type="submit"
                                                                             value="<fmt:message key='global.btnPrint'/>"
                                                                             data-on-click="bcNewborn.print"/>
                </td>
                <c:if test="${not page.viewOnly}">

                <td align="right">
                <td align="right"><b><fmt:message key='form.bcnewborn.edit'/>:</b><fmt:message key='form.bcnewborn.part1'/> | <a
                        href="form/formBCNewBorn2008pg2?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}"><fmt:message key='form.bcnewborn.part2'/>
                    <font size=-2>(pg.1)</font></a> | <a
                        href="form/formBCNewBorn2008pg3?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}"><fmt:message key='form.bcnewborn.part2'/>
                    <font size=-2>(pg.2)</font></a> |
                </td>
                </c:if>
            </tr>
        </table>

        <table cellpadding="0" cellspacing="0" border="0">
            <tr>
                <td width="40%" align="left" valign="top">


                    <br>

                    <table cellpadding="0" cellspacing="0" border="1" align="left" width="100%" style="font-size: 10px;"
                           summary="Section 1.">


                        <tr>
                            <td colspan="3" style="font-size: 14; "><b><fmt:message key='form.bcnewborn.section1'/></b></td>
                        </tr>
                        <tr>
                            <td align="left"><fmt:message key='form.bcnewborn.motherName'/><input name="MothersName" type="text"
                                                                 value="${carlos:forHtmlAttribute(page.values['MothersName'])}"
                                                                 @oscar.formDB/>
                            </td>
                            <td align="center"><fmt:message key='form.bcnewborn.age'/><br><input size="3" name="MothersAge" type="text"
                                                             value="${carlos:forHtmlAttribute(page.values['MothersAge'])}"
                                                             @oscar.formDB/></td>
                            <td align="center"><fmt:message key='form.bcnewborn.motherHospitalNo'/><input name="MothersHospitalID" type="text"
                                                                            value="${carlos:forHtmlAttribute(page.values['MothersHospitalID'])}"
                                                                            @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.surnameOfNewborn'/><br><input name="SurNewBorn"
                                                             value="${carlos:forHtmlAttribute(page.values['SurNewBorn'])}"
                                                             @oscar.formDB/></td>
                            <td><fmt:message key='form.bcnewborn.partnerName'/><br><input name="FathersName"
                                                         value="${carlos:forHtmlAttribute(page.values['FathersName'])}"
                                                         @oscar.formDB/></td>
                            <td><fmt:message key='form.bcnewborn.age'/><br><input size="3" name="FathersAge"
                                              value="${carlos:forHtmlAttribute(page.values['FathersAge'])}" @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td>
                                G<input size="1" name="G" value="${carlos:forHtmlAttribute(page.values['G'])}" @oscar.formDB/>
                                T<input size="1" name="T" value="${carlos:forHtmlAttribute(page.values['T'])}" @oscar.formDB/>
                                P<input size="1" name="P" value="${carlos:forHtmlAttribute(page.values['P'])}" @oscar.formDB/>
                                A<input size="1" name="A" value="${carlos:forHtmlAttribute(page.values['A'])}" @oscar.formDB/>
                                L<input size="1" name="L" value="${carlos:forHtmlAttribute(page.values['L'])}" @oscar.formDB/></td>
                            <td>EDD <input size="8" name="EDD" id="EDD" value="${carlos:forHtmlAttribute(page.values['EDD'])}"
                                           @oscar.formDB/><img src="${pageContext.request.contextPath}/images/cal.gif" id="EDD_cal" data-calendar-field="EDD" alt=""><br>dd/mm/yy
                            </td>
                            <td>by <input name="LMP" type="checkbox" ${page.checked('LMP')} @oscar.formDB
                                          dbType="tinyint(1)"/>LMP <input name="US"
                                                                          type="checkbox" ${page.checked('US')}
                                                                          @oscar.formDB dbType="tinyint(1)"/>US
                            </td>
                        </tr>
                        <tr>

                            <td colspan="3" nowrap="nowrap"> <fmt:message key='form.bcnewborn.bloodGroup'/>:

                                <select name="BloodGroup">
                                    <option value="" ${empty page.values['BloodGroup'] ? 'selected' : ''}></option>
                                    <option value="O" ${page.values['BloodGroup'] eq 'O' ? 'selected' : ''}>O</option>
                                    <option value="A" ${page.values['BloodGroup'] eq 'A' ? 'selected' : ''}>A</option>
                                    <option value="B" ${page.values['BloodGroup'] eq 'B' ? 'selected' : ''}>B</option>
                                    <option value="AB" ${page.values['BloodGroup'] eq 'AB' ? 'selected' : ''}>AB</option>
                                </select>

                                <fmt:message key='form.bcnewborn.rh'/>:
                                <select name="Rh" @oscar.formDB>
                                    <option value="" ${empty page.values['Rh'] ? 'selected' : ''}></option>
                                    <option value="pos" ${page.values['Rh'] eq 'pos' ? 'selected' : ''}>
                                        <fmt:message key="form.bcnewborn.positive"/>
                                    </option>
                                    <option value="neg" ${page.values['Rh'] eq 'neg' ? 'selected' : ''}>
                                        <fmt:message key="form.bcnewborn.negative"/>
                                    </option>
                                </select>
                                <fmt:message key='form.bcnewborn.antibodies'/>:
                                <select name="Antibodies" @oscar.formDB>
                                    <option value="" ${empty page.values['Antibodies'] ? 'selected' : ''}></option>
                                    <option value="None" ${page.values['Antibodies'] eq 'None' ? 'selected' : ''}>
                                        <fmt:message key='form.bcnewborn.none'/>
                                    </option>
                                    <option value="+ve"  ${page.values['Antibodies'] eq '+ve' ? 'selected' : ''}>
                                        <fmt:message key="form.bcnewborn.positive"/>
                                    </option>
                                    <option value="-ve"  ${page.values['Antibodies'] eq '-ve' ? 'selected' : ''}>
                                        <fmt:message key="form.bcnewborn.negative"/>
                                    </option>
                                </select>


                            </td>
                        </tr>
                        <tr>
                            <td colspan="3" nowrap="nowrap">
                                <fmt:message key='form.bcnewborn.riskFactorsForInfant'/><br>
                                <fmt:message key='form.bcnewborn.exposureToSubstances'/> <input name="ExposuretoSubstancesTobacco"
                                                               type="checkbox" ${page.checked('ExposuretoSubstancesTobacco')}
                                                               @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.tobacco'/> <input
                                    name="ExposuretoSubstancesAlcohol"
                                    type="checkbox" ${page.checked('ExposuretoSubstancesAlcohol')}
                                    @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.alcohol'/> <input
                                    name="ExposuretoSubstancesMedication"
                                    type="checkbox" ${page.checked('ExposuretoSubstancesMedication')}
                                    @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.medication'/> <br>
                                <input name="ExposuretoSubstancesOther"
                                       type="checkbox" ${page.checked('ExposuretoSubstancesOther')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.other'/> <input
                                    name="ExposuretoSubstancesOtherText" type="text"
                                    value="${carlos:forHtmlAttribute(page.values['ExposuretoSubstancesOtherText'])}"
                                    @oscar.formDB/><br>
                                <fmt:message key='form.bcnewborn.otherRisk'/> <input name="ExposuretoSubstancesOtherRisk" type="text"
                                                   value="${carlos:forHtmlAttribute(page.values['ExposuretoSubstancesOtherRisk'])}"
                                                   @oscar.formDB/>
                            </td>
                        </tr>
                    </table>


                </td>


                <td width="50%">

                    <table cellpadding="0" cellspacing="0" border="0" width="100%">
                        <tr>
                            <td><fmt:message key='form.bcnewborn.hospitalName'/><br>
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
                            <td><fmt:message key='form.bcnewborn.date'/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_formDate_cal" data-calendar-field="pg1_formDate" alt="">
                                <c:if test="${page.syncRequired}"><b><a href="#" data-on-click="bcNewborn.syncDemo"><font color="red">Synchronize</font></a></b></c:if>
                                <br>
                                <input type="text" name="pg1_formDate" id="pg1_formDate" size="10"
                                       maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_formDate'])}" @oscar.formDB
                                /></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.surname'/><br>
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
                            <td colspan="2"><span class="small9">
                
<a href="#" data-on-click="bcNewborn.openNamePopup" data-url="form/formbcarpg1namepopup?fieldname=c_phyMid&amp;demographic_no=${carlos:forUriComponent(page.demographicNo)}">
                <fmt:message key='form.bcnewborn.physicianMidwifeName'/>
                    </a></span><br>
                                <input type="text" name="c_phyMid" style="width: 100%" size="30"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phyMid'])}" @oscar.formDB/>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
        <table cellpadding="0" cellspacing="0" border="0" width="100%">
            <tr>
                <td width="40%" align="left" valign="top">

                    <table cellpadding="0" cellspacing="0" border="1" width="100%" style="font-size: 10px;"
                           summary="<fmt:message key='form.bcnewborn.apgarScore'/>">
                        <tr>
                            <td colspan="7" style="font-size: 14; "><b><fmt:message key='form.bcnewborn.apgarScore'/></b></td>
                        </tr>
                        <tr>
                            <td>&nbsp;</td>
                            <td align="center">0</td>
                            <td align="center">1</td>
                            <td align="center">2</td>
                            <td align="center">1 min</td>
                            <td align="center">5 min</td>
                            <td align="center">10 min</td>
                        </tr>
                        <tr>
                            <td><b><fmt:message key='form.bcnewborn.heartRate'/></b></td>
                            <td><fmt:message key='form.bcnewborn.absent'/></td>
                            <td>&lt; 100</td>
                            <td>&#8805; 100</td>
                            <td align="center"><input size="1" name="HeartRate1min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['HeartRate1min'])}"/></td>
                            <td align="center"><input size="1" name="HeartRate5min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['HeartRate5min'])}"/></td>
                            <td align="center"><input size="1" name="HeartRate10min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['HeartRate10min'])}"/></td>
                        </tr>
                        <tr>
                            <td><b style="white-space: pre-line;"><fmt:message key='form.bcnewborn.2008.respEffort'/></b></td>
                            <td><fmt:message key='form.bcnewborn.absent'/></td>
                            <td aria-label="<fmt:message key='form.bcnewborn.2008.weakCryHypoventilationLabel'/>"><span aria-hidden="true" style="white-space: pre-line;"><fmt:message key='form.bcnewborn.2008.weakCryHypoventilation'/></span></td>
                            <td><fmt:message key='form.bcnewborn.goodCrying'/></td>
                            <td align="center"><input size="1" name="Resp1min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['Resp1min'])}" @oscar.formDB/>
                            </td>
                            <td align="center"><input size="1" name="Resp5min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['Resp5min'])}" @oscar.formDB/>
                            </td>
                            <td align="center"><input size="1" name="Resp10min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['Resp10min'])}" @oscar.formDB>
                            </td>
                        </tr>
                        <tr>
                            <td><b><fmt:message key='form.bcnewborn.muscleTone'/></b></td>
                            <td><fmt:message key='form.bcnewborn.limp'/></td>
                            <td><fmt:message key='form.bcnewborn.someFlexion'/></td>
                            <td><fmt:message key='form.bcnewborn.activeMotion'/></td>
                            <td align="center"><input size="1" name="MuscleTone1min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['MuscleTone1min'])}"
                                                      @oscar.formDB/></td>
                            <td align="center"><input size="1" name="MuscleTone5min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['MuscleTone5min'])}"
                                                      @oscar.formDB/></td>
                            <td align="center"><input size="1" name="MuscleTone10min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['MuscleTone10min'])}"
                                                      @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><b><fmt:message key='form.bcnewborn.respToStim'/></b></td>
                            <td><fmt:message key='form.bcnewborn.none'/></td>
                            <td><fmt:message key='form.bcnewborn.grimace'/></td>
                            <td aria-label="<fmt:message key='form.bcnewborn.2008.activeWithdrawalLabel'/>"><span aria-hidden="true" style="white-space: pre-line;"><fmt:message key='form.bcnewborn.2008.activeWithdrawal'/></span></td>
                            <td align="center"><input size="1" name="ResptoStim1min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['ResptoStim1min'])}"
                                                      @oscar.formDB/></td>
                            <td align="center"><input size="1" name="ResptoStim5min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['ResptoStim5min'])}"
                                                      @oscar.formDB/></td>
                            <td align="center"><input size="1" name="ResptoStim10min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['ResptoStim10min'])}"
                                                      @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><b><fmt:message key='form.bcnewborn.colour'/></b></td>
                            <td><fmt:message key='form.bcnewborn.bluePale'/></td>
                            <td><fmt:message key='form.bcnewborn.acrocyanosis'/></td>
                            <td><fmt:message key='form.bcnewborn.allPink'/></td>
                            <td align="center"><input size="1" name="Colour1min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['Colour1min'])}" @oscar.formDB/>
                            </td>
                            <td align="center"><input size="1" name="Colour5min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['Colour5min'])}" @oscar.formDB/>
                            </td>
                            <td align="center"><input size="1" name="Colour10min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['Colour10min'])}"
                                                      @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td colspan="4"><b><fmt:message key='form.bcnewborn.apgarTotalScore'/></b></td>
                            <td align="center"><input size="2" name="Total1min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['Total1min'])}" @oscar.formDB/>
                            </td>
                            <td align="center"><input size="2" name="Total5min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['Total5min'])}" @oscar.formDB/>
                            </td>
                            <td align="center"><input size="2" name="Total10min" type="text"
                                                      value="${carlos:forHtmlAttribute(page.values['Total10min'])}" @oscar.formDB/>
                            </td>
                        </tr>
                    </table>

                </td>

                <td width="70%" align="left" valign="top">
                    <table cellpadding="0" cellspacing="0" border="1" width="60%" style="font-size: 10px;"
                           summary="3. Transistion to One Hour of Age">
                        <tr>
                            <td colspan="3" style="font-size: 14;"><b><fmt:message key='form.bcnewborn.2008.transitionToOneHour'/></b></td>
                        </tr>
                        <tr>
                            <td colspan="3">
                                <fmt:message key='form.bcnewborn.positioned'/>:
                                <input name="SkinToSkin" type="checkbox" ${page.checked('SkinToSkin')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.skinToSkin'/>
                                <input name="RadiantWarmer"
                                       type="checkbox" ${page.checked('RadiantWarmer')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.radiantWarmer'/>
                                <input name="PositionedOther"
                                       type="checkbox" ${page.checked('PositionedOther')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.other'/>:
                                <input name="PositionedOtherText" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['PositionedOtherText'])}" @oscar.formDB/>
                                <br>
                                <fmt:message key='form.bcnewborn.amnioticFluid'/>:
                                <input name="AmnioticFluidClear"
                                       type="checkbox" ${page.checked('AmnioticFluidClear')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.clear'/>
                                <input name="AmnioticFluidMeconium"
                                       type="checkbox" ${page.checked('AmnioticFluidMeconium')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.meconium'/>
                                <input name="AmnioticFluidBloody"
                                       type="checkbox" ${page.checked('AmnioticFluidBloody')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.bloody'/>
                                <br>
                                <fmt:message key='form.bcnewborn.suction'/>: <input name="SuctionOropharyngeal"
                                                type="checkbox" ${page.checked('SuctionOropharyngeal')}
                                                @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.oropharyngeal'/>
                                <input name="SuctionTrachea"
                                       type="checkbox" ${page.checked('SuctionTrachea')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.trachea'/>
                                <input name="SuctionMecBelowCords"
                                       type="checkbox" ${page.checked('SuctionMecBelowCords')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.mecBelowCords'/>
                                <input name="SuctionStomachAspirated"
                                       type="checkbox"  ${page.checked('SuctionStomachAspirated')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.stomachAspirated'/>
                                <br>
                                <fmt:message key='form.bcnewborn.oxygen'/>: <input name="OxygenNone"
                                               type="checkbox" ${page.checked('OxygenNone')} @oscar.formDB
                                               dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.none'/>
                                <input name="OxygenFreeFlow"
                                       type="checkbox" ${page.checked('OxygenFreeFlow')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.freeFlowStart'/>
                                <input name="OxygenStart" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['OxygenStart'])}" @oscar.formDB/><fmt:message key='form.bcnewborn.minShort'/> <fmt:message key='form.bcnewborn.stop'/>
                                <input name="OxygenStop" type="text" value="${carlos:forHtmlAttribute(page.values['OxygenStop'])}"
                                       @oscar.formDB/><fmt:message key='form.bcnewborn.minShort'/>
                                <br>
                                <input name="OxygenIPPV" type="checkbox" ${page.checked('OxygenIPPV')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.ippvPerMaskStart'/>
                                <input name="OxygenIPPVStart" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['OxygenIPPVStart'])}" @oscar.formDB/><fmt:message key='form.bcnewborn.minShort'/> <fmt:message key='form.bcnewborn.stop'/>
                                <input name="OxygenIPPVStop" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['OxygenIPPVStop'])}" @oscar.formDB/> <fmt:message key='form.bcnewborn.minShort'/>
                                <br>
                                <input name="OxygenSeeExpanded"
                                       type="checkbox" ${page.checked('OxygenSeeExpanded')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.seeExpandedResuscitationForm'/>
                                <br>
                                <fmt:message key='form.bcnewborn.cordGases'/>: <input name="OxygenCordGases"
                                                   type="checkbox"  ${page.checked('OxygenCordGases')}
                                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.doneSeeLabResults'/>
                                <input name="OxygenNotDone"
                                       type="checkbox" ${page.checked('OxygenNotDone')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.notDone'/>
                                <br>
                                <fmt:message key='form.bcnewborn.temperature'/>: <input name="Section3Tempeature" type="text"
                                                    value="${carlos:forHtmlAttribute(page.values['Section3Tempeature'])}"
                                                    @oscar.formDB/> &#8451;
                                <br>
                                <fmt:message key='form.bcnewborn.pulseOximetry'/>: <input name="Section3PulseOximetryYes"
                                                       type="checkbox" ${page.checked('Section3PulseOximetryYes')}
                                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.yes'/>
                                <input name="Section3PulseOximetryNo"
                                       type="checkbox" ${page.checked('Section3PulseOximetryNo')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.no'/>
                                <br>
                                <fmt:message key='form.bcnewborn.heartRate'/>: <input name="Section3HeartRate" type="text"
                                                   value="${carlos:forHtmlAttribute(page.values['Section3HeartRate'])}"
                                                   @oscar.formDB/> <fmt:message key='form.bcnewborn.2008.timeToHr'/> &#8805;100
                                <input name="Section3HeartRateMin" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['Section3HeartRateMin'])}" @oscar.formDB/> <fmt:message key='form.bcnewborn.minShort'/>
                                <input name="Section3HeartRateSec" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['Section3HeartRateSec'])}" @oscar.formDB/> <fmt:message key='form.bcnewborn.secShort'/>
                                <br>
                                <fmt:message key='form.bcnewborn.respirations'/>: <input name="Section3Respirations" type="text"
                                                     value="${carlos:forHtmlAttribute(page.values['Section3Respirations'])}"
                                                     @oscar.formDB/> <fmt:message key='form.bcnewborn.timeToSpontaneousBreathing'/>
                                <input name="Section3MinTimetoSpontaneousBrathingMin" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['Section3MinTimetoSpontaneousBrathingMin'])}"
                                       @oscar.formDB/> <fmt:message key='form.bcnewborn.minShort'/>
                                <input name="Section3MinTimetoSpontaneousBrathingSec" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['Section3MinTimetoSpontaneousBrathingSec'])}"
                                       @oscar.formDB/> <fmt:message key='form.bcnewborn.secShort'/>
                            </td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.signature'/><br><input name="Section3SigRMRN1" type="text"
                                                    value="${carlos:forHtmlAttribute(page.values['Section3SigRMRN1'])}"
                                                    @oscar.formDB/> <br>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;<fmt:message key='form.bcnewborn.2008.rmRn'/>
                            </td>
                            <td><fmt:message key='form.bcnewborn.signature'/><br><input name="Section3SigRMRN2" type="text"
                                                    value="${carlos:forHtmlAttribute(page.values['Section3SigRMRN2'])}"
                                                    @oscar.formDB/> <br>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;<fmt:message key='form.bcnewborn.2008.rmRn'/>
                            </td>
                            <td><fmt:message key='form.bcnewborn.signature'/><br><input name="Section3SigMD" type="text"
                                                    value="${carlos:forHtmlAttribute(page.values['Section3SigMD'])}"
                                                    @oscar.formDB/> <br>&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;MD
                            </td>
                        </tr>

                    </table>

                </td>
            </tr>


            <tr>
                <td width="40%" align="left" valign="top">
                    <table cellpadding="0" cellspacing="0" border="1" width="100%" style="font-size: 10px;"
                           summary="4. Delivery">
                        <tr>
                            <td colspan="2" style="font-size: 14; "><b>4. <fmt:message key='form.bcnewborn.delivery'/></b></td>
                        </tr>
                        <tr>
                            <td>
                                <fmt:message key='form.bcnewborn.birthdate'/> <input size="10" maxlength="10" name="Section4Birthdate"
                                                 id="Section4Birthdate" type="text"
                                                 value="${carlos:forHtmlAttribute(page.values['Section4Birthdate'])}"
                                                 @oscar.formDB/><img src="${pageContext.request.contextPath}/images/cal.gif" id="Section4Birthdate_cal" data-calendar-field="Section4Birthdate" alt="">
                            </td>
                            <td><input size="8" maxlength="8" name="Section4time" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['Section4time'])}" @oscar.formDB/><fmt:message key='form.bcnewborn.time'/>
                            </td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.deliveryType'/>
                                <select name="Section4DeliveryType">
                                    <option value="" ${empty page.values['Section4DeliveryType'] ? 'selected' : ''}></option>
                                    <option value="SVD" ${page.values['Section4DeliveryType'] eq 'SVD' ? 'selected' : ''}>
                                        SVD
                                    </option>
                                    <option value="C-section" ${page.values['Section4DeliveryType'] eq 'C-section' ? 'selected' : ''}>
                                        C-section
                                    </option>
                                    <option value="Vacuum" ${page.values['Section4DeliveryType'] eq 'Vacuum' ? 'selected' : ''}>
                                        Vacuum
                                    </option>
                                    <option value="Forceps" ${page.values['Section4DeliveryType'] eq 'Forceps' ? 'selected' : ''}>
                                        Forceps
                                    </option>
                                    <option value="Vacuum and Forceps" ${page.values['Section4DeliveryType'] eq 'Vacuum and Forceps' ? 'selected' : ''}>
                                        Vacuum and Forceps
                                    </option>
                                    <option value="Forceps Trial and C-section" ${page.values['Section4DeliveryType'] eq 'Forceps Trial and C-section' ? 'selected' : ''}>
                                        Forceps Trial and C-section
                                    </option>
                                </select>
                            </td>
                            <td><fmt:message key='form.bcnewborn.newbornHospitalNo'/> <input name="Section4NewBornHospital" type="text"
                                                          value="${carlos:forHtmlAttribute(page.values['Section4NewBornHospital'])}"
                                                          @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td colspan="2">
                                <fmt:message key='form.bcnewborn.identifiedAtBirthBy'/><br>
                                <fmt:message key='form.bcnewborn.signature'/>: <input name="Section4Sig1" type="text"
                                                 value="${carlos:forHtmlAttribute(page.values['Section4Sig1'])}" @oscar.formDB/>RN/RM<br>
                                <fmt:message key='form.bcnewborn.identifiedAtTransferBy'/> (<fmt:message key='form.bcnewborn.ifApplicable'/>) <br>
                                <fmt:message key='form.bcnewborn.signature'/>: <input name="Section4Sig2" type="text"
                                                 value="${carlos:forHtmlAttribute(page.values['Section4Sig2'])}" @oscar.formDB/>RN/RM<br>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="1"><fmt:message key='form.bcnewborn.voided'/><br><input name="Section4VoidedYes"
                                                             type="checkbox" ${page.checked('Section4VoidedYes')}
                                                             @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.yes'/>
                                <input name="Section4VoidedNo"
                                       type="checkbox" ${page.checked('Section4VoidedNo')} @oscar.formDB
                                       dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.no'/>
                            </td>
                            <td colspan="1"><fmt:message key='form.bcnewborn.passedMeconium'/><br>
                                <input name="Section4MeconiumYes"
                                       type="checkbox" ${page.checked('Section4MeconiumYes')} @oscar.formDB
                                       dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.yes'/>
                                <input name="Section4MeconiumNo"
                                       type="checkbox" ${page.checked('Section4MeconiumNo')} @oscar.formDB
                                       dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.no'/>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2">
                                <fmt:message key='form.bcnewborn.breastfeedingPlanned'/> <input name="Section4BreastfeedingYes"
                                                             type="checkbox" ${page.checked('Section4BreastfeedingYes')}
                                                             @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.yes'/>
                                <input name="Section4BreastfeedingNo"
                                       type="checkbox" ${page.checked('Section4BreastfeedingNo')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.no'/>
                            </td>
                        </tr>
                    </table>


                </td>


                <td rowspan="3" align="left" valign="top">

                    <table cellpadding="0" cellspacing="0" border="1" align="left" valign="top" width="80%"
                           style="font-size: 10; " summary="Physical Examination at Birth">

                        <tr>
                            <td colspan="5" style="font-size: 14; "><b><fmt:message key='form.bcnewborn.physicalExaminationAtBirth'/></b> <fmt:message key='form.bcnewborn.stillbirthsSuffix'/>
                            </td>
                        </tr>
                        <tr>
                            <td width="10" colspan="2"><fmt:message key='form.bcnewborn.gestationalAgeFromAntenatalHistory'/><br>
                                <input type="text" size="10" maxlength="10"
                                       name="Section8GestationalAgeAntenatalHistory"
                                       value="${carlos:forHtmlAttribute(page.values['Section8GestationalAgeAntenatalHistory'])}"
                                       @oscar.formDB/>wks
                            </td>
                            <td width="10" colspan="2"><fmt:message key='form.bcnewborn.gestationalAgeFromExam'/> (<fmt:message key='form.bcnewborn.seeReversePart2'/>) <input
                                    type="text" size="10" maxlength="10" name="Section8GestationalAgeByExam"
                                    value="${carlos:forHtmlAttribute(page.values['Section8GestationalAgeByExam'])}" @oscar.formDB/>wks
                            </td>
                            <td width="10"><input type="checkbox"
                                                  name="Section8Male" ${page.checked('Section8Male')}
                                                  @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.male'/>
                                <input type="checkbox"
                                       name="Section8Female" ${page.checked('Section8Female')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.female'/><br>
                                <input type="checkbox"
                                       name="Section8Undifferentiated" ${page.checked('Section8Undifferentiated')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.undifferentiated'/>
                            </td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.generalAppearance'/></td>
                            <td width="10"><fmt:message key='form.bcnewborn.normal'/><br><input type="checkbox"
                                                            name="Section8GeneralApperanceNormal" ${page.checked('Section8GeneralApperanceNormal')}
                                                            @oscar.formDB dbType="tinyint(1)"/></td>
                            <td width="10"><fmt:message key='form.bcnewborn.abnormal'/><br><input type="checkbox"
                                                              name="Section8GeneralApperanceAbnormal" ${page.checked('Section8GeneralApperanceAbnormal')}
                                                              @oscar.formDB dbType="tinyint(1)"/></td>
                            <td width="10" colspan="2"><fmt:message key='form.bcnewborn.comments'/><br><input type="text"
                                                                          name="Section8GeneralApperanceComments"
                                                                          value="${carlos:forHtmlAttribute(page.values['Section8GeneralApperanceComments'])}"
                                                                          @oscar.formDB/></td>
                        </tr>

                        <tr>
                            <td width="10"><fmt:message key='form.bcnewborn.skin'/></td>
                            <td width="10"><input type="checkbox"
                                                  name="Section8SkinNormal" ${page.checked('Section8SkinNormal')}
                                                  @oscar.formDB dbType="tinyint(1)"/></td>
                            <td width="10"><input type="checkbox"
                                                  name="Section8SkinPallor" ${page.checked('Section8SkinPallor')}
                                                  @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.pallor'/><br>
                                <input type="checkbox"
                                       name="Section8SkinBruising" ${page.checked('Section8SkinBruising')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.bruising'/><br>
                                <input type="checkbox"
                                       name="Section8SkinPetechiae" ${page.checked('Section8SkinPetechiae')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.petechiae'/>
                            </td>
                            <td><input type="checkbox"
                                       name="Section8SkinMecStaining" ${page.checked('Section8SkinMecStaining')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.mecStain'/><br>
                                <input type="checkbox"
                                       name="Section8SkinPeeling" ${page.checked('Section8SkinPeeling')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.peeling'/><br>
                                <input type="checkbox"
                                       name="Section8SkinJaundice" ${page.checked('Section8SkinJaundice')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.jaundice'/>
                            </td>
                            <td><input type="text" name="Section8SkinText"
                                       value="${carlos:forHtmlAttribute(page.values['Section8SkinText'])}" @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td width="10"><fmt:message key='form.bcnewborn.head'/></td>
                            <td><input type="checkbox"
                                       name="Section8HeadNormal" ${page.checked('Section8HeadNormal')}
                                       @oscar.formDB dbType="tinyint(1)"/></td>
                            <td><input type="checkbox"
                                       name="Section8HeadAbnormal" ${page.checked('Section8HeadAbnormal')}
                                       @oscar.formDB dbType="tinyint(1)"/></td>
                            <td colspan="2"><input type="text" name="Section8HeadText"
                                                   value="${carlos:forHtmlAttribute(page.values['Section8HeadText'])}"
                                                   @oscar.formDB/></td>
                        </tr>

                        <tr>
                            <td width="10"><fmt:message key='form.bcnewborn.eent'/></td>
                            <td><input type="checkbox"
                                       name="Section8EENTNormal" ${page.checked('Section8EENTNormal')}
                                       @oscar.formDB dbType="tinyint(1)"/></td>
                            <td><input type="checkbox"
                                       name="Section8EENTCleftLipPalate" ${page.checked('Section8EENTCleftLipPalate')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.cleftLipPalate'/><br>
                                <input type="checkbox"
                                       name="Section8EENTMicrognathia" ${page.checked('Section8EENTMicrognathia')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.micrognathia'/>
                            </td>
                            <td><input type="checkbox"
                                       name="Section8EENTSuspectedChoanalAtresia" ${page.checked('Section8EENTSuspectedChoanalAtresia')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.suspectedChoanalAtresia'/>
                            </td>
                            <td><input type="text" name="Section8EENTText"
                                       value="${carlos:forHtmlAttribute(page.values['Section8EENTText'])}" @oscar.formDB/></td>
                        </tr>


                        <tr>
                            <td width="10"><fmt:message key='form.bcnewborn.respiratory'/></td>
                            <td><input type="checkbox"
                                       name="Section8RespiratoryNormal" ${page.checked('Section8RespiratoryNormal')}
                                       @oscar.formDB dbType="tinyint(1)"/></td>
                            <td><input type="checkbox"
                                       name="Section8RespiratoryGrunting" ${page.checked('Section8RespiratoryGrunting')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.grunting'/><br>
                                <input type="checkbox"
                                       name="Section8RespiratoryNasalFlaring" ${page.checked('Section8RespiratoryNasalFlaring')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.nasalFlaring'/><br>
                                <input type="checkbox"
                                       name="Section8RespiratoryRetracting" ${page.checked('Section8RespiratoryRetracting')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.retracting'/>
                            </td>
                            <td><input type="checkbox"
                                       name="Section8RespiratoryShallowBreathing" ${page.checked('Section8RespiratoryShallowBreathing')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.shallowBreathing'/><br>
                                <input type="checkbox"
                                       name="Section8RespiratoryTachypnea" ${page.checked('Section8RespiratoryTachypnea')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.tachypnea'/>
                            </td>
                            <td><input type="text" name="Section8RespiratoryText"
                                       value="${carlos:forHtmlAttribute(page.values['Section8RespiratoryText'])}" @oscar.formDB/>
                            </td>
                        </tr>

                        <tr>
                            <td width="10"><fmt:message key='form.bcnewborn.cvs'/></td>
                            <td><input type="checkbox"
                                       name="Section8CVSNormal" ${page.checked('Section8CVSNormal')}
                                       @oscar.formDB dbType="tinyint(1)"/></td>
                            <td><input type="checkbox"
                                       name="Section8CVSMurmur" ${page.checked('Section8CVSMurmur')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.murmur'/><br>
                                <input type="checkbox"
                                       name="Section8CVSCentralCyanosis" ${page.checked('Section8CVSCentralCyanosis')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.centralCyanosis'/>
                            </td>
                            <td><input type="checkbox"
                                       name="Section8CVSAbnDelayedFemoralPulses" ${page.checked('Section8CVSAbnDelayedFemoralPulses')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.abnDelayedFemoralPulses'/><br>
                                <input type="checkbox"
                                       name="Section8CVSAbnormalRateRhythm" ${page.checked('Section8CVSAbnormalRateRhythm')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.abnormalRateRhythm'/>
                            </td>
                            <td><input type="text" name="Section8CVSText"
                                       value="${carlos:forHtmlAttribute(page.values['Section8CVSText'])}" @oscar.formDB/></td>
                        </tr>

                        <tr>
                            <td width="10"><fmt:message key='form.bcnewborn.abdomen'/></td>
                            <td><input type="checkbox"
                                       name="Section8AbdomenNormal" ${page.checked('Section8AbdomenNormal')}
                                       @oscar.formDB dbType="tinyint(1)"/></td>
                            <td><input type="checkbox"
                                       name="Section8AbdomenScaphoid" ${page.checked('Section8AbdomenScaphoid')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.scaphoid'/><br>
                                <input type="checkbox"
                                       name="Section8AbdomenDistended" ${page.checked('Section8AbdomenDistended')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.distention'/><br>
                                <input type="checkbox"
                                       name="Section8AbdomenHepatomegaly" ${page.checked('Section8AbdomenHepatomegaly')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.hepatomegaly'/>
                            </td>
                            <td><input type="checkbox"
                                       name="Section8AbdomenSpienomegaly" ${page.checked('Section8AbdomenSpienomegaly')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.splenomegaly'/><br>
                                <input type="checkbox"
                                       name="Section8AbdomenAbnormalMass" ${page.checked('Section8AbdomenAbnormalMass')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.abnormalMass'/>
                            </td>
                            <td><input type="text" name="Section8AbdomenText"
                                       value="${carlos:forHtmlAttribute(page.values['Section8AbdomenText'])}" @oscar.formDB/></td>
                        </tr>

                        <tr>
                            <td width="10"><fmt:message key='form.bcnewborn.umbilicalCord'/></td>
                            <td><input type="checkbox"
                                       name="Section8UmbilicalCordNormal" ${page.checked('Section8UmbilicalCordNormal')}
                                       @oscar.formDB dbType="tinyint(1)"/></td>
                            <td><input type="checkbox"
                                       name="Section8UmbilicalCordMecStained" ${page.checked('Section8UmbilicalCordMecStained')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.mecStain'/><br>
                                <input type="checkbox"
                                       name="Section8UmbilicalCord2Vessels" ${page.checked('Section8UmbilicalCord2Vessels')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.twoVessels'/>
                            </td>
                            <td><input type="checkbox"
                                       name="Section8UmbilicalCordThin" ${page.checked('Section8UmbilicalCordThin')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.thin'/>
                            </td>
                            <td><input type="text" name="Section8UmbilicalCordText"
                                       value="${carlos:forHtmlAttribute(page.values['Section8UmbilicalCordText'])}" @oscar.formDB/>
                            </td>
                        </tr>

                        <tr>
                            <td width="10"><fmt:message key='form.bcnewborn.genitorectal'/></td>
                            <td><input type="checkbox"
                                       name="Section8GenitorectalNormal" ${page.checked('Section8GenitorectalNormal')}
                                       @oscar.formDB dbType="tinyint(1)"/></td>
                            <td><input type="checkbox"
                                       name="Section8GenitorectalHypospadias" ${page.checked('Section8GenitorectalHypospadias')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.hypospadias'/><br>
                                <input type="checkbox"
                                       name="Section8GenitorectalImperforateAnus" ${page.checked('Section8GenitorectalImperforateAnus')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.imperforateAnus'/>
                            </td>
                            <td><input type="checkbox"
                                       name="Section8GenitorectalUndescendedTestes" ${page.checked('Section8GenitorectalUndescendedTestes')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.undescendedTestes'/>
                            </td>
                            <td><input type="text" name="Section8GenitorectalText"
                                       value="${carlos:forHtmlAttribute(page.values['Section8GenitorectalText'])}" @oscar.formDB/>
                            </td>
                        </tr>

                        <tr>
                            <td width="10"><fmt:message key='form.bcnewborn.musculoskeletal'/></td>
                            <td><input type="checkbox"
                                       name="Section8MusculoSkeletalNormal" ${page.checked('Section8MusculoSkeletalNormal')}
                                       @oscar.formDB dbType="tinyint(1)"/></td>
                            <td><input type="checkbox"
                                       name="Section8MusculoSkeletalSpine" ${page.checked('Section8MusculoSkeletalSpine')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.spine'/><br>
                                <input type="checkbox"
                                       name="Section8MusculoSkeletalHipAbnormality" ${page.checked('Section8MusculoSkeletalHipAbnormality')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.hipAbnormality'/><br>
                            <td><input type="checkbox"
                                       name="Section8MusculoSkeletalExtremityAbnormality" ${page.checked('Section8MusculoSkeletalExtremityAbnormality')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.extremityAbnormality'/>
                            </td>
                            <td><input type="text" name="Section8MusculoSkeletaltext"
                                       value="${carlos:forHtmlAttribute(page.values['Section8MusculoSkeletaltext'])}"
                                       @oscar.formDB/></td>
                        </tr>


                        <tr>
                            <td width="10"><fmt:message key='form.bcnewborn.neurological'/></td>
                            <td><input type="checkbox"
                                       name="Section8NeurologicalNormal" ${page.checked('Section8NeurologicalNormal')}
                                       @oscar.formDB dbType="tinyint(1)"/></td>
                            <td><input type="checkbox"
                                       name="Section8NeurologicalHypotonia" ${page.checked('Section8NeurologicalHypotonia')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.hypotonia'/><br>
                                <input type="checkbox"
                                       name="Section8NeurologicalCry" ${page.checked('Section8NeurologicalCry')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.cry'/>
                            </td>
                            <td><input type="checkbox"
                                       name="Section8NeurologicalJittery" ${page.checked('Section8NeurologicalJittery')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.jittery'/><br>
                                <input type="checkbox"
                                       name="Section8NeurologicalReflexes" ${page.checked('Section8NeurologicalReflexes')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.reflexes'/><br></td>
                            <td><input type="text" name="Section8NeurologicalText"
                                       value="${carlos:forHtmlAttribute(page.values['Section8NeurologicalText'])}" @oscar.formDB/>
                            </td>
                        </tr>

                        <tr>
                            <td width="10"><fmt:message key='form.bcnewborn.examOther'/></td>
                            <td colspan="4"><input type="text" name="Section12Other"
                                                   value="${carlos:forHtmlAttribute(page.values['Section12Other'])}"
                                                   @oscar.formDB/></td>
                        </tr>


                    </table>


                </td>


            </tr>

            <tr>

                <td align="left" valign="top">

                    <table cellpadding="0" cellspacing="0" border="1" style="font-size: 10px;"
                           summary="5. Routine Procedures">


                        <tr>
                            <td colspan="1" style="font-size: 14; "><b>5. <fmt:message key='form.bcnewborn.routineProcedures'/></b></td>
                        </tr>
                        <tbody>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.cordBlood'/> <input name="Section5CordbloodYes"
                                                  type="checkbox" ${page.checked('Section5CordbloodYes')}
                                                  @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.rh'/>
                                <input name="Section5CordbloodNo"
                                       type="checkbox" ${page.checked('Section5CordbloodNo')} @oscar.formDB
                                       dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.other'/>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <fmt:message key='form.bcnewborn.eyeProphylaxis'/><br>
                                <input name="Section5EyeProphylaxisErthromycin"
                                       type="checkbox" ${page.checked('Section5EyeProphylaxisErthromycin')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.erythromycin'/>
                                <input name="Section5EyeProphylaxisOther"
                                       type="checkbox" ${page.checked('Section5EyeProphylaxisOther')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                                <fmt:message key='form.bcnewborn.other'/>: <input name="Section5EyeProphylaxisOtherText" type="text"
                                              value="${carlos:forHtmlAttribute(page.values['Section5EyeProphylaxisOtherText'])}"
                                              @oscar.formDB/><br>
                                <input name="Section5EyeProphylaxisInformedRefusal"
                                       type="checkbox" ${page.checked('Section5EyeProphylaxisInformedRefusal')}
                                       @oscar.formDB dbType="tinyint(1)"/><fmt:message key='form.bcnewborn.informedRefusal'/>
                                <fmt:message key='form.bcnewborn.time'/>: <input name="Section5EyeProphylaxisTime" type="text"
                                             value="${carlos:forHtmlAttribute(page.values['Section5EyeProphylaxisTime'])}"
                                             @oscar.formDB/>
                                <br>
                                <input name="Section5sig1" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['Section5sig1'])}" @oscar.formDB/> RN/RM
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <fmt:message key='form.bcnewborn.vitaminK'/><br>
                                <input name="Section5VitaminKPO"
                                       type="checkbox" ${page.checked('Section5VitaminKPO')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.po'/>
                                <input name="Section5VitaminKIM"
                                       type="checkbox" ${page.checked('Section5VitaminKIM')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.imDosage'/>
                                <input name="Section5VitaminKDosage" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['Section5VitaminKDosage'])}" @oscar.formDB/>
                                <fmt:message key='form.bcnewborn.site'/>
                                <input name="Section5VitaminKSite" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['Section5VitaminKSite'])}" @oscar.formDB/><br>
                                <input name="Section5VitaminKInformedRefusal"
                                       type="checkbox" ${page.checked('Section5VitaminKInformedRefusal')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.informedRefusal'/>
                                <fmt:message key='form.bcnewborn.time'/> <input name="Section5VitaminKTime" type="text"
                                            value="${carlos:forHtmlAttribute(page.values['Section5VitaminKTime'])}" @oscar.formDB/><br>

                                <input name="Section5VitaminKSig2" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['Section5VitaminKSig2'])}" @oscar.formDB/>
                                RN/RM
                            </td>
                        </tr>
                    </table>

                </td>


            <tr>

                <td align="left" valign="top">


                    <table cellpadding="0" cellspacing="0" border="1" width="100%" style="font-size: 10px;"
                           summary="6. Evalution of Development">
                        <tr>
                            <td colspan="3" style="font-size: 14; ">6. <b><fmt:message key='form.bcnewborn.evaluationOfDevelopment'/></b><br>
                                <div style="font-size: 10px;">(<fmt:message key='form.bcnewborn.growthChartAndCurveOnReverse'/>)</div>
                            </td>
                        </tr>
                        <tr>

                            <td><fmt:message key='form.bcnewborn.birthweight'/></td>
                            <td><input name="Section6BirthweightG" type="text" size="6" maxlength="6"
                                       value="${carlos:forHtmlAttribute(page.values['Section6BirthweightG'])}" @oscar.formDB/>g
                            </td>
                            <td><input name="Section6BirthweightPercent" type="text" size="6" maxlength="6"
                                       value="${carlos:forHtmlAttribute(page.values['Section6BirthweightPercent'])}"
                                       @oscar.formDB/>%
                            </td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.length'/></td>
                            <td><input name="Section6LengthCM" size="6" maxlength="6" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['Section6LengthCM'])}" @oscar.formDB/>cm
                            </td>
                            <td><input name="Section6LengthPercent" size="6" maxlength="6" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['Section6LengthPercent'])}" @oscar.formDB/>%
                            </td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.headCircumference'/></td>
                            <td><input name="Section6HeadCircumferenceCM" size="6" maxlength="6" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['Section6HeadCircumferenceCM'])}"
                                       @oscar.formDB/>cm
                            </td>
                            <td><input name="Section6HeadCircumferencePercent" size="6" maxlength="6" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['Section6HeadCircumferencePercent'])}"
                                       @oscar.formDB/>%
                            </td>
                        </tr>
                        <tr>
                            <td colspan="3"><input name="Section6Preterm"
                                                   type="checkbox" ${page.checked('Section6Preterm')}
                                                   @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.preterm'/>
                                <input name="Section6Term" type="checkbox" ${page.checked('Section6Term')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.term'/>
                                <input name="Section6Postterm"
                                       type="checkbox" ${page.checked('Section6Postterm')} @oscar.formDB
                                       dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.postterm'/><br>
                                <input name="Section6SGA" type="checkbox" ${page.checked('Section6SGA')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.sga'/>
                                <input name="Section6AGA" type="checkbox" ${page.checked('Section6AGA')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.aga'/>
                                <input name="Section6LGA" type="checkbox" ${page.checked('Section6LGA')}
                                       @oscar.formDB dbType="tinyint(1)"/> <fmt:message key='form.bcnewborn.lga'/>
                            </td>
                        </tr>
                    </table>
                </td>

            </tr>


            <tr>

                <td align="left" valign="top">
                    <table cellpadding="0" cellspacing="0" border="1" align="left" valign="top" width="100%"
                           style="font-size: 12px;" summary="Stillbirth">
                        <tr>
                            <td colspan="3" style="font-size: 14; "> 7. <b><fmt:message key='form.bcnewborn.stillbirth'/></b></td>
                        </tr>
                        <tr>
                            <td colspan="2" align="right"><fmt:message key='form.bcnewborn.yes'/>&nbsp;&nbsp;&nbsp;</td>
                            <td align="center"><fmt:message key='form.bcnewborn.no'/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.macerated'/></td>
                            <td align="center"><input name="Section7MaceratedYes"
                                                      type="checkbox" ${page.checked('Section7MaceratedYes')}
                                                      @oscar.formDB dbType="tinyint(1)"/></td>
                            <td align="center"><input name="Section7MaceratedNo"
                                                      type="checkbox" ${page.checked('Section7MaceratedNo')}
                                                      @oscar.formDB dbType="tinyint(1)"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.iugr'/></td>
                            <td align="center"><input name="Section7IUGRYes"
                                                      type="checkbox" ${page.checked('Section7IUGRYes')}
                                                      @oscar.formDB dbType="tinyint(1)"/></td>
                            <td align="center"><input name="Section7IUGRNo"
                                                      type="checkbox" ${page.checked('Section7IUGRNo')}
                                                      @oscar.formDB dbType="tinyint(1)"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.retroplacentalClot'/></td>
                            <td align="center"><input name="Section7RetroplacentalClotYes"
                                                      type="checkbox" ${page.checked('Section7RetroplacentalClotYes')}
                                                      @oscar.formDB dbType="tinyint(1)"/></td>
                            <td align="center"><input name="Section7RetroplacentalClotNo"
                                                      type="checkbox" ${page.checked('Section7RetroplacentalClotNo')}
                                                      @oscar.formDB dbType="tinyint(1)"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.evidenceOfAnemia'/></td>
                            <td align="center"><input name="Section7EvidenceofAnemiaYes"
                                                      type="checkbox" ${page.checked('Section7EvidenceofAnemiaYes')}
                                                      @oscar.formDB dbType="tinyint(1)"/></td>
                            <td align="center"><input name="Section7EvidenceofAnemiaNo"
                                                      type="checkbox" ${page.checked('Section7EvidenceofAnemiaNo')}
                                                      @oscar.formDB dbType="tinyint(1)"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.autopsyConsented'/></td>
                            <td align="center"><input name="Section7AutopsyConsentedYes"
                                                      type="checkbox" ${page.checked('Section7AutopsyConsentedYes')}
                                                      @oscar.formDB dbType="tinyint(1)"/></td>
                            <td align="center"><input name="Section7AutopsyConsentedNo"
                                                      type="checkbox" ${page.checked('Section7AutopsyConsentedNo')}
                                                      @oscar.formDB dbType="tinyint(1)"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key='form.bcnewborn.obviousAnomalyDescribeBelow'/>:</td>
                            <td align="center"><input name="Section7ObviousAnomalyYes"
                                                      type="checkbox" ${page.checked('Section7ObviousAnomalyYes')}
                                                      @oscar.formDB dbType="tinyint(1)"/></td>
                            <td align="center"><input name="Section7ObviousAnomalyNo"
                                                      type="checkbox" ${page.checked('Section7ObviousAnomalyNo')}
                                                      @oscar.formDB dbType="tinyint(1)"/></td>
                        </tr>
                        <tr>
                            <td colspan="3"><input name="Section7ObviousAnomalyText" type="text"
                                                   value="${carlos:forHtmlAttribute(page.values['Section7ObviousAnomalyText'])}"
                                                   @oscar.formDB/> <fmt:message key='form.bcnewborn.umbilicalCordLength'/>
                                <input size="3" name="Section7umbilicalCM" type="text"
                                       value="${carlos:forHtmlAttribute(page.values['Section7umbilicalCM'])}" @oscar.formDB/><fmt:message key='form.bcnewborn.cm'/>
                            </td>
                        </tr>
                        </tbody></table>

                </td>

                <td align="left" valign="top">

                    <table cellpadding="0" cellspacing="0" border="0" width="80%">
                        <tr>
                            <td><fmt:message key='form.bcnewborn.date'/></td>
                            <td>TIME</td>
                            <td><fmt:message key='form.bcnewborn.signature'/></td>
                        </tr>
                        <tr>
                            <td><input type="text" name="Section8DATE" id="Section8Date"
                                       value="${carlos:forHtmlAttribute(page.values['Section8DATE'])}" @oscar.formDB/><img src="${pageContext.request.contextPath}/images/cal.gif" id="Section8Date_cal" alt="" data-calendar-field="Section8Date"></td>
                            <td><input type="text" name="Section8TIME"
                                       value="${carlos:forHtmlAttribute(page.values['Section8TIME'])}" @oscar.formDB/></td>
                            <td><input type="text" name="Section8SIGNATURE"
                                       value="${carlos:forHtmlAttribute(page.values['Section8SIGNATURE'])}" @oscar.formDB/></td>
                        </tr>
                    </table>

                </td>

            </tr>

        </table>


    </form>
    
    </body>
</html>
