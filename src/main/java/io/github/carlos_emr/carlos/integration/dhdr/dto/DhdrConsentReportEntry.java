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

import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;

import java.util.Objects;

/**
 * One row of the temporary consent unblock report (DHDR13.02 items a to f, DHDR15.02 items d to
 * f): a decision, the blocked search it answered, and the names joined at display time. The
 * tables themselves hold no names or health card numbers (plan section 9).
 *
 * @param decision    DhdrConsentOverride the decision
 * @param search      DhdrTransactionLog the blocked search, or {@code null} when its row is gone
 * @param userName    String the user's first and last name, or {@code null} when unknown
 * @param firstName   String the patient's first name, or {@code null} when unknown
 * @param lastName    String the patient's last name, or {@code null} when unknown
 * @param hin         String the patient's health card number and version, or {@code null}
 * @param lapsed      boolean whether the session is still recorded as open but has lapsed at
 *                    Ontario Health, which clears a context after eight hours
 * @since 2026-12-08
 */
public record DhdrConsentReportEntry(
        DhdrConsentOverride decision,
        DhdrTransactionLog search,
        String userName,
        String firstName,
        String lastName,
        String hin,
        boolean lapsed) {

    /** Requires the decision. */
    public DhdrConsentReportEntry {
        Objects.requireNonNull(decision, "decision");
    }
}
