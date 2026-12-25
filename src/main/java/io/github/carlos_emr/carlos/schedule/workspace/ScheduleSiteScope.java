/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.List;
import java.util.Map;

/**
 * The clinic sites a Schedule Workspace view is drawn for, resolved as the legacy day page resolves
 * them: the sites this login is offered (its own sites under {@code _site_access_privacy} or
 * {@code _team_access_privacy}, otherwise every active site) and the remembered site
 * ({@code site_selected}), kept only while it is one of them.
 *
 * @param multisites      multisite scheduling is enabled; when {@code false} every other field is
 *                        empty and nothing is filtered by site
 * @param offered         the site names this login may pick, in the DAO's order
 * @param selected        the selected site, or {@code null} for all offered sites
 * @param colours         each active site's colour by name (validated CSS colours only)
 * @param shortNames      each active site's short name by name
 * @param providerNos     providers to list in the group selector: those of the selected site, or
 *                        those of the login's sites under access privacy. Under either, an empty list
 *                        names nobody and nobody is shown; with neither, the list is not used
 * @param groupNos        groups to list in the group selector, by the same rule
 * @since 2026-12-21
 */
public record ScheduleSiteScope(boolean multisites, List<String> offered, String selected,
                                Map<String, String> colours, Map<String, String> shortNames,
                                List<String> providerNos, List<String> groupNos) {

    /** A scope for a clinic without multisite scheduling. */
    public static final ScheduleSiteScope SINGLE_SITE =
            new ScheduleSiteScope(false, List.of(), null, Map.of(), Map.of(), List.of(), List.of());

    /**
     * The legacy day sheet's rule for drawing an appointment in a multisite clinic: with a site
     * selected, only that site's appointments; with none, only those of a site this login is offered.
     *
     * @param location the appointment's site ({@code appointment.location})
     * @return {@code true} when the appointment is drawn
     */
    public boolean shows(String location) {
        if (!multisites) {
            return true;
        }
        String site = location == null ? "" : location.trim();
        return selected == null ? offered.contains(site) : selected.equals(site);
    }

    /**
     * Whether an appointment counts in a provider's header count: exactly when it is drawn
     * ({@link #shows}). The legacy day sheet also counted, with no site selected, appointments at
     * sites this login is not offered; under access privacy that would tell the caller how busy a
     * provider is at a site they may not see, and the count would not match the column.
     *
     * @param location the appointment's site
     * @return {@code true} when the appointment counts
     */
    public boolean counts(String location) {
        return shows(location);
    }

    /**
     * The site a provider's column names on a working day ({@code schedule_date.reason}), whichever site is
     * selected: with one selected the appointments of the others are hidden, and only the heading can say
     * that the provider is somewhere else that day.
     *
     * @param reason the working day's reason column
     * @return the site when it is one this login is offered, or {@code null}
     */
    public String daySite(String reason) {
        String site = reason == null ? null : reason.trim();
        return multisites && site != null && offered.contains(site) ? site : null;
    }

    /**
     * The legacy month cell's rule for a working day's site ({@code schedule_date.reason}): shown in
     * a multisite clinic when it is a site this login is offered and, with a site selected, that
     * site. The legacy page prints nothing for the {@code NONE} placeholder, nor any reason text
     * outside a multisite clinic.
     *
     * @param reason the working day's reason column
     * @return the site to show, or {@code null}
     */
    public String shiftSite(String reason) {
        String site = daySite(reason);
        return selected == null || selected.equals(site) ? site : null;
    }
}
