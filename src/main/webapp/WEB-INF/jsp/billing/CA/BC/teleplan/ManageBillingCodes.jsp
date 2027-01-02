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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">

    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>
            Manage Billing Codes
        </title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/billing/CA/BC/manageBillingCodes.js" defer="defer"/>

        <style type="text/css">
            div.ImmSet {
                background-color: #ffffff;
                clear: left;
                margin-top: 10px;
            }

            div.ImmSet li a {
                text-decoration: none;
                color: blue;
            }

            div.ImmSet li a:hover {
                text-decoration: none;
                color: red;
            }

            div.ImmSet li a:visited {
                text-decoration: none;
                color: blue;
            }

            div.onPrint {
                display: none;
            }

            body {
                font-size: 100%;
            }

            div.leftBox {
                width: 90%;
                margin-top: 2px;
                margin-left: 3px;
                margin-right: 3px;
                float: left;
            }

            div.leftBox h3 {
                background-color: #ccccff;
                font-size: 8pt;
                font-variant: small-caps;
                font-weight: bold;
                margin-top: 0px;
                padding-top: 0px;
                margin-bottom: 0px;
                padding-bottom: 0px;
            }

            div.leftBox ul {
                font-size: 1.0em;
                list-style: none;
                list-style-type: none;
                list-style-position: outside;
                padding-left: 1px;
                margin-left: 1px;
                margin-top: 0px;
                padding-top: 1px;
                margin-bottom: 0px;
                padding-bottom: 0px;
            }

            div.leftBox li {
                padding-right: 15px;
                white-space: nowrap;
            }

            div.headPrevention {
                position: relative;
                float: left;
                width: 8.4em;
                height: 2.5em;
            }

            div.headPrevention p {
                background: #EEF;
                margin: 0;
                padding: 4px 5px;
                line-height: 1.3;
                text-align: justify;
                height: 2em;
                font-family: sans-serif;
                border-left: 0px;
            }

            div.headPrevention a {
                text-decoration: none;
            }

            div.headPrevention a:active,
            div.headPrevention a:hover,
            div.headPrevention a:link,
            div.headPrevention a:visited {
                color: blue;
            }

            div.preventionProcedure {
                width: 10em;
                float: left;
                margin-left: 3px;
                margin-bottom: 3px;
            }

            div.preventionProcedure p {
                font-size: 0.8em;
                font-family: verdana, tahoma, sans-serif;
                background: #F0F0E7;
                margin: 0;
                padding: 1px 2px;
            }

            div.preventionSection {
                width: 100%;
                position: relative;
                margin-top: 5px;
                float: left;
                clear: left;
            }

            div.preventionSet {
                border: thin solid grey;
                clear: left;
            }

            div.recommendations {
                font-family: verdana, tahoma, sans-serif;
                font-size: 1.2em;
            }

            div.recommendations ul {
                padding-left: 15px;
                margin-left: 1px;
                margin-top: 0px;
                padding-top: 1px;
                margin-bottom: 0px;
                padding-bottom: 0px;
            }

            tr.newCode {
                background-color: #66FF66;
            }

            tr.nochange {
                display: none;
            }

            tr.down {
                background-color: red;
            }

            tr.up {
                background-color: #33FF33;
            }
        </style>

    </head>

    <body class="BodyStyle">

    <table class="MainTable" id="scrollNumber1">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRowLeftColumn">
                teleplan
            </td>
            <td class="MainTableTopRowRightColumn">
                <table class="TopStatusBar">
                    <tr>
                        <td>
                            manage billing codes
                        </td>
                        <td>&nbsp;
                        </td>
                        <td style="text-align:right">
                            <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/ViewHelp" target="_blank" rel="noopener" data-on-click="open-window" data-window-size="400x300"><fmt:message key="global.help"/></a> |
                            <%@ include file="/WEB-INF/jsp/includes/about-license-links.jspf" %>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td class="MainTableLeftColumn" valign="top">
                &nbsp;
            </td>

            <td valign="top" class="MainTableRightColumn">

                <form action="${pageContext.request.contextPath}/billing/CA/BC/ManageTeleplanCommitBillingCodes" method="post">
                    <input type="submit" value="Update Codes"/>
                    <table border="1">
                        <tr>
                            <th>Update</th>
                            <th>Code</th>
                            <th>OLD Fee</th>
                            <th>NEW Fee</th>
                            <th>Desc</th>
                            <th>Status</th>
                        </tr>
                        <c:forEach items="${page.codes}" var="code">
                            <tr class="${carlos:forHtmlAttribute(code.status)}">
                                <td><input type="checkbox" name="codes" value="${carlos:forHtmlAttribute(code.line)}"<c:if test="${code.selected}"> checked="checked"</c:if>/></td>
                                <td><carlos:encode value="${code.code}"/></td>
                                <td><carlos:encode value="${code.oldFee}"/></td>
                                <td><carlos:encode value="${code.newFee}"/></td>
                                <td><carlos:encode value="${code.desc}"/></td>
                                <td><carlos:encode value="${code.status}"/></td>
                            </tr>
                        </c:forEach>
                    </table>
                </form>
            </td>
        </tr>
        <tr>
            <td class="MainTableBottomRowLeftColumn">
                <input type="button" class="noPrint" name="printButton" data-on-click="billing.codes.enablePrint"
                       value="Enable Print"/>
                &nbsp;
            </td>
            <td class="MainTableBottomRowRightColumn" valign="top">
                &nbsp;
            </td>
        </tr>
    </table>
    </body>
</html>
