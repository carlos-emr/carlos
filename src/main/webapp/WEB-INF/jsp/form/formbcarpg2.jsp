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
        <title><fmt:message key="form.bcar.titlePage2"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/${page.viewOnly ? 'bcArStyleView.css' : 'bcArStyle.css'}"/>
        <carlos:stylesheet href="/share/calendar/calendar.css"/>
        <style>
            .demo {
                color: #000033;
                background-color: #cccccc;
                position: absolute;
                top: 150px;
                left: 270px;
                width: 80px;
                height: 120px;
                z-index: 99;
                visibility: hidden;
            }

            .demo1 {
                color: #000033;
                background-color: silver;
                position: absolute;
                top: 40px;
                left: 370px;
                width: 190px;
                height: 80px;
                z-index: 99;
                visibility: hidden;
            }

            .demo2 {
                color: #000033;
                background-color: silver;
                position: absolute;
                top: 40px;
                left: 370px;
                width: 190px;
                height: 80px;
                z-index: 99;
                visibility: hidden;
            }

            .demo3 {
                color: #000033;
                background-color: silver;
                position: absolute;
                top: 220px;
                left: 300px;
                width: 80px;
                height: 30px;
                z-index: 99;
                visibility: hidden;
            }

            .demo4 {
                color: #000033;
                background-color: silver;
                position: absolute;
                top: 50px;
                left: 280px;
                width: 80px;
                height: 30px;
                z-index: 99;
                visibility: hidden;
            }
        </style>
        <fmt:message key="global.javascript.calendar" var="calendarTexts"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/formTicks.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcarClassic.js" defer="defer"/>
    </head>
    <body topmargin="0" leftmargin="0" rightmargin="0">

    <div ID="Langdiv" class="demo">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a href="#" data-on-click="bcar.show-box" data-box="Langdiv" data-state="0">X</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="ceph" data-box="Langdiv">ceph</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="breech" data-box="Langdiv">breech</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="transv" data-box="Langdiv">transv</a></td>
            </tr>
        </table>
    </div>
    <div ID="GBSdiv" class="demo3">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a href="#" data-on-click="bcar.show-box" data-box="GBSdiv" data-state="0">X</a></td>
            </tr>
            <tr>
                <th><a href="#" data-on-click="bcar.insert-box" data-value="pos" data-box="GBSdiv">pos</a></th>
            </tr>
            <tr>
                <th><a href="#" data-on-click="bcar.insert-box" data-value="neg" data-box="GBSdiv">neg</a></th>
            </tr>
        </table>
    </div>
    <div ID="BirthPlacediv" class="demo4">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a href="#" data-on-click="bcar.show-box" data-box="BirthPlacediv" data-state="0">X</a></td>
            </tr>
            <tr>
                <th><a href="#" data-on-click="bcar.insert-box" data-value="hospital" data-box="BirthPlacediv">hospital</a></th>
            </tr>
            <tr>
                <th><a href="#" data-on-click="bcar.insert-box" data-value="home" data-box="BirthPlacediv">home</a></th>
            </tr>
        </table>
    </div>
    <div ID="UrineDiv" class="demo">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a href="#" data-on-click="bcar.show-box" data-box="UrineDiv" data-state="0">X</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="-" data-box="UrineDiv">-</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="+" data-box="UrineDiv">+</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="++" data-box="UrineDiv">++</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="+++" data-box="UrineDiv">+++</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="++++" data-box="UrineDiv">++++</a></td>
            </tr>
        </table>
    </div>
    <div ID="Instrdiv" class="demo1">
        <center>
            <table bgcolor='#007FFF' width='99%'>
                <tr>
                    <th align='right'><a href="#" data-on-click="bcar.show-box" data-box="Instrdiv" data-state="0"><font
                            color="red">X</font></a></th>
                </tr>
                <tr>
                    <th><a href="#" data-on-click="bcar.show-box" data-box="Instrdiv" data-state="0"><font color="#66FF66">Double click shaded
                        fields for drop down or calculation.</font><br>&nbsp;</a></th>
                </tr>
            </table>
        </center>
    </div>
    <div ID="BMIdiv" class="demo2">
        <table bgcolor='#007FFF' width='99%'>
            <tr>
                <th align='right'><a href="#" data-on-click="bcar.show-box" data-box="BMIdiv" data-state="0"><font color="red">X</font></a>
                </th>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.show-box" data-box="BMIdiv" data-state="0">
                    <font color="#66FF66">The height and weight MUST be in metric for the BMI to calculate when you
                        double click in the shaded cell. <br>
                        If putting in weight or height in Standard measurement, double click each cell to convert to
                        metric. Then, double click in the BMI cell to calculate. Do not put any text in the height or
                        weight cells (kg.) or it will not calculate the BMI.</font><br>&nbsp;</a>
                </td>
            </tr>
        </table>
    </div>

    <fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
    <fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
    <fmt:message key="global.msgNotSave" var="msgNotSave"/>
    <fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDatePrefix"/>
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
          data-start="bcar-classic"
          data-page="pg2"
          data-edd-start="${carlos:forHtmlAttribute(page.eddStartDate)}"
          data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
          data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
          data-msg-not-save="${carlos:forHtmlAttribute(msgNotSave)}"
          data-msg-invalid-date-prefix="${carlos:forHtmlAttribute(msgInvalidDatePrefix)}">

        <input type="hidden" name="commonField" value="ar2_"/>
        <input type="hidden" name="c_lastVisited" value="pg2"/>
        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.values['demographic_no'] ne null ? page.values['demographic_no'] : '0')}"/>
        <input type="hidden" name="formCreated" value="${carlos:forHtmlAttribute(page.values['formCreated'])}"/>
        <input type="hidden" name="form_class" value="BCAR"/>
        <input type="hidden" name="form_link" value="formbcarpg2.jsp"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="ID" value="${carlos:forHtmlAttribute(page.values['ID'] ne null ? page.values['ID'] : '0')}"/>
        <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.provNoParam)}"/>
        <input type="hidden" name="provNo" value="${carlos:forHtmlAttribute(page.provNoParam)}"/>
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head hidePrint">
            <tr>
                <td align="left">
                    <c:if test="${!page.viewOnly}">
                    <input type="submit" value="<fmt:message key='global.save'/>" data-on-click="bcar.save"/>
                    <input type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="bcar.save-exit"/>
                    </c:if>
                    <input type="submit" value="<fmt:message key='global.btnExit'/>" data-on-click="bcar.exit"/>
                    <input type="submit" value="<fmt:message key='global.btnPrint'/>" data-on-click="bcar.print"/>
                </td>

                <c:if test="${!page.viewOnly}">
                <td>
                    <a href="#" title="Double click shaded fields for drop down or calculation" data-on-click="bcar.show-box" data-box="Instrdiv" data-state="1"><font color='red'><fmt:message key="form.bcar.instruction"/></font></a>
                </td>

                <!--<td align="right">  <b>View:</b>
            <a href="#" data-on-click="bcar.popup-page" data-popup-url="form/formbcarpg1?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}&amp;view=1"> AR1</a> |
            <a href="#" data-on-click="bcar.popup-page" data-popup-url="form/formbcarpg3?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}&amp;view=1">AR2 <font size=-2>(pg.2)</font></a>
        </td>
        -->
                <td align="right"><b>Edit:</b>
                    <a href="form/formbcarpg1?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">AR1</a> |
                    AR2<font size=-2>(pg.1)</font> |
                    <a href="form/formbcarpg3?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">AR2 <font
                            size=-2>(pg.2)</font></a> |
                    
                </td>
                </c:if>
            </tr>
        </table>

        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="60%">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <th><c:if test="${page.viewOnly}"><font color="yellow">VIEW PAGE: </font></c:if>
                                <fmt:message key="form.bcar.recordTitlePart2"/> <font size="-2">HLTH-1582-2 Rev.02/03</font>
                            </th>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="50%"><b>14.</b> HOSPITAL<br>
                                <input type="text"
                                       name="c_hospital" <c:if test="${page.hospitalDefault ne null}"> class="spe" data-on-dblclick="bcar.def" data-def-value="${carlos:forHtmlAttribute(page.hospitalDefault)}"</c:if>
                                       style="width:100%" size="30" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['c_hospital'])}"/>
                            </td>
                            <td width="50%">INTENDED PLACE OF BIRTH<br>
                                <input type="text" name="ar2_inBirthPlace" class="spe"
                                       data-on-dblclick="bcar.show-pg-box" data-box="BirthPlacediv" data-prefix="ar2_inBirthPlace" data-orig-x="300" data-orig-y="80" data-delta-y="26"
                                       style="width:100%" size="40" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_inBirthPlace'])}" @oscar.formDB/>
                            </td>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="33%" valign="top">


                                <table width="100%" border="1" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <th colspan="2" align="left">15. LABORATORY</th>
                                    </tr>
                                    <tr>
                                        <td>BLOOD GROUP<br>
                                            
                                            <select name="ar2_labBlood"><option value="" ${empty page.values['ar2_labBlood'] ? 'selected' : ''}></option><option value="O" ${page.values['ar2_labBlood'] eq 'O' ? 'selected' : ''}>O</option><option value="A" ${page.values['ar2_labBlood'] eq 'A' ? 'selected' : ''}>A</option><option value="B" ${page.values['ar2_labBlood'] eq 'B' ? 'selected' : ''}>B</option><option value="AB" ${page.values['ar2_labBlood'] eq 'AB' ? 'selected' : ''}>AB</option></select>
                                        </td>
                                        <td>Rh FACTOR<br>
                                            
                                            <select name="ar2_labRh">
                                                <option value="" ${empty page.values['ar2_labRh'] ? 'selected' : ''} ></option>
                                                <option value="+ve" ${page.values['ar2_labRh'] eq '+ve' ? 'selected' : ''} >
                                                    +ve
                                                </option>
                                                <option value="-ve" ${page.values['ar2_labRh'] eq '-ve' ? 'selected' : ''} >
                                                    -ve
                                                </option>
                                            </select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>RUBELLA TITRE<br>
                                            <input type="text" name="ar2_labRubella" style="width:100%" size="10"
                                                   maxlength="12" value="${carlos:forHtmlAttribute(page.values['ar2_labRubella'])}"
                                                   @oscar.formDB/>
                                        </td>
                                        <td>HBsAg.<br>
                                            
                                            <select name="ar2_labHBsAg">
                                                <option value="" ${empty page.values['ar2_labHBsAg'] ? 'selected' : ''} ></option>
                                                <option value="NR" ${page.values['ar2_labHBsAg'] eq 'NR' ? 'selected' : ''} >
                                                    NR
                                                </option>
                                                <option value="R" ${page.values['ar2_labHBsAg'] eq 'R' ? 'selected' : ''} >
                                                    R
                                                </option>
                                            </select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2">HEMOGLOBIN (1st & 3rd TM)
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>1st:<br>
                                            <input type="text" name="ar2_labHem1st" style="width:100%" size="10"
                                                   maxlength="12" value="${carlos:forHtmlAttribute(page.values['ar2_labHem1st'])}"
                                                   @oscar.formDB/>
                                        </td>
                                        <td>3rd:<br>
                                            <input type="text" name="ar2_labHem3rd" style="width:100%" size="10"
                                                   maxlength="12" value="${carlos:forHtmlAttribute(page.values['ar2_labHem3rd'])}"
                                                   @oscar.formDB/>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                            <td width="33%" valign="top">

                                <table width="100%" border="1" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td colspan="2">Rh ANTIBODY TITRE</td>
                                    </tr>
                                    <tr>
                                        <td align="center" width="50%"><span class="small9"><I>D M Y</I></font></td>
                                        <td align="center"><span class="small9"><I>Results</I></font></td>
                                    </tr>
                                    <tr>
                                        <td nowrap>
                                            <input type="text" name="ar2_labRATDate1" id="ar2_labRATDate1" size="8"
                                                   maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['ar2_labRATDate1'])}" @oscar.formDB
                                                   dbType="date"/>
                                            <img src="images/cal.gif" id="ar2_labRATDate1_cal" alt="Calendar">
                                        </td>
                                        <td>
                                            <input type="text" name="ar2_labRATRes1" style="width:100%" size="10"
                                                   maxlength="10" value="${carlos:forHtmlAttribute(page.values['ar2_labRATRes1'])}"
                                                   @oscar.formDB/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td nowrap>
                                            <input type="text" name="ar2_labRATDate2" id="ar2_labRATDate2" size="8"
                                                   maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['ar2_labRATDate2'])}" @oscar.formDB
                                                   dbType="date"/>
                                            <img src="images/cal.gif" id="ar2_labRATDate2_cal" alt="Calendar">
                                        </td>
                                        <td>
                                            <input type="text" name="ar2_labRATRes2" style="width:100%" size="10"
                                                   maxlength="10" value="${carlos:forHtmlAttribute(page.values['ar2_labRATRes2'])}"
                                                   @oscar.formDB/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td nowrap>
                                            <input type="text" name="ar2_labRATDate3" id="ar2_labRATDate3" size="8"
                                                   maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['ar2_labRATDate3'])}" @oscar.formDB
                                                   dbType="date"/>
                                            <img src="images/cal.gif" id="ar2_labRATDate3_cal" alt="Calendar">
                                        </td>
                                        <td>
                                            <input type="text" name="ar2_labRATRes3" style="width:100%" size="10"
                                                   maxlength="10" value="${carlos:forHtmlAttribute(page.values['ar2_labRATRes3'])}"
                                                   @oscar.formDB/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2">Rh Ig GIVEN <span class="small8">dd/mm/yyyy</span>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="text" name="ar2_labRhIgG" id="ar2_labRhIgG" style="width:100%"
                                                   size="10" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['ar2_labRhIgG'])}" @oscar.formDB
                                                   dbType="date"/>
                                            <img src="images/cal.gif" id="ar2_labRhIgG_cal" alt="Calendar">
                                        </td>
                                        <td>
                                            <input type="text" name="ar2_labRhIgG2" id="ar2_labRhIgG2"
                                                   style="width:100%" size="10" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['ar2_labRhIgG2'])}" @oscar.formDB
                                                   dbType="date"/>
                                            <img src="images/cal.gif" id="ar2_labRhIgG2_cal" alt="Calendar">
                                        </td>
                                    </tr>
                                </table>

                            </td>
                            <td valign="top">

                                <table width="100%" border="1" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td><span class="small9">A.F.P./ TRIPLE SCREEN</span><br>
                                            
                                            <select name="ar2_labAfpTS"><option value="" ${empty page.values['ar2_labAfpTS'] ? 'selected' : ''}></option><option value="Neg" ${page.values['ar2_labAfpTS'] eq 'Neg' ? 'selected' : ''}>Neg</option><option value="Pos" ${page.values['ar2_labAfpTS'] eq 'Pos' ? 'selected' : ''}>Pos</option><option value="declined" ${page.values['ar2_labAfpTS'] eq 'declined' ? 'selected' : ''}>declined</option></select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><span class="small9">S.T.S.</span>
                                            
                                            <select name="ar2_labSTS">
                                                <option value="" ${empty page.values['ar2_labSTS'] ? 'selected' : ''} ></option>
                                                <option value="NR" ${page.values['ar2_labSTS'] eq 'NR' ? 'selected' : ''} >
                                                    NR
                                                </option>
                                                <option value="R" ${page.values['ar2_labSTS'] eq 'R' ? 'selected' : ''} >
                                                    R
                                                </option>
                                            </select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><span class="small9">HIV TEST DONE<br>
          <input type="checkbox" name="ar2_labHivTestN" ${page.checked('ar2_labHivTestN')} @oscar.formDB
                 dbType="tinyint(1)"/>
		  No
          <input type="checkbox" name="ar2_labHivTestY" ${page.checked('ar2_labHivTestY')} @oscar.formDB
                 dbType="tinyint(1)"/>
		  Yes</span>
                                            <select name="ar2_labHIV" @oscar.formDB dbType="varchar(10)">
                                                <option value="" ${empty page.values['ar2_labHIV'] ? 'selected' : ''} ></option>
                                                <option value="NR" ${page.values['ar2_labHIV'] eq 'NR' ? 'selected' : ''} >
                                                    NR
                                                </option>
                                                <option value="R" ${page.values['ar2_labHIV'] eq 'R' ? 'selected' : ''} >
                                                    R
                                                </option>
                                            </select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><span class="small9">OTHER TESTS<br>
                                            
          <textarea name="ar2_labOtherTest" style="width:100%" cols="50"
                    rows="3"><carlos:encode value="${page.values['ar2_labOtherTest']}"/></textarea></td>
                            </td>
                        </tr>
                    </table>

                </td>
            </tr>
        </table>


        </td>
        <td valign="top">

            <table width="100%" border="0" cellspacing="0" cellpadding="0">
                <tr>
                    <td colspan="2">DATE<br>
                        <input type="text" name="pg2_formDate" style="width:100%" size="10" maxlength="10"
                               value="${carlos:forHtmlAttribute(page.values['pg2_formDate'])}" @oscar.formDB dbType="date"/>
                    </td>
                </tr>
                <tr>
                    <td width="55%">SURNAME<br>
                        <input type="text" name="c_surname" style="width:100%" size="30" maxlength="30"
                               value="${carlos:forHtmlAttribute(page.values['c_surname'])}"/>
                    </td>
                    <td>GIVEN NAME<br>
                        <input type="text" name="c_givenName" style="width:100%" size="30" maxlength="30"
                               value="${carlos:forHtmlAttribute(page.values['c_givenName'])}"/>
                    </td>
                </tr>
                <tr>
                    <td>ADDRESS<br>
                        <input type="text" name="c_address" style="width:100%" size="50" maxlength="60"
                               value="${carlos:forHtmlAttribute(page.values['c_address'])}"/>
                        <input type="text" name="c_city" style="width:100%" size="50" maxlength="60"
                               value="${carlos:forHtmlAttribute(page.values['c_city'])}"/>
                        <input type="text" name="c_province" size="18" maxlength="50"
                               value="${carlos:forHtmlAttribute(page.values['c_province'])}"/>
                        <input type="text" name="c_postal" size="7" maxlength="8"
                               value="${carlos:forHtmlAttribute(page.values['c_postal'])}"/>
                    </td>
                    <td valign="top">PHONE NUMBER<br>
                        <input type="text" name="c_phone" style="width:100%" size="60" maxlength="60"
                               value="${carlos:forHtmlAttribute(page.values['c_phone'])}"/>
                    </td>
                </tr>
                <tr>
                    <td>PERSONAL HEALTH NUMBER<br>
                        <input type="text" name="c_phn" style="width:100%" size="20" maxlength="20"
                               value="${carlos:forHtmlAttribute(page.values['c_phn'])}"/>
                    </td>
                    <td><span class="small9">PHYSICIAN / MIDWIFE NAME</span><br>
                        <input type="text" name="c_phyMid" style="width:100%" size="30" maxlength="60"
                               value="${carlos:forHtmlAttribute(page.values['c_phyMid'])}"/>
                    </td>
                </tr>
            </table>

        </td>
        </tr>
        </table>


        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="25%">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="10%" align="center">GEST.<br><span class="small8">WKS.</span></td>
                            <td width="50%" align="center"><span class="small8">DIABETES SCREEN<br>DD/MM/YYYY</span>
                            </td>
                            <td align="center">RESULT</td>
                        </tr>
                        <tr>
                            <td>
                                <input type="text" name="ar2_labGWeek" style="width:100%" size="3" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_labGWeek'])}" @oscar.formDB/>
                            </td>
                            <td nowrap>
                                <input type="text" name="ar2_labDiabDate" id="ar2_labDiabDate" size="8" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_labDiabDate'])}" @oscar.formDB
                                       dbType="date"/>
                                <img src="images/cal.gif" id="ar2_labDiabDate_cal" alt="Calendar">
                            </td>
                            <td>
                                <input type="text" name="ar2_labDiabRes" style="width:100%" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_labDiabRes'])}" @oscar.formDB/>
                            </td>
                        </tr>
                    </table>

                </td>
                <td width="30%">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td colspan="2">GBS SCREEN (35-37 wks.)</td>
                            <td width="33%" align="center">RESULT</td>
                        </tr>
                        <tr>
                            <td width="33%">
                                <input type="checkbox"
                                       name="ar2_labGBSTestN" ${page.checked('ar2_labGBSTestN')}
                                       @oscar.formDB dbType="tinyint(1)">
                                No
                            </td>
                            <td width="33%">
                                <input type="checkbox"
                                       name="ar2_labGBSTestY" ${page.checked('ar2_labGBSTestY')}
                                       @oscar.formDB dbType="tinyint(1)">
                                Yes</span>
                            </td>
                            <td>
                                <input type="text" name="ar2_labGBSRes" class="spe"
                                       data-on-dblclick="bcar.show-pg-box" data-box="GBSdiv" data-prefix="ar2_labGBSRes" data-orig-x="400" data-orig-y="331" data-delta-y="26"
                                       style="width:100%" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_labGBSRes'])}" @oscar.formDB/>
                            </td>
                        </tr>
                    </table>

                </td>
                <td rowspan="2" valign="bottom">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <th colspan="2" align="left">17. PROBLEM LIST <I>(specify)</I>:</th>
                        </tr>
                        <tr>
                            <td width="20%"><span class="small9">PREGNANCY:</span></td>
                            <td>
                                <input type="text" name="ar2_proPreg" style="width:100%" size="40" maxlength="50"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_proPreg'])}" @oscar.formDB/>
                        </tr>
                        <tr>
                            <td width="20%"><span class="small9">LABOUR:</span></td>
                            <td>
                                <input type="text" name="ar2_proLabour" style="width:100%" size="40" maxlength="50"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_proLabour'])}" @oscar.formDB/>
                        </tr>
                        <tr>
                            <td width="20%"><span class="small8">POSTPARTUM:</span></td>
                            <td>
                                <input type="text" name="ar2_proPostPartum" style="width:100%" size="40" maxlength="50"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_proPostPartum'])}" @oscar.formDB/>
                        </tr>
                        <tr>
                            <td width="20%"><span class="small9">NEWBORN:</span></td>
                            <td>
                                <input type="text" name="ar2_proNewBorn" style="width:100%" size="40" maxlength="50"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_proNewBorn'])}" @oscar.formDB/>
                            </td>
                        </tr>
                    </table>


                </td>
            </tr>
            <tr>
                <td colspan="2">

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="12%" nowrap><B>16.</B> AGE<br>
                                <input type="text" name="ar2_age" style="width:100%" size="3" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_age'])}" @oscar.formDB/>
                            </td>
                            <td width="12%" nowrap><span class="small8">PREPREGNANT WEIGHT</span><br>
                                <input type="text" name="c_ppWt" style="width:100%;" class="spe"
                                       data-on-dblclick="bcar.wt-english-to-metric" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['c_ppWt'])}" @oscar.formDB/>
                            </td>
                            <td width="10%">HEIGHT<br>
                                <input type="text" name="c_ppHt" class="spe" style="width:100%;"
                                       data-on-dblclick="bcar.ht-english-to-metric" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['c_ppHt'])}" @oscar.formDB/>
                            </td>
                            <td width="12%">
                                <a href="#" data-on-click="bcar.show-bmi-box" data-box="BMIdiv"
                                   title='The height and weight MUST be in metric for the BMI to calculate when you double click in the shaded cell.  If putting in weight or height in Standard measurement, double click each cell to convert to metric. Then, double click in the BMI cell to calculate. Do not put any text in the height or weight cells (kg.) or it will not calculate the BMI.'>
                                    <font color='red'><b>BMI</b></color></a><br>
                                <input type="text" name="c_ppBMI" class="spe" style="width:100%;"
                                       data-on-dblclick="bcar.calc-bmi-metric" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['c_ppBMI'])}" @oscar.formDB/>
                            </td>
                            <td width="25%">LMP <span class="small8">DD/MM/YYYY</span><br>
                                <input type="text" name="ar2_lmpDate" style="width:100%" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_lmpDate'])}" @oscar.formDB dbType="date"/>
                            </td>
                            <td>EDD <span class="small8">DD/MM/YYYY</span><br>
                                <input type="text" name="c_EDD" id="c_EDD" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['c_EDD'])}" @oscar.formDB dbType="date"/>
                                <img src="images/cal.gif" id="c_EDD_cal" alt="Calendar">
                            </td>
                        </tr>
                    </table>


                </td>
            </tr>
        </table>


        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="7%" align="center">DATE<br><span class="small8">DD/MM/YYYY</span></td>
                <td width="5%" align="center">WT.</td>
                <td width="7%" align="center">B.P.</td>
                <td width="7%" align="center">URINE<br>P &nbsp;&nbsp;&nbsp; G</td>
                <td width="6%" align="center"><span class="small9">GEST.<br>AGE IN<br>WEEKS</span></td>
                <td width="7%" align="center"><span class="small9">FUNDAL<br>HEIGHT<br>CMS.</span></td>
                <td width="7%" align="center"><fmt:message key="form.bcar.fhrActivity"/></td>
                <td width="7%" align="center"><span class="small9">PRESEN-<br>TATION &<br>POSITION</span></td>
                <td width="44%" colspan="2" align="right" valign="bottom"><span class="small8"><fmt:message key="form.bcar.returnIn"/></span></td>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date1" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date1'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt1" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt1'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp1" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp1'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine1" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine1'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG1" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG1'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest1" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest1'])}" data-on-dblclick="bcar.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht1" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht1'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct1" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct1'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos1" class="spe" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26"
                           style="width:100%" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos1'])}"
                           @oscar.formDB/>
                </td>
                <td width="38%">
                    <input type="text" name="pg2_comment1" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment1'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn1" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn1'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date2" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date2'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt2" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt2'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp2" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp2'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine2" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine2'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG2" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG2'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest2" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest2'])}" data-on-dblclick="bcar.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht2" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht2'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct2" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct2'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos2" class="spe" style="width:100%;"
                           data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_pos2'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_comment2" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment2'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn2" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn2'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date3" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date3'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt3" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt3'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp3" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp3'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine3" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine3'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG3" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG3'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest3" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest3'])}" data-on-dblclick="bcar.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht3" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht3'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct3" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct3'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos3" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos3'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_comment3" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment3'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn3" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn3'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date4" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date4'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt4" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt4'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp4" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp4'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine4" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine4'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG4" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG4'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest4" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest4'])}" data-on-dblclick="bcar.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht4" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht4'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct4" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct4'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos4" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos4'])}"
                           @oscar.formDB/>
                </td>
                <td><span class="small8"><font color="red">NOTE: SEND A PHOTOCOPY OF ANTENATAL PARTS 1&2 TO<br>
  HOSPITAL AT 20 WEEKS</font>
  <input type="checkbox" name="pg2_SentHosp20" ${page.checked('pg2_SentHosp20')} @oscar.formDB
         dbType="tinyint(1)">
  SENT
  <input type="checkbox" name="pg2_toPatient20" ${page.checked('pg2_toPatient20')} @oscar.formDB
         dbType="tinyint(1)">
  GIVEN TO PATIENT</span>
                    <input type="text" name="pg2_comment4" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment4'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn4" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn4'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date5" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date5'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt5" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt5'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp5" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp5'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine5" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine5'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG5" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG5'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest5" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest5'])}" data-on-dblclick="bcar.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht5" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht5'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct5" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct5'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos5" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos5'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_comment5" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment5'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn5" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn5'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date6" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date6'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt6" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt6'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp6" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp6'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine6" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine6'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG6" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG6'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest6" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest6'])}" data-on-dblclick="bcar.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht6" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht6'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct6" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct6'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos6" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos6'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_comment6" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment6'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn6" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn6'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date7" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date7'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt7" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt7'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp7" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp7'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine7" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine7'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG7" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG7'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest7" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest7'])}" data-on-dblclick="bcar.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht7" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht7'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct7" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct7'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos7" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos7'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_comment7" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment7'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn7" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn7'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date8" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date8'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt8" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt8'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp8" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp8'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine8" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine8'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG8" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG8'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest8" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest8'])}" data-on-dblclick="bcar.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht8" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht8'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct8" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct8'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos8" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos8'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_comment8" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment8'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn8" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn8'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date9" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date9'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt9" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt9'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp9" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp9'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine9" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine9'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG9" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG9'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest9" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest9'])}" data-on-dblclick="bcar.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht9" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht9'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct9" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct9'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos9" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos9'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_comment9" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment9'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn9" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn9'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date10" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date10'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt10" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt10'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp10" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp10'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine10" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine10'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG10" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG10'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest10" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest10'])}" data-on-dblclick="bcar.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht10" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht10'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct10" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct10'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos10" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos10'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_comment10" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment10'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn10" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn10'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date11" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date11'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt11" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt11'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp11" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp11'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine11" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine11'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG11" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG11'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest11" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest11'])}" data-on-dblclick="bcar.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht11" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht11'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct11" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct11'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos11" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos11'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_comment11" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment11'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn11" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn11'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date12" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date12'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt12" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt12'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp12" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp12'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine12" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine12'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG12" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG12'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest12" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest12'])}" data-on-dblclick="bcar.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht12" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht12'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct12" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct12'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos12" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos12'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_comment12" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment12'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn12" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn12'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date13" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date13'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt13" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt13'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp13" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp13'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine13" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine13'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG13" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG13'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest13" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest13'])}" data-on-dblclick="bcar.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht13" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht13'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct13" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct13'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos13" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos13'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_comment13" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment13'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn13" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn13'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date14" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date14'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt14" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt14'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp14" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp14'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine14" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine14'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG14" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG14'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest14" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest14'])}" data-on-dblclick="bcar.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht14" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht14'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct14" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct14'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos14" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos14'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_comment14" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment14'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn14" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn14'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date15" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date15'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt15" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt15'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp15" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp15'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine15" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine15'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG15" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG15'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest15" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest15'])}" data-on-dblclick="bcar.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht15" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht15'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct15" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct15'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos15" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos15'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_comment15" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment15'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn15" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn15'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date16" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date16'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt16" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt16'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp16" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp16'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine16" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine16'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG16" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG16'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest16" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest16'])}" data-on-dblclick="bcar.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht16" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht16'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct16" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct16'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos16" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos16'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_comment16" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment16'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn16" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn16'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg2_date17" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar.cal-today" value="${carlos:forHtmlAttribute(page.values['pg2_date17'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg2_wt17" class="spe" data-on-dblclick="bcar.wt-english-to-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg2_wt17'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_bp17" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_bp17'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg2_urine17" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urine17'])}" @oscar.formDB/>
                    <input type="text" name="pg2_urineG17" class="spe"
                           data-on-dblclick="bcar.show-pg-box" data-box="UrineDiv" data-prefix="pg2_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_urineG17'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_gest17" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_gest17'])}" data-on-dblclick="bcar.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_ht17" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_ht17'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_fhrAct17" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fhrAct17'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_pos17" data-on-dblclick="bcar.show-pg-box" data-box="Langdiv" data-prefix="pg2_pos" data-orig-x="390" data-orig-y="481" data-delta-y="26" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg2_pos17'])}"
                           @oscar.formDB/>
                </td>
                <td><span class="small8"><font color="red">NOTE: SEND HOSPITAL COPY AT 36 WEEKS</font></span><br>
                    <input type="text" name="pg2_comment17" style="width:100%" size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg2_comment17'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg2_retIn17" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg2_retIn17'])}" @oscar.formDB/>
                </td>

            </tr>
        </table>


        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="23%"></td>
                <td>

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <th width="22%" align="left" colspan="3">
                                18. PROBLEMS, INVESTIGATIONS
                            </th>
                        </tr>
                        <tr>
                            <td width="20%"><span class="small9">1ST ULTRASOUND DATE</span><br>
                                <input type="text" name="ar2_1USoundDate" id="ar2_1USoundDate" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_1USoundDate'])}" @oscar.formDB
                                       dbType="date"/>
                                <img src="images/cal.gif" id="ar2_1USoundDate_cal" alt="Calendar">
                            </td>
                            <td width="15%" nowrap><span class="small9">GEST. AGE BY US </span><br>
                                <input type="text" name="ar2_gestAgeUs" style="width:100%" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_gestAgeUs'])}" @oscar.formDB/>
                            </td>
                            <td><span class="small9">COMMENTS</span><br>
                                <textarea name="ar2_probComment" style="width:100%" cols="40" rows="1" @oscar.formDB
                                          dbType="varchar(255)"><carlos:encode value="${page.values['ar2_probComment']}"/></textarea>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="3"><textarea name="ar2_investigation" style="width:100%" cols="50" rows="5"
                                                      @oscar.formDB
                                                      dbType="text"><carlos:encode value="${page.values['ar2_investigation']}"/></textarea>
                            </td>
                        </tr>
                    </table>

                    <table width="100%" border="0" cellspacing="2" cellpadding="0">
                        <tr>
                            <td width="5%"><span class="small9"><fmt:message key="form.bcar.doula"/>:</span></td>
                            <td width="60%"><input type="text" name="ar2_doula" style="width:100%" size="50"
                                                   maxlength="100" value="${carlos:forHtmlAttribute(page.values['ar2_doula'])}"
                                                   @oscar.formDB/></td>
                </td>
                <td width="5%" align="right"><span class="small9">#:</span></td>
                <td><input type="text" name="ar2_doulaNo" style="width:100%" size="10" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['ar2_doulaNo'])}" @oscar.formDB/></td>
                </td>
            </tr>
        </table>
        <br>
        <table width="100%" border="0" cellspacing="2" cellpadding="0">
            <tr>
                <td colspan="2"><span class="small9">CONSULTATION FOR MOTHER OR NEWBORN</span></td>
                <td nowrap colspan="2"><span class="small9">SIGNATURE</span></td>
            </tr>
            <tr>
                <td width="5%"><span class="small9">Name:</span></td>
                <td width="45%"><input type="text" name="pg2_consultName" style="width:100%" size="50" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['pg2_consultName'])}" @oscar.formDB/></td>
                </td>
                <td width="45%"><input type="text" name="pg2_signature" style="width:100%" size="50" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['pg2_signature'])}" @oscar.formDB/></td>
                <td><span class="small9"><fmt:message key="form.bcar.mdRm"/></span>
                </td>
            </tr>
        </table>

        </td>
        </tr>
        </table>


        <table class="Head hidePrint">
            <tr>
                <td align="left">
                    <c:if test="${!page.viewOnly}">
                    <input type="submit" value="<fmt:message key='global.save'/>" data-on-click="bcar.save"/>
                    <input type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="bcar.save-exit"/>
                    </c:if>
                    <input type="submit" value="<fmt:message key='global.btnExit'/>" data-on-click="bcar.exit"/>
                    <input type="submit" value="<fmt:message key='global.btnPrint'/>" data-on-click="bcar.print"/>
                </td>

                <c:if test="${!page.viewOnly}">
                

                <!--  <td align="right"><b>View:</b>
            <a href="#" data-on-click="bcar.popup-page" data-popup-url="form/formbcarpg1?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}&amp;view=1"> AR1</a> |
            <a href="#" data-on-click="bcar.popup-page" data-popup-url="form/formbcarpg3?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}&amp;view=1">AR2 <font size=-2>(pg.2)</font></a>
        </td>-->
                <td align="right"><b>Edit:</b>
                    <a href="form/formbcarpg1?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">AR1</a> |
                    AR2<font size=-2>(pg.1)</font> |
                    <a href="form/formbcarpg3?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">AR2 <font
                            size=-2>(pg.2)</font></a> |
                    
                </td>
                </c:if>
            </tr>
        </table>


        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <th align="center">RISK IDENTIFICATION</th>
            </tr>
            <tr>
                <td>

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td valign="top">

                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <th colspan="2" align="left">PAST OBSTETRICAL HISTORY</th>
                                    </tr>
                                    <tr>
                                        <th colspan="2" align="left"><span class="small9">RISK FACTORS</span></th>
                                    </tr>
                                    <tr>
                                        <td width="1%">
                                            <input type="checkbox"
                                                   name="ar2_riskNeonDeath" ${page.checked('ar2_riskNeonDeath')} />
                                        </td>
                                        <td>Neonatal death</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskStillbirth" ${page.checked('ar2_riskStillbirth')} />
                                        </td>
                                        <td>Stillbirth</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskAbortion" ${page.checked('ar2_riskAbortion')} />
                                        </td>
                                        <td>Abortion ( 12 - 20 weeks )</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskHabitAbort" ${page.checked('ar2_riskHabitAbort')} />
                                        </td>
                                        <td>Habitual abortion ( 3+ )</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskPriPretBirth33" ${page.checked('ar2_riskPriPretBirth33')} />
                                        </td>
                                        <td>Prior preterm birth ( 33 - 36 wks. )</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskPriPretBirth20" ${page.checked('ar2_riskPriPretBirth20')} />
                                        </td>
                                        <td>Prior preterm birth ( 20 - 33 wks. )</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskPriCesBirth" ${page.checked('ar2_riskPriCesBirth')} />
                                        </td>
                                        <td><fmt:message key="form.bcar.priorCesareanBirth"/></td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskPriIUGR" ${page.checked('ar2_riskPriIUGR')} />
                                        </td>
                                        <td>Prior IUGR baby</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskPriMacr" ${page.checked('ar2_riskPriMacr')} />
                                        </td>
                                        <td>Prior macrosomic baby</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskRhImmu" ${page.checked('ar2_riskRhImmu')} />
                                        </td>
                                        <td>Rh Immunized ( antibodies present )</td>
                                    </tr>
                                    <tr>
                                        <td valign="top">
                                            <input type="checkbox"
                                                   name="ar2_riskPriRhNB" ${page.checked('ar2_riskPriRhNB')} />
                                        </td>
                                        <td>Prior Rh affected preg. with NB exchange<br>or prem.</td>
                                    </tr>
                                    <tr>
                                        <td valign="top">
                                            <input type="checkbox"
                                                   name="ar2_riskMajCongAnom" ${page.checked('ar2_riskMajCongAnom')} />
                                        </td>
                                        <td>Major congenital anomalies (eg. Cardiac,<br>CNS, Down's Syndrome.)</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskPPHemo" ${page.checked('ar2_riskPPHemo')} />
                                        </td>
                                        <td>P.P. Hemorrhage</td>
                                    </tr>
                                </table>

                            </td>
                            <td valign="top">

                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <th colspan="2" align="left">MEDICAL HISTORY RISK FACTORS</th>
                                    </tr>
                                    <tr>
                                        <th colspan="2" align="left"><span class="small9">DIABETES</span></th>
                                    </tr>
                                    <tr>
                                        <td width="1%">
                                            <input type="checkbox"
                                                   name="ar2_riskConDiet" ${page.checked('ar2_riskConDiet')} />
                                        </td>
                                        <td>Controlled by diet only</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskDietMacFetus" ${page.checked('ar2_riskDietMacFetus')} />
                                        </td>
                                        <td>Diet only macrosomic fetus</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskInsDepend" ${page.checked('ar2_riskInsDepend')} />
                                        </td>
                                        <td>Insulin dependent</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskRetDoc" ${page.checked('ar2_riskRetDoc')} />
                                        </td>
                                        <td>Retinopathy documented</td>
                                    </tr>
                                    <tr>
                                        <th colspan="2" align="left"><span class="small9">HEART DISEASE</span></th>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskAsymt" ${page.checked('ar2_riskAsymt')} />
                                        </td>
                                        <td>Asymptomatic (no effect on daily living)</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskSymt" ${page.checked('ar2_riskSymt')} />
                                        </td>
                                        <td>Symptomatic ( affects daily living)</td>
                                    </tr>
                                    <tr>
                                        <th colspan="2" align="left"><span class="small9">HYPERTENSION</span></th>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_risk14090" ${page.checked('ar2_risk14090')} />
                                        </td>
                                        <td>140 / 90</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskHyperDrug" ${page.checked('ar2_riskHyperDrug')} />
                                        </td>
                                        <td>Hypertensive drugs</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskChroRenalDisease" ${page.checked('ar2_riskChroRenalDisease')} />
                                        </td>
                                        <td>Chronic renal disease documented</td>
                                    </tr>
                                    <tr>
                                        <th colspan="2" align="left"><span class="small9">OTHER</span></th>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskUnder18" ${page.checked('ar2_riskUnder18')} />
                                        </td>
                                        <td>Age under 18 at delivery</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskOver35" ${page.checked('ar2_riskOver35')} />
                                        </td>
                                        <td>Age 35 or over at delivery</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskObesity" ${page.checked('ar2_riskObesity')} />
                                        </td>
                                        <td>Obesity (equal or more than 90kg. or 200 lbs.)</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskH157" ${page.checked('ar2_riskH157')} />
                                        </td>
                                        <td>Height (under 1.57 m 5 ft. 2 in.)</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskH152" ${page.checked('ar2_riskH152')} />
                                        </td>
                                        <td>Height (under 1.52 m 5 ft. 0 in.)</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskDepre" ${page.checked('ar2_riskDepre')} />
                                        </td>
                                        <td>Depression</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskAlcoDrug" ${page.checked('ar2_riskAlcoDrug')} />
                                        </td>
                                        <td>Alcohol and Drugs</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskSmoking" ${page.checked('ar2_riskSmoking')} />
                                        </td>
                                        <td>Smoking any time during pregnancy</td>
                                    </tr>
                                    <tr>
                                        <td valign="top">
                                            <input type="checkbox"
                                                   name="ar2_riskOtherMedical" ${page.checked('ar2_riskOtherMedical')} />
                                        </td>
                                        <td>Other medical / surgical disorders<br>e.g. epilepsy, severe asthma, Lupus
                                            etc.
                                        </td>
                                    </tr>
                                </table>


                            </td>
                            <td valign="top">

                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <th colspan="2" align="left">PROBLEMS IN CURRENT PREGNANCY</th>
                                    </tr>
                                    <tr>
                                        <th colspan="2" align="left"><span class="small9">RISK FACTOR</span></th>
                                    </tr>
                                    <tr>
                                        <td width="1%">
                                            <input type="checkbox"
                                                   name="ar2_riskDiagLarge" ${page.checked('ar2_riskDiagLarge')} />
                                        </td>
                                        <td>Diagnosis of large for dates</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskDiagSmall" ${page.checked('ar2_riskDiagSmall')} />
                                        </td>
                                        <td>Diagnosis of small for dates (IUGR)</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskPolyhyd" ${page.checked('ar2_riskPolyhyd')} />
                                        </td>
                                        <td>Polyhydramnios or oligohydramnios</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskMulPreg" ${page.checked('ar2_riskMulPreg')} />
                                        </td>
                                        <td>Multiple pregnancy</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskMalpres" ${page.checked('ar2_riskMalpres')} />
                                        </td>
                                        <td>Malpresentations</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskMemRupt37" ${page.checked('ar2_riskMemRupt37')} />
                                        </td>
                                        <td>Membrane rupture before 37 weeks</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskBleeding" ${page.checked('ar2_riskBleeding')} />
                                        </td>
                                        <td>Bleeding</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskPregIndHypert" ${page.checked('ar2_riskPregIndHypert')} />
                                        </td>
                                        <td>Pregnancy induced hypertension</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskProte1" ${page.checked('ar2_riskProte1')} />
                                        </td>
                                        <td>Proteinuria > 1+</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskGesDiabete" ${page.checked('ar2_riskGesDiabete')} />
                                        </td>
                                        <td>Gestational diabetes documented</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskBloodAnti" ${page.checked('ar2_riskBloodAnti')} />
                                        </td>
                                        <td>Blood antibodies (Rh, Anti C, Anti K, etc.)</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskAnemia" ${page.checked('ar2_riskAnemia')} />
                                        </td>
                                        <td>Anemia ( < 100g per L )</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskAdmPreterm" ${page.checked('ar2_riskAdmPreterm')} />
                                        </td>
                                        <td>Admission in preterm labour</td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_riskPreg42W" ${page.checked('ar2_riskPreg42W')} />
                                        </td>
                                        <td>Pregnancy >= 42 weeks</td>
                                    </tr>
                                    <tr>
                                        <td valign="top">
                                            <input type="checkbox"
                                                   name="ar2_riskWtLoss" ${page.checked('ar2_riskWtLoss')} />
                                        </td>
                                        <td>Poor weight gain 26 - 36 weeks ( <.5 kg / wk )<br>or weight loss</td>
                                    </tr>
                                </table>


                            </td>
                        </tr>
                    </table>


                </td>
            </tr>
        </table>


    </form>
    </body>
</html>
