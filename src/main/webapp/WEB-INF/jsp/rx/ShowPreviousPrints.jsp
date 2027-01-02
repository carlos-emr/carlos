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
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Prescription Print History</title>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/"/>
    <carlos:stylesheet href="/rx/styles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
</head>
<body topmargin="0" leftmargin="0" vlink="#0000FF">
<table border="0" cellpadding="0" cellspacing="0"
       style="border-collapse: collapse" bordercolor="#111111" width="100%"
       id="AutoNumber1" height="100%">
    <tr>
        <td width="100%" height="100%" valign="top">
            <table cellpadding="0" cellspacing="2"
                   style="border-collapse: collapse" bordercolor="#111111" width="100%"
                   height="100%">
                <tr>
                    <td align="right"><span><input type="button" data-on-click="print-page"
                                                   value="Print" class="printCell"/></span>
                    </td>
                </tr>
                <tr>
                    <td>
                        <div class="DivContentSectionHead">Prescription Print History</div>
                    </td>
                </tr>
                <tr>
                    <td>
                        <table>
                            <tr>
                                <td width="100%">
                                    <table width="100%" cellpadding="3">
                                        <tr>
                                            <th align="left" width="50%" nowrap="nowrap"><b>Print Date</b></th>
                                            <th align="left" width="50%" nowrap="nowrap"><b>Provider</b></th>
                                        </tr>
                                        <tr>
                                            <td width="50%" valign="top" nowrap="nowrap"><carlos:encode value="${page.originalPrintDate}"/></td>
                                            <td width="50%" valign="top" nowrap="nowrap"><carlos:encode value="${page.originalProviderName}"/></td>
                                        </tr>
                                        <c:forEach var="reprint" items="${page.reprints}">
                                            <tr>
                                                <td style="width: 50%; vertical-align: top; white-space: nowrap;"><carlos:encode value="${reprint.printDate}"/></td>
                                                <td style="width: 50%; vertical-align: top; white-space: nowrap;"><carlos:encode value="${reprint.providerName}"/></td>
                                            </tr>
                                        </c:forEach>
                                    </table>
                                    <div style="margin-top: 10px; margin-left: 20px; width: 100%">
                                        <table width="100%" cellspacing="0" cellpadding="0">
                                            <tr></tr>
                                        </table>
                                    </div>
                                </td>
                            </tr>
                        </table>
                    </td>
                </tr>
                <tr height="100%">
                    <td></td>
                </tr>
            </table>
        </td>
    </tr>
</table>
</body>
</html>
