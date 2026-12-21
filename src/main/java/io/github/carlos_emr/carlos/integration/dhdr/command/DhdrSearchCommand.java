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

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchPeriod;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTimeBudget;

import java.util.Objects;

/**
 * One search of the DHDR EHR Service for one patient.
 *
 * @param demographicNo   int the patient
 * @param period          DhdrSearchPeriod the period to search
 * @param transactionType String what the transaction log calls this search; one of the
 *                        {@code TYPE_*} constants
 * @param budget          DhdrTimeBudget the time the request has for gateway calls, or
 *                        {@code null} for a request that begins with this search
 * @since 2026-12-08
 */
public record DhdrSearchCommand(int demographicNo, DhdrSearchPeriod period, String transactionType, DhdrTimeBudget budget) {

    /** A search the user asked for. */
    public static final String TYPE_RETRIEVAL = "RETRIEVAL";

    /** The search that follows a consent override in the viewlet (DHDR11.02). */
    public static final String TYPE_RETRIEVAL_AFTER_OVERRIDE = "RETRIEVAL_AFTER_OVERRIDE";

    /** Requires the period and one of the two types. */
    public DhdrSearchCommand {
        Objects.requireNonNull(period, "period");
        if (!TYPE_RETRIEVAL.equals(transactionType) && !TYPE_RETRIEVAL_AFTER_OVERRIDE.equals(transactionType)) {
            throw new IllegalArgumentException("unknown DHDR transaction type");
        }
    }

    /**
     * @param demographicNo int the patient
     * @param period        DhdrSearchPeriod the period to search
     * @return DhdrSearchCommand a search the user asked for, with a request budget of its own
     */
    public static DhdrSearchCommand retrieval(int demographicNo, DhdrSearchPeriod period) {
        return new DhdrSearchCommand(demographicNo, period, TYPE_RETRIEVAL, null);
    }
}
