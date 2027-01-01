/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.web;

/**
 * View model for {@code WEB-INF/jsp/administration/index.jsp} and its included
 * {@code administration/leftNav.jspf}.
 *
 * @param showScheduleNav                   boolean whether schedule top navigation bar is displayed
 * @param showDashboard                     boolean whether quick-access dashboard cards are shown
 * @param canUnlockAccount                  boolean whether Unlock Account card/link is shown
 * @param canSeeUserManagement              boolean whether User Management section and provider/login cards are shown
 * @param canWriteEformLibrary              boolean whether eForm Library write entries are shown
 * @param canSeeScheduleManagement          boolean whether Schedule Management section is shown
 * @param notCurProviderOnly                boolean whether clinic-wide schedule entries are shown
 * @param appointmentStatusEditingEnabled   boolean whether appointment status settings entry is shown
 * @param canEditAppointmentTypes           boolean whether appointment type entry is shown
 * @param canCreateGroup                    boolean whether Add Group entry is shown
 * @param canSeeEncounter                   boolean whether Insert Template card/link is shown
 * @param canAssignRoleRights               boolean whether Assign Role/Rights to Object card/link is shown
 * @param canSeeBilling                     boolean whether Billing section is shown
 * @param canReadAdminBilling               boolean whether admin billing read entries are shown
 * @param canWriteAdminBilling              boolean whether admin billing write entries are shown
 * @param canReadBilling                    boolean whether {@code _billing} read entries are shown
 * @param canWriteBilling                   boolean whether {@code _billing} write entries are shown
 * @param billRegionBc                      boolean whether {@code billregion} is BC
 * @param billRegionOn                      boolean whether {@code billregion} is ON
 * @param bcBillingCodeManagement           boolean whether {@code BC_BILLING_CODE_MANAGEMENT=yes}
 * @param mohFileManagementEnabled          boolean whether {@code moh_file_management_enabled=true}
 * @param mcedtMailboxEnabled               boolean whether {@code mcedt.mailbox.enabled=true}
 * @param rmaEnabled                        boolean whether {@code rma_enabled=true}
 * @param canSeeLabsInbox                   boolean whether Labs/Inbox section is shown
 * @param oldLabUploadEnabled               boolean whether {@code OLD_LAB_UPLOAD=yes}
 * @param pathnetLabsEnabled                boolean whether {@code PATHNET_LABS=yes}
 * @param canWriteLab                       boolean whether {@code _lab:w} is granted
 * @param canSeeFormsEforms                 boolean whether Forms/eForms section is shown
 * @param canWriteAdminEform                boolean whether {@code _admin/_admin.eform:w} is granted
 * @param canSeeReports                     boolean whether Reports section is shown
 * @param canSeeDashboardManager            boolean whether {@code _dashboardManager:r} is granted
 * @param canSeeFieldNoteReport             boolean whether {@code _admin.fieldnote:r} is granted
 * @param canSeeEformReportTool             boolean whether {@code _admin.eformreporttool:r} is granted
 * @param canSeeEchartAdmin                 boolean whether eChart section is shown
 * @param canReadAdmin                      boolean whether {@code _admin:r} is granted
 * @param canWriteAdmin                     boolean whether {@code _admin:w} is granted
 * @param canOpenIssueEditor                boolean whether Issue Editor entry is shown
 * @param canSeeSystemManagement            boolean whether System Management section is shown
 * @param phoneWaiting                      long count of contact values awaiting conversion
 * @param canSeeUserAdmin                   boolean whether {@code _admin/_admin.userAdmin:r} is granted
 * @param canOpenDocumentDescriptionTemplates boolean whether Document Description Template entry is shown
 * @param multisitesEnabled                 boolean whether Satellite-sites Admin entry is shown
 * @param canOpenClinicMessages             boolean whether Clinic Messages entry is shown
 * @param canOpenClinicalPrograms           boolean whether Clinical Programs entry is shown
 * @param canSeeMeasurements                boolean whether Measurements customization entry is shown
 * @param canSeeMessenger                   boolean whether Messenger entries are shown
 * @param messengerProviderNo               String current provider number for Messenger link
 * @param messengerUserName                 String current provider full name for Messenger link
 * @param canCreateFlowsheet                boolean whether Create Flowsheet entry is shown
 * @param canViewFlowsheets                 boolean whether Manage Flowsheets entry is shown
 * @param loginTestEnabled                  boolean whether {@code LOGINTEST=yes}
 * @param canSeeFax                         boolean whether Faxes section is shown
 * @param canWriteFax                       boolean whether Configure Fax entry is shown
 * @param canSeeEmail                       boolean whether Emails section is shown
 * @param canSeeSystemReports               boolean whether System Reports section is shown
 * @param canSeeSecurityLogReport           boolean whether Security Log Report entry is shown
 * @param canSeeDataManagement              boolean whether Data Management section is shown
 * @param canOpenCdsExport                  boolean whether CDS export links are shown
 * @param canSeeOneId                       boolean whether Ontario ONE ID section is shown
 * @param canSeeOneIdConfig                 boolean whether ONE ID settings/UAO entries are shown
 * @param canSeeOneIdAudit                  boolean whether ONE ID audit/gateway log entries are shown
 * @param canSeeOneIdRecovery               boolean whether ONE ID recovery entry is shown
 * @param canSeeDhdr                        boolean whether Ontario DHDR section is shown
 * @param canSeeDhdrConfig                  boolean whether DHDR settings entry is shown
 * @param canSeeDhdrAudit                   boolean whether DHDR audit entries are shown
 * @param canSeeOlis                        boolean whether Ontario OLIS section is shown
 * @param canSeeHrmAdmin                    boolean whether Ontario HRM section is shown
 * @param hrmOpenAlertCount                 long open HRM alert count loaded by controller
 * @param canSeeEReferralSection            boolean whether SMART/eReferral section is shown
 * @param ontarioReferralNav                boolean whether Ontario referral links are shown
 * @param canSeeSmartClients                boolean whether SMART clients link is shown
 * @param canSeeEReferralSettings           boolean whether eReferral settings link is shown
 * @param canSeeEReferralAuditLog           boolean whether eReferral audit log link is shown
 * @param canViewEReferralWorkqueue         boolean whether eReferral workqueue link is shown
 * @param shellSettings                     ShellSettings client-side messages serialized via JSON attribute
 * @since 2027-01-01
 */
