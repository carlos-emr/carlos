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
    Purpose: Entry point for schedule template management. Allows providers and scheduling
             staff to select a provider and navigate to schedule template creation,
             application, or holiday configuration.

    Features:
    - Provider selection dropdown (filtered by _admin.schedule.curprovider_only privilege)
    - Links to holiday settings, template code settings (admin-only)
    - Link to schedule template editor for a selected provider
    - Global setting links follow _admin.schedule write access (issue #4528)

    @since 2001-02-01
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <title><fmt:message key="schedule.scheduletemplatesetting.title"/></title>
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/schedule/scheduletemplatesetting.js" defer="defer"/>
    </head>
    <body data-start="schedule.templateSetting">
    <div class="container-fluid py-3">

        <h4><fmt:message key="schedule.scheduletemplatesetting.msgMainLabel"/></h4>

        <div class="alert alert-info">
            <fmt:message key="schedule.scheduletemplatesetting.msgStepOne"/>
            <br>
            <fmt:message key="schedule.scheduletemplatesetting.msgStepTwo"/>
        </div>

        <form name="schedule"
              data-template-applying-url="${pageContext.request.contextPath}/schedule/TemplateApplying"
              data-edit-template-url="${pageContext.request.contextPath}/schedule/EditTemplate">
        <div class="card card-body bg-body-tertiary">

            <div class="mb-3">
                <label class="form-label"><fmt:message key="schedule.scheduletemplatesetting.formSelectProvider"/>:</label>
                <select name="provider_no" class="form-select" data-on-change="schedule.selectProvider">
                    <option value=""><fmt:message key="schedule.scheduletemplatesetting.msgNoProvider"/></option>
                    <c:forEach var="provider" items="${page.providers}">
                    <option value="${carlos:forHtmlAttribute(provider.providerNo)}"><carlos:encode value="${provider.formattedName}"/></option>
                    </c:forEach>
                </select>
            </div>

            <p><fmt:message key="schedule.scheduletemplatesetting.formOrDo"/>:</p>

            <div class="d-flex flex-column gap-2">
                <c:if test="${page.showGlobalSettings}">
                <div class="p-2 bg-success-subtle rounded">
                    <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.holidaySettingUrl)}"
                       data-on-click="schedule.openPopup"
                       data-popup-height="440"
                       data-popup-width="530"
                       title="<fmt:message key="schedule.scheduletemplatesetting.msgHolidaySettingTip"/>">
                        <fmt:message key="schedule.scheduletemplatesetting.btnHolidaySetting"/>
                    </a>
                </div>
                <div class="p-2 bg-success-subtle rounded">
                    <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.templateCodeSettingUrl)}"
                       data-on-click="schedule.openPopup"
                       data-popup-height="600"
                       data-popup-width="700">
                        <fmt:message key="schedule.scheduletemplatesetting.btnTemplateCodeSetting"/>
                    </a>
                </div>
                </c:if>
                <div class="p-2 bg-success-subtle rounded d-flex align-items-center gap-2 flex-wrap">
                    <button type="button" class="link-button" data-on-click="schedule.editTemplate">
                        <fmt:message key="schedule.scheduletemplatesetting.btnTemplateSetting"/>
                    </button>
                    <span><fmt:message key="schedule.scheduletemplatesetting.msgForProvider"/>:</span>
                    <select name="providerid" class="form-select form-select-sm" style="width: auto;">
                        <option value="Public"><fmt:message key="schedule.scheduletemplatesetting.msgPublic"/></option>
                        <c:forEach var="provider" items="${page.providers}">
                        <option value="${carlos:forHtmlAttribute(provider.providerNo)}"><carlos:encode value="${provider.formattedName}"/></option>
                        </c:forEach>
                    </select>
                </div>
            </div>

        </div>
        </form>

    </div>
    </body>
</html>
