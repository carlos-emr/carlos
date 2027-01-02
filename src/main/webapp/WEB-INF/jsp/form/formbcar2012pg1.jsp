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
        <title><fmt:message key="form.bcar.titlePage1"/></title>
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
                width: 120px;
                height: 230px;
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
                left: 320px;
                width: 150px;
                height: 220px;
                z-index: 99;
                visibility: hidden;
            }

            .demo3 {
                color: #000033;
                background-color: silver;
                layer-background-color: #cccccc;
                position: absolute;
                top: 460px;
                left: 430px;
                width: 180px;
                height: 160px;
                z-index: 99;
                visibility: hidden;
            }

            .demo4 {
                color: #000033;
                background-color: silver;
                layer-background-color: #cccccc;
                position: absolute;
                top: 102px;
                left: 70px;
                width: 100px;
                height: 160px;
                z-index: 99;
                visibility: hidden;
            }

            .demo5 {
                color: #000033;
                background-color: silver;
                layer-background-color: #cccccc;
                position: absolute;
                top: 429px;
                left: 430px;
                width: 100px;
                height: 160px;
                z-index: 99;
                visibility: hidden;
            }

            .demo6 {
                color: #000033;
                background-color: silver;
                layer-background-color: #cccccc;
                position: absolute;
                top: 1185px;
                left: 380px;
                width: 190px;
                height: 80px;
                z-index: 99;
                visibility: hidden;
            }
        </style>
    </head>

    <body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1">
    <div ID="Langdiv" class="demo">
