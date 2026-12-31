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
package io.github.carlos_emr.carlos.integration.smart.web;

import jakarta.validation.constraints.AssertTrue;

/**
 * The fields of a request to {@link RevokeSmartGrantsController}.
 *
 * @since 2026-12-29
 */
public class RevokeSmartGrantsForm {

    private String targetProviderNo;
    private String targetClientId;
    private String scope;

    public void setScope(String scope) {
        this.scope = scope;
    }

    public void setTargetProviderNo(String targetProviderNo) {
        this.targetProviderNo = targetProviderNo;
    }

    public void setTargetClientId(String targetClientId) {
        this.targetClientId = targetClientId;
    }

    public String getScope() {
        return scope;
    }

    public String getTargetClientId() {
        return targetClientId;
    }

    public String getTargetProviderNo() {
        return targetProviderNo;
    }

    /** Whose access ends is said by the scope and its own target. Any other target makes it doubtful who is meant. */
    @AssertTrue
    public boolean isTargetOfScope() {
        return switch (scope) {
            case "provider" -> targetClientId == null && names(targetProviderNo, 16);
            case "client" -> targetProviderNo == null && names(targetClientId, 128);
            case "all", "oneId" -> targetClientId == null && targetProviderNo == null;
            case null, default -> false;
        };
    }

    private static boolean names(String target, int limit) {
        // As the handler passes it on: trim() also takes off control characters.
        return target != null && !target.trim().isBlank() && target.length() <= limit;
    }
}
