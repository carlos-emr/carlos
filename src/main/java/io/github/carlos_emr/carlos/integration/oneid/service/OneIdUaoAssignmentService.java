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
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdUaoIdentifier;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import java.time.Clock;
import java.util.Optional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Says under the authority of which organisations (UAO) a clinician uses the provincial services.
 *
 * <p>One organisation is one row for a clinician. ONE ID writes an organisation's identifier with and without its
 * namespace, and CARLOS treats the two as the same organisation. A second row in the other notation would list it
 * twice at the picker, and deactivating one row would leave the other in force. So a change that names the
 * organisation in the other notation is refused, and the refusal names the existing entry.</p>
 *
 * <p>Each change and its audit record are stored together. The record names the clinician, the administrator, the
 * organisation, and the assignment before and after (OntarioMD SSO06.03).</p>
 *
 * @since 2026-12-31
 */
public class OneIdUaoAssignmentService {

    /** Length of {@code oneid_uao_authority.uao_upi_exact}, in bytes. */
    private static final int MAX_UAO_UPI_BYTES = 128;
    /** Length of {@code oneid_uao_authority.friendly_name}, in characters. */
    private static final int MAX_FRIENDLY_NAME_LENGTH = 255;

    private final OneIdUaoAuthorityDao assignments;
    private final OneIdBrowserGrantDao grants;
    private final OneIdTokenCleanupQueueDao cleanupQueue;
    private final SmartGrantRevocationCollaborator revocation;
    private final OneIdUaoAuditService audit;
    private final ProviderDao providers;
    private final Clock clock;

    public OneIdUaoAssignmentService(
            OneIdUaoAuthorityDao assignments,
            OneIdBrowserGrantDao grants,
            OneIdTokenCleanupQueueDao cleanupQueue,
            SmartGrantRevocationCollaborator revocation,
            OneIdUaoAuditService audit,
            ProviderDao providers,
            Clock clock) {
        this.assignments = assignments;
        this.grants = grants;
        this.cleanupQueue = cleanupQueue;
        this.revocation = revocation;
        this.audit = audit;
        this.providers = providers;
        this.clock = clock;
    }

    /** An organisation of a clinician; {@code uaoUpi} is its identifier as the administrator typed it. */
    public record Assignment(String providerNo, String uaoUpi) {
    }

    /** Who makes a change, and where: for the audit record. */
    public record Author(String deploymentId, Integer securityNo, String clientIp) {
    }

    /** Why a change was refused. */
    public enum Refusal {
        PROVIDER_UNKNOWN,
        UAO_UPI_TOO_LONG,
        FRIENDLY_NAME_TOO_LONG,
        IN_OTHER_NOTATION,
        ASSIGNMENT_NOT_FOUND
    }

    /**
     * What became of a change.
     *
     * @param supportRef    the reference of its audit record; {@code null} if it was refused
     * @param refusal       why it was refused; {@code null} if it was stored
     * @param existingEntry the identifier of the existing entry for {@link Refusal#IN_OTHER_NOTATION}
     */
    public record Outcome(String supportRef, Refusal refusal, String existingEntry) {

        private static Outcome refused(Refusal refusal) {
            return new Outcome(null, refusal, null);
        }
    }

    /**
     * Gives a clinician an organisation, or changes its name and whether it is the default; an assignment that was
     * deactivated is in force again. A value that its column would cut short is refused: a cut number can be
     * another clinician's.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Outcome save(Assignment assignment, String friendlyName, boolean defaultAuthority, Author author) {
        if (providers.getProvider(assignment.providerNo()) == null) {
            return Outcome.refused(Refusal.PROVIDER_UNKNOWN);
        }
        byte[] identifier = OneIdExactBytes.toUtf8Bytes(assignment.uaoUpi());
        if (identifier.length > MAX_UAO_UPI_BYTES) {
            return Outcome.refused(Refusal.UAO_UPI_TOO_LONG);
        }
        if (friendlyName.length() > MAX_FRIENDLY_NAME_LENGTH) {
            return Outcome.refused(Refusal.FRIENDLY_NAME_TOO_LONG);
        }
        Optional<OneIdUaoAuthority> stored = assignments.findForUpdate(assignment.providerNo(), identifier);
        if (stored.isEmpty()) {
            Optional<OneIdUaoAuthority> otherNotation = findInOtherNotation(assignment);
            if (otherNotation.isPresent()) {
                return inOtherNotation(otherNotation.get());
            }
        }
        State before = stored.map(State::of).orElse(null);
        OneIdUaoAuthority row = stored.orElseGet(() -> {
            OneIdUaoAuthority added = new OneIdUaoAuthority();
            added.setProviderNo(assignment.providerNo());
            added.setUaoUpiExact(identifier);
            return added;
        });
        row.setFriendlyName(friendlyName);
        row.setDefaultAuthority(defaultAuthority);
        row.setActive(true);
        row.setUpdatedBySecurityNo(author.securityNo());
        row.setUpdatedAt(clock.instant());
        if (stored.isEmpty()) {
            assignments.persist(row);
        }
        return recorded("save", assignment, before, State.of(row), author);
    }

    /**
     * Takes an organisation from a clinician and ends the grants that name it. The assignment of a provider who does
     * not exist can be deactivated too.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Outcome deactivate(Assignment assignment, Author author) {
        Optional<OneIdUaoAuthority> stored = assignments.findForUpdate(
                assignment.providerNo(), OneIdExactBytes.toUtf8Bytes(assignment.uaoUpi()));
        if (stored.isEmpty()) {
            return findInOtherNotation(assignment).map(OneIdUaoAssignmentService::inOtherNotation)
                    .orElseGet(() -> Outcome.refused(Refusal.ASSIGNMENT_NOT_FOUND));
        }
        OneIdUaoAuthority row = stored.get();
        State before = State.of(row);
        row.setActive(false);
        row.setUpdatedBySecurityNo(author.securityNo());
        row.setUpdatedAt(clock.instant());
        // Other clinicians who hold the organisation keep their sessions, and only the tokens of the grants that end
        // here are sent for revocation at ONE ID.
        revocation.revokeOnUaoDeactivation(grants, cleanupQueue, OneIdExactBytes.toUtf8Bytes(author.deploymentId()),
                assignment.providerNo(), assignment.uaoUpi());
        return recorded("deactivate", assignment, before, State.of(row), author);
    }

    private Optional<OneIdUaoAuthority> findInOtherNotation(Assignment assignment) {
        return assignments.findAllOrdered().stream()
                .filter(row -> assignment.providerNo().equals(row.getProviderNo()))
                .filter(row -> OneIdUaoIdentifier.same(row.getUaoUpiAsString(), assignment.uaoUpi()))
                .findFirst();
    }

    private static Outcome inOtherNotation(OneIdUaoAuthority existing) {
        return new Outcome(null, Refusal.IN_OTHER_NOTATION, existing.getUaoUpiAsString());
    }

    private Outcome recorded(String change, Assignment assignment, State before, State after, Author author) {
        return new Outcome(audit.record(change, assignment, before, after, author), null, null);
    }

    /** An assignment at one moment; taken before the row is changed. */
    record State(boolean active, boolean defaultAuthority, String friendlyName) {

        private static State of(OneIdUaoAuthority row) {
            return new State(row.isActive(), row.isDefaultAuthority(), row.getFriendlyName());
        }
    }
}
