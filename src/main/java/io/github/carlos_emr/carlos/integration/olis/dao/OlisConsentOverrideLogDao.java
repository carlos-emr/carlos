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
package io.github.carlos_emr.carlos.integration.olis.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Persistence DAO for OLIS consent override audit entries in {@code olis_consent_override_log}.
 *
 * @since 2026-12-20
 */
public class OlisConsentOverrideLogDao extends AbstractDaoImpl<OlisConsentOverrideLog> {

    /** Constructs the DAO bound to {@link OlisConsentOverrideLog}. */
    public OlisConsentOverrideLogDao() {
        super(OlisConsentOverrideLog.class);
    }

    /**
     * Persists a new consent override audit record.
     *
     * @param log OlisConsentOverrideLog entity
     * @return OlisConsentOverrideLog persisted entity
     */
    public OlisConsentOverrideLog save(OlisConsentOverrideLog log) {
        entityManager.persist(log);
        entityManager.flush();
        return log;
    }

    /**
     * Returns recent consent override records ordered newest-first.
     *
     * @param maxResults int maximum number of rows (bounded to 1..500)
     * @return List&lt;OlisConsentOverrideLog&gt; recent overrides
     */
    public List<OlisConsentOverrideLog> findRecent(int maxResults) {
        int limit = Math.max(1, Math.min(maxResults, 500));
        TypedQuery<OlisConsentOverrideLog> query = entityManager.createQuery(
                "SELECT c FROM OlisConsentOverrideLog c ORDER BY c.createdAt DESC, c.id DESC",
                OlisConsentOverrideLog.class);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    /**
     * Returns consent override records for a specific patient demographic ID.
     *
     * @param demographicNo Integer patient demographic ID
     * @param maxResults    int maximum number of rows (bounded to 1..500)
     * @return List&lt;OlisConsentOverrideLog&gt; matching overrides
     */
    public List<OlisConsentOverrideLog> findByDemographicNo(Integer demographicNo, int maxResults) {
        int limit = Math.max(1, Math.min(maxResults, 500));
        TypedQuery<OlisConsentOverrideLog> query = entityManager.createQuery(
                "SELECT c FROM OlisConsentOverrideLog c WHERE c.demographicNo = :demographicNo "
                        + "ORDER BY c.createdAt DESC, c.id DESC",
                OlisConsentOverrideLog.class);
        query.setParameter("demographicNo", demographicNo);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    /**
     * Returns consent override records matching any of the provided patient demographic IDs,
     * applying the {@code maxResults} cap after patient filtering.
     *
     * @param demographicNos java.util.Collection&lt;Integer&gt; matching demographic IDs
     * @param maxResults     int maximum number of rows (bounded to 1..500)
     * @return List&lt;OlisConsentOverrideLog&gt; matching overrides ordered newest-first
     */
    public List<OlisConsentOverrideLog> findByDemographicNos(
            java.util.Collection<Integer> demographicNos, int maxResults) {
        if (demographicNos == null || demographicNos.isEmpty()) {
            return List.of();
        }
        int limit = Math.max(1, Math.min(maxResults, 500));
        TypedQuery<OlisConsentOverrideLog> query = entityManager.createQuery(
                "SELECT c FROM OlisConsentOverrideLog c WHERE c.demographicNo IN :demographicNos "
                        + "ORDER BY c.createdAt DESC, c.id DESC",
                OlisConsentOverrideLog.class);
        query.setParameter("demographicNos", demographicNos);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    /**
     * Tells whether the clinician has an HL7 override for the patient that OLIS may still hold: OLIS did not refuse
     * it, and it has not confirmed a withdrawal since.
     *
     * @param providerNo     String acting clinician provider number
     * @param demographicNo  int chart demographic ID
     * @param since          Instant earliest allowed {@code createdAt} timestamp
     * @param emergencySince Instant the same for an override in an emergency, which ends sooner
     * @return boolean {@code true} when there is such an override
     */
    public boolean existsHl7OverrideNotWithdrawn(
            String providerNo, int demographicNo, Instant since, Instant emergencySince) {
        return entityManager.createQuery(
                "SELECT COUNT(c) FROM OlisConsentOverrideLog c "
                        + "WHERE c.providerNo = :providerNo "
                        + "AND c.demographicNo = :demographicNo "
                        + "AND c.transport = 'HL7_SOAP' "
                        + "AND c.decision = 'CONTINUE' "
                        + "AND c.pcoiOutcomeCode IN ('HL7_ACCEPTED', 'HL7_UNKNOWN', 'HL7_FAULT', 'HL7_NOT_APPLIED') "
                        + "AND c.createdAt >= :since "
                        + "AND (c.consentBasis <> 'EMERGENCY' OR c.createdAt >= :emergencySince) "
                        + "AND NOT EXISTS (SELECT r.id FROM OlisConsentOverrideLog r "
                        + "WHERE r.providerNo = c.providerNo AND r.demographicNo = c.demographicNo "
                        + "AND r.decision = 'REFUSE' AND r.pcoiOutcomeCode = 'HL7_ACCEPTED' AND r.id > c.id)",
                Long.class)
                .setParameter("providerNo", providerNo)
                .setParameter("demographicNo", demographicNo)
                .setParameter("since", since)
                .setParameter("emergencySince", emergencySince)
                .getSingleResult() > 0;
    }

    /**
     * Returns the most recent server-recorded {@code CONTINUE} consent override entry for the given
     * clinician, patient, transport, and required outcome code within the active freshness window.
     * An override that the clinician has since refused for this patient, over either transport, counts
     * no longer. A cancelled prompt ends nothing.
     *
     * @param providerNo          String acting clinician provider number
     * @param demographicNo       Integer chart demographic ID
     * @param transport           String optional transport filter ({@code FHIR_R4} or {@code HL7_SOAP}, nullable)
     * @param requiredOutcomeCode String optional outcome code filter (e.g. {@code OVERRIDE_REPORTED}, nullable)
     * @param since               Instant earliest allowed {@code createdAt} timestamp
     * @param emergencySince      Instant the same for an override in an emergency, which may end sooner
     * @return Optional&lt;OlisConsentOverrideLog&gt; matching active override audit row
     */
    public Optional<OlisConsentOverrideLog> findLatestActiveOverride(
            String providerNo,
            Integer demographicNo,
            String transport,
            String requiredOutcomeCode,
            Instant since,
            Instant emergencySince) {
        if (providerNo == null || providerNo.isBlank() || demographicNo == null || demographicNo <= 0
                || since == null || emergencySince == null) {
            return Optional.empty();
        }
        StringBuilder jpql = new StringBuilder(
                "SELECT c FROM OlisConsentOverrideLog c "
                        + "WHERE c.providerNo = :providerNo "
                        + "AND c.demographicNo = :demographicNo "
                        + "AND c.decision = 'CONTINUE' "
                        + "AND c.createdAt >= :since "
                        + "AND (c.consentBasis <> 'EMERGENCY' OR c.createdAt >= :emergencySince) "
                        + "AND NOT EXISTS (SELECT r.id FROM OlisConsentOverrideLog r "
                        + "WHERE r.providerNo = c.providerNo AND r.demographicNo = c.demographicNo "
                        + "AND r.decision = 'REFUSE' AND r.id > c.id) ");
        if (transport != null && !transport.isBlank()) {
            jpql.append("AND c.transport = :transport ");
        }
        if (requiredOutcomeCode != null && !requiredOutcomeCode.isBlank()) {
            jpql.append("AND c.pcoiOutcomeCode = :outcomeCode ");
        }
        jpql.append("ORDER BY c.createdAt DESC, c.id DESC");

        TypedQuery<OlisConsentOverrideLog> query = entityManager.createQuery(
                jpql.toString(), OlisConsentOverrideLog.class);
        query.setParameter("providerNo", providerNo.trim());
        query.setParameter("demographicNo", demographicNo);
        query.setParameter("since", since);
        query.setParameter("emergencySince", emergencySince);
        if (transport != null && !transport.isBlank()) {
            query.setParameter("transport", transport.trim());
        }
        if (requiredOutcomeCode != null && !requiredOutcomeCode.isBlank()) {
            query.setParameter("outcomeCode", requiredOutcomeCode.trim());
        }
        query.setMaxResults(1);
        List<OlisConsentOverrideLog> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }
}
