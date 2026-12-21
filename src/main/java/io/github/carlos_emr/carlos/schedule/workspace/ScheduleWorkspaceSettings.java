/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

/**
 * The clinic properties and provider preferences that shape a Schedule Workspace view, read once per
 * request by {@link ScheduleWorkspaceSettingsLoader}. Each value is the one the legacy day page
 * ({@code appointmentprovideradminday.jsp}) reads for the same purpose.
 *
 * @param startHour              first hour of the day sheet ({@code ProviderPreference.startHour})
 * @param endHour                last hour of the day sheet ({@code ProviderPreference.endHour})
 * @param everyMin               slot length in minutes ({@code ProviderPreference.everyMin})
 * @param myGroupNo              the provider's schedule group, {@code .default} when none is chosen
 * @param patientNameLength      the provider's own name-length limit, {@code 0} for the clinic's
 * @param longNameLength         the clinic's long name length (11, or 25 with
 *                               {@code APPT_SHOW_FULL_NAME=true})
 * @param weekendsInWeekView     whether the week view shows seven days (Sunday first) or five
 *                               (Monday first)
 * @param showReasonDefault      {@code SHOW_APPT_REASON=yes}: reasons are shown until toggled off
 * @param toggleReasonByProvider {@code TOGGLE_REASON_BY_PROVIDER}: the per-provider {@code *} toggle
 * @param receptionistAltView    {@code receptionist_alt_view=yes}: slots follow the template period
 * @param showTypeWithReason     {@code SHOW_APPT_TYPE_WITH_REASON=yes}
 * @param showShortLetters       {@code APPT_SHOW_SHORT_LETTERS=true}: status letters for icons
 * @param showAlertBadge         {@code displayAlertsOnScheduleScreen=true}
 * @param showNotesBadge         {@code displayNotesOnScheduleScreen=true}
 * @param showEncounterLink      the provider has not hidden the encounter link
 * @param displayTimeline        {@code display_timeline}: the current-time line
 * @param daySheetButton         {@code view.appointmentdaysheetbutton}: the provider header's DS link
 * @param eformInAppointment     {@code eform_in_appointment=yes}: the F link
 * @param doctorColour           {@code ENABLE_APPT_DOC_COLOR=yes}: the MRP colour bar
 * @param multisites             multisite scheduling is enabled
 * @param billRegion             {@code billregion}, upper case
 * @param billingDefaultView     {@code default_view}, the billing form the B link opens
 * @param refreshSeconds         {@code refresh.appointmentprovideradminday.jsp}, {@code 0} for none
 * @param confirmRiskyDrag       the provider wants to confirm moving a billed or cross-provider
 *                               appointment
 * @param screenLinks            the forms, eForms and quick links the provider shows on every
 *                               appointment
 * @param navigationMode         how the schedule's menu opens screens ({@code popup}, {@code tab} or
 *                               {@code focused}), resolved as the legacy schedule resolves it
 * @param resourceBaseUrl        the clinic's resource and help address ({@code resource_base_url},
 *                               replaced by a stored {@code resource_baseurl} property), blank for none
 * @since 2026-12-21
 */
public record ScheduleWorkspaceSettings(int startHour, int endHour, int everyMin, String myGroupNo,
                                        int patientNameLength, int longNameLength,
                                        boolean weekendsInWeekView, boolean showReasonDefault,
                                        boolean toggleReasonByProvider, boolean receptionistAltView,
                                        boolean showTypeWithReason, boolean showShortLetters,
                                        boolean showAlertBadge, boolean showNotesBadge,
                                        boolean showEncounterLink, boolean displayTimeline,
                                        boolean daySheetButton, boolean eformInAppointment,
                                        boolean doctorColour, boolean multisites, String billRegion,
                                        String billingDefaultView, int refreshSeconds,
                                        boolean confirmRiskyDrag, ScreenLinks screenLinks,
                                        String navigationMode, String resourceBaseUrl) {

    /** The group a provider without a chosen group schedules under. */
    public static final String DEFAULT_GROUP = ".default";

    /**
     * These settings with another schedule view, for a view chosen for this session only.
     *
     * @param group the group, provider number or {@link #DEFAULT_GROUP}; {@code null} keeps the
     *              saved one
     * @return the settings with that view
     */
    public ScheduleWorkspaceSettings withMyGroupNo(String group) {
        if (group == null || group.equals(myGroupNo)) {
            return this;
        }
        return new ScheduleWorkspaceSettings(startHour, endHour, everyMin, group, patientNameLength, longNameLength,
                weekendsInWeekView, showReasonDefault, toggleReasonByProvider, receptionistAltView,
                showTypeWithReason, showShortLetters, showAlertBadge, showNotesBadge, showEncounterLink,
                displayTimeline, daySheetButton, eformInAppointment, doctorColour, multisites, billRegion,
                billingDefaultView, refreshSeconds, confirmRiskyDrag, screenLinks, navigationMode, resourceBaseUrl);
    }

    /**
     * The links a provider adds to every appointment in Preferences (appointment screen forms,
     * eForms and quick links).
     *
     * @param forms      encounter form names, sorted
     * @param eforms     eForms
     * @param quickLinks quick links, their URLs still templates
     * @param nameLength how many characters of a link name the cell shows
     */
    public record ScreenLinks(java.util.List<String> forms, java.util.List<ScreenEForm> eforms,
                              java.util.List<ScreenQuickLink> quickLinks, int nameLength) {

        /** No links. */
        public static final ScreenLinks NONE = new ScreenLinks(java.util.List.of(), java.util.List.of(),
                java.util.List.of(), 3);
    }

    /**
     * An appointment screen eForm.
     *
     * @param id   the eForm id
     * @param name its name
     */
    public record ScreenEForm(int id, String name) {
    }

    /**
     * An appointment screen quick link.
     *
     * @param name the link name
     * @param url  its URL template ({@code ${demographicId}} and the other tokens not yet replaced)
     */
    public record ScreenQuickLink(String name, String url) {
    }
}
