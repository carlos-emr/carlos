<%--
    SPDX-License-Identifier: GPL-3.0-or-later

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/mainMenu.jsp.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib tagdir="/WEB-INF/tags/provider" prefix="ptag" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="provider.appointmentProviderAdminDay.viewProvAval" var="viewProvAvalTitle"/>
<fmt:message key="ScratchPad.title" var="scratchTitle"/>
<fmt:message key="provider.appointmentProviderAdminDay.msgSettings" var="settingsTitle"/>
<fmt:message key="global.btnLogout" var="logoutTitle"/>

<input type="hidden" value="${pageContext.servletContext.contextPath}" id="contextPath" />
<table id="firstTable" class="noprint" role="presentation" data-carlos-main-menu>
    <tr>
        <td id="firstMenu">
            <div class="icon-container">
                <img alt="CARLOS EMR" src="${carlos:forHtmlAttribute(mainMenu.logoUrl)}" width="19">
            </div>
            <ul id="navlist">
                <c:choose>
                    <c:when test="${mainMenu.viewAll}">
                        <li class="${mainMenu.scheduleTabActive ? 'nav-active' : ''}">
                            <a href="#" data-menu-action="review" data-review-key="0"
                               title="${carlos:forHtmlAttribute(viewProvAvalTitle)}">
                                <fmt:message key="provider.appointmentProviderAdminDay.schedView"/>
                            </a>
                        </li>
                    </c:when>
                    <c:otherwise>
                        <li class="${mainMenu.scheduleTabActive ? 'nav-active' : ''}">
                            <a href="${carlos:forHtmlAttribute(mainMenu.scheduleUrl)}">
                                <fmt:message key="provider.appointmentProviderAdminDay.schedView"/>
                            </a>
                        </li>
                    </c:otherwise>
                </c:choose>
                <c:if test="${not empty mainMenu.scheduleWorkspaceUrl}">
                    <li id="scheduleWorkspaceNav">
                        <a href="${carlos:forHtmlAttribute(mainMenu.scheduleWorkspaceUrl)}"><fmt:message key="schedule.workspace.openWorkspace"/></a>
                    </li>
                </c:if>

                <c:choose>
                    <c:when test="${mainMenu.mobileOptimized}">
                        <li id="menu"><a class="leftButton top" data-menu-action="toggle" data-menu-target="navlistcontents">
                            <fmt:message key="global.menu"/></a>
                            <ul id="navlistcontents" style="display:none;">
                                <ptag:mainMenuItems menu="${mainMenu}"/>
                            </ul>
                        </li>
                    </c:when>
                    <c:otherwise>
                        <ptag:mainMenuItems menu="${mainMenu}"/>
                    </c:otherwise>
                </c:choose>
            </ul>
        </td>

        <td id="userSettings">
            <ul id="userSettingsMenu">
                <li>
                    <a title="${carlos:forHtmlAttribute(scratchTitle)}" href="#"
                       data-menu-url="${carlos:forHtmlAttribute(mainMenu.scratchUrl)}"
                       data-menu-popup="popup" data-menu-size="700x1024" data-menu-window="scratch"><span
                            class="fa-solid fa-rectangle-list"></span></a>
                </li>
                <li>
                    <c:choose>
                        <c:when test="${mainMenu.canOpenPreferences}">
                            <a href="#"
                               data-menu-url="${carlos:forHtmlAttribute(mainMenu.preferencesUrl)}"
                               data-menu-popup="page" data-menu-size="800x1000"
                               title="${carlos:forHtmlAttribute(settingsTitle)}">
                                <span class="fa-solid fa-user"></span>
                                <span><carlos:encode value="${mainMenu.userDisplayName}"/></span>
                            </a>
                        </c:when>
                        <c:otherwise>
                            <span class="fa-solid fa-user"></span>
                            <span><carlos:encode value="${mainMenu.userDisplayName}"/></span>
                        </c:otherwise>
                    </c:choose>
                </li>
            </ul>
            <div>
                <a id="logoutButton" title="${carlos:forHtmlAttribute(logoutTitle)}" href="${carlos:forHtmlAttribute(mainMenu.logoutUrl)}">
                    <span class="fa-solid fa-power-off"></span>
                </a>
            </div>
        </td>
    </tr>
</table>
