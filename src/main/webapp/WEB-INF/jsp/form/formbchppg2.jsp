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
    <input type="hidden" name="c_lastVisited" value="pg2"/>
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
                    <td align="right"><b><fmt:message key='form.bchp.edit'/></b><a
                            href="form/formbchppg1?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">HP
                        <font size=-2>(pg.1)</font></a> | HP <font size=-2>(pg.2)</font></td>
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
                    <table width="100%" border="0" cellpadding="0" cellspacing="10">
                        <tr>
                <td width="96%" style="border-bottom: 1px solid black;"><br/>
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
                <td><input type="text" name="pg2_date1" id="pg2_date1"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_date1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_date1_cal" alt="">
                </td>
                <td><input type="text" name="pg2_medName1" id="pg2_medName1"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg2_medName1'])}"/>
                </td>
                <td><input type="text" name="pg2_dose1" id="pg2_dose1"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_dose1'])}"/>
                </td>
                <td><input type="text" name="pg2_howOften1" id="pg2_howOften1"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_howOften1'])}"/></td>
                <td><input type="text" name="pg2_reason1" id="pg2_reason1"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg2_reason1'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_date2" id="pg2_date2"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_date2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_date2_cal" alt="">
                </td>
                <td><input type="text" name="pg2_medName2" id="pg2_medName2"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg2_medName2'])}"/>
                </td>
                <td><input type="text" name="pg2_dose2" id="pg2_dose2"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_dose2'])}"/>
                </td>
                <td><input type="text" name="pg2_howOften2" id="pg2_howOften2"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_howOften2'])}"/></td>
                <td><input type="text" name="pg2_reason2" id="pg2_reason2"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg2_reason2'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_date3" id="pg2_date3"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_date3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_date3_cal" alt="">
                </td>
                <td><input type="text" name="pg2_medName3" id="pg2_medName3"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg2_medName3'])}"/>
                </td>
                <td><input type="text" name="pg2_dose3" id="pg2_dose3"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_dose3'])}"/>
                </td>
                <td><input type="text" name="pg2_howOften3" id="pg2_howOften3"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_howOften3'])}"/></td>
                <td><input type="text" name="pg2_reason3" id="pg2_reason3"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg2_reason3'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_date4" id="pg2_date4"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_date4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_date4_cal" alt="">
                </td>
                <td><input type="text" name="pg2_medName4" id="pg2_medName4"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg2_medName4'])}"/>
                </td>
                <td><input type="text" name="pg2_dose4" id="pg2_dose4"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_dose4'])}"/>
                </td>
                <td><input type="text" name="pg2_howOften4" id="pg2_howOften4"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_howOften4'])}"/></td>
                <td><input type="text" name="pg2_reason4" id="pg2_reason4"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg2_reason4'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_date5" id="pg2_date5"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_date5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_date5_cal" alt="">
                </td>
                <td><input type="text" name="pg2_medName5" id="pg2_medName5"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg2_medName5'])}"/>
                </td>
                <td><input type="text" name="pg2_dose5" id="pg2_dose5"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_dose5'])}"/>
                </td>
                <td><input type="text" name="pg2_howOften5" id="pg2_howOften5"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_howOften5'])}"/></td>
                <td><input type="text" name="pg2_reason5" id="pg2_reason5"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg2_reason5'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_date6" id="pg2_date6"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_date6'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_date6_cal" alt="">
                </td>
                <td><input type="text" name="pg2_medName6" id="pg2_medName6"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg2_medName6'])}"/>
                </td>
                <td><input type="text" name="pg2_dose6" id="pg2_dose6"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_dose6'])}"/>
                </td>
                <td><input type="text" name="pg2_howOften6" id="pg2_howOften6"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_howOften6'])}"/></td>
                <td><input type="text" name="pg2_reason6" id="pg2_reason6"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg2_reason6'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_date7" id="pg2_date7"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_date7'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_date7_cal" alt="">
                </td>
                <td><input type="text" name="pg2_medName7" id="pg2_medName7"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg2_medName7'])}"/>
                </td>
                <td><input type="text" name="pg2_dose7" id="pg2_dose7"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_dose7'])}"/>
                </td>
                <td><input type="text" name="pg2_howOften7" id="pg2_howOften7"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_howOften7'])}"/></td>
                <td><input type="text" name="pg2_reason7" id="pg2_reason7"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg2_reason7'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_date8" id="pg2_date8"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_date8'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_date8_cal" alt="">
                </td>
                <td><input type="text" name="pg2_medName8" id="pg2_medName8"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg2_medName8'])}"/>
                </td>
                <td><input type="text" name="pg2_dose8" id="pg2_dose8"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_dose8'])}"/>
                </td>
                <td><input type="text" name="pg2_howOften8" id="pg2_howOften8"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_howOften8'])}"/></td>
                <td><input type="text" name="pg2_reason8" id="pg2_reason8"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg2_reason8'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_date9" id="pg2_date9"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_date9'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_date9_cal" alt="">
                </td>
                <td><input type="text" name="pg2_medName9" id="pg2_medName9"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg2_medName9'])}"/>
                </td>
                <td><input type="text" name="pg2_dose9" id="pg2_dose9"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_dose9'])}"/>
                </td>
                <td><input type="text" name="pg2_howOften9" id="pg2_howOften9"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_howOften9'])}"/></td>
                <td><input type="text" name="pg2_reason9" id="pg2_reason9"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg2_reason9'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_date10" id="pg2_date10"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_date10'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_date10_cal" alt="">
                </td>
                <td><input type="text" name="pg2_medName10" id="pg2_medName10"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg2_medName10'])}"/></td>
                <td><input type="text" name="pg2_dose10" id="pg2_dose10"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_dose10'])}"/>
                </td>
                <td><input type="text" name="pg2_howOften10"
                           id="pg2_howOften10" style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_howOften10'])}"/></td>
                <td><input type="text" name="pg2_reason10" id="pg2_reason10"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg2_reason10'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_date11" id="pg2_date11"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_date11'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_date11_cal" alt="">
                </td>
                <td><input type="text" name="pg2_medName11" id="pg2_medName11"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg2_medName11'])}"/></td>
                <td><input type="text" name="pg2_dose11" id="pg2_dose11"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_dose11'])}"/>
                </td>
                <td><input type="text" name="pg2_howOften11"
                           id="pg2_howOften11" style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_howOften11'])}"/></td>
                <td><input type="text" name="pg2_reason11" id="pg2_reason11"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg2_reason11'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_date12" id="pg2_date12"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_date12'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_date12_cal" alt="">
                </td>
                <td><input type="text" name="pg2_medName12" id="pg2_medName12"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg2_medName12'])}"/></td>
                <td><input type="text" name="pg2_dose12" id="pg2_dose12"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_dose12'])}"/>
                </td>
                <td><input type="text" name="pg2_howOften12"
                           id="pg2_howOften12" style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_howOften12'])}"/></td>
                <td><input type="text" name="pg2_reason12" id="pg2_reason12"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg2_reason12'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_date13" id="pg2_date13"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_date13'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_date13_cal" alt="">
                </td>
                <td><input type="text" name="pg2_medName13" id="pg2_medName13"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg2_medName13'])}"/></td>
                <td><input type="text" name="pg2_dose13" id="pg2_dose13"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_dose13'])}"/>
                </td>
                <td><input type="text" name="pg2_howOften13"
                           id="pg2_howOften13" style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_howOften13'])}"/></td>
                <td><input type="text" name="pg2_reason13" id="pg2_reason13"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg2_reason13'])}"/>
                </td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_date14" id="pg2_date14"
                           style="width: 80%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_date14'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif" id="pg2_date14_cal" alt="">
                </td>
                <td><input type="text" name="pg2_medName14" id="pg2_medName14"
                           style="width: 100%" size="30" maxlength="30"
                           value="${carlos:forHtmlAttribute(page.values['pg2_medName14'])}"/></td>
                <td><input type="text" name="pg2_dose14" id="pg2_dose14"
                           style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_dose14'])}"/>
                </td>
                <td><input type="text" name="pg2_howOften14"
                           id="pg2_howOften14" style="width: 100%" size="10" maxlength="10"
                           value="${carlos:forHtmlAttribute(page.values['pg2_howOften14'])}"/></td>
                <td><input type="text" name="pg2_reason14" id="pg2_reason14"
                           style="width: 100%" size="20" maxlength="20"
                           value="${carlos:forHtmlAttribute(page.values['pg2_reason14'])}"/>
                </td>
            </tr>
        </table>
        <table width="100%" border="0" cellpadding="0" cellspacing="10">
            <tr>
                <td width="96%" style="border-bottom: 1px solid black;"><br/>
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
                <td><input type="text" name="pg2_fluDate1" id="pg2_fluDate1"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fluDate1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg2_fluDate1_cal" alt=""></td>
                <td><input type="text" name="pg2_fluDate2" id="pg2_fluDate2"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fluDate2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg2_fluDate2_cal" alt=""></td>
                <td><input type="text" name="pg2_fluDate3" id="pg2_fluDate3"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fluDate3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg2_fluDate3_cal" alt=""></td>
                <td><input type="text" name="pg2_fluDate4" id="pg2_fluDate4"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fluDate4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg2_fluDate4_cal" alt=""></td>
                <td><input type="text" name="pg2_fluDate5" id="pg2_fluDate5"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fluDate5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg2_fluDate5_cal" alt=""></td>
                <td><input type="text" name="pg2_fluDate6" id="pg2_fluDate6"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fluDate6'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg2_fluDate6_cal" alt=""></td>
                <td><input type="text" name="pg2_fluDate7" id="pg2_fluDate7"
                           style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_fluDate7'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                id="pg2_fluDate7_cal" alt=""></td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_otherVac1" id="pg2_otherVac1"
                           style="width: 100%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_otherVac1'])}"/></td>
                <td><input type="text" name="pg2_other1Date1"
                           id="pg2_other1Date1" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other1Date1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other1Date1_cal" alt=""></td>
                <td><input type="text" name="pg2_other1Date2"
                           id="pg2_other1Date2" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other1Date2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other1Date2_cal" alt=""></td>
                <td><input type="text" name="pg2_other1Date3"
                           id="pg2_other1Date3" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other1Date3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other1Date3_cal" alt=""></td>
                <td><input type="text" name="pg2_other1Date4"
                           id="pg2_other1Date4" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other1Date4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other1Date4_cal" alt=""></td>
                <td><input type="text" name="pg2_other1Date5"
                           id="pg2_other1Date5" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other1Date5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other1Date5_cal" alt=""></td>
                <td><input type="text" name="pg2_other1Date6"
                           id="pg2_other1Date6" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other1Date6'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other1Date6_cal" alt=""></td>
                <td><input type="text" name="pg2_other1Date7"
                           id="pg2_other1Date7" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other1Date7'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other1Date7_cal" alt=""></td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_otherVac2" id="pg2_otherVac2"
                           style="width: 100%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_otherVac2'])}"/></td>
                <td><input type="text" name="pg2_other2Date1"
                           id="pg2_other2Date1" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other2Date1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other2Date1_cal" alt=""></td>
                <td><input type="text" name="pg2_other2Date2"
                           id="pg2_other2Date2" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other2Date2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other2Date2_cal" alt=""></td>
                <td><input type="text" name="pg2_other2Date3"
                           id="pg2_other2Date3" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other2Date3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other2Date3_cal" alt=""></td>
                <td><input type="text" name="pg2_other2Date4"
                           id="pg2_other2Date4" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other2Date4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other2Date4_cal" alt=""></td>
                <td><input type="text" name="pg2_other2Date5"
                           id="pg2_other2Date5" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other2Date5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other2Date5_cal" alt=""></td>
                <td><input type="text" name="pg2_other2Date6"
                           id="pg2_other2Date6" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other2Date6'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other2Date6_cal" alt=""></td>
                <td><input type="text" name="pg2_other2Date7"
                           id="pg2_other2Date7" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other2Date7'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other2Date7_cal" alt=""></td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_otherVac3" id="pg2_otherVac3"
                           style="width: 100%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_otherVac3'])}"/></td>
                <td><input type="text" name="pg2_other3Date1"
                           id="pg2_other3Date1" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other3Date1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other3Date1_cal" alt=""></td>
                <td><input type="text" name="pg2_other3Date2"
                           id="pg2_other3Date2" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other3Date2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other3Date2_cal" alt=""></td>
                <td><input type="text" name="pg2_other3Date3"
                           id="pg2_other3Date3" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other3Date3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other3Date3_cal" alt=""></td>
                <td><input type="text" name="pg2_other3Date4"
                           id="pg2_other3Date4" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other3Date4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other3Date4_cal" alt=""></td>
                <td><input type="text" name="pg2_other3Date5"
                           id="pg2_other3Date5" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other3Date5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other3Date5_cal" alt=""></td>
                <td><input type="text" name="pg2_other3Date6"
                           id="pg2_other3Date6" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other3Date6'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other3Date6_cal" alt=""></td>
                <td><input type="text" name="pg2_other3Date7"
                           id="pg2_other3Date7" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other3Date7'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other3Date7_cal" alt=""></td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_otherVac4" id="pg2_otherVac4"
                           style="width: 100%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_otherVac4'])}"/></td>
                <td><input type="text" name="pg2_other4Date1"
                           id="pg2_other4Date1" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other4Date1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other4Date1_cal" alt=""></td>
                <td><input type="text" name="pg2_other4Date2"
                           id="pg2_other4Date2" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other4Date2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other4Date2_cal" alt=""></td>
                <td><input type="text" name="pg2_other4Date3"
                           id="pg2_other4Date3" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other4Date3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other4Date3_cal" alt=""></td>
                <td><input type="text" name="pg2_other4Date4"
                           id="pg2_other4Date4" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other4Date4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other4Date4_cal" alt=""></td>
                <td><input type="text" name="pg2_other4Date5"
                           id="pg2_other4Date5" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other4Date5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other4Date5_cal" alt=""></td>
                <td><input type="text" name="pg2_other4Date6"
                           id="pg2_other4Date6" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other4Date6'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other4Date6_cal" alt=""></td>
                <td><input type="text" name="pg2_other4Date7"
                           id="pg2_other4Date7" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other4Date7'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other4Date7_cal" alt=""></td>
            </tr>
            <tr>
                <td><input type="text" name="pg2_otherVac5" id="pg2_otherVac5"
                           style="width: 100%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_otherVac5'])}"/></td>
                <td><input type="text" name="pg2_other5Date1"
                           id="pg2_other5Date1" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other5Date1'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other5Date1_cal" alt=""></td>
                <td><input type="text" name="pg2_other5Date2"
                           id="pg2_other5Date2" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other5Date2'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other5Date2_cal" alt=""></td>
                <td><input type="text" name="pg2_other5Date3"
                           id="pg2_other5Date3" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other5Date3'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other5Date3_cal" alt=""></td>
                <td><input type="text" name="pg2_other5Date4"
                           id="pg2_other5Date4" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other5Date4'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other5Date4_cal" alt=""></td>
                <td><input type="text" name="pg2_other5Date5"
                           id="pg2_other5Date5" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other5Date5'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other5Date5_cal" alt=""></td>
                <td><input type="text" name="pg2_other5Date6"
                           id="pg2_other5Date6" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other5Date6'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other5Date6_cal" alt=""></td>
                <td><input type="text" name="pg2_other5Date7"
                           id="pg2_other5Date7" style="width: 75%" size="10" maxlength="15"
                           value="${carlos:forHtmlAttribute(page.values['pg2_other5Date7'])}"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                              id="pg2_other5Date7_cal" alt=""></td>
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
                    <td align="right"><b><fmt:message key='form.bchp.edit'/></b><a
                            href="form/formbchppg1?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;formId=${carlos:forUriComponent(page.formId)}&amp;provNo=${carlos:forUriComponent(page.providerNo)}">HP
                        <font size=-2>(pg.1)</font></a> | HP <font size=-2>(pg.2)</font></td>
                </c:if>
            </tr>
        </table>
    </form>

    </body>
</html>
