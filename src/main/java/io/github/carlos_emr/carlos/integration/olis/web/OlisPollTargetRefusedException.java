/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;

/** A polling target that cannot be saved; the page with the settings explains the outcome to the administrator. */
final class OlisPollTargetRefusedException extends OlisValidationException {

    private static final long serialVersionUID = 1L;

    private final String outcome;

    OlisPollTargetRefusedException(String outcome) {
        super("Polling target refused: " + outcome);
        this.outcome = outcome;
    }

    /** What the address of the page names. */
    String outcome() {
        return outcome;
    }
}
