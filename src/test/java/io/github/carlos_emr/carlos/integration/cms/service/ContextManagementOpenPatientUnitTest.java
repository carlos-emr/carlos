/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.cms.service;

import static io.github.carlos_emr.carlos.integration.cms.service.ContextServiceHarness.TOPIC;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsAttempts;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsCallScope;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The memory of the patient each topic holds: whom a module closes before it opens another
 * patient, when an unanswered or refused open counts, and which late closes are not sent.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("cms")
@DisplayName("Context management: one patient on a topic")
class ContextManagementOpenPatientUnitTest {

    private static final String FIRST_CARD = "9876543210";
    private static final String SECOND_CARD = "1234567890";
    private static final CmsPatientContext FIRST = ContextServiceHarness.patient("fake-first", FIRST_CARD);
    private static final CmsPatientContext SECOND = ContextServiceHarness.patient("fake-second", SECOND_CARD);

    private final ContextServiceHarness harness = new ContextServiceHarness();
    private final ContextManagementService service = harness.service();
    private final CmsCallScope launch = ContextServiceHarness.scope("_ereferral");
    private final CmsCallScope dhdr = ContextServiceHarness.scope("_rx");

    @Test
    @DisplayName("should close the first patient with the same data its open carried")
    void shouldCloseFirstPatient_withDataOfItsOpen() throws Exception {
        service.switchPatient(launch, TOPIC, FIRST, 1001);

        assertThat(service.switchPatient(launch, TOPIC, SECOND, 1002).isAcknowledged()).isTrue();

        assertThat(harness.events()).containsExactly("Patient-open " + FIRST_CARD, "Patient-close " + FIRST_CARD,
                "Patient-open " + SECOND_CARD);
        assertThat(contextOf(1)).isEqualTo(contextOf(0));
        assertThat(harness.requests().get(1).getDemographicNo()).isEqualTo(1001);
    }

    @Test
    @DisplayName("should not open the next patient while the close gets no answer, and close again on the next try")
    void shouldNotOpenNextPatient_whenCloseIsNotAnswered() {
        service.switchPatient(launch, TOPIC, FIRST, 1001);
        harness.silence("Patient-close");

        CmsEventResult stopped = service.switchPatient(launch, TOPIC, SECOND, 1002);

        assertThat(stopped.isAcknowledged()).isFalse();
        assertThat(harness.events()).doesNotContain("Patient-open " + SECOND_CARD);

        harness.restart();
        assertThat(service.switchPatient(launch, TOPIC, SECOND, 1002).isAcknowledged()).isTrue();
        assertThat(harness.events()).containsExactly("Patient-close " + FIRST_CARD, "Patient-open " + SECOND_CARD);
    }

    @Test
    @DisplayName("should close a patient whose open was never answered, since it may have arrived")
    void shouldCloseEarlierPatient_whenItsOpenWasNotAnswered() {
        harness.silence("Patient-open");
        service.switchPatient(launch, TOPIC, FIRST, 1001);
        harness.restart();

        service.switchPatient(launch, TOPIC, SECOND, 1002);

        assertThat(harness.events()).containsExactly("Patient-close " + FIRST_CARD, "Patient-open " + SECOND_CARD);
    }

    @Test
    @DisplayName("should still know the first patient when the next one is refused without a close")
    void shouldKeepFirstPatient_whenNextOpenIsRefused() {
        service.patientOpen(dhdr, TOPIC, FIRST, 1001, CmsAttempts.STANDARD);
        harness.refuse("Patient-open");
        service.patientOpen(dhdr, TOPIC, SECOND, 1002, CmsAttempts.STANDARD);
        harness.restart();

        service.closeOpenPatient(dhdr, TOPIC, CmsAttempts.once(0));

        assertThat(harness.events()).containsExactly("Patient-close " + FIRST_CARD);
    }

    @Test
    @DisplayName("should send nothing when the topic holds no patient")
    void shouldSendNothing_whenNoPatientIsOpen() {
        assertThat(service.closeOpenPatient(launch, TOPIC, CmsAttempts.once(0)).outcome())
                .isEqualTo(CmsEventResult.Outcome.NOT_NEEDED);
        assertThat(service.closePatientOfAnotherModule(launch, TOPIC).outcome())
                .isEqualTo(CmsEventResult.Outcome.NOT_NEEDED);
        assertThat(harness.events()).isEmpty();
    }

