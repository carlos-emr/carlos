/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.web;

/** Which documents the note browser of a chart lists, and in which order. */
public record NoteBrowserForm(String view, String viewstatus, String sortorder) {
}
