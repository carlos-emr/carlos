/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

/**
 * A visit that was dragged or resized. {@link ScheduleMoveValidator} reads the times and the codes.
 *
 * @param editVersion  the version of the visit that the page drew
 * @param providerNo   the column in which it stands afterwards
 * @param start        its first minute there, such as {@code 2026-12-21T09:00}
 * @param end          the minute after its last one
 * @param acknowledged the codes that the user has confirmed, with commas; nothing or "0" for none
 * @since 2026-12-31
 */
public record ScheduleMoveForm(String appointmentNo, String editVersion, String providerNo, String start, String end,
        String acknowledged) {
}
