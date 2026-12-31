/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.library.eforms;

import java.util.Locale;

/**
 * What the script for signatures on eForms depends on.
 *
 * @param enabled whether eForms are signed on a pad; the script is empty otherwise
 * @param locale  the language of its two messages
 * @since 2026-12-31
 */
public record SignatureControlViewModel(boolean enabled, Locale locale) {
}
