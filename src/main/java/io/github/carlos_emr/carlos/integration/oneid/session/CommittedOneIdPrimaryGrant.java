/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.session;

import java.util.Objects;

/**
 * Metadata for a durable Direct ONE ID {@code oneid_browser_grant} committed before
 * {@link PrimarySessionCompletionService} publishes an authenticated {@code HttpSession}.
 *
 * @param grantHandle  String opaque high-entropy grant handle stored in
 *                     {@code SessionConstants.ONEID_PRIMARY_GRANT_HANDLE}
 * @param grantId      Long primary key of the committed {@code oneid_browser_grant} row
 * @param deploymentId String server-owned deployment identifier
 * @param securityNo   Integer CARLOS {@code security.security_no} bound to the grant
 * @since 2026-12-05
 */
public record CommittedOneIdPrimaryGrant(
        String grantHandle,
        Long grantId,
        String deploymentId,
        Integer securityNo) {

    public CommittedOneIdPrimaryGrant {
        if (grantHandle == null || grantHandle.isBlank()) {
            throw new IllegalArgumentException("grantHandle must not be blank");
        }
        Objects.requireNonNull(grantId, "grantId");
        if (deploymentId == null || deploymentId.isBlank()) {
            throw new IllegalArgumentException("deploymentId must not be blank");
        }
        Objects.requireNonNull(securityNo, "securityNo");
    }
}
