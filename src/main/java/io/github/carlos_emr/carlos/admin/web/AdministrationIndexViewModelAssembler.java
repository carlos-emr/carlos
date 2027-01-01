/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.Locale;
import java.util.ResourceBundle;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.demographic.cdsexport.web.CdsExportWebService;
import io.github.carlos_emr.carlos.eform.EFormLibraryAccess;
import io.github.carlos_emr.carlos.integration.hrm.web.HrmPageNoticeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneStorageState;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link AdministrationIndexViewModel} for {@code administration/index.jsp} and
 * {@code administration/leftNav.jspf}.
 *
 * <p>Preserves every existing role, privilege, and property gate verbatim—including owner-deferred
 * gates for {@code _admin.securityLogReport} (DEF-030), {@code _admin.schedule.curprovider_only},
 * and PathNet ({@code PATHNET_LABS} + {@code _lab:w}).</p>
 *
 * @since 2027-01-01
 */
@Service
public class AdministrationIndexViewModelAssembler {

    private final SecurityInfoManager rights;

    /**
     * Creates the assembler with the security manager.
     *
     * @param rights SecurityInfoManager privilege evaluator
     */
    public AdministrationIndexViewModelAssembler(SecurityInfoManager rights) {
        this.rights = rights;
    }

    /**
     * Builds the administration shell and navigation view model for the signed-in user.
     *
     * @param request HttpServletRequest current request
     * @param user    LoggedInInfo signed-in user
     * @return AdministrationIndexViewModel populated page model
     */
    public AdministrationIndexViewModel assemble(HttpServletRequest request, LoggedInInfo user) {
        CarlosProperties props = CarlosProperties.getInstance();
        String billRegion = props.getProperty("billregion", "");
        boolean billRegionBc = "BC".equalsIgnoreCase(billRegion);
        boolean billRegionOn = "ON".equalsIgnoreCase(billRegion);

        boolean canReadAdmin = has(user, "_admin", SecurityInfoManager.READ);
        boolean canWriteAdmin = has(user, "_admin", SecurityInfoManager.WRITE);

        boolean canUnlockAccount = hasAny(user, SecurityInfoManager.READ, "_admin", "_admin.unlockAccount");
        boolean canSeeUserManagement = hasAny(user, SecurityInfoManager.READ,
                "_admin", "_admin.userAdmin", "_admin.provider");
        boolean canWriteEformLibrary = EFormLibraryAccess.canWrite(rights, user);

        boolean canSeeScheduleManagement = hasAny(user, SecurityInfoManager.READ,
                "_admin", "_admin.schedule", "_admin.schedule.curprovider_only");
        // DEF-300/301 owner-deferred: preserve existing reverse _admin.schedule.curprovider_only gate verbatim.
        boolean notCurProviderOnly = !has(user, "_admin.schedule.curprovider_only", SecurityInfoManager.READ);
        boolean canEditAppointmentTypes = hasAny(user, SecurityInfoManager.WRITE, "_admin.schedule", "_admin");
        boolean canCreateGroup = has(user, "_admin.schedule.groupCreate", SecurityInfoManager.WRITE);
        boolean canSeeEncounter = hasAny(user, SecurityInfoManager.READ, "_admin", "_admin.encounter");
        boolean canAssignRoleRights = hasAny(user, SecurityInfoManager.WRITE, "_admin", "_admin.userAdmin");

        boolean canSeeBilling = hasAny(user, SecurityInfoManager.READ,
                "_admin.invoices", "_admin", "_admin.billing");
        boolean canReadAdminBilling = hasAny(user, SecurityInfoManager.READ, "_admin", "_admin.billing");
        boolean canWriteAdminBilling = has(user, "_admin.billing", SecurityInfoManager.WRITE);
        boolean canReadBilling = has(user, "_billing", SecurityInfoManager.READ);
        boolean canWriteBilling = has(user, "_billing", SecurityInfoManager.WRITE);

        boolean canWriteLab = has(user, "_lab", SecurityInfoManager.WRITE);
        boolean canSeeFormsEforms = hasAny(user, SecurityInfoManager.READ, "_admin", "_admin.eform");
        boolean canWriteAdminEform = hasAny(user, SecurityInfoManager.WRITE, "_admin", "_admin.eform");

        boolean canSeeReports = hasAny(user, SecurityInfoManager.READ, "_admin", "_admin.reporting");
        boolean canSeeDashboardManager = has(user, "_dashboardManager", SecurityInfoManager.READ);
        boolean canSeeFieldNoteReport = has(user, "_admin.fieldnote", SecurityInfoManager.READ);
        boolean canSeeEformReportTool = has(user, "_admin.eformreporttool", SecurityInfoManager.READ);

        boolean canOpenIssueEditor = hasAny(user, SecurityInfoManager.READ, "_admin", "_admin.issueEditor");
        boolean canSeeEchartAdmin = canReadAdmin || canSeeEncounter || canOpenIssueEditor;

        boolean canCreateFlowsheet = user != null
                && (canWriteAdmin || has(user, "_admin.flowsheet", SecurityInfoManager.WRITE));
        boolean canViewFlowsheets = hasAny(user, SecurityInfoManager.READ,
                "_admin", "_admin.misc", "_admin.flowsheet");
        boolean canOpenDocumentDescriptionTemplates = hasAny(user, SecurityInfoManager.READ,
                "_admin", "_admin.document");
        boolean canOpenClinicMessages = hasAny(user, SecurityInfoManager.READ, "_admin", "_admin.systemMessage");
        boolean canOpenClinicalPrograms = hasAny(user, SecurityInfoManager.READ, "_admin", "_admin.programs");
        boolean canSeeMeasurements = hasAny(user, SecurityInfoManager.READ, "_admin", "_admin.measurements");
        boolean canSeeMessenger = hasAny(user, SecurityInfoManager.READ, "_admin", "_admin.messenger");
        boolean canSeeUserAdmin = hasAny(user, SecurityInfoManager.READ, "_admin", "_admin.userAdmin");
        boolean canSeeSystemManagement = canCreateFlowsheet
                || canReadAdmin
                || has(user, "_admin.measurements", SecurityInfoManager.READ)
                || has(user, "_admin.document", SecurityInfoManager.READ)
                || has(user, "_admin.flowsheet", SecurityInfoManager.READ)
                || has(user, "_admin.misc", SecurityInfoManager.READ)
                || has(user, "_admin.userAdmin", SecurityInfoManager.READ)
                || has(user, "_admin.systemMessage", SecurityInfoManager.READ)
                || has(user, "_admin.programs", SecurityInfoManager.READ);

        boolean canSeeFax = has(user, "_admin.fax", SecurityInfoManager.READ);
        boolean canWriteFax = has(user, "_admin.fax", SecurityInfoManager.WRITE);
        boolean canSeeEmail = has(user, "_admin.email", SecurityInfoManager.READ);

        // DEF-030 owner-deferred: section remains gated by _admin read; link checks _admin or _admin.securityLogReport.
        boolean canSeeSystemReports = canReadAdmin;
        boolean canSeeSecurityLogReport = hasAny(user, SecurityInfoManager.READ,
                "_admin", "_admin.securityLogReport");

        boolean canSeeDataManagement = hasAny(user, SecurityInfoManager.READ, "_admin", "_admin.backup");
        boolean canOpenCdsExport = CdsExportWebService.mayOpen(user, rights);

        boolean canSeeOneIdConfig = has(user, "_admin.oneid.config", SecurityInfoManager.READ);
        boolean canSeeOneIdAudit = has(user, "_admin.oneid.audit", SecurityInfoManager.READ);
        boolean canSeeOneIdRecovery = has(user, "_admin.oneid.recovery", SecurityInfoManager.WRITE);
        boolean canSeeOneId = billRegionOn && hasAny(user, SecurityInfoManager.READ,
                "_admin.oneid.config", "_admin.oneid.audit", "_admin.oneid.recovery");

        boolean canSeeDhdrConfig = has(user, "_admin.dhdr.config", SecurityInfoManager.READ);
        boolean canSeeDhdrAudit = has(user, "_admin.dhdr.audit", SecurityInfoManager.READ);
        boolean canSeeDhdr = billRegionOn && (canSeeDhdrConfig || canSeeDhdrAudit);

        boolean canSeeOlis = billRegionOn && has(user, "_admin.olis", SecurityInfoManager.READ);
        boolean canSeeHrmAdmin = billRegionOn
                && hasAny(user, SecurityInfoManager.READ, "_admin.hrm", "_hrm.administrator");

        boolean canSeeSmartClients = has(user, "_admin.smart", SecurityInfoManager.READ);
        boolean canSeeEReferralSettings = billRegionOn && has(user, "_admin.ereferral", SecurityInfoManager.READ);
        boolean canSeeEReferralAuditLog = billRegionOn
                && (canSeeEReferralSettings || canSeeSmartClients);
        boolean canViewEReferralWorkqueue = billRegionOn
                && hasAny(user, SecurityInfoManager.READ, "_con", "_ereferral");
        boolean canSeeEReferralSection = canSeeSmartClients || canSeeEReferralSettings || canViewEReferralWorkqueue;

        HttpSession session = request.getSession(false);
        String firstName = session == null ? "" : StringUtils.defaultString((String) session.getAttribute("userfirstname"));
        String lastName = session == null ? "" : StringUtils.defaultString((String) session.getAttribute("userlastname"));
        String messengerProviderNo = user == null ? "" : StringUtils.defaultString(user.getLoggedInProviderNo());
        String messengerUserName = (firstName + " " + lastName).trim();

        Object alertCountAttr = request.getAttribute(HrmPageNoticeLoader.COUNT_ATTR);
        long hrmOpenAlertCount = alertCountAttr instanceof Number number ? number.longValue() : 0L;

        Locale locale = LocaleUtils.resolveBundleLocale(request);
        ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale);
        AdministrationIndexViewModel.ShellSettings shellSettings = new AdministrationIndexViewModel.ShellSettings(
                bundle.getString("admin.admin.panelRequestFailed"),
                bundle.getString("provider.appointmentProviderAdminDay.apptProvider"));

