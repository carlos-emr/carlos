<%--
    SPDX-License-Identifier: GPL-3.0-or-later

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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%--
    Content-Security-Policy (issue #7452): this menu carries no inline script, no inline event
    handler and no javascript: address, so it also runs under "script-src 'self';
    script-src-attr 'none'" (the Schedule Workspace). Markup is prepared by
    SchedulePagesController#showMenuFragment (/provider/MainMenuFragment) and rendered by
    provider/mainMenuBody.jsp; share/javascript/mainMenu.js (pinned by
    scripts/chart-script-integrity.js) binds all data-menu-* entries with addEventListener.
--%>
<jsp:include page="/provider/MainMenuFragment"/>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/mainMenu.js?v=${carlos:forUriComponent(carlos:assetVersion())}" integrity="sha384-V3kdPdxzYMSpa99QDTkOjVX7VGnkOT1dwEDxFDxo4rn5LzSCrbdEfWm9rXd3EOWO"
        nonce="${carlos:forHtmlAttribute(requestScope.cspNonce)}"
        data-schedule-nav="${param.scheduleNav eq '1' ? 'true' : 'false'}"
        data-schedule-root="${requestScope.mainMenuScheduleRoot eq true}"></script>
