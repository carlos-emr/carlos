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



/**
 * The user's answer to a block that OLIS has reported.
 *
 * @param decision         {@code REFUSE} or {@code CANCEL}; to continue is the business of the consent viewlet
 * @param consentBasis     on whose consent an override would have been
 * @param transport        how the search went to OLIS, {@code FHIR_R4} or {@code HL7_SOAP}
 * @param blockType        what is blocked; without it the block that this transport reports most often
 * @param transactionLogId the entry of the search in the transaction log
 */
public record OlisConsentDecisionForm(String decision, String consentBasis, String transport, String blockType,
                                      String reason, Long transactionLogId) {
}
