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
  Purpose: Display general clinical calculation and conversion tools.
  Features: Browser-side calculation controls and application-context styling
  that loads correctly when the page opens from its nested calculator route.
  Parameters: No request parameters are consumed; users enter values in the page.
  @since 2026-09-17
--%>

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<fmt:message key="encounter.calculators.GeneralCalculators.btnCalibrate" var="btnCalibrate"/>
<fmt:message key="encounter.calculators.GeneralCalculators.btnCalculate" var="btnCalculate"/>

<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">

<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="encounter.calculators.GeneralCalculators.title"/></title>
    <carlos:stylesheet href="/encounter/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosGeneralCalculators.js" defer="defer"/>
</head>

<body class="BodyStyle" vlink="#0000FF" data-start="encounter.generalCalculators">
<table class="MainTable" id="scrollNumber1" name="encounterTable">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn"><fmt:message key="encounter.calculators.GeneralCalculators.msgCalculators"/>
        </td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar">
                <tr>
                    <td><fmt:message key="encounter.calculators.GeneralCalculators.msgTitle"/></td>
                    <td>&nbsp;</td>
                    <td style="text-align: right"><a
                            href="${pageContext.request.contextPath}/encounter/ViewAbout"
                            rel="noopener"
                            data-on-click="open-window"
                            data-window="attachment"
                            data-window-size="400x300"><fmt:message key="global.about"/></a> | <a
                            href="${pageContext.request.contextPath}/encounter/ViewLicense"
                            rel="noopener"
                            data-on-click="open-window"
                            data-window="attachment"
                            data-window-size="400x300"><fmt:message key="global.license"/></a></td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn" valign="top"><a href="#distance"><fmt:message key="encounter.calculators.GeneralCalculators.msgDistance"/></a> <a
                href="#weight"><fmt:message key="encounter.calculators.GeneralCalculators.msgWeight"/></a> <a
                href="#volume"><fmt:message key="encounter.calculators.GeneralCalculators.msgVolume"/></a> <a
                href="#temps"><fmt:message key="encounter.calculators.GeneralCalculators.msgTemperatures"/></a>
        </td>
        <td class="MainTableRightColumn">
            <table>
                <tr>
                    <td style="text-align: center">
                        <form method="post">
                            <table border="2" cellpadding="3" cellspacing="0">
                                <tr class="Header">
                                    <td colspan="7" align="center" valign="middle"><a name="distance"><b><fmt:message key="encounter.calculators.GeneralCalculators.msgDistanceConversion"/></b></a>
                                    </td>
                                </tr>
                                <tr>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgMeters"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgInches"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgFeet"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgYards"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgMiles"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgNauticalMiles"/></td>
                                    <td><input type="button"
                                               value="${carlos:forHtmlAttribute(btnCalibrate)}"
                                               data-on-click="encounter.generalCalculators.reset"></td>
                                </tr>
                                <tr>
                                    <td><input type="text" name="val1" size="7"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val2" size="7"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val3" size="7"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val4" size="7"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val5" size="7"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val6" size="7"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="button"
                                               value="${carlos:forHtmlAttribute(btnCalculate)}"
                                               data-on-click="encounter.generalCalculators.convert"></td>
                                </tr>
                            </table>
                        </form>
                        <form method="post">
                            <table border="2" cellpadding="3" cellspacing="0">
                                <tr class="Header">
                                    <td colspan="8" align="center" valign="middle" style="font-weight: bold">
                                        <a name="weight"><b><fmt:message key="encounter.calculators.GeneralCalculators.msgWightConversion"/></b></a>
                                    </td>
                                </tr>
                                <tr>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgKilograms"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgOunces"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgPounds"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgTroyPounds"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgStones"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgShortTons"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgLongTons"/></td>
                                    <td><input type="button"
                                               value="${carlos:forHtmlAttribute(btnCalibrate)}"
                                               data-on-click="encounter.generalCalculators.reset"></td>
                                </tr>
                                <tr>
                                    <td><input type="text" name="val1" size="6"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val2" size="6"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val3" size="6"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val4" size="6"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val5" size="6"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val6" size="6"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val7" size="6"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="button"
                                               value="${carlos:forHtmlAttribute(btnCalculate)}"
                                               data-on-click="encounter.generalCalculators.convert"></td>
                                </tr>
                            </table>
                        </form>
                        <form method="post">
                            <table border="2" cellpadding="3" cellspacing="0">
                                <tr class="Header">
                                    <td colspan="7" align="center" valign="middle"><a name="volume"><b><fmt:message key="encounter.calculators.GeneralCalculators.msgVolumeConversion"/></b></a>
                                    </td>
                                </tr>
                                <tr>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgLitres"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgFluid"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgQuarts"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgGallons"/></td>
                                    <td align="center"><fmt:message key="encounter.calculators.GeneralCalculators.msgImperialGallons"/></td>
                                    <td><input type="button"
                                               value="${carlos:forHtmlAttribute(btnCalibrate)}"
                                               data-on-click="encounter.generalCalculators.reset"></td>
                                </tr>
                                <tr>
                                    <td><input type="text" name="val1" size="6"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val2" size="6"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val3" size="6"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val4" size="6"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="text" name="val5" size="6"
                                               data-on-input="encounter.generalCalculators.clearOthers"></td>
                                    <td><input type="button"
                                               value="${carlos:forHtmlAttribute(btnCalculate)}"
                                               data-on-click="encounter.generalCalculators.convert"></td>
                                </tr>
                            </table>
                        </form>
                        <table border="2" cellpadding="3" cellspacing="0">
                            <tr class="Header">
                                <td colspan="3" align="center" valign="middle"><a name="temps"><b><fmt:message key="encounter.calculators.GeneralCalculators.msgTemperaturesConversion"/></b></a>
                                </td>
                            </tr>
                            <tr>
                                <td><fmt:message key="encounter.calculators.GeneralCalculators.msgInstructions1"/></td>
                                <td><fmt:message key="encounter.calculators.GeneralCalculators.msgInstructions2"/></td>
                                <td><fmt:message key="encounter.calculators.GeneralCalculators.msgInstructions3"/></td>
                            </tr>
                        </table>

                        <form method="post">
                            <table border="2" cellpadding="3" cellspacing="0" width="100%" height="100%">
                                <tr>
                                    <td width="50%" style="text-align: center;" nowrap><fmt:message key="encounter.calculators.GeneralCalculators.msgFahrenheit"/>
                                        <input type="text" name="F" value="32"
                                               data-on-change="encounter.generalCalculators.convertTemp"
                                               data-output="C"
                                               data-to-celsius="true"></td>
                                    <td width="50%" style="text-align: center;" nowrap><fmt:message key="encounter.calculators.GeneralCalculators.msgCelsius"/>
                                        <input type="text" name="C" value="0"
                                               data-on-change="encounter.generalCalculators.convertTemp"
                                               data-output="F"
                                               data-to-celsius="false"></td>
                                </tr>
                            </table>
                        </form>

                    </td>
                </tr>
                <tr>
                    <td style="text-align: center">&nbsp;</td>
                </tr>
                <tr>
                    <td style="text-align: center">&nbsp;</td>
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
