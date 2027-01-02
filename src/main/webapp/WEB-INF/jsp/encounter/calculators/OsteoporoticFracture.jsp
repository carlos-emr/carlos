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
  Purpose: Display the osteoporotic fracture risk calculator.
  Features: Editable age, sex and T-score inputs with probability and age-band
  results; styling and scripts load from the application context path.
  Parameters: Legacy sex and age query parameters optionally prefill the form;
  calculation and editing occur in the browser.
  @since 2026-09-17
--%>

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<fmt:message key="encounter.calculators.OsteoporoticFracture.msgInvalidAge" var="msgInvalidAge"/>
<fmt:message key="encounter.calculators.OsteoporoticFracture.msgAverage" var="msgAverage"/>
<fmt:message key="encounter.calculators.OsteoporoticFracture.msgOsteoporoticFracture" var="msgOsteoporoticFracture"/>
<fmt:message key="encounter.calculators.OsteoporoticFracture.msg10YearProb" var="msg10YearProb"/>
<fmt:message key="encounter.calculators.OsteoporoticFracture.msgOverall" var="msgOverall"/>
<fmt:message key="encounter.calculators.OsteoporoticFracture.btnCalculate" var="btnCalculate"/>

<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">

<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="encounter.calculators.OsteoporoticFracture.title"/></title>
    <carlos:stylesheet href="/encounter/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/share/javascript/clinicalCalculatorAge.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosOsteoporoticFracture.js" defer="defer"/>
</head>

<body class="BodyStyle" vlink="#0000FF"
      data-start="encounter.osteoporoticFracture"
      data-msg-invalid-age="${carlos:forHtmlAttribute(msgInvalidAge)}"
      data-msg-average="${carlos:forHtmlAttribute(msgAverage)}"
      data-msg-fracture="${carlos:forHtmlAttribute(msgOsteoporoticFracture)}"
      data-msg-ten-year-prob="${carlos:forHtmlAttribute(msg10YearProb)}"
      data-msg-overall="${carlos:forHtmlAttribute(msgOverall)}">
