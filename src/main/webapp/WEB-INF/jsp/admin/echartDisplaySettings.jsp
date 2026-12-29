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
    eChart Display Settings

    System-wide (not per-provider) toggles affecting what renders in the eChart.
    Currently: "Display OCEAN UI" (SystemPreferences key echart_show_ocean, matching
    OSCAR19's naming and default-on-when-unset behavior) — shows/hides the
    #ocean_placeholder div in newCaseManagementView.jsp (a static sibling right after
    #notCPP, at the bottom of the encounter, matching OSCAR19's own layout) that the
    Ocean Toolbar (CognisantMD eForms/eReferral integration) attaches itself to. This
    is independent of cme_js=ocean in carlos.properties, which controls whether the
    CME script tag loads at all (see newEncounterLayout.jsp / CustomInterfaceTag);
    this toggle only controls the placeholder the loaded script looks for, letting an
    admin turn the toolbar off at runtime without touching server config or
    restarting Tomcat. ocean_host ships preconfigured in carlos.properties, matching
    OSCAR19's own default oscar_mcmaster.properties.

    Calculators: one clinic-wide switch per entry of the chart's Calculators menu
    (encounter/ViewCalculators), from the EchartCalculator list. Every provider sees the
    same menu; a calculator with no saved value is on. Each ticked box posts its
    EchartCalculator name as a "calculator" value; unticked ones are saved as off.
    The hidden "calculatorSwitches" field tells the server that this form showed the switches:
    an unticked box posts nothing, so a form without them must not read as "all off".

    Also the ChartSpace default layout (#4349, SystemPreferences key chartspace_default_layout):
    the layout of providers who have not chosen their own in Preferences > eChart. The controller
    checks it against ChartSpacePreset and saves it with the Ocean switch in one transaction; an
    unknown value saves nothing (Ocean and calculator switches included) and shows csLayoutInvalid.

    Gated on the general "_admin" privilege (see EchartDisplaySettingsController for why
    "_admin.encounter" is not used).

    @since 2026-09-18
--%>
<!DOCTYPE HTML>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = session.getAttribute("userrole") + "," + session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<%@ page import="io.github.carlos_emr.carlos.commn.model.SystemPreferences" %>
<fmt:setBundle basename="oscarResources"/>

<html lang="${pageContext.response.locale.language}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.echartDisplaySettings.title"/></title>
        <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js" integrity="sha384-fN13EUrYXZkbgbPSDU5hWZG8zBI2EHSoHj5OJGWyMTO+MqbTug8sZw1T1UfHsWAq"></script>
        <script type="text/javascript" src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js" integrity="sha384-rrYZg18h8Kng0xHt9B6RkvjX4SYWmG8jlKHtH2q2PvoEk9S6Y4afq1Y5t9ouXU6b"></script>
        <script src="<%=request.getContextPath() %>/library/jquery/jquery-compat.js" integrity="sha384-T5B0FD+lgL6+EuQ53jQNKDxaEkTNdUT4GVDPHadijt/iOoeK5SOn5MLVS/kQ/UtJ"></script>
        <script type="text/javascript" src="<%=request.getContextPath() %>/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" integrity="sha384-S6UozSaJNgQ3D6xkw7/BaHA8K8HtFnBVZZTHl7/szX4B0hR+NL+oxT2aUWIHRvWY"></script>
    </head>

    <body class="BodyStyle">

    <h4><fmt:message key="admin.echartDisplaySettings.heading"/></h4>

    <form name="echartDisplaySettingsForm" method="post" action="${pageContext.request.contextPath}/admin/EchartDisplaySettings">
        <input type="hidden" name="dboperation" value="Save">

        <div class="card" style="max-width: 640px;">
            <div class="card-body">
                <div class="form-check form-switch mb-2">
                    <input class="form-check-input" type="checkbox" id="echart_show_ocean"
                           name="<%=SystemPreferences.ECHART_PREFERENCE_KEYS.echart_show_ocean.name()%>"
                           value="true" ${displayOceanUI ? "checked" : ""} />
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
                <select class="form-select form-select-sm" id="chartspace_default_layout"
                        name="<%=SystemPreferences.CHARTSPACE_PREFERENCE_KEYS.chartspace_default_layout.name()%>"
                        aria-describedby="chartspace_default_layout_help"${csLayoutInvalid ? ' aria-invalid="true"' : ''}>
                    <c:forEach var="preset" items="${csLayoutPresets}">
                        <fmt:message key="${preset.labelKey()}" var="presetLabel"/>
                        <option value="<carlos:encode value="${preset.id()}" context="htmlAttribute"/>"${preset.id() == csDefaultLayout ? ' selected' : ''}><carlos:encode value="${presetLabel}"/></option>
                    </c:forEach>
                </select>
                <div class="form-text text-muted" id="chartspace_default_layout_help">
                    <fmt:message key="admin.echartDisplaySettings.chartSpaceLayoutHelp"/>
                </div>
                <c:if test="${csLayoutInvalid}">
                    <div class="text-danger" role="alert"><fmt:message key="admin.echartDisplaySettings.chartSpaceLayoutInvalid"/></div>
                </c:if>
                <c:if test="${csDefaultLayoutStoredInvalid}">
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
                <input type="hidden" name="calculatorSwitches" value="shown">
                <c:forEach var="entry" items="${calculatorAvailability}">
                    <div class="form-check mb-1">
                        <input class="form-check-input" type="checkbox"
                               id="calculator_${entry.key.name()}" name="calculator"
                               value="${entry.key.name()}" ${entry.value ? "checked" : ""} />
                        <label class="form-check-label" for="calculator_${entry.key.name()}">
                            <fmt:message key="${entry.key.labelKey}"/>
                            <c:if test="${entry.key.external}">
                                <span class="text-muted small">(<fmt:message key="admin.echartDisplaySettings.calculatorExternal"/>)</span>
                            </c:if>
                        </label>
                    </div>
                </c:forEach>
            </div>
        </div>

        <p></p>
        <input type="submit"
               name="saveEchartDisplaySettings" value="<fmt:message key='global.save'/>"/>
        <c:if test="${saved}">
            <span style="color:green;"><fmt:message key="admin.echartDisplaySettings.saved"/></span>
        </c:if>
    </form>
    </body>
</html>
