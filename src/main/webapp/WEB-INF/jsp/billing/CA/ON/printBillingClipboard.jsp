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
  Purpose: Supports printBillingClipboard in the Ontario billing workflow.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%--
    Ontario Billing clipboard print preview. Receives `textfield` and
    `textfield1` POST parameters from billingClipboard.jsp and renders
    them as a printable <pre> block.

    @since 2006
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <title>oscarBilling :: Clip board ::</title>
    <carlos:stylesheet href="/billing/CA/ON/billing.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
</head>

<body leftmargin="0" topmargin="5" rightmargin="0">
<table width="100%" border="0" cellspacing="0" cellpadding="0">
    <tr bgcolor="#000000">
        <td height="40" width="20%">
            <form><input class=mbttn type=button name=print value=PRINT
                         data-on-click="print-page"><input class=mbttn type=button
                                                       name=back value=BACK data-on-click="go-back">
            </form>
        </td>
        <td width="80%" align="left" bgcolor="#000000">
            <p><font face="Verdana, Arial, Helvetica, sans-serif"
                     color="#FFFFFF"><b><font
                    face="Arial, Helvetica, sans-serif" size="4">oscar<font
                    size="3">Billing</font></font></b></font> <font color="#CCCCCC">Ciipboard </font></p>
        </td>
    </tr>
</table>


<pre>
<carlos:encode value="${param['textfield']}" context="html"/>
</pre>

<pre>
<c:set var="tmp1Value" value="${empty param['textfield1'] ? '' : param['textfield1']}"/>
<c:set var="tmp1Len" value="${fn:length(tmp1Value)}"/>
<c:forEach begin="0" end="${tmp1Len / 80}" varStatus="loop">
    <c:set var="lineStart" value="${loop.index * 80}"/>
    <c:if test="${lineStart < tmp1Len}"><c:set var="lineEnd" value="${lineStart + 80 > tmp1Len ? tmp1Len : lineStart + 80}"/><carlos:encode value="${fn:substring(tmp1Value, lineStart, lineEnd)}" context="html"/>
</c:if></c:forEach>
</pre>


</body>
</html>
