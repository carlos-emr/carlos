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
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;

/**
 * The fields of a request to {@link OneIdDirectChallengeController}.
 *
 * @since 2026-12-29
 */
public record OneIdDirectChallengeForm(String localPassword, String newPassword, String confirmNewPassword, String pin,
        String mfaCode, String auaAccepted, String submitType, boolean mobileOptimized) {

    OneIdDirectLoginService.ChallengeSubmission submission() {
        boolean accepted = "true".equalsIgnoreCase(auaAccepted) || "on".equalsIgnoreCase(auaAccepted)
                || "1".equals(auaAccepted);
        return new OneIdDirectLoginService.ChallengeSubmission(localPassword, newPassword, confirmNewPassword, pin,
                mfaCode, accepted, mobileOptimized, submitType);
    }

    /** Names no value: it carries passwords and codes. */
    @Override
    public String toString() {
        return "OneIdDirectChallengeForm";
    }
}
