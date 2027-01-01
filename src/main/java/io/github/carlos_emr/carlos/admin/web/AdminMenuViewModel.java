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

/**
 * Immutable presentation model for {@code admin/admin.jsp}.
 *
 * @param startTime                       String application start timestamp
 * @param currentProviderNo               String signed-in provider number
 * @param customAdminScript               String validated custom admin script path, or empty string
 * @param showLogout                      boolean whether the logout links are displayed
 * @param showUserManagement              boolean whether the User Management box is shown
 * @param showUnlockAccount               boolean whether the Unlock Account link is shown
 * @param showBillingSection              boolean whether the Billing box is shown
 * @param showBillingAdmin                boolean whether billing administration links are shown
 * @param bcBilling                       boolean whether the clinic uses BC billing
 * @param onBilling                       boolean whether the clinic uses ON billing
 * @param canWriteAdminBilling            boolean whether the user holds {@code _admin.billing} write
 * @param canReadBilling                  boolean whether the user holds {@code _billing} read
 * @param canWriteBilling                 boolean whether the user holds {@code _billing} write
 * @param bcBillingCodeManagement         boolean whether {@code BC_BILLING_CODE_MANAGEMENT=yes}
 * @param mohFileManagementEnabled        boolean whether {@code moh_file_management_enabled} is active
 * @param rmaEnabled                      boolean whether {@code rma_enabled} is enabled (defaults to true)
 * @param showLabsInbox                   boolean whether the Labs/Inbox box is shown
 * @param oldLabUpload                    boolean whether {@code OLD_LAB_UPLOAD=yes}
 * @param pathnetLabs                     boolean whether {@code PATHNET_LABS=yes}
 * @param canWriteLab                     boolean whether the user holds {@code _lab} write
 * @param showFormsEforms                 boolean whether the Forms/eForms box is shown
 * @param canWriteFormsEforms             boolean whether the user holds {@code _admin} or {@code _admin.eform} write
 * @param canWriteEFormLibrary            boolean whether the user may edit the eForm library
 * @param canReadFieldNote                boolean whether the user holds {@code _admin.fieldnote} read
 * @param showReports                     boolean whether the Reports box is shown
 * @param serverLogging                   boolean whether {@code SERVERLOGGING=yes}
 * @param showEChart                      boolean whether the eChart box is shown
 * @param canWriteTemplates               boolean whether the user holds {@code _newCasemgmt.templates} write
 * @param canReadIssueEditor              boolean whether the user holds {@code _admin} or {@code _admin.issueEditor} read
 * @param showScheduleManagement          boolean whether the Schedule Management box is shown
 * @param showFullScheduleManagement      boolean whether non-curprovider-only schedule items are shown
 * @param appointmentStatusEditingEnabled boolean whether appointment status editing is enabled
 * @param canEditAppointmentTypes         boolean whether the user holds {@code _admin.schedule} or {@code _admin} write
 * @param canCreateGroup                  boolean whether the user holds {@code _admin.schedule.groupCreate} write
 * @param canWriteAdmin                   boolean whether the user holds {@code _admin} write
 * @param showFlowsheetManagement         boolean whether the Flowsheet Management box is shown
 * @param canReadFlowsheet                boolean whether the user holds {@code _admin} or {@code _admin.flowsheet} read
 * @param canReadDocument                 boolean whether the user holds {@code _admin} or {@code _admin.document} read
 * @param showSystemManagement            boolean whether the System Management box is shown
 * @param canReadAdmin                    boolean whether the user holds {@code _admin} read
 * @param canReadAdminOrUserAdmin         boolean whether the user holds {@code _admin} or {@code _admin.userAdmin} read
 * @param canReadSystemMessage            boolean whether the user holds {@code _admin} or {@code _admin.systemMessage} read
 * @param canReadPrograms                 boolean whether the user holds {@code _admin} or {@code _admin.programs} read
 * @param multisitesEnabled               boolean whether multisite mode is enabled
 * @param canReadMessenger                boolean whether the user holds {@code _admin} or {@code _admin.messenger} read
 * @param loginTest                       boolean whether {@code LOGINTEST=yes}
 * @param showSystemReports               boolean whether the System Reports box is shown
 * @param showSecurityLogReport           boolean whether the Security Log Report link is shown
 * @param showIntegration                 boolean whether the Integration box is shown
 * @param showStatus                      boolean whether the Status box is shown
 * @param faxEnabled                      boolean whether fax integration is enabled
 * @param showDataManagement              boolean whether the Data Management box is shown
 * @param canOpenCdsExport                boolean whether the user may open CDS export links
 * @since 2026-12-31
 */
public record AdminMenuViewModel(
        String startTime,
        String currentProviderNo,
        String customAdminScript,
        boolean showLogout,
        boolean showUserManagement,
        boolean showUnlockAccount,
        boolean showBillingSection,
        boolean showBillingAdmin,
        boolean bcBilling,
        boolean onBilling,
        boolean canWriteAdminBilling,
        boolean canReadBilling,
        boolean canWriteBilling,
        boolean bcBillingCodeManagement,
        boolean mohFileManagementEnabled,
        boolean rmaEnabled,
        boolean showLabsInbox,
        boolean oldLabUpload,
        boolean pathnetLabs,
        boolean canWriteLab,
        boolean showFormsEforms,
        boolean canWriteFormsEforms,
        boolean canWriteEFormLibrary,
        boolean canReadFieldNote,
        boolean showReports,
        boolean serverLogging,
        boolean showEChart,
        boolean canWriteTemplates,
        boolean canReadIssueEditor,
        boolean showScheduleManagement,
        boolean showFullScheduleManagement,
        boolean appointmentStatusEditingEnabled,
        boolean canEditAppointmentTypes,
        boolean canCreateGroup,
        boolean canWriteAdmin,
        boolean showFlowsheetManagement,
        boolean canReadFlowsheet,
        boolean canReadDocument,
        boolean showSystemManagement,
        boolean canReadAdmin,
        boolean canReadAdminOrUserAdmin,
        boolean canReadSystemMessage,
        boolean canReadPrograms,
        boolean multisitesEnabled,
        boolean canReadMessenger,
        boolean loginTest,
        boolean showSystemReports,
        boolean showSecurityLogReport,
        boolean showIntegration,
        boolean showStatus,
        boolean faxEnabled,
        boolean showDataManagement,
        boolean canOpenCdsExport) {
}