<table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a
                        href="#"
                        data-on-click="bcar2012.show-box" data-layer="Langdiv" data-state="0">X</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="English" data-target="pg1_langPref" data-layer="Langdiv">English</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="French" data-target="pg1_langPref" data-layer="Langdiv">French</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Mandarin" data-target="pg1_langPref" data-layer="Langdiv">Mandarin</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Cantonese" data-target="pg1_langPref" data-layer="Langdiv">Cantonese</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Hindu" data-target="pg1_langPref" data-layer="Langdiv">Hindu</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Punjabi" data-target="pg1_langPref" data-layer="Langdiv">Punjabi</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Pushtu" data-target="pg1_langPref" data-layer="Langdiv">Pushtu</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Spanish" data-target="pg1_langPref" data-layer="Langdiv">Spanish</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Tagalog" data-target="pg1_langPref" data-layer="Langdiv">Tagalog</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Urdu" data-target="pg1_langPref" data-layer="Langdiv">Urdu</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Tamil" data-target="pg1_langPref" data-layer="Langdiv">Tamil</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Other" data-target="pg1_langPref" data-layer="Langdiv">Other</a></td>
            </tr>
        </table>
    </div>
    <div ID="Origdiv" class="demo2">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a
                        href="#"
                        data-on-click="bcar2012.show-box" data-layer="Origdiv" data-state="0">X</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Caucasian" data-target="pg1_ethOrig" data-layer="Origdiv">Caucasian</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Black" data-target="pg1_ethOrig" data-layer="Origdiv">Black</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="South Asian" data-target="pg1_ethOrig" data-layer="Origdiv">South
                    Asian</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Pakistani" data-target="pg1_ethOrig" data-layer="Origdiv">Pakistani</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Sri Lankan" data-target="pg1_ethOrig" data-layer="Origdiv">Sri
                    Lankan</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Japanese" data-target="pg1_ethOrig" data-layer="Origdiv">Japanese</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Filipino" data-target="pg1_ethOrig" data-layer="Origdiv">Filipino</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Chinese" data-target="pg1_ethOrig" data-layer="Origdiv">Chinese</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Vietnamese" data-target="pg1_ethOrig" data-layer="Origdiv">Vietnamese</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Hispanic" data-target="pg1_ethOrig" data-layer="Origdiv">Hispanic</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="First Nations" data-target="pg1_ethOrig" data-layer="Origdiv">First
                    Nations</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Jewish" data-target="pg1_ethOrig" data-layer="Origdiv">Jewish</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Other" data-target="pg1_ethOrig" data-layer="Origdiv">Other</a></td>
            </tr>
        </table>
    </div>
    <div ID="Origdiv1" class="demo2">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a
                        href="#"
                        data-on-click="bcar2012.show-box" data-layer="Origdiv1" data-state="0">X</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Caucasian" data-target="pg1_faEthOrig" data-layer="Origdiv1">Caucasian</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Black" data-target="pg1_faEthOrig" data-layer="Origdiv1">Black</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="South Asian" data-target="pg1_faEthOrig" data-layer="Origdiv1">South
                    Asian</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Pakistani" data-target="pg1_faEthOrig" data-layer="Origdiv1">Pakistani</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Sri Lankan" data-target="pg1_faEthOrig" data-layer="Origdiv1">Sri
                    Lankan</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Japanese" data-target="pg1_faEthOrig" data-layer="Origdiv1">Japanese</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Filipino" data-target="pg1_faEthOrig" data-layer="Origdiv1">Filipino</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Chinese" data-target="pg1_faEthOrig" data-layer="Origdiv1">Chinese</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Vietnamese" data-target="pg1_faEthOrig" data-layer="Origdiv1">Vietnamese</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Hispanic" data-target="pg1_faEthOrig" data-layer="Origdiv1">Hispanic</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="First Nations" data-target="pg1_faEthOrig" data-layer="Origdiv1">First
                    Nations</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Jewish" data-target="pg1_faEthOrig" data-layer="Origdiv1">Jewish</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Other" data-target="pg1_faEthOrig" data-layer="Origdiv1">Other</a></td>
            </tr>
        </table>
    </div>
    <div ID="Instrdiv" class="demo1">
        <center>
            <table bgcolor='#007FFF' width='99%'>
                <tr>
                    <th align='right'><a
                            href="#"
                            data-on-click="bcar2012.show-box" data-layer="Instrdiv" data-state="0"><font
                            color="red">X</font></a></th>
                </tr>
                <tr>
                    <th><a href="#"
                           data-on-click="bcar2012.show-box" data-layer="Instrdiv" data-state="0"><font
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
                            href="#"
                            data-on-click="bcar2012.show-box" data-layer="Delidiv" data-state="0">X</a></td>
                </tr>
                <tr>
                    <td><a href="#"
                           data-on-click="bcar2012.insert-box" data-value="SVD" data-layer="Delidiv">SVD</a></td>
                </tr>
                <tr>
                    <td><a href="#"
                           data-on-click="bcar2012.insert-box" data-value="C-section" data-layer="Delidiv">C-section</a></td>
                </tr>
                <tr>
                    <td><a href="#"
                           data-on-click="bcar2012.insert-box" data-value="Vacuum" data-layer="Delidiv">Vacuum</a></td>
                </tr>
                <tr>
                    <td><a href="#"
                           data-on-click="bcar2012.insert-box" data-value="Forceps" data-layer="Delidiv">Forceps</a></td>
                </tr>
                <tr>
                    <td><a href="#"
                           data-on-click="bcar2012.insert-box" data-value="Vacuum and Forceps" data-layer="Delidiv">Vacuum
                        and Forceps</a></td>
                </tr>
                <tr>
                    <td><a href="#"
                           data-on-click="bcar2012.insert-box" data-value="Forceps Trial and C-section" data-layer="Delidiv">Forceps
                        Trial and C-section</a></td>
                </tr>
            </table>
        </center>
    </div>
    <div ID="Hospdiv" class="demo4">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a
                        href="#"
                        data-on-click="bcar2012.show-box" data-layer="Hospdiv" data-state="0">X</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="BCWH" data-target="c_hospital" data-layer="Hospdiv">BCWH</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="SPH" data-target="c_hospital" data-layer="Hospdiv">SPH</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="LGH" data-target="c_hospital" data-layer="Hospdiv">LGH</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="RCH" data-target="c_hospital" data-layer="Hospdiv">RCH</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="RGH" data-target="c_hospital" data-layer="Hospdiv">RGH</a></td>
            </tr>
        </table>
    </div>
    <div ID="Contradiv" class="demo5">
        <table bgcolor='silver' width='100%'>
            <tr>
                <td align='right'><a
                        href="#"
                        data-on-click="bcar2012.show-box" data-layer="Contradiv" data-state="0">X</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Nothing" data-target="pg1_contrMethod" data-layer="Contradiv">Nothing</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Condom" data-target="pg1_contrMethod" data-layer="Contradiv">Condom</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="OCP" data-target="pg1_contrMethod" data-layer="Contradiv">OCP</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Diaphragm" data-target="pg1_contrMethod" data-layer="Contradiv">Diaphragm</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="IUD" data-target="pg1_contrMethod" data-layer="Contradiv">IUD</a></td>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.insert-box" data-value="Other" data-target="pg1_contrMethod" data-layer="Contradiv">Other</a></td>
            </tr>
        </table>
    </div>
    <div ID="BMIdiv" class="demo6">
        <table bgcolor='#007FFF' width='99%'>
            <tr>
                <th align='right'><a
                        href="#"
                        data-on-click="bcar2012.show-box" data-layer="BMIdiv" data-state="0"><font
                        color="red">X</font></a></th>
            </tr>
            <tr>
                <td><a href="#"
                       data-on-click="bcar2012.show-box" data-layer="BMIdiv" data-state="0"> <font
                        color="#66FF66">The height and weight MUST be in metric for
                    the BMI to calculate when you double click in the shaded cell. <br>
                    If putting in weight or height in Standard measurement, double click
                    each cell to convert to metric. Then, double click in the BMI cell to
                    calculate. Do not put any text in the height or weight cells (kg.) or
                    it will not calculate the BMI.</font><br>
                    &nbsp;</a></td>
            </tr>
        </table>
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
    <form action="${pageContext.request.contextPath}/form/SaveForm" method="post" style="bcarForm" data-start="bcar2012" data-config="${carlos:forJsonAttribute(page.clientConfig())}" data-msg-type-a-number="${carlos:forHtmlAttribute(msgTypeANumber)}" data-msg-invalid-date-prefix="${carlos:forHtmlAttribute(msgInvalidDatePrefix)}">

        <input type="hidden" name="commonField" value="ar2_"/>
        <input type="hidden" name="c_lastVisited" value="pg1"/>
        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.valueOrDefault('demographic_no', '0'))}"/>
        <input type="hidden" name="formCreated" value="${carlos:forHtmlAttribute(page.values['formCreated'])}"/>
        <input type="hidden" name="form_class" value="BCAR2012"/>
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
        <input type="hidden" name="provider_no" value="${carlos:forHtmlAttribute(page.requestProvNo)}"/>
        <input type="hidden" name="provNo" value="${carlos:forHtmlAttribute(page.requestProvNo)}"/>
        <input type="hidden" name="submit" value="exit"/>

        <table class="Head hidePrint">
            <tr>
                <td align="left">
                    <c:if test="${not page.viewOnly}"> <input type="submit"
                              value="<fmt:message key='global.save'/>"
                              data-bcar-role="save" data-on-click="bcar2012.save"/>

                    <input type="submit"
                           value="<fmt:message key='global.saveExit'/>"
                           data-bcar-role="saveExit" data-on-click="bcar2012.save-exit"/> </c:if> <input type="button" value="<fmt:message key='global.btnExit'/>"
                          data-bcar-role="exit" data-on-click="bcar2012.exit"/>

                    <input type="submit" value="<fmt:message key='global.btnPrint'/>"
                           data-on-click="bcar2012.print"/>

                    <input type="submit" value="Print Risk"
                           data-on-click="bcar2012.print-risk"/>

                    <input type="submit"
                           value="Print AR1 & AR2" data-on-click="bcar2012.print-12"/>

                    <input type="submit" value="Print All"
                           data-on-click="bcar2012.print-all"/>
                </td>
                <c:if test="${not page.viewOnly}">
                <td><a href="#"
                       title="Double click shaded fields for drop down or calculation"
                       data-on-click="bcar2012.show-box" data-layer="Instrdiv" data-state="1"><font
                        color='red'><fmt:message key="form.bcar.instruction"/></font></a></td>

                <td align="right"></td>
                <td align="right"><b>Edit:</b>AR1 | <a
                        href="form/formbcar2012pg2?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">AR2
                    <font size=-2>(pg.1)</font></a> | <a
                        href="form/formbcar2012pg3?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">AR2
                    <font size=-2>(pg.2)</font></a></td>
                </c:if>
            </tr>
        </table>

        <!-- <div id="saveError" style="display:none; background-color:red; color:white; padding:10px;">
        There was an error during save. Please try again.
        </div>
        -->
        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>

                <td width="60%">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <th><c:if test="${page.viewOnly}"><font color="yellow">VIEW PAGE: </font></c:if>
                                <fmt:message key="form.bcar.recordTitlePart1"/> <font size="-2">BCPHP
                                    (HLTH) 1582-1 Rev. 2012/03/12</font></th>
                        </tr>
                    </table>


                    <table width="100%" border="1" cellspacing="0" cellpadding="0">
                        <tr>
                            <td width="30%">

                                <b>1.</b> Hospital:<br/>
                                <input type="text" name="c_hospital" id="c_hospital" class="spe"
                                       data-on-dblclick="${empty page.bcarHospital ? 'bcar2012.show-box' : 'bcar2012.show-def'}"
                                       data-layer="Hospdiv" data-state="1"
                                       data-def="${carlos:forHtmlAttribute(page.bcarHospital)}"
                                       style="width: 100%" size="30" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['c_hospital'])}" @oscar.formDB/>
                            </td>

                            <td width="33%">

                                <a href="form/formbcarpg1namepopup?demographic_no=${carlos:forUriComponent(page.demographicNo)}" data-on-click="bcar2012.popup-fixed" data-window-height="600" data-window-width="300">
                                    Attending Physician/Midwife:
                                </a><br/>
                                <input type="text" name="pg1_priCare" style="width: 100%" size="30"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['pg1_priCare'])}"
                                       @oscar.formDB/>
                            </td>
                            <td colspan="2">

                                Referring Physician/Midwife:<br/>
                                <input type="text" name="pg1_famPhy" style="width: 100%" size="30"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['pg1_famPhy'])}"
                                       @oscar.formDB/>
                            </td>
                        </tr>
                    </table>
                    <table>
                        <tr>
                            <td colspan="2">
                                <span class="small9">Mother's Name </span>

                                <input
                                        type="text" name="pg1_moName" style="width: 100%" size="60"
                                        maxlength="60"
                                        value="${carlos:forHtmlAttribute(page.moName)}"
                                        @oscar.formDB/>
                            </td>

                            <td>

                                <span class="small9">Date of Birth dd/mm/yyyy</span> <br/>

                                <input type="text" name="pg1_dateOfBirth"
                                       id="pg1_dateOfBirth" style="width: 100%" size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_dateOfBirth'])}"
                                       @oscar.formDB dbType="date"/></td>

                            <td>

                                <span class="small9">Age at EDD</span> <br/>
                                <input type="text" name="pg1_ageAtEDD" id="pg1_ageAtEDD"
                                       style="width: 100%" class="spe" data-on-dblclick="bcar2012.calc-age-at-edd"
                                       size="2" maxlength="2"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_ageAtEDD'])}" @oscar.formDB/>

                            </td>
                        </tr>


                        <tr>
                            <td colspan="2">

                                <span class="small9">Mother's Maiden Name</span><br/>
                                <input type="text" name="pg1_maidenName" style="width: 100%"
                                       size="30" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_maidenName'])}"
                                       @oscar.formDB/></td>

                            <td>

                                <span class="small9">Ethnic Origin</span><br/>
                                <input type="text" name="pg1_ethOrig" id="pg1_ethOrig" class="spe"
                                       data-on-dblclick="bcar2012.show-box" data-layer="Origdiv" data-state="1" style="width: 100%"
                                       size="30" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_ethOrig'])}" @oscar.formDB/>
                            </td>

                            <td>

                                <span class="small9">Language Preferred</span><br/>
                                <input type="text" name="pg1_langPref" id="pg1_langPref"
                                       class="spe" data-on-dblclick="bcar2012.show-box" data-layer="Langdiv" data-state="1"
                                       style="width: 100%" size="30" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_langPref'])}" @oscar.formDB/>
                            </td>
                        </tr>

                        <tr>
                            <td colspan="2">

                                <span class="small9">Occupation</span> <br/>
                                <input type="text" name="pg1_work" size="30" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_work'])}" @oscar.formDB/>
                            </td>
                            <td>

                                <span class="small9">Work hrs/day</span> <br/>
                                <input type="text" name="pg1_workHourDay" size="3" maxlength="5"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_workHourDay'])}"
                                       @oscar.formDB/></td>
                            <td>

                                <span class="small9">No. of school yrs completed</span> <br/>
                                <input type="text" name="pg1_schYear" size="3" maxlength="3"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_schYear'])}" @oscar.formDB/>
                            </td>

                        </tr>

                        <tr>
                            <td width="40%">

                                <span class="small9">Partner's Name</span><br/>
                                <input type="text" name="pg1_partnerName" style="width: 100%"
                                       size="20" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_partnerName'])}"
                                       @oscar.formDB/>
                            </td>

                            <td width="5%">

                                <span class="small9">Age </span><input type="text"
                                                                       name="pg1_partnerAge" style="width: 100%"
                                                                       size="2" maxlength="2"
                                                                       value="${carlos:forHtmlAttribute(page.values['pg1_partnerAge'])}"
                                                                       @oscar.formDB/></td>

                            <td valign="bottom">

                                <span class="small9">Ethnic Origin of Newborn's Father</span><br/>
                                <input type="text"
                                       name="pg1_faEthOrig"
                                       id="pg1_faEthOrig"
                                       class="spe"
                                       data-on-dblclick="bcar2012.show-box" data-layer="Origdiv1" data-state="1"
                                       style="width: 100%"
                                       size="20" maxlength="50"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_faEthOrig'])}"
                                       @oscar.formDB/>
                            </td>

                            <td>

                                <span class="small9">Partner's Work:</span> <br/>
                                <input type="text" name="pg1_ptWork" size="30" maxlength="60"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_ptWork'])}" @oscar.formDB/>
                            </td>
                        </tr>
                    </table>

                </td>


                <td valign="top">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td align="center"
                                colspan="2"><c:if test="${page.syncAvailable}"><b><a href="#" data-on-click="bcar2012.sync-demo"><font size="+1" color="red">Synchronize</font></a></b></c:if>
                            </td>
                        </tr>
                        <tr>
                            <td width="55%">Surname<br>
                                <input type="text" name="c_surname" readonly style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_surname'])}"
                                       @oscar.formDB/></td>
                            <td>Given Name<br>
                                <input type="text" name="c_givenName" style="width: 100%" size="30"
                                       maxlength="30" value="${carlos:forHtmlAttribute(page.values['c_givenName'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td colspan="2">Address<br>
                                <input type="text" name="c_address" readonly style="width: 100%" size="50"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_address'])}"
                                       @oscar.formDB/> <input type="text" name="c_city" readonly
                                                              style="width: 50%" size="50" maxlength="60"
                                                              value="${carlos:forHtmlAttribute(page.values['c_city'])}"
                                                              @oscar.formDB/> <input
                                        type="text" name="c_province" size="10" maxlength="50"
                                        value="${carlos:forHtmlAttribute(page.values['c_province'])}" @oscar.formDB/>
                                <input type="text" name="c_postal" size="7" readonly maxlength="8"
                                       value="${carlos:forHtmlAttribute(page.values['c_postal'])}" @oscar.formDB/>
                            </td>
                        </tr>
                        <tr>
                            <td valign="top">Phone Number<br>
                                <input type="text" name="c_phone" readonly style="width: 100%" size="60"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phone'])}"
                                       @oscar.formDB/></td>
                            <td>Personal Health Number<br>
                                <input type="text" name="c_phn" readonly style="width: 100%" size="20"
                                       maxlength="20" value="${carlos:forHtmlAttribute(page.values['c_phn'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td>Alternate Phone Number #1<br>
                                <input type="text" name="c_phoneAlt1" readonly style="width: 100%" size="60"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phoneAlt1'])}"
                                       @oscar.formDB/></td>
                            <td></td>
                        </tr>
                        <tr>
                            <td>Alternate Phone Number #2<br>
                                <input type="text" name="c_phoneAlt2" readonly style="width: 100%" size="60"
                                       maxlength="60" value="${carlos:forHtmlAttribute(page.values['c_phoneAlt2'])}"
                                       @oscar.formDB/></td>
                            <td></td>
                        </tr>
                    </table>

                </td>
            </tr>
        </table>

        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td valign="top" width="33%"><b>2.</b> <span
                        style="background-color:red; color:white; padding:2px 5px;">Allergies</span>

                    <input type="checkbox"
                           name="pg1_allergyN"
                            ${page.checked('pg1_allergyN')} @oscar.formDB
                           dbType="tinyint(1)"/> None known
                    <span style="display:block; margin-top:5px;">
			<input type="checkbox" name="pg1_allergyY"
                    ${page.checked('pg1_allergyY')} @oscar.formDB
                   dbType="tinyint(1)"/> Yes (reaction):

				<input type="text"
                       name="pg1_allergy" size="25" maxlength="50"
                       value="${carlos:forHtmlAttribute(page.values['pg1_allergy'])}" @oscar.formDB/>

			</span>
                </td>
                <td valign="top" width="33%">Medications/herbals
                    <textarea
                            name="pg1_curMedic" style="width: 100%" cols="30" rows="2"
                            @oscar.formDB dbType="varchar(255)"><carlos:encode value="${page.values['pg1_curMedic']}"/></textarea>
                </td>
                <td valign="top" width="33%">Beliefs & Practices <input type="text"
                                                                        name="pg1_beliPract" style="width: 100%"
                                                                        size="60" maxlength="60"
                                                                        value="${carlos:forHtmlAttribute(page.values['pg1_beliPract'])}"
                                                                        @oscar.formDB/>
                </td>
            </tr>
        </table>

        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr>
                <td colspan="6"><b>3. Obstetrical History G</b><span
                        class="small8">ravida</span> <input type="text" name="pg1_gravida"
                                                            style="width: 30px;" size="2" maxlength="4"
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

                    <b>A</b><span class="small8">bortion </span> 

                    ( <span class="small8">Induced</span> <input type="text"
                                                                 name="pg1_induced" style="width: 30px;" size="2"
                                                                 maxlength="3"
                                                                 value="${carlos:forHtmlAttribute(page.values['pg1_induced'])}"
                                                                 @oscar.formDB/>

                    <span class="small8">Spontaneous</span> <input type="text"
                                                                   name="pg1_spontaneous" style="width: 30px;" size="2"
                                                                   maxlength="3"
                                                                   value="${carlos:forHtmlAttribute(page.values['pg1_spontaneous'])}"
                                                                   @oscar.formDB/> ) <b>L</b><span
                            class="small8">iving</span> <input
                            type="text" name="pg1_living" style="width: 30px;" size="2"
                            maxlength="3" value="${carlos:forHtmlAttribute(page.values['pg1_living'])}"
                            @oscar.formDB/></td>
                <td colspan="3" align="center"><b>Children</b></td>
            </tr>
            <tr>
                <th width="6%">Date</th>
                <th width="12%">Place of birth/<br>
                    abortion
                </th>
                <th width="6%">Hrs. in<br>
                    labour
                </th>
                <th width="5%">Gest.<br>
                    age
                </th>
                <th width="12%">Type of<br>
                    birth
                </th>

                <th width="33%">Perinatal Complications</th>
                <th width="3%">Sex</th>
                <th width="12%">Birth<br>
                    weight
                </th>
                <th>Breastfed (y/n)</th>
                <th width="8%">Present<br>
                    health
                </th>
            </tr>
            <tr>
                <td nowrap><input type="text" name="pg1_obHistDate1"
                                  id="pg1_obHistDate1" size="6" maxlength="10"
                                  value="${carlos:forHtmlAttribute(page.values['pg1_obHistDate1'])}"
                                  @oscar.formDB/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                       id="pg1_obHistDate1_cal"></td>

                <td><input type="text" name="pg1_birthOrAbort1"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthOrAbort1'])}"
                           @oscar.formDB/></td>

                <td><input type="text" name="pg1_laboHr1" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_laboHr1'])}" @oscar.formDB/>
                </td>

                <td><input type="text" name="pg1_deliWeek1" style="width: 100%"
                           size="5" maxlength="6"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliWeek1'])}" @oscar.formDB/>
                </td>

                <td><input type="text" name="pg1_deliType1" class="spe"
                           data-on-dblclick="bcar2012.show-deli-box" data-layer="Delidiv" data-state="1"
                           style="width: 100%" size="10" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliType1'])}" @oscar.formDB/>
                </td>

                <td><input type="text" name="pg1_periComp1" style="width: 100%"
                           size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg1_periComp1'])}" @oscar.formDB/>
                </td>
                <td>

                    <select name="pg1_obHistSex1">
                        <option value=""></option>
                        <option value="M"
                                ${page.selectedIgnoreCase('pg1_obHistSex1', 'M') ? 'selected' : ''}>M
                        </option>
                        <option value="F"
                                ${page.selectedIgnoreCase('pg1_obHistSex1', 'F') ? 'selected' : ''}>F
                        </option>
                    </select></td>
                <td align="center"><input type="text" name="pg1_birthWeit1" id="pg1_birthWeit1"
                                          size="4" maxlength="8"
                                          value="${carlos:forHtmlAttribute(page.values['pg1_birthWeit1'])}" @oscar.formDB/>
                    <select name="pg1_birthWeitUnits1"
                            data-on-change="bcar2012.convert-weight-units" data-weight-field="pg1_birthWeit1">
                        <option value="kg"
                                ${page.selectedIgnoreCase('pg1_birthWeitUnits1', 'kg') ? 'selected' : ''}>
                            kg
                        </option>
                        <option value="lbs"
                                ${page.selectedIgnoreCase('pg1_birthWeitUnits1', 'lbs') ? 'selected' : ''}>
                            lbs
                        </option>
                    </select></td>
                <td align="center">
                    <input type="text" name="pg1_breastfed1"
                           size="3"
                           maxlength="4"
                           value="${carlos:forHtmlAttribute(page.values['pg1_breastfed1'])}"
                           @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_presHealth1" class="spe"
                           data-on-dblclick="bcar2012.show-def" data-def="A&amp;W" style="width: 100%" size="6"
                           maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_presHealth1'])}"
                           @oscar.formDB/></td>
            </tr>

            <tr>
                <td><input type="text" name="pg1_obHistDate2"
                           id="pg1_obHistDate2" size="6" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_obHistDate2'])}"
                           @oscar.formDB/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg1_obHistDate2_cal"></td>
                <td><input type="text" name="pg1_birthOrAbort2"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthOrAbort2'])}"
                           @oscar.formDB/></td>
                <td><input type="text" name="pg1_laboHr2" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_laboHr2'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_deliWeek2" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliWeek2'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_deliType2" class="spe"
                           data-on-dblclick="bcar2012.show-deli-box" data-layer="Delidiv" data-state="1"
                           style="width: 100%" size="10" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliType2'])}" @oscar.formDB/>
                </td>

                <td><input type="text" name="pg1_periComp2" style="width: 100%"
                           size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg1_periComp2'])}" @oscar.formDB/>
                </td>
                <td>
                    
                    <select name="pg1_obHistSex2">
                        <option value=""></option>
                        <option value="M"
                                ${page.selectedIgnoreCase('pg1_obHistSex2', 'M') ? 'selected' : ''}>M
                        </option>
                        <option value="F"
                                ${page.selectedIgnoreCase('pg1_obHistSex2', 'F') ? 'selected' : ''}>F
                        </option>
                    </select></td>
                <td align="center"><input type="text" name="pg1_birthWeit2" size="4"
                                          maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg1_birthWeit2'])}"
                                          @oscar.formDB/> <select name="pg1_birthWeitUnits2"
                                                                  data-on-change="bcar2012.convert-weight-units" data-weight-field="pg1_birthWeit2">
                    <option value="kg"
                            ${page.selectedIgnoreCase('pg1_birthWeitUnits2', 'kg') ? 'selected' : ''}>
                        kg
                    </option>
                    <option value="lbs"
                            ${page.selectedIgnoreCase('pg1_birthWeitUnits2', 'lbs') ? 'selected' : ''}>
                        lbs
                    </option>
                </select></td>
                <td align="center">
                    <input type="text" name="pg1_breastfed2"
                           size="3"
                           maxlength="4"
                           value="${carlos:forHtmlAttribute(page.values['pg1_breastfed2'])}"
                           @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_presHealth2" class="spe"
                           data-on-dblclick="bcar2012.show-def" data-def="A&amp;W" style="width: 100%" size="6"
                           maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_presHealth2'])}"
                           @oscar.formDB/></td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_obHistDate3"
                           id="pg1_obHistDate3" size="6" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_obHistDate3'])}"
                           @oscar.formDB/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg1_obHistDate3_cal"></td>
                <td><input type="text" name="pg1_birthOrAbort3"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthOrAbort3'])}"
                           @oscar.formDB/></td>
                <td><input type="text" name="pg1_laboHr3" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_laboHr3'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_deliWeek3" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliWeek3'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_deliType3" class="spe"
                           data-on-dblclick="bcar2012.show-deli-box" data-layer="Delidiv" data-state="1"
                           style="width: 100%" size="10" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliType3'])}" @oscar.formDB/>
                </td>

                <td><input type="text" name="pg1_periComp3" style="width: 100%"
                           size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg1_periComp3'])}" @oscar.formDB/>
                </td>
                <td><select name="pg1_obHistSex3">
                    <option value=""></option>
                    <option value="M"
                            ${page.selectedIgnoreCase('pg1_obHistSex3', 'M') ? 'selected' : ''}>M
                    </option>
                    <option value="F"
                            ${page.selectedIgnoreCase('pg1_obHistSex3', 'F') ? 'selected' : ''}>F
                    </option>
                </select></td>
                <td align="center"><input type="text" name="pg1_birthWeit3" size="4"
                                          maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg1_birthWeit3'])}"
                                          @oscar.formDB/> <select name="pg1_birthWeitUnits3"
                                                                  data-on-change="bcar2012.convert-weight-units" data-weight-field="pg1_birthWeit3">
                    <option value="kg"
                            ${page.selectedIgnoreCase('pg1_birthWeitUnits3', 'kg') ? 'selected' : ''}>
                        kg
                    </option>
                    <option value="lbs"
                            ${page.selectedIgnoreCase('pg1_birthWeitUnits3', 'lbs') ? 'selected' : ''}>
                        lbs
                    </option>
                </select></td>
                <td align="center">
                    <input type="text" name="pg1_breastfed3"
                           size="3"
                           maxlength="4"
                           value="${carlos:forHtmlAttribute(page.values['pg1_breastfed3'])}"
                           @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_presHealth3" class="spe"
                           data-on-dblclick="bcar2012.show-def" data-def="A&amp;W" style="width: 100%" size="6"
                           maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_presHealth3'])}"
                           @oscar.formDB/></td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_obHistDate4"
                           id="pg1_obHistDate4" size="6" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_obHistDate4'])}"
                           @oscar.formDB/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg1_obHistDate4_cal"></td>
                <td><input type="text" name="pg1_birthOrAbort4"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthOrAbort4'])}"
                           @oscar.formDB/></td>
                <td><input type="text" name="pg1_laboHr4" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_laboHr4'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_deliWeek4" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliWeek4'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_deliType4" class="spe"
                           data-on-dblclick="bcar2012.show-deli-box" data-layer="Delidiv" data-state="1"
                           style="width: 100%" size="10" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliType4'])}" @oscar.formDB/>
                </td>

                <td><input type="text" name="pg1_periComp4" style="width: 100%"
                           size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg1_periComp4'])}" @oscar.formDB/>
                </td>
                <td><select name="pg1_obHistSex4">
                    <option value=""></option>
                    <option value="M"
                            ${page.selectedIgnoreCase('pg1_obHistSex4', 'M') ? 'selected' : ''}>M
                    </option>
                    <option value="F"
                            ${page.selectedIgnoreCase('pg1_obHistSex4', 'F') ? 'selected' : ''}>F
                    </option>
                </select></td>
                <td align="center"><input type="text" name="pg1_birthWeit4" size="4"
                                          maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg1_birthWeit4'])}"
                                          @oscar.formDB/> <select name="pg1_birthWeitUnits4"
                                                                  data-on-change="bcar2012.convert-weight-units" data-weight-field="pg1_birthWeit4">
                    <option value="kg"
                            ${page.selectedIgnoreCase('pg1_birthWeitUnits4', 'kg') ? 'selected' : ''}>
                        kg
                    </option>
                    <option value="lbs"
                            ${page.selectedIgnoreCase('pg1_birthWeitUnits4', 'lbs') ? 'selected' : ''}>
                        lbs
                    </option>
                </select></td>
                <td align="center">
                    <input type="text" name="pg1_breastfed4"
                           size="3"
                           maxlength="4"
                           value="${carlos:forHtmlAttribute(page.values['pg1_breastfed4'])}"
                           @oscar.formDB/>
                </td>

                <td><input type="text" name="pg1_presHealth4" class="spe"
                           data-on-dblclick="bcar2012.show-def" data-def="A&amp;W" style="width: 100%" size="6"
                           maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_presHealth4'])}"
                           @oscar.formDB/></td>
            </tr>
            <tr>
                <td><input type="text" name="pg1_obHistDate5"
                           id="pg1_obHistDate5" size="6" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_obHistDate5'])}"
                           @oscar.formDB/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg1_obHistDate5_cal"></td>
                <td><input type="text" name="pg1_birthOrAbort5"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg1_birthOrAbort5'])}"
                           @oscar.formDB/></td>
                <td><input type="text" name="pg1_laboHr5" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_laboHr5'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_deliWeek5" style="width: 100%"
                           size="8" maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliWeek5'])}" @oscar.formDB/>
                </td>
                <td><input type="text" name="pg1_deliType5" class="spe"
                           data-on-dblclick="bcar2012.show-deli-box" data-layer="Delidiv" data-state="1"
                           style="width: 100%" size="10" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg1_deliType5'])}" @oscar.formDB/>
                </td>

                <td><input type="text" name="pg1_periComp5" style="width: 100%"
                           size="50" maxlength="80"
                           value="${carlos:forHtmlAttribute(page.values['pg1_periComp5'])}" @oscar.formDB/>
                </td>
                <td><select name="pg1_obHistSex5">
                    <option value=""></option>
                    <option value="M"
                            ${page.selectedIgnoreCase('pg1_obHistSex5', 'M') ? 'selected' : ''}>M
                    </option>
                    <option value="F"
                            ${page.selectedIgnoreCase('pg1_obHistSex5', 'F') ? 'selected' : ''}>F
                    </option>
                </select></td>
                <td align="center"><input type="text" name="pg1_birthWeit5" size="4"
                                          maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg1_birthWeit5'])}"
                                          @oscar.formDB/> <select name="pg1_birthWeitUnits5"
                                                                  data-on-change="bcar2012.convert-weight-units" data-weight-field="pg1_birthWeit5">
                    <option value="kg"
                            ${page.selectedIgnoreCase('pg1_birthWeitUnits5', 'kg') ? 'selected' : ''}>
                        kg
                    </option>
                    <option value="lbs"
                            ${page.selectedIgnoreCase('pg1_birthWeitUnits5', 'lbs') ? 'selected' : ''}>
                        lbs
                    </option>
                </select></td>

                <td align="center">
                    <input type="text" name="pg1_breastfed5"
                           size="3"
                           maxlength="4"
                           value="${carlos:forHtmlAttribute(page.values['pg1_breastfed5'])}"
                           @oscar.formDB/>
                </td>

                <td><input type="text" name="pg1_presHealth5" class="spe"
                           data-on-dblclick="bcar2012.show-def" data-def="A&amp;W" style="width: 100%" size="6"
                           maxlength="8"
                           value="${carlos:forHtmlAttribute(page.values['pg1_presHealth5'])}"
                           @oscar.formDB/></td>
            </tr>
        </table>

        <table width="100%" border="1" cellspacing="0" cellpadding="0">
            <tr valign="bottom">
                <td valign="bottom"><b>4.</b>
                    <span class="small9">LMP
			<br/>

			(dd/mm/yyyy)</span>


                    <br/>
                    <input type="text" name="pg1_lmp" id="pg1_lmp" style="margin-top:3px;" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg1_lmp'])}" @oscar.formDB
                           dbType="date"/><img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_lmp_cal">

                </td>

                <td valign="bottom">

                    <span class="small9">Menses Cycle</span> <br/>

                    <input type="text" name="pg1_mensCycle" size="8" style="margin-top:3px;"
                           maxlength="8" value="${carlos:forHtmlAttribute(page.values['pg1_mensCycle'])}"
                           @oscar.formDB/>

                </td>
                <td valign="bottom">

                    <table border="0">
                        <tr>
                            <td width="50%" valign="bottom">

                                <span class="small9">Contraception Method:</span>

                                <br/>
                                <input type="text" name="pg1_contrMethod" id="pg1_contrMethod"
                                       class="spe" data-on-dblclick="bcar2012.show-box" data-layer="Contradiv" data-state="1"
                                       style="margin-top:3px;"
                                       size="12" maxlength="15"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_contrMethod'])}"
                                       @oscar.formDB/>

                            </td>
                            <td>

					<span class="small9">When Stopped:
					<br/>
					(dd/mm/yyyy)</span>

                                <br/>
                                <input type="text" name="pg1_stopDate" id="pg1_stopDate"
                                       style="margin-top:3px;"
                                       size="10" maxlength="10"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_stopDate'])}" @oscar.formDB/>
                                <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_stopDate_cal">
                            </td>
                        </tr>
                    </table>
                </td>
                <td valign="bottom">

			<span class="small9">EDD by Dates
			<br/>
			(dd/mm/yyyy)</span>

                    <br/>
                    <input type="text"
                           name="pg1_eddByDate"
                           id="pg1_eddByDate"
                           class="spe"
                           size="10" maxlength="10"
                           style="margin-top:3px;"
                           data-on-dblclick="bcar2012.cal-by-lmp"
                           value="${carlos:forHtmlAttribute(page.values['pg1_eddByDate'])}" @oscar.formDB dbType="date"/>

                </td>

                <td valign="bottom">

			<span class="small9">Confirmed EDD
			<br/>
			(dd/mm/yyyy)</span>

                    <br/>
                    <input type="text" name="pg1_eddByUs" id="pg1_eddByUs" size="10"
                           style="margin-top:3px;"
                           maxlength="10" value="${carlos:forHtmlAttribute(page.values['pg1_eddByUs'])}"
                           @oscar.formDB dbType="date"
                    /><img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_eddByUs_cal"/>

                        

                </td>

                <td valign="bottom" width="30%">
                    <div style="display:block; float:left; ">

                        <span class="small9">1st US <br/> (dd/mm/yyyy)</span>

                        <br/>
                        <input type="text"
                               name="pg1_firstUsPerf"
                               id="pg1_firstUsPerf"
                               size="10"
                               maxlength="10"
                               style="margin-top:3px;"
                               value="${carlos:forHtmlAttribute(page.values['pg1_firstUsPerf'])}"
                               @oscar.formDB dbType="date"/>
                        <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_firstUsPerf_cal"/>
                    </div>

                    <div style="display:block; float:left; margin-left:20px; margin-top:10px;">
                        <span class="small9"><fmt:message key="form.bcar.gaByUs"/> (weeks + days)</span>
                        <br/>
                        <span class="small9" style="margin-top:3px;"> Weeks
					<input type="text" name="pg1_eddByUsGestWks" style="width:20px;" maxlength="2"
                           value="${carlos:forHtmlAttribute(page.values['pg1_eddByUsGestWks'])}" @oscar.formDB/>
					</span>
                        <span class="small9" style="margin-top:3px;">Days
					<input type="text" name="pg1_eddByUsGestDays" style="width:20px;" maxlength="2"
                           value="${carlos:forHtmlAttribute(page.values['pg1_eddByUsGestDays'])}" @oscar.formDB/>
					</span>
                    </div>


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
                                        <td colspan="3"><b>5. Present Pregnancy</b></td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"><i>no</i></td>
                                        <td align="center"><i>yes (specify)</i></td>
                                    </tr>
                                    <tr>
                                        <td width="1%"><input type="checkbox"
                                                              name="pg1_IVFpregnancy"
                                                ${page.checked('pg1_IVFpregnancy')} @oscar.formDB
                                                              dbType="tinyint(1)"/></td>
                                        <td width="30%"><span class="small9">IVF Pregnancy</span></td>
                                        <td><input type="text" name="pg1_IVFpregnancySpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_IVFpregnancySpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_bleeding"
                                                ${page.checked('pg1_bleeding')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small9">Bleeding</span></td>
                                        <td><input type="text" name="pg1_bleedingSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_bleedingSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_nausea"
                                                ${page.checked('pg1_nausea')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small9">Nausea</span></td>
                                        <td><input type="text" name="pg1_nauseaSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_nauseaSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_infect"
                                                ${page.checked('pg1_infect')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small9">Infections<br>
							or Fever</span></td>
                                        <td><input type="text" name="pg1_infectSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_infectSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_prePregOther"
                                                ${page.checked('pg1_prePregOther')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small9">Other</span></td>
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
                                        <td colspan="3" nowrap><b>6. Family History</b></td>
                                    </tr>
                                    <tr>
                                        <td colspan="2">&nbsp;<i>no</i></td>
                                        <td align="center"><i>yes (specify)</i></td>
                                    </tr>
                                    <tr>
                                        <td width="1%"><input type="checkbox" name="pg1_heartDise"
                                                ${page.checked('pg1_heartDise')} @oscar.formDB
                                                              dbType="tinyint(1)"/></td>
                                        <td width="30%"><span class="small8">Heart Disease</span></td>
                                        <td><input type="text" name="pg1_heartDiseSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_heartDiseSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_hyperts"
                                                ${page.checked('pg1_hyperts')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">Hypertension</span></td>
                                        <td><input type="text" name="pg1_hypertsSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_hypertsSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_diabete"
                                                ${page.checked('pg1_diabete')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">Diabetes</span></td>
                                        <td><input type="text" name="pg1_diabeteSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_diabeteSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_deprPsychiat"
                                                ${page.checked('pg1_deprPsychiat')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">Depression or<br>
							Psychiatric</span></td>
                                        <td><input type="text" name="pg1_deprPsychiatSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_deprPsychiatSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_alcohDrug"
                                                ${page.checked('pg1_alcohDrug')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">Alcohol/<br>
							Drug use</span></td>
                                        <td><input type="text" name="pg1_alcohDrugSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_alcohDrugSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_thromCoag"
                                                ${page.checked('pg1_thromCoag')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">Thromboembolic / Coag.</span></td>
                                        <td><input type="text" name="pg1_thromCoagSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_thromCoagSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="2"></td>
                                        <td><span class="small8" style="float: left;">Maternal</span><span
                                                class="small8" style="float: right;">Newborn's Father</span></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_inherDisease"
                                                ${page.checked('pg1_inherDisease')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">Inherited<br>
							Disease/Defect</span></td>
                                        <td><input type="text" name="pg1_inherDiseaseSpec"
                                                   style="width: 100%" size="30" maxlength="30"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_inherDiseaseSpec'])}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="pg1_ethnic"
                                                ${page.checked('pg1_ethnic')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><span class="small8">Ethnic ( e.g.<br>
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
                                        <td><span class="small8">Other</span></td>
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
                            <td colspan="3"><b>7. Medical History</b></td>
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
                            <td width="30%" valign="top"><span class="small8">Surgery</span></td>
                            <td><textarea name="pg1_operationSpec" style="width: 100%"
                                          cols="60" rows="1" @oscar.formDB
                                          dbType="varchar(255)"><carlos:encode value="${page.values['pg1_operationSpec']}"/></textarea>
                            </td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_anesthetic"
                                    ${page.checked('pg1_anesthetic')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">Anesthesia</span></td>
                            <td><input type="text" name="pg1_anestheticSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_anestheticSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox"
                                                    name="pg1_uterineCxProc"
                                    ${page.checked('pg1_uterineCxProc')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">Uterine/Cx procedure</span></td>
                            <td><input type="text" name="pg1_uterineCxProcSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_uterineCxProcSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                            
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_infectStd"
                                    ${page.checked('pg1_infectStd')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">STIs / infections</span></td>
                            <td><input type="text" name="pg1_infectStdSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_infectStdSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_susChiPox"
                                    ${page.checked('pg1_susChiPox')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">Susceptible to chicken pox</span></td>
                            <td><input type="text" name="pg1_susChiPoxSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_susChiPoxSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_thrCoag"
                                    ${page.checked('pg1_thrCoag')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">Thromboembolic / coag.</span></td>
                            <td><input type="text" name="pg1_thrCoagSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_thrCoagSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_hyper"
                                    ${page.checked('pg1_hyper')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">Hypertension</span></td>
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
                            <td><span class="small8">Urinary</span></td>
                            <td><input type="text" name="pg1_piUrinSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_piUrinSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_dbEndoc"
                                    ${page.checked('pg1_dbEndoc')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">Endocrine/diabetes</span></td>
                            <td><input type="text" name="pg1_dbEndocSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_dbEndocSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_seizNeur"
                                    ${page.checked('pg1_seizNeur')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td><span class="small8">Neurologic</span></td>
                            <td><input type="text" name="pg1_seizNeurSpec"
                                       style="width: 100%" size="40" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_seizNeurSpec'])}"
                                       @oscar.formDB/></td>
                        </tr>
                        <tr>
                            <td valign="top"><input type="checkbox" name="pg1_deprPsy"
                                    ${page.checked('pg1_deprPsy')} @oscar.formDB
                                                    dbType="tinyint(1)"/></td>
                            <td valign="top"><span class="small8">Hx of mental illness</span></td>

                            <td><textarea name="pg1_deprPsySpec" style="width: 100%"
                                          cols="60" rows="1" @oscar.formDB
                                          dbType="varchar(255)"><carlos:encode value="${page.values['pg1_deprPsySpec']}"/></textarea>
                        </tr>
                        <tr>
                            <td></td>
                            <td colspan="2" align="right">
                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td valign="top" width="1%"><input type="checkbox"
                                                                           name="pg1_hxAnxiety"
                                                ${page.checked('pg1_hxAnxiety')} @oscar.formDB
                                                                           dbType="tinyint(1)"/></td>
                            </td>
                            <td><span class="small8">Anxiety</span></td>
                            <td valign="top" width="1%"><input type="checkbox"
                                                               name="pg1_hxDepr"
                                    ${page.checked('pg1_hxDepr')} @oscar.formDB
                                                               dbType="tinyint(1)"/></td>
                </td>
                <td><span class="small8">Depression</span></td>
                <td valign="top" width="1%"><input type="checkbox"
                                                   name="pg1_hxBipolar"
                        ${page.checked('pg1_hxBipolar')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                </td>
                <td><span class="small8">Bipolar</span></td>
            </tr>
            <tr>
                <td valign="top"><input type="checkbox" name="pg1_hxPPDepr"
                        ${page.checked('pg1_hxPPDepr')} @oscar.formDB
                                        dbType="tinyint(1)"/></td>
                </td>
                <td><span class="small8">PP depression</span></td>
                <td valign="top"><input type="checkbox"
                                        name="pg1_hxUnknown"
                        ${page.checked('pg1_hxUnknown')} @oscar.formDB
                                        dbType="tinyint(1)"/></td>
                </td>
                <td><span class="small8">Unknown</span></td>
                <td valign="top"><input type="checkbox" name="pg1_hxOther"
                        ${page.checked('pg1_hxOther')} @oscar.formDB
                                        dbType="tinyint(1)"/></td>
                </td>
                <td><span class="small8">Other</span></td>
            </tr>
        </table>
        </td>
        </tr>
        <tr>
            <td valign="top"><input type="checkbox" name="pg1_piOther"
                    ${page.checked('pg1_piOther')} @oscar.formDB
                                    dbType="tinyint(1)"/></td>
            <td><span class="small8">Other</span></td>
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
                                    <td colspan="4"><b>8. Lifestyle &amp; Social</b></td>
                                </tr>
                                <tr>
                                    <td colspan="2" align="left"><i><span class="small8">Discussed</span></i></td>
                                    <td align="center"><i><span class="small8">Concerns</span></i></td>
                                    <td align="right"><i><span class="small8">Referred</span></i></td>
                                </tr>
                                <tr>
                                    <td width="1%"><input type="checkbox" name="pg1_nutrition"
                                            ${page.checked('pg1_nutrition')} @oscar.formDB
                                                          dbType="tinyint(1)"/></td>
                                    <td width="30%"><span class="small8">Diet</span></td>
                                    <td><input type="text" name="pg1_nutritionSpec"
                                               style="width: 100%" size="32" maxlength="40"
                                               value="${carlos:forHtmlAttribute(page.values['pg1_nutritionSpec'])}"
                                               @oscar.formDB/></td>
                                    <td width="1%" align="right"><input type="checkbox"
                                                                        name="pg1_nutritionRef"
                                            ${page.checked('pg1_nutritionRef')} @oscar.formDB
                                                                        dbType="tinyint(1)"/></td>
                                </tr>

                                <tr>
                                    <td><input type="checkbox" name="pg1_foliAcid"
                                            ${page.checked('pg1_foliAcid')} @oscar.formDB
                                               dbType="tinyint(1)"/></td>
                                    <td><span class="small8">Folic Acid</span></td>
                                    <td><input type="text" name="pg1_foliAcidSpec"
                                               style="width: 100%" size="10" maxlength="30"
                                               value="${carlos:forHtmlAttribute(page.values['pg1_foliAcidSpec'])}"
                                               @oscar.formDB/></td>
                                    <td align="right"><input type="checkbox"
                                                             name="pg1_foliAcidRef"
                                            ${page.checked('pg1_foliAcidRef')} @oscar.formDB
                                                             dbType="tinyint(1)"/></td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="pg1_stpWrkDate"
                                            ${page.checked('pg1_stpWrkDate')} @oscar.formDB
                                               dbType="tinyint(1)"/></td>
                                    <td><span class="small8">Physical activity /<br>
							rest / stop work date</span></td>
                                    <td><input type="text" name="pg1_stpWrkDateSpec"
                                               style="width: 100%" size="10" maxlength="30"
                                               value="${carlos:forHtmlAttribute(page.values['pg1_stpWrkDateSpec'])}"
                                               @oscar.formDB/></td>
                                    <td align="right"><input type="checkbox"
                                                             name="pg1_stpWrkDateRef"
                                            ${page.checked('pg1_stpWrkDateRef')} @oscar.formDB
                                                             dbType="tinyint(1)"/></td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="pg1_drug"
                                            ${page.checked('pg1_drug')} @oscar.formDB
                                               dbType="tinyint(1)"/></td>
                                    <td><span class="small8">OTC drugs / vitamins</span></td>
                                    <td><input type="text" name="pg1_drugSpec"
                                               style="width: 100%" size="22" maxlength="28"
                                               value="${carlos:forHtmlAttribute(page.values['pg1_drugSpec'])}"
                                               @oscar.formDB/></td>
                                    <td align="right"><input type="checkbox" name="pg1_drugRef"
                                            ${page.checked('pg1_drugRef')} @oscar.formDB
                                                             dbType="tinyint(1)"/></td>
                                </tr>
                                <tr>
                                    <td colspan="3">
                                        <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                            <tr>
                                                <td colspan="3"></td>
                                                <td><span class="small8">dd/mm/yyyy</span><img
                                                        src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_alcoQuitDate_cal"></td>
                                            </tr>
                                            <tr>
                                                <td><input type="checkbox" name="pg1_alco"
                                                        ${page.checked('pg1_alco')} @oscar.formDB
                                                           dbType="tinyint(1)"/><span class="small8">Alcohol</span></td>
                                                <td><input type="checkbox" name="pg1_alcoNever"
                                                        ${page.checked('pg1_alcoNever')} @oscar.formDB
                                                           dbType="tinyint(1)"/><span class="small8">never</span></td>
                                                <td><input type="checkbox" name="pg1_alcoQuit"
                                                        ${page.checked('pg1_alcoQuit')} @oscar.formDB
                                                           dbType="tinyint(1)"/><span class="small8">quit</span></td>
                                                <td><input type="text" name="pg1_alcoQuitDate"
                                                           id="pg1_alcoQuitDate" style="width: 100%" size="10"
                                                           maxlength="10"
                                                           value="${carlos:forHtmlAttribute(page.values['pg1_alcoQuitDate'])}"
                                                           @oscar.formDB dbType="date"/></td>
                                            </tr>
                                        </table>
                                    </td>
                                    <td width="1%" align="right"><input type="checkbox"
                                                                        name="pg1_alcoholRef"
                                            ${page.checked('pg1_alcoholRef')} @oscar.formDB
                                                                        dbType="tinyint(1)"/></td>
                                </tr>
                                <tr>
                                    <td></td>
                                    <td colspan="3"><span class="small8">Drinks/wk:
							before pregnancy</span> <input type="text" name="pg1_alcoBef" size="2"
                                                           maxlength="5"
                                                           value="${carlos:forHtmlAttribute(page.values['pg1_alcoBef'])}"
                                                           @oscar.formDB/> <span class="small8">current</span><input
                                            type="text" name="pg1_alcoCurr" size="2" maxlength="5"
                                            value="${carlos:forHtmlAttribute(page.values['pg1_alcoCurr'])}"
                                            @oscar.formDB/></td>
                                </tr>
                                <tr>
                                    <td></td>
                                    <td colspan="3"><span class="small8">Binge drinking</span> <input
                                            type="checkbox" name="pg1_alcoBingeNo"
                                            ${page.checked('pg1_alcoBingeNo')} @oscar.formDB
                                            dbType="tinyint(1)"/><span class="small8">No</span> <input
                                            type="checkbox" name="pg1_alcoBingeYes"
                                            ${page.checked('pg1_alcoBingeYes')} @oscar.formDB
                                            dbType="tinyint(1)"/><span class="small8">Yes</span></td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="pg1_tweak"
                                            ${page.checked('pg1_tweak')} @oscar.formDB
                                               dbType="tinyint(1)"/></td>
                                    <td><span class="small8">TWEAK score</span></td>
                                    <td><input type="text" name="pg1_tweakScore"
                                               style="width: 100%" size="15" maxlength="15"
                                               value="${carlos:forHtmlAttribute(page.values['pg1_tweakScore'])}"
                                               @oscar.formDB/></td>
                                    <td></td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="pg1_subUse"
                                            ${page.checked('pg1_subUse')} @oscar.formDB
                                               dbType="tinyint(1)"/></td>
                                    <td><span class="small8">Substance use</span></td>
                                    <td>
                                        <input type="checkbox" name="pg1_subUseNo"
                                            ${page.checked('pg1_subUseNo')}/>

                                        <span class="small8">No</span>
                                        <input type="checkbox"
                                               name="pg1_subUseYes" ${page.checked('pg1_subUseYes')} />
                                        <span class="small8">Yes</span>

                                    </td>
                                    <td width="1%" align="right"><input type="checkbox"
                                                                        name="pg1_substanceRef"
                                            ${page.checked('pg1_substanceRef')} @oscar.formDB
                                                                        dbType="tinyint(1)"/></td>
                                </tr>
                                <tr>
                                    <td></td>
                                    <td colspan="2"><input type="text" name="pg1_subUseSpec" style="width:100%"
                                                           size="28" maxlength="35"
                                                           value="${carlos:forHtmlAttribute(page.values['pg1_subUseSpec'])}"
                                                           @oscar.formDB/></td>
                                    <td></td>
                                </tr>
                                <tr>
                                    <td></td>
                                    <td colspan="3">
                                        <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                            <tr>
                                                <td><input type="checkbox"
                                                           name="pg1_heroin" ${page.checked('pg1_heroin')} />
                                                    <span class="small8">Heroin</span></td>
                                                <td><input type="checkbox"
                                                           name="pg1_cocaine" ${page.checked('pg1_cocaine')} />
                                                    <span class="small8">Cocaine</span></td>
                                                <td><input type="checkbox"
                                                           name="pg1_marijuana" ${page.checked('pg1_marijuana')} />
                                                    <span class="small8">Marijuana</span></td>
                                            </tr>
                                            <tr>
                                                <td><input type="checkbox"
                                                           name="pg1_methadone" ${page.checked('pg1_methadone')} />
                                                    <span class="small8">Methadone</span></td>
                                                <td><input type="checkbox"
                                                           name="pg1_solvents" ${page.checked('pg1_solvents')} />
                                                    <span class="small8">Solvents</span></td>
                                                <td><input type="checkbox"
                                                           name="pg1_subUseOther" ${page.checked('pg1_subUseOther')} />
                                                    <span class="small8">Other</span></td>
                                            </tr>
                                            <tr>
                                                <td><input type="checkbox"
                                                           name="pg1_prescription" ${page.checked('pg1_prescription')} />
                                                    <span class="small8">Prescription</span></td>
                                                <td><input type="checkbox"
                                                           name="pg1_subUseUnknown" ${page.checked('pg1_subUseUnknown')} />
                                                    <span class="small8">Unknown</span></td>
                                                <td></td>
                                            </tr>

                                        </table>
                                    </td>

                                </tr>
                                <tr>
                                    <td colspan="3">
                                        <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                            <tr>
                                                <td colspan="3"></td>
                                                <td><span class="small8">dd/mm/yyyy</span><img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                                               id="pg1_smokeQuitDate_cal">
                                                </td>
                                            </tr>
                                            <tr>
                                                <td><input type="checkbox"
                                                           name="pg1_smokeCur" ${page.checked('pg1_smokeCur')}
                                                           @oscar.formDB dbType="tinyint(1)"/><span class="small8">Smoking</span>
                                                </td>
                                                <td><input type="checkbox"
                                                           name="pg1_smokeNever" ${page.checked('pg1_smokeNever')}
                                                           @oscar.formDB dbType="tinyint(1)"/><span
                                                        class="small8">never</span></td>
                                                <td><input type="checkbox"
                                                           name="pg1_smokeQuit" ${page.checked('pg1_smokeQuit')}
                                                           @oscar.formDB dbType="tinyint(1)"/><span
                                                        class="small8">quit</span></td>
                                                <td><input type="text" name="pg1_smokeQuitDate" id="pg1_smokeQuitDate"
                                                           style="width:100%" size="10" maxlength="10"
                                                           value="${carlos:forHtmlAttribute(page.values['pg1_smokeQuitDate'])}"
                                                           @oscar.formDB dbType="date"/></td>
                                            </tr>

                                        </table>
                                    </td>
                                    <td></td>
                                </tr>
                                <tr>
                                    <td></td>
                                    <td colspan="2"><span class="small8">Cig/day: before pregnancy</span>
                                        <input type="text" name="pg1_smokeBefSpec" size="2" maxlength="5"
                                               value="${carlos:forHtmlAttribute(page.values['pg1_smokeBefSpec'])}" @oscar.formDB/>
                                        <span class="small8">current</span><input type="text" name="pg1_smokeCurSpec"
                                                                                  size="2" maxlength="5"
                                                                                  value="${carlos:forHtmlAttribute(page.values['pg1_smokeCurSpec'])}"
                                                                                  @oscar.formDB/>
                                    </td>
                                    <td width="1%" align="right">
                                        <input type="checkbox"
                                               name="pg1_smokingRef"
                                                ${page.checked('pg1_smokingRef')} @oscar.formDB
                                               dbType="tinyint(1)"/></td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox"
                                               name="pg1_secSmoke" ${page.checked('pg1_secSmoke')}
                                               @oscar.formDB dbType="tinyint(1)"/></td>
                                    <td><span class="small8">Exposure 2<sup>nd</sup> hand smoke</span></td>
                                    <td><input type="checkbox"
                                               name="pg1_secSmokeNo" ${page.checked('pg1_secSmokeNo')}
                                               @oscar.formDB dbType="tinyint(1)"/><span class="small8">No</span>
                                        <input type="checkbox"
                                               name="pg1_secSmokeYes" ${page.checked('pg1_secSmokeYes')}
                                               @oscar.formDB dbType="tinyint(1)"/><span class="small8">Yes</span>
                                        <input type="text" name="pg1_secSmokeSpec" style="width:50%" size="10"
                                               maxlength="15" value="${carlos:forHtmlAttribute(page.values['pg1_secSmokeSpec'])}"
                                               @oscar.formDB/>
                                    </td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox"
                                               name="pg1_finaHouse" ${page.checked('pg1_finaHouse')}
                                               @oscar.formDB dbType="tinyint(1)"/></td>
                                    <td><span class="small8">Financial &amp; Housing</span></td>
                                    <td><input type="text" name="pg1_finaHouseSpec" style="width:100%" size="26"
                                               maxlength="29" value="${carlos:forHtmlAttribute(page.values['pg1_finaHouseSpec'])}"
                                               @oscar.formDB/></td>
                                    <td align="right"><input type="checkbox"
                                                             name="pg1_finaHouseRef" ${page.checked('pg1_finaHouseRef')}
                                                             @oscar.formDB dbType="tinyint(1)"/></td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox"
                                               name="pg1_supSys" ${page.checked('pg1_supSys')}
                                               @oscar.formDB dbType="tinyint(1)"/></td>
                                    <td><span class="small8">Support system</span></td>
                                    <td><input type="text" name="pg1_supSysSpec" style="width:100%" size="26"
                                               maxlength="30" value="${carlos:forHtmlAttribute(page.values['pg1_supSysSpec'])}"
                                               @oscar.formDB/></td>
                                    <td align="right"><input type="checkbox"
                                                             name="pg1_supSysRef" ${page.checked('pg1_supSysRef')}
                                                             @oscar.formDB dbType="tinyint(1)"/></td>
                                </tr>
                                <tr>
                                    <td><input type="checkbox" name="pg1_ipv" ${page.checked('pg1_ipv')}
                                               @oscar.formDB dbType="tinyint(1)"/></td>

                                    <td><span class="small8">IPV</span></td>
                                    <td><input type="text" name="pg1_ipvSpec" style="width:100%" size="26"
                                               maxlength="40" value="${carlos:forHtmlAttribute(page.values['pg1_ipvSpec'])}"
                                               @oscar.formDB/></td>

                                    <td align="right"><input type="checkbox"
                                                             name="pg1_ipvRef" ${page.checked('pg1_ipvRef')}
                                                             @oscar.formDB dbType="tinyint(1)"/></td>

                                </tr>
                                    <%-- Addition of data item: Dennis Warren @ Treatment March 2012 --%>
                                <tr>
                                    <td>
                                        <input type="checkbox" name="pg1_phnFu"
                                               id="pg1_phnFu" ${page.checked('pg1_phnFu')} @oscar.formDB
                                               dbType="tinyint(1)"/>
                                    </td>
                                    <td colspan="2">
                                        <span class="small8">Public Health Nursing follow-up/assessment</span>
                                    </td>
                                    <!--  td>
                            		<input type="text" name="pg1_" id="pg1_" style="width:100%" size="26" maxlength="40" />
                            	</td -->
                                    <td align="right">
                                        <input type="checkbox" name="pg1_phnRef"
                                               id="pg1_phnRef" ${page.checked('pg1_phnRef')} @oscar.formDB
                                               dbType="tinyint(1)"/>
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
                <td width="50%" valign="top">

                    <table class="shrinkMe" width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td colspan="3"><b>9. Examination</b></td>
                        </tr>
                        <tr>
                            <td colspan="3">
                                <table width="100%" border="0" cellpadding="0" cellspacing="0">
                                    <tr>
                                        <td>dd/mm/yyyy <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg1_examination_cal"></td>
                                        <td width="10%">BP</td>
                                        <td>Height</td>
                                        <td>Pre-pregnant weight</td>
                                        <td><a href="#"
                                               data-on-click="bcar2012.show-box" data-layer="BMIdiv" data-state="1"
                                               title='The height and weight MUST be in metric for the BMI to calculate when you double click in the shaded cell.  If putting in weight or height in Standard measurement, double click each cell to convert to metric. Then, double click in the BMI cell to calculate. Do not put any text in the height or weight cells (kg.) or it will not calculate the BMI.'>
                                            <font color='red'><b><fmt:message key="form.bcar.prePregnantBMI"/></b></color></a></td>
                                    </tr>
                                    <tr>
                                        <td><input type="text" name="pg1_examination" id="pg1_examination"
                                                   style="width:100%" size="10" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_examination'])}" @oscar.formDB
                                                   dbType="date"/></td>
                                        <td><input type="text" name="pg1_bp" style="width:100%" size="10" maxlength="12"
                                                   value="${carlos:forHtmlAttribute(page.values['pg1_bp'])}" @oscar.formDB/></td>
                                        <td><input type="text" name="c_ppHt" class="spe" style="width:100%;"
                                                   data-on-dblclick="bcar2012.ht-metric" size="5" maxlength="5"
                                                   value="${carlos:forHtmlAttribute(page.values['c_ppHt'])}" @oscar.formDB/></td>
                                        <td><input type="text" name="c_ppWt" style="width:100%;" class="spe"
                                                   data-on-dblclick="bcar2012.wt-metric" size="5" maxlength="5"
                                                   value="${carlos:forHtmlAttribute(page.values['c_ppWt'])}" @oscar.formDB/></td>
                                        <td><input type="text" name="c_ppBMI" class="spe" style="width:100%;"
                                                   data-on-dblclick="bcar2012.calc-bmi-metric" size="5" maxlength="5"
                                                   value="${carlos:forHtmlAttribute(page.values['c_ppBMI'])}" @oscar.formDB/></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                        <tr>
                            <td width="48%"><span class="small9">Head &amp neck</span><br>
                                <input type="text" name="pg1_headNeck" class="spe" data-on-dblclick="bcar2012.show-def" data-def="NAD"
                                       style="width:100%" size="35" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_headNeck'])}" @oscar.formDB/>
                            </td>
                            <td width="4%"></td>
                            <td width="48%"><span class="small9">Muscoloskeletal</span><br>
                                <input type="text" name="pg1_muscSpine" class="spe" data-on-dblclick="bcar2012.show-def" data-def="NAD"
                                       style="width:100%" size="30" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_muscSpine'])}" @oscar.formDB/>
                            </td>
                        </tr>
                        <tr>
                            <td><span class="small9">Breasts &amp; nipples</span><br>
                                <input type="text" name="pg1_breaNipp" class="spe" data-on-dblclick="bcar2012.show-def" data-def="NAD"
                                       style="width:100%" size="35" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_breaNipp'])}" @oscar.formDB/>
                            </td>
                            <td></td>
                            <td><span class="small9">Varicies &amp; skin</span><br>
                                <input type="text" name="pg1_variSkin" class="spe" data-on-dblclick="bcar2012.show-def" data-def="NAD"
                                       style="width:100%" size="30" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_variSkin'])}" @oscar.formDB/>
                            </td>
                        </tr>
                        <tr>
                            <td><span class="small9">Heart &amp; lungs</span><br>
                                <input type="text" name="pg1_heartLung" class="spe" data-on-dblclick="bcar2012.show-def" data-def="NAD"
                                       style="width:100%" size="35" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_heartLung'])}" @oscar.formDB/>
                            </td>
                            <td></td>
                            <td><span class="small9">Pelvic exam</span><br>
                                <input type="text" name="pg1_pelvic" class="spe" data-on-dblclick="bcar2012.show-def" data-def="NAD"
                                       style="width:100%" size="30" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_pelvic'])}" @oscar.formDB/>
                            </td>
                        </tr>
                        <tr>
                            <td><span class="small9">Abdomen</span><br>
                                <input type="text" name="pg1_abdomen" class="spe" data-on-dblclick="bcar2012.show-def" data-def="NAD"
                                       style="width:100%" size="35" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_abdomen'])}" @oscar.formDB/>
                            </td>
                            <td></td>
                            <td><span class="small9">Swabs/cervix cytology</span><br>
                                <input type="text" name="pg1_swabsCerv" class="spe" data-on-dblclick="bcar2012.show-def" data-def="NAD"
                                       style="width:100%" size="30" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_swabsCerv'])}" @oscar.formDB/>
                            </td>
                        </tr>
                    </table>

                </td>
                <td valign="top">

                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td colspan="2"><b>10. <span class="small9">First Trimester Topics Discussed</span></b></td>
                            <td colspan="2" align="right"><span class="small8">Plans to breastfeed</span></td>
                        </tr>
                        <tr>
                            <td>
                                <input type="checkbox" name="pg1_disMSS" ${page.checked('pg1_disMSS')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                                <span class="small8">MSS offered</span>
                            </td>
                            <td>
                                <input type="checkbox"
                                       name="pg1_disGenCouns" ${page.checked('pg1_disGenCouns')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                                <span class="small8">Genetic Counselling</span>
                            </td>
                            <td>
                                <input type="checkbox" name="pg1_disHIV" ${page.checked('pg1_disHIV')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                                <span class="small8">HIV &amp other tests</span>
                            </td>
                            <td width="15%">
                                <input type="checkbox" name="pg1_disBfY" ${page.checked('pg1_disBfY')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                                <span class="small8">yes</span>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <input type="checkbox"
                                       name="pg1_disBestCh" ${page.checked('pg1_disBestCh')} @oscar.formDB
                                       dbType="tinyint(1)"/>
                                <span class="small8">Baby's Best Chance</span>
                            </td>
                            <td>
                                <input type="checkbox"
                                       name="pg1_disPreEdu" ${page.checked('pg1_disPreEdu')} @oscar.formDB
                                       dbType="tinyint(1)"/>
                                <span class="small8">Prenatal Education</span>
                            </td>
                            <td>
                                <input type="checkbox"
                                       name="pg1_disMatPat" ${page.checked('pg1_disMatPat')} @oscar.formDB
                                       dbType="tinyint(1)"/>
                                <span class="small8">Maternity pathway</span>
                            </td>
                            <td>
                                <input type="checkbox" name="pg1_disBfN" ${page.checked('pg1_disBfN')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                                <span class="small8">no</span>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <input type="checkbox"
                                       name="pg1_disBeltUse" ${page.checked('pg1_disBeltUse')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                                <span class="small8">Seat belt use</span>
                            </td>
                            <td>
                                <input type="checkbox" name="pg1_disSexu" ${page.checked('pg1_disSexu')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                                <span class="small8">Sexual Relations</span>
                            </td>
                            <td>
                                <input type="checkbox"
                                       name="pg1_disFdSafety" ${page.checked('pg1_disFdSafety')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                                <span class="small8">Food Safety</span>
                            </td>
                            <td>
                                <input type="checkbox" name="pg1_disBfM" ${page.checked('pg1_disBfM')}
                                       @oscar.formDB dbType="tinyint(1)"/>
                                <span class="small8">maybe</span>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4"><b>11. Summary</b></td>
                        </tr>
                        <tr>
                            <td colspan="4">
                                <textarea name="pg1_summary" style="width:100%" cols="100" rows="3" @oscar.formDB
                                          dbType="text"><carlos:encode value="${page.values['pg1_summary']}"/></textarea>
                            </td>
                        </tr>
                        <tr>
                            <td colspan="4" align="right">SIGNATURE:
                                <input type="text" name="pg1_signature" size="35" maxlength="40"
                                       value="${carlos:forHtmlAttribute(page.values['pg1_signature'])}" @oscar.formDB/> <fmt:message key="form.bcar.mdRm"/>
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
                    <input type="submit" value="Print Risk" data-on-click="bcar2012.print-risk"/>
                    <input type="submit" value="Print AR1 & AR2" data-on-click="bcar2012.print-12"/>
                    <input type="submit" value="Print All" data-on-click="bcar2012.print-all"/>
                </td>
                <c:if test="${not page.viewOnly}">
                <td>
                </td>
                <td align="right"><b>View:</b> <a
                        href="form/formbcar2012pg2?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}&amp;view=1" data-on-click="bcar2012.popup" data-window-name="ar2">AR2
                    <font size=-2>(pg.1)</font></a> | <a
                        href="form/formbcar2012pg3?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}&amp;view=1" data-on-click="bcar2012.popup" data-window-name="ar2">AR2
                    <font size=-2>(pg.2)</font></a> &nbsp;
                </td>
                <td align="right"><b>Edit:</b>AR1 | <a
                        href="form/formbcar2012pg2?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">AR2
                    <font size=-2>(pg.1)</font></a> | <a
                        href="form/formbcar2012pg3?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">AR2
                    <font size=-2>(pg.2)</font></a>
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
                                        <td><input type="checkbox" name="ar2_riskAbortion"
                                                ${page.checked('ar2_riskAbortion')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Abortion (12 - 20 weeks)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPriCesBirth"
                                                ${page.checked('ar2_riskPriCesBirth')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><fmt:message key="form.bcar.cesarean"/> birth (uterine surgery)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskHabitAbort"
                                                ${page.checked('ar2_riskHabitAbort')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Habitual abortion (3+)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskHypDisorder"
                                                ${page.checked('ar2_riskHypDisorder')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Hypertensive disorders of pregnancy</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPriIUGR"
                                                ${page.checked('ar2_riskPriIUGR')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>IUGR baby</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPriMacr"
                                                ${page.checked('ar2_riskPriMacr')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Macrosomic baby</td>
                                    </tr>
                                    <tr>
                                        <td valign="top"><input type="checkbox"
                                                                name="ar2_riskMajCongAnom"
                                                ${page.checked('ar2_riskMajCongAnom')} @oscar.formDB
                                                                dbType="tinyint(1)"/></td>
                                        <td>Major congenital anomalies<br>
                                            (e.g. Cardiac, CNS, Down's Syndrome)
                                        </td>
                                    </tr>
                                    <tr>
                                        <td width="1%"><input type="checkbox"
                                                              name="ar2_riskNeonDeath"
                                                ${page.checked('ar2_riskNeonDeath')} @oscar.formDB
                                                              dbType="tinyint(1)"/></td>
                                        <td>Neonatal death</td>
                                    </tr>
                                    <tr>
                                        <td width="1%"><input type="checkbox"
                                                              name="ar2_riskPlacAbruption"
                                                ${page.checked('ar2_riskPlacAbruption')} @oscar.formDB
                                                              dbType="tinyint(1)"/></td>
                                        <td>Placental abruption</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPPHemo"
                                                ${page.checked('ar2_riskPPHemo')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Postpartum Hemorrhage</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPriPretBirth20"
                                                ${page.checked('ar2_riskPriPretBirth20')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Preterm birth (< 37 weeks)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskRhImmuY"
                                                ${page.checked('ar2_riskRhImmuY')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Rh isoimmunization (affected infant)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskRhImmuN"
                                                ${page.checked('ar2_riskRhImmuN')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Rh isoimmunization (unaffected infant)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskStillbirth"
                                                ${page.checked('ar2_riskStillbirth')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Stillbirth</td>
                                    </tr>
                                </table>

                            </td>
                            <td valign="top">

                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <th colspan="2" align="left">MEDICAL HISTORY RISK
                                            FACTORS
                                        </th>
                                    </tr>
                                    <tr>
                                        <th colspan="2" align="left"><br>
                                            <span class="small9">DIABETES</span></th>
                                    </tr>
                                    <tr>
                                        <td width="1%"><input type="checkbox"
                                                              name="ar2_riskConDiet"
                                                ${page.checked('ar2_riskConDiet')} @oscar.formDB
                                                              dbType="tinyint(1)"/></td>
                                        <td>Controlled by diet only</td>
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
                                        <td>Symptomatic (affects daily living)</td>
                                    </tr>
                                    <tr>
                                        <th colspan="2" align="left"><span class="small9">HYPERTENSION</span></th>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_risk14090"
                                                ${page.checked('ar2_risk14090')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>140/90 or greater</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskHyperDrug"
                                                ${page.checked('ar2_riskHyperDrug')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Anti-hypertensive drugs</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox"
                                                   name="ar2_riskChroRenalDisease"
                                                ${page.checked('ar2_riskChroRenalDisease')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Chronic renal disease</td>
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
                                        <td><input type="checkbox" name="ar2_riskAlcoDrug"
                                                ${page.checked('ar2_riskAlcoDrug')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Alcohol and/or Drugs</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskUnderweight"
                                                ${page.checked('ar2_riskUnderweight')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><fmt:message key="form.bcar.bmiUnderweight"/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskObesity"
                                                ${page.checked('ar2_riskObesity')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><fmt:message key="form.bcar.bmiObesity"/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskDepre"
                                                ${page.checked('ar2_riskDepre')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Depression</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskH152"
                                                ${page.checked('ar2_riskH152')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Height (under 152 cm or 5 ft. 0 in.)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskSmoking"
                                                ${page.checked('ar2_riskSmoking')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Smoking</td>
                                    </tr>
                                    <tr>
                                        <td valign="top"><input type="checkbox"
                                                                name="ar2_riskOtherMedical"
                                                ${page.checked('ar2_riskOtherMedical')} @oscar.formDB
                                                                dbType="tinyint(1)"/></td>
                                        <td>Other medical/surgical disorders<br>
                                            e.g. epilepsy, severe asthma, Lupus etc.
                                        </td>
                                    </tr>
                                </table>


                            </td>
                            <td valign="top">

                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <th colspan="2" align="left">PROBLEMS IN CURRENT
                                            PREGNANCY
                                        </th>
                                    </tr>
                                    <tr>
                                        <td width="1%"><input type="checkbox"
                                                              name="ar2_riskAbnSerum"
                                                ${page.checked('ar2_riskAbnSerum')} @oscar.formDB
                                                              dbType="tinyint(1)"/></td>
                                        <td>Abnormal maternal serum screening<br>
                                            (HCG or AFP > 2.0 MOM)
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskAlcoDrugCur"
                                                ${page.checked('ar2_riskAlcoDrugCur')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Alcohol and/or Drugs</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskAnemia"
                                                ${page.checked('ar2_riskAnemia')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Anemia (< 100g per L)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskBleeding"
                                                ${page.checked('ar2_riskBleeding')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Antepartum Bleeding</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskBloodAnti"
                                                ${page.checked('ar2_riskBloodAnti')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Blood antibodies (Rh, Anti C, Anti K etc.)</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskFetalMov"
                                                ${page.checked('ar2_riskFetalMov')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Decreased fetal movement</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskDepreCur"
                                                ${page.checked('ar2_riskDepreCur')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Depression</td>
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
                                        <td><input type="checkbox" name="ar2_riskGesDiabete"
                                                ${page.checked('ar2_riskGesDiabete')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Gestational diabetes</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPregIndHypert"
                                                ${page.checked('ar2_riskPregIndHypert')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Hypertension disorders of pregnancy</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskMalpres"
                                                ${page.checked('ar2_riskMalpres')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Malpresentation</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskMemRupt37"
                                                ${page.checked('ar2_riskMemRupt37')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Membrane rupture before 37 weeks</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskMulPreg"
                                                ${page.checked('ar2_riskMulPreg')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Multiple pregnancy</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPolyhyd"
                                                ${page.checked('ar2_riskPolyhyd')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Polyhydramnios or oligohydramnios</td>
                                    </tr>
                                    <tr>
                                        <td valign="top"><input type="checkbox"
                                                                name="ar2_riskWtLoss"
                                                ${page.checked('ar2_riskWtLoss')} @oscar.formDB
                                                                dbType="tinyint(1)"/></td>
                                        <td>Poor weight gain 26 - 36 weeks<br>
                                            (<0.5 kg/wk or weight loss)
                                        </td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskPreg42W"
                                                ${page.checked('ar2_riskPreg42W')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Pregnancy > 42 weeks</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskAdmPreterm"
                                                ${page.checked('ar2_riskAdmPreterm')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td><fmt:message key="form.bcar.pretermLabour"/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskProte1"
                                                ${page.checked('ar2_riskProte1')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Proteinura 1+ or greater</td>
                                    </tr>
                                    <tr>
                                        <td><input type="checkbox" name="ar2_riskSmokingCur"
                                                ${page.checked('ar2_riskSmokingCur')} @oscar.formDB
                                                   dbType="tinyint(1)"/></td>
                                        <td>Smoking at any time during pregnancy</td>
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