    @Test
    @DisplayName("should not clear the patient on the topic when a replaced patient is closed late")
    void shouldNotSendClose_whenPatientHasBeenReplaced() {
        service.patientOpen(dhdr, TOPIC, FIRST, 1001, CmsAttempts.STANDARD);
        service.switchPatient(launch, TOPIC, SECOND, 1002);
        harness.restart();

        assertThat(service.patientClose(dhdr, TOPIC, FIRST, 1001, CmsAttempts.BEFORE_SEARCH).outcome())
                .isEqualTo(CmsEventResult.Outcome.NOT_NEEDED);

        assertThat(harness.events()).isEmpty();
    }

    @Test
    @DisplayName("should still send a module's close when no other patient was confirmed since")
    void shouldSendClose_whenLaterPatientWasNotConfirmed() {
        service.patientOpen(dhdr, TOPIC, FIRST, 1001, CmsAttempts.STANDARD);
        harness.silence("Patient-open");
        service.patientOpen(dhdr, TOPIC, SECOND, 1002, CmsAttempts.STANDARD);
        harness.restart();

        service.patientClose(dhdr, TOPIC, FIRST, 1001, CmsAttempts.BEFORE_SEARCH);

        assertThat(harness.events()).containsExactly("Patient-close " + FIRST_CARD);
    }

    @Test
    @DisplayName("should close another module's patient and leave this module's own to it")
    void shouldCloseOnlyOtherModulesPatient_forModuleWithOwnRecord() {
        service.patientOpen(dhdr, TOPIC, FIRST, 1001, CmsAttempts.STANDARD);
        harness.restart();

        assertThat(service.closePatientOfAnotherModule(dhdr, TOPIC).isAcknowledged()).isTrue();
        assertThat(harness.events()).isEmpty();

        assertThat(service.closePatientOfAnotherModule(launch, TOPIC).isAcknowledged()).isTrue();
        assertThat(harness.events()).containsExactly("Patient-close " + FIRST_CARD);
    }

    @Test
    @DisplayName("should go on after a refused close, whose repeat would be refused too")
    void shouldGoOn_whenCloseOfAnotherModuleIsRefused() {
        service.switchPatient(launch, TOPIC, FIRST, 1001);
        harness.refuse("Patient-close");

        assertThat(service.closePatientOfAnotherModule(dhdr, TOPIC).isAcknowledged()).isTrue();
    }

    @Test
    @DisplayName("should evict the open patient when its close is refused, so a later refused open does not restore it")
    void shouldEvictOpenPatient_whenPatientCloseIsRefused() {
        service.switchPatient(launch, TOPIC, FIRST, 1001);
        harness.refuse("Patient-close");
        harness.refuse("Patient-open");

        assertThat(service.switchPatient(launch, TOPIC, SECOND, 1002).outcome())
                .isEqualTo(CmsEventResult.Outcome.REFUSED);
        harness.restart();

        assertThat(service.closeOpenPatient(launch, TOPIC, CmsAttempts.once(0)).outcome())
                .isEqualTo(CmsEventResult.Outcome.NOT_NEEDED);
        assertThat(harness.events()).isEmpty();
    }

    @Test
    @DisplayName("should serialize concurrent patient transitions on the same hub topic")
    void shouldSerializeConcurrentPatientSwitches_onTheSameHubTopic() throws Exception {
        service.switchPatient(launch, TOPIC, FIRST, 1001);
        harness.restart();

        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Future<CmsEventResult> firstSwitch = pool.submit(() -> {
                start.await();
                return service.switchPatient(launch, TOPIC, SECOND, 1002);
            });
            java.util.concurrent.Future<CmsEventResult> secondSwitch = pool.submit(() -> {
                start.await();
                return service.switchPatient(launch, TOPIC, FIRST, 1001);
            });
            start.countDown();

            assertThat(firstSwitch.get(5, java.util.concurrent.TimeUnit.SECONDS).isAcknowledged()).isTrue();
            assertThat(secondSwitch.get(5, java.util.concurrent.TimeUnit.SECONDS).isAcknowledged()).isTrue();
        } finally {
            pool.shutdownNow();
        }

        // Serialized transitions never open a second patient while another is still open:
        // either SECOND ran first (close FIRST, open SECOND, close SECOND, open FIRST)
        // or FIRST ran first as same-patient re-open (open FIRST, close FIRST, open SECOND).
        java.util.List<String> events = harness.events();
        assertThat(events).isIn(
                java.util.List.of("Patient-close " + FIRST_CARD, "Patient-open " + SECOND_CARD,
                        "Patient-close " + SECOND_CARD, "Patient-open " + FIRST_CARD),
                java.util.List.of("Patient-open " + FIRST_CARD, "Patient-close " + FIRST_CARD,
                        "Patient-open " + SECOND_CARD));
    }

    private JsonNode contextOf(int request) throws Exception {
        return new ObjectMapper().readTree(harness.requests().get(request).getBodyBytes()).at("/event/context/0");
    }
}
