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
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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

    @ParameterizedTest
    @CsvSource({"FHIR_R4,OVERRIDE_REPORTED", "HL7_SOAP,HL7_ACCEPTED"})
    @DisplayName("should end the override when the clinician refuses it afterwards")
    void shouldForgetTheOverride_whenTheClinicianRefusesAfterwards(
            OlisTransactionLog.Transport transport, String completed) {
        record(PROVIDER, PATIENT, "CONTINUE", completed).setTransport(transport.name());
        flushAndClear();
        assertThat(isActive(transport)).isTrue();

        record(PROVIDER, PATIENT, "REFUSE", "REFUSE");
        flushAndClear();
        assertThat(isActive(transport)).isFalse();
        assertThat(isActive(null)).isFalse();

        // Opening the consent window again does not bring the refused override back.
        record(PROVIDER, PATIENT, "CONTINUE", "VIEWLET_LAUNCHED");
        flushAndClear();
        assertThat(isActive(transport)).isFalse();

        record(PROVIDER, PATIENT, "CONTINUE", completed).setTransport(transport.name());
        flushAndClear();
        assertThat(isActive(transport)).as("a new override after the refusal").isTrue();
    }

    @Test
    @DisplayName("should keep the override when a prompt is cancelled, or refused by or for someone else")
    void shouldKeepTheOverride_whenNothingRefusesIt() {
        record(PROVIDER, PATIENT, "REFUSE", "REFUSE");
        record(PROVIDER, PATIENT, "CONTINUE", "OVERRIDE_REPORTED");
        record(PROVIDER, PATIENT, "CANCEL", "CANCEL");
        record("999997", PATIENT, "REFUSE", "REFUSE");
        record(PROVIDER, PATIENT + 1, "REFUSE", "REFUSE");
        flushAndClear();

        assertThat(isActive(OlisTransactionLog.Transport.FHIR_R4)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"HL7_UNKNOWN", "HL7_REJECTED", "HL7_NOT_APPLIED", "HL7_FAULT", "HL7_NOT_SENT",
            "HL7_INLINE_OVERRIDE"})
    @DisplayName("should count an HL7 override only when OLIS accepted it")
    void shouldNotCountTheOverride_thatOlisDidNotAccept(String result) {
        record(PROVIDER, PATIENT, "CONTINUE", result).setTransport("HL7_SOAP");
        flushAndClear();

        assertThat(isActive(OlisTransactionLog.Transport.HL7_SOAP)).isFalse();
        assertThat(isActive(null)).isFalse();
    }

    /** OLIS Interface Specification R01.33, 7.1.4: 8 hours with consent, 4 hours in an emergency. */
    @ParameterizedTest(name = "{0} {1} after {2} minutes: {3}")
    @CsvSource({
            "HL7_SOAP, PATIENT_EXPRESS, 479, true",
            "HL7_SOAP, PATIENT_EXPRESS, 481, false",
            "HL7_SOAP, SDM_EXPRESS,     479, true",
            "HL7_SOAP, EMERGENCY,       239, true",
            "HL7_SOAP, EMERGENCY,       241, false",
            "FHIR_R4,  PATIENT_EXPRESS, 59,  true",
            "FHIR_R4,  PATIENT_EXPRESS, 61,  false"})
    @DisplayName("should let an HL7 override end when it ends in OLIS")
    void shouldCountTheOverride_whileItLasts(
            OlisTransactionLog.Transport transport, String basis, int minutes, boolean active) {
        OlisConsentOverrideLog override = record(PROVIDER, PATIENT, "CONTINUE",
                transport == OlisTransactionLog.Transport.HL7_SOAP ? "HL7_ACCEPTED" : "OVERRIDE_REPORTED");
        override.setTransport(transport.name());
        override.setConsentBasis(basis);
        override.setCreatedAt(NOW.minus(Duration.ofMinutes(minutes)));
        flushAndClear();

        assertThat(isActive(transport)).isEqualTo(active);
        assertThat(isActive(null)).isEqualTo(active);
    }

    @Test
    @DisplayName("should keep an override with consent when a later emergency has ended")
    void shouldKeepTheLongerOverride_afterAnEmergency() {
        for (String[] each : new String[][] {{"PATIENT_EXPRESS", "300"}, {"EMERGENCY", "250"}}) {
            OlisConsentOverrideLog override = record(PROVIDER, PATIENT, "CONTINUE", "HL7_ACCEPTED");
            override.setTransport("HL7_SOAP");
            override.setConsentBasis(each[0]);
            override.setCreatedAt(NOW.minus(Duration.ofMinutes(Integer.parseInt(each[1]))));
        }
        flushAndClear();

        assertThat(isActive(OlisTransactionLog.Transport.HL7_SOAP)).isTrue();
    }

    /** A refusal has to end the override in OLIS as well, until OLIS confirms that. */
    @ParameterizedTest(name = "{0} {1} after {2} minutes, then refused with {3}: {4}")
    @CsvSource(nullValues = "-", value = {
            "HL7_ACCEPTED,         PATIENT_EXPRESS, 479, -,             true",
            "HL7_ACCEPTED,         PATIENT_EXPRESS, 481, -,             false",
            "HL7_ACCEPTED,         EMERGENCY,       239, -,             true",
            "HL7_ACCEPTED,         EMERGENCY,       241, -,             false",
            "HL7_UNKNOWN,          SDM_EXPRESS,     5,   -,             true",
            "HL7_FAULT,            PATIENT_EXPRESS, 5,   -,             true",
            "HL7_NOT_APPLIED,      PATIENT_EXPRESS, 5,   -,             true",
            "HL7_REJECTED,         PATIENT_EXPRESS, 5,   -,             false",
            "HL7_NOT_SENT,         PATIENT_EXPRESS, 5,   -,             false",
            "HL7_ACCEPTED,         PATIENT_EXPRESS, 5,   REFUSE,        true",
            "HL7_ACCEPTED,         PATIENT_EXPRESS, 5,   HL7_NOT_SENT,  true",
            "HL7_ACCEPTED,         PATIENT_EXPRESS, 5,   HL7_REJECTED,  true",
            "HL7_ACCEPTED,         PATIENT_EXPRESS, 5,   HL7_NOT_APPLIED, true",
            "HL7_ACCEPTED,         PATIENT_EXPRESS, 5,   HL7_UNKNOWN,   true",
            "HL7_ACCEPTED,         PATIENT_EXPRESS, 5,   HL7_ACCEPTED,  false"})
    @DisplayName("should know whether OLIS may still hold an HL7 override")
    void shouldTellWhetherOlisHoldsTheOverride_untilOlisConfirmsItsEnd(
            String result, String basis, int minutes, String refusal, boolean held) {
        OlisConsentOverrideLog override = record(PROVIDER, PATIENT, "CONTINUE", result);
        override.setTransport("HL7_SOAP");
        override.setConsentBasis(basis);
        override.setCreatedAt(NOW.minus(Duration.ofMinutes(minutes)));
        if (refusal != null) {
            // The refusal can stand at a prompt of the other connection.
            record(PROVIDER, PATIENT, "REFUSE", refusal);
        }
        flushAndClear();

        assertThat(service.mayOlisHoldHl7Override(PROVIDER, PATIENT)).isEqualTo(held);
        assertThat(service.mayOlisHoldHl7Override("999997", PATIENT)).as("another clinician").isFalse();
        assertThat(service.mayOlisHoldHl7Override(PROVIDER, PATIENT + 1)).as("another patient").isFalse();
    }

    @Test
    @DisplayName("should not take a FHIR override or an older withdrawal for the state of the HL7 override")
    void shouldLookOnlyAtTheHl7Override_afterItsWithdrawal() {
        record(PROVIDER, PATIENT, "CONTINUE", "OVERRIDE_REPORTED");
        flushAndClear();
        assertThat(service.mayOlisHoldHl7Override(PROVIDER, PATIENT)).isFalse();

        record(PROVIDER, PATIENT, "REFUSE", "HL7_ACCEPTED");
        record(PROVIDER, PATIENT, "CONTINUE", "HL7_ACCEPTED").setTransport("HL7_SOAP");
        record(PROVIDER, PATIENT, "CANCEL", "CANCEL");
        flushAndClear();
        assertThat(service.mayOlisHoldHl7Override(PROVIDER, PATIENT)).as("overridden again").isTrue();
    }

    private boolean isActive(OlisTransactionLog.Transport transport) {
        return service.hasActiveConsentOverride(PROVIDER, PATIENT, transport, Duration.ofMinutes(60));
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
