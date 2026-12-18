/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalStateTestSupport.bytes;
import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalStateTestSupport.compact;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalStateTestSupport.Fixture;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

/**
 * Re-enrolment (issue #6475 item 7.4) through the real approval core over the shared FAKE contract
 * fixture: a patient whose devices are all gone gets a new one by emailed code or by staff, on the
 * binding they already have, and a patient who still has a device that can receive does not.
 */
@Tag("unit")
class PortalMyCarlosReenrolmentUnitTest {

    /** The two reads the core makes that need a database, answered from the fixture's rows. */
    private static final class Reads implements AutoCloseable {
        final AtomicBoolean fenced = new AtomicBoolean();
        final MockedConstruction<PortalMyCarlosReenrolmentDao> keys;
        final MockedConstruction<PortalMyCarlosDeliveryOutboxDao> delivery;

        Reads(Fixture f) {
            keys = mockConstruction(PortalMyCarlosReenrolmentDao.class, (mock, context) ->
                    when(mock.currentKeyIdsForUpdate(anyLong())).thenAnswer(a -> f.deviceRows.values().stream()
                            .filter(d -> d.bindingId() == (Long) a.getArgument(0) && d.current())
                            .map(PortalMyCarlosAcceptedDevice::kid).toList()));
            delivery = mockConstruction(PortalMyCarlosDeliveryOutboxDao.class, (mock, context) ->
                    when(mock.deviceFenced(anyString(), anyString())).thenAnswer(a -> fenced.get()));
        }

        @Override
        public void close() {
            keys.close();
            delivery.close();
        }
    }

    /** A patient bound to one FAKE device whose key is returned; the candidate to re-enrol is the fixture's "first" key. */
    private static String boundTo(Fixture f) throws Exception {
        f.seedPredecessor();
        String kid = f.deviceRows.keySet().iterator().next();
        f.nextChallenge = bytes(f.first.path("challenge").path("claims").path("challenge_id").asText());
        return kid;
    }

    private static PortalMyCarlosDeviceApprovalChallenge codeChallenge(Fixture f) {
        return f.service.createOrReadExactChallenge(1, compact(f.first, "intent"), true);
    }

    /** Answers {@code mycarlos.reenrolment.allow_code_only} with {@code value} on this thread only; others read as usual. */
    private static MockedStatic<PatientPortalSettings> codeOnly(String value) {
        var settings = mockStatic(PatientPortalSettings.class, CALLS_REAL_METHODS);
        settings.when(() -> PatientPortalSettings.rawProperty(PortalMyCarlosReenrolmentLimit.ALLOW_CODE_ONLY_PROPERTY))
                .thenReturn(value);
        return settings;
    }

    private static String refusal(Runnable work) {
        return assertThrows(PortalMyCarlosDeviceApprovalService.Refusal.class, work::run).code;
    }

    @Test
    void shouldMakeCodeChallengeOnTheExistingBinding_whenTheOnlyDeviceWasRemoved() throws Exception {
        var f = new Fixture();
        String old = boundTo(f);
        f.service.removeFromStaff(f.session, 1, old, "in_person");
        try (var reads = new Reads(f)) {
            var row = codeChallenge(f);
            assertEquals("code", row.kind());
            assertEquals(f.binding.id(), row.bindingId());
            assertNull(row.predecessorId());
            assertNull(row.predecessorKid());
        }
    }

    @Test
    void shouldMakeStaffFirstChallenge_whenStaffAsksAndNoDeviceCanReceive() throws Exception {
        var f = new Fixture();
        String old = boundTo(f);
        f.service.removeFromStaff(f.session, 1, old, "in_person");
        try (var reads = new Reads(f)) {
            var row = f.service.createOrReadExactChallenge(1, compact(f.first, "intent"));
            assertEquals("staff_first", row.kind());
            assertEquals(f.binding.id(), row.bindingId());
        }
    }

