/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.archive;

/**
 * One restricted archive record. A form fix has no run id; the caller supplies the physical
 * row key when it saves. The before and after values are clinical data.
 */
public record PhoneOriginalRow(Long runId, String route, String kind, String table, String field, String rowKey,
                               String before, String after, String fix, String detailJson) {
}
