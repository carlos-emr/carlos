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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  The payments window of a third-party invoice: the form of a new payment and the payments so far.
  Model: paymentsViewModel (BillingOnThirdPartyPaymentsViewModel), formSubmissionToken.
--%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<fmt:setBundle basename="oscarResources"/>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <link rel="stylesheet" type="text/css" media="all"
          href="${pageContext.request.contextPath}/share/calendar/calendar.css" title="win2k-cold-1"/>

    <script type="text/javascript" src="${pageContext.request.contextPath}/share/calendar/calendar.js"></script>
    <script type="text/javascript"
            src="${pageContext.request.contextPath}/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/share/calendar/calendar-setup.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="${pageContext.request.contextPath}/library/jquery/jquery-compat.js"></script>
    <script type="text/javascript">

        function popupPage(vheight, vwidth, varpage) {
            var page = "" + varpage;
            windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0";
            var popup = window.open(page, "viewPayment", windowprops);
            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = self;
                }
                popup.focus();
            }
        }

        function onViewPayment(id) {
            popupPage(500, 500, "${pageContext.request.contextPath}/billing/CA/ON/billingON3rdPaymentsView?billPaymentId=" + id);
        }

        /** @param status the status that the invoice gets with the payment, null to leave it as it is */
        function savePayment(status) {
            var date = document.getElementById('paymentDate');
            if (date.value === '') {
                alert('Payment Date is required');
                return;
            }
            // The calendar has marked the date as unreadable. It stops a form submission, not this request.
            if (!date.reportValidity()) {
                return;
            }
            var form = jQuery("#editPayment");
            jQuery.ajax({
                url: form.attr("action"),
                type: "POST",
                async: false,
                timeout: 30000,
                data: form.serialize() + (status ? "&status=" + status : ""),
                dataType: "json",
                success: function (data) {
                    if (data == null) {
                        alert("Error happened after getting response!");
                        return;
                    }
                    if (data.ret == 0) {
                        alert("Save payments successfully!");
                    } else {
                        alert(data.reason);
                    }
                    location.reload(true);
                },
                error: function () {
                    alert("Error happened while saving payments!");
                }
            });
        }

        // Read-only and not disabled: the form sends every field of every row, and the rows are read by their position.
        function allowDiscount(selection, row) {
            document.getElementById("discount" + row).readOnly = selection.value !== "payment";
        }

        function checkAmount(field) {
            if (field.value === "") {
                field.value = "0.00";
            } else if (!/^([1-9]\d{0,9}|0)(\.\d{1,2})?$/.test(field.value)) {
                field.value = "0.00";
                alert("Please enter digital numbers !");
            }
        }

    </script>
    <title><fmt:message key="admin.admin.editBillPaymentList"/></title>
    <style>
        input[readonly] { background-color: #eee; color: #545454; }
    </style>
</head>
<body bgcolor="ivory" text="#000000" topmargin="0" leftmargin="0" rightmargin="0">

<c:if test="${not empty paymentsViewModel.paymentTypes}">
    <form name="editPayment" id="editPayment" method="POST" action="${pageContext.request.contextPath}/billing/CA/ON/billingON3rdPaymentsSave">
        <input type="hidden" name="billingNo" value="<carlos:encode value='${paymentsViewModel.billingNo}' context='htmlAttribute'/>"/>
        <%-- One save per rendering (issue #4225): the window reloads after every answer, so each
             save is sent with a fresh token. --%>
        <input type="hidden" name="carlosFormSubmission" value="<carlos:encode value='${formSubmissionToken}' context='htmlAttribute'/>"/>
        <table border=0 cellspacing=0 cellpadding=0 width="100%">
            <tr bgcolor="#CCCCFF">
                <th><font face="Helvetica">ADD / EDIT PAYMENT</font></th>
            </tr>
        </table>

        <table BORDER="3" CELLPADDING="0" CELLSPACING="0" WIDTH="100%" BGCOLOR="#C0C0C0">
            <c:forEach var="rowItem" items="${paymentsViewModel.items}" varStatus="itr">
                <tr id="itemPayment<carlos:encode value='${rowItem.id}' context='htmlAttribute'/>" BGCOLOR="#EEEEFF">
                    <td width="30%">
                        <div align="right">
                            <fmt:message key="billing.billingON3rdPayments.entryTypeOf" var="entryTypeOf"><fmt:param value="${rowItem.serviceCode}"/></fmt:message>
                            <select id="sel${itr.index}" name="sel" aria-label="${carlos:forHtmlAttribute(entryTypeOf)}" onchange="allowDiscount(this, ${itr.index})">
                                <option value="payment">Payment</option>
                                <option value="credit">Refund Credit / Overpayment</option>
                                <option value="refund">Refund / Write off</option>
                            </select>
                        </div>
                    </td>
                    <td width="70%" align="left">
                        <fmt:message key="billing.billingON3rdPayments.amountOf" var="amountOf"><fmt:param value="${rowItem.serviceCode}"/></fmt:message>
                        <input type="text" name="payment" id="payment${itr.index}" value="0.00" WIDTH="8" HEIGHT="20"
                               aria-label="${carlos:forHtmlAttribute(amountOf)}" border="0" hspace="2" maxlength="50" onchange="checkAmount(this)"/>
                        <label for="discount${itr.index}">Discount</label> <input type="text" id="discount${itr.index}" name="discount" value="0.00"
                                        onchange="checkAmount(this)">
                    </td>
                </tr>
                <tr BGCOLOR="#EEEEFF">
                    <td>
                        <div></div>
                    </td>
                    <td align="left">
                        Service Code:&nbsp;<b><carlos:encode value='${rowItem.serviceCode}' context='html'/>&nbsp;$<carlos:encode value='${rowItem.fee}' context='html'/>&nbsp;
                        Paid:&nbsp;<carlos:encode value='${rowItem.paidDisplay}' context='html'/>&nbsp;
                        Balance:&nbsp;<carlos:encode value='${rowItem.balanceDisplay}' context='html'/>
                        <c:if test="${rowItem.feeUnreadable}">
                            <span style="color:#b00020;">Amount unreadable</span>
                        </c:if>
                        </b>
                        <input type="hidden" name="itemId" value="<carlos:encode value='${rowItem.id}' context='htmlAttribute'/>"/>
                    </td>
                </tr>
            </c:forEach>
            <c:if test="${not empty paymentsViewModel.items}">
                <tr BGCOLOR="#EEEEFF">
                    <td>
                        <div align="right"><font face="arial">Payment Type:</font></div>
                    </td>
                    <td align="left">
                        <table width="100%" role="presentation">
                            <c:forEach var="billingPaymentType" items="${paymentsViewModel.paymentTypes}" varStatus="ttr">
                                <c:if test="${ttr.index % 2 == 0}">
                                    <tr>
                                </c:if>
                                <td width="50%">
                                    <input type="radio" name="paymentType"
                                        id="paymentType${billingPaymentType.id}"
                                        value="${billingPaymentType.id}" ${ttr.index == 0 ? "checked" : ""}/>
                                    <label for="paymentType${billingPaymentType.id}">${carlos:forHtml(billingPaymentType.paymentType)}</label>
                                </td>
                                <c:if test="${ttr.index % 2 != 0}">
                                    </tr>
                                </c:if>
                            </c:forEach>
                        </table>
                    </td>
                </tr>
            </c:if>
        </table>

        <table border="0" cellpadding="0" cellspacing="0" width="100%">
            <tr bgcolor="#CCCCFF">
                <td nowrap align="center">
                    <fmt:message key="billing.billingCorrection.3rdPartyPaymentDate" var="paymentDateText"/>
                    <input type="text" name="paymentDate" id="paymentDate" aria-label="${carlos:forHtmlAttribute(paymentDateText)}" onDblClick="calToday(this)" size="10"
                           value="<carlos:encode value='${paymentsViewModel.today}' context='htmlAttribute'/>">
                    <a id="btn_date"><img title="Calendar" src="${pageContext.request.contextPath}/images/cal.gif" alt="Calendar" border="0"/></a>
                    <input type="button" id="saveBtn" value="    Save  " onclick="savePayment(null)"/>
                    <input type="button" id="saveAndSettleBtn" value="Save & settle" onclick="savePayment('S')"/>
                </td>
            </tr>
        </table>
    </form>
    <script type="text/javascript">
        Calendar.setup({
            inputField: "paymentDate",
            ifFormat: "%Y-%m-%d",
            showsTime: false,
            button: "btn_date",
            singleClick: true,
            step: 1
        });
    </script>
</c:if>

<table border=0 cellspacing=0 cellpadding=0 width="100%">
    <tr bgcolor="#CCCCFF">
        <th><font face="Helvetica">PAYMENTS LIST</font></th>
    </tr>
    <br/>
    <table width="100%" border="0">
        <thead>
        <tr>
            <th align="left">#</th>
            <th align="left">Payment</th>
            <th align="left">Payment Type</th>
            <th align="left">Date</th>
            <th align="left">Discount</th>
            <th align="left">Refund Credit / Overpayment</th>
            <th align="left">Refund / Write off</th>
            <th align="left">Balance</th>
            <th></th>
        </tr>
        </thead>
        <tbody>
        <c:forEach var="payRow" items="${paymentsViewModel.payments}" varStatus="ctr">
            <tr>
                <td>${ctr.index + 1}</td>
                <td><carlos:encode value='${payRow.paid}' context='html'/></td>
                <td><carlos:encode value='${payRow.paymentType}' context='html'/></td>
                <td><carlos:encode value='${payRow.paymentDate}' context='html'/></td>
                <td><carlos:encode value='${payRow.discount}' context='html'/></td>
                <td><carlos:encode value='${payRow.credit}' context='html'/></td>
                <td><carlos:encode value='${payRow.refund}' context='html'/></td>
                <td><carlos:encode value='${payRow.balanceDisplay}' context='html'/></td>
                <td>
                    <a href="javascript:onViewPayment('<carlos:encode value="${payRow.id}" context="javaScript"/>')" >view</a>
                </td>
            </tr>
        </c:forEach>
        <tr>
            <td/>
            <td/>
            <td><b>Total:</b></td>
            <td><b><carlos:encode value='${paymentsViewModel.totalDisplay}' context='html'/></b></td>
        </tr>
        <tr>
            <td/>
            <td/>
            <td><b>Balance:</b></td>
            <td><b><carlos:encode value='${paymentsViewModel.balanceDisplay}' context='html'/></b></td>
        </tr>
        </tbody>
    </table>
</table>

<c:if test="${paymentsViewModel.amountsUnconfirmed}">
    <p>Some payments show no amount, because their amounts cannot be confirmed from the stored
        records. The balances include them.</p>
</c:if>

<carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
</body>
</html>
