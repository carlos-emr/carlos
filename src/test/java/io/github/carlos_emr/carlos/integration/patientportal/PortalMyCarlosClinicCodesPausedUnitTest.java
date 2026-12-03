/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalStateTestSupport.Fixture;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;

/**
 * The clinic-wide wrong-code cap as a setting, and the notice staff see while it holds (Ben's decision 2,
 * 3 Dec 2026, on #5410): the patient's Portal page reports {@code clinicCodesPaused} when the clinic's wrong
 * codes over the last day reach the configured cap, or when the setting is invalid (the code job then issues
 * and accepts no code), and the code job reads the setting before it does anything. The count itself is SQL
 * ({@link PortalMyCarlosCodeGuessLimit#wrongCodesInClinicSince}); it is stubbed here and no test runs it
 * against MariaDB yet.
 *
 * @since 2026-12-03
 */
@DisplayName("Device code limit: clinic cap setting and the staff notice")
@Tag("unit")
class PortalMyCarlosClinicCodesPausedUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-03T20:00:00Z");

    /** Approval-state transactions that just run the work, so the stubbed count is reached. */
    @SuppressWarnings("unchecked")
    private static PortalMyCarlosDeviceApprovalTransactions inline() {
        var transactions = mock(PortalMyCarlosDeviceApprovalTransactions.class);
        when(transactions.withApprovalState(any())).thenAnswer(a -> ((Supplier<Object>) a.getArgument(0)).get());
        return transactions;
    }

    private static PortalMyCarlosStaffApprovalService staff(Fixture f, Supplier<PortalMyCarlosDeviceApprovalService.Current> current,
            IntSupplier cap) {
        return new PortalMyCarlosStaffApprovalService(inline(), f.owner.factory, f.security, mock(PropertyDao.class),
                current, (source, transactional) -> f.service,
                ignored -> { throw new AssertionError("reading the panel never calls the portal"); },
                Clock.fixed(NOW, ZoneOffset.UTC), cap);
    }

    /** The clinic's wrong codes over the day, as the count query would answer. */
    private static MockedConstruction<PortalMyCarlosCodeGuessLimit> wrongCodesInClinic(long count) {
        return mockConstruction(PortalMyCarlosCodeGuessLimit.class, (mock, context) ->
                when(mock.wrongCodesInClinicSince(anyString(), any())).thenReturn(count));
    }

    @Test
    @DisplayName("should tell staff codes are paused once the clinic's wrong codes reach the configured cap")
    void shouldReportCodesPaused_whenTheClinicCountReachesTheCap() throws Exception {
        var f = new Fixture();
        try (var limit = wrongCodesInClinic(150)) {
            var state = staff(f, () -> f.current, () -> 150).read(f.session, 1);

            assertThat(state.clinicCodesPaused()).isTrue();
            // The count is the clinic's over the 24 hours before now: no patient in it.
            verify(limit.constructed().get(0)).wrongCodesInClinicSince(eq(f.current.clinic),
                    eq(PortalMyCarlosCodeGuessLimit.windowStart(NOW)));
        }
    }

    @Test
    @DisplayName("should not show the notice below the configured cap, even above the default of 100")
    void shouldNotReportCodesPaused_whenTheCountIsBelowARaisedCap() throws Exception {
        var f = new Fixture();
        try (var limit = wrongCodesInClinic(149)) {
            assertThat(staff(f, () -> f.current, () -> 150).read(f.session, 1).clinicCodesPaused()).isFalse();
        }
        try (var limit = wrongCodesInClinic(0)) {
            assertThat(staff(f, () -> f.current, () -> 100).read(f.session, 1).clinicCodesPaused()).isFalse();
        }
    }

    @Test
    @DisplayName("should show the notice, without counting, when the cap setting is invalid")
    void shouldReportCodesPaused_whenTheCapSettingIsInvalid() throws Exception {
        var f = new Fixture();
        try (var limit = wrongCodesInClinic(0)) {
            var state = staff(f, () -> f.current, () -> PortalMyCarlosCodeGuessLimit.clinicCap(key -> "5000")).read(f.session, 1);

            assertThat(state.clinicCodesPaused()).isTrue();
            assertThat(limit.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should close the job's codes at the configured cap, not at the default of 100")
    void shouldCloseClinicCodes_atTheConfiguredCapInTheJobCheck() throws Exception {
        var f = new Fixture();
        // The cap the job passes in is the one that counts; the supplier is not consulted here.
        var service = staff(f, () -> f.current, () -> { throw new AssertionError("the job passes its cap in"); });
        try (var limit = wrongCodesInClinic(20)) {
            assertThat(service.tooManyWrongCodesInClinic(f.current, 20)).isTrue();
            assertThat(service.tooManyWrongCodesInClinic(f.current, 21)).isFalse();
        }
        try (var limit = wrongCodesInClinic(150)) {
            assertThat(service.tooManyWrongCodesInClinic(f.current, 300)).isFalse();
            assertThat(service.tooManyWrongCodesInClinic(f.current, PortalMyCarlosCodeGuessLimit.MIN_CLINIC_CAP)).isTrue();
        }
    }

    @Test
    @DisplayName("should still show the panel, without the notice, when the clinic count cannot be read")
    void shouldNotFailThePanel_whenTheClinicCountFails() throws Exception {
        var f = new Fixture();
        try (var limit = mockConstruction(PortalMyCarlosCodeGuessLimit.class, (mock, context) ->
                when(mock.wrongCodesInClinicSince(anyString(), any())).thenThrow(new IllegalStateException("FAKE lock timeout")))) {
            var state = staff(f, () -> f.current, () -> 100).read(f.session, 1);

            assertThat(state.clinicCodesPaused()).isFalse();
            assertThat(limit.constructed()).hasSize(1);
        }
    }

    @Test
    @DisplayName("should keep the staff read refused for a user without the device privilege, before any count")
    void shouldRefuseTheRead_whenStaffMayNotSeeDevices() throws Exception {
        var f = new Fixture();
        f.patientAccess = false;
        try (var limit = wrongCodesInClinic(500)) {
            assertThatThrownBy(() -> staff(f, () -> f.current, () -> 100).read(f.session, 1))
                    .isInstanceOf(SecurityException.class);
            assertThat(limit.constructed()).isEmpty();
        }
    }

    @Test
    @DisplayName("should stop the code job before it reads its configuration when the cap setting is invalid")
    void shouldStopTheCodeJobFirst_whenTheCapSettingIsInvalid() throws Exception {
        var f = new Fixture();
        var reads = new AtomicInteger();
        var service = staff(f, () -> { reads.incrementAndGet(); return f.current; },
                () -> PortalMyCarlosCodeGuessLimit.clinicCap(key -> "abc"));

        assertThatThrownBy(() -> service.syncCodes(null, PortalMyCarlosApprovalPolicy.CODE,
                mock(PortalMyCarlosStaffApprovalService.CodeMail.class)))
                .isInstanceOf(PatientPortalConfigurationException.class)
                .hasMessageContaining(PortalMyCarlosCodeGuessLimit.CLINIC_CAP_PROPERTY);
        assertThat(reads).hasValue(0);
    }
}
