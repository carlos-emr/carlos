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
package io.github.carlos_emr.carlos.integration.olis.crypto;

import java.time.Instant;

/**
 * Non-secret operational status snapshot of the OntarioMD OLIS configuration and encrypted vault.
 * Exposes boolean configuration flags and non-secret certificate subject/expiry metadata only;
 * never exposes keystores, passphrases, or secrets.
 *
 * @param enabled                   boolean master OLIS switch
 * @param fhirEnabled               boolean FHIR R4 Provider Query transport switch
 * @param hl7SoapEnabled            boolean HL7 v2.5.1 SOAP/WS-Security transport switch
 * @param fhirServiceCode           String ONE Access Gateway service code (default {@code OLIS})
 * @param fhirEndpointPath          String relative FHIR R4 endpoint path
 * @param soapEndpointUrl           String configured HIAL SOAP HTTPS URL
 * @param sendingApplication        String HL7 MSH-3 sending application
 * @param sendingFacility           String HL7 MSH-4 sending facility
 * @param hicId                     String Health Information Custodian ID
 * @param hicName                   String Health Information Custodian name
 * @param pollIntervalMinutes       int scheduled poll cadence in minutes
 * @param connectTimeoutSeconds     int connect timeout in seconds
 * @param readTimeoutSeconds        int read timeout in seconds
 * @param maxResponseBytes          int response size cap in bytes
 * @param outageAlertThreshold      int consecutive failure threshold before raising {@code POLL_OUTAGE}
 * @param consecutiveFailureCount   int current consecutive poll failure count
 * @param pcoiToolbarKey            String ONE ID toolbar key for PCOI viewlet URL
 * @param fhirIssuerToolbarKey      String ONE ID toolbar key for FHIR issuer URL
 * @param mtlsKeystoreConfigured    boolean whether an encrypted mTLS keystore is stored
 * @param mtlsCertSubject           String X.509 subject DN of the stored mTLS certificate, or {@code null}
 * @param mtlsCertExpiresAt         Instant expiry timestamp of the stored mTLS certificate, or {@code null}
 * @param wssKeystoreConfigured     boolean whether an encrypted WS-Security keystore is stored
 * @param wssCertSubject            String X.509 subject DN of the stored WS-Security certificate, or {@code null}
 * @param wssCertExpiresAt          Instant expiry timestamp of the stored WS-Security certificate, or {@code null}
 * @param truststoreConfigured      boolean whether trusted CA PEM certificates are stored
 * @param customClientSecretConfigured boolean whether an optional encrypted client secret is stored
 * @param lastSuccessAt             Instant timestamp of last successful poll
 * @param lastFailureAt             Instant timestamp of last failed poll
 * @param lastFailureCategory       String non-PHI failure category of last failed poll
 * @since 2026-12-20
 */
public record OlisVaultStatus(
        boolean enabled,
        boolean fhirEnabled,
        boolean hl7SoapEnabled,
        String fhirServiceCode,
        String fhirEndpointPath,
        String soapEndpointUrl,
        String sendingApplication,
        String sendingFacility,
        String hicId,
        String hicName,
        int pollIntervalMinutes,
        int connectTimeoutSeconds,
        int readTimeoutSeconds,
        int maxResponseBytes,
        int outageAlertThreshold,
        int consecutiveFailureCount,
        String pcoiToolbarKey,
        String fhirIssuerToolbarKey,
        boolean mtlsKeystoreConfigured,
        String mtlsCertSubject,
        Instant mtlsCertExpiresAt,
        boolean wssKeystoreConfigured,
        String wssCertSubject,
        Instant wssCertExpiresAt,
        boolean truststoreConfigured,
        boolean customClientSecretConfigured,
        Instant lastSuccessAt,
        Instant lastFailureAt,
        String lastFailureCategory) {
}
