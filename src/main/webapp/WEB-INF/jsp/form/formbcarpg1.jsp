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
        <title><fmt:message key="form.bcar.titlePage1"/></title>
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
                width: 120px;
                height: 230px;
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
                left: 320px;
                width: 150px;
                height: 220px;
                z-index: 99;
                visibility: hidden;
            }

            .demo3 {
                color: #000033;
                background-color: silver;
                position: absolute;
                top: 460px;
                left: 430px;
                width: 180px;
                height: 160px;
                z-index: 99;
                visibility: hidden;
            }
        </style>
        <fmt:message key="global.javascript.calendar" var="calendarTexts"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/formTicks.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcarClassic.js" defer="defer"/>
    </head>
    <body topmargin="0" leftmargin="1" rightmargin="1">

    <div ID="Langdiv" class="demo">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a
                        href="#" data-on-click="bcar.show-box" data-box="Langdiv" data-state="0">X</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="English" data-field="pg1_langPref" data-box="Langdiv">English</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="French" data-field="pg1_langPref" data-box="Langdiv">French</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Mandarin" data-field="pg1_langPref" data-box="Langdiv">Mandarin</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Cantonese" data-field="pg1_langPref" data-box="Langdiv">Cantonese</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Hindu" data-field="pg1_langPref" data-box="Langdiv">Hindu</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Punjabi" data-field="pg1_langPref" data-box="Langdiv">Punjabi</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Pushtu" data-field="pg1_langPref" data-box="Langdiv">Pushtu</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Spanish" data-field="pg1_langPref" data-box="Langdiv">Spanish</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Tagalog" data-field="pg1_langPref" data-box="Langdiv">Tagalog</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Urdu" data-field="pg1_langPref" data-box="Langdiv">Urdu</a></td>
            </tr>
        </table>
    </div>
    <div ID="Origdiv" class="demo2">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a
                        href="#" data-on-click="bcar.show-box" data-box="Origdiv" data-state="0">X</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Caucasian" data-field="pg1_ethOrig" data-box="Origdiv">Caucasian</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Black" data-field="pg1_ethOrig" data-box="Origdiv">Black</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="South Asian" data-field="pg1_ethOrig" data-box="Origdiv">South
                    Asian</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Pakistani" data-field="pg1_ethOrig" data-box="Origdiv">Pakistani</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Sri Lankan" data-field="pg1_ethOrig" data-box="Origdiv">Sri
                    Lankan</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Japanese" data-field="pg1_ethOrig" data-box="Origdiv">Japanese</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Filipino" data-field="pg1_ethOrig" data-box="Origdiv">Filipino</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Chinese" data-field="pg1_ethOrig" data-box="Origdiv">Chinese</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Vietnamese" data-field="pg1_ethOrig" data-box="Origdiv">Vietnamese</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Hispanic" data-field="pg1_ethOrig" data-box="Origdiv">Hispanic</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="First Nations" data-field="pg1_ethOrig" data-box="Origdiv">First
                    Nations</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Jewish" data-field="pg1_ethOrig" data-box="Origdiv">Jewish</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Other" data-field="pg1_ethOrig" data-box="Origdiv">Other</a></td>
            </tr>
        </table>
    </div>
    <div ID="Origdiv1" class="demo2">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a
                        href="#" data-on-click="bcar.show-box" data-box="Origdiv1" data-state="0">X</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Caucasian" data-field="pg1_faEthOrig" data-box="Origdiv1">Caucasian</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Black" data-field="pg1_faEthOrig" data-box="Origdiv1">Black</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="South Asian" data-field="pg1_faEthOrig" data-box="Origdiv1">South
                    Asian</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Pakistani" data-field="pg1_faEthOrig" data-box="Origdiv1">Pakistani</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Sri Lankan" data-field="pg1_faEthOrig" data-box="Origdiv1">Sri
                    Lankan</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Japanese" data-field="pg1_faEthOrig" data-box="Origdiv1">Japanese</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Filipino" data-field="pg1_faEthOrig" data-box="Origdiv1">Filipino</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Chinese" data-field="pg1_faEthOrig" data-box="Origdiv1">Chinese</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Vietnamese" data-field="pg1_faEthOrig" data-box="Origdiv1">Vietnamese</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Hispanic" data-field="pg1_faEthOrig" data-box="Origdiv1">Hispanic</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="First Nations" data-field="pg1_faEthOrig" data-box="Origdiv1">First
                    Nations</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Jewish" data-field="pg1_faEthOrig" data-box="Origdiv1">Jewish</a></td>
            </tr>
            <tr>
                <td><a href="#" data-on-click="bcar.insert-box" data-value="Other" data-field="pg1_faEthOrig" data-box="Origdiv1">Other</a></td>
            </tr>
        </table>
    </div>
    <div ID="Instrdiv" class="demo1">
        <center>
            <table bgcolor='#007FFF' width='99%'>
                <tr>
                    <th align='right'><a
                            href="#" data-on-click="bcar.show-box" data-box="Instrdiv" data-state="0"><font
                            color="red">X</font></a></th>
                </tr>
                <tr>
                    <th><a href="#" data-on-click="bcar.show-box" data-box="Instrdiv" data-state="0"><font
                            color="#66FF66">Double click shaded fields for drop down or
                        calculation.</font><br>
                        &nbsp;</a></th>
                </tr>
            </table>
        </center>
    </div>
    <div ID="Delidiv" class="demo3">
        <center>
            <table bgcolor='silver' width='99%'>
                <tr>
                    <td align='right'><a
                            href="#" data-on-click="bcar.show-box" data-box="Delidiv" data-state="0">X</a></td>
                </tr>
                <tr>
                    <td><a href="#" data-on-click="bcar.insert-box" data-value="SVD" data-box="Delidiv">SVD</a></td>
                </tr>
                <tr>
                    <td><a href="#" data-on-click="bcar.insert-box" data-value="C-section" data-box="Delidiv">C-section</a></td>
                </tr>
                <tr>
                    <td><a href="#" data-on-click="bcar.insert-box" data-value="Vacuum" data-box="Delidiv">Vacuum</a></td>
                </tr>
                <tr>
                    <td><a href="#" data-on-click="bcar.insert-box" data-value="Forceps" data-box="Delidiv">Forceps</a></td>
                </tr>
                <tr>
                    <td><a href="#" data-on-click="bcar.insert-box" data-value="Vacuum and Forceps" data-box="Delidiv">Vacuum
                        and Forceps</a></td>
                </tr>
                <tr>
                    <td><a href="#" data-on-click="bcar.insert-box" data-value="Forceps Trial and C-section" data-box="Delidiv">Forceps
                        Trial and C-section</a></td>
                </tr>
            </table>
        </center>
    </div>

    <!--
