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

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_billing" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%
    if (session.getAttribute("user") == null)
        response.sendRedirect(request.getContextPath() + "/logoutPage");
%>
<%@page import="java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.util.UtilMisc" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.entities.BillHistory" %>
<%@ page import="io.github.carlos_emr.carlos.billing.CA.BC.model.BcBillingConstants" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO" %>
<%@ page import="io.github.carlos_emr.carlos.billings.ca.bc.privateBilling.BcPayeeAndClinicDisplayResolver" %>
<%@ page import="io.github.carlos_emr.carlos.demographic.data.DemographicData" %>
<%@ page import="io.github.carlos_emr.carlos.clinic.ClinicData" %>
<%@ page import="io.github.carlos_emr.carlos.commn.ISO36612" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Demographic" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%
    double totalPayments = 0;
    double totalRefunds = 0;
    double totalAdjustments = 0;
    boolean hasAdjustments = false;
    String color = "", colorflag = "";
    BillingHistoryDAO dao = new BillingHistoryDAO();
    // The invoice of this request (BcReceiptController), never the one viewed last in any window (#4673).
    BcBillViewModel bill = (BcBillViewModel) request.getAttribute("billView");
    Demographic demo = bill.patient();
    ClinicData clinic = new ClinicData();
    BcPayeeAndClinicDisplayResolver payeeAndClinicResolver = SpringUtils.getBean(BcPayeeAndClinicDisplayResolver.class);
    boolean showReceiptClinicInfo = payeeAndClinicResolver.shouldDisplayClinicInfo(bill.invoice().getProviderNo());
    BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock receiptClinicBlock =
            showReceiptClinicInfo ? payeeAndClinicResolver.resolveClinicDisplay(clinic) : null;

    String strPhones = clinic.getClinicDelimPhone();
    if (strPhones == null) {
        strPhones = "";
    }
    String strFaxes = clinic.getClinicDelimFax();
    if (strFaxes == null) {
        strFaxes = "";
    }
    Vector vecPhones = new Vector();
    Vector vecFaxes = new Vector();
    StringTokenizer st = new StringTokenizer(strPhones, "|");
    while (st.hasMoreTokens()) {
        vecPhones.add(st.nextToken());
    }
    st = new StringTokenizer(strFaxes, "|");
    while (st.hasMoreTokens()) {
        vecFaxes.add(st.nextToken());
    }
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>
            <fmt:message key="billing.bc.title"/>
        </title>
        <link rel="stylesheet" type="text/css" href="billReceiptPrint.css" id="printStyle" media="print"/>
        <style>
            * {
                font-family: Verdana, Arial, Helvetica, sans-serif;
                font-size: 12px;
            }

            table {
                border-collapse: collapse;
            }

            .detailHeader {
                font-weight: bold;
                text-decoration: underline;
                text-align: center;
            }

            .payTo {
                border: solid black 1px;
            }

            .secHead {
                font-weight: bold;
                color: #000000;
                background-color: #FFFFFF;
                border-top: thin none #000000;
                border-right: thin none #000000;
                border-bottom: thin solid #000000;
                border-left: thin none #000000;
            }

            .payeePreline {
                white-space: pre-line;
            }
        </style>
        <script language="JavaScript">

            function editInvoice(billNo) {
                popupPage(700, 750, '${carlos:forJavaScript(pageContext.request.contextPath)}/billing/CA/BC/reprocessBill?billingmaster_no=' + billNo);
            }

            function printInvoiceWithoutNotes() {
                var printStyle = document.getElementById('printStyle');
                printStyle.href = 'billReceiptPrint.css';

                printInvoice();
            }

            function printInvoiceWithNotes() {
                var printStyle = document.getElementById('printStyle');
                printStyle.href = 'billReceiptPrintWithNotes.css';

                printInvoice();
            }

            function printInvoice() {
                var printStyle = document.getElementById('printStyle');

                var intervalId = setInterval(function () {
                        if (printStyle.sheet.cssRules.length) { //wait for css to load before trying to print
                            clearInterval(intervalId);
                            clearTimeout(timeoutId);
                            window.print();
                        }
                    }, 500),
                    timeoutId = setTimeout(function () { //Give a maximum of 10 seconds waiting for it to load
                        clearInterval(intervalId);
                        clearTimeout(timeoutId);
                        alert("Something went wrong trying to print, please reload the page and try again")
                    }, 10000);
            }

            function reloadPage(init) {  //reloads the window if Nav4 resized
                if (init == true) with (navigator) {
                    if ((appName == "Netscape") && (parseInt(appVersion) == 4)) {
                        document.pgW = innerWidth;
                        document.pgH = innerHeight;
                        onresize = reloadPage;
                    }
                }
                else if (innerWidth != document.pgW || innerHeight != document.pgH) location.reload();
            }

            //reloadPage(true);
            // -->

            function findObj(n, d) { //v4.0
                var p, i, x;
                if (!d) d = document;
                if ((p = n.indexOf("?")) > 0 && parent.frames.length) {
                    d = parent.frames[n.substring(p + 1)].document;
                    n = n.substring(0, p);
                }
                if (!(x = d[n]) && d.all) x = d.all[n];
                for (i = 0; !x && i < d.forms.length; i++) x = d.forms[i][n];
                for (i = 0; !x && d.layers && i < d.layers.length; i++) x = findObj(n, d.layers[i].document);
                if (!x && document.getElementById) x = document.getElementById(n);
                return x;
            }

            function showHideLayers() { //v3.0
                var i, p, v, obj, args = showHideLayers.arguments;
                for (i = 0; i < (args.length - 2); i += 3) if ((obj = findObj(args[i])) != null) {
                    v = args[i + 2];
                    if (obj.style) {
                        obj = obj.style;
                        v = (v == 'show') ? 'visible' : (v = 'hide') ? 'hidden' : v;
                    }
                    obj.visibility = v;
                }
            }

            function popupPage(vheight, vwidth, varpage) {

                var page = "" + varpage;
                windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=no,menubars=no,toolbars=no,resizable=no";
                var popup = window.open(page, "mywindow", windowprops);
                if (popup != null) {
                    if (popup.opener == null) {
                        popup.opener = self;
                    }
                }
            }


            var remote = null;

            function rs(n, u, w, h, x) {
                args = "width=" + w + ",height=" + h + ",resizable=yes,scrollbars=yes,status=0,top=60,left=30";
                remote = window.open(u, n, args);
                if (remote != null) {
                    if (remote.opener == null)
                        remote.opener = self;
                }
                if (x == 1) {
                    return remote;
                }
            }


            var awnd = null;

            function scriptAttach(elementName) {
                var d = elementName;
                popupPage('600', '700', '${carlos:forJavaScript(pageContext.request.contextPath)}/billing/CA/BC/ViewOnSearch3rdBillAddr');
            }

        </script>
        <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/billing.css" type="text/css">
        <style type="text/css">
            <!--
            .style1 {
                font-size: 18px;
                font-weight: bold;
            }

            .style2 {
                font-size: 12px
            }

            .tbBody {
                width: 750px;
            }

            -->
        </style>
    </head>
    <body bgcolor="#FFFFFF" text="#000000" rightmargin="0" leftmargin="0" topmargin="10" marginwidth="0"
          marginheight="0">
    <form action="${pageContext.request.contextPath}/billing/CA/BC/UpdateBilling" method="post">
        <input type="hidden" name="billingNo" id="billingNo" value="${carlos:forHtmlAttribute(billView.numbers[0])}"/>
        <%-- Every bill this receipt combines, so the receipt shown after the update lists all of them. --%>
        <c:forEach var="receiptBillingNo" items="${billView.numbers}">
            <input type="hidden" name="receiptBillingNo" value="${carlos:forHtmlAttribute(receiptBillingNo)}"/>
        </c:forEach>
        <table width="650" border="0" align="center" style="border:black solid 1px ">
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
                                                                    <h2> INVOICE -

                                                                        ${carlos:forHtml(billView.numbers[0])}
                                                                    </h2>
                                                                </td>
                                                                <%
                                                                    java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("MMM d, yyyy 'at' h:mm aaa");
                                                                    String fmtDate = fmt.format(new java.util.Date());
                                                                %>
                                                                <td class="secHead" align="right"> Date:
                                                                    <carlos:encode value='<%= fmtDate %>' context="html"/>
                                                                </td>
                                                            </tr>
                                                        </table>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td colspan="2" class="title4">
                                                        <div align="left"
                                                             class="style1"><carlos:encode value='<%= clinic.getClinicName() %>' context="html"/>
                                                        </div>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td colspan="2"
                                                        class="address"><carlos:encode value='<%= clinic.getClinicAddress() %>' context="html"/>
                                                        , <carlos:encode value='<%= clinic.getClinicCity() %>' context="html"/>
                                                        , <carlos:encode value='<%= clinic.getClinicProvince() %>' context="html"/> <carlos:encode value='<%= clinic.getClinicPostal() %>' context="html"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td class="address"> Telephone:
                                                        <carlos:encode value='<%= vecPhones.size() >= 1 ? (String) vecPhones.elementAt(0) : clinic.getClinicPhone() %>' context="html"/>
                                                    </td>
                                                    <td class="address" id="clinicPhone">&nbsp;</td>
                                                </tr>
                                                <tr>
                                                    <td class="address"> Fax:
                                                        <carlos:encode value='<%= vecFaxes.size() >= 1 ? (String) vecFaxes.elementAt(0) : clinic.getClinicFax() %>' context="html"/>
                                                    </td>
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
                                                            href=# onclick="scriptAttach('billto'); return false;">Search</a>]</span>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td colspan="6">
                                                        <table width="100%" border="0" cellspacing="0" cellpadding="0">

                                                            <tr>
                                                                <td>
                                                                    <strong>Name:</strong></td>
                                                                <td>
                                                                    <input type="text" class="billTo" maxlength="100"
                                                                               name="recipientName" size="50"
                                                                               value="${carlos:forHtmlAttribute(billView.recipient.name)}"/>
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td>
                                                                    <strong>Address:</strong></td>
                                                                <td>
                                                                    <input type="text" class="billTo" maxlength="100"
                                                                               name="recipientAddress" size="50"
                                                                               value="${carlos:forHtmlAttribute(billView.recipient.address)}"/>
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td>
                                                                    <strong>City:</strong></td>
                                                                <td>
                                                                    <input type="text" class="billTo" maxlength="100"
                                                                               name="recipientCity" size="50"
                                                                               value="${carlos:forHtmlAttribute(billView.recipient.city)}"/>
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td>
                                                                    <strong>Province:</strong></td>
                                                                <td>
                                                                    <input type="text" class="billTo" maxlength="100"
                                                                               name="recipientProvince" size="50"
                                                                               value="${carlos:forHtmlAttribute(billView.recipient.province)}"/>
                                                                </td>
                                                            </tr>
                                                            <tr>
                                                                <td>
                                                                    <strong><label for="recipientPostal">Postal:</label></strong></td>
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

                                                        <div style="padding-left: 5px;">
                                                            <carlos:encode value='<%= demo.getAddress() %>' context="html"/><br>
                                                            <carlos:encode value='<%= demo.getCity() %>' context="html"/>,
                                                            <carlos:encode value='<%= ISO36612.forAddress(demo.getProvince()) %>' context="html"/><br>
                                                            <carlos:encode value='<%= demo.getPostal() %>' context="html"/>
                                                        </div>
                                                        <strong>Gender:</strong>
                                                        <carlos:encode value='<%= demo.getSex() %>' context="html"/>                              <br>
                                                        <strong>Birth Date :</strong>
                                                        <carlos:encode value='<%= DemographicData.getDob(demo, "-") %>' context="html"/>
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
                                                    <td><carlos:encode value='<%= bill.serviceDate() %>' context="html"/></td>
                                                    <td><carlos:encode value='<%= bill.names().practitioner() %>' context="html"/></td>
                                                    <td><carlos:encode value='<%= bill.names().billingProvider() %>' context="html"/></td>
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
                                                    <td>
                                                        <fmt:message key="billing.service.desc"/>
                                                    </td>
                                                    <td>Service Code</td>
                                                    <td>QTY</td>
                                                    <td>DX Codes</td>
                                                    <td>Unit Fee</td>
                                                    <td>Amount</td>
                                                </tr>
                                                <%
                                                    for (BcBillViewModel.Line bi : bill.lines()) {
                                                        double unitTotal = bi.price();
                                                        double lnTotal = bi.amount();
                                                %>
                                                <tr align="center">
                                                    <td>
                                                            <span class="rcvPayment">
                                                                                                           <%-- Each line's own bill: a private receipt combines one bill per service line, and
                                                                 Receive Payment refuses a line that is not on the bill it is given
                                                                 (issue #6938, W2B-D14-01). --%>
                                                            <c:set var="__enc_1"><carlos:encode value='<%= String.valueOf(bi.invoice()) %>' context="uriComponent"/></c:set>
                <a href="#"
                                                               onClick="popupPage(300,450,'viewReceivePaymentAction?lineNo=<carlos:encode value='<%= String.valueOf(bi.claim()) %>' context="javaScriptAttribute"/>&amp;billNo=<carlos:encode value='${__enc_1}' context="javaScriptAttribute"/>')">Receive Payment</a>
                                                            </span>
                                                    </td>
                                                    <td><carlos:encode value='<%= String.valueOf(bi.claim()) %>' context="html"/>
                                                    </td>
                                                    <td><carlos:encode value='<%= bi.description() %>' context="html"/>
                                                    </td>
                                                    <td><carlos:encode value='<%= bi.serviceCode() %>' context="html"/>
                                                    </td>
                                                    <td><carlos:encode value='<%= String.valueOf(bi.units()) %>' context="html"/>
                                                    </td>
                                                    <td align="right"><carlos:encode value='<%= bill.names().diagnoses().get(0).code() %>' context="html"/>&nbsp;<carlos:encode value='<%= bill.names().diagnoses().get(1).code() %>' context="html"/>&nbsp;<carlos:encode value='<%= bill.names().diagnoses().get(2).code() %>' context="html"/>
                                                    </td>
                                                    <td align="right"><carlos:encode value="<%= java.text.NumberFormat.getCurrencyInstance(java.util.Locale.CANADA).format(unitTotal).replace('$', ' ') %>" context="html"/>
                                                    </td>
                                                    <td align="right"><carlos:encode value="<%= java.text.NumberFormat.getCurrencyInstance(java.util.Locale.CANADA).format(lnTotal).replace('$', ' ') %>" context="html"/>
                                                    </td>
                                                </tr>
                                                <%
                                                    String num = String.valueOf(bi.claim());
                                                    List trans = dao.getBillHistory(num);
                                                    for (Iterator iter = trans.iterator(); iter.hasNext(); ) {
                                                        BillHistory item = (BillHistory) iter.next();
                                                        // An internal adjustment changes what is owed, like the Bill Status page
                                                        // counts it, but nobody paid it.
                                                        boolean adjustment = BcBillingConstants.PAYTYPE_IA.equals(item.getPaymentTypeId());
                                                        double amtReceived = item.getAmountReceived();

                                                        if (amtReceived != 0) {
                                                            String label = "";
                                                            if (adjustment) {
                                                                hasAdjustments = true;
                                                                totalAdjustments += amtReceived;
                                                            } else if (amtReceived < 0) {
                                                                label = "Refund";
                                                                totalRefunds += amtReceived;
                                                            } else {
                                                                label = "Payment";
                                                                totalPayments += amtReceived;
                                                            }
                                                %>
                                                <tr align="center">
                                                    <td colspan="4">&nbsp;</td>
                                                    <td><% if (adjustment) { %><fmt:message key="billing.bc.invoice.adjustment"/><% } else { %><carlos:encode value='<%= label %>' context="html"/>(<carlos:encode value='<%= item.getPaymentTypeDesc() %>' context="html"/>)<% } %></td>
                                                    <td colspan="2"><carlos:encode value='<%= Objects.toString(item.getArchiveDate(), "") %>' context="html"/>
                                                    </td>

                                                    <td align="right"><carlos:encode value="<%= java.text.NumberFormat.getCurrencyInstance(java.util.Locale.CANADA).format(amtReceived * -1.0).replace('$', ' ') %>" context="html"/>
                                                    </td>
                                                </tr>
                                                <%
                                                        }
                                                    }
                                                %>
                                                <%}%>
                                                <tr>
                                                    <td colspan="8">&nbsp;</td>
                                                </tr>

                                                <tr>
                                                    <td colspan="8" class="secHead">
                                                        <table align="right" width="50%" cellpadding="1"
                                                               cellspacing="1">
                                                        </table>
                                                    </td>
                                                </tr>
                                                <tr valign="top">
                                                    <td colspan="6" rowspan="<carlos:encode value='<%= hasAdjustments ? "7" : "6" %>' context="htmlAttribute"/>">
                                                        <table class="payTo" width="100%" border="0">
                                                            <tr>
                                                                <td align="right"></td>
                                                            </tr>
                                                            <tr class="secHead">
                                                                <td height="14" colspan="2">Please Make Cheque Payable
                                                                    To:
                                                                </td>
                                                            </tr>
                                                            <% if (!bill.payee().isEmpty()) { %>
                                                            <tr>
                                                                <td colspan="2" class="payeePreline"><carlos:encode value='<%= bill.payee() %>' context="html"/></td>
                                                            </tr>
                                                            <% } %>
                                                            <% if (showReceiptClinicInfo && receiptClinicBlock != null) { %>
                                                                <% if (receiptClinicBlock.custom()) { %>
                                                            <tr>
                                                                <td colspan="2" class="payeePreline"><carlos:encode value='<%= receiptClinicBlock.customText() %>' context="html"/></td>
                                                            </tr>
                                                                <% } else { %>
                                                            <tr>
                                                                <td colspan="2"><carlos:encode value='<%= receiptClinicBlock.clinicName() %>' context="html"/></td>
                                                            </tr>
                                                            <tr>
                                                                <td colspan="2"><carlos:encode value='<%= receiptClinicBlock.addressLine() %>' context="html"/></td>
                                                            </tr>
                                                            <tr>
                                                                <td id="Phone">Telephone: <carlos:encode value='<%= receiptClinicBlock.phone() %>' context="html"/></td>
                                                                <td id="Fax">Fax: <carlos:encode value='<%= receiptClinicBlock.fax() %>' context="html"/></td>
                                                            </tr>
                                                                <% } %>
                                                            <% } %>
                                                        </table>
                                                    </td>
                                                    <td align="right">Subtotal:</td>
                                                    <td align="right"><carlos:encode value="<%= java.text.NumberFormat.getCurrencyInstance(java.util.Locale.CANADA).format(bill.total()).replace('$', ' ') %>" context="html"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td align="right">Total:</td>
                                                    <td align="right"><carlos:encode value="<%= java.text.NumberFormat.getCurrencyInstance(java.util.Locale.CANADA).format(bill.total()).replace('$', ' ') %>" context="html"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td align="right">Payments:</td>
                                                    <td align="right"><carlos:encode value="<%= java.text.NumberFormat.getCurrencyInstance(java.util.Locale.CANADA).format(totalPayments).replace('$', ' ') %>" context="html"/>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td align="right">Refunds:</td>
                                                    <td align="right"><carlos:encode value="<%= java.text.NumberFormat.getCurrencyInstance(java.util.Locale.CANADA).format(totalRefunds).replace('$', ' ') %>" context="html"/>
                                                    </td>
                                                </tr>
                                                <% if (hasAdjustments) { %>
                                                <tr>
                                                    <td align="right"><fmt:message key="billing.bc.invoice.adjustments"/></td>
                                                    <td align="right"><carlos:encode value="<%= org.apache.commons.lang3.StringUtils.replaceChars(java.text.NumberFormat.getCurrencyInstance(java.util.Locale.CANADA).format(totalAdjustments), '$', ' ') %>" context="html"/>
                                                    </td>
                                                </tr>
                                                <% } %>
                                                <tr>
                                                    <td>
                                                        <div align="right" class="style2">
                                                            <strong>Balance</strong>
                                                            :
                                                        </div>
                                                    </td>
                                                    <%-- What MSPReconcile.getAmountOwing gives for the same bills. --%>
                                                    <%double gtotal = UtilMisc.toCurrencyDouble(bill.total() - totalPayments - totalRefunds - totalAdjustments);%>
                                                    <td align="right">
                                                        <strong><carlos:encode value="<%= java.text.NumberFormat.getCurrencyInstance(java.util.Locale.CANADA).format(gtotal).replace('$', ' ') %>" context="html"/>
                                                        </strong></td>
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
                                                        <textarea cols="60" style="width:100%;" class="notes"
                                                                       rows="5"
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
                                                                            onclick="editInvoice('<carlos:encode value='<%= String.valueOf(bill.claim().getBillingmasterNo()) %>' context="javaScriptAttribute"/>')">
                                                                        Edit Invoice
                                                                    </button>
                                                                    <button type="button" class="header" onclick="printInvoiceWithoutNotes()">Print</button>
                                                                    <button type="button" class="header" onclick="printInvoiceWithNotes()">Print With Notes</button>
                                                                    <button type="button" class="header" onclick="window.close()">Cancel</button>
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
