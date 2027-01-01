<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    Modifications by CARLOS Contributors, 2027: migrated to script-free JSTL/EL rendering with external JS/CSS.
    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%--
  Page role: Renders BC Adjust Bill (`adjustBill.jsp`) for viewing and correcting one billing claim.
  Expected request model data: adjust (AdjustBillViewModel), adjustPage (AdjustBillPageViewModel),
  billTransactions, billTypeFragment, optional billTypeKey, close.
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="billing.billingCorrection.title" var="pageTitle"/>
<fmt:message key="global.javascript.calendar" var="calendarFile"/>
<fmt:message key="billing.billingCorrection.alert.maxCharacters" var="msgMaxCharacters"/>
<fmt:message key="billing.billingCorrection.alert.numeric" var="msgNumeric"/>
<fmt:message key="billing.billingCorrection.alert.belowMax" var="msgBelowMax"/>
<fmt:message key="billing.billingCorrection.alert.decimals" var="msgDecimals"/>
<fmt:message key="billing.billingCorrection.alert.selectWcbForm" var="msgSelectWcb"/>
<fmt:message key="billing.billingCorrection.alert.validBillingUnit" var="msgValidUnit"/>
<fmt:message key="billing.billingCorrection.alert.validServiceDate" var="msgValidDate"/>
<fmt:message key="encounter.Index.popupPage2Window" var="popupWindowName"/>
<fmt:message key="billing.billingCorrection.msgNoRecordFound" var="msgNoRecordFound"/>
<fmt:message key="billing.billingCorrection.msgOfficeClaimNo" var="msgOfficeClaimNo"/>
<fmt:message key="billing.billingCorrection.msgLastUpdate" var="msgLastUpdate"/>
<fmt:message key="billing.billingCorrection.msgCreator" var="msgCreator"/>
<fmt:message key="billing.billingCorrection.msgPatientInformation" var="msgPatientInfo"/>
<fmt:message key="provider.appointmentProviderAdminDay.msgMasterFile" var="msgMasterFile"/>
<fmt:message key="billing.billingCorrection.msgBillingInf" var="msgBillingInfo"/>
<fmt:message key="billing.billingCorrection.formServiceCode" var="msgServiceCode"/>
<fmt:message key="billing.billingCorrection.formDescription" var="msgDescription"/>
<fmt:message key="billing.billingCorrection.formUnit" var="msgUnit"/>
<fmt:message key="billing.billingCorrection.formFee" var="msgFee"/>
<fmt:message key="billing.billingCorrection.formInternalAdj" var="msgInternalAdj"/>
<fmt:message key="billing.billingCorrection.btnSearchUpdate" var="msgSearchUpdate"/>
<fmt:message key="billing.billingCorrection.btnRecalculate" var="msgRecalculate"/>
<fmt:message key="billing.billingCorrection.labelAmount" var="msgLabelAmount"/>
<fmt:message key="billing.billingCorrection.labelDebit" var="msgLabelDebit"/>
<fmt:message key="billing.billingCorrection.formDiagnosticCode" var="msgDiagnosticCode"/>
<fmt:message key="billing.billingCorrection.dx1" var="msgDx1"/>
<fmt:message key="billing.billingCorrection.dx2" var="msgDx2"/>
<fmt:message key="billing.billingCorrection.dx3" var="msgDx3"/>
<fmt:message key="billing.billingCorrection.msgSelectMSPReceivedDate" var="msgSelectMspReceivedDate"/>
<fmt:message key="billing.billingCorrection.btnReprocessBill" var="msgReprocessBill"/>
<fmt:message key="billing.billingCorrection.btnResubmitBill" var="msgResubmitBill"/>
<fmt:message key="billing.billingCorrection.btnReprocessAndResubmitBill" var="msgReprocessAndResubmitBill"/>
<fmt:message key="billing.billingCorrection.btnSettleBill" var="msgSettleBill"/>
<fmt:message key="billing.billingCorrection.btnRevertToPWE" var="msgRevertToPwe"/>
<fmt:message key="billing.billingCorrection.btnViewFullRecord" var="msgViewFullRecord"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><carlos:encode value="${pageTitle}"/></title>
    <carlos:stylesheet href="/share/calendar/calendar.css" title="win2k-cold-1"/>
    <carlos:stylesheet href="/css/billing/CA/BC/adjustBill.css"/>
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <c:choose>
        <c:when test="${calendarFile == 'calendar-fr.js'}">
            <carlos:script src="/share/calendar/lang/calendar-fr.js" defer="defer"/>
        </c:when>
        <c:when test="${calendarFile == 'calendar-es.js'}">
            <carlos:script src="/share/calendar/lang/calendar-es.js" defer="defer"/>
        </c:when>
        <c:when test="${calendarFile == 'calendar-pl.js'}">
            <carlos:script src="/share/calendar/lang/calendar-pl.js" defer="defer"/>
        </c:when>
        <c:when test="${calendarFile == 'calendar-pt.js'}">
            <carlos:script src="/share/calendar/lang/calendar-pt.js" defer="defer"/>
        </c:when>
        <c:otherwise>
            <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
        </c:otherwise>
    </c:choose>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlos-ajax.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <%-- The WCB form list loaded into #wcbForms explains its requirements with data-carlos-tooltip-* hints. --%>
    <carlos:script src="/share/javascript/carlos-tooltip.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/adjustBill.js" defer="defer"/>