<table class="MainTable" id="scrollNumber1" name="encounterTable">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn"><fmt:message key="encounter.calculators.OsteoporoticFracture.msgCalculators"/>
        </td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar">
                <tr>
                    <td><fmt:message key="encounter.calculators.OsteoporoticFracture.title"/></td>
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
                    <td>
                        <form name="calCorArDi">
                            <table>
                                <tr>
                                    <td><fmt:message key="encounter.calculators.OsteoporoticFracture.msgFemale"/>:
                                    </td>
                                    <td><input type="radio" name="sex" value="F" checked
                                               data-on-click="encounter.osteoporoticFracture.switchData"/></td>
                                </tr>
                                <tr>
                                    <td><fmt:message key="encounter.calculators.OsteoporoticFracture.msgMale"/>:
                                    </td>
                                    <td><input type="radio" name="sex" value="M"
                                               data-on-click="encounter.osteoporoticFracture.switchData"/></td>
                                </tr>
                                <tr>
                                    <td><fmt:message key="encounter.calculators.OsteoporoticFracture.msgAge"/>:
                                    </td>
                                    <td><input type="text" name="age" size="4"/></td>
                                </tr>
                                <tr>
                                    <td><fmt:message key="encounter.calculators.OsteoporoticFracture.msgTScore"/>:
                                    </td>
                                    <td><select name="tScore">
                                        <option value="1">1</option>
                                        <option value="2">0</option>
                                        <option value="3">-1</option>
                                        <option value="4">-2</option>
                                        <option value="5">&lt; -2.5</option>
                                    </select></td>
                                </tr>

                                <tr>
                                    <td colspan="2"><input type="button"
                                                           value="${carlos:forHtmlAttribute(btnCalculate)}"
                                                           data-on-click="encounter.osteoporoticFracture.calculate"/></td>
                                </tr>
                            </table>
                        </form>

                        <form name="second"><textarea name="prediction" rows="10"
                                                      cols="42" style="overflow: hidden"></textarea></form>
                        <input type="button" value="Paste" data-on-click="encounter.osteoporoticFracture.paste"/></td>
                    <td>&nbsp;</td>
                    <td align="center" valign="top">
                        <table class="outline">
                            <tr>
                                <td><fmt:message key="encounter.calculators.OsteoporoticFracture.msgCompare"/>
                                </td>
                            </tr>
                            <tr>
                                <td align="center"><fmt:message key="encounter.calculators.OsteoporoticFracture.msgProbability"/>
                                </td>
                            </tr>
                            <tr>
                                <td>
                                    <table class="grid" width="100%" align="center" cellspacing="0">
                                        <tr>
                                            <td rowspan="2" class="gridTitles"><fmt:message key="encounter.calculators.OsteoporoticFracture.msgAge"/></td>
                                            <td class="gridTitlesWOBottom"><fmt:message key="encounter.calculators.OsteoporoticFracture.msgOverall"/></td>
                                            <td colspan="5" class="gridTitlesWOBottom"><fmt:message key="encounter.calculators.OsteoporoticFracture.msgTScore"/></td>

                                        </tr>
                                        <tr>
                                            <td align="center" class="gridTitles"><fmt:message key="encounter.calculators.OsteoporoticFracture.msgAvg"/></td>
                                            <td class="gridTitles">1</td>
                                            <td class="gridTitles">0</td>
                                            <td class="gridTitles">-1</td>
                                            <td class="gridTitles">-2</td>
                                            <td class="gridTitles">&lt; -2.5</td>
                                        </tr>
                                        <tr>
                                            <td id="cell[1][6]">50</td>
                                            <td class="middleGrid" id="cell[1][0]">3.3</td>
                                            <td class="middleGrid" id="cell[1][1]">1.8</td>
                                            <td class="middleGrid" id="cell[1][2]">2.7</td>
                                            <td class="middleGrid" id="cell[1][3]">4.2</td>
                                            <td class="middleGrid" id="cell[1][4]">6.3</td>
                                            <td id="cell[1][5]">9.2</td>
                                        </tr>
                                        <tr>
                                            <td id="cell[2][6]">55</td>
                                            <td class="middleGrid" id="cell[2][0]">3.3</td>
                                            <td class="middleGrid" id="cell[2][1]">1.8</td>
                                            <td class="middleGrid" id="cell[2][2]">2.7</td>
                                            <td class="middleGrid" id="cell[2][3]">4.2</td>
                                            <td class="middleGrid" id="cell[2][4]">6.3</td>
                                            <td id="cell[2][5]">9.2</td>
                                        </tr>
                                        <tr>
                                            <td id="cell[3][6]">60</td>
                                            <td class="middleGrid" id="cell[3][0]">3.3</td>
                                            <td class="middleGrid" id="cell[3][1]">1.8</td>
                                            <td class="middleGrid" id="cell[3][2]">2.7</td>
                                            <td class="middleGrid" id="cell[3][3]">4.2</td>
                                            <td class="middleGrid" id="cell[3][4]">6.3</td>
                                            <td id="cell[3][5]">9.2</td>
                                        </tr>
                                        <tr>
                                            <td id="cell[4][6]">65</td>
                                            <td class="middleGrid" id="cell[4][0]">3.3</td>
                                            <td class="middleGrid" id="cell[4][1]">1.8</td>
                                            <td class="middleGrid" id="cell[4][2]">2.7</td>
                                            <td class="middleGrid" id="cell[4][3]">4.2</td>
                                            <td class="middleGrid" id="cell[4][4]">6.3</td>
                                            <td id="cell[4][5]">9.2</td>
                                        </tr>
                                        <tr>
                                            <td id="cell[5][6]">70</td>
                                            <td class="middleGrid" id="cell[5][0]">3.3</td>
                                            <td class="middleGrid" id="cell[5][1]">1.8</td>
                                            <td class="middleGrid" id="cell[5][2]">2.7</td>
                                            <td class="middleGrid" id="cell[5][3]">4.2</td>
                                            <td class="middleGrid" id="cell[5][4]">6.3</td>
                                            <td id="cell[5][5]">9.2</td>
                                        </tr>
                                        <tr>
                                            <td id="cell[6][6]">75</td>
                                            <td class="middleGrid" id="cell[6][0]">3.3</td>
                                            <td class="middleGrid" id="cell[6][1]">1.8</td>
                                            <td class="middleGrid" id="cell[6][2]">2.7</td>
                                            <td class="middleGrid" id="cell[6][3]">4.2</td>
                                            <td class="middleGrid" id="cell[6][4]">6.3</td>
                                            <td id="cell[6][5]">9.2</td>
                                        </tr>
                                        <tr>
                                            <td id="cell[7][6]">80</td>
                                            <td class="middleGrid" id="cell[7][0]">3.3</td>
                                            <td class="middleGrid" id="cell[7][1]">1.8</td>
                                            <td class="middleGrid" id="cell[7][2]">2.7</td>
                                            <td class="middleGrid" id="cell[7][3]">4.2</td>
                                            <td class="middleGrid" id="cell[7][4]">6.3</td>
                                            <td id="cell[7][5]">9.2</td>
                                        </tr>
                                        <tr>
                                            <td id="cell[8][6]">85</td>
                                            <td class="middleGrid" id="cell[8][0]">3.3</td>
                                            <td class="middleGrid" id="cell[8][1]">1.8</td>
                                            <td class="middleGrid" id="cell[8][2]">2.7</td>
                                            <td class="middleGrid" id="cell[8][3]">4.2</td>
                                            <td class="middleGrid" id="cell[8][4]">6.3</td>
                                            <td id="cell[8][5]">9.2</td>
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
    <tr>
        <td class="MainTableBottomRowLeftColumn"></td>
        <td class="MainTableBottomRowRightColumn"></td>
    </tr>
</table>
</body>
</html>
