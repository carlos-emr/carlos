/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.consent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.cms.dto.CmsAttempts;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsCallScope;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.service.ContextServiceHarness;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletLaunch;
import io.github.carlos_emr.carlos.integration.dhdr.service.PcoiViewletLaunchResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.PcoiViewletMessageParser;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.service.OlisAuditLogService;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiFramePolicyResolver;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiViewletSettings;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * An OLIS consent step leaves no patient behind in Ontario Health's context service: not when the
 * step stops before the viewlet can open, and not when another patient's step follows it.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("olis")
@Tag("cms")
@DisplayName("OLIS consent step: the patient the context service holds")
class OlisConsentPatientContextUnitTest {

    private static final String FIRST_CARD = "9876543210";
    private static final String SECOND_CARD = "1234567890";
    private static final CmsPatientContext FIRST = ContextServiceHarness.patient("olis-first", FIRST_CARD);
    private static final CmsPatientContext SECOND = ContextServiceHarness.patient("olis-second", SECOND_CARD);

    private final ContextServiceHarness contextService = new ContextServiceHarness();
    private final PcoiViewletLaunchResolver launchResolver = mock(PcoiViewletLaunchResolver.class);
    private final OlisAuditLogService auditLog = mock(OlisAuditLogService.class);
    private OlisConsentOverrideCoordinator coordinator;

    @BeforeEach
    void setUp() {
        PcoiFramePolicyResolver framePolicy = mock(PcoiFramePolicyResolver.class);
        when(framePolicy.frameOrigins()).thenReturn(List.of("https://viewlet.example.test"));
        when(launchResolver.resolve(any(PcoiViewletSettings.class), any(), any())).thenReturn(PcoiViewletLaunch.of(
                "https://viewlet.example.test", "/viewlet", "https://viewlet.example.test/viewlet?launch=fake"));
        when(auditLog.recordConsentOverride(any())).thenAnswer(call -> call.getArgument(0));
        coordinator = new OlisConsentOverrideCoordinator(contextService.service(), framePolicy, launchResolver,
                new PcoiViewletMessageParser(), auditLog);
    }

    @Test
    @DisplayName("should close the patient when the consent target is not accepted")
    void shouldClosePatient_whenConsentTargetIsRefused() {
        contextService.refuse("OH.consentTargetChange");

        assertThat(start(FIRST).ready()).isFalse();

        assertThat(contextService.events()).containsExactly("Patient-open " + FIRST_CARD, "OH.consentTargetChange",
                "Patient-close " + FIRST_CARD);
    }

    @Test
    @DisplayName("should close the patient when the viewlet has no usable address")
    void shouldClosePatient_whenViewletAddressIsUnusable() {
        when(launchResolver.resolve(any(PcoiViewletSettings.class), any(), any()))
                .thenReturn(PcoiViewletLaunch.unusable(PcoiViewletLaunch.Problem.ADDRESS_MISSING));

        assertThat(start(FIRST).ready()).isFalse();

        assertThat(contextService.events()).endsWith("Patient-close " + FIRST_CARD);
    }

    @Test
    @DisplayName("should close the patient when the outcome cannot be recorded")
    void shouldClosePatient_whenOutcomeCannotBeRecorded() {
        doThrow(new IllegalStateException("FAKE database failure")).when(auditLog).updateConsentOverride(any());

        assertThatThrownBy(() -> start(FIRST)).hasMessage("FAKE database failure");

        assertThat(contextService.events()).endsWith("Patient-close " + FIRST_CARD);
    }

    @Test
    @DisplayName("should close a patient whose open was never answered, since it may have arrived")
    void shouldClosePatient_whenOpenIsNotAnswered() {
        contextService.silence("Patient-open");

        assertThat(start(FIRST).ready()).isFalse();

        assertThat(contextService.events()).endsWith("Patient-open " + FIRST_CARD, "Patient-close " + FIRST_CARD);
    }

    @Test
    @DisplayName("should send no close for a patient the service refused to open")
    void shouldSendNoClose_whenOpenIsRefused() {
        contextService.refuse("Patient-open");

        assertThat(start(FIRST).ready()).isFalse();

        assertThat(contextService.events()).containsExactly("Patient-open " + FIRST_CARD);
    }

    @Test
    @DisplayName("should close the earlier patient before the next one is opened")
    void shouldCloseEarlierPatient_whenAnotherStepStarts() {
        assertThat(start(FIRST).ready()).isTrue();
        assertThat(contextService.events()).containsExactly("Patient-open " + FIRST_CARD, "OH.consentTargetChange");

        assertThat(start(SECOND).ready()).isTrue();

        assertThat(contextService.events()).endsWith("Patient-close " + FIRST_CARD, "Patient-open " + SECOND_CARD,
                "OH.consentTargetChange");
    }

