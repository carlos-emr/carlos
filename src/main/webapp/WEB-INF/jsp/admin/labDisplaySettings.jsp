<%--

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
    Clinic-wide settings for PDF reports that are part of an HL7 lab result (value type ED, #3977): whether the lab pages
    show them, and up to which size. The link to download the PDF does not depend on them.

    @since 2026-09-30
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setLocale value="${pageContext.response.locale}"/>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE HTML>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title><fmt:message key="admin.labDisplaySettings.title"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    </head>

    <body class="BodyStyle">

    <h4><fmt:message key="admin.labDisplaySettings.heading"/></h4>

    <form name="labDisplaySettingsForm" method="post" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/LabDisplaySettingsSave">

        <div class="card" style="max-width: 640px;">
            <div class="card-body">
                <div class="form-check form-switch mb-2">
                    <input class="form-check-input" type="checkbox" id="lab_pdf_inline_preview" name="lab_pdf_inline_preview"
                           value="true" <c:if test="${inlinePreview}">checked</c:if>/>
                    <label class="form-check-label" for="lab_pdf_inline_preview">
                        <fmt:message key="admin.labDisplaySettings.inlinePreview"/>
                    </label>
                </div>
                <div class="form-text text-muted mb-3">
                    <fmt:message key="admin.labDisplaySettings.inlinePreviewHelp"/>
                </div>

                <label class="form-label" for="lab_pdf_max_size_mb">
                    <fmt:message key="admin.labDisplaySettings.maxSize"/>
                </label>
                <input class="form-control" style="max-width: 10em;" type="number" min="1" max="${carlos:forHtmlAttribute(largestLimit)}" step="1"
                       id="lab_pdf_max_size_mb" name="lab_pdf_max_size_mb"
                       value="${carlos:forHtmlAttribute(maxMegabytes)}" required/>
                <div class="form-text text-muted">
                    <fmt:message key="admin.labDisplaySettings.maxSizeHelp" var="maxSizeHelpText">
                        <fmt:param value="${carlos:forHtmlAttribute(largestLimit)}"/>
                    </fmt:message>
                    <carlos:encode value="${maxSizeHelpText}"/>
                </div>
            </div>
        </div>

        <p></p>
        <input type="submit" value="<fmt:message key='global.save'/>"/>
        <c:if test="${saved}">
            <span id="labDisplaySettingsSaved" style="color:green;"><fmt:message key="admin.labDisplaySettings.saved"/></span>
        </c:if>
        <c:if test="${saveFailed}">
            <span id="labDisplaySettingsSaveFailed" style="color:#b00020;">
                <fmt:message key="admin.labDisplaySettings.saveFailed"/>
            </span>
        </c:if>
        <c:if test="${invalidSize}">
            <span id="labDisplaySettingsInvalid" style="color:#b00020;">
                <fmt:message key="admin.labDisplaySettings.invalidSize" var="invalidSizeText">
                    <fmt:param value="${carlos:forHtmlAttribute(largestLimit)}"/>
                </fmt:message>
                <carlos:encode value="${invalidSizeText}"/>
            </span>
        </c:if>
    </form>
    </body>
</html>
