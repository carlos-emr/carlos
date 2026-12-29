/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences;
import io.github.carlos_emr.carlos.commn.model.UserProperty;

/**
 * Resolves a provider's Schedule Workspace choices (#7452) from Preferences &gt; Schedule.
 *
 * <p>Read on every legacy schedule request (the routing seam in {@code ViewProviderControlController})
 * and on every workspace render, so it reads just the two workspace properties in one query.</p>
 *
 * <ul>
 *   <li><b>Open the workspace</b>: the provider's saved {@code "true"} or {@code "false"} wins; with
 *       nothing saved the clinic default {@code schedule_workspace_default_enabled} applies, and that
 *       is off when absent. The legacy schedule therefore stays the default for every clinic.</li>
 *   <li><b>Confirm risky moves</b>: on unless the provider saved {@code "false"}.</li>
 * </ul>
 *
 * @since 2026-12-21
 */
@Service
public class ScheduleWorkspacePreferenceResolver {

    private static final List<String> PROPERTY_NAMES = List.of(
            UserProperty.SCHEDULE_WORKSPACE_ENABLED, UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG);

    private final UserPropertyDAO userPropertyDao;
    private final SystemPreferencesDao systemPreferencesDao;

    /**
     * @param userPropertyDao      the provider's own choices
     * @param systemPreferencesDao the clinic default, for a provider who made none
     */
    public ScheduleWorkspacePreferenceResolver(UserPropertyDAO userPropertyDao,
                                               SystemPreferencesDao systemPreferencesDao) {
        this.userPropertyDao = userPropertyDao;
        this.systemPreferencesDao = systemPreferencesDao;
    }

    /**
     * @param providerNo the logged-in provider; {@code null} or blank gives the clinic default with
     *                   risky-move confirmation on
     * @return the provider's effective workspace choices, never {@code null}
     */
    public ScheduleWorkspacePreferences resolve(String providerNo) {
        Map<String, String> stored = providerNo == null || providerNo.isBlank()
                ? Map.of()
                : userPropertyDao.getProviderPropertiesByNames(providerNo, PROPERTY_NAMES);
        String open = stored == null ? null : stored.get(UserProperty.SCHEDULE_WORKSPACE_ENABLED);
        String confirm = stored == null ? null : stored.get(UserProperty.SCHEDULE_CONFIRM_RISKY_DRAG);
        // Only "true" or "false" is a provider's own choice; anything else stored there is treated as
        // no choice, so the clinic default decides.
        boolean providerChose = "true".equals(open) || "false".equals(open);
        boolean openWorkspace = providerChose
                ? "true".equals(open)
                : clinicDefaultOpensWorkspace();
        return new ScheduleWorkspacePreferences(openWorkspace, !"false".equals(confirm), providerChose);
    }

    /** @return whether a provider without a choice of their own gets the workspace */
    public boolean clinicDefaultOpensWorkspace() {
        return systemPreferencesDao.isReadBooleanPreference(
                SystemPreferences.SCHEDULE_PREFERENCE_KEYS.schedule_workspace_default_enabled);
    }

    /**
     * A provider's resolved workspace choices.
     *
     * @param openWorkspace    whether the schedule opens in the Schedule Workspace
     * @param confirmRiskyDrag whether moving a billed or cross-provider appointment asks first
     * @param providerChose    whether the provider saved a workspace choice of their own (otherwise
     *                         the clinic default decided {@code openWorkspace})
     */
    public record ScheduleWorkspacePreferences(boolean openWorkspace, boolean confirmRiskyDrag,
                                               boolean providerChose) {
    }
}
