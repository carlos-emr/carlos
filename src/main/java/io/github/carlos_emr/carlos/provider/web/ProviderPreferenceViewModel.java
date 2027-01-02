/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.List;

import io.github.carlos_emr.carlos.billings.ca.on.dto.UniqueServiceTypeRow;
import io.github.carlos_emr.carlos.chartspace.ChartSpacePreset;

/**
 * Immutable model for the consolidated Provider Preferences page ({@code provider/providerpreference.jsp}).
 *
 * @param startHour      the first hour of the schedule
 * @param endHour        the last hour of the schedule
 * @param everyMin       the length of a place in the schedule in minutes
 * @param groupNo        the group that the schedule shows, empty for none
 * @param billingForm    the bill form that opens, {@code no} for none
 * @param dxCode         the diagnostic code of a new bill, empty for none
 * @param printsQrCodes  whether a prescription is printed with a QR code
 * @param linkNameLength how many characters of a form's name an appointment shows
 * @param encounterForms all forms that an appointment can link
 * @param eForms         all eForms that an appointment can link
 * @param quickLinks     the provider's own links on an appointment
 * @param providerNo     signed-in provider number
 * @param settings       per-provider {@code UserProperty} values displayed on the page
 * @param options        selectable dropdown lists, presets, limits, and eChart toggle rows
 * @param access         permission and regional visibility flags
 * @since 2026-12-31
 */
public record ProviderPreferenceViewModel(
        String startHour,
        String endHour,
        String everyMin,
        String groupNo,
        String billingForm,
        String dxCode,
        boolean printsQrCodes,
        int linkNameLength,
        List<Choice> encounterForms,
        List<Choice> eForms,
        List<Link> quickLinks,
        String providerNo,
        Settings settings,
        Options options,
        Access access) {

    public ProviderPreferenceViewModel {
        encounterForms = List.copyOf(encounterForms);
        eForms = List.copyOf(eForms);
        quickLinks = List.copyOf(quickLinks);
    }

    /** A box of a list, with the value that it sends and the name that it shows. */
    public record Choice(String value, String name, boolean ticked) {
    }

    /** One saved appointment quick link. */
    public record Link(String name, String url) {
    }

    /** One Yes/No radio row in the eChart Display Settings section. */
    public record EchartToggle(String propertyName, String labelKey, String hintKey, boolean enabled) {
    }

    /** Bulk-loaded per-provider preference values. */
    public record Settings(
            String ticklerForProviderNo,
            boolean weekendsEnabled,
            boolean carlosRxEnabled,
            String rxPageSize,
            boolean rxShowDob,
            String rxDefaultQty,
            String warningLevel,
            String defaultSex,
            String healthCardType,
            boolean cppSingleLine,
            String staleNoteDate,
            String staleFormat,
            String consultCutoff,
            String consultationTeam,
            String workloadBillingForm,
            String consultPasteFmt,
            String favouriteEformGroup,
            boolean labAckComment,
            String patientNameLen,
            String displayDocAs,
            boolean eDocInReport,
            boolean eDocInMaster,
            String encWinWidth,
            String encWinHeight,
            boolean encWinMax,
            String scheduleNavigationMode,
            String quickChartSize,
            String rxAddress,
            String rxCity,
            String rxProvince,
            String rxPostal,
            String rxPhone,
            String faxNum,
            boolean dashboardShare,
            String apptCardName,
            String apptCardPhone,
            String apptCardFax,
            boolean prevSso,
            boolean prevIspa,
            boolean prevNonIspa) {
    }

    /** Dropdown choices, layout presets, eChart toggles, and server-enforced length limits. */
    public record Options(
            List<String> healthCardProvinces,
            List<String> healthCardStates,
            List<String> teams,
            List<UniqueServiceTypeRow> billingForms,
            List<String> billingFormCodes,
            List<String> eformGroups,
            String csLayoutChoice,
            List<ChartSpacePreset> csLayoutPresets,
            String csClinicLayoutKey,
            List<EchartToggle> echartToggles,
            String scheduleWorkspaceChoice,
            boolean scheduleWorkspaceClinicDefault,
            boolean scheduleConfirmRiskyDrag,
            int defaultDxCodeMaxLength,
            int quickLinkNameMaxLength,
            int quickLinkUrlMaxLength) {

        public Options {
            healthCardProvinces = List.copyOf(healthCardProvinces);
            healthCardStates = List.copyOf(healthCardStates);
            teams = List.copyOf(teams);
            billingForms = List.copyOf(billingForms);
            billingFormCodes = List.copyOf(billingFormCodes);
            eformGroups = List.copyOf(eformGroups);
            csLayoutPresets = List.copyOf(csLayoutPresets);
            echartToggles = List.copyOf(echartToggles);
        }
    }

    /** Privilege, region, and signature-file visibility flags. */
    public record Access(
            boolean scheduleWorkspaceOffered,
            boolean canEditProviderColour,
            boolean canReadBilling,
            boolean canManageOneId,
            boolean bcBillingRegion,
            boolean showBcBillingPrefsLink,
            boolean hasConsultSignature) {
    }
}
