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

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>

<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <meta charset="UTF-8">
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/provider/providerColourErr.js" defer="defer"/>
        <title><fmt:message key="provider.setColour.title"/></title>
    </head>

    <body>
    <div class="container">

        <div id="jsAlertBanner"
             class="alert alert-danger alert-dismissible"
             style="display:none"
             role="alert">
            <span id="jsAlertText"></span>
            <button type="button"
                    class="btn-close"
                    data-on-click="provider.dismissColourAlert"
                    aria-label="<fmt:message key="global.btnClose"/>"></button>
        </div>

        <div class="page-header-bar d-flex align-items-center justify-content-between
                    py-2 mb-3 border-bottom" id="header">
            <div class="d-flex align-items-center gap-2">
                <span class="fw-semibold"><fmt:message key="provider.setColour.msgPrefs"/></span>
            </div>
            <div class="text-muted small"><fmt:message key="provider.setColour.msgProviderColour"/></div>
        </div>

        <div class="bg-light border rounded p-2">
            <div class="text-danger"><fmt:message key="provider.setColour.msgError"/></div>
        </div>

    </div>
    </body>
</html>
