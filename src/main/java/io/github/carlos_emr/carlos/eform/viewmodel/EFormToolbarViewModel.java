/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.eform.viewmodel;

/**
 * Immutable page model for the floating eForm toolbar fragment
 * ({@code eformFloatingToolbar/eform_floating_toolbar.jspf}).
 *
 * @param localeTag     BCP 47 language tag resolved by {@code LocaleUtils.resolveBundleLocale}
 * @param faxActive     whether an active fax sender is configured
 * @param emailEnabled  whether email sending is enabled
 * @since 2027-01-01
 */
public record EFormToolbarViewModel(String localeTag, boolean faxActive, boolean emailEnabled) {

    public EFormToolbarViewModel {
        localeTag = localeTag == null ? "en" : localeTag;
    }

    public String getLocaleTag() {
        return localeTag;
    }

    public boolean isFaxActive() {
        return faxActive;
    }

    public boolean isEmailEnabled() {
        return emailEnabled;
    }
}
