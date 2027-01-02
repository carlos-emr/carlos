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
  Purpose: Supports billingClipboard in the Ontario billing workflow.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%--
    Ontario Billing clipboard popup. Two free-text textareas posted to
    ViewPrintBillingClipboard for a print-preview render.

    @since 2006
--%>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <title>oscarBilling :: Clip Board ::</title>
    <carlos:stylesheet href="/billing/CA/ON/billing.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
</head>

<body leftmargin="0" topmargin="5" rightmargin="0">
<table width="100%" border="0" cellspacing="0" cellpadding="0">
    <tr bgcolor="#000000">
        <td height="40" width="10%"></td>
        <td width="90%" align="left" bgcolor="#000000">
            <p><font face="Verdana, Arial, Helvetica, sans-serif"
                     color="#FFFFFF"><b><font
                    face="Arial, Helvetica, sans-serif" size="4">oscar<font
                    size="3">Billing</font></font></b></font> <font color="#CCCCCC">Ciipboard </font></p>
        </td>
    </tr>
</table>
<table width="100%" border="0" bgcolor="#EEEEFF">
    <form name="serviceform" method="post"
          action="${pageContext.request.contextPath}/billing/CA/ON/ViewPrintBillingClipboard">
        <tr>
            <td height="40"><input type="submit" name="Submit"
                                   value="Print Preview"></td>
        </tr>
        <tr>
            <td align="right"><textarea name="textfield" cols="80" rows="10"></textarea>

            </td>
        </tr>
        <tr>
            <td align="right">
                <div align="left">
                    <p><textarea name="textfield1" cols="80" rows="30"></textarea></p>
                    <p></p>
                </div>
            </td>
        </tr>
    </form>
</table>
</body>
</html>