        return new AdministrationIndexViewModel(
                "1".equals(request.getParameter("scheduleNav")),
                request.getParameter("show") == null && request.getParameter("load") == null,
                canUnlockAccount,
                canSeeUserManagement,
                canWriteEformLibrary,
                canSeeScheduleManagement,
                notCurProviderOnly,
                props.isAppointmentStatusEditingEnabled(),
                canEditAppointmentTypes,
                canCreateGroup,
                canSeeEncounter,
                canAssignRoleRights,
                canSeeBilling,
                canReadAdminBilling,
                canWriteAdminBilling,
                canReadBilling,
                canWriteBilling,
                billRegionBc,
                billRegionOn,
                "yes".equalsIgnoreCase(props.getProperty("BC_BILLING_CODE_MANAGEMENT", "")),
                "true".equalsIgnoreCase(props.getProperty("moh_file_management_enabled", "false")),
                "true".equalsIgnoreCase(props.getProperty("mcedt.mailbox.enabled", "false")),
                "true".equalsIgnoreCase(props.getProperty("rma_enabled", "false")),
                canReadAdmin,
                "yes".equalsIgnoreCase(props.getProperty("OLD_LAB_UPLOAD", "false")),
                "yes".equalsIgnoreCase(props.getProperty("PATHNET_LABS", "false")),
                canWriteLab,
                canSeeFormsEforms,
                canWriteAdminEform,
                canSeeReports,
                canSeeDashboardManager,
                canSeeFieldNoteReport,
                canSeeEformReportTool,
                canSeeEchartAdmin,
                canReadAdmin,
                canWriteAdmin,
                canOpenIssueEditor,
                canSeeSystemManagement,
                PhoneStorageState.waitingCount(),
                canSeeUserAdmin,
                canOpenDocumentDescriptionTemplates,
                IsPropertiesOn.isMultisitesEnable(),
                canOpenClinicMessages,
                canOpenClinicalPrograms,
                canSeeMeasurements,
                canSeeMessenger,
                messengerProviderNo,
                messengerUserName,
                canCreateFlowsheet,
                canViewFlowsheets,
                "yes".equalsIgnoreCase(props.getProperty("LOGINTEST", "")),
                canSeeFax,
                canWriteFax,
                canSeeEmail,
                canSeeSystemReports,
                canSeeSecurityLogReport,
                canSeeDataManagement,
                canOpenCdsExport,
                canSeeOneId,
                canSeeOneIdConfig,
                canSeeOneIdAudit,
                canSeeOneIdRecovery,
                canSeeDhdr,
                canSeeDhdrConfig,
                canSeeDhdrAudit,
                canSeeOlis,
                canSeeHrmAdmin,
                hrmOpenAlertCount,
                canSeeEReferralSection,
                billRegionOn,
                canSeeSmartClients,
                canSeeEReferralSettings,
                canSeeEReferralAuditLog,
                canViewEReferralWorkqueue,
                shellSettings);
    }

    private boolean has(LoggedInInfo user, String objectName, String level) {
        return user != null && rights.hasPrivilege(user, objectName, level, null);
    }

    private boolean hasAny(LoggedInInfo user, String level, String... objectNames) {
        if (user == null) {
            return false;
        }
        for (String objectName : objectNames) {
            if (rights.hasPrivilege(user, objectName, level, null)) {
                return true;
            }
        }
        return false;
    }
}
