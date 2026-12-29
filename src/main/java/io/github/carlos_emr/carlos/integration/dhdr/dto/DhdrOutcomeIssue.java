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
 * One issue of an OperationOutcome DHDR returned, classified (DHDR14.01).
 *
 * @param kind        Kind what the issue means to the search
 * @param severity    String the FHIR severity code ({@code fatal}, {@code error}, {@code warning},
 *                    {@code information}), or {@code null}
 * @param code        String the FHIR issue type code, or {@code null}
 * @param detailCode  String the service's own code from the issue's details, or {@code null}
 * @param description String the service's wording, length-bounded, or {@code null}
 * @since 2026-12-08
 */
public record DhdrOutcomeIssue(Kind kind, String severity, String code, String detailCode, String description) {

    /** What an issue means to the search. */
    public enum Kind {
        /** The patient has blocked access: the consent message and prompt follow. */
        CONSENT_BLOCK,
        /** A temporary unblock is in effect: an information notice above the results. */
        TEMPORARY_UNBLOCK,
        /** Any other issue, shown with its code, description and severity. */
        OTHER
    }

    /**
     * @return boolean whether the service reported this issue as an error or a fatal error
     */
    public boolean isError() {
        return "error".equals(severity) || "fatal".equals(severity);
    }
}
