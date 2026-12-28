/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 */
package io.github.carlos_emr.carlos.appt;

/** Invalid clipboard fields must not replace an earlier copy or permit Cut to remove its source. */
public final class AppointmentClipboardValidationException extends IllegalArgumentException {
    private static final long serialVersionUID = 1L;

    public static final String MESSAGE_KEY = "appointment.clipboard.invalidClipboard";

    public AppointmentClipboardValidationException() {
        super("The appointment details could not be copied. Reopen the source appointment and check its fields. Nothing was copied or cut.");
    }
}
