/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/admin/admin.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.net.MalformedURLException;
import java.util.Objects;
import java.util.regex.Pattern;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.demographic.cdsexport.web.CdsExportWebService;
import io.github.carlos_emr.carlos.eform.EFormLibraryAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link AdminMenuViewModel} for {@code admin/admin.jsp} using the existing
 * privilege and configuration checks from the legacy JSP without changing access policy.
 *
 * @since 2026-12-31
 */
public final class AdminMenuViewModelAssembler {

    private static final Pattern SAFE_CUSTOM_THEME = Pattern.compile("[A-Za-z0-9_-]+");

    private AdminMenuViewModelAssembler() {
    }

    /**
     * Builds the menu model for the signed-in administrator.
     *
     * @param rights         SecurityInfoManager privilege evaluator
     * @param user           LoggedInInfo current signed-in user
     * @param session        HttpSession current session, or {@code null}
     * @param servletContext ServletContext used to verify optional custom admin scripts
     * @return AdminMenuViewModel immutable view model for {@code admin/admin.jsp}
     */
    public static AdminMenuViewModel assemble(
            SecurityInfoManager rights,
            LoggedInInfo user,
            HttpSession session,
            ServletContext servletContext) {
        CarlosProperties props = CarlosProperties.getInstance();
        String role = session == null ? null : Objects.toString(session.getAttribute("userrole"), "");
        String sessionUser = session == null ? null : Objects.toString(session.getAttribute("user"), "");
        String currentProviderNo = user != null && user.getLoggedInProviderNo() != null
                ? user.getLoggedInProviderNo()
                : Objects.toString(sessionUser, "");
        boolean showLogout = session != null && ("admin," + currentProviderNo).equals(role + "," + sessionUser);

        String billRegion = props.getProperty("billregion", "");
        boolean bcBilling = "BC".equals(billRegion);
        boolean onBilling = "ON".equals(billRegion);

        boolean canReadAdmin = hasPrivilege(rights, user, "_admin", SecurityInfoManager.READ);
        boolean canWriteAdmin = hasPrivilege(rights, user, "_admin", SecurityInfoManager.WRITE);

        return new AdminMenuViewModel(
                Objects.toString(props.getStartTime(), ""),
                currentProviderNo,
                resolveCustomAdminScript(props, servletContext),
                showLogout,
                hasAny(rights, user, SecurityInfoManager.READ,
                        "_admin", "_admin.userAdmin", "_admin.torontoRfq", "_admin.provider"),
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.unlockAccount"),
                hasAny(rights, user, SecurityInfoManager.READ, "_admin.invoices", "_admin", "_admin.billing"),
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.billing"),
                bcBilling,
                onBilling,
                hasPrivilege(rights, user, "_admin.billing", SecurityInfoManager.WRITE),
                hasPrivilege(rights, user, "_billing", SecurityInfoManager.READ),
                hasPrivilege(rights, user, "_billing", SecurityInfoManager.WRITE),
                "yes".equals(props.getProperty("BC_BILLING_CODE_MANAGEMENT")),
                props.isPropertyActive("moh_file_management_enabled"),
                props.getBooleanProperty("rma_enabled", "true"),
                canReadAdmin,
                "yes".equals(props.getProperty("OLD_LAB_UPLOAD")),
                "yes".equals(props.getProperty("PATHNET_LABS")),
                hasPrivilege(rights, user, "_lab", SecurityInfoManager.WRITE),
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.eform"),
                hasAny(rights, user, SecurityInfoManager.WRITE, "_admin", "_admin.eform"),
                EFormLibraryAccess.canWrite(rights, user),
                hasPrivilege(rights, user, "_admin.fieldnote", SecurityInfoManager.READ),
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.reporting"),
                "yes".equals(props.getProperty("SERVERLOGGING")),
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.encounter", "_admin.issueEditor"),
                hasPrivilege(rights, user, "_newCasemgmt.templates", SecurityInfoManager.WRITE),
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.issueEditor"),
                hasAny(rights, user, SecurityInfoManager.READ,
                        "_admin", "_admin.schedule", "_admin.schedule.curprovider_only"),
                user != null && !hasPrivilege(rights, user, "_admin.schedule.curprovider_only",
                        SecurityInfoManager.READ),
                props.isAppointmentStatusEditingEnabled(),
                hasAny(rights, user, SecurityInfoManager.WRITE, "_admin.schedule", "_admin"),
                hasPrivilege(rights, user, "_admin.schedule.groupCreate", SecurityInfoManager.WRITE),
                canWriteAdmin,
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.document", "_admin.flowsheet"),
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.flowsheet"),
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.document"),
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.systemMessage", "_admin.programs"),
                canReadAdmin,
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.userAdmin"),
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.systemMessage"),
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.programs"),
                IsPropertiesOn.isMultisitesEnable(),
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.messenger"),
                "yes".equals(props.getProperty("LOGINTEST")),
                canReadAdmin,
                // DEF-030 / DEF-300 (owner-deferred): preserve existing _admin,_admin.securityLogReport check.
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.securityLogReport"),
                canReadAdmin,
                canReadAdmin,
                props.isFaxEnabled(),
                hasAny(rights, user, SecurityInfoManager.READ, "_admin", "_admin.backup"),
                CdsExportWebService.mayOpen(user, rights));
    }

    private static boolean hasPrivilege(SecurityInfoManager rights, LoggedInInfo user, String object, String level) {
        return user != null && rights.hasPrivilege(user, object, level, null);
    }

    private static boolean hasAny(SecurityInfoManager rights, LoggedInInfo user, String level, String... objects) {
        if (user == null) {
            return false;
        }
        for (String object : objects) {
            if (rights.hasPrivilege(user, object, level, null)) {
                return true;
            }
        }
        return false;
    }

    private static String resolveCustomAdminScript(CarlosProperties props, ServletContext servletContext) {
        String customJs = props.getProperty("cme_js");
        if (customJs == null || customJs.isEmpty()) {
            customJs = "default";
        }
        if (!SAFE_CUSTOM_THEME.matcher(customJs).matches() || servletContext == null) {
            return "";
        }
        String scriptPath = "/js/custom/" + customJs + "/admin.js";
        try {
            return servletContext.getResource(scriptPath) != null ? scriptPath : "";
        } catch (MalformedURLException ignored) {
            return "";
        }
    }
}