    @Test
    @DisplayName("should close the patient an eConsult launch left open")
    void shouldCloseLaunchedPatient_whenConsentStepStarts() {
        contextService.service().patientOpen(ContextServiceHarness.scope("_ereferral"), ContextServiceHarness.TOPIC,
                FIRST, 1001, CmsAttempts.STANDARD);

        assertThat(start(SECOND).ready()).isTrue();

        assertThat(contextService.events()).startsWith("Patient-open " + FIRST_CARD, "Patient-close " + FIRST_CARD,
                "Patient-open " + SECOND_CARD);
    }

    @Test
    @DisplayName("should not clear another patient's context when an old viewlet window ends late")
    void shouldSendNoClose_whenPatientHasBeenReplaced() {
        start(FIRST);
        start(SECOND);
        contextService.restart();

        DhdrConsentCodes.FinalOutcome late = coordinator.completeFhirPcoiSession(scope(), ContextServiceHarness.TOPIC,
                FIRST, 1001, DhdrConsentCodes.Ending.WINDOW_LEFT, null, null, null, 0);

        assertThat(late).isEqualTo(DhdrConsentCodes.FinalOutcome.WINDOW_LEFT);
        assertThat(contextService.events()).isEmpty();
    }

    @Test
    @DisplayName("should not send a close for the target patient when closing the earlier patient stopped the switch")
    void shouldNotCloseTargetPatient_whenSwitchStoppedBeforeOpeningIt() {
        assertThat(start(FIRST).ready()).isTrue();
        contextService.restart();
        contextService.silence("Patient-close");

        assertThat(start(SECOND).ready()).isFalse();

        assertThat(contextService.events()).allSatisfy(event -> assertThat(event).doesNotContain(SECOND_CARD));
    }

    @Test
    @DisplayName("should preserve the original failure when scoped cleanup patientClose also throws")
    void shouldPreserveOriginalException_whenCleanupPatientCloseThrows() {
        io.github.carlos_emr.carlos.integration.cms.service.ContextManagementService mockCms =
                mock(io.github.carlos_emr.carlos.integration.cms.service.ContextManagementService.class);
        io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult ackUser =
                io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult.notNeeded(
                        "OH.userLogin", ContextServiceHarness.TOPIC);
        io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult ackOpen =
                new io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult(
                        "Patient-open", io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult.Outcome.ACKNOWLEDGED,
                        200, null, null, List.of(), ContextServiceHarness.TOPIC, 1, "evt-open", null, List.of());
        io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult ackTarget =
                new io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult(
                        "OH.consentTargetChange",
                        io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult.Outcome.ACKNOWLEDGED,
                        200, null, null, List.of(), ContextServiceHarness.TOPIC, 1, "evt-target", null, List.of());
        when(mockCms.establishUserContext(any(), any())).thenReturn(ackUser);
        when(mockCms.switchPatient(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(ackOpen);
        when(mockCms.consentTargetChange(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(ackTarget);
        when(mockCms.patientClose(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), any()))
                .thenThrow(new IllegalStateException("FAKE cleanup failure"));
        doThrow(new IllegalStateException("FAKE database failure")).when(auditLog).updateConsentOverride(any());

        PcoiFramePolicyResolver framePolicy = mock(PcoiFramePolicyResolver.class);
        when(framePolicy.frameOrigins()).thenReturn(List.of("https://viewlet.example.test"));
        OlisConsentOverrideCoordinator isolated = new OlisConsentOverrideCoordinator(
                mockCms, framePolicy, launchResolver, new PcoiViewletMessageParser(), auditLog);
        OlisConsentOverrideLog decision = isolated.recordPcoiDecision("999998", 1001,
                PcoiConsentCodes.BlockType.TEST_REQUEST_320, PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS,
                "FAKE reason", 100L);

        assertThatThrownBy(() -> isolated.initiateFhirPcoiOverride(
                scope(), ContextServiceHarness.user(), FIRST, decision, new OlisConfig(), OneIdLaunchParameters.EMPTY))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("FAKE database failure");

        org.mockito.Mockito.verify(mockCms).patientClose(
                any(), org.mockito.ArgumentMatchers.eq(ContextServiceHarness.TOPIC),
                org.mockito.ArgumentMatchers.eq(FIRST), org.mockito.ArgumentMatchers.eq(1001), any());
        org.mockito.Mockito.verify(mockCms, org.mockito.Mockito.never()).closeOpenPatient(any(), any(), any());
    }

    private OlisConsentOverrideCoordinator.PcoiSessionLaunchResult start(CmsPatientContext patient) {
        OlisConsentOverrideLog decision = coordinator.recordPcoiDecision("999998", patient == FIRST ? 1001 : 1002,
                PcoiConsentCodes.BlockType.TEST_REQUEST_320, PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS,
                "FAKE reason", 100L);
        return coordinator.initiateFhirPcoiOverride(scope(), ContextServiceHarness.user(), patient, decision,
                new OlisConfig(), OneIdLaunchParameters.EMPTY);
    }

    private static CmsCallScope scope() {
        return ContextServiceHarness.scope("_lab");
    }
}