</head>
<body class="bc-adjust-white-bg"
      data-start="billing.bc.adjustBill.init"
      data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
      data-demo-no="${carlos:forHtmlAttribute(adjustPage.demoNo())}"
      data-billing-code="${carlos:forHtmlAttribute(adjustPage.fields()['billingCode'])}"
      data-gst="${carlos:forHtmlAttribute(adjustPage.gstNumeric())}"
      data-wcb-bill="${carlos:forHtmlAttribute(adjustPage.wcbBill())}"
      data-wcb-id="${carlos:forHtmlAttribute(adjustPage.wcbId())}"
      data-cur-year="${carlos:forHtmlAttribute(adjustPage.curYear())}"
      data-cur-month="${carlos:forHtmlAttribute(adjustPage.curMonth())}"
      data-close-on-load="${carlos:forHtmlAttribute(close)}"
      data-msg-max-characters="${carlos:forHtmlAttribute(msgMaxCharacters)}"
      data-msg-numeric="${carlos:forHtmlAttribute(msgNumeric)}"
      data-msg-below-max="${carlos:forHtmlAttribute(msgBelowMax)}"
      data-msg-decimals="${carlos:forHtmlAttribute(msgDecimals)}"
      data-msg-select-wcb="${carlos:forHtmlAttribute(msgSelectWcb)}"
      data-msg-valid-unit="${carlos:forHtmlAttribute(msgValidUnit)}"
      data-msg-valid-date="${carlos:forHtmlAttribute(msgValidDate)}">
<table width="100%" border="0" cellspacing="0" cellpadding="0">
    <tr class="bc-adjust-banner-row">
        <td height="40" width="10%"></td>
        <td width="90%" align="left">
            <p><span class="bc-adjust-banner-title">CARLOS <fmt:message key="billing.billingCorrection.msgBillingCorrection"/></span></p>
        </td>
    </tr>
