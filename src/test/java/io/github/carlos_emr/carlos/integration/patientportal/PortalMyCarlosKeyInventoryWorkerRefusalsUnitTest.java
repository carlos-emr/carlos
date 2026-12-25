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
package io.github.carlos_emr.carlos.integration.patientportal;

import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosKeyTestFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The refusals of {@link PortalMyCarlosKeyInventoryWorker} on the write and claim side, driven
 * through the inventory service (which owns the transaction these methods require).
 *
 * <p>Every case here asserts that a refusal leaves the stored property untouched. One branch of
 * the worker cannot be reached with any value the surrounding types allow and so has no test: a
 * {@code null} key list or {@code null} element in a publish result (the record copies its list
 * with {@code List.copyOf}, which refuses both). The stored-size cap on a write is reachable: the
 * catalogue is capped at 32,768 bytes, but the publication target puts no bound on the length of
 * its host, and the host is written into the stored record, so a very long host takes the record
 * past its 40,960-byte cap.
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosKeyInventoryWorkerRefusalsUnitTest extends CarlosUnitTestBase {
    private static final String INVALID = "persisted clinic public key catalogue is invalid";
    private static final String CHANGED = "clinic public key catalogue generation changed";
    private static final PortalMyCarlosPublicationState.Target OTHER_CLINIC_TARGET =
            new PortalMyCarlosPublicationState.Target("other-clinic", TARGET_A.endpoint());

    private PropertyDao properties;
    private AtomicReference<Property> persisted;
    private PortalMyCarlosKeyInventoryService service;

    @BeforeEach
    void setUp() {
        properties = mock(PropertyDao.class);
        persisted = new AtomicReference<>();
        when(properties.findByName(PortalMyCarlosKeyInventoryService.PROPERTY_NAME))
                .thenAnswer(ignored -> rows());
        when(properties.findByNameForUpdate(PortalMyCarlosKeyInventoryService.PROPERTY_NAME))
                .thenAnswer(ignored -> rows());
        doAnswer(invocation -> {
            persisted.set(invocation.getArgument(0));
            return null;
        }).when(properties).persist(any(Property.class));
        doAnswer(invocation -> {
            persisted.set(invocation.getArgument(0));
            return null;
        }).when(properties).merge(any(Property.class));
        service = PortalMyCarlosInventoryTestSupport.service(properties, mock(ProviderLabRoutingDao.class));
    }

    private List<Property> rows() {
        var result = new ArrayList<Property>();
        if (persisted.get() != null) {
            result.add(persisted.get());
        }
        return result;
    }

    private PortalMyCarlosKeyInventory initial() {
        return service.provision(CLINIC, 0, List.of(FIRST), (old, next) -> {});
    }

    private PortalMyCarlosPublicationState.Claim claimed() {
        initial();
        var claim = service.claim(TARGET_A, TOKEN_A, NOW, Duration.ofMinutes(2)).orElseThrow();
        clearInvocations(properties);
        return claim;
    }

    private void assertNothingWritten() {
        verify(properties, never()).persist(any(Property.class));
        verify(properties, never()).merge(any(Property.class));
    }

    @Test
    void shouldRefuseToProvisionAnotherClinic_andLeaveTheStoredValueAlone() {
        initial();
        String before = persisted.get().getValue();
        clearInvocations(properties);
        AtomicInteger validations = new AtomicInteger();

        assertThatThrownBy(() -> service.provision("other-clinic", 1, List.of(FIRST), (old, next) -> validations.incrementAndGet()))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(INVALID);

        assertThat(validations).hasValue(0);
        assertThat(persisted.get().getValue()).isEqualTo(before);
        assertNothingWritten();
    }

    @Test
    void shouldRefuseAFirstInsertion_whenTheExpectedGenerationIsNotZero() {
        AtomicInteger preparations = new AtomicInteger();

        assertThatThrownBy(() -> service.provisionPrepared(CLINIC, 1, old -> {
            preparations.incrementAndGet();
            return List.of(FIRST);
        }, (old, next) -> {})).isInstanceOf(PortalMyCarlosKeyGenerationChangedException.class).hasMessage(CHANGED);

        assertThat(preparations).hasValue(0);
        assertThat(persisted.get()).isNull();
        assertNothingWritten();
    }

    @Test
    void shouldRefuseAClaimForAnotherClinicsTarget_andWriteNothing() {
        initial();
        String before = persisted.get().getValue();
        clearInvocations(properties);

        assertThatThrownBy(() -> service.claim(OTHER_CLINIC_TARGET, TOKEN_A, NOW, Duration.ofMinutes(2)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(INVALID);

        assertThat(persisted.get().getValue()).isEqualTo(before);
        assertNothingWritten();
    }

    @Test
    void shouldRefuseAClaim_whenTheTargetHostTakesTheStoredValueOverItsCap() {
        initial();
        String before = persisted.get().getValue();
        clearInvocations(properties);
        var hugeHost = target("a".repeat(41_000));

        assertThatThrownBy(() -> service.claim(hugeHost, TOKEN_A, NOW, Duration.ofMinutes(2)))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(INVALID);

        assertThat(persisted.get().getValue()).isEqualTo(before);
        assertNothingWritten();
    }

    @Test
    void shouldClaim_whenTheTargetHostIsLongButTheStoredValueStillFits() {
        initial();
        clearInvocations(properties);
        var longHost = target("a".repeat(2_000));

        var claim = service.claim(longHost, TOKEN_A, NOW, Duration.ofMinutes(2));

        assertThat(claim).isPresent();
        assertThat(persisted.get().getValue()).contains(longHost.endpoint().toASCIIString());
    }

    @Test
    void shouldAnswerNothingForAClaimOrReply_whenTheEffectiveTargetIsGone() {
        var claim = claimed();
        String before = persisted.get().getValue();

        assertThat(service.claimCurrent(() -> null, TOKEN_B, () -> NOW.plusSeconds(200), Duration.ofMinutes(2))).isEmpty();
        assertThat(service.acknowledgeCurrent(claim, () -> null, acknowledgement(claim), () -> NOW.plusSeconds(1))).isFalse();
        assertThat(service.failedCurrent(claim, () -> null, () -> NOW.plusSeconds(1), Duration.ofSeconds(30))).isFalse();

        assertThat(persisted.get().getValue()).isEqualTo(before);
        assertNothingWritten();
        assertThat(service.acknowledge(claim, TARGET_A, acknowledgement(claim), NOW.plusSeconds(2))).isTrue();
    }

    @Test
    void shouldNotAcknowledgeOrFailAClaim_whenTheEffectiveTargetBelongsToAnotherClinic() {
        var claim = claimed();
        String before = persisted.get().getValue();

        assertThat(service.acknowledge(claim, OTHER_CLINIC_TARGET, acknowledgement(claim), NOW.plusSeconds(1))).isFalse();
        assertThat(service.failed(claim, OTHER_CLINIC_TARGET, NOW.plusSeconds(1), Duration.ofSeconds(30))).isFalse();

        assertThat(persisted.get().getValue()).isEqualTo(before);
        assertNothingWritten();
    }

    @Test
    void shouldNotInferACatalogue_whenNothingIsStored() {
        var claim = new PortalMyCarlosPublicationState.Claim(catalogue(), TARGET_A, TOKEN_A, NOW.plusSeconds(120), 0);

        assertThat(service.claim(TARGET_A, TOKEN_A, NOW, Duration.ofMinutes(2))).isEmpty();
        assertThat(service.acknowledge(claim, TARGET_A, acknowledgement(claim), NOW.plusSeconds(1))).isFalse();
        assertThat(service.failed(claim, TARGET_A, NOW.plusSeconds(1), Duration.ofSeconds(30))).isFalse();

        assertThat(persisted.get()).isNull();
        assertNothingWritten();
    }

    /** One row per branch of the worker's reply check that answers false. */
    static Stream<Arguments> refusedReplies() {
        return Stream.of(
                Arguments.of("replyIsNull", (UnaryOperator<PatientPortalClinicKeysPublishResult>) reply -> null),
                Arguments.of("replyNamesAnotherClinic", (UnaryOperator<PatientPortalClinicKeysPublishResult>)
                        reply -> new PatientPortalClinicKeysPublishResult("other-clinic", true, reply.keys())),
                Arguments.of("replyConfirmsNoKeys", (UnaryOperator<PatientPortalClinicKeysPublishResult>)
                        reply -> new PatientPortalClinicKeysPublishResult(CLINIC, true, List.of())),
                Arguments.of("replyConfirmsAnExtraKey", (UnaryOperator<PatientPortalClinicKeysPublishResult>)
                        reply -> new PatientPortalClinicKeysPublishResult(CLINIC, true,
                                List.of(reply.keys().getFirst(), reply.keys().getFirst()))),
                Arguments.of("replyConfirmsAnUnknownKey", (UnaryOperator<PatientPortalClinicKeysPublishResult>)
                        reply -> withKey(reply, key -> new PatientPortalClinicKeysPublishResult.Key(
                                "unknown-kid", key.status(), key.publishedAt(), key.revokedAt(), key.replacesKid()))),
                Arguments.of("replyChangesTheStatus", (UnaryOperator<PatientPortalClinicKeysPublishResult>)
                        reply -> withKey(reply, key -> new PatientPortalClinicKeysPublishResult.Key(
                                key.kid(), "revoked", key.publishedAt(), NOW, key.replacesKid()))),
                Arguments.of("replyChangesTheReplacedKey", (UnaryOperator<PatientPortalClinicKeysPublishResult>)
                        reply -> withKey(reply, key -> new PatientPortalClinicKeysPublishResult.Key(
                                key.kid(), key.status(), key.publishedAt(), key.revokedAt(), "some-other-kid"))),
                Arguments.of("replyHasNoPublicationTime", (UnaryOperator<PatientPortalClinicKeysPublishResult>)
                        reply -> withKey(reply, key -> new PatientPortalClinicKeysPublishResult.Key(
                                key.kid(), key.status(), null, key.revokedAt(), key.replacesKid()))),
                Arguments.of("replyRevokesAnActiveKeyWithoutChangingItsStatus",
                        (UnaryOperator<PatientPortalClinicKeysPublishResult>)
                        reply -> withKey(reply, key -> new PatientPortalClinicKeysPublishResult.Key(
                                key.kid(), key.status(), key.publishedAt(), NOW, key.replacesKid()))));
    }

    private static PatientPortalClinicKeysPublishResult withKey(
            PatientPortalClinicKeysPublishResult reply,
            UnaryOperator<PatientPortalClinicKeysPublishResult.Key> change) {
        return new PatientPortalClinicKeysPublishResult(
                reply.clinicId(), reply.changed(), List.of(change.apply(reply.keys().getFirst())));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedReplies")
    void shouldRefuseTheReply_withoutMarkingThePublicationAcknowledged(
            String name, UnaryOperator<PatientPortalClinicKeysPublishResult> change) {
        var claim = claimed();
        String before = persisted.get().getValue();

        assertThat(service.acknowledge(claim, TARGET_A, change.apply(acknowledgement(claim)), NOW.plusSeconds(1)))
                .isFalse();

        assertThat(service.isPublished(TARGET_A)).isFalse();
        assertThat(persisted.get().getValue()).isEqualTo(before);
        assertNothingWritten();
        // The refusal consumed nothing: the genuine reply is still accepted afterwards.
        assertThat(service.acknowledge(claim, TARGET_A, acknowledgement(claim), NOW.plusSeconds(2))).isTrue();
    }

    @Test
    void shouldRefuseAReplyConfirmingOneKeyTwice_whenTheInventoryHoldsTwo() {
        service.provision(CLINIC, 0, List.of(FIRST, SECOND), (old, next) -> {});
        var claim = service.claim(TARGET_A, TOKEN_A, NOW, Duration.ofMinutes(2)).orElseThrow();
        clearInvocations(properties);
        var genuine = acknowledgement(claim);
        var twice = new PatientPortalClinicKeysPublishResult(
                CLINIC, true, List.of(genuine.keys().getFirst(), genuine.keys().getFirst()));

        assertThat(service.acknowledge(claim, TARGET_A, twice, NOW.plusSeconds(1))).isFalse();

        assertThat(service.isPublished(TARGET_A)).isFalse();
        assertNothingWritten();
        assertThat(service.acknowledge(claim, TARGET_A, genuine, NOW.plusSeconds(2))).isTrue();
    }

    @Test
    void shouldRefuseAReplyWithoutARevocationTime_whenTheInventoryIsWhollyRevoked() {
        service.provision(CLINIC, 0, List.of(revoked(FIRST)), (old, next) -> {});
        var claim = service.claim(TARGET_A, TOKEN_A, NOW, Duration.ofMinutes(2)).orElseThrow();
        clearInvocations(properties);
        var genuine = acknowledgement(claim);
        var withoutRevocationTime = withKey(genuine, key -> new PatientPortalClinicKeysPublishResult.Key(
                key.kid(), key.status(), key.publishedAt(), null, key.replacesKid()));

        assertThat(service.acknowledge(claim, TARGET_A, withoutRevocationTime, NOW.plusSeconds(1))).isFalse();

        assertThat(service.isPublished(TARGET_A)).isFalse();
        assertNothingWritten();
        assertThat(service.acknowledge(claim, TARGET_A, genuine, NOW.plusSeconds(2))).isTrue();
    }
}
