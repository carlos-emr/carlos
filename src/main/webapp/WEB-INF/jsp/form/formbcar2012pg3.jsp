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
<fmt:message key="global.msgTypeANumber" var="msgTypeANumber"/>
<fmt:message key="global.msgInvalidDatePrefix" var="msgInvalidDatePrefix"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="form.bcar.titlePage2"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/${page.viewOnly ? 'bcArStyleView.css' : 'bcAr2007Style.css'}"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/js/jquery.are-you-sure.js" defer="defer"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/formTicks.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosBcar2012.js" defer="defer"/>
        <style>
            .demo {
                color: #000033;
                background-color: #cccccc;
                layer-background-color: #cccccc;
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
                layer-background-color: #cccccc;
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
                layer-background-color: #cccccc;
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
                layer-background-color: #cccccc;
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
                layer-background-color: #cccccc;
                position: absolute;
                top: 50px;
                left: 280px;
                width: 80px;
                height: 30px;
                z-index: 99;
                visibility: hidden;
            }

            .demo5 {
                color: #000033;
                background-color: silver;
                layer-background-color: #cccccc;
                position: absolute;
                z-index: 99;
                visibility: hidden;
                font-size: 11px;
                border: 1px solid black;
            }
        </style>
    </head>

    <body bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0">
    <div ID="Langdiv" class="demo">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a href="#"
                                     data-on-click="bcar2012.show-box" data-layer="Langdiv" data-state="0">X</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="ceph" data-layer="Langdiv">ceph</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="breech" data-layer="Langdiv">breech</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="transv" data-layer="Langdiv">transv</a></td>
            </tr>
        </table>
    </div>
    <div ID="GBSdiv" class="demo3">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a href="#"
                                     data-on-click="bcar2012.show-box" data-layer="GBSdiv" data-state="0">X</a></td>
            </tr>
            <tr>
                <th><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="pos" data-layer="GBSdiv">pos</a></th>
            </tr>
            <tr>
                <th><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="neg" data-layer="GBSdiv">neg</a></th>
            </tr>
        </table>
    </div>
    <div ID="BirthPlacediv" class="demo4">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a href="#"
                                     data-on-click="bcar2012.show-box" data-layer="BirthPlacediv" data-state="0">X</a></td>
            </tr>
            <tr>
                <th><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="hospital" data-layer="BirthPlacediv">hospital</a></th>
            </tr>
            <tr>
                <th><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="home" data-layer="BirthPlacediv">home</a></th>
            </tr>
        </table>
    </div>
    <div ID="UrineDiv" class="demo">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a href="#"
                                     data-on-click="bcar2012.show-box" data-layer="UrineDiv" data-state="0">X</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="-ve" data-layer="UrineDiv">-ve</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="+" data-layer="UrineDiv">+</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="++" data-layer="UrineDiv">++</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="+++" data-layer="UrineDiv">+++</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="++++" data-layer="UrineDiv">++++</a></td>
            </tr>
        </table>
    </div>
    <div ID="Instrdiv" class="demo1">
        <center>
            <table bgcolor='#007FFF' width='99%'>
                <tr>
                    <th align='right'><a href="#"
                                         data-on-click="bcar2012.show-box" data-layer="Instrdiv" data-state="0"><font
                            color="red">X</font></a></th>
                </tr>
                <tr>
                    <th><a href="#"
                           data-on-click="bcar2012.show-box" data-layer="Instrdiv" data-state="0"><font color="#66FF66">Double click shaded
                        fields for drop down or calculation.</font><br>&nbsp;</a></th>
                </tr>
            </table>
        </center>
    </div>
    <div ID="BMIdiv" class="demo2">
        <table bgcolor='#007FFF' width='99%'>
            <tr>
                <th align='right'><a href="#"
                                     data-on-click="bcar2012.show-box" data-layer="BMIdiv" data-state="0"><font color="red">X</font></a>
                </th>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.show-box" data-layer="BMIdiv" data-state="0">
                    <font color="#66FF66">The height and weight MUST be in metric for the BMI to calculate when you
                        double click in the shaded cell. <br>
                        If putting in weight or height in Standard measurement, double click each cell to convert to
                        metric. Then, double click in the BMI cell to calculate. Do not put any text in the height or
                        weight cells (kg.) or it will not calculate the BMI.</font><br>&nbsp;</a>
                </td>
            </tr>
        </table>
    </div>

    <div id="comment1Div" class="demo5" style="top:501px; left:735px; width:200px; height:20px;">
        <center><i>Give Pregnancy Passport</i></center>
    </div>
    <div id="comment2Div" class="demo5" style="top:522px; left:735px; width:200px; height:20px;">
        <center><i>1<sup>st</sup> tri: serum & NT 10 - 13<sup>+6</sup> weeks</i></center>
    </div>
    <div id="comment3Div" class="demo5" style="top:543px; left:735px; width:200px; height:20px;">
        <center><i>2<sup>nd</sup> tri: serum 15 - 20<sup>+6</sup> weeks</i></center>
    </div>
    <div id="comment5Div" class="demo5" style="top:584px; left:735px; width:200px; height:20px;">
        <center><i>At 20 wks copy to patient / to hospital</i></center>
    </div>
    <div id="comment6Div" class="demo5" style="top:608px; left:735px; width:200px; height:30px;">
        <center><i>Reassess diet, physical activity, smoking, substance & alcohol use</i></center>
    </div>
    <div id="comment7Div" class="demo5" style="top:630px; left:735px; width:200px; height:20px;">
        <center><i>Discuss fetal movement at 26 - 32 weeks</i></center>
    </div>
    <div id="comment14Div" class="demo5" style="top:792px; left:735px; width:200px; height:20px;">
        <center><i>At 36 weeks copy to patient / to hospital</i></center>
    </div>

    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" data-start="bcar2012" data-config="${carlos:forJsonAttribute(page.clientConfig())}" data-msg-type-a-number="${carlos:forHtmlAttribute(msgTypeANumber)}" data-msg-invalid-date-prefix="${carlos:forHtmlAttribute(msgInvalidDatePrefix)}">

        <input type="hidden" name="commonField" value="ar2_"/>
        <input type="hidden" name="c_lastVisited" value="pg3"/>
        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.valueOrDefault('demographic_no', '0'))}"/>
        <input type="hidden" name="formCreated" value="${carlos:forHtmlAttribute(page.values['formCreated'])}"/>
        <input type="hidden" name="form_class" value="BCAR2012"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="ID" value="${carlos:forHtmlAttribute(page.valueOrDefault('ID', '0'))}"/>
        <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.requestProvNo)}"/>
        <input type="hidden" name="provNo" value="${carlos:forHtmlAttribute(page.requestProvNo)}"/>
        <input type="hidden" name="submit" value="exit"/>
        <input type="hidden" name="DOB" id="DOB" value="${carlos:forHtmlAttribute(page.values['pg1_dateOfBirth'])}"/>
        <input type="hidden" name="height" id="height" value="${carlos:forHtmlAttribute(page.values['c_ppHt'])}"/>
        <input type="hidden" name="pg2_date1" value="${carlos:forHtmlAttribute(page.values['pg2_date1'])}"/>
        <input type="hidden" name="pg2_date2" value="${carlos:forHtmlAttribute(page.values['pg2_date2'])}"/>
        <input type="hidden" name="pg2_date3" value="${carlos:forHtmlAttribute(page.values['pg2_date3'])}"/>
        <input type="hidden" name="pg2_date4" value="${carlos:forHtmlAttribute(page.values['pg2_date4'])}"/>
        <input type="hidden" name="pg2_date5" value="${carlos:forHtmlAttribute(page.values['pg2_date5'])}"/>
        <input type="hidden" name="pg2_date6" value="${carlos:forHtmlAttribute(page.values['pg2_date6'])}"/>
        <input type="hidden" name="pg2_date7" value="${carlos:forHtmlAttribute(page.values['pg2_date7'])}"/>
        <input type="hidden" name="pg2_date8" value="${carlos:forHtmlAttribute(page.values['pg2_date8'])}"/>
        <input type="hidden" name="pg2_date9" value="${carlos:forHtmlAttribute(page.values['pg2_date9'])}"/>
        <input type="hidden" name="pg2_date10" value="${carlos:forHtmlAttribute(page.values['pg2_date10'])}"/>
        <input type="hidden" name="pg2_date11" value="${carlos:forHtmlAttribute(page.values['pg2_date11'])}"/>
        <input type="hidden" name="pg2_date12" value="${carlos:forHtmlAttribute(page.values['pg2_date12'])}"/>
        <input type="hidden" name="pg2_date13" value="${carlos:forHtmlAttribute(page.values['pg2_date13'])}"/>
        <input type="hidden" name="pg2_date14" value="${carlos:forHtmlAttribute(page.values['pg2_date14'])}"/>
        <input type="hidden" name="pg2_date15" value="${carlos:forHtmlAttribute(page.values['pg2_date15'])}"/>
        <input type="hidden" name="pg2_date16" value="${carlos:forHtmlAttribute(page.values['pg2_date16'])}"/>
        <input type="hidden" name="pg2_ht1" value="${carlos:forHtmlAttribute(page.values['pg2_ht1'])}"/>
        <input type="hidden" name="pg2_ht2" value="${carlos:forHtmlAttribute(page.values['pg2_ht2'])}"/>
        <input type="hidden" name="pg2_ht3" value="${carlos:forHtmlAttribute(page.values['pg2_ht3'])}"/>
        <input type="hidden" name="pg2_ht4" value="${carlos:forHtmlAttribute(page.values['pg2_ht4'])}"/>
        <input type="hidden" name="pg2_ht5" value="${carlos:forHtmlAttribute(page.values['pg2_ht5'])}"/>
        <input type="hidden" name="pg2_ht6" value="${carlos:forHtmlAttribute(page.values['pg2_ht6'])}"/>
        <input type="hidden" name="pg2_ht7" value="${carlos:forHtmlAttribute(page.values['pg2_ht7'])}"/>
        <input type="hidden" name="pg2_ht8" value="${carlos:forHtmlAttribute(page.values['pg2_ht8'])}"/>
        <input type="hidden" name="pg2_ht9" value="${carlos:forHtmlAttribute(page.values['pg2_ht9'])}"/>
        <input type="hidden" name="pg2_ht10" value="${carlos:forHtmlAttribute(page.values['pg2_ht10'])}"/>
        <input type="hidden" name="pg2_ht11" value="${carlos:forHtmlAttribute(page.values['pg2_ht11'])}"/>
        <input type="hidden" name="pg2_ht12" value="${carlos:forHtmlAttribute(page.values['pg2_ht12'])}"/>
        <input type="hidden" name="pg2_ht13" value="${carlos:forHtmlAttribute(page.values['pg2_ht13'])}"/>
        <input type="hidden" name="pg2_ht14" value="${carlos:forHtmlAttribute(page.values['pg2_ht14'])}"/>
        <input type="hidden" name="pg2_ht15" value="${carlos:forHtmlAttribute(page.values['pg2_ht15'])}"/>
        <input type="hidden" name="pg2_ht16" value="${carlos:forHtmlAttribute(page.values['pg2_ht16'])}"/>


        <table class="Head hidePrint">
            <tr>
                <td align="left">
                    <c:if test="${not page.viewOnly}">
                    <input type="submit" value="<fmt:message key="global.save"/>" data-bcar-role="save" data-on-click="bcar2012.save"/>
                    <input type="submit" value="<fmt:message key="global.saveExit"/>" data-bcar-role="saveExit" data-on-click="bcar2012.save-exit"/>
                    </c:if>
                    <input type="button" value="<fmt:message key="global.btnExit"/>" data-bcar-role="exit" data-on-click="bcar2012.exit"/>
                    <input type="submit" value="<fmt:message key="global.btnPrint"/>" data-on-click="bcar2012.print"/>
                    <input type="submit" value="Print AR1 & AR2" data-on-click="bcar2012.print-12"/>
                    <input type="submit" value="Print All" data-on-click="bcar2012.print-all"/>
                </td>

                <c:if test="${not page.viewOnly}">
                <td>
                    <a href="#"
                       title="Double click shaded fields for drop down or calculation"
                       data-on-click="bcar2012.show-box" data-layer="Instrdiv" data-state="1"><font color='red'><fmt:message key="form.bcar.instruction"/></font></a>
                </td>

                <td align="right"><b>Edit:</b>
                    <a href="form/formbcar2012pg1?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">AR1</a>
                    |
                    <a href="form/formbcar2012pg2?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">AR2
                        <font size=-2>(pg.1)</font></a> |
                    AR2<font size=-2>(pg.2)</font> |
                    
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
                                <fmt:message key="form.bcar.recordTitlePart2"/> <font size="-2">BCPHP (HLTH) 1582-2 Rev.
                                    2012/03/12</font></th>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="50%"><b>12.</b>Intended place of birth<br>
                                <input type="text" name="ar2_inBirthPlace" class="spe"
                                       data-on-dblclick="bcar2012.show-pg-box" data-layer="BirthPlacediv" data-state="1" data-prefix="ar2_inBirthPlace" data-orig-x="300" data-orig-y="80" data-delta-y="26"
                                       style="width:100%" size="40" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_inBirthPlace'])}" @oscar.formDB/>
                            </td>
                            <td width="50%">Alternate place of birth (Hospital)<br>
                                <input type="text" name="ar2_inBirthPlaceAlt" style="width:100%" size="40"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['ar2_inBirthPlaceAlt'])}"
                                       @oscar.formDB/>
                            </td>
                        </tr>
                    </table>

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="33%" valign="top">
                                <table width="100%" border="1" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td colspan="2" align="left"><b>13. Investigations/Results</b></td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                                <tr>
                                                    <td><span class="small9"><fmt:message key="form.bcar.aboGroup"/></span><br>
                                                        <!--input type="text" name="ar2_labBlood" style="width:100%" size="10" maxlength="12" value="" @oscar.formDB /-->
                                                        <select name="ar2_labBlood" style="width:100%">
                                                            <c:forEach items="${page.bloodGroupOptions}" var="opt">
                                                                <option value="${carlos:forHtmlAttribute(opt)}" ${page.selected('ar2_labBlood', opt) ? 'selected' : ''}>${carlos:forHtmlContent(opt)}</option>
                                                            </c:forEach>
                                                        </select>
                                                    </td>
                                                    <td><span class="small9"><fmt:message key="form.bcar.rhFactor"/></span><br>
                                                        <!--input type="text" name="ar2_labRh" style="width:100%" size="10" maxlength="12" value="" @oscar.formDB /-->
                                                        <select name="ar2_labRh" style="width:100%">
                                                            <option value="" ${page.selected('ar2_labRh', '') ? 'selected' : ''} ></option>
                                                            <option value="pos" ${page.selected('ar2_labRh', 'pos') ? 'selected' : ''} >
                                                                pos
                                                            </option>
                                                            <option value="neg" ${page.selected('ar2_labRh', 'neg') ? 'selected' : ''} >
                                                                neg
                                                            </option>
                                                        </select>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                                <tr>
                                                    <td colspan="3"><span class="small9"><fmt:message key="form.bcar.antibodyTitre"/></span></td>
                                                </tr>
                                                <tr>
                                                    <td></td>
                                                    <td width="60%"><span class="small8"><I>DD/MM/YYYY</I></font></td>
                                                    <td><span class="small8"><I>Results</I></font></td>
                                                </tr>
                                                <tr>
                                                    <td><span class="small9">1</span></td>
                                                    <td>
                                                        <input type="text" name="ar2_labRATDate1" id="ar2_labRATDate1"
                                                               size="8" maxlength="10"
                                                               value="${carlos:forHtmlAttribute(page.values['ar2_labRATDate1'])}"
                                                               @oscar.formDB dbType="date"/>
                                                        <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_labRATDate1_cal">
                                                    </td>
                                                    <td>
                                                        <input type="text" name="ar2_labRATRes1" style="width:100%"
                                                               size="10" maxlength="10"
                                                               value="${carlos:forHtmlAttribute(page.values['ar2_labRATRes1'])}"
                                                               @oscar.formDB/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><span class="small9">2</span></td>
                                                    <td>
                                                        <input type="text" name="ar2_labRATDate2" id="ar2_labRATDate2"
                                                               size="8" maxlength="10"
                                                               value="${carlos:forHtmlAttribute(page.values['ar2_labRATDate2'])}"
                                                               @oscar.formDB dbType="date"/>
                                                        <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_labRATDate2_cal">
                                                    </td>
                                                    <td>
                                                        <input type="text" name="ar2_labRATRes2" style="width:100%"
                                                               size="10" maxlength="10"
                                                               value="${carlos:forHtmlAttribute(page.values['ar2_labRATRes2'])}"
                                                               @oscar.formDB/>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                                <tr>
                                                    <td colspan="2"><span class="small9"><fmt:message key="form.bcar.rhIgGiven"/></span>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td></td>
                                                    <td><span class="small8"><i>DD/MM/YYYY</i></span></td>
                                                </tr>
                                                <tr>
                                                    <td>1</td>
                                                    <td>
                                                        <input type="text" name="ar2_labRhIgG" id="ar2_labRhIgG"
                                                               style="width:80%" size="10" maxlength="10"
                                                               value="${carlos:forHtmlAttribute(page.values['ar2_labRhIgG'])}"
                                                               @oscar.formDB dbType="date"/>
                                                        <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_labRhIgG_cal">
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>2</td>
                                                    <td>
                                                        <input type="text" name="ar2_labRhIgG2" id="ar2_labRhIgG2"
                                                               style="width:80%" size="10" maxlength="10"
                                                               value="${carlos:forHtmlAttribute(page.values['ar2_labRhIgG2'])}"
                                                               @oscar.formDB dbType="date"/>
                                                        <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_labRhIgG2_cal">
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                                <tr>
                                                    <td colspan="2"><span class="small9"><fmt:message key="form.bcar.hemoglobin"/></span>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><i><span class="small8">1st</span></i><br>
                                                        <input type="text" name="ar2_labHem1st" style="width:100%"
                                                               size="10" maxlength="12"
                                                               value="${carlos:forHtmlAttribute(page.values['ar2_labHem1st'])}"
                                                               @oscar.formDB/>
                                                    </td>
                                                    <td><i><span class="small8">3rd</span></i><br>
                                                        <input type="text" name="ar2_labHem3rd" style="width:100%"
                                                               size="10" maxlength="12"
                                                               value="${carlos:forHtmlAttribute(page.values['ar2_labHem3rd'])}"
                                                               @oscar.formDB/>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                                <tr>
                                                    <td colspan="2">
                                                        <span class="small9"><fmt:message key="form.bcar.urineCS"/></span>
                                                        <select name="ar2_urineCS" style="width:100%">
                                                            <option value="" ${page.selected('ar2_urineCS', '') ? 'selected' : ''} ></option>
                                                            <option value="pos" ${page.selected('ar2_urineCS', 'pos') ? 'selected' : ''} >
                                                                pos
                                                            </option>
                                                            <option value="neg" ${page.selected('ar2_urineCS', 'neg') ? 'selected' : ''} >
                                                                neg
                                                            </option>
                                                        </select>
                                                        <input type="text" name="ar2_urineCStxt"
                                                               value="${carlos:forHtmlAttribute(page.values['ar2_urineCStxt'])}"
                                                               maxlength="17"/>
                                                    </td>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>

                </td>
                <td width="33%" valign="top">

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td>
                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td><span class="small9"><fmt:message key="form.bcar.rubellaTitre"/></span></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox"
                                                   name="ar2_labPPvac" ${page.checked('ar2_labPPvac')}
                                                   @oscar.formDB dbType="tinyint(1)"/>
                                            <span class="small8"><fmt:message key="form.bcar.ppVaccinationIndicated"/></span></td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="text" name="ar2_labRubella" style="width:100%" size="10"
                                                   maxlength="12" value="${carlos:forHtmlAttribute(page.values['ar2_labRubella'])}"
                                                   @oscar.formDB/>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td><span class="small9">S.T.S.</span></td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <!--input type="text" name="ar2_labSTS" style="width:100%" size="10" maxlength="10" value="" @oscar.formDB /-->
                                            <select name="ar2_labSTS" style="width:100%">
                                                <option value="" ${page.selected('ar2_labSTS', '') ? 'selected' : ''} ></option>
                                                <option value="NR" ${page.selected('ar2_labSTS', 'NR') ? 'selected' : ''} >
                                                    NR
                                                </option>
                                                <option value="R" ${page.selected('ar2_labSTS', 'R') ? 'selected' : ''} >
                                                    R
                                                </option>
                                            </select>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr valign="top">
                                        <td width="50%" valign="bottom">
                                            <span class="small9"><fmt:message key="form.bcar.hivTestDone"/></span>
                                        </td>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_labHivTestN" ${page.checked('ar2_labHivTestN')}
                                                   @oscar.formDB dbType="tinyint(1)"/>
                                            <span class="small8">No
                                <input type="checkbox"
                                       name="ar2_labHivTestY" ${page.checked('ar2_labHivTestY')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                                   Yes</span>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2">
                                            <select name="ar2_labHIV" style="width:100%" @oscar.formDB
                                                    dbType="varchar(10)">
                                                <option value="" ${page.selected('ar2_labHIV', '') ? 'selected' : ''} ></option>
                                                <option value="NR" ${page.selected('ar2_labHIV', 'NR') ? 'selected' : ''} >
                                                    NR
                                                </option>
                                                <option value="R" ${page.selected('ar2_labHIV', 'R') ? 'selected' : ''} >
                                                    R
                                                </option>
                                            </select>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td valign="bottom"><span class="small9"><fmt:message key="form.bcar.hbsAgDone"/></span></td>
                                        <td>
                                            <input type="checkbox"
                                                   name="ar2_labHBsAgN" ${page.checked('ar2_labHBsAgN')}
                                                   @oscar.formDB dbType="tinyint(1)"/>
                                            <span class="small8">No
                                <input type="checkbox" name="ar2_labHBsAgY" ${page.checked('ar2_labHBsAgY')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                                   Yes</span>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><span class="small8"><i>DD/MM/YYYY</i>
                            </span><img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_labHBsAgDate_cal">
                                        </td>
                                        <td>
                                            <input type="checkbox" id="ar2_labHBsAgNR" name="ar2_labHBsAgNR"
                                                    ${page.checked('ar2_labHBsAgNR')} @oscar.formDB
                                                   dbType="tinyint(1)"/>
                                            <span class="small8">Negative</span>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="text" name="ar2_labHBsAgDate" id="ar2_labHBsAgDate"
                                                   style="width:100%" size="10" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['ar2_labHBsAgDate'])}"
                                                   @oscar.formDB dbType="date"/>
                                        </td>
                                        <td>
                                                <%-- change Dennis Warren @ Treatment March 2012 --%>
                                            <input type="checkbox" id="ar2_labHBsAgR" name="ar2_labHBsAgR"
                                                    ${page.checked('ar2_labHBsAgR')} @oscar.formDB
                                                   dbType="tinyint(1)"/>
                                            <span class="small8">Positive</span>

                                                
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2">
                                            <input type="checkbox"
                                                   name="ar2_labHBsAgContact" ${page.checked('ar2_labHBsAgContact')}
                                                   @oscar.formDB dbType="tinyint(1)"/>
                                            <span class="small8">Partner/household contact</span><br>
                                            <input type="checkbox"
                                                   name="ar2_labHBsAgVac" ${page.checked('ar2_labHBsAgVac')}
                                                   @oscar.formDB dbType="tinyint(1)"/>
                                            <span class="small8">NB vaccination indicated</span>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td colspan="2">
                                            <span class="small9"><fmt:message key="form.bcar.otherTests"/></span>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td width="30%"><span class="small8">Hep C</span></td>
                                        <td width="60%">
                                            <select name="ar2_labOtherHepC" style="width:100%">
                                                <option value="" ${page.selected('ar2_labOtherHepC', '') ? 'selected' : ''} ></option>
                                                <option value="NR" ${page.selected('ar2_labOtherHepC', 'NR') ? 'selected' : ''} >
                                                    NR
                                                </option>
                                                <option value="R" ${page.selected('ar2_labOtherHepC', 'R') ? 'selected' : ''} >
                                                    R
                                                </option>
                                            </select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><span class="small8">TSH</span></td>
                                        <td>
                                            <input type="text" name="ar2_labOtherTSH" style="width:100%" size="10"
                                                   maxlength="255"
                                                   value="${carlos:forHtmlAttribute(page.values['ar2_labOtherTSH'])}"
                                                   @oscar.formDB/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><span class="small8">Varicella</span></td>
                                        <td>
                                            <select name="ar2_labOtherVar" style="width:100%">
                                                <option value="" ${page.selected('ar2_labOtherVar', '') ? 'selected' : ''} ></option>
                                                <option value="NR" ${page.selected('ar2_labOtherVar', 'NR') ? 'selected' : ''} >
                                                    NR
                                                </option>
                                                <option value="R" ${page.selected('ar2_labOtherVar', 'R') ? 'selected' : ''} >
                                                    R
                                                </option>
                                            </select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2">
                                            <input type="text" name="ar2_labOtherTest" style="width:100%" size="10"
                                                   maxlength="255"
                                                   value="${carlos:forHtmlAttribute(page.values['ar2_labOtherTest'])}"
                                                   @oscar.formDB/>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>

                </td>
                <td valign="top">

                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td>
                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td><span class="small9">Prenatal Genetic Screening</span></td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <select name="ar2_labScreen" style="width:95%;float:right;">
                                                <c:forEach items="${page.afpScreenOptions}" var="opt">
                                                    <option value="${carlos:forHtmlAttribute(opt)}" ${page.selected('ar2_labScreen', opt) ? 'selected' : ''}>${carlos:forHtmlContent(opt)}</option>
                                                </c:forEach>
                                            </select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <input type="text" name="ar2_labScreenSpec" style="width:95%;float:right;"
                                                   size="10" maxlength="255"
                                                   value="${carlos:forHtmlAttribute(page.values['ar2_labScreenSpec'])}"
                                                   @oscar.formDB/>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td>
                                            <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                                <tr>
                                                    <td colspan="3"><span class="small8">Gest. diabetes screen (24-28 wks)</span>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td><span class="small8"><i>Wks</i></span></td>
                                                    <td colspan="2"><span class="small8"><i>DD/MM/YYYY <img
                                                            src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_labDiabDate_cal"> Result</i></span>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>
                                                        <input type="text" name="ar2_labGWeek" style="width:100%"
                                                               size="3" maxlength="5"
                                                               value="${carlos:forHtmlAttribute(page.values['ar2_labGWeek'])}"
                                                               @oscar.formDB/>
                                                    </td>
                                                    <td nowrap>
                                                        <input type="text" name="ar2_labDiabDate" id="ar2_labDiabDate"
                                                               size="8" maxlength="10"
                                                               value="${carlos:forHtmlAttribute(page.values['ar2_labDiabDate'])}"
                                                               @oscar.formDB dbType="date"/>
                                                    </td>
                                                    <td>
                                                        <input type="text" name="ar2_labDiabRes" style="width:100%"
                                                               size="10" maxlength="10"
                                                               value="${carlos:forHtmlAttribute(page.values['ar2_labDiabRes'])}"
                                                               @oscar.formDB/>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td colspan="2"><span class="small9">3hour GGT</span></td>
                                    </tr>
                                    <tr>
                                        <td><span class="small8"><I>DD/MM/YYYY</I></span><img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                                              id="ar2_labGGTDate_cal">
                                        </td>
                                        <td align="center"><span class="small8"><I>Results</I></font></td>
                                    </tr>
                                    <tr>
                                        <td width="55%">
                                            <input type="text" name="ar2_labGGTDate" id="ar2_labGGTDate"
                                                   style="width:100%" size="8" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['ar2_labGGTDate'])}" @oscar.formDB
                                                   dbType="date"/>

                                        </td>
                                        <td width="45%">
                                            <select name="ar2_labGGTRes" style="width:100%">
                                                <option value="" ${page.selected('ar2_labGGTRes', '') ? 'selected' : ''} ></option>
                                                <option value="pos" ${page.selected('ar2_labGGTRes', 'pos') ? 'selected' : ''} >
                                                    pos
                                                </option>
                                                <option value="neg" ${page.selected('ar2_labGGTRes', 'neg') ? 'selected' : ''} >
                                                    neg
                                                </option>
                                                <option value="one abn value" ${page.selected('ar2_labGGTRes', 'one abn value') ? 'selected' : ''} >
                                                    one abn value
                                                </option>
                                            </select>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td colspan="2"><span class="small9">GBS screen (35-37 wks.)</span></td>
                                    </tr>
                                    <tr>
                                        <td colspan="2">
                                            <input type="checkbox"
                                                   name="ar2_labGBSTestN" ${page.checked('ar2_labGBSTestN')}
                                                   @oscar.formDB dbType="tinyint(1)">
                                            <span class="small8">No
                <input type="checkbox" name="ar2_labGBSTestY" ${page.checked('ar2_labGBSTestY')}
                       @oscar.formDB dbType="tinyint(1)">
                   Yes</span>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><span class="small8"><I>DD/MM/YYYY</I></span><img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                                              id="ar2_labGBSDate_cal">
                                        </td>
                                        <td align="center"><span class="small8"><I>Results</I></font></td>
                                    </tr>
                                    <tr>
                                        <td width="55%">
                                            <input type="text" name="ar2_labGBSDate" id="ar2_labGBSDate"
                                                   style="width:100%" size="8" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['ar2_labGBSDate'])}" @oscar.formDB
                                                   dbType="date"/>

                                        </td>
                                        <td width="45%">
                                            <select name="ar2_labGBSRes" style="width:100%">
                                                <option value="" ${page.selected('ar2_labGBSRes', '') ? 'selected' : ''} ></option>
                                                <option value="Pos" ${page.selected('ar2_labGBSRes', 'Pos') ? 'selected' : ''} >
                                                    Pos
                                                </option>
                                                <option value="Neg" ${page.selected('ar2_labGBSRes', 'Neg') ? 'selected' : ''} >
                                                    Neg
                                                </option>
                                            </select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2">
                                            <input type="checkbox"
                                                   name="ar2_labGBScopy" ${page.checked('ar2_labGBScopy')}
                                                   @oscar.formDB dbType="tinyint(1)">
                                            <span class="small8"><fmt:message key="form.bcar.copyToHospital"/></span>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td colspan="2">
                                            <span class="small9">Edinburgh Postnatal Depression Scale (28-32 weeks)</span>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td width="50%"></td>
                                        <td width="50%">
                                            <span class="small8"><i>DD/MM/YYYY</i><img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                                       id="ar2_labEdinDate_cal"></span>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <span class="small9">Score </span><input type="text" name="ar2_labEdinScore"
                                                                                     size="4" maxlength="5"
                                                                                     value="${carlos:forHtmlAttribute(page.values['ar2_labEdinScore'])}"
                                                                                     @oscar.formDB/>
                                        </td>
                                        <td>
                                            <input type="text" name="ar2_labEdinDate" id="ar2_labEdinDate"
                                                   style="width:100%" size="8" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['ar2_labEdinDate'])}" @oscar.formDB
                                                   dbType="date"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2">
                                            <span class="small9">Follow-up</span>
                                            <input type="checkbox"
                                                   name="ar2_labEdinN" ${page.checked('ar2_labEdinN')}
                                                   @oscar.formDB dbType="tinyint(1)">
                                            <span class="small8">No
                        <input type="checkbox" name="ar2_labEdinY" ${page.checked('ar2_labEdinY')}
                               @oscar.formDB dbType="tinyint(1)">
                           Yes</span>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>

                </td>
            </tr>
            <tr>
                <td colspan="3">
                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td><B>14.</B></td>
                            <td><span class="small9">Age</span></td>
                            <td><span class="small9">Pre-pregnant weight</span></td>
                            <td><span class="small9">Height(cm)</span></td>
                            <td><span class="small9">LMP</span> <span class="small8"><i>DD/MM/YYYY</i></span></td>
                            <td><span class="small9">EDD</span> <span class="small8"><i>DD/MM/YYYY</i></span></td>
                        </tr>
                        <tr>
                            <td></td>
                            <td>
                                <input type="text" name="ar2_age" id="ar2_age" style="width:80%" class="spe"
                                       data-on-dblclick="bcar2012.calc-edd-age" size="3" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_age'])}" @oscar.formDB/>
                            </td>
                            <td>
                                <input type="text" name="c_ppWt" style="width:80%;" class="spe"
                                       data-on-dblclick="bcar2012.wt-metric" size="5" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['c_ppWt'])}" @oscar.formDB/>
                            </td>
                            <td>
                                <input type="text" name="c_ppHt" size="3" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['c_ppHt'])}" @oscar.formDB/>
                            </td>
                            <td>
                                <input type="text" name="pg1_lmp" id="pg1_lmp" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_lmp'])}" @oscar.formDB dbType="date"/>
                                <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_lmp_cal">
                            </td>
                            <td>
                                <input type="text" name="c_EDD" id="c_EDD" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['c_EDD'])}" @oscar.formDB dbType="date"/>
                                <img src="${pageContext.request.contextPath}/images/cal.gif" id="c_EDD_cal">
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>


        </td>
        <td valign="bottom">

            <table width="100%" border="1" cellspacing="0" cellpadding="0">
                <tr>
                    <td>
                        <table width="100%" border="0" cellspacing="0" cellpadding="0">
                            <tr>
                                <td align="center"
                                    colspan="2"><c:if test="${page.syncAvailable}"><b><a href="#" data-on-click="bcar2012.sync-demo"><font size="+1" color="red">Synchronize</font></a></b></c:if>
                                </td>
                            </tr>
                            <tr>
                                <td width="55%">Surname<br>
                                    <input type="text" name="c_surname" readonly style="width:100%" size="30"
                                           maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_surname'])}"
                                           @oscar.formDB/>
                                </td>
                                <td>Given Name<br>
                                    <input type="text" name="c_givenName" reasonly style="width:100%" size="30"
                                           maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_givenName'])}"
                                           @oscar.formDB/>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2">Address<br>
                                    <input type="text" name="c_address" readonly style="width:100%" size="50"
                                           maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_address'])}"
                                           @oscar.formDB/>
                                    <input type="text" name="c_city" readonly style="width:50%" size="50" maxlength="60"
                                           value="${carlos:forHtmlAttribute(page.values['c_city'])}" @oscar.formDB/>
                                    <input type="text" name="c_province" readonly size="10" maxlength="50"
                                           value="${carlos:forHtmlAttribute(page.values['c_province'])}" @oscar.formDB/>
                                    <input type="text" name="c_postal" readonly size="7" maxlength="8"
                                           value="${carlos:forHtmlAttribute(page.values['c_postal'])}" @oscar.formDB/>
                                </td>
                            </tr>
                            <tr>
                                <td valign="top">Phone Number<br>
                                    <input type="text" name="c_phone" readonly style="width:100%" size="60"
                                           maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phone'])}"
                                           @oscar.formDB/>
                                </td>
                                <td>Personal Health Number<br>
                                    <input type="text" name="c_phn" readonly style="width:100%" size="20" maxlength="20"
                                           value="${carlos:forHtmlAttribute(page.values['c_phn'])}" @oscar.formDB/>
                                </td>
                            </tr>
                            <tr>
                                <td>
                                    Alternate Phone Number #1<br>
                                    <input type="text" name="c_phoneAlt1" readonly style="width:100%" size="60"
                                           maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phoneAlt1'])}"
                                           @oscar.formDB/>
                                </td>
                                <td></td>
                            </tr>
                            <tr>
                                <td>
                                    Alternate Phone Number #2<br>
                                    <input type="text" name="c_phoneAlt2" readonly style="width:100%" size="60"
                                           maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phoneAlt2'])}"
                                           @oscar.formDB/>
                                </td>
                                <td></td>
                            </tr>
                        </table>
                    </td>
                </tr>
                <tr>
                    <td height="75px"></td>
                </tr>
                <tr>
                    <td>
                        <table width="100%" border="0" cellspacing="0" cellpadding="0">
                            <tr>
                                <td colspan="2" align="left"><b>15. Potential or Actual Concerns:</b></td>
                            </tr>
                            <tr>
                                <td width="20%"><span class="small9">Lifestyle:</span></td>
                                <td>
                                    <input type="text" name="ar2_proLife" style="width:100%" size="40" maxlength="50"
                                           value="${carlos:forHtmlAttribute(page.values['ar2_proLife'])}" @oscar.formDB/></td>
                            </tr>
                            <tr>
                                <td width="20%"><span class="small9">Pregnancy:</span></td>
                                <td>
                                    <input type="text" name="ar2_proPreg" style="width:100%" size="40" maxlength="50"
                                           value="${carlos:forHtmlAttribute(page.values['ar2_proPreg'])}" @oscar.formDB/></td>
                            </tr>

                            <tr>
                                <td><span class="small9"><fmt:message key="form.bcar.breastfeeding"/>:</span></td>
                                <td>
                                    <input type="text" name="ar2_proBreast"
                                           style="width:100%"
                                           size="40"
                                           maxlength="50"
                                           value="${carlos:forHtmlAttribute(page.values['ar2_proBreast'])}" @oscar.formDB/>

                                </td>
                            </tr>


                            <tr>
                                <td width="20%"><span class="small9">Labour:</span></td>
                                <td>
                                    <input type="text" name="ar2_proLabour" style="width:100%" size="40" maxlength="50"
                                           value="${carlos:forHtmlAttribute(page.values['ar2_proLabour'])}" @oscar.formDB/></td>
                            </tr>
                            <tr>
                                <td width="20%"><span class="small9">Postpartum:</span></td>
                                <td>
                                    <input type="text" name="ar2_proPostPartum" style="width:100%" size="40"
                                           maxlength="50" value="${carlos:forHtmlAttribute(page.values['ar2_proPostPartum'])}"
                                           @oscar.formDB/></td>
                            </tr>
                            <tr>
                                <td width="20%"><span class="small9">Newborn:</span></td>
                                <td>
                                    <input type="text" name="ar2_proNewBorn" style="width:100%" size="40" maxlength="50"
                                           value="${carlos:forHtmlAttribute(page.values['ar2_proNewBorn'])}" @oscar.formDB/>
                                </td>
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
                <td width="7%" valign="top"><b>16.</b> DATE<br><br><span class="small8"><i>DD/MM/YYYY</i></span></td>
                <td width="7%" valign="top" align="center">B.P.</td>
                <td width="7%" valign="top" align="center"><fmt:message key="form.bcar.urinePg"/></td>
                <td width="5%" valign="top" align="center">Wt.<br><br><span class="small8"><i>KG</i></span></td>
                <td width="5%" valign="top" align="center">BMI</td>
                <td width="6%" valign="top" align="center"><span class="small9">Gest.<br>Wks.</span></td>
                <td width="7%" valign="top" align="center"><span class="small9">Fundus<br>cms.</span></td>
                <td width="7%" valign="top" align="center">FHR</td>
                <td width="3%" valign="top" align="center">FM</td>
                <td width="7%" valign="top" align="center"><span class="small9">Pres.<br>and<br>Pos.</span></td>
                <td width="30%" valign="bottom" align="center"><span class="small9">Comments</span></td>
                <td width="6%" align="center" valign="bottom"><span class="small8"><fmt:message key="form.bcar.returnIn"/></span></td>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date1" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date1'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp1" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp1'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine1" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine1'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG1" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG1'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt1" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt1'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi1" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt1"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi1'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest1" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest1'])}" data-on-dblclick="bcar2012.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht1" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht1'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct1" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct1'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM1" ${page.checked('pg3_FM1')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos1" class="spe" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1"
                           style="width:100%" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos1'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment1" data-on-mouseover="bcar2012.show-box" data-layer="comment1Div" data-state="1"
                           data-on-mouseout="bcar2012.show-box" data-layer="comment1Div" data-state="0" style="width:100%" size="50" maxlength="70"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment1'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn1" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn1'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date2" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date2'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp2" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp2'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine2" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine2'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG2" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG2'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt2" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt2'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi2" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt2"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi2'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest2" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest2'])}" data-on-dblclick="bcar2012.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht2" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht2'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct2" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct2'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM2" ${page.checked('pg3_FM2')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos2" class="spe" style="width:100%;"
                           data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_pos2'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment2" style="width:100%" size="50" maxlength="70"
                           data-on-mouseover="bcar2012.show-box" data-layer="comment2Div" data-state="1" data-on-mouseout="bcar2012.show-box" data-layer="comment2Div" data-state="0"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment2'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn2" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn2'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date3" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date3'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp3" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp3'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine3" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine3'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG3" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG3'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt3" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt3'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi3" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt3"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi3'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest3" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest3'])}" data-on-dblclick="bcar2012.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht3" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht3'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct3" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct3'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM3" ${page.checked('pg3_FM3')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos3" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos3'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment3" style="width:100%" size="50" maxlength="70"
                           data-on-mouseover="bcar2012.show-box" data-layer="comment3Div" data-state="1" data-on-mouseout="bcar2012.show-box" data-layer="comment3Div" data-state="0"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment3'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn3" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn3'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr valign="bottom">
                <td>
                    <input type="text" name="pg3_date4" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date4'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp4" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp4'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine4" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine4'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG4" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG4'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt4" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt4'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi4" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt4"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi4'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest4" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest4'])}" data-on-dblclick="bcar2012.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht4" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht4'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct4" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct4'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM4" ${page.checked('pg3_FM4')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos4" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos4'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment4" style="width:100%" size="50" maxlength="70"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment4'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn4" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn4'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date5" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date5'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp5" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp5'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine5" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine5'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG5" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG5'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt5" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt5'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi5" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt5"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi5'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest5" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest5'])}" data-on-dblclick="bcar2012.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht5" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht5'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct5" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct5'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM5" ${page.checked('pg3_FM5')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos5" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos5'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment5" data-on-mouseover="bcar2012.show-box" data-layer="comment5Div" data-state="1"
                           data-on-mouseout="bcar2012.show-box" data-layer="comment5Div" data-state="0" style="width:100%" size="50" maxlength="70"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment5'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn5" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn5'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date6" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date6'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp6" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp6'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine6" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine6'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG6" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG6'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt6" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt6'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi6" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt6"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi6'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest6" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest6'])}" data-on-dblclick="bcar2012.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht6" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht6'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct6" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct6'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM6" ${page.checked('pg3_FM6')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos6" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos6'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment6" style="width:100%" size="50" maxlength="70"
                           data-on-mouseover="bcar2012.show-box" data-layer="comment6Div" data-state="1" data-on-mouseout="bcar2012.show-box" data-layer="comment6Div" data-state="0"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment6'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn6" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn6'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date7" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date7'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp7" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp7'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine7" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine7'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG7" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG7'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt7" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt7'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi7" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt7"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi7'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest7" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest7'])}" data-on-dblclick="bcar2012.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht7" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht7'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct7" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct7'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM7" ${page.checked('pg3_FM7')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos7" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos7'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment7" style="width:100%" size="50" maxlength="70"
                           data-on-mouseover="bcar2012.show-box" data-layer="comment7Div" data-state="1" data-on-mouseout="bcar2012.show-box" data-layer="comment7Div" data-state="0"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment7'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn7" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn7'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date8" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date8'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp8" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp8'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine8" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine8'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG8" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG8'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt8" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt8'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi8" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt8"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi8'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest8" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest8'])}" data-on-dblclick="bcar2012.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht8" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht8'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct8" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct8'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM8" ${page.checked('pg3_FM8')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos8" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos8'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment8" style="width:100%" size="50" maxlength="70"
                           data-on-mouseover="bcar2012.show-box" data-layer="comment8Div" data-state="1" data-on-mouseout="bcar2012.show-box" data-layer="comment8Div" data-state="0"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment8'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn8" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn8'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date9" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date9'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp9" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp9'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine9" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine9'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG9" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG9'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt9" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt9'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi9" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt9"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi9'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest9" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest9'])}" data-on-dblclick="bcar2012.calc-week" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht9" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht9'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct9" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct9'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM9" ${page.checked('pg3_FM9')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos9" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos9'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment9" style="width:100%" size="50" maxlength="70"
                           data-on-mouseover="bcar2012.show-box" data-layer="comment9Div" data-state="1" data-on-mouseout="bcar2012.show-box" data-layer="comment9Div" data-state="0"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment9'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn9" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn9'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date10" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date10'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp10" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp10'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine10" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine10'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG10" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG10'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt10" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt10'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi10" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt10"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi10'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest10" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest10'])}" data-on-dblclick="bcar2012.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht10" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht10'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct10" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct10'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM10" ${page.checked('pg3_FM10')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos10" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos10'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment10" style="width:100%" size="50" maxlength="70"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment10'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn10" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn10'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date11" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date11'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp11" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp11'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine11" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine11'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG11" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG11'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt11" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt11'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi11" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt11"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi11'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest11" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest11'])}" data-on-dblclick="bcar2012.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht11" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht11'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct11" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct11'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM11" ${page.checked('pg3_FM11')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos11" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos11'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment11" style="width:100%" size="50" maxlength="70"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment11'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn11" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn11'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date12" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date12'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp12" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp12'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine12" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine12'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG12" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG12'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt12" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt12'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi12" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt12"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi12'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest12" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest12'])}" data-on-dblclick="bcar2012.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht12" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht12'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct12" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct12'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM12" ${page.checked('pg3_FM12')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos12" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos12'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment12" style="width:100%" size="50" maxlength="70"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment12'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn12" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn12'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date13" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date13'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp13" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp13'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine13" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine13'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG13" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG13'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt13" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt13'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi13" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt13"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi13'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest13" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest13'])}" data-on-dblclick="bcar2012.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht13" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht13'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct13" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct13'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM13" ${page.checked('pg3_FM13')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos13" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos13'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment13" style="width:100%" size="50" maxlength="70"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment13'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn13" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn13'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date14" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date14'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp14" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp14'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine14" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine14'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG14" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG14'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt14" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt14'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi14" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt14"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi14'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest14" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest14'])}" data-on-dblclick="bcar2012.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht14" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht14'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct14" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct14'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM14" ${page.checked('pg3_FM14')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos14" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos14'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment14" style="width:100%" size="50" maxlength="70"
                           data-on-mouseover="bcar2012.show-box" data-layer="comment14Div" data-state="1" data-on-mouseout="bcar2012.show-box" data-layer="comment14Div" data-state="0"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment14'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn14" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn14'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date15" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date15'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp15" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp15'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine15" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine15'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG15" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG15'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt15" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt15'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi15" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt15"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi15'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest15" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest15'])}" data-on-dblclick="bcar2012.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht15" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht15'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct15" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct15'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM15" ${page.checked('pg3_FM15')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos15" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos15'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment15" style="width:100%" size="50" maxlength="70"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment15'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn15" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn15'])}" @oscar.formDB/>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="text" name="pg3_date16" class="spe" style="width:100%;" size="10" maxlength="10"
                           data-on-dblclick="bcar2012.cal-today" value="${carlos:forHtmlAttribute(page.values['pg3_date16'])}" @oscar.formDB
                           dbType="date"/>
                </td>
                <td>
                    <input type="text" name="pg3_bp16" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_bp16'])}" @oscar.formDB/>
                </td>
                <td nowrap>
                    <input type="text" name="pg3_urine16" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urine" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urine16'])}" @oscar.formDB/>
                    <input type="text" name="pg3_urineG16" class="spe"
                           data-on-dblclick="bcar2012.show-pg-box" data-layer="UrineDiv" data-state="1" data-prefix="pg3_urineG" data-orig-x="200" data-orig-y="481" data-delta-y="26" size="2"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_urineG16'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_wt16" class="spe" data-on-dblclick="bcar2012.wt-metric"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_wt16'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_bmi16" class="spe" data-on-dblclick="bcar2012.calc-bmi" data-weight-field="pg3_wt16"
                           style="width:100%" size="5" maxlength="5" value="${carlos:forHtmlAttribute(page.values['pg3_bmi16'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_gest16" class="spe" style="width:100%;" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_gest16'])}" data-on-dblclick="bcar2012.calc-week"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_ht16" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_ht16'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_fhrAct16" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_fhrAct16'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="checkbox" name="pg3_FM16" ${page.checked('pg3_FM16')} @oscar.formDB
                           dbType="tinyint(1)"/>
                </td>
                <td>
                    <input type="text" name="pg3_pos16" data-on-dblclick="bcar2012.show-pos-box" data-layer="Langdiv" data-state="1" class="spe"
                           style="width:100%;" size="8" maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg3_pos16'])}"
                           @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_comment16" style="width:100%" size="50" maxlength="70"
                           value="${carlos:forHtmlAttribute(page.values['pg3_comment16'])}" @oscar.formDB/>
                </td>
                <td>
                    <input type="text" name="pg3_retIn16" style="width:100%" size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg3_retIn16'])}" @oscar.formDB/>
                </td>
            </tr>
        </table>


        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td width="23%"></td>
                <td>
                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td><b>17.</b></td>
                            <td colspan="10"><b>Second &amp; Third Trimester Topics Discussed:</b></td>
                        </tr>
                        <tr>
                            <td></td>
                            <td>
                                <input type="checkbox" name="ar2_topCall" ${page.checked('ar2_topCall')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                            </td>
                            <td>
                                <span class="small9"><fmt:message key="form.bcar.callSchedule"/></span>
                            </td>
                            <td>
                                <input type="checkbox"
                                       name="ar2_topPreterm" ${page.checked('ar2_topPreterm')} @oscar.formDB
                                       dbType="tinyint(1)"/>
                            </td>
                            <td>
                                <span class="small9"><fmt:message key="form.bcar.pretermLabour"/></span>
                            </td>
                            <td>
                                <input type="checkbox" name="ar2_topHosp" ${page.checked('ar2_topHosp')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                            </td>
                            <td>
                                <span class="small9"><fmt:message key="form.bcar.hospitalAdmission"/></span>
                            </td>
                            <td>
                                <input type="checkbox" name="ar2_topDoula" ${page.checked('ar2_topDoula')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                            </td>
                            <td>
                                <span class="small9"><fmt:message key="form.bcar.doula"/></span>
                            </td>
                            <td>
                                <input type="checkbox" name="ar2_topSeats" ${page.checked('ar2_topSeats')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                            </td>
                            <td>
                                <span class="small9"><fmt:message key="form.bcar.infantCarSeats"/></span>
                            </td>
                        </tr>
                        <tr>
                            <td></td>
                            <td>
                                <input type="checkbox" name="ar2_topRisks" ${page.checked('ar2_topRisks')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                            </td>
                            <td rowspan="2">
                                <span class="small9">Risks/benefits of planned or<br>use of blood/blood products</span>
                            </td>
                            <td>
                                <input type="checkbox"
                                       name="ar2_topSafeSleep" ${page.checked('ar2_topSafeSleep')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                            </td>
                            <td>
                                <span class="small9">Infant safe sleep</span>
                            </td>
                            <td>
                                <input type="checkbox" name="ar2_topPlan" ${page.checked('ar2_topPlan')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                            </td>
                            <td>
                                <span class="small9"><fmt:message key="form.bcar.birthPlan"/></span>
                            </td>
                            <td>
                                <input type="checkbox" name="ar2_topVBAC" ${page.checked('ar2_topVBAC')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                            </td>
                            <td>
                                <span class="small9"><fmt:message key="form.bcar.vbac"/></span>
                            </td>


                            <td rowspan="2">
                                <input type="checkbox"
                                       name="ar2_topNbScreen" ${page.checked('ar2_topNbScreen')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                            </td>
                            <td rowspan="2">
                                <span class="small9">Newborn Screening: bloodspot/hearing</span>
                            </td>


                        </tr>
                        <tr>
                            <td></td>
                            <td></td>
                            <td>
                                <input type="checkbox" name="ar2_topFeed" ${page.checked('ar2_topFeed')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                            </td>
                            <td>
                                <span class="small9"><fmt:message key="form.bcar.breastfeeding"/></span>
                            </td>
                            <td>
                                <input type="checkbox" name="ar2_topPain" ${page.checked('ar2_topPain')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                            </td>
                            <td>
                                <span class="small9"><fmt:message key="form.bcar.painManagement"/></span>
                            </td>
                            <td>
                                <input type="checkbox" name="ar2_topCSec" ${page.checked('ar2_topCSec')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                            </td>
                            <td>
                                <span class="small9"><fmt:message key="form.bcar.cesarean"/></span>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td width="23%"></td>
                <td>
                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <th colspan="6" align="left">
                                <fmt:message key="form.bcar.otherInvestigationsComments"/>
                            </th>
                        </tr>
                        <tr>
                            <td>
                                <span style="font-size:8px;"><i>DD/MM/YYYY</i></span><br/>
                                <span class="small9">US Date</span>
                            </td>

                            <td>
                                <span style="font-size:8px;"><i>weeks + days</i></span><br/>
                                <span class="small9"><fmt:message key="form.bcar.gaByUs"/></span>
                            </td>

                            <td>
                                <span class="small9">Comment</span>
                            </td>

                            <td align="left">
                                <span class="small9">If maternal prenatal screen above cut off, amnio:</span>
                            </td>
                            <td>
                                <input type="checkbox"
                                       name="ar2_amnioCutOffY" ${page.checked('ar2_amnioCutOffY')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                                <span class="small8">Yes</span>
                                <input type="checkbox"
                                       name="ar2_amnioCutOffN" ${page.checked('ar2_amnioCutOffN')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                                <span class="small8">No</span>
                            </td>

                        </tr>

                        <tr>
                            <td>
                                <input type="text" name="ar2_1USoundDate" id="ar2_1USoundDate"
                                       size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_1USoundDate'])}" @oscar.formDB
                                       dbType="date">
                                <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_1USoundDate_cal">
                            </td>
                            <td>
                                <input type="text" name="ar2_gestAgeUs"
                                       size="10" maxlength="10" style="width:100%;"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_gestAgeUs'])}" @oscar.formDB/>
                            </td>
                            <td>
                                <input type="text" name="ar2_1USComment" id="ar2_1USComment" size="30" maxlength="30"
                                       style="width:100%;"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_1USComment'])}" @oscar.formDB/>
                            </td>
                        </tr>

                        <tr>
                            <td>
                                <input type="text" name="ar2_2USoundDate" id="ar2_2USoundDate"
                                       size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_2USoundDate'])}"
                                       @oscar.formDB dbType="date"/>
                                <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_2USoundDate_cal">
                            </td>
                            <td>
                                <input type="text" name="ar2_2gestAgeUs" id="ar2_2gestAgeUs"
                                       size="10" maxlength="10" style="width:100%;"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_2gestAgeUs'])}"
                                       @oscar.formDB/>
                            </td>
                            <td>
                                <input type="text" name="ar2_2USComment" id="ar2_2USComment" size="30" maxlength="30"
                                       style="width:100%;"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_2USComment'])}" @oscar.formDB/>
                            </td>
                        </tr>


                        <tr>

                            <td>
                                <input type="text" name="ar2_3USoundDate" id="ar2_3USoundDate"
                                       size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_3USoundDate'])}"
                                       @oscar.formDB dbType="date"/>
                                <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_3USoundDate_cal">
                            </td>
                            <td>
                                <input type="text" name="ar2_3gestAgeUs" id="ar2_3gestAgeUs"
                                       size="10" maxlength="10" style="width:100%;"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_3gestAgeUs'])}"
                                       @oscar.formDB/>
                            </td>
                            <td>
                                <input type="text" name="ar2_3USComment" id="ar2_3USComment" size="30" maxlength="30"
                                       style="width:100%;"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_3USComment'])}" @oscar.formDB/>
                            </td>

                        </tr>

                        <tr>

                            <td>
                                <input type="text" name="ar2_4USoundDate" id="ar2_4USoundDate"
                                       size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_4USoundDate'])}"
                                       @oscar.formDB dbType="date"/>
                                <img src="${pageContext.request.contextPath}/images/cal.gif" id="ar2_4USoundDate_cal">
                            </td>
                            <td>
                                <input type="text" name="ar2_4gestAgeUs" id="ar2_4gestAgeUs"
                                       size="10" maxlength="10" style="width:100%;"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_4gestAgeUs'])}"
                                       @oscar.formDB/>
                            </td>
                            <td>
                                <input type="text" name="ar2_4USComment" id="ar2_4USComment" size="30" maxlength="30"
                                       style="width:100%;"
                                       value="${carlos:forHtmlAttribute(page.values['ar2_4USComment'])}" @oscar.formDB/>
                            </td>

                        </tr>

                    </table>

                    <table width="100%" border="0" cellspacing="2" cellpadding="0">

                        <tr>
                            <td colspan="4">
                                <span class="small9"><fmt:message key="form.bcar.otherInvestigations"/></span>
                            </td>
                            <td></td>
                        </tr>
                        <tr>
                            <td colspan="4">
                                <textarea name="pg3_investigation" style="width:100%" cols="50" rows="3" @oscar.formDB
                                          dbType="text"><carlos:encode value="${page.values['pg3_investigation']}"/></textarea>
                            </td>
                            <td></td>
                        </tr>
                        <tr>
                            <td><span class="small9"><fmt:message key="form.bcar.doula"/>:</span></td>
                            <td>
                                <input type="text" name="pg3_doula" style="width:100%" size="50" maxlength="100"
                                       value="${carlos:forHtmlAttribute(page.values['pg3_doula'])}" @oscar.formDB/>
                            </td>
                </td>

                <td align="right"><span class="small9">#:</span></td>
                <td><input type="text" name="pg3_doulaNo" style="width:100%" size="10" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg3_doulaNo'])}" @oscar.formDB/></td>
                </td>
                <td></td>
            </tr>
            <tr>
                <td colspan="4"><br>
                    <span class="small9"><fmt:message key="form.bcar.signature"/></span>
                </td>
            </tr>
            <tr>
                <td colspan="2">
                    <input type="text" name="pg3_signature" style="width:100%" size="50" maxlength="60"
                           value="${carlos:forHtmlAttribute(page.values['pg3_signature'])}" @oscar.formDB/>
                </td>
                <td colspan="2">
                    <span class="small9"><fmt:message key="form.bcar.mdRm"/></span>
                </td>
            </tr>
        </table>

        </td>
        </tr>
        </table>


        <table class="Head hidePrint">
            <tr>
                <td align="left">
                    <c:if test="${not page.viewOnly}">
                    <input type="submit" value="<fmt:message key="global.save"/>" data-bcar-role="save" data-on-click="bcar2012.save"/>
                    <input type="submit" value="<fmt:message key="global.saveExit"/>" data-bcar-role="saveExit" data-on-click="bcar2012.save-exit"/>
                    </c:if>
                    <input type="button" value="<fmt:message key="global.btnExit"/>" data-bcar-role="exit" data-on-click="bcar2012.exit"/>
                    <input type="submit" value="<fmt:message key="global.btnPrint"/>" data-on-click="bcar2012.print"/>
                    <input type="submit" value="Print AR1 & AR2" data-on-click="bcar2012.print-12"/>
                    <input type="submit" value="Print All" data-on-click="bcar2012.print-all"/>
                </td>

                <c:if test="${not page.viewOnly}">

                <td align="right"><b>Edit:</b>
                    <a href="form/formbcar2012pg1?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">AR1</a>
                    |
                    <a href="form/formbcar2012pg2?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">AR2
                        <font size=-2>(pg.1)</font></a> |
                    AR2<font size=-2>(pg.2)</font> |
                </td>
                </c:if>
            </tr>
        </table>

    </form>
</body>
</html>
