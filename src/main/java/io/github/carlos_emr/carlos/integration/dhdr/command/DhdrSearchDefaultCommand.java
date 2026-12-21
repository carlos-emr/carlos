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
package io.github.carlos_emr.carlos.integration.dhdr.command;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchDefault;

import java.util.Objects;

/**
 * A user saving the DHDR search period on the page as their own default.
 *
 * @param providerNo String the signed-in user, whose preference is changed
 * @param value      DhdrSearchDefault the period, as it is kept
 * @since 2026-12-08
 */
public record DhdrSearchDefaultCommand(String providerNo, DhdrSearchDefault value) {

    /** Requires both values. */
    public DhdrSearchDefaultCommand {
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(value, "value");
        if (providerNo.isBlank()) {
            throw new IllegalArgumentException("a search default belongs to a user");
        }
    }
}