    @Test
    void shouldCountAFencedDeviceAsGone_whenThePatientRemovedItInThePortal() throws Exception {
        var f = new Fixture();
        boundTo(f);
        try (var reads = new Reads(f)) {
            reads.fenced.set(true);
            assertEquals("code", codeChallenge(f).kind());
        }
    }

    @Test
    void shouldReplayAReenrolment_whenOnlyThePortalFenceRecordsTheRootRemoval() throws Exception {
        var f = new Fixture();
        String root = boundTo(f);
        try (var reads = new Reads(f); var allowed = codeOnly("true")) {
            reads.fenced.set(true);
            var row = codeChallenge(f);
            var first = f.service.acceptFromCode(1, row.challengeId(), challenge -> true);
            assertTrue(first.reenrolled());
            assertTrue(f.deviceRows.get(root).current());
            var replay = f.service.acceptFromCode(1, row.challengeId(), challenge -> true);
            assertTrue(replay.historical());
            assertEquals(first.device(), replay.device());
            assertEquals(1, f.audits.size());
        }
    }

    @Test
    void shouldRefuseStaffRequired_whenADeviceCanStillReceive() throws Exception {
        var f = new Fixture();
        boundTo(f);
        try (var reads = new Reads(f)) {
            assertEquals("staff_required", refusal(() -> codeChallenge(f)));
            assertEquals("staff_required", refusal(() -> f.service.createOrReadExactChallenge(1, compact(f.first, "intent"))));
            assertEquals(1, f.deviceRows.size());
        }
    }

    @Test
    void shouldAcceptByCodeOnTheExistingBinding_withoutANewBindingOrANewRoot() throws Exception {
        var f = new Fixture();
        String old = boundTo(f);
        var before = f.binding;
        f.service.removeFromStaff(f.session, 1, old, "in_person");
        f.audits.clear();
        try (var reads = new Reads(f); var allowed = codeOnly("true")) {
            var row = codeChallenge(f);
            var decision = f.service.acceptFromCode(1, row.challengeId(), challenge -> true);
            assertFalse(decision.historical());
            assertTrue(decision.reenrolled());
            var device = decision.device();
            assertEquals("code", device.kind());
            assertEquals(before.id(), device.bindingId());
            assertNull(device.predecessorId());
            assertNull(device.providerNo());
            // The binding is the one made for the first device: same row, same root key.
            assertSame(before, f.binding);
            assertEquals(old, f.binding.rootKid());
            assertNotEquals(old, device.kid());
            assertEquals(2, f.deviceRows.size());
            assertTrue(f.deviceRows.get(old).removedAt() != null);
            assertEquals(List.of("reenrolled"), f.audits.stream().map(PortalMyCarlosDeviceApprovalService.Audit::operation).toList());
        }
    }

    @Test
    void shouldRefuseACodeAloneForAReenrolment_byDefault() throws Exception {
        var f = new Fixture();
        String old = boundTo(f);
        f.service.removeFromStaff(f.session, 1, old, "in_person");
        f.audits.clear();
        try (var reads = new Reads(f); var unset = codeOnly(null)) {
            var row = codeChallenge(f);
            assertEquals("staff_required", refusal(() -> f.service.acceptFromCode(1, row.challengeId(), challenge -> true)));
            assertEquals(1, f.deviceRows.size());
            assertTrue(f.audits.isEmpty());
        }
    }

    @Test
    void shouldAcceptFromStaff_afterAReenrolmentCodeMatchedUnderTheStaffStep() throws Exception {
        var f = new Fixture();
        String old = boundTo(f);
        var before = f.binding;
        f.service.removeFromStaff(f.session, 1, old, "in_person");
        f.audits.clear();
        try (var reads = new Reads(f); var unset = codeOnly(null)) {
            var row = codeChallenge(f);
            String fingerprint = java.util.HexFormat.of().formatHex(PortalMyCarlosDeviceApprovalCodec.exact32(row.candidateKid()));
            // The code matched under code_and_staff (the policy the job stores for a re-enrolment): staff finish it.
            var decision = f.service.acceptFirstFromStaff(f.session, 1, row.challengeId(), row.challengeHash(), fingerprint,
                    challenge -> true);
            assertTrue(decision.reenrolled());
            assertEquals(before.id(), decision.device().bindingId());
            assertEquals(List.of("reenrolled"), f.audits.stream().map(PortalMyCarlosDeviceApprovalService.Audit::operation).toList());
        }
    }

