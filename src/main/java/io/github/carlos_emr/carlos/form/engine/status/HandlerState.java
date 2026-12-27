/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.status;

/**
 * Whether a form can be opened, and if not, why. The code is stable and is shown to administrators. {@link #WITHHELD} is about
 * no form: records are under another number of a merged patient, and that chart is closed to the user.
 */
public enum HandlerState {
    AVAILABLE, MISSING, UNREADABLE, INVALID, UNSUPPORTED, NOT_APPROVED, RELEASE_MISSING, REVOKED, STORAGE_MISMATCH, STORAGE_UNAVAILABLE, WITHHELD;

    /** New records can be started. */
    public boolean canStart() {
        return this == AVAILABLE;
    }
}
