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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

/**
 * What became of an administrator's attempt to save the DHDR settings.
 *
 * @since 2026-12-08
 */
public enum DhdrSettingsSaveOutcome {

    /** The settings were changed and the change was audited. */
    SAVED,

    /** The form matched the stored settings: nothing was written and nothing audited. */
    UNCHANGED,

    /**
     * The settings were changed by someone else after the form was rendered. Nothing was
     * written; the page shows the newer values so that the administrator can decide again.
     */
    CONFLICT,

    /** The settings row does not exist: database migration {@code on/V1.0.84} has not run. */
    NOT_FOUND
}
