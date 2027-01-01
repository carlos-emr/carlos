<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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
  Purpose: Supports billingONSavePrintInvoice in the Ontario billing workflow.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%--
    billingONSavePrintInvoice.jsp (view) - Ontario billing save + print invoice page.
    Opens the invoice popup, closes the billing window, and triggers a schedule refresh.
    Shown after "Save &amp; Print Invoice" and "Settle &amp; Print Invoice".
    @since 2026
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <title>Billing Print Invoice</title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/billingONSavePrintInvoice.js" defer="defer"/>
</head>
<body>
<div data-start="billing.save.printInvoice"
     data-invoice-url="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingON3rdInv?billingNo=${carlos:forUriComponent(empty billingNo ? '0' : billingNo)}"
     hidden></div>
</body>
</html>
