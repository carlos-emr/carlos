<%--
    SPDX-License-Identifier: GPL-3.0-or-later

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

    Originally written for the Department of Family Medicine, McMaster University.
    Now maintained by the CARLOS EMR Project.
    https://github.com/carlos-emr/carlos

--%>
<%--
    Provider Preference Update Processor

    Processes and persists provider preference form submissions from providerpreference.jsp.
    Validates inputs, handles security checks, and provides user feedback on success/failure.

    Features:
    - Validates tickler provider number before persistence
    - Enforces _pref write privilege via SecurityInfoManager
    - Dual persistence: ProviderPreference entity + UserProperty map
    - Session attribute refresh after successful save
    - Correlation ID tracking for error reporting
    - User-friendly error messages with retry guidance

    Parameters:
    - ticklerforproviderno: optional provider number for tickler warning preference
    - case_program_id: program ID for CME
    - site: selected site identifier
    - Additional parameters consumed by ProviderPreferencesUIBean and ProviderPropertyAction

    Security:
    - Requires authenticated session (LoggedInInfo)
    - Requires _pref write privilege

    @since 2002 (original), enhanced 2026-02-15 with validation and correlation ID tracking
--%>

<%@page import="io.github.carlos_emr.carlos.utility.SessionConstants" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<%@ page import="java.sql.*, java.util.*" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.ProviderPreference" %>
<%@page import="io.github.carlos_emr.carlos.web.admin.ProviderPreferencesUIBean" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.UserProperty" %>
<%@ page import="io.github.carlos_emr.carlos.provider.web.ProviderPropertyAction" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityInfoManager" %>
<%@ page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@ page import="io.github.carlos_emr.carlos.app.tracing.RequestNumber" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <script LANGUAGE="JavaScript">
            <!--
            function start() {
                this.focus();
            }

            //-->
        </script>
    </head>

    <body>
    <center>
        <table border="0" cellspacing="0" cellpadding="0" width="90%">
            <tr bgcolor="#486ebd">
                <th align="CENTER"><font face="Helvetica" color="#FFFFFF"><fmt:message key="provider.providerupdatepreference.description"/></font></th>
            </tr>
        </table>
        <%
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            if (loggedInInfo == null) {
                response.sendRedirect(request.getContextPath() + "/logoutPage");
                return;
            }

            // Security check - require write access to _pref security object
            SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)) {
                throw new SecurityException("missing required sec object (_pref w)");
            }

            io.github.carlos_emr.carlos.provider.web.ProviderPhoneProperties phoneProperties = ProviderPropertyAction.fullFormPhones(request, loggedInInfo.getLoggedInProviderNo());
            io.github.carlos_emr.carlos.phone.PhoneFormResult phoneResult = phoneProperties.check();
            if (phoneResult.refused()) {
                phoneProperties.refuse(request, response, phoneResult);
                pageContext.forward("/WEB-INF/jsp/common/phoneFormError.jsp");
                return;
            }

            Runnable applyProgramPreference = null;
            if (request.getParameterValues("case_program_id") != null) {
                if (!"POST".equals(request.getMethod())) {
                    response.setHeader("Allow", "POST");
                    response.sendError(405);
                    return;
                }
                try {
                    applyProgramPreference = new io.github.carlos_emr.carlos.encounter.data.EctProgram(session).preparePreference(
                            loggedInInfo.getLoggedInProviderNo(), request.getParameterValues("case_program_id"));
                } catch (SecurityException denied) {
                    response.sendError(403);
                    return;
                }
            }

            boolean saveSuccess = false;
            String errorDetails = null;
            ProviderPreference providerPreference = null;
            String savedScheduleNavigationMode = null;

            String curUser_providerno = loggedInInfo.getLoggedInProviderNo();

            try {
                // In here, so a site policy that cannot be read is said on this page, and nothing is saved.
                String selected_site = (String) request.getParameter("site");
                if (selected_site != null) {
                    // Only a clinic this login's clinic selector offers may be remembered: every active site, or under
                    // site or team access privacy the login's own. Anything else, "none" included, is All Clinics.
                    String offeredSite = null;
                    if (io.github.carlos_emr.carlos.commn.IsPropertiesOn.isMultisitesEnable()) {
                        offeredSite = io.github.carlos_emr.carlos.commn.SiteChoice.offeredOrNull(selected_site,
                                io.github.carlos_emr.carlos.commn.SiteChoice.offeredSites(
                                        SpringUtils.getBean(io.github.carlos_emr.carlos.commn.dao.SiteDao.class),
                                        loggedInInfo.getLoggedInProviderNo(),
                                        io.github.carlos_emr.carlos.commn.SiteChoice.hasAccessPrivacy(securityInfoManager, loggedInInfo)));
                    }
                    session.setAttribute("site_selected", offeredSite);
                }

                // Validate tickler provider number if provided (but don't save yet)
                String ticklerforproviderno = request.getParameter("ticklerforproviderno");
                if (ticklerforproviderno != null && !ticklerforproviderno.trim().isEmpty()
                        && !"null".equalsIgnoreCase(ticklerforproviderno.trim())) {
                    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
                    if (!providerDao.providerExists(ticklerforproviderno.trim())) {
                        String correlationId = RequestNumber.current();
                        io.github.carlos_emr.carlos.utility.MiscUtils.getLogger().error(
                            "Invalid provider number for tickler warning. Correlation ID: {}. Provider: {}",
                            correlationId,
                            SafeEncode.forJava(ticklerforproviderno)
                        );
                        errorDetails = "Invalid provider number. Please contact support with ID: " + correlationId;
                    }
                }

                // Only proceed with saves if there were no validation errors
                if (errorDetails == null) {
                    // Save all preferences atomically - if any fail, all fail
                    io.github.carlos_emr.carlos.utility.ConsultationWarningPeriod.validate(
                            request.getParameter("consultation_time_period_warning"));
                    providerPreference = ProviderPreferencesUIBean.updateOrCreateProviderPreferences(request);
                    ProviderPropertyAction.updateOrCreateProviderProperties(request);

                    String submittedScheduleNavigationMode = request.getParameter(UserProperty.SCHEDULE_NAVIGATION_MODE);
                    if (submittedScheduleNavigationMode != null) {
                        savedScheduleNavigationMode = UserProperty.resolveScheduleNavigationMode(
                                submittedScheduleNavigationMode, false);
                    }

                    // Save tickler provider number after other preferences succeed
                    if (ticklerforproviderno != null && !ticklerforproviderno.trim().isEmpty()
                            && !"null".equalsIgnoreCase(ticklerforproviderno.trim())) {
                        UserPropertyDAO propDao = SpringUtils.getBean(UserPropertyDAO.class);
                        UserProperty prop = propDao.getProp(curUser_providerno, UserProperty.PROVIDER_FOR_TICKLER_WARNING);
                        if (prop == null) {
                            prop = new UserProperty();
                            prop.setProviderNo(curUser_providerno);
                            prop.setName(UserProperty.PROVIDER_FOR_TICKLER_WARNING);
                        }
                        prop.setValue(ticklerforproviderno.trim());
                        propDao.saveProp(prop);
                    }

                    // IMPORTANT: Only update session after all saves succeed to avoid inconsistent state
                    session.setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, providerPreference);
                    session.setAttribute("default_servicetype", providerPreference.getDefaultServiceType());
                    session.setAttribute("newticklerwarningwindow", providerPreference.getNewTicklerWarningWindow());
                    session.setAttribute("default_pmm", providerPreference.getDefaultCaisiPmm());
                    session.setAttribute("caisiBillingPreferenceNotDelete", providerPreference.getDefaultDoNotDeleteBilling());
                    session.setAttribute("defaultDxCode", providerPreference.getDefaultDxCode());

                    if (applyProgramPreference != null) applyProgramPreference.run();
                    saveSuccess = true;
                }
            } catch (IllegalArgumentException e) {
                io.github.carlos_emr.carlos.utility.MiscUtils.getLogger().warn("Validation errors for provider {}: {}", curUser_providerno, e.getMessage());
                errorDetails = e.getMessage();
            } catch (jakarta.persistence.PersistenceException e) {
                String correlationId = RequestNumber.current();
                io.github.carlos_emr.carlos.utility.MiscUtils.getLogger().error("Database error saving provider preferences for provider {} [Correlation ID: {}]", curUser_providerno, correlationId, e);
                errorDetails = "A database error occurred while saving preferences. Please contact support with reference ID: " + correlationId;
            } catch (Exception e) {
                String correlationId = RequestNumber.current();
                io.github.carlos_emr.carlos.utility.MiscUtils.getLogger().error("Unexpected error saving provider preferences for provider {} [Correlation ID: {}]", curUser_providerno, correlationId, e);
                errorDetails = "An unexpected error occurred while saving preferences. Please contact support with reference ID: " + correlationId;
            }
        %>
        <% if (saveSuccess) { %>
        <script LANGUAGE="JavaScript">
            <% if (savedScheduleNavigationMode != null) { %>
            var scheduleNavigationPreferencePayload = {
                mode: '<%= SafeEncode.forJavaScript(savedScheduleNavigationMode) %>',
                source: 'provider-preference',
                timestamp: Date.now()
            };
            try {
                if (self.opener && typeof self.opener.applyScheduleNavigationPreference === 'function') {
                    self.opener.applyScheduleNavigationPreference(scheduleNavigationPreferencePayload.mode);
                }
            } catch (e) {}
            try {
                var scheduleNavigationPreferenceChannel = new BroadcastChannel('carlos_schedule_navigation_mode');
                scheduleNavigationPreferenceChannel.postMessage(scheduleNavigationPreferencePayload);
                scheduleNavigationPreferenceChannel.close();
            } catch (e) {}
            try {
                localStorage.setItem('carlos_schedule_navigation_mode', JSON.stringify(scheduleNavigationPreferencePayload));
            } catch (e) {}
            <% } %>
            // Closing during parsing would cancel the shared scripts appended to this response.
            document.addEventListener('DOMContentLoaded', function () {
                if (self.opener && typeof self.opener.refresh1 === 'function') {
                    self.opener.refresh1();
                }
                self.close();
            }, { once: true });
        </script>
        <% } else { %>
        <div style="color: red; font-weight: bold; padding: 20px; text-align: center;">
            <p><fmt:message key="provider.providerupdatepreference.error"/></p>
            <% if (errorDetails != null && !errorDetails.isEmpty()) { %>
            <p style="font-size: 0.9em; color: #666;"><fmt:message key="provider.providerupdatepreference.error.details"/>: <carlos:encode value='<%= errorDetails %>' context="html"/></p>
            <% } %>
            <p><fmt:message key="provider.providerupdatepreference.error.retry"/></p>
        </div>
        <% } %>
        <p></p>
        <hr width="90%"/>
        <form><input type="button"
                     value=
                         <fmt:message key="global.btnClose"/> onClick="self.close()">
        </form>
    </center>
    </body>
</html>
