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
package io.github.carlos_emr.carlos.integration.launch.dto;

import java.util.Objects;

/**
 * Input parameters for an OntarioMD Contextual Launch invocation.
 *
 * @param target           ContextualLaunchTarget destination workflow (OTNhub eConsult or SMART eReferral)
 * @param demographicNo    int target patient demographic_no
 * @param encounterId      String optional encounter identifier
 * @param serviceRequestId String optional FHIR ServiceRequest identifier
 * @param targetUrlOverride String optional registered HTTPS target URL (must pass allowlist)
 * @param correlationId    String request correlation identifier
 * @since 2026-12-21
 */
public record ContextualLaunchRequest(
        ContextualLaunchTarget target,
        int demographicNo,
        String encounterId,
        String serviceRequestId,
        String targetUrlOverride,
        String correlationId) {

    public ContextualLaunchRequest {
        target = Objects.requireNonNull(target, "target");
    }

    @Override
    public String toString() {
        return "ContextualLaunchRequest[target=" + target + ", correlationId=" + correlationId + "]";
    }
}
