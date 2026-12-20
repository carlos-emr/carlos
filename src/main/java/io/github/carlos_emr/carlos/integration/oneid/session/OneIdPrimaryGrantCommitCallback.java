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
package io.github.carlos_emr.carlos.integration.oneid.session;

/**
 * Transactional callback invoked by {@link PrimarySessionCompletionService} during Direct ONE ID
 * Login after pre-loading provider, preference, and facility records and strictly <em>before</em>
 * rotating {@code HttpSession} or publishing {@code "user"}.
 *
 * <p>Implementations persist the {@code oneid_browser_grant} row ({@code ACTIVE} or
 * {@code PENDING_FACILITY}). The strict sign-in audit is not written here: it goes through
 * {@link PrimarySessionCompletionRequest#getOneIdActivationAuditRecorder()}, which runs only once
 * the revocation check after session registration has passed.</p>
 *
 * @since 2026-12-05
 */
@FunctionalInterface
public interface OneIdPrimaryGrantCommitCallback {

    /**
     * Commits the durable Direct ONE ID browser grant prior to session publication.
     *
     * @param pendingFacilitySelection boolean {@code true} when the provider belongs to multiple
     *                                 facilities and must complete {@code /select_facility}
     * @param resolvedFacilityId       Integer pre-resolved facility id, or {@code null} when
     *                                 pending facility selection or zero active facilities exist
     * @return CommittedOneIdPrimaryGrant committed grant metadata
     */
    CommittedOneIdPrimaryGrant commitGrant(boolean pendingFacilitySelection, Integer resolvedFacilityId);
}
