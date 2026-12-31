/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.provider.web;

/**
 * The answer to a save on the Preferences page.
 *
 * @param saved          whether the preferences are stored; otherwise the page says why not
 * @param navigationMode how the links of the schedule open from here on, empty if that was not sent
 * @since 2026-12-31
 */
public record PreferencesSavedViewModel(boolean saved, String navigationMode) {
}
