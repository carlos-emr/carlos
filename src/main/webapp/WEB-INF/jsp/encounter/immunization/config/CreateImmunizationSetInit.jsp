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
    CreateImmunizationSetInit.jsp - Step 1 for Creating a Clinic Immunization Set

    Served by ImmunizationWindowController#newSet and re-rendered with validation
    errors by ImmunizationSetController#showGrid.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<fmt:message key="encounter.immunization.config.createImmunizationSetinit.btnNext" var="btnNextLabel"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title><fmt:message key="encounter.immunization.config.createImmunizationSetinit.title"/></title>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/encounterStyles.css"/>
    <carlos:stylesheet href="/css/encounter/immunization.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosImmunizationSet.js" defer="defer"/>
</head>
<body data-start="encounter.immunization.set.focusWindow">
<c:if test="${not empty actionErrors or not empty fieldErrors}">
    <div class="action-errors">
        <carlos:messages value="${actionErrors}" fields="${fieldErrors}" cssClass="errorMessage"/>
    </div>
</c:if>
<table border="0" cellpadding="0" cellspacing="0" class="imm-config-shell" id="AutoNumber1">
    <tr>
        <td class="imm-full-width imm-config-pad" colspan="2"></td>
    </tr>
    <tr>
        <td class="imm-config-bar-left">&nbsp;</td>
        <td class="imm-config-bar-right">
            <p class="ScreenTitle"><fmt:message key="encounter.immunization.config.createImmunizationSetinit.msgCreateNewSet"/></p>
        </td>
    </tr>
    <tr>
        <td></td>
        <td class="imm-config-main">
            <table cellpadding="0" cellspacing="2" class="imm-config-shell">
                <tr>
                    <td>
                        <div><fmt:message key="encounter.immunization.config.createImmunizationSetinit.msgFollowSteps"/></div>
                    </td>
                </tr>
                <tr>
                    <td>
                        <div class="DivContentTitle"><br/>
                            <fmt:message key="encounter.immunization.config.createImmunizationSetinit.msgStep1"/><br/>
                            <fmt:message key="encounter.immunization.config.createImmunizationSetinit.msgStep2"/><br/>
                            <fmt:message key="encounter.immunization.config.createImmunizationSetinit.msgStep3"/><br/>
                            <br/><br/>
                        </div>
                    </td>
                </tr>
                <tr>
                    <td>
                        <form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/immunization/config/CreateInitImmunization" method="post">
                            <table cellspacing="1">
                                <tr>
                                    <td class="cells"><fmt:message key="encounter.immunization.config.createImmunizationSetinit.formSetName"/>:</td>
                                    <td class="cells"><input type="text" name="setName" id="setName"/></td>
                                </tr>
                                <tr>
                                    <td class="cells"><fmt:message key="encounter.immunization.config.createImmunizationSetinit.formNRows"/>:</td>
                                    <td class="cells"><input type="text" name="numRows" id="numRows"/></td>
                                </tr>
                                <tr>
                                    <td class="cells"><fmt:message key="encounter.immunization.config.createImmunizationSetinit.formNCol"/>:</td>
                                    <td class="cells"><input type="text" name="numCols" id="numCols"/></td>
                                </tr>
                                <tr>
                                    <td>
                                        <input type="submit" value="${carlos:forHtmlAttribute(btnNextLabel)}"/>
                                    </td>
                                </tr>
                            </table>
                        </form>
                    </td>
                </tr>
                <tr>
                    <td></td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="imm-config-divider"></td>
        <td class="imm-config-divider"></td>
    </tr>
    <tr>
        <td class="imm-full-width" colspan="2">&nbsp;</td>
    </tr>
    <tr>
        <td class="imm-config-footer" colspan="2"></td>
    </tr>
</table>
</body>
</html>
