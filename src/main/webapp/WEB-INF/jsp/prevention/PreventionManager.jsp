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
    Prevention notification settings: the global notification switch and the disabled prevention types
    used by the appointment day sheet. PreventionSettingsController supplies the prepared page model
    and stores the two forms.
    @since 2026-07-07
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
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="oscarprevention.index.oscarpreventiontitre"/> - <fmt:message key="admin.admin.preventionNotification.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/prevention/preventionManager.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/prevention/preventionManager.js" defer="defer"/>
</head>
<body>
<div data-start="prevention.manager">
    <table class="prevention-manager-wrapper" role="presentation">
        <tr>
            <td>
                <h3>Appointment <fmt:message key="admin.admin.preventionNotification.title"/>:</h3>
                These settings will set the "stop sign" notifications you see displayed on the appointment screen.

                <form name="masterForm" action="${pageContext.request.contextPath}/prevention/SavePreventionNotificationSwitch" method="post">
                    <input type="hidden" name="revision" value="${carlos:forHtmlAttribute(page.revision)}"/>
                    <table class="prevention-manager-frame" role="presentation">
                        <tr>
                            <td>
                                <table class="prevention-manager-grid" role="presentation">
                                    <tr class="${page.masterDisabled ? 'prevention-row-disabled' : 'prevention-row-enabled'}">
                                        <td class="prevention-manager-icon-col">
                                            <img src="${pageContext.request.contextPath}/prevention/images/${page.masterDisabled ? 'stop_sign_grey.png' : 'stop_sign.png'}" alt=""/>
                                        </td>
                                        <td class="prevention-manager-name-col">
                                            <div title="This is a global setting that will affect all users.">Display on Appointment Screen</div>
                                        </td>
                                        <td class="prevention-manager-choice-col">
                                            <table class="prevention-manager-radios" role="presentation">
                                                <tr>
                                                    <td>
                                                        <label><input type="radio" name="master_radio" value="false" ${page.masterDisabled ? '' : 'checked="checked"'}/> Enabled</label>
                                                    </td>
                                                    <td>
                                                        <label><input type="radio" name="master_radio" value="master" ${page.masterDisabled ? 'checked="checked"' : ''}
                                                                      data-on-click="prevention.confirmDisableAll"
                                                                      data-message="${carlos:forHtmlAttribute(page.confirmDisableAll)}"/> Disabled</label>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                    <p class="prevention-manager-actions"><input type="submit" value="Save"/></p>
                </form>
            </td>
        </tr>
        <tr>
            <td>
                <hr class="prevention-manager-rule"/>

                <h3>Customize <fmt:message key="admin.admin.preventionNotification.title"/>:</h3>
                To customize the notifications below, "Display on Appointment Screen" must be enabled.

                <form name="prevForm" action="${pageContext.request.contextPath}/prevention/SavePreventionNotificationSelection" method="post">
                    <input type="hidden" name="revision" value="${carlos:forHtmlAttribute(page.revision)}"/>
                    <table class="prevention-manager-frame" role="presentation">
                        <tr>
                            <td>
                                <table class="prevention-manager-grid" role="presentation">
                                    <c:forEach items="${page.rows}" var="row" varStatus="line">
                                        <tr class="${row.disabled ? 'prevention-row-disabled' : 'prevention-row-enabled'}">
                                            <td class="prevention-manager-icon-col">
                                                <img src="${pageContext.request.contextPath}/prevention/images/${row.disabled ? 'stop_sign_grey.png' : 'stop_sign.png'}" alt=""/>
                                            </td>
                                            <td class="prevention-manager-name-col">
                                                <div title="${carlos:forHtmlAttribute(row.desc)}"><carlos:encode value="${row.name}"/></div>
                                            </td>
                                            <td class="prevention-manager-choice-col">
                                                <table class="prevention-manager-radios" role="presentation">
                                                    <tr>
                                                        <td>
                                                            <label><input type="radio" name="onOff${line.index}" value="0" ${page.masterDisabled ? 'disabled="disabled"' : ''} ${row.disabled ? '' : 'checked="checked"'}/> Enabled</label>
                                                        </td>
                                                        <td>
                                                            <label><input type="radio" name="onOff${line.index}" value="${carlos:forHtmlAttribute(row.name)}" ${page.masterDisabled ? 'disabled="disabled"' : ''} ${row.disabled ? 'checked="checked"' : ''}/> Disabled</label>
                                                        </td>
                                                    </tr>
                                                </table>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                </table>
                            </td>
                        </tr>
                    </table>
                    <p class="prevention-manager-actions"><input type="submit" value="Save Custom" ${page.masterDisabled ? 'disabled="disabled"' : ''}/></p>
                </form>
            </td>
        </tr>
    </table>
</div>
</body>
</html>
