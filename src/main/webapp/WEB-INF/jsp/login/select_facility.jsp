<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Facility chooser shown after sign-in to a provider linked to more than one facility. Each
    facility is its own CSRF-protected POST form. Uses the sign-in flow's shared frame
    (login-shell-head.jspf, login-brand-panel.jspf); every asset it loads is on LoginFilter's
    pending-facility-selection allow-list.
--%>
<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.FacilityDao" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Facility" %>
<%@page import="java.util.List" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@ page import="io.github.carlos_emr.carlos.login.Login2Action" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<fmt:setBundle basename="oscarResources"/>
<%
    FacilityDao facilityDao = (FacilityDao) SpringUtils.getBean(FacilityDao.class);
    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);

    Provider provider = (Provider) session.getAttribute("provider");
    List<Integer> facilityIds = providerDao.getFacilityIds(provider.getProviderNo());

    // Empty nextPage means the action should use its provider default; non-empty values are allowlisted.
    java.util.Set<String> allowedNextPages = java.util.Set.of("provider", "caisiPMM", "programLocation", "failure");
    String rawNextPage = request.getParameter("nextPage");
    String safeNextPage = (rawNextPage != null && allowedNextPages.contains(rawNextPage)) ? rawNextPage : "";
    if (rawNextPage != null && safeNextPage.isEmpty()) {
        org.apache.logging.log4j.LogManager.getLogger("select_facility")
            .warn("Rejected nextPage parameter: {}", io.github.carlos_emr.carlos.utility.LogSafe.sanitize(rawNextPage)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
    }
%>
<!DOCTYPE html>
<%-- lang: the language the page's text is shown in (LocaleUtils.resolveBundleLocale, the locale
     fmt:message resolves against), so screen readers pronounce it correctly. --%>
<html lang="<%= SafeEncode.forHtmlAttribute(LocaleUtils.resolveBundleLocale(request).toLanguageTag()) %>">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <%@ include file="/WEB-INF/jspf/login-shell-head.jspf" %>
    <title><fmt:message key="loginApplication.selectFacility.title"/></title>
    <style>
        .facility-list {
            margin: 0;
            padding: 0;
            list-style: none;
        }

        .facility-list li + li {
            margin-top: 10px;
        }
    </style>
</head>
<body class="login-page">
<div class="login-shell">

    <%@ include file="/WEB-INF/jspf/login-brand-panel.jspf" %>

    <main class="form-panel">
        <div class="login-content">
            <div class="login-card">
                <h1 class="login-card-title"><fmt:message key="loginApplication.selectFacility.title"/></h1>
                <p class="login-card-text"><fmt:message key="loginApplication.selectFacility.prompt"/></p>
                <ul class="facility-list">
                    <%
                        for (Integer facilityId : facilityIds) {
                            Facility facility = facilityDao.find(facilityId);
                    %>
                    <li>
                        <form method="post" action="${pageContext.request.contextPath}/select_facility">
                            <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                            <input type="hidden" name="nextPage" value="<carlos:encode value='<%= safeNextPage %>' context="htmlAttribute"/>"/>
                            <input type="hidden" name="<%=Login2Action.SELECTED_FACILITY_ID%>" value="<%=facility.getId()%>"/>
                            <button type="submit" class="login-button"><carlos:encode value='<%= facility.getName() %>' context="html"/></button>
                        </form>
                    </li>
                    <%
                        }
                    %>
                </ul>
            </div>
        </div>
    </main>
</div>
</body>
</html>
