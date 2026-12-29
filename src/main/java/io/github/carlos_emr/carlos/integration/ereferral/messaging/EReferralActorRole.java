/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.ereferral.messaging;

/**
 * Declared Ontario eReferral–eConsult HL7 FHIR Implementation Guide ({@code ca-on-ereferral-r4-iguide})
 * actor roles enforced per message exchange.
 *
 * @since 2026-12-21
 */
public enum EReferralActorRole {

    /** Point-of-Service SMART-on-FHIR v2.0 server exposing clinical resources. */
    POS_SMART_SERVER("POS_SMART_SERVER"),

    /** Referral Management System Source (initiates referrals/eConsults and receives status updates). */
    RMS_SOURCE("RMS_SOURCE"),

    /** Referral Management System Target (receives referrals, manages process Task/Appointment, honors revocation). */
    RMS_TARGET("RMS_TARGET"),

    /** Optional Referral Event Contributor emitting strictly redacted eReferral MDS events to CWM. */
    REFERRAL_EVENT_CONTRIBUTOR("REFERRAL_EVENT_CONTRIBUTOR");

    private final String wireCode;

    EReferralActorRole(String wireCode) {
        this.wireCode = wireCode;
    }

    public String getWireCode() {
        return wireCode;
    }
}