    @Test
    void shouldStoreAReenrolmentCodeUnderTheStaffStep_unlessCodeOnlyIsAllowed() {
        var code = PortalMyCarlosApprovalPolicy.CODE;
        var both = PortalMyCarlosApprovalPolicy.CODE_AND_STAFF;
        assertEquals(both, PortalMyCarlosReenrolmentLimit.codePolicy(code, true, false));
        assertEquals(code, PortalMyCarlosReenrolmentLimit.codePolicy(code, true, true));
        // First devices keep the clinic's policy.
        assertEquals(code, PortalMyCarlosReenrolmentLimit.codePolicy(code, false, false));
        assertEquals(both, PortalMyCarlosReenrolmentLimit.codePolicy(both, true, true));
        assertFalse(PortalMyCarlosReenrolmentLimit.codeOnlyAllowed(key -> null));
        assertFalse(PortalMyCarlosReenrolmentLimit.codeOnlyAllowed(key -> "yes"));
        assertFalse(PortalMyCarlosReenrolmentLimit.codeOnlyAllowed(key -> "TRUE"));
        assertTrue(PortalMyCarlosReenrolmentLimit.codeOnlyAllowed(key -> " true "));
    }

    @Test
    void shouldAcceptFromStaffOnTheExistingBinding_whenStaffChallengeCameFirst() throws Exception {
        var f = new Fixture();
        String old = boundTo(f);
        var before = f.binding;
        f.service.removeFromStaff(f.session, 1, old, "in_person");
        f.audits.clear();
        try (var reads = new Reads(f)) {
            var row = f.service.createOrReadExactChallenge(1, compact(f.first, "intent"));
            var decision = f.acceptFirst(row);
            assertTrue(decision.reenrolled());
            assertEquals("staff_first", decision.device().kind());
            assertEquals(before.id(), decision.device().bindingId());
            assertEquals("in_person_device_comparison", decision.device().staffMethod());
            assertSame(before, f.binding);
            assertEquals(old, f.binding.rootKid());
            assertEquals(List.of("reenrolled"), f.audits.stream().map(PortalMyCarlosDeviceApprovalService.Audit::operation).toList());
        }
    }

    @Test
    void shouldKeepTheFirstDeviceAudit_whenItIsNotAReenrolment() throws Exception {
        var f = new Fixture();
        var row = codeChallenge(f);
        assertFalse(f.service.acceptFromCode(1, row.challengeId(), challenge -> true).reenrolled());
        assertEquals(List.of("accepted"), f.audits.stream().map(PortalMyCarlosDeviceApprovalService.Audit::operation).toList());
    }

    @Test
    void shouldRefuseTheLateCandidate_whenADeviceCanReceiveAgainBeforeAcceptance() throws Exception {
        var f = new Fixture();
        boundTo(f);
        try (var reads = new Reads(f)) {
            // The patient's only device is fenced (removed in the portal) when the code is made ...
            reads.fenced.set(true);
            var row = codeChallenge(f);
            // ... and can receive again before the code is accepted.
            reads.fenced.set(false);
            assertEquals("staff_required", refusal(() -> f.service.acceptFromCode(1, row.challengeId(), challenge -> true)));
            assertFalse(f.deviceRows.containsKey(row.candidateKid()));
            assertEquals(1, f.deviceRows.size());
        }
    }

