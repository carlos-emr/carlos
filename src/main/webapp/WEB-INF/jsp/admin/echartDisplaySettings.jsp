<%--
    SPDX-License-Identifier: GPL-3.0-or-later
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
    Clinic-wide settings of the chart.

    The Ocean switch decides whether newCaseManagementView.jsp has the element that the Ocean Toolbar (CognisantMD eForms
    and eReferral) attaches itself to. It is independent of cme_js=ocean in carlos.properties, which loads the script of
    the toolbar: the switch turns the toolbar off without a change on the server and without a restart.

    @since 2026-09-18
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
        <title><fmt:message key="admin.echartDisplaySettings.title"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css" type="text/css"/>
    </head>

    <body class="BodyStyle">

    <h4><fmt:message key="admin.echartDisplaySettings.heading"/></h4>

    <form name="echartDisplaySettingsForm" method="post" action="${pageContext.request.contextPath}/admin/EchartDisplaySettingsSave">

        <div class="card" style="max-width: 640px;">
            <div class="card-body">
                <div class="form-check form-switch mb-2">
                    <input class="form-check-input" type="checkbox" id="echart_show_ocean" name="echart_show_ocean"
                           value="true" <c:if test="${displayOcean}">checked</c:if>/>
                    <label class="form-check-label" for="echart_show_ocean">
                        <fmt:message key="admin.echartDisplaySettings.displayOceanUI"/>
                    </label>
                </div>
                <div class="form-text text-muted">
                    <fmt:message key="admin.echartDisplaySettings.displayOceanUIHelp"/>
                </div>
            </div>
        </div>

        <div class="card mt-2" style="max-width: 640px;">
            <div class="card-body">
                <label class="form-label" for="chartspace_default_layout">
                    <fmt:message key="admin.echartDisplaySettings.chartSpaceLayout"/>
                </label>
                <select class="form-select form-select-sm" id="chartspace_default_layout" name="chartspace_default_layout"
                        aria-describedby="chartspace_default_layout_help" <c:if test="${chosenLayoutUnknown}">aria-invalid="true"</c:if>>
                    <c:forEach var="layout" items="${layouts}">
                        <fmt:message key="${layout.labelKey()}" var="layoutLabel"/>
                        <option value="${carlos:forHtmlAttribute(layout.id())}" <c:if test="${layout == defaultLayout}">selected</c:if>><carlos:encode value="${layoutLabel}"/></option>
                    </c:forEach>
                </select>
                <div class="form-text text-muted" id="chartspace_default_layout_help">
                    <fmt:message key="admin.echartDisplaySettings.chartSpaceLayoutHelp"/>
                </div>
                <c:if test="${chosenLayoutUnknown}">
                    <div class="text-danger" role="alert"><fmt:message key="admin.echartDisplaySettings.chartSpaceLayoutInvalid"/></div>
                </c:if>
                <c:if test="${storedLayoutUnknown}">
                    <div class="text-warning-emphasis"><fmt:message key="admin.echartDisplaySettings.chartSpaceLayoutStoredInvalid"/></div>
                </c:if>
            </div>
        </div>

        <div class="card mt-3" style="max-width: 640px;">
            <div class="card-body">
                <h5 class="card-title"><fmt:message key="admin.echartDisplaySettings.calculatorsHeading"/></h5>
                <p class="form-text text-muted">
                    <fmt:message key="admin.echartDisplaySettings.calculatorsHelp"/>
                </p>
                <c:forEach var="entry" items="${calculators}">
                    <c:set var="calculator" value="${entry.key}"/>
                    <div class="form-check mb-1">
                        <input class="form-check-input" type="checkbox" id="calculator_${carlos:forHtmlAttribute(calculator.name())}" name="calculator"
                               value="${carlos:forHtmlAttribute(calculator.name())}" <c:if test="${entry.value}">checked</c:if>/>
                        <label class="form-check-label" for="calculator_${carlos:forHtmlAttribute(calculator.name())}">
                            <fmt:message key="${calculator.labelKey}"/>
                            <c:if test="${calculator.external}">
                                <span class="text-muted small">(<fmt:message key="admin.echartDisplaySettings.calculatorExternal"/>)</span>
                            </c:if>
                        </label>
                    </div>
                </c:forEach>
            </div>
        </div>

        <p></p>
        <input type="submit" value="<fmt:message key='global.save'/>"/>
        <c:if test="${saved}">
            <span style="color:green;"><fmt:message key="admin.echartDisplaySettings.saved"/></span>
        </c:if>
    </form>
    </body>
</html>