@oscar.formDB Table="formBCAR"
@oscar.formDB Field="ID" Type="int(10)" Null="NOT NULL" Key="PRI" Default="" Extra="auto_increment"
@oscar.formDB Field="demographic_no" Type="int(10)" Null="NOT NULL" Default="'0'"
@oscar.formDB Field="provider_no" Type="int(10)" Null="" Default="NULL"
@oscar.formDB Field="formCreated" Type="date" Null="" Default="NULL"
@oscar.formDB Field="formEdited" Type="timestamp"
@oscar.formDB Field="c_lastVisited" Type="char(3)"
-->
    <fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
    <fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
    <fmt:message key="global.msgNotSave" var="msgNotSave"/>
    <fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDatePrefix"/>
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
          data-start="bcar-classic"
          data-page="pg1"
          data-sync="${carlos:forJsonAttribute(page.syncValues)}"
          data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
          data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
          data-msg-not-save="${carlos:forHtmlAttribute(msgNotSave)}"
          data-msg-invalid-date-prefix="${carlos:forHtmlAttribute(msgInvalidDatePrefix)}">
        <input type="hidden" name="commonField" value="ar2_"/>
        <input type="hidden" name="c_lastVisited" value="pg1"/>
        <input type="hidden" name="demographic_no"
               value="${carlos:forHtmlAttribute(page.values['demographic_no'] ne null ? page.values['demographic_no'] : '0')}"/>
        <input type="hidden" name="formCreated"
               value="${carlos:forHtmlAttribute(page.values['formCreated'])}"/>
        <input type="hidden" name="form_class" value="BCAR"/>
        <input type="hidden" name="form_link" value="formbcarpg1.jsp"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.provNoParam)}"/>
        <input type="hidden" name="provNo" value="${carlos:forHtmlAttribute(page.provNoParam)}"/>
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head hidePrint">
            <tr>
                <td align="left">
                    <c:if test="${!page.viewOnly}"> <input type="submit" value="<fmt:message key='global.save'/>" data-on-click="bcar.save"/> <input type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="bcar.save-exit"/> </c:if> <input type="submit" value="<fmt:message key='global.btnExit'/>" data-on-click="bcar.exit"/> <input type="submit" value="<fmt:message key='global.btnPrint'/>" data-on-click="bcar.print"/> <input type="submit" value="Print Risk" data-on-click="bcar.print-risk"/></td>
                <c:if test="${!page.viewOnly}">
                <td><a href="#" title="Double click shaded fields for drop down or calculation" data-on-click="bcar.show-box" data-box="Instrdiv" data-state="1"><font
                        color='red'><fmt:message key="form.bcar.instruction"/></font></a></td>

                <td align="right"><!-- font size=-2><b>View:</b> </font>
            <a href="#" data-on-click="bcar.popup-page" data-popup-url="form/formbcarpg2?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}&amp;view=1"><font size=-2>AR2 (pg.1)</font></a> |
            <a href="#" data-on-click="bcar.popup-page" data-popup-url="form/formbcarpg3?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}&amp;view=1"><font size=-2>AR2 (pg.2)</font></a>
            &nbsp;</font> --></td>
                <td align="right"><b>Edit:</b>AR1 | <a
                        href="form/formbcarpg2?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">AR2
                    <font size=-2>(pg.1)</font></a> | <a
                        href="form/formbcarpg3?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">AR2
                    <font size=-2>(pg.2)</font></a></td>
                </c:if>
            </tr>
        </table>

        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="60%">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <th><c:if test="${page.viewOnly}"><font color="yellow">VIEW PAGE: </font></c:if>
                                <fmt:message key="form.bcar.recordTitlePart1"/> <font size="-2">HLTH-1582-1
                                    Rev.02/03</font></th>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="30%"><b>1.</b> HOSPITAL<br>
                                <input type="text" name="c_hospital"
                                        <c:if test="${page.hospitalDefault ne null}"> class="spe" data-on-dblclick="bcar.def" data-def-value="${carlos:forHtmlAttribute(page.hospitalDefault)}"</c:if>
                                       style="width: 100%" size="30" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['c_hospital'])}" @oscar.formDB/>
                            </td>
                            <td width="33%"><a
                                    href="#" data-on-click="bcar.popup-fixed" data-popup-width="600" data-popup-height="300" data-popup-url="form/formbcarpg1namepopup?demographic_no=${carlos:forUriComponent(page.demoNo)}">PRIMARY
                                CARE GIVER</a><br>
                                <input type="text" name="pg1_priCare" style="width: 100%" size="30"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['pg1_priCare'])}"
                                       @oscar.formDB/></td>
                            <td colspan="2">FAMILY PHYSICIAN<br>
                                <input type="text" name="pg1_famPhy" style="width: 100%" size="30"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['pg1_famPhy'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td colspan='2'>MOTHER'S NAME <input type="text"
                                                                 name="pg1_moName" style="width: 100%" size="60"
                                                                 maxlength="60"
                                                                 value="${carlos:forHtmlAttribute(page.motherNameDefault)}"
                                                                 @oscar.formDB/></td>
                            <td width="20%">DATE OF BIRTH<br>
                                dd/mm/yyyy <input type="text" name="pg1_dateOfBirth"
                                                  style="width: 100%" size="10" maxlength="10"
                                                  value="${carlos:forHtmlAttribute(page.values['pg1_dateOfBirth'])}"
                                                  @oscar.formDB dbType="date"/></td>
                            <td>AGE AT EDD<br>
                                <input type="text" name="pg1_ageAtEDD" style="width: 100%" size="2"
                                       maxlength="2" value="${carlos:forHtmlAttribute(page.values['pg1_ageAtEDD'])}"
                                       @oscar.formDB/></td>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="40%">MOTHER'S MAIDEN NAME<br>
                                <input type="text" name="pg1_maidenName" style="width: 100%"
                                       size="30" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_maidenName'])}"
                                       @oscar.formDB/></td>
                            <td width="33%">ETHNIC ORIGIN<br>
                                <input type="text" name="pg1_ethOrig" id="pg1_ethOrig" class="spe"
                                       data-on-dblclick="bcar.show-box" data-box="Origdiv" data-state="1" style="width: 100%"
                                       size="30" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_ethOrig'])}" @oscar.formDB/>
                            </td>

                            <td><span class="small9">LANGUAGE PREFERRED</span><br>
                                <input type="text" name="pg1_langPref" id="pg1_langPref"
                                       class="spe" data-on-dblclick="bcar.show-box" data-box="Langdiv" data-state="1"
                                       style="width: 100%" size="30" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_langPref'])}" @oscar.formDB/>
                            </td>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="50%">PARTNER'S NAME<br>
                                <input type="text" name="pg1_partnerName" style="width: 100%"
                                       size="30" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_partnerName'])}"
                                       @oscar.formDB/></td>
                            <td width="5%">AGE <input type="text" name="pg1_partnerAge"
                                                      style="width: 100%" size="2" maxlength="2"
                                                      value="${carlos:forHtmlAttribute(page.values['pg1_partnerAge'])}"
                                                      @oscar.formDB/></td>
                            <td><span class="small9">ETHNIC ORIGIN OF NEWBORN&#8217;S
					FATHER</span> <input type="text" name="pg1_faEthOrig" id="pg1_faEthOrig"
                                         class="spe" data-on-dblclick="bcar.show-box" data-box="Origdiv1" data-state="1"
                                         style="width: 100%" size="30" maxlength="50"
                                         value="${carlos:forHtmlAttribute(page.values['pg1_faEthOrig'])}"
                                         @oscar.formDB/></td>
                        </tr>
                    </table>

                </td>
                <td>

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td>DATE<br>
                                <input type="text" name="pg1_formDate" style="width: 100%"
                                       size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_formDate'])}" @oscar.formDB
                                       dbType="date"/></td>
                            <td align="right"><c:if test="${page.syncNeeded}"><b><a href="#" data-on-click="bcar.sync"><font size="+1" color="red">Synchronize</font></a></b></c:if>
                            </td>
                        </tr>
                        <tr>
                            <td width="55%">SURNAME<br>
                                <input type="text" name="c_surname" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_surname'])}"
                                       @oscar.formDB/></td>
                            <td>GIVEN NAME<br>
                                <input type="text" name="c_givenName" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_givenName'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td>ADDRESS<br>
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
                            <td valign="top">PHONE NUMBER<br>
                                <input type="text" name="c_phone" style="width: 100%" size="60"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phone'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td>PERSONAL HEALTH NUMBER<br>
                                <input type="text" name="c_phn" style="width: 100%" size="20"
                                       maxlength="20" value="${carlos:forHtmlAttribute(page.values['c_phn'])}"
                                       @oscar.formDB/></td>
                            <td><span class="small9"><a
                                    href="#" data-on-click="bcar.popup-fixed" data-popup-width="600" data-popup-height="300" data-popup-url="form/formbcarpg1namepopup?fieldname=c_phyMid&amp;demographic_no=${carlos:forUriComponent(page.demoNo)}">PHYSICIAN
					/ MIDWIFE NAME</a></span><br>
                                <input type="text" name="c_phyMid" style="width: 100%" size="30"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phyMid'])}"
                                       @oscar.formDB/></td>
                        </tr>
                    </table>

                </td>
            </tr>
        </table>

        <table class="shrinkMe" width="100%" border="0" cellspacing="0"
               cellpadding="0">
            <tr>
                <td colspan="3"><b>2. INFORMED CONSENT </b><span class="small8">(in
			compliance with the Freedom of Information and Protection of Privacy
			Act, Oct. 1993) . I understand that providing this information is
			necessary to assist the physician/midwife in planning my care
			throughout pregnancy, childbirth and postpartum; my personal
			information will be kept private. I also understand this information
			may be reviewed when necessary by other health professionals directly
			involved in my care. This information is collected in accordance with
			the provisions of the Freedom of Information and the Protection of
			Privacy Act by the Perinatal Database Registry, an integral part of
			the Ministry of Health supported and funded British Columbia
			Reproductive Care Program. I understand that I can ask my care
			provider if I have any questions regarding the collection and use of
			this information.</span></td>
            </tr>
            <tr>
                <td width="45%"><i><fmt:message key="form.bcar.motherSignature"/></i> <input type="text"
                                                                  name="pg1_moSign" size="40" maxlength="60"
                                                                  value="${carlos:forHtmlAttribute(page.values['pg1_moSign'])}"
                                                                  @oscar.formDB/>
                </td>
                <td width="40%"><i>Witness:</i> <input type="text"
                                                       name="pg1_witness" size="40" maxlength="60"
                                                       value="${carlos:forHtmlAttribute(page.values['pg1_witness'])}"
                                                       @oscar.formDB/>
                </td>
                <td><i>Date:</i> <input type="text" name="pg1_signDate"
                                        size="10" maxlength="10"
                                        value="${carlos:forHtmlAttribute(page.values['pg1_signDate'])}" @oscar.formDB
                                        dbType="date"/></td>
            </tr>
        </table>

        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td colspan="6"><b>3. OBSTETRICAL HISTORY INCLUDING
                    ABORTIONS G</b><span class="small8">ravida</span> <input type="text"
                                                                             name="pg1_gravida" style="width: 30px;"
                                                                             size="2" maxlength="4"
                                                                             value="${carlos:forHtmlAttribute(page.values['pg1_gravida'])}"
                                                                             @oscar.formDB/>
                    <b>T</b><span class="small8">erm</span> <input type="text"
                                                                   name="pg1_term" style="width: 30px;" size="2"
                                                                   maxlength="4"
                                                                   value="${carlos:forHtmlAttribute(page.values['pg1_term'])}"
                                                                   @oscar.formDB/> <b>P</b><span
                            class="small8">reterm</span> <input type="text" name="pg1_preterm"
                                                                style="width: 30px;" size="2" maxlength="4"
                                                                value="${carlos:forHtmlAttribute(page.values['pg1_preterm'])}"
                                                                @oscar.formDB/>
                    <b>A</b><span class="small8">bortion</span> <input type="text"
                                                                       name="pg1_abortion" style="width: 30px;" size="2"
                                                                       maxlength="3"
                                                                       value="${carlos:forHtmlAttribute(page.values['pg1_abortion'])}"
                                                                       @oscar.formDB/>
                    <b>L</b><span class="small8">iving</span> <input type="text"
                                                                     name="pg1_living" style="width: 30px;" size="2"
                                                                     maxlength="3"
                                                                     value="${carlos:forHtmlAttribute(page.values['pg1_living'])}"
                                                                     @oscar.formDB/>
                </td>
                <td colspan="3" align="center"><b>CHILDREN</b></td>
            </tr>
            <tr>
                <th width="10%">DATE</th>
                <th width="15%">HOSPITAL OF BIRTH<br>
                    OR ABORTION
                </th>
                <th width="8%">WEEKS AT<br>
                    DELIVERY
                </th>
                <th width="6%">HRS.IN<br>
                    ACTIVE<br>
                    LABOUR
                </th>
                <th width="8%">DELIVERY<br>
                    TYPE
                </th>

                <th width="33%">PERINATAL COMPLICATIONS</th>
                <th width="3%">SEX</th>
                <th width="6%">BIRTH<br>
                    WEIGHT
                </th>
                <th width="8%">PRESENT<br>
                    HEALTH
                </th>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg1_obHistDate1"
                                  id="pg1_obHistDate1" size="6" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg1_obHistDate1'])}"
                                  @oscar.formDB/> <img src="images/cal.gif" id="pg1_obHistDate1_cal" alt="Calendar"></td>
                <td><input type="text" name="pg1_birthOrAbort1"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthOrAbort1'])}"
                           @oscar.formDB/></td>
                <td><input type="text" name="pg1_deliWeek1" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliWeek1'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_laboHr1" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_laboHr1'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_deliType1" class="spe"
                           data-on-dblclick="bcar.show-deli-box" data-box="Delidiv"
                           style="width: 100%" size="10" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliType1'])}" @oscar.formDB/>
                </td>

                <td><input type="text" name="pg1_periComp1" style="width: 100%"
                           size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg1_periComp1'])}" @oscar.formDB/>
                </td>
                <td>
                    
                    <select name="pg1_obHistSex1"><option value=""></option><option value="M" ${page.values['pg1_obHistSex1'] eq 'M' or page.values['pg1_obHistSex1'] eq 'm' ? 'selected' : ''}>M</option><option value="F" ${page.values['pg1_obHistSex1'] eq 'F' or page.values['pg1_obHistSex1'] eq 'f' ? 'selected' : ''}>F</option></select></td>
                <td><input type="text" name="pg1_birthWeit1" style="width: 100%"
                           size="6" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthWeit1'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_presHealth1" class="spe"
                           data-on-dblclick="bcar.def" data-def-value="A&amp;W" style="width: 100%" size="6"
                           maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_presHealth1'])}"
                           @oscar.formDB/></td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_obHistDate2"
                           id="pg1_obHistDate2" size="6" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_obHistDate2'])}"
                           @oscar.formDB/> <img src="images/cal.gif" id="pg1_obHistDate2_cal" alt="Calendar"></td>
                <td><input type="text" name="pg1_birthOrAbort2"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthOrAbort2'])}"
                           @oscar.formDB/></td>
                <td><input type="text" name="pg1_deliWeek2" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliWeek2'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_laboHr2" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_laboHr2'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_deliType2" class="spe"
                           data-on-dblclick="bcar.show-deli-box" data-box="Delidiv"
                           style="width: 100%" size="10" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliType2'])}" @oscar.formDB/>
                </td>

                <td><input type="text" name="pg1_periComp2" style="width: 100%"
                           size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg1_periComp2'])}" @oscar.formDB/>
                </td>
                <td>
                    
                    <select name="pg1_obHistSex2"><option value=""></option><option value="M" ${page.values['pg1_obHistSex2'] eq 'M' or page.values['pg1_obHistSex2'] eq 'm' ? 'selected' : ''}>M</option><option value="F" ${page.values['pg1_obHistSex2'] eq 'F' or page.values['pg1_obHistSex2'] eq 'f' ? 'selected' : ''}>F</option></select></td>
                <td><input type="text" name="pg1_birthWeit2" style="width: 100%"
                           size="6" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthWeit2'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_presHealth2" class="spe"
                           data-on-dblclick="bcar.def" data-def-value="A&amp;W" style="width: 100%" size="6"
                           maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_presHealth2'])}"
                           @oscar.formDB/></td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_obHistDate3"
                           id="pg1_obHistDate3" size="6" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_obHistDate3'])}"
                           @oscar.formDB/> <img src="images/cal.gif" id="pg1_obHistDate3_cal" alt="Calendar"></td>
                <td><input type="text" name="pg1_birthOrAbort3"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthOrAbort3'])}"
                           @oscar.formDB/></td>
                <td><input type="text" name="pg1_deliWeek3" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliWeek3'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_laboHr3" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_laboHr3'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_deliType3" class="spe"
                           data-on-dblclick="bcar.show-deli-box" data-box="Delidiv"
                           style="width: 100%" size="10" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliType3'])}" @oscar.formDB/>
                </td>

                <td><input type="text" name="pg1_periComp3" style="width: 100%"
                           size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg1_periComp3'])}" @oscar.formDB/>
                </td>
                <td><select name="pg1_obHistSex3"><option value=""></option><option value="M" ${page.values['pg1_obHistSex3'] eq 'M' or page.values['pg1_obHistSex3'] eq 'm' ? 'selected' : ''}>M</option><option value="F" ${page.values['pg1_obHistSex3'] eq 'F' or page.values['pg1_obHistSex3'] eq 'f' ? 'selected' : ''}>F</option></select></td>
                <td><input type="text" name="pg1_birthWeit3" style="width: 100%"
                           size="6" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthWeit3'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_presHealth3" class="spe"
                           data-on-dblclick="bcar.def" data-def-value="A&amp;W" style="width: 100%" size="6"
                           maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_presHealth3'])}"
                           @oscar.formDB/></td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_obHistDate4"
                           id="pg1_obHistDate4" size="6" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_obHistDate4'])}"
                           @oscar.formDB/> <img src="images/cal.gif" id="pg1_obHistDate4_cal" alt="Calendar"></td>
                <td><input type="text" name="pg1_birthOrAbort4"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthOrAbort4'])}"
                           @oscar.formDB/></td>
                <td><input type="text" name="pg1_deliWeek4" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliWeek4'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_laboHr4" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_laboHr4'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_deliType4" class="spe"
                           data-on-dblclick="bcar.show-deli-box" data-box="Delidiv"
                           style="width: 100%" size="10" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliType4'])}" @oscar.formDB/>
                </td>

                <td><input type="text" name="pg1_periComp4" style="width: 100%"
                           size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg1_periComp4'])}" @oscar.formDB/>
                </td>
                <td><select name="pg1_obHistSex4"><option value=""></option><option value="M" ${page.values['pg1_obHistSex4'] eq 'M' or page.values['pg1_obHistSex4'] eq 'm' ? 'selected' : ''}>M</option><option value="F" ${page.values['pg1_obHistSex4'] eq 'F' or page.values['pg1_obHistSex4'] eq 'f' ? 'selected' : ''}>F</option></select></td>
                <td><input type="text" name="pg1_birthWeit4" style="width: 100%"
                           size="6" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthWeit4'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_presHealth4" class="spe"
                           data-on-dblclick="bcar.def" data-def-value="A&amp;W" style="width: 100%" size="6"
                           maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_presHealth4'])}"
                           @oscar.formDB/></td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_obHistDate5"
                           id="pg1_obHistDate5" size="6" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_obHistDate5'])}"
                           @oscar.formDB/> <img src="images/cal.gif" id="pg1_obHistDate5_cal" alt="Calendar"></td>
                <td><input type="text" name="pg1_birthOrAbort5"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthOrAbort5'])}"
                           @oscar.formDB/></td>
                <td><input type="text" name="pg1_deliWeek5" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliWeek5'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_laboHr5" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_laboHr5'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_deliType5" class="spe"
                           data-on-dblclick="bcar.show-deli-box" data-box="Delidiv"
                           style="width: 100%" size="10" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliType5'])}" @oscar.formDB/>
                </td>

                <td><input type="text" name="pg1_periComp5" style="width: 100%"
                           size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg1_periComp5'])}" @oscar.formDB/>
                </td>
                <td><select name="pg1_obHistSex5"><option value=""></option><option value="M" ${page.values['pg1_obHistSex5'] eq 'M' or page.values['pg1_obHistSex5'] eq 'm' ? 'selected' : ''}>M</option><option value="F" ${page.values['pg1_obHistSex5'] eq 'F' or page.values['pg1_obHistSex5'] eq 'f' ? 'selected' : ''}>F</option></select></td>
                <td><input type="text" name="pg1_birthWeit5" style="width: 100%"
                           size="6" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthWeit5'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_presHealth5" class="spe"
                           data-on-dblclick="bcar.def" data-def-value="A&amp;W" style="width: 100%" size="6"
                           maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_presHealth5'])}"
                           @oscar.formDB/></td>
            </tr>
        </table>

        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="33%">

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="30%"><b>4.</b> LMP <img src="images/cal.gif" id="pg1_lmp_cal" alt="Calendar"><br>
                                dd/mm/yyyy<br>
                                <input type="text" name="pg1_lmp" id="pg1_lmp" style="width: 100%"
                                       size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_lmp'])}" @oscar.formDB
                                       dbType="date"/></td>
                            <td width="30%">MENSES CYCLE<br>
                                <input type="text" name="pg1_mensCycle" style="width: 100%"
                                       size="8" maxlength="8"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_mensCycle'])}"
                                       @oscar.formDB/></td>
                            <td>EDD BY DATES<br>
                                dd/mm/yyyy<br>
                                <input type="text" name="pg1_eddByDate" class="spe"
                                       style="width: 100%;" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_eddByDate'])}"
                                       data-on-dblclick="bcar.cal-by-lmp" @oscar.formDB dbType="date"/></td>
                        </tr>
                        <tr>
                            <td colspan="2">
                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td width="30%"><span class="small8">CONTRACEPTION</font> <br>
							METHOD:<br>
                                            
							<select name="pg1_contrMethod"><option value="nothing" ${page.values['pg1_contrMethod'] eq 'nothing' ? 'selected' : ''}>nothing</option><option value="condom" ${page.values['pg1_contrMethod'] eq 'condom' ? 'selected' : ''}>condom</option><option value="OCP" ${page.values['pg1_contrMethod'] eq 'OCP' ? 'selected' : ''}>OCP</option><option value="diaphragm" ${page.values['pg1_contrMethod'] eq 'diaphragm' ? 'selected' : ''}>diaphragm</option><option value="IUD" ${page.values['pg1_contrMethod'] eq 'IUD' ? 'selected' : ''}>IUD</option></select></td>
                                        <td width="30%"><span class="small8">WHEN STOPPED:</font><br>
							dd/mm/yyyy <img src="images/cal.gif" id="pg1_stopDate_cal" alt="Calendar"><br>
							<input type="text" name="pg1_stopDate" id="pg1_stopDate"
                                   style="width: 100%" size="10" maxlength="10"
                                   value="${carlos:forHtmlAttribute(page.values['pg1_stopDate'])}"
                                   @oscar.formDB/></td>
                                    </tr>
                                </table>
                            </td>
                            <td>EDD BY US <img src="images/cal.gif" id="pg1_eddByUs_cal" alt="Calendar"><br>
                                dd/mm/yyyy<br>
                                <input type="text" name="pg1_eddByUs" id="pg1_eddByUs"
                                       style="width: 100%" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_eddByUs'])}" @oscar.formDB
                                       dbType="date"/></td>
                        </tr>
                    </table>

                </td>
                <td width="33%" valign="top">

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td><b>5. <font color="red">ALLERGIES</font></b> <input
                                    type="checkbox" name="pg1_allergyN"
                                    ${page.checked('pg1_allergyN')} @oscar.formDB
                                    dbType="tinyint(1)"/> NONE KNOWN <br>
                                <input type="checkbox" name="pg1_allergyY"
                                        ${page.checked('pg1_allergyY')} @oscar.formDB
                                       dbType="tinyint(1)"/> YES (specify): <input type="text"
                                                                                   name="pg1_allergy" size="25"
                                                                                   maxlength="50"
                                                                                   value="${carlos:forHtmlAttribute(page.values['pg1_allergy'])}"
                                                                                   @oscar.formDB/>
                            </td>
                        </tr>
                        <tr>
                            <td><b>CURRENT MEDICATIONS</b> <textarea name="pg1_curMedic"
                                                                     style="width: 100%" cols="30" rows="2"
                                                                     @oscar.formDB
                                                                     dbType="varchar(255)"><carlos:encode value="${page.values['pg1_curMedic']}"/></textarea>
                            </td>
                        </tr>
                    </table>

                </td>
                <td valign="top">

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td><b>6.</b> BELIEFS & PRACTICES <br>
                                <input type="text" name="pg1_beliPract" style="width: 100%"
                                       size="60" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_beliPract'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td>COMPLEMENTARY Rx's <br>
                                <input type="text" name="pg1_compRx" style="width: 100%" size="60"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['pg1_compRx'])}"
                                       @oscar.formDB/></td>
                        </tr>
                    </table>

                </td>
            </tr>
        </table>

        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="33%" valign="top">

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td>

                                <table class="shrinkMe" width="100%" border="0" cellspacing="0"
                                       cellpadding="0">
                                    <tr>
                                        <td colspan="3"><b>7. PRESENT PREGNANCY</b></td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"><i>no</i></td>
                                        <td align="center"><i>yes (specify)</i></td>
                                    </tr>
                                    <tr>
                                        <td width="1%"><input type="checkbox" name="pg1_bleeding"
                                                ${page.checked('pg1_bleeding')} @oscar.formDB
                                                              dbType="tinyint(1)"/></td>
                                        <td width="20%"><span class="small9">BLEEDING</span></td>
                                        <td><input type="text" name="pg1_bleedingSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_bleedingSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_nausea"
                                                ${page.checked('pg1_nausea')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small9">NAUSEA</span></td>
                                        <td><input type="text" name="pg1_nauseaSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_nauseaSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_infect"
                                                ${page.checked('pg1_infect')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small9">INFECTIONS<br>
							OR FEVER</span></td>
                                        <td><input type="text" name="pg1_infectSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_infectSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_depres"
                                                ${page.checked('pg1_depres')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small9">DEPRESSION</span></td>
                                        <td><input type="text" name="pg1_depresSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_depresSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_prePregOther"
                                                ${page.checked('pg1_prePregOther')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small9">OTHER</span></td>
                                        <td><input type="text" name="pg1_prePregOtherSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_prePregOtherSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td>

                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td colspan="2" nowrap><b>10. FAMILY HISTORY</b></td>
                                        <td><span class="small8">MATERNAL PATERNAL</span></td>
                                    </tr>
                                    <tr>
                                        <td colspan="2">&nbsp;<i>no</i></td>
                                        <td align="center"><i>yes (specify)</i></td>
                                    </tr>
                                    <tr>
                                        <td width="1%"><input type="checkbox" name="pg1_heartDise"
                                                ${page.checked('pg1_heartDise')} @oscar.formDB
                                                              dbType="tinyint(1)"/></td>
                                        <td width="20%"><span class="small8">HEART DISEASE</span></td>
                                        <td><input type="text" name="pg1_heartDiseSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_heartDiseSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_hyperts"
                                                ${page.checked('pg1_hyperts')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">HYPERTENSION</span></td>
                                        <td><input type="text" name="pg1_hypertsSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_hypertsSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_diabete"
                                                ${page.checked('pg1_diabete')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">DIABETES</span></td>
                                        <td><input type="text" name="pg1_diabeteSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_diabeteSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_deprPsychiat"
                                                ${page.checked('pg1_deprPsychiat')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">DEPRESSION OR<br>
							PSYCHIATRIC</span></td>
                                        <td><input type="text" name="pg1_deprPsychiatSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_deprPsychiatSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_alcohDrug"
                                                ${page.checked('pg1_alcohDrug')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">ALCOHOL/<br>
							DRUG USE</span></td>
                                        <td><input type="text" name="pg1_alcohDrugSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_alcohDrugSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_thromCoag"
                                                ${page.checked('pg1_thromCoag')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">THROMBOEMBOLIC / COAG.</span></td>
                                        <td><input type="text" name="pg1_thromCoagSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_thromCoagSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_inherDisease"
                                                ${page.checked('pg1_inherDisease')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">INHERITED<br>
							DISEASE/DEFECT</span></td>
                                        <td><input type="text" name="pg1_inherDiseaseSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_inherDiseaseSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_ethnic"
                                                ${page.checked('pg1_ethnic')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">ETHNIC ( e.g.<br>
							Taysachs, Sickle)</span></td>
                                        <td><input type="text" name="pg1_ethnicSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_ethnicSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_famHistOther"
                                                ${page.checked('pg1_famHistOther')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">OTHER</span></td>
                                        <td><input type="text" name="pg1_famHistOtherSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_famHistOtherSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                    </table>


                </td>
                <td width="33%" valign="top">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td colspan="3"><b>8. PAST ILLNESS</b></td>
                        </tr>
                        <tr>
                            <td colspan="2">&nbsp;<i>no</i></td>
                            <td align="center"><i>yes (specify)</i></td>
                        </tr>
                        <tr>
                            <td width="1%" valign="top"><input type="checkbox"
                                                               name="pg1_operation"
                                    ${page.checked('pg1_operation')} @oscar.formDB
                                                               dbType="tinyint(1)"/></td>
                            <td width="30%" valign="top"><span class="small8">OPERATIONS</span></td>
                            <td><textarea name="pg1_operationSpec" style="width: 100%"
                                          cols="60" rows="3" @oscar.formDB
                                          dbType="varchar(255)"><carlos:encode value="${page.values['pg1_operationSpec']}"/></textarea></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_cvOrResp"
                                    ${page.checked('pg1_cvOrResp')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">CV OR<br>
					RESPIRATORY</span></td>
                            <td><textarea name="pg1_cvOrRespSpec" style="width: 100%"
                                          cols="60" rows="2" @oscar.formDB
                                          dbType="varchar(255)"><carlos:encode value="${page.values['pg1_cvOrRespSpec']}"/></textarea></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_anesthetic"
                                    ${page.checked('pg1_anesthetic')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">ANESTHETIC PROBLEMS</span></td>
                            <td><input type="text" name="pg1_anestheticSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_anestheticSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_rxBlood"
                                    ${page.checked('pg1_rxBlood')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">Rx BLOOD PRODUCTS</span></td>
                            <td><input type="text" name="pg1_rxBloodSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_rxBloodSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_infectStd"
                                    ${page.checked('pg1_infectStd')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">INFECTIONS, STDS etc.</span></td>
                            <td><input type="text" name="pg1_infectStdSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_infectStdSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_susChiPox"
                                    ${page.checked('pg1_susChiPox')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">SUSCEPTIBLE TO CHICKEN POX</span></td>
                            <td><input type="text" name="pg1_susChiPoxSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_susChiPoxSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_thrCoag"
                                    ${page.checked('pg1_thrCoag')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">THROMBOEMBOLIC / COAG.</span></td>
                            <td><input type="text" name="pg1_thrCoagSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_thrCoagSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_hyper"
                                    ${page.checked('pg1_hyper')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">HYPERTENSION</span></td>
                            <td><input type="text" name="pg1_hyperSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_hyperSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_piGi"
                                    ${page.checked('pg1_piGi')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">GI</span></td>
                            <td><input type="text" name="pg1_piGiSpec" style="width: 100%"
                                       size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_piGiSpec'])}" @oscar.formDB/>
                            </td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_piUrin"
                                    ${page.checked('pg1_piUrin')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">URINARY</span></td>
                            <td><input type="text" name="pg1_piUrinSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_piUrinSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_dbEndoc"
                                    ${page.checked('pg1_dbEndoc')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">DIABETES OR<br>
					ENDOCRINE</span></td>
                            <td><input type="text" name="pg1_dbEndocSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_dbEndocSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_seizNeur"
                                    ${page.checked('pg1_seizNeur')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">SEIZURE OR<br>
					NEUROLOGIC</span></td>
                            <td><input type="text" name="pg1_seizNeurSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_seizNeurSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_deprPsy"
                                    ${page.checked('pg1_deprPsy')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">DEPRESSION OR<br>
					PSYCHIATRIC</span></td>
                            <td><input type="text" name="pg1_deprPsySpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_deprPsySpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_piOther"
                                    ${page.checked('pg1_piOther')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">OTHER</span></td>
                            <td><input type="text" name="pg1_piOtherSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_piOtherSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                    </table>

                </td>
                <td valign="top">

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td>

                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td colspan="2"><b>9. SOCIAL HISTORY</b></td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"><i><span class="small9">&nbsp;
							discussed &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;&nbsp;concerns (specify)</span></i></td>
                                    </tr>
                                    <tr>
                                        <td width="1%"><input type="checkbox" name="pg1_nutrition"
                                                ${page.checked('pg1_nutrition')} @oscar.formDB
                                                              dbType="tinyint(1)"/></td>
                                        <td><span class="small9">NUTRITION</span> <input type="text"
                                                                                         name="pg1_nutritionSpec"
                                                                                         size="32" maxlength="40"
                                                                                         value="${carlos:forHtmlAttribute(page.values['pg1_nutritionSpec'])}"
                                                                                         @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_speDiet"
                                                ${page.checked('pg1_speDiet')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small9">SPECIAL DIET</span> <input
                                                type="text" name="pg1_speDietSpec" size="30" maxlength="40"
                                                value="${carlos:forHtmlAttribute(page.values['pg1_speDietSpec'])}"
                                                @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_foliAcid"
                                                ${page.checked('pg1_foliAcid')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">FOLIC ACID</span> <input
                                                type="text" name="pg1_foliAcidSpec" size="10" maxlength="15"
                                                value="${carlos:forHtmlAttribute(page.values['pg1_foliAcidSpec'])}"
                                                @oscar.formDB/> <span class="small8">start date:</span> <input
                                                type="text" name="pg1_foliAcidDate" size="10" maxlength="15"
                                                value="${carlos:forHtmlAttribute(page.values['pg1_foliAcidDate'])}"
                                                @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_alco"
                                                ${page.checked('pg1_alco')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">ALCOHOL</span> <input type="text"
                                                                                       name="pg1_alcoSpec" size="10"
                                                                                       maxlength="10"
                                                                                       value="${carlos:forHtmlAttribute(page.values['pg1_alcoSpec'])}"
                                                                                       @oscar.formDB/> <span
                                                class="small7" title="(see reverse)">T-ACE
							SCORE:</span> <input type="text" name="pg1_alcoTA" size="5"
                                                 maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg1_alcoTA'])}"
                                                 @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_drug"
                                                ${page.checked('pg1_drug')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">DRUGS (OTC's, vitamins)</span> <input
                                                type="text" name="pg1_drugSpec" size="22" maxlength="30"
                                                value="${carlos:forHtmlAttribute(page.values['pg1_drugSpec'])}"
                                                @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_subUse"
                                                ${page.checked('pg1_subUse')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">SUBSTANCE USE</span> <input
                                                type="text" name="pg1_subUseSpec" size="28" maxlength="35"
                                                value="${carlos:forHtmlAttribute(page.values['pg1_subUseSpec'])}"
                                                @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_ipv"
                                                ${page.checked('pg1_ipv')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small9">IPV</span> <input type="text"
                                                                                   name="pg1_ipvSpec" size="40"
                                                                                   maxlength="40"
                                                                                   value="${carlos:forHtmlAttribute(page.values['pg1_ipvSpec'])}"
                                                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_smokeBef"
                                                ${page.checked('pg1_smokeBef')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">SMOKING (before pregnancy)
							Cigs./day</span> <input type="text" name="pg1_smokeBefSpec" size="5"
                                                    maxlength="5"
                                                    value="${carlos:forHtmlAttribute(page.values['pg1_smokeBefSpec'])}"
                                                    @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_smokeCur"
                                                ${page.checked('pg1_smokeCur')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">SMOKING (currently)
							Cigs./day</span> <input type="text" name="pg1_smokeCurSpec" size="5"
                                                    maxlength="5"
                                                    value="${carlos:forHtmlAttribute(page.values['pg1_smokeCurSpec'])}"
                                                    @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_secSmoke"
                                                ${page.checked('pg1_secSmoke')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">SECOND HAND SMOKE</span> <input
                                                type="text" name="pg1_secSmokeSpec" size="24" maxlength="30"
                                                value="${carlos:forHtmlAttribute(page.values['pg1_secSmokeSpec'])}"
                                                @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_finaHouse"
                                                ${page.checked('pg1_finaHouse')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">FINANCIAL/HOUSING</span> <input
                                                type="text" name="pg1_finaHouseSpec" size="26" maxlength="30"
                                                value="${carlos:forHtmlAttribute(page.values['pg1_finaHouseSpec'])}"
                                                @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_supSys"
                                                ${page.checked('pg1_supSys')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">SUPPORT SYSTEMS</span> <input
                                                type="text" name="pg1_supSysSpec" size="26" maxlength="30"
                                                value="${carlos:forHtmlAttribute(page.values['pg1_supSysSpec'])}"
                                                @oscar.formDB/></td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td>

                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td colspan="3"><span class="small9">NUMBER OF SCHOOL
							YEARS COMPLETED:</span> <input type="text" name="pg1_schYear" size="3"
                                                           maxlength="3"
                                                           value="${carlos:forHtmlAttribute(page.values['pg1_schYear'])}"
                                                           @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="3"><span class="small8">WORK (specify
							type):</span> <input type="text" name="pg1_work" size="20"
                                                 maxlength="25" value="${carlos:forHtmlAttribute(page.values['pg1_work'])}"
                                                 @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="3"><span class="small8">hours worked per
							day:</span> <input type="text" name="pg1_workHourDay" size="3"
                                               maxlength="5"
                                               value="${carlos:forHtmlAttribute(page.values['pg1_workHourDay'])}"
                                               @oscar.formDB/> <span class="small8">quitting date:</span> <input
                                                type="text" name="pg1_quitDate" size="10" maxlength="10"
                                                value="${carlos:forHtmlAttribute(page.values['pg1_quitDate'])}"
                                                @oscar.formDB dbType="date"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="3"><span class="small8">partner's work:</span>
                                            <input type="text" name="pg1_ptWork" size="30" maxlength="40"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_ptWork'])}" @oscar.formDB/>
                                        </td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                        <tr>
                            <td>

                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td width="1%" valign="top"><input type="checkbox"
                                                                           name="pg1_earComm"
                                                ${page.checked('pg1_earComm')} @oscar.formDB
                                                                           dbType="tinyint(1)"/></td>
                                        <td><span class="small8">EARLY COMMUNITY<br>
							SERVICES REFERRAL</span></td>
                                        <td valign="top"><input type="text" name="pg1_earCommSpec"
                                                                size="26" maxlength="30"
                                                                value="${carlos:forHtmlAttribute(page.values['pg1_earCommSpec'])}"
                                                                @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_otherRef"
                                                ${page.checked('pg1_otherRef')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">OTHER REFERRAL</span></td>
                                        <td valign="top"><input type="text" name="pg1_otherRefSpec"
                                                                size="26" maxlength="35"
                                                                value="${carlos:forHtmlAttribute(page.values['pg1_otherRefSpec'])}"
                                                                @oscar.formDB/></td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                    </table>

                </td>
            </tr>
        </table>

        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="60%" valign="top">

                    <table class="shrinkMe" width="100%" border="1" cellspacing="0"
                           cellpadding="0">
                        <tr>
                            <td colspan="2"><b>11. EXAMINATION</b> dd/mm/yyyy <img src="images/cal.gif" id="pg1_examination_cal" alt="Calendar"><br>
                                <input type="text" name="pg1_examination" id="pg1_examination"
                                       style="width: 100%" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_examination'])}"
                                       @oscar.formDB dbType="date"/></td>
                            <td colspan="2"><b>BP</b><br>
                                <input type="text" name="pg1_bp" style="width: 100%" size="10"
                                       maxlength="12" value="${carlos:forHtmlAttribute(page.values['pg1_bp'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td width="10%"><span class="small9">HEAD &<br>
					NECK</span></td>
                            <td width="40%"><input type="text" name="pg1_headNeck"
                                                   class="spe" data-on-dblclick="bcar.def" data-def-value="NAD" size="35"
                                                   maxlength="40"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_headNeck'])}" @oscar.formDB/>
                            </td>
                            <td width="15%"><span class="small8">MUSCULOSKELETAL<br>
					&SPINE</span></td>
                            <td width="35%"><input type="text" name="pg1_muscSpine"
                                                   class="spe" data-on-dblclick="bcar.def" data-def-value="NAD" size="30"
                                                   maxlength="40"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_muscSpine'])}"
                                                   @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td><span class="small9">BREAST /<br>
					NIPPLES</span></td>
                            <td><input type="text" name="pg1_breaNipp" class="spe"
                                       data-on-dblclick="bcar.def" data-def-value="NAD" size="35" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_breaNipp'])}" @oscar.formDB/>
                            </td>
                            <td><span class="small9">VARICES &<br>
					SKIN</span></td>
                            <td><input type="text" name="pg1_variSkin" class="spe"
                                       data-on-dblclick="bcar.def" data-def-value="NAD" size="30" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_variSkin'])}" @oscar.formDB/>
                            </td>
                        </tr>
                        <tr>
                            <td><span class="small9">HEART &<br>
					LUNGS</span></td>
                            <td><input type="text" name="pg1_heartLung" class="spe"
                                       data-on-dblclick="bcar.def" data-def-value="NAD" size="35" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_heartLung'])}"
                                       @oscar.formDB/></td>
                            <td><span class="small9">PELVIC EXAM</span></td>
                            <td><input type="text" name="pg1_pelvic" class="spe"
                                       data-on-dblclick="bcar.def" data-def-value="NAD" size="30" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_pelvic'])}" @oscar.formDB/>
                            </td>
                        </tr>
                        <tr>
                            <td><span class="small9">ABDOMEN</span></td>
                            <td><input type="text" name="pg1_abdomen" class="spe"
                                       data-on-dblclick="bcar.def" data-def-value="NAD" size="35" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_abdomen'])}" @oscar.formDB/>
                            </td>
                            <td><span class="small8">SWABS /<br>
					CERVIX CYTOLOGY</span></td>
                            <td><input type="text" name="pg1_swabsCerv" class="spe"
                                       data-on-dblclick="bcar.def" data-def-value="NAD" size="30" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_swabsCerv'])}"
                                       @oscar.formDB/></td>
                        </tr>
                    </table>

                </td>
                <td valign="top">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td colspan="6"><b>12. <font color="red">TOPICS FOR
                                DISCUSSION</font></b></td>
                        </tr>
                        <tr>
                            <td width="1%"><input type="checkbox" name="pg1_disBestCh"
                                    ${page.checked('pg1_disBestCh')} @oscar.formDB
                                                  dbType="tinyint(1)"/></td>
                            <td width="38%"><span class="small8"><i>Baby's Best
					Chance</i></font></td>
                            <td width="1%"><input type="checkbox"
                                                  name="pg1_disRestPreLabour"
                                    ${page.checked('pg1_disRestPreLabour')} @oscar.formDB
                                                  dbType="tinyint(1)"/></td>
                            <td width="35%"><span class="small8">Rest / Preterm
					Labour</font></td>
                            <td width="1%"><input type="checkbox" name="pg1_disCallSCh"
                                    ${page.checked('pg1_disCallSCh')} @oscar.formDB
                                                  dbType="tinyint(1)"/></td>
                            <td><span class="small8">Call Schedule</font></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="pg1_disPreEdu"
                                    ${page.checked('pg1_disPreEdu')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">Prenatal Education</font></td>
                            <td><input type="checkbox" name="pg1_disSexu"
                                    ${page.checked('pg1_disSexu')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">Sexual Relations</font></td>
                            <td><input type="checkbox" name="pg1_disLabStg"
                                    ${page.checked('pg1_disLabStg')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">Labour Stages</font></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="pg1_disBreFeed"
                                    ${page.checked('pg1_disBreFeed')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8"><fmt:message key="form.bcar.breastfeeding"/> </font></td>
                            <td><input type="checkbox" name="pg1_disGBS"
                                    ${page.checked('pg1_disGBS')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">GBS Management</font></td>
                            <td><input type="checkbox" name="pg1_disCSect"
                                    ${page.checked('pg1_disCSect')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">C-Section</font></td>
                        </tr>
                        <tr>
                            <td colspan="2"><span class="small7">plans to BF<input
                                    type="checkbox" name="pg1_disBfY"
                                    ${page.checked('pg1_disBfY')} @oscar.formDB
                                    dbType="tinyint(1)"/>yes <input type="checkbox" name="pg1_disBfN"
                                    ${page.checked('pg1_disBfN')} @oscar.formDB
                                                                    dbType="tinyint(1)"/>no</font></td>
                            <td><input type="checkbox" name="pg1_disVBAC"
                                    ${page.checked('pg1_disVBAC')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8"><fmt:message key="form.bcar.vbac"/></font></td>
                            <td><input type="checkbox" name="pg1_disBabyCare"
                                    ${page.checked('pg1_disBabyCare')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">Baby Care</font></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="pg1_disBreNip"
                                    ${page.checked('pg1_disBreNip')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">Breast / Nipple Care </font></td>
                            <td><input type="checkbox" name="pg1_disHospAdm"
                                    ${page.checked('pg1_disHospAdm')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">Hospital Admission/</font></td>
                            <td><input type="checkbox" name="pg1_disSIDS"
                                    ${page.checked('pg1_disSIDS')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">SIDS Prevention</font></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="pg1_disExer"
                                    ${page.checked('pg1_disExer')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">Exercises</font></td>
                            <td colspan="2" align="center"><span class="small8">Procedures</font></td>
                            <td><input type="checkbox" name="pg1_disCircum"
                                    ${page.checked('pg1_disCircum')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">Circumcision</font></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="pg1_disGenCouns"
                                    ${page.checked('pg1_disGenCouns')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">Genetic Counselling</font></td>
                            <td><input type="checkbox" name="pg1_disBirthPlan"
                                    ${page.checked('pg1_disBirthPlan')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">Birth Plan</font></td>
                            <td><input type="checkbox" name="pg1_disOther"
                                    ${page.checked('pg1_disOther')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td rowspan="2"><span class="small8"> <textarea
                                    name="pg1_disOtherSpec" style="width: 100%" cols="10" rows="2"
                                    @oscar.formDB dbType="varchar(30)"><carlos:encode value="${page.values['pg1_disOtherSpec']}"/></textarea> </font></td>
                        </tr>
                        <tr>
                            <td><input type="checkbox" name="pg1_disHIV"
                                    ${page.checked('pg1_disHIV')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">HIV Testing</font></td>
                            <td><input type="checkbox" name="pg1_disPain"
                                    ${page.checked('pg1_disPain')} @oscar.formDB
                                       dbType="tinyint(1)"/></td>
                            <td><span class="small8">Pain Management</font></td>
                            <td></td>
                        </tr>
                    </table>

                </td>
            </tr>
        </table>

        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr>
                <td width="12%" valign="top" nowrap><b>13. SUMMARY</b></td>
                <td width="1%" valign="top"><input type="checkbox"
                                                   name="pg1_sumBloodTran"
                        ${page.checked('pg1_sumBloodTran')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                <td width="50%" valign="top">I have discussed the benefits and
                    risks of planned or potential transfusion therapy of blood and/or
                    blood products with the patient
                </td>
                <td width="1%" valign="top"><input type="checkbox"
                                                   name="pg1_sumSerumScr"
                        ${page.checked('pg1_sumSerumScr')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                <td valign="top">Maternal serum screening offered</td>
            </tr>
        </table>

        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr>
                <td><textarea name="pg1_summary" style="width: 100%" cols="100"
                              rows="3" @oscar.formDB
                              dbType="text"><carlos:encode value="${page.values['pg1_summary']}"/></textarea>
                </td>
            </tr>
        </table>

        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr>
                <td width="60%"></td>
                <td>SIGNATURE: <input type="text" name="pg1_signature" size="35"
                                      maxlength="40" value="${carlos:forHtmlAttribute(page.values['pg1_signature'])}"
                                      @oscar.formDB/> <fmt:message key="form.bcar.mdRm"/>
                </td>
            </tr>
        </table>


        <table class="Head hidePrint">
            <tr>
                <td align="left">
                    <c:if test="${!page.viewOnly}"> <input type="submit" value="<fmt:message key='global.save'/>" data-on-click="bcar.save"/> <input type="submit" value="<fmt:message key='global.saveExit'/>" data-on-click="bcar.save-exit"/> </c:if> <input type="submit" value="<fmt:message key='global.btnExit'/>" data-on-click="bcar.exit"/> <input type="submit" value="<fmt:message key='global.btnPrint'/>" data-on-click="bcar.print"/></td>
                <c:if test="${!page.viewOnly}">
                <td>
                    
                </td>
                <td align="right"><b>View:</b> <a
                        href="#" data-on-click="bcar.popup-page" data-popup-url="form/formbcarpg2?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}&amp;view=1">AR2
                    <font size=-2>(pg.1)</font></a> | <a
                        href="#" data-on-click="bcar.popup-page" data-popup-url="form/formbcarpg3?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}&amp;view=1">AR2
                    <font size=-2>(pg.2)</font></a> &nbsp;
                </td>
                <td align="right"><b>Edit:</b>AR1 | <a
                        href="form/formbcarpg2?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">AR2
                    <font size=-2>(pg.1)</font></a> | <a
                        href="form/formbcarpg3?demographic_no=${carlos:forUriComponent(page.demoNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.provNo)}">AR2
                    <font size=-2>(pg.2)</font></a> |
                    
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
                                        <th colspan="2" align="left"><span class="small9">RISK
							FACTORS</span></th>
                                    </tr>
                                    <tr>
                                        <td width="1%"><input type="checkbox"
                                                              name="ar2_riskNeonDeath"
                                                ${page.checked('ar2_riskNeonDeath')} @oscar.formDB
                                                              dbType="tinyint(1)"/></td>
                                        <td>Neonatal death</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskStillbirth"
                                                ${page.checked('ar2_riskStillbirth')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Stillbirth</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskAbortion"
                                                ${page.checked('ar2_riskAbortion')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Abortion ( 12 - 20 weeks )</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskHabitAbort"
                                                ${page.checked('ar2_riskHabitAbort')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Habitual abortion ( 3+ )</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPriPretBirth33"
                                                ${page.checked('ar2_riskPriPretBirth33')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Prior preterm birth ( 33 - 36 wks. )</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPriPretBirth20"
                                                ${page.checked('ar2_riskPriPretBirth20')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Prior preterm birth ( 20 - 33 wks. )</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPriCesBirth"
                                                ${page.checked('ar2_riskPriCesBirth')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><fmt:message key="form.bcar.priorCesareanBirth"/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPriIUGR"
                                                ${page.checked('ar2_riskPriIUGR')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Prior IUGR baby</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPriMacr"
                                                ${page.checked('ar2_riskPriMacr')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Prior macrosomic baby</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskRhImmu"
                                                ${page.checked('ar2_riskRhImmu')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Rh Immunized ( antibodies present )</td>
                                    </tr>
                                    <tr>
                                        <td valign="top"><input type="checkbox"
                                                                name="ar2_riskPriRhNB"
                                                ${page.checked('ar2_riskPriRhNB')} @oscar.formDB
                                                                dbType="tinyint(1)"/></td>
                                        <td>Prior Rh affected preg. with NB exchange<br>
                                            or prem.
                                        </td>
                                    </tr>
                                    <tr>
                                        <td valign="top"><input type="checkbox"
                                                                name="ar2_riskMajCongAnom"
                                                ${page.checked('ar2_riskMajCongAnom')} @oscar.formDB
                                                                dbType="tinyint(1)"/></td>
                                        <td>Major congenital anomalies (eg. Cardiac,<br>
                                            CNS, Down's Syndrome.)
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPPHemo"
                                                ${page.checked('ar2_riskPPHemo')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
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
                                        <td width="1%"><input type="checkbox" name="ar2_riskConDiet"
                                                ${page.checked('ar2_riskConDiet')} @oscar.formDB
                                                              dbType="tinyint(1)"/></td>
                                        <td>Controlled by diet only</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskDietMacFetus"
                                                ${page.checked('ar2_riskDietMacFetus')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Diet only macrosomic fetus</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskInsDepend"
                                                ${page.checked('ar2_riskInsDepend')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Insulin dependent</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskRetDoc"
                                                ${page.checked('ar2_riskRetDoc')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Retinopathy documented</td>
                                    </tr>
                                    <tr>
                                        <th colspan="2" align="left"><span class="small9">HEART
							DISEASE</span></th>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskAsymt"
                                                ${page.checked('ar2_riskAsymt')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Asymptomatic (no effect on daily living)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskSymt"
                                                ${page.checked('ar2_riskSymt')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Symptomatic ( affects daily living)</td>
                                    </tr>
                                    <tr>
                                        <th colspan="2" align="left"><span class="small9">HYPERTENSION</span></th>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_risk14090"
                                                ${page.checked('ar2_risk14090')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>140 / 90</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskHyperDrug"
                                                ${page.checked('ar2_riskHyperDrug')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Hypertensive drugs</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskChroRenalDisease"
                                                ${page.checked('ar2_riskChroRenalDisease')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Chronic renal disease documented</td>
                                    </tr>
                                    <tr>
                                        <th colspan="2" align="left"><span class="small9">OTHER</span></th>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskUnder18"
                                                ${page.checked('ar2_riskUnder18')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Age under 18 at delivery</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskOver35"
                                                ${page.checked('ar2_riskOver35')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Age 35 or over at delivery</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskObesity"
                                                ${page.checked('ar2_riskObesity')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Obesity (equal or more than 90kg. or 200 lbs.)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskH157"
                                                ${page.checked('ar2_riskH157')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Height (under 1.57 m 5 ft. 2 in.)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskH152"
                                                ${page.checked('ar2_riskH152')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Height (under 1.52 m 5 ft. 0 in.)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskDepre"
                                                ${page.checked('ar2_riskDepre')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Depression</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskAlcoDrug"
                                                ${page.checked('ar2_riskAlcoDrug')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Alcohol and Drugs</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskSmoking"
                                                ${page.checked('ar2_riskSmoking')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Smoking any time during pregnancy</td>
                                    </tr>
                                    <tr>
                                        <td valign="top"><input type="checkbox"
                                                                name="ar2_riskOtherMedical"
                                                ${page.checked('ar2_riskOtherMedical')} @oscar.formDB
                                                                dbType="tinyint(1)"/></td>
                                        <td>Other medical / surgical disorders<br>
                                            e.g. epilepsy, severe asthma, Lupus etc.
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
                                        <th colspan="2" align="left"><span class="small9">RISK
							FACTOR</span></th>
                                    </tr>
                                    <tr>
                                        <td width="1%"><input type="checkbox"
                                                              name="ar2_riskDiagLarge"
                                                ${page.checked('ar2_riskDiagLarge')} @oscar.formDB
                                                              dbType="tinyint(1)"/></td>
                                        <td>Diagnosis of large for dates</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskDiagSmall"
                                                ${page.checked('ar2_riskDiagSmall')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Diagnosis of small for dates (IUGR)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPolyhyd"
                                                ${page.checked('ar2_riskPolyhyd')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Polyhydramnios or oligohydramnios</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskMulPreg"
                                                ${page.checked('ar2_riskMulPreg')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Multiple pregnancy</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskMalpres"
                                                ${page.checked('ar2_riskMalpres')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Malpresentations</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskMemRupt37"
                                                ${page.checked('ar2_riskMemRupt37')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Membrane rupture before 37 weeks</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskBleeding"
                                                ${page.checked('ar2_riskBleeding')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Bleeding</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPregIndHypert"
                                                ${page.checked('ar2_riskPregIndHypert')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Pregnancy induced hypertension</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskProte1"
                                                ${page.checked('ar2_riskProte1')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Proteinuria > 1+</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskGesDiabete"
                                                ${page.checked('ar2_riskGesDiabete')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Gestational diabetes documented</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskBloodAnti"
                                                ${page.checked('ar2_riskBloodAnti')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Blood antibodies (Rh, Anti C, Anti K, etc.)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskAnemia"
                                                ${page.checked('ar2_riskAnemia')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Anemia ( < 100g per L )</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskAdmPreterm"
                                                ${page.checked('ar2_riskAdmPreterm')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Admission in preterm labour</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPreg42W"
                                                ${page.checked('ar2_riskPreg42W')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Pregnancy >= 42 weeks</td>
                                    </tr>
                                    <tr>
                                        <td valign="top"><input type="checkbox"
                                                                name="ar2_riskWtLoss"
                                                ${page.checked('ar2_riskWtLoss')} @oscar.formDB
                                                                dbType="tinyint(1)"/></td>
                                        <td>Poor weight gain 26 - 36 weeks ( <.5 kg / wk )<br>
                                            or weight loss
                                        </td>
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