    @Test
    void shouldRefuseAChallengeMadeBeforeTheBindingExisted_whenThePatientIsBoundBeforeAcceptance() throws Exception {
        var f = new Fixture();
        // A first-device challenge exists (no binding yet) ...
        var row = codeChallenge(f);
        assertNull(row.bindingId());
        // ... and the patient is bound another way before it is accepted: it is not a re-enrolment.
        f.seedPredecessor();
        assertEquals("staff_required", refusal(() -> f.service.acceptFromCode(1, row.challengeId(), challenge -> true)));
        assertEquals(1, f.deviceRows.size());
    }

    @Test
    void shouldReturnTheSavedDecision_whenAReenrolmentIsAcceptedAgain() throws Exception {
        var f = new Fixture();
        String old = boundTo(f);
        f.service.removeFromStaff(f.session, 1, old, "in_person");
        try (var reads = new Reads(f); var allowed = codeOnly("true")) {
            var row = codeChallenge(f);
            var first = f.service.acceptFromCode(1, row.challengeId(), challenge -> true);
            f.audits.clear();
            int signs = f.signs.get();
            var again = f.service.acceptFromCode(1, row.challengeId(), challenge -> true);
            assertTrue(again.historical());
            // A replay is not a second re-enrolment: no second audit row from the code job.
            assertTrue(first.reenrolled());
            assertFalse(again.reenrolled());
            assertEquals(first.device(), again.device());
            assertEquals(signs, f.signs.get());
            assertTrue(f.audits.isEmpty());
        }
    }

    @Test
    void shouldReadTheSameChallengeBack_whenTheRequestIsRepeatedAfterRemoval() throws Exception {
        var f = new Fixture();
        String old = boundTo(f);
        f.service.removeFromStaff(f.session, 1, old, "in_person");
        try (var reads = new Reads(f)) {
            var row = codeChallenge(f);
            assertEquals(row, codeChallenge(f));
            verify(reads.keys.constructed().get(0), org.mockito.Mockito.atLeastOnce()).currentKeyIdsForUpdate(f.binding.id());
        }
    }

    @Test
    void shouldLeaveTheRequestForStaff_whenACodeReenrolmentWasUsedLately() {
        assertEquals(PortalMyCarlosReenrolmentLimit.REASON, PortalMyCarlosStaffApprovalService.staffFallback(
                PortalMyCarlosApprovalPolicy.CODE, () -> false, () -> false, () -> false, () -> true, () -> "no mail"));
        // The guess limits are older reasons and win; the mail lookup is only made after this one.
        assertEquals(PortalMyCarlosCodeGuessLimit.REASON, PortalMyCarlosStaffApprovalService.staffFallback(
                PortalMyCarlosApprovalPolicy.CODE, () -> false, () -> true, () -> false, () -> true, () -> "no mail"));
        assertEquals(PortalMyCarlosStaffApprovalService.STAFF_ONLY, PortalMyCarlosStaffApprovalService.staffFallback(
                PortalMyCarlosApprovalPolicy.STAFF_ONLY, () -> false, () -> false, () -> false, () -> true, () -> null));
        // Without it, a patient who may have a code goes on to the mail lookup, as before.
        assertNull(PortalMyCarlosStaffApprovalService.staffFallback(
                PortalMyCarlosApprovalPolicy.CODE, () -> false, () -> false, () -> false, () -> false, () -> null));
        assertNull(PortalMyCarlosStaffApprovalService.staffFallback(
                PortalMyCarlosApprovalPolicy.CODE_AND_STAFF, () -> false, () -> false, () -> false, () -> null));
    }

    @Test
    void shouldCloseTheEmailedRoute_afterOneCodeReenrolmentInThirtyDays() {
        assertFalse(PortalMyCarlosReenrolmentLimit.reached(0));
        assertTrue(PortalMyCarlosReenrolmentLimit.reached(1));
        assertTrue(PortalMyCarlosReenrolmentLimit.reached(5));
        var now = Instant.parse("2026-12-03T12:00:00Z");
        assertEquals(Instant.parse("2026-11-03T12:00:00Z"), PortalMyCarlosReenrolmentLimit.windowStart(now));
    }
}
