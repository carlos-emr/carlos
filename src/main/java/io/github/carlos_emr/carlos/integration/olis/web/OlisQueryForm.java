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
 * What the search page asks OLIS for. The patient is no part of it: that is the one for whom the right was asked.
 *
 * @param transport           {@code FHIR_R4} or {@code HL7_SOAP}; nothing counts as FHIR
 * @param profile             HL7 only: {@code Z01}, {@code Z02} or {@code Z50}
 * @param hin                 can only confirm the health number of the chart
 * @param birthDate           can only confirm the date of birth of the chart
 * @param startDate           day of the clinic's calendar, as is {@code endDate}
 * @param requestCodes        codes with commas or spaces between them, as are {@code resultCodes}
 * @param consentOverride     the search is to use a consent override
 * @param emergencyRisk       {@code PATIENT} or {@code OTHERS}: who is at risk without the results
 */
public record OlisQueryForm(String transport, String profile, String hin, String birthDate, String dateAxis,
                            String startDate, String endDate, String requestCodes, String resultCodes, String status,
                            String abnormalFlag, String placerGroupNumber, String placerGroupAuthority,
                            boolean consentOverride, String consentBasis, String consentReason, String sdmFirstName,
                            String sdmLastName, String emergencyRisk) {
}
