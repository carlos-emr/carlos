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

<%--
  Purpose: Display the simple arithmetic calculator from the encounter menu.
  Features: Browser-side numeric entry, operators and clearing, with styling
  and scripts resolved against the application context from the nested route.
  Parameters: No request parameters are consumed; button input stays in the browser.
  @since 2026-09-17
--%>

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>

<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">

<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="encounter.calculators.SimpleCalculator.title"/></title>
    <carlos:stylesheet href="/encounter/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosSimpleCalculator.js" defer="defer"/>
</head>

<body class="BodyStyle" vlink="#0000FF">
<table class="MainTable" id="scrollNumber1" name="encounterTable">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn"><fmt:message key="encounter.calculators.SimpleCalculator.module"/></td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar">
                <tr>
                    <td><fmt:message key="encounter.calculators.SimpleCalculator.msgTitle"/></td>
                    <td>&nbsp;</td>
                    <td style="text-align: right"><a
                            href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                            href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn">&nbsp;</td>
        <td class="MainTableRightColumn">
            <table>
                <tr>
                    <td style="text-align: center;">
                        <table>
                            <tr>
                                <td id="blah"></td>
                            </tr>
                        </table>
                        <fmt:message key="encounter.calculators.SimpleCalculator.MsgUsage"/>

                        <form name="rcform"><input type="text" value="0" name="display">
                            <table>
                                <tr>
                                    <td><input type="button" value="M+"
                                               data-on-click="encounter.simpleCalculator.memory" data-op="+"
                                               class="calFunctionButton" title="Add to Memory"></td>
                                    <td><input type="button" value="M-"
                                               data-on-click="encounter.simpleCalculator.memory" data-op="-"
                                               class="calFunctionButton" title="Subtract from Memory"></td>
                                    <td><input type="button" value="MS"
                                               data-on-click="encounter.simpleCalculator.memory" data-op="S"
                                               class="calFunctionButton" title="Save this Number to Memory"></td>
                                    <td><input type="button" value="MC"
                                               data-on-click="encounter.simpleCalculator.memory" data-op="C"
                                               class="calFunctionButton" title="Clear Memory"></td>
                                    <td><input type="button" value="MR"
                                               data-on-click="encounter.simpleCalculator.memory" data-op="R"
                                               class="calFunctionButton" title="Recall Memory"></td>
                                </tr>
                                <tr>
                                    <td><input type="button" value="+/-"
                                               data-on-click="encounter.simpleCalculator.reverseSign"
                                               class="calFunctionButton"></td>
                                    <td><input type="button" value="7"
                                               data-on-click="encounter.simpleCalculator.digit" data-digit="7"
                                               class="calDigitButton"></td>
                                    <td><input type="button" value="8"
                                               data-on-click="encounter.simpleCalculator.digit" data-digit="8"
                                               class="calDigitButton"></td>
                                    <td><input type="button" value="9"
                                               data-on-click="encounter.simpleCalculator.digit" data-digit="9"
                                               class="calDigitButton"></td>
                                    <td><input type="button" value="/"
                                               data-on-click="encounter.simpleCalculator.op" data-op="/"
                                               class="calFunctionButton"></td>
                                </tr>
                                <tr>
                                    <td><input type="button" value="^"
                                               data-on-click="encounter.simpleCalculator.op" data-op="^"
                                               class="calFunctionButton"></td>
                                    <td><input type="button" value="4"
                                               data-on-click="encounter.simpleCalculator.digit" data-digit="4"
                                               class="calDigitButton"></td>
                                    <td><input type="button" value="5"
                                               data-on-click="encounter.simpleCalculator.digit" data-digit="5"
                                               class="calDigitButton"></td>
                                    <td><input type="button" value="6"
                                               data-on-click="encounter.simpleCalculator.digit" data-digit="6"
                                               class="calDigitButton"></td>
                                    <td><input type="button" value="*"
                                               data-on-click="encounter.simpleCalculator.op" data-op="*"
                                               class="calFunctionButton"></td>
                                </tr>
                                <tr>
                                    <td><input type="button" value="C"
                                               data-on-click="encounter.simpleCalculator.clear"
                                               class="calFunctionButton"></td>
                                    <td><input type="button" value="1"
                                               data-on-click="encounter.simpleCalculator.digit" data-digit="1"
                                               class="calDigitButton"></td>
                                    <td><input type="button" value="2"
                                               data-on-click="encounter.simpleCalculator.digit" data-digit="2"
                                               class="calDigitButton"></td>
                                    <td><input type="button" value="3"
                                               data-on-click="encounter.simpleCalculator.digit" data-digit="3"
                                               class="calDigitButton"></td>
                                    <td><input type="button" value="-"
                                               data-on-click="encounter.simpleCalculator.op" data-op="-"
                                               class="calFunctionButton"></td>
                                </tr>
                                <tr>
                                    <td><input type="button" value="CE"
                                               data-on-click="encounter.simpleCalculator.clearEntry"
                                               class="calFunctionButton"></td>
                                    <td><input type="button" value="0"
                                               data-on-click="encounter.simpleCalculator.digit" data-digit="0"
                                               class="calDigitButton"></td>
                                    <td><input type="button" value="."
                                               data-on-click="encounter.simpleCalculator.digit" data-digit="."
                                               class="calDigitButton"></td>
                                    <td><input type="button" value="="
                                               data-on-click="encounter.simpleCalculator.equals"
                                               class="calFunctionButton"></td>
                                    <td><input type="button" value="+"
                                               data-on-click="encounter.simpleCalculator.op" data-op="+"
                                               class="calFunctionButton"></td>
                                </tr>
                            </table>
                        </form>
                    </td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableBottomRowLeftColumn"></td>
        <td class="MainTableBottomRowRightColumn"></td>
    </tr>
</table>
</body>
</html>
