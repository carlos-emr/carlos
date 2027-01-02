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
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="billing.bc.title"/></title>
    <carlos:stylesheet href="/billing/CA/BC/billReceiptPrint.css" id="printStyle" media="print"/>
    <carlos:stylesheet href="/billing/CA/BC/billReceiptPrintWithNotes.css" id="printStyleWithNotes" media="not all"/>
    <carlos:stylesheet href="/billing/billing.css"/>
    <carlos:stylesheet href="/css/billing/CA/BC/billReceipt.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billReceipt.js" defer="defer"/>
</head>
<body bgcolor="#FFFFFF" text="#000000" rightmargin="0" leftmargin="0" topmargin="10" marginwidth="0" marginheight="0">
<form action="${pageContext.request.contextPath}/billing/CA/BC/UpdateBilling" method="post">
    <input type="hidden" name="billingNo" id="billingNo" value="${carlos:forHtmlAttribute(billView.numbers[0])}"/>
    <%-- Every bill this receipt combines, so the receipt shown after the update lists all of them. --%>
    <c:forEach var="receiptBillingNo" items="${billView.numbers}">
        <input type="hidden" name="receiptBillingNo" value="${carlos:forHtmlAttribute(receiptBillingNo)}"/>
    </c:forEach>
    <table width="650" border="0" align="center" class="bc-receipt-frame">
        <tr>
            <td>
                <table width="100%" border="0" cellspacing="0" cellpadding="0">
                    <tr>
                        <td valign="top" height="221">
                            <table width="100%">
                                <tr valign="top">
                                    <td width="59%">
                                        <table width="100%" border="0" name="innerTable">
                                            <tr valign="top">
                                                <td colspan="2" class="title4">
                                                    <table width="100%" border="0">
                                                        <tr>
                                                            <td class="secHead" align="left">
                                                                <h2> INVOICE - ${carlos:forHtml(billView.numbers[0])}</h2>
                                                            </td>
                                                            <td class="secHead" align="right"> Date: <carlos:encode value="${receiptPage.formattedDate}"/></td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td colspan="2" class="title4">
                                                    <div align="left" class="style1"><carlos:encode value="${receiptPage.clinicName}"/></div>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td colspan="2" class="address"><carlos:encode value="${receiptPage.clinicAddress}"/>
                                                    , <carlos:encode value="${receiptPage.clinicCity}"/>
                                                    , <carlos:encode value="${receiptPage.clinicProvince}"/> <carlos:encode value="${receiptPage.clinicPostal}"/>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td class="address"> Telephone: <carlos:encode value="${receiptPage.clinicPhone}"/></td>
                                                <td class="address" id="clinicPhone">&nbsp;</td>
                                            </tr>
                                            <tr>
                                                <td class="address"> Fax: <carlos:encode value="${receiptPage.clinicFax}"/></td>
                                                <td class="address" id="clinicFax">&nbsp;</td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                            <table width="100%" border="0">
                                <tr>
                                    <td valign="top">
                                        <table width="100%" border="0" cellspacing="2" cellpadding="2">
                                            <tr>
                                                <td colspan="6" class="secHead">Billing To <span class="billingTo">[<a
                                                        href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/ViewOnSearch3rdBillAddr"
                                                        data-on-click="open-window" data-window="mywindow" data-window-size="700x600">Search</a>]</span>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td colspan="6">
                                                    <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                                        <tr>
                                                            <td><strong>Name:</strong></td>
                                                            <td>
                                                                <input type="text" class="billTo" maxlength="100"
                                                                       name="recipientName" size="50"
                                                                       value="${carlos:forHtmlAttribute(billView.recipient.name)}"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td><strong>Address:</strong></td>
                                                            <td>
                                                                <input type="text" class="billTo" maxlength="100"
                                                                       name="recipientAddress" size="50"
                                                                       value="${carlos:forHtmlAttribute(billView.recipient.address)}"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td><strong>City:</strong></td>
                                                            <td>
                                                                <input type="text" class="billTo" maxlength="100"
                                                                       name="recipientCity" size="50"
                                                                       value="${carlos:forHtmlAttribute(billView.recipient.city)}"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td><strong>Province:</strong></td>
                                                            <td>
                                                                <input type="text" class="billTo" maxlength="100"
                                                                       name="recipientProvince" size="50"
                                                                       value="${carlos:forHtmlAttribute(billView.recipient.province)}"/>
                                                            </td>
                                                        </tr>
                                                        <tr>
                                                            <td><strong><label for="recipientPostal">Postal:</label></strong></td>
                                                            <td>
                                                                <%-- Room for the space of A1A 1A1. It is stored without the space. --%>
                                                                <input type="text" class="billTo" maxlength="7"
                                                                       name="recipientPostal" id="recipientPostal" size="50"
                                                                       value="${carlos:forHtmlAttribute(billView.recipient.postal)}"/>
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                    <td width="50%" valign="top">
                                        <table width="100%" border="0" cellspacing="2" cellpadding="2">
                                            <tr>
                                                <td colspan="2" valign="top" class="secHead">
                                                    Patient (${carlos:forHtml(billView.healthNumber)})
                                                </td>
                                            </tr>
                                            <tr>
                                                <td height="64" colspan="2" valign="top">
                                                    <strong>Name:</strong>
                                                    ${carlos:forHtml(billView.patient.lastName)},
                                                    ${carlos:forHtml(billView.patient.firstName)}
                                                    <br>
                                                    <strong>Address:</strong>
                                                    <div class="bc-receipt-patient-address">
                                                        <carlos:encode value="${receiptPage.patientAddress}"/><br>
                                                        <carlos:encode value="${receiptPage.patientCity}"/>,
                                                        <carlos:encode value="${receiptPage.patientProvince}"/><br>
                                                        <carlos:encode value="${receiptPage.patientPostal}"/>
                                                    </div>
                                                    <strong>Gender:</strong>
                                                    <carlos:encode value="${receiptPage.patientSex}"/><br>
                                                    <strong>Birth Date :</strong>
                                                    <carlos:encode value="${receiptPage.patientDob}"/>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                            <table width="100%" border="0">
                                <tr>
                                    <td class="secHead">Bill Details</td>
                                </tr>
                                <tr>
                                    <td>
                                        <table width="100%" border="0">
                                            <tr class="detailHeader">
                                                <td>Date</td>
                                                <td>Practitioner</td>
                                                <td>Payee</td>
                                                <td>Ref. Doctor 1</td>
                                                <td>Ref. Type 1</td>
                                                <td>Ref. Doctor 2</td>
                                                <td>Ref. Type 2</td>
                                            </tr>
                                            <tr align="center">
                                                <td><carlos:encode value="${billView.serviceDate()}"/></td>
                                                <td><carlos:encode value="${billView.names.practitioner}"/></td>
                                                <td><carlos:encode value="${billView.names.billingProvider}"/></td>
                                                <td>${carlos:forHtml(billView.claim.referralNo1)}</td>
                                                <td>${carlos:forHtml(billView.claim.referralFlag1)}</td>
                                                <td>${carlos:forHtml(billView.claim.referralNo2)}</td>
                                                <td>${carlos:forHtml(billView.claim.referralFlag2)}</td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                            <table width="100%" border="0" cellspacing="0" cellpadding="0" height="137">
                                <tr>
                                    <td valign="top">
                                        <table width="100%" border="0" cellspacing="1" cellpadding="1">
                                            <tr class="detailHeader">
                                                <td></td>
                                                <td>Line#</td>
                                                <td><fmt:message key="billing.service.desc"/></td>
                                                <td>Service Code</td>
                                                <td>QTY</td>
                                                <td>DX Codes</td>
                                                <td>Unit Fee</td>
                                                <td>Amount</td>
                                            </tr>
                                            <c:forEach var="line" items="${receiptPage.lines}">
                                                <tr align="center">
                                                    <td>
                                                        <span class="rcvPayment">
                                                            <%-- Each line's own bill: a private receipt combines one bill per service line, and
                                                                 Receive Payment refuses a line that is not on the bill it is given
                                                                 (issue #6938, W2B-D14-01). --%>
                                                            <a href="viewReceivePaymentAction?lineNo=${carlos:forUriComponent(line.claimNo)}&amp;billNo=${carlos:forUriComponent(line.invoiceNo)}"
                                                               data-on-click="open-window" data-window="mywindow" data-window-size="450x300">Receive Payment</a>
                                                        </span>
                                                    </td>
                                                    <td><carlos:encode value="${line.claimNo}"/></td>
                                                    <td><carlos:encode value="${line.description}"/></td>
                                                    <td><carlos:encode value="${line.serviceCode}"/></td>
                                                    <td><carlos:encode value="${line.units}"/></td>
                                                    <td align="right"><carlos:encode value="${billView.names.diagnoses[0].code}"/>&nbsp;<carlos:encode value="${billView.names.diagnoses[1].code}"/>&nbsp;<carlos:encode value="${billView.names.diagnoses[2].code}"/></td>
                                                    <td align="right"><carlos:encode value="${line.shownPrice}"/></td>
                                                    <td align="right"><carlos:encode value="${line.shownAmount}"/></td>
                                                </tr>
                                                <c:forEach var="txn" items="${line.transactions}">
                                                    <tr align="center">
                                                        <td colspan="4">&nbsp;</td>
                                                        <td><c:choose><c:when test="${txn.adjustment}"><fmt:message key="billing.bc.invoice.adjustment"/></c:when><c:otherwise><carlos:encode value="${txn.label}"/>(<carlos:encode value="${txn.paymentTypeDesc}"/>)</c:otherwise></c:choose></td>
                                                        <td colspan="2"><carlos:encode value="${txn.archiveDate}"/></td>
                                                        <td align="right"><carlos:encode value="${txn.shownAmount}"/></td>
                                                    </tr>
                                                </c:forEach>
                                            </c:forEach>
                                            <tr>
                                                <td colspan="8">&nbsp;</td>
                                            </tr>
                                            <tr>
                                                <td colspan="8" class="secHead">
                                                    <table align="right" width="50%" cellpadding="1" cellspacing="1"></table>
                                                </td>
                                            </tr>
                                            <tr valign="top">
                                                <td colspan="6" rowspan="${carlos:forHtmlAttribute(receiptPage.summaryRowSpan)}">
                                                    <table class="payTo" width="100%" border="0">
                                                        <tr>
                                                            <td align="right"></td>
                                                        </tr>
                                                        <tr class="secHead">
                                                            <td height="14" colspan="2">Please Make Cheque Payable To:</td>
                                                        </tr>
                                                        <c:if test="${not empty billView.payee}">
                                                            <tr>
                                                                <td colspan="2" class="payeePreline"><carlos:encode value="${billView.payee}"/></td>
                                                            </tr>
                                                        </c:if>
                                                        <c:if test="${receiptPage.showClinicInfo}">
                                                            <c:choose>
                                                                <c:when test="${receiptPage.useCustomClinic}">
                                                                    <tr>
                                                                        <td colspan="2" class="payeePreline"><carlos:encode value="${receiptPage.clinicCustomText}"/></td>
                                                                    </tr>
                                                                </c:when>
                                                                <c:otherwise>
                                                                    <tr>
                                                                        <td colspan="2"><carlos:encode value="${receiptPage.payeeClinicName}"/></td>
                                                                    </tr>
                                                                    <tr>
                                                                        <td colspan="2"><carlos:encode value="${receiptPage.payeeClinicAddressLine}"/></td>
                                                                    </tr>
                                                                    <tr>
                                                                        <td id="Phone">Telephone: <carlos:encode value="${receiptPage.payeeClinicPhone}"/></td>
                                                                        <td id="Fax">Fax: <carlos:encode value="${receiptPage.payeeClinicFax}"/></td>
                                                                    </tr>
                                                                </c:otherwise>
                                                            </c:choose>
                                                        </c:if>
                                                    </table>
                                                </td>
                                                <td align="right">Subtotal:</td>
                                                <td align="right"><carlos:encode value="${receiptPage.shownSubtotal}"/></td>
                                            </tr>
                                            <tr>
                                                <td align="right">Total:</td>
                                                <td align="right"><carlos:encode value="${receiptPage.shownTotal}"/></td>
                                            </tr>
                                            <tr>
                                                <td align="right">Payments:</td>
                                                <td align="right"><carlos:encode value="${receiptPage.shownPayments}"/></td>
                                            </tr>
                                            <tr>
                                                <td align="right">Refunds:</td>
                                                <td align="right"><carlos:encode value="${receiptPage.shownRefunds}"/></td>
                                            </tr>
                                            <c:if test="${receiptPage.hasAdjustments}">
                                                <tr>
                                                    <td align="right"><fmt:message key="billing.bc.invoice.adjustments"/></td>
                                                    <td align="right"><carlos:encode value="${receiptPage.shownAdjustments}"/></td>
                                                </tr>
                                            </c:if>
                                            <tr>
                                                <td>
                                                    <div align="right" class="style2"><strong>Balance</strong>:</div>
                                                </td>
                                                <td align="right"><strong><carlos:encode value="${receiptPage.shownBalance}"/></strong></td>
                                            </tr>
                                            <tr>
                                                <%-- A saved bill does not keep the tax apart from its amount, so only this much is known. --%>
                                                <td colspan="2" align="right"><fmt:message key="billing.bc.invoice.amountsIncludeGst"/></td>
                                            </tr>
                                        </table>
                                        <table width="100%" border="0" cellspacing="1" cellpadding="1">
                                            <tr>
                                                <td width="17%" class="notes"><b>Billing Notes:</b></td>
                                            </tr>
                                            <tr>
                                                <td rowspan="2">
                                                    <textarea cols="60" class="notes bc-receipt-notes" rows="5"
                                                              name="messageNotes"><carlos:encode value="${billView.note}"/></textarea>
                                                </td>
                                            </tr>
                                        </table>
                                        <table width="100%" border="0" cellspacing="0" cellpadding="0">
                                            <tr>
                                                <td align="right">
                                                    <table width="100%" border="0">
                                                        <tr>
                                                            <td align="right" colspan="2"></td>
                                                        </tr>
                                                        <tr>
                                                            <td colspan="2" align="left" valign="bottom">
                                                                <%-- Only Update Invoice submits this form. The other buttons are type="button":
                                                                     a button with no type submits its form, so Print posted the update and
                                                                     reloaded the receipt before it could print (issue #5068). --%>
                                                                <input type="submit" name="submit" class="header" value="Update Invoice" />
                                                                <button type="button" class="header" value="Edit Invoice"
                                                                        data-on-click="billing.bc.receipt.editInvoice"
                                                                        data-edit-url="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/BC/reprocessBill?billingmaster_no=${carlos:forUriComponent(receiptPage.billingMasterNo)}">
                                                                    Edit Invoice
                                                                </button>
                                                                <button type="button" class="header" data-on-click="billing.bc.receipt.printWithoutNotes">Print</button>
                                                                <button type="button" class="header" data-on-click="billing.bc.receipt.printWithNotes">Print With Notes</button>
                                                                <button type="button" class="header" data-on-click="close-window">Cancel</button>
                                                            </td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                        </table>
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
