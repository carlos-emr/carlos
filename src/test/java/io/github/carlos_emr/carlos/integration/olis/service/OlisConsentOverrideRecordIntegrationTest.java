/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.integration.olis.dao.OlisAlertEventDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConsentOverrideLogDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisTransactionLogDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * What the stored records of consent decisions say about one clinician and one patient.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("dao")
@Tag("olis")
@DisplayName("Stored OLIS consent decisions")
class OlisConsentOverrideRecordIntegrationTest extends CarlosTestBase {

    private static final Instant NOW = Instant.parse("2026-12-25T12:00:00Z");
    private static final String PROVIDER = "999998";
    private static final int PATIENT = 1001;

    @PersistenceContext
    private EntityManager entityManager;

    private final OlisConsentOverrideLogDao records = new OlisConsentOverrideLogDao();
    private OlisAuditLogService service;

    @BeforeEach
    void connectTheDaoToTheTestDatabase() {
        applicationContext.getAutowireCapableBeanFactory().autowireBean(records);
        service = new OlisAuditLogService(mock(OlisTransactionLogDao.class), records, mock(OlisAlertEventDao.class),
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("should store how a recorded consent step went on in the same record")
    void shouldStoreTheOutcome_inTheRecordOfTheDecision() {
        OlisConsentOverrideLog decision = record(PROVIDER, PATIENT, "CONTINUE", "VIEWLET_REQUESTED");
        flushAndClear();

        decision.setPcoiOutcomeCode("CMS_NO_ANSWER");
        service.updateConsentOverride(decision);
        flushAndClear();

        assertThat(records.findByDemographicNo(PATIENT, 10)).singleElement().satisfies(stored -> {
            assertThat(stored.getId()).isEqualTo(decision.getId());
            assertThat(stored.getDecision()).isEqualTo("CONTINUE");
            assertThat(stored.getReasonText()).isEqualTo("FAKE reason");
            assertThat(stored.getPcoiOutcomeCode()).isEqualTo("CMS_NO_ANSWER");
            assertThat(stored.getCreatedAt()).isEqualTo(NOW);
        });
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private OlisConsentOverrideLog record(String providerNo, int demographicNo, String decision, String outcome) {
        OlisConsentOverrideLog entry = new OlisConsentOverrideLog();
        entry.setProviderNo(providerNo);
        entry.setDemographicNo(demographicNo);
        entry.setTransport(OlisTransactionLog.Transport.FHIR_R4.name());
        entry.setBlockType("PATIENT_920");
        entry.setDecision(decision);
        entry.setConsentBasis("PATIENT_EXPRESS");
        entry.setReasonText("FAKE reason");
        entry.setPcoiOutcomeCode(outcome);
        return service.recordConsentOverride(entry);
    }
}
