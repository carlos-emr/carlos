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
    CreateImmunizationSetConfig.jsp - Configure New Immunization Set Grid

    Model: page (CarlosImmunizationSetConfigViewModel), assembled by
    ImmunizationSetViewModelAssembler via ImmunizationSetController.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<fmt:message key="encounter.immunization.config.createImmunizationSetConfig.btnRender" var="btnRenderLabel"/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title><fmt:message key="encounter.immunization.config.createImmunizationSetConfig.title"/></title>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/encounterStyles.css"/>
    <carlos:stylesheet href="/css/encounter/immunization.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosImmunizationSet.js" defer="defer"/>
</head>
<body data-start="encounter.immunization.set.focusWindow">
<table border="0" cellpadding="0" cellspacing="0" class="imm-config-shell" id="AutoNumber1">
    <tr>
        <td class="imm-full-width imm-config-pad" colspan="2"></td>
    </tr>
    <tr>
        <td class="imm-config-bar-left">&nbsp;</td>
        <td class="imm-config-bar-right">
            <p class="ScreenTitle"><fmt:message key="encounter.immunization.config.createImmunizationSetConfig.msgCreateNew"/></p>
        </td>
    </tr>
    <tr>
        <td></td>
        <td class="imm-config-main">
            <table cellpadding="0" cellspacing="2" class="imm-config-shell">
                <tr>
                    <td>
                        <div class="DivContentTitle"><br/>
                            <fmt:message key="encounter.immunization.config.createImmunizationSetConfig.msgStep4"/><br/>
                            <fmt:message key="encounter.immunization.config.createImmunizationSetConfig.msgStep5"/><br/>
                            <fmt:message key="encounter.immunization.config.createImmunizationSetConfig.msgStep6"/>
                        </div>
                    </td>
                </tr>
                <tr>
                    <td>
                        <fmt:message key="encounter.immunization.config.createImmunizationSetConfig.msgSetName"/>:
                        ${carlos:forHtmlContent(page.setName())}
                    </td>
                </tr>
                <tr>
                    <td>
                        <form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/immunization/config/CreateImmunizationSetConfig" method="post">
                            <input type="hidden" name="name" id="setName" value="${carlos:forHtmlAttribute(page.setName())}"/>
                            <table border="1">
                                <c:forEach var="rowIdx" items="${page.rowIndices()}">
                                    <tr>
                                        <c:choose>
                                            <c:when test="${rowIdx == 0}">
                                                <c:forEach var="colIdx" items="${page.colIndices()}">
                                                    <c:choose>
                                                        <c:when test="${colIdx == 0}">
                                                            <th class="head">&nbsp;</th>
                                                        </c:when>
                                                        <c:otherwise>
                                                            <th class="head">
                                                                <textarea name="heading0D${carlos:forHtmlAttribute(colIdx)}" rows="2"></textarea>
                                                            </th>
                                                        </c:otherwise>
                                                    </c:choose>
                                                </c:forEach>
                                            </c:when>
                                            <c:otherwise>
                                                <c:forEach var="colIdx" items="${page.colIndices()}">
                                                    <c:choose>
                                                        <c:when test="${colIdx == 0}">
                                                            <td class="head">
                                                                <textarea name="immunization${carlos:forHtmlAttribute(rowIdx)}D0" rows="2"></textarea>
                                                            </td>
                                                        </c:when>
                                                        <c:otherwise>
                                                            <td class="grey imm-grid-cell">
                                                                <input type="checkbox"
                                                                       name="yearAge${carlos:forHtmlAttribute(rowIdx)}D${carlos:forHtmlAttribute(colIdx)}"
                                                                       data-on-change="encounter.immunization.set.switchColor"/>
                                                            </td>
                                                        </c:otherwise>
                                                    </c:choose>
                                                </c:forEach>
                                            </c:otherwise>
                                        </c:choose>
                                    </tr>
                                </c:forEach>
                                <tr>
                                    <td colspan="${carlos:forHtmlAttribute(page.cols())}">
                                        <input type="submit" value="${carlos:forHtmlAttribute(btnRenderLabel)}"/>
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
