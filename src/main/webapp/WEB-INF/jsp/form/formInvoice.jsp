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
<fmt:message key="global.javascript.calendar" var="calendarTexts"/>
<fmt:message key="global.msgWannaSave" var="msgWannaSave"/>
<fmt:message key="global.msgSaveExit" var="msgSaveExit"/>
<fmt:message key="global.msgNotSave" var="msgNotSave"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Personal Invoice</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/form/bcArStyle.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${calendarTexts}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/form/carlosClinicalPartA.js" defer="defer"/>
        <carlos:script src="/js/form/carlosInvoicePrint.js" defer="defer"/>
    </head>
    <body bgproperties="fixed" topmargin="0" leftmargin="1" rightmargin="1">
        <!--
        @oscar.formDB Table="formInvoice"
        @oscar.formDB Field="ID" Type="int(10)" Null="NOT NULL" Key="PRI" Default="" Extra="auto_increment"
        @oscar.formDB Field="demographic_no" Type="int(10)" Null="NOT NULL" Default="'0'"
        @oscar.formDB Field="provider_no" Type="int(10)" Null="" Default="NULL"
        @oscar.formDB Field="formCreated" Type="date" Null="" Default="NULL"
        @oscar.formDB Field="formEdited" Type="timestamp"
        -->
        <c:if test="${not page.accessDenied}">
            <form action="${pageContext.request.contextPath}/form/SaveForm" method="post"
                  data-start="clinical-part-a"
                  data-focus-window="true"
                  data-focus-field="invoiceTo"
                  data-reset-target="empty"
                  data-validate-age-fields="true"
                  data-restore-on-cancel="true"
                  data-msg-wanna-save="${carlos:forHtmlAttribute(msgWannaSave)}"
                  data-msg-save-exit="${carlos:forHtmlAttribute(msgSaveExit)}"
                  data-msg-not-save="${carlos:forHtmlAttribute(msgNotSave)}"
                  data-msg-type-number="You need type in a number in the field."
                  data-calendars='[{"inputField":"date_invoice","button":"date_invoice_cal"},{"inputField":"date_service","button":"date_service_cal"},{"inputField":"date_signature","button":"date_signature_cal"}]'>
                <input type="hidden" name="demographic_no"
                       value="${carlos:forHtmlAttribute(page.valueOrDefault('demographic_no', '0'))}"/>
                <input type="hidden" name="formCreated"
                       value="${carlos:forHtmlAttribute(page.valueOrDefault('formCreated', ''))}"/>
                <input type="hidden" name="form_class" value="Invoice"/>
                <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(page.link)}"/>
                <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(page.formId)}"/>
                <input type="hidden" name="provider_no"
                       value="${carlos:forHtmlAttribute(page.providerNo)}"/>
                <input type="hidden" name="submit" value="exit"/>

                <table class="Head hidePrint">
                    <tr>
                        <td align="left">
                            <input type="submit" value="<fmt:message key='global.save'/>"
                                   data-on-click="clinical.save"/>
                            <input type="submit" value="<fmt:message key='global.saveExit'/>"
                                   data-on-click="clinical.save-exit"/>
                            <input type="submit" value="<fmt:message key='global.btnExit'/>"
                                   data-on-click="clinical.exit"/>
                            <input type="submit" value="<fmt:message key='global.btnPrint'/>"
                                   data-on-click="clinical.print-invoice"/>
                        </td>
                    </tr>
                </table>

                <center>
                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                        <tr>
                            <td>
                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td width="50%"></td>
                                        <td valign="top">
                                            <table width="10%" border="0" cellspacing="0" cellpadding="0">
                                                <tr>
                                                    <td nowrap>Patient name:</td>
                                                    <td><input type="text" name="patientName" size="60"
                                                               maxlength="80"
                                                               value="${carlos:forHtmlAttribute(page.valueOrDefault('patientName', ''))}"
                                                               @oscar.formDB/></td>
                                                </tr>
                                                <tr>
                                                    <td>Address:</td>
                                                    <td><input type="text" name="c_address" size="60"
                                                               maxlength="80" value="${carlos:forHtmlAttribute(page.valueOrDefault('c_address', ''))}"
                                                               @oscar.formDB/> <input type="text" name="c_address2" size="60"
                                                                                      maxlength="80"
                                                                                      value="${carlos:forHtmlAttribute(page.valueOrDefault('c_address2', ''))}"
                                                                                      @oscar.formDB/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>Phone:</td>
                                                    <td><input type="text" name="c_phone" size="60"
                                                               maxlength="60" value="${carlos:forHtmlAttribute(page.valueOrDefault('c_phone', ''))}"
                                                               @oscar.formDB/></td>
                                                </tr>
                                                <tr>
                                                    <td>DOB:</td>
                                                    <td><input type="text" name="dateOfBirth" size="10"
                                                               maxlength="10"
                                                               value="${carlos:forHtmlAttribute(page.valueOrDefault('dateOfBirth', ''))}"
                                                               @oscar.formDB/> <input type="text" name="patientSex" size="1"
                                                                                      maxlength="6"
                                                                                      value="${carlos:forHtmlAttribute(page.valueOrDefault('patientSex', ''))}"
                                                                                      @oscar.formDB/></td>
                                                </tr>
                                                <tr>
                                                    <td nowrap>Health Number:</td>
                                                    <td><input type="text" name="c_phn" size="20" maxlength="20"
                                                               value="${carlos:forHtmlAttribute(page.valueOrDefault('c_phn', ''))}" @oscar.formDB/>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>

                                <table width="100%" border="0" cellspacing="0" cellpadding="0"
                                       bgcolor="#99CCFF">
                                    <tr>
                                        <th><font size="+2">INVOICE</font></th>
                                    </tr>
                                </table>

                                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                    <tr>
                                        <td nowrap width="10%">Date:</td>
                                        <td><input type="text" name="date_invoice" id="date_invoice"
                                                   readonly size="8" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.valueOrDefault('date_invoice', ''))}" @oscar.formDB
                                                   dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                        id="date_invoice_cal" alt="Calendar"/></td>
                                    </tr>
                                    <tr>
                                        <td nowrap>To:</td>
                                        <td><input type="text" name="invoiceTo" size="50"
                                                   maxlength="80" value="${carlos:forHtmlAttribute(page.valueOrDefault('invoiceTo', ''))}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td nowrap>Ref.:</td>
                                        <td><input type="text" name="invoiceRef" size="50"
                                                   maxlength="80" value="${carlos:forHtmlAttribute(page.valueOrDefault('invoiceRef', ''))}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td nowrap>Service date:</td>
                                        <td><input type="text" name="date_service" id="date_service"
                                                   readonly size="8" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.valueOrDefault('date_service', ''))}" @oscar.formDB
                                                   dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                        id="date_service_cal" alt="Calendar"/></td>
                                    </tr>
                                    <tr>
                                        <td nowrap>Service type:</td>
                                        <td><input type="text" name="serviceType" size="50"
                                                   maxlength="80" value="${carlos:forHtmlAttribute(page.valueOrDefault('serviceType', ''))}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td nowrap>Amount billed: $</td>
                                        <td><input type="text" name="amountBilled"
                                                   data-on-change="clinical.check-number" size="10" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.valueOrDefault('amountBilled', ''))}" @oscar.formDB/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td nowrap valign="top">Comments:</td>
                                        <td><textarea name="comments" style="width: 100%" cols="100"
                                                      rows="12" @oscar.formDB
                                                      dbType="text"><carlos:encode value="${page.valueOrDefault('comments', '')}" context="html"/></textarea>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td align="right">Dr.</td>
                                        <td><input type="text" name="signature" size="50"
                                                   maxlength="60"
                                                   value="${carlos:forHtmlAttribute(page.valueOrDefault('signature', page.providerName))}"
                                                   @oscar.formDB/></td>
                                    </tr>
                                    <tr>
                                        <td nowrap>Date:</td>
                                        <td><input type="text" name="date_signature"
                                                   id="date_signature" readonly size="8" maxlength="10"
                                                   value="${carlos:forHtmlAttribute(page.valueOrDefault('date_signature', ''))}"
                                                   @oscar.formDB dbType="date"/> <img src="${pageContext.request.contextPath}/images/cal.gif"
                                                                                      id="date_signature_cal" alt="Calendar"/></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </center>

                <table class="Head hidePrint">
                    <tr>
                        <td align="left">
                            <input type="submit" value="<fmt:message key='global.save'/>"
                                   data-on-click="clinical.save"/>
                            <input type="submit" value="<fmt:message key='global.saveExit'/>"
                                   data-on-click="clinical.save-exit"/>
                            <input type="submit" value="<fmt:message key='global.btnExit'/>"
                                   data-on-click="clinical.exit"/>
                            <input type="submit" value="<fmt:message key='global.btnPrint'/>"
                                   data-on-click="clinical.print-invoice"/>
                        </td>
                    </tr>
                </table>
            </form>
        </c:if>
    </body>
</html>
