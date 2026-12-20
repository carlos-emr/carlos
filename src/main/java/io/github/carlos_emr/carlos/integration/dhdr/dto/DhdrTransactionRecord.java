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

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * What one row of the DHDR transaction log records (DHDR15.01, OAG04.02): one gateway call of a
 * search, or a search that was refused before anything was sent.
 *
 * @param transactionType String {@code RETRIEVAL} or {@code RETRIEVAL_AFTER_OVERRIDE}
 * @param ehrService      String the service's configured name
 * @param providerNo      String the user who searched
 * @param demographicNo   int the patient
 * @param outcome         DhdrSearchOutcome how this call, or this refused search, ended
 * @param period          DhdrSearchPeriod the period as the user chose it
 * @param from            LocalDate the first day sent to DHDR, or {@code null} when none was worked out
 * @param to              LocalDate the last day sent to DHDR, or {@code null}
 * @param uao             String the ONE ID organisation the search ran under, or {@code null}
 * @param gatewayClientId String the gateway client identifier of the active profile, or {@code null}
 * @param exchange        DhdrGatewayExchange the gateway call, or {@code null} when none was made
 * @param page            DhdrBundlePage what the reply held, or {@code null} when it had no body
 * @param emrMessage      String CARLOS's own note on the row: fixed codes, never patient data; or {@code null}
 * @param startedAt       Instant when the call, or the refused search, began
 * @param completedAt     Instant when it ended
 * @since 2026-12-08
 */
public record DhdrTransactionRecord(
        String transactionType,
        String ehrService,
        String providerNo,
        int demographicNo,
        DhdrSearchOutcome outcome,
        DhdrSearchPeriod period,
        LocalDate from,
        LocalDate to,
        String uao,
        String gatewayClientId,
        DhdrGatewayExchange exchange,
        DhdrBundlePage page,
        String emrMessage,
        Instant startedAt,
        Instant completedAt) {

    /** Requires what every row has. */
    public DhdrTransactionRecord {
        Objects.requireNonNull(transactionType, "transactionType");
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(startedAt, "startedAt");
    }

    /** The patient number and the reply are left out: neither belongs in an application log. */
    @Override
    public String toString() {
        return "DhdrTransactionRecord[type=" + transactionType + ", outcome=" + outcome + "]";
    }
}
