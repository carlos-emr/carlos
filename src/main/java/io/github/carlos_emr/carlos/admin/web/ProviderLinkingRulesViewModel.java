/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.admin.web;

/**
 * What the page of the provider linking rules shows.
 *
 * @param enabled   whether results also go to the most responsible provider of the patient
 * @param mayChange whether the user may turn the switch
 * @param saved     whether the page follows a change
 * @since 2026-12-31
 */
public record ProviderLinkingRulesViewModel(boolean enabled, boolean mayChange, boolean saved) {
}