</table>
<c:choose>
    <c:when test="${not adjustPage.found()}">
        <table width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr>
                <td height="40" width="10%"><carlos:encode value="${msgNoRecordFound}"/></td>
            </tr>
        </table>
    </c:when>
    <c:otherwise>
        <table width="100%" border="0" class="bc-adjust-white-bg">
            <tr>
                <td align="left" class="bCellData"><carlos:encode value="${msgOfficeClaimNo}"/></td>
                <td class="bCellData"><carlos:encode value="${adjustPage.billingMasterNo()}" context="html"/></td>
                <td align="left" class="bCellData">
                    <span class="bc-adjust-last-update"><carlos:encode value="${msgLastUpdate}"/>: <carlos:encode value="${adjustPage.updateDate()}" context="html"/></span>
                </td>
                <td align="right" class="bCellData">
                    <carlos:encode value="${msgCreator}"/>: <carlos:encode value="${adjustPage.creatorName()}" context="html"/>
                </td>
            </tr>
        </table>

        <table>
            <c:forEach var="rejReason" items="${adjustPage.rejectionRecords()}">
                <tr>
                    <td><carlos:encode value="${rejReason}" context="html"/></td>
                </tr>
            </c:forEach>
        </table>

        <form name="reprocessBilling"
              action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/reprocessBillSave"
              method="post"
              data-on-submit="billing.bc.adjustBill.checkSubmit">
            <input type="hidden" name="correctionVersion" value="${carlos:forHtmlAttribute(adjust.version())}"/>
            <table width="100%" border="0">
                <tr class="bc-adjust-section-row">
                    <td height="21" colspan="2" class="bCellData">
                        <carlos:encode value="${msgPatientInfo}"/>
                        <input type="hidden" name="billingmasterNo" value="${carlos:forHtmlAttribute(adjustPage.billingMasterNo())}"/>
                        <c:if test="${adjustPage.showViewInvoice()}">
                            <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/billingViewReceipt?billing_no=${carlos:forUriComponent(adjustPage.invoiceNo())}"
                               data-on-click="open-window" data-window="attachment" data-window-size="800x800">View Invoice</a>
                        </c:if>
                    </td>
                </tr>
                <tr>
                    <td width="54%" class="bCellData">
                        Patient Name:
                        <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(adjustPage.demoNo())}"
                           data-on-click="open-window"
                           data-window="${carlos:forHtmlAttribute(popupWindowName)}"
                           data-window-size="800x700"
                           title="${carlos:forHtmlAttribute(msgMasterFile)}">
                            <carlos:encode value="${adjustPage.demoName()}" context="html"/>
                        </a>
                        <input type="hidden" name="demo_name" value="${carlos:forHtmlAttribute(adjustPage.demoName())}"/>
                    </td>
                    <td width="46%" class="bCellData">Health# :
                        <carlos:encode value="${adjustPage.healthDisplay()}" context="html"/>
                        Type
                        <carlos:encode value="${adjustPage.hcType()}" context="html"/>
                    </td>
                </tr>
                <tr class="bc-adjust-alt-row">
                    <td class="bCellData">
                        Sex: <carlos:encode value="${adjustPage.demoSex()}" context="html"/>
                        <input type="hidden" name="demo_sex" value="${carlos:forHtmlAttribute(adjustPage.demoSex())}"/>
                        <input type="hidden" name="hc_sex" value="${carlos:forHtmlAttribute(adjustPage.hcSex())}"/>
                    </td>
                    <td class="bCellData">
                        D.O.B. : <carlos:encode value="${adjustPage.demoDob()}" context="html"/>
                        <input type="hidden" name="xml_dob" value="${carlos:forHtmlAttribute(adjustPage.demoDob())}"/>
                    </td>
                </tr>
                <tr>
                    <td class="bCellData">
                        Address: <carlos:encode value="${adjustPage.demoAddress()}" context="html"/>
                        <input type="hidden" name="demo_address" value="${carlos:forHtmlAttribute(adjustPage.demoAddress())}"/>
                    </td>
                    <td class="bCellData">
                        City: <carlos:encode value="${adjustPage.demoCity()}" context="html"/>
                        <input type="hidden" name="demo_city" value="${carlos:forHtmlAttribute(adjustPage.demoCity())}"/>
                    </td>
                </tr>
                <tr class="bc-adjust-alt-row">
                    <td class="bCellData">
                        Province: <carlos:encode value="${adjustPage.demoProvince()}" context="html"/>
                        <input type="hidden" name="demo_province" value="${carlos:forHtmlAttribute(adjustPage.demoProvince())}"/>
                    </td>
                    <td class="bCellData">
                        Postal Code: <carlos:encode value="${adjustPage.demoPostal()}" context="html"/>
                        <input type="hidden" name="demo_postal" value="${carlos:forHtmlAttribute(adjustPage.demoPostal())}"/>
                    </td>
                </tr>
            </table>

            <table width="100%" border="0">
                <tr class="bc-adjust-section-row">
                    <td colspan="2" class="bCellData">
                        <carlos:encode value="${msgBillingInfo}"/>
                        Data Center <carlos:encode value="${adjustPage.fields()['datacenter']}" context="html"/>
                        Payee Number: <carlos:encode value="${adjustPage.fields()['payeeNo']}" context="html"/>
                        Practitioner Number: <carlos:encode value="${adjustPage.fields()['practitionerNo']}" context="html"/>
                        Bill Type: <carlos:encode value="${adjustPage.invoiceBillingType()}" context="html"/>
                    </td>
                </tr>
                <tr>
                    <td class="bCellData">
                        <!-- includes the Billing Type Drop Down List -->
                        <jsp:include flush="false" page="billType_frag.jsp">
                            <jsp:param name="BillType" value="${adjustPage.billType()}"/>
                        </jsp:include>
                    </td>
                    <td class="bCellData">
                        <table>
                            <tr>
                                <td><a href="#" id="hlSDate">Billing Date:</a></td>
                                <td>To:</td>
                            </tr>
                            <tr>
                                <td>
                                    <input type="text" class="bc-adjust-small" id="serviceDate" name="serviceDate"
                                           value="${carlos:forHtmlAttribute(adjustPage.fields()['serviceDate'])}"/>
                                </td>
                                <td>
                                    <input type="text" name="serviceToDay"
                                           value="${carlos:forHtmlAttribute(adjustPage.fields()['serviceToDay'])}"
                                           size="2" maxlength="2"/>
                                </td>
                            </tr>
                        </table>
                    </td>
                </tr>
                <tr class="bc-adjust-alt-row">
                    <td width="54%" class="bCellData">
                        Clarification Code:
                        <input type="text" name="locationVisit"
                               value="${carlos:forHtmlAttribute(adjustPage.fields()['clarificationCode'])}"
                               maxlength="2" size="2"/>
                    </td>
                    <td width="46%" class="bCellData">
                        Billing Physician#:
                        <select class="bc-adjust-small" name="providerNo" id="providerNo">
                            <option value="">--- Select Provider ---</option>
                            <c:forEach var="physician" items="${adjustPage.physicians()}">
                                <option value="${carlos:forHtmlAttribute(physician.code())}"<c:if test="${physician.picked()}"> selected="selected"</c:if>><carlos:encode value="${physician.label()}" context="html"/></option>
                            </c:forEach>
                        </select>
                        <input type="hidden" name="xml_provider_no" value="${carlos:forHtmlAttribute(adjustPage.providerNo())}"/>
                    </td>
                </tr>
                <tr>
                    <td width="54%" class="bCellData">
                        Visit Type:
                        <input type="hidden" name="xml_visittype" value="${carlos:forHtmlAttribute(adjustPage.visitType())}"/>
                        <select name="serviceLocation" class="bc-adjust-visit-select">
                            <c:forEach var="visit" items="${adjustPage.visitTypes()}">
                                <option value="${carlos:forHtmlAttribute(visit.code())}"<c:if test="${visit.picked()}"> selected="selected"</c:if>><carlos:encode value="${visit.label()}" context="html"/></option>
                            </c:forEach>
                        </select>
                    </td>
                    <td width="46%" class="bCellData">
                        <input type="hidden" name="xml_visitdate" value="${carlos:forHtmlAttribute(adjustPage.visitDate())}"/>
                        <a href="#" data-on-click="billing.bc.adjustBill.calendarPopup">Admission Date:</a>
                        <input type="text" class="bc-adjust-small" name="xml_vdate" value="${carlos:forHtmlAttribute(adjustPage.visitDate())}"/>
                    </td>
                </tr>
                <tr>
                    <td class="bCellData">Dependent Number:
                        <select name="dependentNo">
                            <c:forEach var="opt" items="${adjustPage.dependentOptions()}">
                                <option value="${carlos:forHtmlAttribute(opt.code())}"<c:if test="${opt.picked()}"> selected="selected"</c:if>><carlos:encode value="${opt.label()}" context="html"/></option>
                            </c:forEach>
                        </select>
                    </td>
                    <td class="bCellData">New Program Ind:
                        <input type="text" name="newProgram" value="${carlos:forHtmlAttribute(adjustPage.fields()['newProgram'])}" size="2" maxlength="2"/>
                    </td>
                </tr>
                <tr>
                    <td class="bCellData">After Hours:
                        <select name="afterHours">
                            <c:forEach var="opt" items="${adjustPage.afterHoursOptions()}">
                                <option value="${carlos:forHtmlAttribute(opt.code())}"<c:if test="${opt.picked()}"> selected="selected"</c:if>><carlos:encode value="${opt.label()}" context="html"/></option>
                            </c:forEach>
                        </select>
                    </td>
                    <td class="bCellData">Time Call Received
                        <input type="text" name="timeCallRec" value="${carlos:forHtmlAttribute(adjustPage.fields()['timeCall'])}" size="4" maxlength="4"/>
                        <input type="hidden" name="anatomicalArea" value="${carlos:forHtmlAttribute(adjustPage.fields()['anatomicalArea'])}"/>
                    </td>
                </tr>
                <tr>
                    <td class="bCellData">Service Time Start
                        <input type="text" name="startTime" value="${carlos:forHtmlAttribute(adjustPage.fields()['serviceStartTime'])}" size="4" maxlength="4"/></td>
                    <td class="bCellData">Service Time Finish
                        <input type="text" name="finishTime" value="${carlos:forHtmlAttribute(adjustPage.fields()['serviceEndTime'])}" size="4" maxlength="4"/></td>
                </tr>
                <tr>
                    <td class="bCellData">MVA
                        <select name="mvaClaim">
                            <c:forEach var="opt" items="${adjustPage.mvaOptions()}">
                                <option value="${carlos:forHtmlAttribute(opt.code())}"<c:if test="${opt.picked()}"> selected="selected"</c:if>><carlos:encode value="${opt.label()}" context="html"/></option>
                            </c:forEach>
                        </select>
                    </td>
                    <td class="bCellData">ICBC Claim Num:
                        <input type="text" name="icbcClaim" value="${carlos:forHtmlAttribute(adjustPage.fields()['icbcClaimNo'])}" size="8" maxlength="8"/></td>
                </tr>
                <tr>
                    <td class="bCellData">Facility Number
                        <input type="text" name="facilityNum" value="${carlos:forHtmlAttribute(adjustPage.fields()['facilityNo'])}" size="5" maxlength="5"/></td>
                    <td class="bCellData">Facility Sub Number
                        <input type="text" name="facilitySubNum" value="${carlos:forHtmlAttribute(adjustPage.fields()['facilitySubNo'])}" size="5" maxlength="5"/></td>
                </tr>
            </table>

            <table width="100%" border="1">
                <tr class="bc-adjust-section-row">
                    <td class="bCellData"><carlos:encode value="${msgServiceCode}"/></td>
                    <td width="50%" class="bCellData"><carlos:encode value="${msgDescription}"/></td>
                    <td class="bCellData"><carlos:encode value="${msgUnit}"/></td>
                    <td class="bCellData">
                        <div align="right"><carlos:encode value="${msgFee}"/></div>
                    </td>
                    <td class="bCellData"><carlos:encode value="${msgInternalAdj}"/></td>
                </tr>
                <tr>
                    <td class="bCellData">
                        <input type="text" class="bc-adjust-small" name="service_code"
                               value="${carlos:forHtmlAttribute(adjustPage.fields()['billingCode'])}" size="10"/>
                        <input type="button"
                               data-on-click="billing.bc.adjustBill.searchFeeItem"
                               value="${carlos:forHtmlAttribute(msgSearchUpdate)}"/>
                    </td>
                    <td width="50%" class="bCellData">
                        <span id="description"><carlos:encode value="${adjustPage.serviceDesc()}" context="html"/></span>
                        ($<span id="valueDisplay"><carlos:encode value="${adjustPage.billValue()}" context="html"/></span>)
                        <input type="hidden" value="${carlos:forHtmlAttribute(adjustPage.billValue())}" id="billValue"/>
                        <input type="hidden" value="${carlos:forHtmlAttribute(adjustPage.gstFlag())}" id="isGst"/>
                        <input type="button" value="${carlos:forHtmlAttribute(msgRecalculate)}" data-on-click="billing.bc.adjustBill.recalculate"/>
                        <small class="${adjustPage.gstFlag() ? 'bc-adjust-gst' : 'bc-adjust-gst-hidden'}" id="currentGST"><carlos:encode value="${adjustPage.gstDisplay()}" context="html"/></small>
                        <input type="hidden" name="gstTotal" id="gstTotal" value="${carlos:forHtmlAttribute(adjustPage.gstTotal())}"/>
                    </td>
                    <td class="bCellData">
                        <input type="text" class="bc-adjust-small" name="billingUnit"
                               value="${carlos:forHtmlAttribute(adjustPage.fields()['billingUnit'])}" size="6" maxlength="6" id="billingUnit"/>
                    </td>
                    <td class="bCellData" nowrap="nowrap">
                        <div align="right">
                            <input type="text" class="bc-adjust-small" size="8" maxlength="8" name="billingAmount"
                                   value="${carlos:forHtmlAttribute(adjustPage.fields()['billAmount'])}"
                                   data-on-change="billing.bc.adjustBill.validateAndGst" id="billingAmount"/>
                        </div>
                    </td>
                    <td>
                        <label>
                            <carlos:encode value="${msgLabelAmount}"/>
                            <input name="adjAmount" type="text" size="7" maxlength="7"/>
                        </label>
                        <label>
                            <input type="checkbox" name="adjType" value="1"/>
                            <carlos:encode value="${msgLabelDebit}"/>
                        </label>
                    </td>
                </tr>
            </table>

            <table width="100%" border="1">
                <tr>
                    <td colspan="2" width="75%">
                        <table width="100%">
                            <tr class="bc-adjust-section-row">
                                <td colspan="2" class="bCellData"><carlos:encode value="${msgDiagnosticCode}"/></td>
                            </tr>
                            <tr>
                                <td class="bCellData">
                                    <a href="#" data-on-click="billing.bc.adjustBill.attachDx" data-field="dx1"><carlos:encode value="${msgDx1}"/></a>
                                    <input type="text" name="dx1"
                                           data-on-click="billing.bc.adjustBill.checkSubmitClick"
                                           value="${carlos:forHtmlAttribute(adjustPage.fields()['dxCode1'])}"
                                           size="10"/>
                                </td>
                                <td><carlos:encode value="${adjustPage.dx1Desc()}" context="html"/></td>
                            </tr>
                            <tr>
                                <td class="bCellData">
                                    <a href="#" data-on-click="billing.bc.adjustBill.attachDx" data-field="dx2"><carlos:encode value="${msgDx2}"/></a>
                                    <input type="text" name="dx2"
                                           data-on-click="billing.bc.adjustBill.checkSubmitClick"
                                           value="${carlos:forHtmlAttribute(adjustPage.fields()['dxCode2'])}"
                                           size="10"/>
                                </td>
                                <td><carlos:encode value="${adjustPage.dx2Desc()}" context="html"/></td>
                            </tr>
                            <tr>
                                <td class="bCellData">
                                    <a href="#" data-on-click="billing.bc.adjustBill.attachDx" data-field="dx3"><carlos:encode value="${msgDx3}"/></a>
                                    <input type="text" name="dx3"
                                           data-on-click="billing.bc.adjustBill.checkSubmitClick"
                                           value="${carlos:forHtmlAttribute(adjustPage.fields()['dxCode3'])}"
                                           size="10"/>
                                </td>
                                <td><carlos:encode value="${adjustPage.dx3Desc()}" context="html"/></td>
                            </tr>
                        </table>
                    </td>
                    <td colspan="2" valign="top">
                        <table width="100%">
                            <tr class="bc-adjust-section-row">
                                <td colspan="2" class="bCellData">Referrals</td>
                            </tr>
                            <tr>
                                <td class="bCellData">1.
                                    <select name="referalPracCD1">
                                        <c:forEach var="opt" items="${adjustPage.referralCd1Options()}">
                                            <option value="${carlos:forHtmlAttribute(opt.code())}"<c:if test="${opt.picked()}"> selected="selected"</c:if>><carlos:encode value="${opt.label()}" context="html"/></option>
                                        </c:forEach>
                                    </select>
                                </td>
                                <td class="bCellData">
                                    <input type="button" data-on-click="billing.bc.adjustBill.attachReferral" data-field="referalPrac1" value="Search"/>
                                    <input type="text" name="referalPrac1" value="${carlos:forHtmlAttribute(adjustPage.fields()['referralNo1'])}" size="5" maxlength="5"/>
                                </td>
                            </tr>
                            <tr>
                                <td class="bCellData">2.
                                    <select name="referalPracCD2">
                                        <c:forEach var="opt" items="${adjustPage.referralCd2Options()}">
                                            <option value="${carlos:forHtmlAttribute(opt.code())}"<c:if test="${opt.picked()}"> selected="selected"</c:if>><carlos:encode value="${opt.label()}" context="html"/></option>
                                        </c:forEach>
                                    </select>
                                </td>
                                <td class="bCellData">
                                    <input type="button" data-on-click="billing.bc.adjustBill.attachReferral" data-field="referalPrac2" value="Search"/>
                                    <input type="text" name="referalPrac2" value="${carlos:forHtmlAttribute(adjustPage.fields()['referralNo2'])}" size="5" maxlength="5"/>
                                </td>
                            </tr>
                        </table>
                    </td>
                </tr>
                <tr>
                    <td class="bCellData">Payment Mode</td>
                    <td class="bCellData">
                        <select name="paymentMode">
                            <c:forEach var="opt" items="${adjustPage.paymentModeOptions()}">
                                <option value="${carlos:forHtmlAttribute(opt.code())}"<c:if test="${opt.picked()}"> selected="selected"</c:if>><carlos:encode value="${opt.label()}" context="html"/></option>
                            </c:forEach>
                        </select>
                    </td>
                    <td class="bCellData">Submission Code</td>
                    <td class="bCellData">
                        <select name="submissionCode" data-on-change="billing.bc.adjustBill.checkDebitRequest">
                            <c:forEach var="opt" items="${adjustPage.submissionCodeOptions()}">
                                <option value="${carlos:forHtmlAttribute(opt.code())}"<c:if test="${opt.picked()}"> selected="selected"</c:if>><carlos:encode value="${opt.label()}" context="html"/></option>
                            </c:forEach>
                        </select>
                    </td>
                </tr>
                <tr>
                    <td class="bCellData" colspan="4">
                        <div id="DEBITREQUEST">
                            Select sequence number you would like to debit
                            <input name="debitRequestSeqNum" type="text" maxlength="7" size="7"
                                   value="${carlos:forHtmlAttribute(adjust.debit().sequence())}"/>
                            <br/>
                            <carlos:encode value="${msgSelectMspReceivedDate}"/>
                            <input id="debitRequestDate" name="debitRequestDate" type="text" maxlength="8" size="8"
                                   value="${carlos:forHtmlAttribute(adjust.debit().day())}"/>
                            <a id="hlADate"><img title="Calendar" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/cal.gif" alt="Calendar" border="0"/></a>
                        </div>
                    </td>
                </tr>
                <tr>
                    <td class="bCellData">Correspondence Code</td>
                    <td class="bCellData">
                        <select name="correspondenceCode" data-on-change="billing.bc.adjustBill.correspondenceNote">
                            <c:forEach var="opt" items="${adjustPage.correspondenceCodeOptions()}">
                                <option value="${carlos:forHtmlAttribute(opt.code())}"<c:if test="${opt.picked()}"> selected="selected"</c:if>><carlos:encode value="${opt.label()}" context="html"/></option>
                            </c:forEach>
                        </select>
                    </td>
                    <td class="bCellData">Insurer Code</td>
                    <td class="bCellData">
                        <select name="insurerCode">
                            <c:forEach var="opt" items="${adjustPage.insurerCodeOptions()}">
                                <option value="${carlos:forHtmlAttribute(opt.code())}"<c:if test="${opt.picked()}"> selected="selected"</c:if>><carlos:encode value="${opt.label()}" context="html"/></option>
                            </c:forEach>
                        </select>
                    </td>
                </tr>
                <tr>
                    <td class="bCellData">Claim Short Comment</td>
                    <td><input type="text" name="shortComment" value="${carlos:forHtmlAttribute(adjustPage.fields()['claimComment'])}" size="20" maxlength="20"/></td>
                    <td class="bCellData">Note</td>
                    <td>
                        <div id="CORRESPONDENCENOTE">
                            <textarea cols="60" rows="5" name="notes" data-on-keyup="billing.bc.adjustBill.checkTextLimit" data-max-length="400"><carlos:encode value="${adjustPage.correspondenceNote()}" context="html"/></textarea>
                        </div>
                    </td>
                </tr>
                <tr valign="top">
                    <td>
                        <table width="100%">
                            <tr class="bc-adjust-section-row">
                                <td class="bCellData"><label for="messageNotes">Billing Notes</label></td>
                            </tr>
                            <tr>
                                <td colspan="3">
                                    <textarea cols="60" rows="5" id="messageNotes" name="messageNotes"><carlos:encode value="${adjustPage.messageNotes()}" context="html"/></textarea>
                                </td>
                                <td></td>
                            </tr>
                        </table>
                    </td>
                    <td colspan="3">
                        <jsp:include flush="false" page="billTransactions.jsp">
                            <jsp:param name="billMasterNo" value="${adjustPage.billingMasterNo()}"/>
                        </jsp:include>
                    </td>
                </tr>
                <c:choose>
                    <c:when test="${not adjustPage.settled()}">
                        <tr>
                            <td colspan="4" class="bCellData">
                                <button type="submit" id="saveBill"><carlos:encode value="${msgReprocessBill}"/></button>
                                <button type="submit" id="resubmitBill" formaction="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/reprocessBillResubmit"><carlos:encode value="${msgResubmitBill}"/></button>
                                <button type="submit" id="reprocessAndReSubmitBill" formaction="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/reprocessBillResubmitAndClose"><carlos:encode value="${msgReprocessAndResubmitBill}"/></button>
                                <button type="submit" id="settleBill" formaction="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/reprocessBillSettle"><carlos:encode value="${msgSettleBill}"/></button>
                            </td>
                        </tr>
                    </c:when>
                    <c:otherwise>
                        <tr>
                            <td colspan="4" class="bCellData">
                                <button type="submit" id="submitButton" class="bc-adjust-hidden" disabled="disabled"
                                        formaction="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/reprocessBillResubmitAndClose"><carlos:encode value="${msgReprocessAndResubmitBill}"/></button>
                                <c:if test="${not adjustPage.privateBill()}">
                                    <button type="submit" id="revertToPwe" formaction="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/reprocessBillRevertToPaidWithExplanation"><carlos:encode value="${msgRevertToPwe}"/></button>
                                </c:if>
                            </td>
                        </tr>
                    </c:otherwise>
                </c:choose>
            </table>
            <div id="wcbForms"></div>
        </form>

        <a href="#" data-on-click="billing.bc.adjustBill.showRecord"><carlos:encode value="${msgViewFullRecord}"/></a>
        <div class="bc-adjust-hidden" id="SENDRECORD">
            <table border="1">
                <tr>
                    <td>Name</td>
                    <td>Value</td>
                    <td>Size</td>
                    <td>Shown</td>
                </tr>
                <tr><td>Data-Center</td><td><carlos:encode value="${adjustPage.fields()['datacenter']}" context="html"/></td><td>5</td><td>Y</td></tr>
                <tr><td>PAYEE-NUM</td><td><carlos:encode value="${adjustPage.fields()['payeeNo']}" context="html"/></td><td>5</td><td>Y</td></tr>
                <tr><td>Practitioner Number</td><td><carlos:encode value="${adjustPage.fields()['practitionerNo']}" context="html"/></td><td>5</td><td></td></tr>
                <tr><td>PHN</td><td><carlos:encode value="${adjustPage.fields()['phn']}" context="html"/></td><td>10</td><td>Y</td></tr>
                <tr><td>Name Verify</td><td><carlos:encode value="${adjustPage.fields()['nameVerify']}" context="html"/></td><td>4</td><td>Y</td></tr>
                <tr><td>Dependent Number</td><td><carlos:encode value="${adjustPage.fields()['dependentNum']}" context="html"/></td><td>2</td><td>Y</td></tr>
                <tr><td>Billed Units</td><td><carlos:encode value="${adjustPage.fields()['billingUnit']}" context="html"/></td><td>3</td><td>Y</td></tr>
                <tr><td>Service Clarification code</td><td><carlos:encode value="${adjustPage.fields()['clarificationCode']}" context="html"/></td><td>2</td><td>Y</td></tr>
                <tr><td>Anatomical Area</td><td><carlos:encode value="${adjustPage.fields()['anatomicalArea']}" context="html"/></td><td>2</td><td>Y</td></tr>
                <tr><td>After Hours</td><td><carlos:encode value="${adjustPage.fields()['afterHour']}" context="html"/></td><td>1</td><td>Y</td></tr>
                <tr><td>New Program Ind</td><td><carlos:encode value="${adjustPage.fields()['newProgram']}" context="html"/></td><td>2</td><td>Y</td></tr>
                <tr><td>Billed Fee Item</td><td><carlos:encode value="${adjustPage.fields()['billingCode']}" context="html"/></td><td>5</td><td>Y</td></tr>
                <tr><td>Billed Amount</td><td><carlos:encode value="${adjustPage.fields()['billAmount']}" context="html"/></td><td>5</td><td>Y</td></tr>
                <tr><td>Payment Mode</td><td><carlos:encode value="${adjustPage.fields()['paymentMode']}" context="html"/></td><td>1</td><td>Y</td></tr>
                <tr><td>Service Date</td><td><carlos:encode value="${adjustPage.fields()['serviceDate']}" context="html"/></td><td>8</td><td>Y</td></tr>
                <tr><td>Service to Day</td><td><carlos:encode value="${adjustPage.fields()['serviceToDay']}" context="html"/></td><td>2</td><td>Y</td></tr>
                <tr><td>Submission Code</td><td><carlos:encode value="${adjustPage.fields()['submissionCode']}" context="html"/></td><td>1</td><td>Y</td></tr>
                <tr><td>Ex Submission Code</td><td><carlos:encode value="${adjustPage.fields()['extendedSubmissionCode']}" context="html"/></td><td>1</td><td></td></tr>
                <tr><td>Diag Code 1</td><td><carlos:encode value="${adjustPage.fields()['dxCode1']}" context="html"/></td><td>5</td><td>Y</td></tr>
                <tr><td>Diag Code 2</td><td><carlos:encode value="${adjustPage.fields()['dxCode2']}" context="html"/></td><td>5</td><td>Y</td></tr>
                <tr><td>Diag Code 3</td><td><carlos:encode value="${adjustPage.fields()['dxCode3']}" context="html"/></td><td>5</td><td>Y</td></tr>
                <tr><td>Diag Expansion</td><td><carlos:encode value="${adjustPage.fields()['dxExpansion']}" context="html"/></td><td>15</td><td></td></tr>
                <tr><td>Service Location</td><td><carlos:encode value="${adjustPage.fields()['serviceLocation']}" context="html"/></td><td>1</td><td></td></tr>
                <tr><td>Referal Practitioner CD</td><td><carlos:encode value="${adjustPage.fields()['referralFlag1']}" context="html"/></td><td>1</td><td>Y</td></tr>
                <tr><td>Referal Practitioner</td><td><carlos:encode value="${adjustPage.fields()['referralNo1']}" context="html"/></td><td>5</td><td>Y</td></tr>
                <tr><td>Referal Practitioner CD</td><td><carlos:encode value="${adjustPage.fields()['referralFlag2']}" context="html"/></td><td>1</td><td>Y</td></tr>
                <tr><td>Referal Practitioner</td><td><carlos:encode value="${adjustPage.fields()['referralNo2']}" context="html"/></td><td>5</td><td>Y</td></tr>
                <tr><td>Time Call Received</td><td><carlos:encode value="${adjustPage.fields()['timeCall']}" context="html"/></td><td>4</td><td>Y</td></tr>
                <tr><td>Service Time Start</td><td><carlos:encode value="${adjustPage.fields()['serviceStartTime']}" context="html"/></td><td>4</td><td>Y</td></tr>
                <tr><td>Service Time Finish</td><td><carlos:encode value="${adjustPage.fields()['serviceEndTime']}" context="html"/></td><td>4</td><td>Y</td></tr>
                <tr><td>Birth Date</td><td><carlos:encode value="${adjustPage.fields()['birthDate']}" context="html"/></td><td>8</td><td>Y</td></tr>
                <tr><td>Office Number</td><td><carlos:encode value="${adjustPage.fields()['officeNumber']}" context="html"/></td><td>7</td><td>Y</td></tr>
                <tr><td>Correspondence Code</td><td><carlos:encode value="${adjustPage.fields()['correspondenceCode']}" context="html"/></td><td>1</td><td>Y</td></tr>
                <tr><td>Claim Short Comment</td><td><carlos:encode value="${adjustPage.fields()['claimComment']}" context="html"/></td><td>20</td><td>Y</td></tr>
                <tr><td>MVA Claim Code</td><td><carlos:encode value="${adjustPage.fields()['mvaClaimCode']}" context="html"/></td><td>1</td><td>Y</td></tr>
                <tr><td>ICBC Claim Num</td><td><carlos:encode value="${adjustPage.fields()['icbcClaimNo']}" context="html"/></td><td>8</td><td>Y</td></tr>
                <tr><td>MSP File Num</td><td><carlos:encode value="${adjustPage.fields()['originalClaim']}" context="html"/></td><td>20</td><td></td></tr>
                <tr><td>Facility Num</td><td><carlos:encode value="${adjustPage.fields()['facilityNo']}" context="html"/></td><td>5</td><td>Y</td></tr>
                <tr><td>Facility Sub Num</td><td><carlos:encode value="${adjustPage.fields()['facilitySubNo']}" context="html"/></td><td>5</td><td>Y</td></tr>
                <tr><td>Insurer Code</td><td><carlos:encode value="${adjustPage.fields()['oinInsurerCode']}" context="html"/></td><td>2</td><td>Y</td></tr>
                <tr><td>Registration Num</td><td><carlos:encode value="${adjustPage.fields()['oinRegistrationNo']}" context="html"/></td><td>12</td><td>Y</td></tr>
                <tr><td>Birth date</td><td><carlos:encode value="${adjustPage.fields()['oinBirthdate']}" context="html"/></td><td>8</td><td>Y</td></tr>
                <tr><td>First Name</td><td><carlos:encode value="${adjustPage.fields()['oinFirstName']}" context="html"/></td><td>12</td><td>Y</td></tr>
                <tr><td>Second Name</td><td><carlos:encode value="${adjustPage.fields()['oinSecondName']}" context="html"/></td><td>1</td><td>Y</td></tr>
                <tr><td>Surname</td><td><carlos:encode value="${adjustPage.fields()['oinSurname']}" context="html"/></td><td>18</td><td>Y</td></tr>
                <tr><td>SEX</td><td><carlos:encode value="${adjustPage.fields()['oinSexCode']}" context="html"/></td><td>1</td><td>Y</td></tr>
                <tr><td>Address 1 WCB Date Of Injury</td><td><carlos:encode value="${adjustPage.fields()['oinAddress']}" context="html"/></td><td>25</td><td>Y</td></tr>
                <tr><td>Address 2 WCB AREA OF INJURY</td><td><carlos:encode value="${adjustPage.fields()['oinAddress2']}" context="html"/></td><td>25</td><td>Y</td></tr>
                <tr><td>Address 3 WCB NATURE OF INJURY</td><td><carlos:encode value="${adjustPage.fields()['oinAddress3']}" context="html"/></td><td>25</td><td>Y</td></tr>
                <tr><td>Address 4 WCB Claim Number</td><td><carlos:encode value="${adjustPage.fields()['oinAddress4']}" context="html"/></td><td>25</td><td>Y</td></tr>
                <tr><td>Postal Code</td><td><carlos:encode value="${adjustPage.fields()['oinPostalcode']}" context="html"/></td><td>6</td><td>Y</td></tr>
            </table>
        </div>
    </c:otherwise>
</c:choose>
</body>
</html>
