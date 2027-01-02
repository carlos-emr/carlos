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
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
    The eForm email window whose draft is gone: its one-time key is missing, unknown or used up, or newer
    drafts have pushed it out (#4101). Names no patient, eForm or key.

    @since 2026-10-08
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="email.compose.draftExpired.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/email/emailComposeDraftExpired.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
</head>
<body>
<div class="card draft-expired-card">
    <div class="card-header bg-warning-subtle">
        <h5 class="mb-0"><fmt:message key="email.compose.draftExpired.title"/></h5>
    </div>
    <div class="card-body">
        <p id="draftExpiredMessage" role="alert"><fmt:message key="email.compose.draftExpired.message"/></p>
        <button type="button" class="btn btn-secondary" data-on-click="close-window">
            <fmt:message key="global.btnClose"/>
        </button>
    </div>
</div>
</body>
</html>