public record AdministrationIndexViewModel(
        boolean showScheduleNav,
        boolean showDashboard,
        boolean canUnlockAccount,
        boolean canSeeUserManagement,
        boolean canWriteEformLibrary,
        boolean canSeeScheduleManagement,
        boolean notCurProviderOnly,
        boolean appointmentStatusEditingEnabled,
        boolean canEditAppointmentTypes,
        boolean canCreateGroup,
        boolean canSeeEncounter,
        boolean canAssignRoleRights,
        boolean canSeeBilling,
        boolean canReadAdminBilling,
        boolean canWriteAdminBilling,
        boolean canReadBilling,
        boolean canWriteBilling,
        boolean billRegionBc,
        boolean billRegionOn,
        boolean bcBillingCodeManagement,
        boolean mohFileManagementEnabled,
        boolean mcedtMailboxEnabled,
        boolean rmaEnabled,
        boolean canSeeLabsInbox,
        boolean oldLabUploadEnabled,
        boolean pathnetLabsEnabled,
        boolean canWriteLab,
        boolean canSeeFormsEforms,
        boolean canWriteAdminEform,
        boolean canSeeReports,
        boolean canSeeDashboardManager,
        boolean canSeeFieldNoteReport,
        boolean canSeeEformReportTool,
        boolean canSeeEchartAdmin,
        boolean canReadAdmin,
        boolean canWriteAdmin,
        boolean canOpenIssueEditor,
        boolean canSeeSystemManagement,
        long phoneWaiting,
        boolean canSeeUserAdmin,
        boolean canOpenDocumentDescriptionTemplates,
        boolean multisitesEnabled,
        boolean canOpenClinicMessages,
        boolean canOpenClinicalPrograms,
        boolean canSeeMeasurements,
        boolean canSeeMessenger,
        String messengerProviderNo,
        String messengerUserName,
        boolean canCreateFlowsheet,
        boolean canViewFlowsheets,
        boolean loginTestEnabled,
        boolean canSeeFax,
        boolean canWriteFax,
        boolean canSeeEmail,
        boolean canSeeSystemReports,
        boolean canSeeSecurityLogReport,
        boolean canSeeDataManagement,
        boolean canOpenCdsExport,
        boolean canSeeOneId,
        boolean canSeeOneIdConfig,
        boolean canSeeOneIdAudit,
        boolean canSeeOneIdRecovery,
        boolean canSeeDhdr,
        boolean canSeeDhdrConfig,
        boolean canSeeDhdrAudit,
        boolean canSeeOlis,
        boolean canSeeHrmAdmin,
        long hrmOpenAlertCount,
        boolean canSeeEReferralSection,
        boolean ontarioReferralNav,
        boolean canSeeSmartClients,
        boolean canSeeEReferralSettings,
        boolean canSeeEReferralAuditLog,
        boolean canViewEReferralWorkqueue,
        ShellSettings shellSettings) {

    /**
     * Localized strings consumed by {@code js/administration/index.js}.
     *
     * @param panelRequestFailed String alert message when an AJAX panel submission fails
     * @param popupWindowName    String window name used by {@code popupPage}
     */
    public record ShellSettings(String panelRequestFailed, String popupWindowName) {
    }
}
