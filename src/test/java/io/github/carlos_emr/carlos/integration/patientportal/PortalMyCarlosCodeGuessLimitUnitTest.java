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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The limits on wrong device codes (clinic code v1, mycarlos#141), per patient and clinic-wide, and the order in
 * which a first device is left for staff. The job around them runs against MariaDB in
 * {@code PortalMyCarlosDeviceCodeSyncMariaIntegrationTest}; the two SQL counts themselves
 * ({@code wrongCodesSince}, {@code wrongCodesInClinicSince}) are not yet run by any test.
 *
 * @since 2026-12-03
 */
@DisplayName("Device code limit: wrong codes over a day")
@Tag("unit")
class PortalMyCarlosCodeGuessLimitUnitTest {

    private static BooleanSupplier no(AtomicInteger counter) {
        return () -> { counter.incrementAndGet(); return false; };
    }

    private static BooleanSupplier yes(AtomicInteger counter) {
        return () -> { counter.incrementAndGet(); return true; };
    }

    private static Supplier<String> reach(AtomicInteger counter, String reason) {
        return () -> { counter.incrementAndGet(); return reason; };
    }

    @Test
    @DisplayName("should close a patient's codes at ten wrong codes and not before")
    void shouldBeReached_atTenWrongCodesAndNotAtNine() {
        assertThat(PortalMyCarlosCodeGuessLimit.MAX_WRONG_CODES).isEqualTo(10);
        assertThat(PortalMyCarlosCodeGuessLimit.reached(0)).isFalse();
        assertThat(PortalMyCarlosCodeGuessLimit.reached(9)).isFalse();
        assertThat(PortalMyCarlosCodeGuessLimit.reached(10)).isTrue();
        assertThat(PortalMyCarlosCodeGuessLimit.reached(11)).isTrue();
    }

    @Test
    @DisplayName("should close the clinic's codes at the clinic-wide cap and not before")
    void shouldBeClinicReached_atTheCapAndNotBelow() {
        for (int cap : new int[] {PortalMyCarlosCodeGuessLimit.DEFAULT_MAX_WRONG_CODES_PER_CLINIC,
                PortalMyCarlosCodeGuessLimit.MIN_CLINIC_CAP, PortalMyCarlosCodeGuessLimit.MAX_CLINIC_CAP}) {
            assertThat(cap).isGreaterThan(PortalMyCarlosCodeGuessLimit.MAX_WRONG_CODES);
            assertThat(PortalMyCarlosCodeGuessLimit.clinicReached(0, cap)).isFalse();
            assertThat(PortalMyCarlosCodeGuessLimit.clinicReached(cap - 1, cap)).isFalse();
            assertThat(PortalMyCarlosCodeGuessLimit.clinicReached(cap, cap)).isTrue();
            assertThat(PortalMyCarlosCodeGuessLimit.clinicReached(cap + 1, cap)).isTrue();
            // A patient at their own limit is not yet the clinic's, even at the lowest cap.
            assertThat(PortalMyCarlosCodeGuessLimit.clinicReached(PortalMyCarlosCodeGuessLimit.MAX_WRONG_CODES, cap)).isFalse();
        }
        assertThat(PortalMyCarlosCodeGuessLimit.DEFAULT_MAX_WRONG_CODES_PER_CLINIC).isEqualTo(100);
    }

    @Test
    @DisplayName("should use 100 when the clinic cap setting is unset or blank")
    void shouldUseTheDefaultCap_whenTheSettingIsUnsetOrBlank() {
        assertThat(PortalMyCarlosCodeGuessLimit.CLINIC_CAP_PROPERTY).isEqualTo("mycarlos.approval.clinic_wrong_code_cap");
        assertThat(PortalMyCarlosCodeGuessLimit.clinicCap(key -> null)).isEqualTo(100);
        assertThat(PortalMyCarlosCodeGuessLimit.clinicCap(key -> "")).isEqualTo(100);
        assertThat(PortalMyCarlosCodeGuessLimit.clinicCap(key -> "   ")).isEqualTo(100);
    }

    @Test
    @DisplayName("should read the clinic cap from its own setting, from 20 to 500 inclusive, trimmed")
    void shouldReadTheCap_fromItsOwnSettingWithinTheBounds() {
        assertThat(PortalMyCarlosCodeGuessLimit.MIN_CLINIC_CAP).isEqualTo(20);
        assertThat(PortalMyCarlosCodeGuessLimit.MAX_CLINIC_CAP).isEqualTo(500);
        assertThat(PortalMyCarlosCodeGuessLimit.clinicCap(key -> "20")).isEqualTo(20);
        assertThat(PortalMyCarlosCodeGuessLimit.clinicCap(key -> "500")).isEqualTo(500);
        assertThat(PortalMyCarlosCodeGuessLimit.clinicCap(key -> " 250 ")).isEqualTo(250);
        // Only its own key is asked for.
        assertThat(PortalMyCarlosCodeGuessLimit.clinicCap(
                key -> PortalMyCarlosCodeGuessLimit.CLINIC_CAP_PROPERTY.equals(key) ? "300" : "20")).isEqualTo(300);
    }

    @Test
    @DisplayName("should refuse a clinic cap that is out of range or not a whole number, naming the setting")
    void shouldRefuseTheCap_whenOutOfRangeOrNotAWholeNumber() {
        for (String bad : new String[] {"19", "0", "501", "9999", "-100", "+100", "1e2", "100.0", "100 0", "abc",
                "99999999999", "١٠٠"}) {
            assertThatThrownBy(() -> PortalMyCarlosCodeGuessLimit.clinicCap(key -> bad))
                    .as(bad)
                    .isInstanceOf(PatientPortalConfigurationException.class)
                    .hasMessage("mycarlos.approval.clinic_wrong_code_cap must be a whole number from 20 to 500");
        }
    }

    @Test
    @DisplayName("should take a matching code as right only when no limit is reached, and audit a right one a limit turned away")
    void shouldGiveADistinctVerdict_forARightCodeTurnedAwayByALimit() {
        var right = PortalMyCarlosCodeGuessLimit.Verdict.RIGHT;
        var wrong = PortalMyCarlosCodeGuessLimit.Verdict.WRONG;
        var turnedAway = PortalMyCarlosCodeGuessLimit.Verdict.RIGHT_BUT_LIMITED;

        assertThat(PortalMyCarlosCodeGuessLimit.verdict(false, true)).isEqualTo(right);
        assertThat(PortalMyCarlosCodeGuessLimit.verdict(false, false)).isEqualTo(wrong);
        // A wrong code is just wrong, with or without a limit: only a matching code can be "turned away".
        assertThat(PortalMyCarlosCodeGuessLimit.verdict(true, false)).isEqualTo(wrong);
        assertThat(PortalMyCarlosCodeGuessLimit.verdict(true, true)).isEqualTo(turnedAway);
        assertThat(PortalMyCarlosCodeGuessLimit.AUDIT_RIGHT_BUT_LIMITED).isEqualTo("code.right_but_limited");
    }

    @Test
    @DisplayName("should count wrong codes over the 24 hours before now")
    void shouldStartTheWindow_24HoursBeforeNow() {
        Instant now = Instant.parse("2026-12-03T05:00:00Z");

        assertThat(PortalMyCarlosCodeGuessLimit.WINDOW).isEqualTo(Duration.ofHours(24));
        assertThat(PortalMyCarlosCodeGuessLimit.windowStart(now)).isEqualTo(Instant.parse("2026-12-02T05:00:00Z"));
    }

    @Test
    @DisplayName("should give each reason a fixed text with no patient or address in it, the two apart")
    void shouldUseFixedReasonTexts() {
        assertThat(PortalMyCarlosCodeGuessLimit.REASON).isEqualTo("too many wrong codes lately");
        assertThat(PortalMyCarlosCodeGuessLimit.CLINIC_REASON).isEqualTo("too many wrong codes lately (clinic)");
        assertThat(PortalMyCarlosCodeGuessLimit.CLINIC_REASON).isNotEqualTo(PortalMyCarlosCodeGuessLimit.REASON);
    }

    @Test
    @DisplayName("should leave a first device for staff under policy staff_only, without any check")
    void shouldLeaveForStaff_underStaffOnlyWithoutChecking() {
        AtomicInteger checks = new AtomicInteger();

        String reason = PortalMyCarlosStaffApprovalService.staffFallback(PortalMyCarlosApprovalPolicy.STAFF_ONLY,
                no(checks), no(checks), no(checks), reach(checks, null));

        assertThat(reason).isEqualTo(PortalMyCarlosStaffApprovalService.STAFF_ONLY);
        assertThat(checks.get()).isZero();
    }

    @Test
    @DisplayName("should leave a first device for staff when the patient's last code could not be emailed, before either wrong-code check")
    void shouldLeaveForStaff_whenACodeWasNotSentLately() {
        AtomicInteger checks = new AtomicInteger();

        String reason = PortalMyCarlosStaffApprovalService.staffFallback(PortalMyCarlosApprovalPolicy.CODE,
                () -> true, yes(checks), yes(checks), reach(checks, null));

        assertThat(reason).isEqualTo(PortalMyCarlosStaffApprovalService.CODE_NOT_SENT_EARLIER);
        assertThat(checks.get()).isZero();
    }

    @Test
    @DisplayName("should leave a first device for staff when too many wrong codes were typed for the patient, without the clinic or mail checks")
    void shouldLeaveForStaff_whenTooManyWrongCodesWereTypedForThePatient() {
        AtomicInteger later = new AtomicInteger();

        for (var policy : new PortalMyCarlosApprovalPolicy[] {PortalMyCarlosApprovalPolicy.CODE, PortalMyCarlosApprovalPolicy.CODE_AND_STAFF}) {
            String reason = PortalMyCarlosStaffApprovalService.staffFallback(policy, () -> false, () -> true,
                    yes(later), reach(later, null));

            assertThat(reason).isEqualTo(PortalMyCarlosCodeGuessLimit.REASON);
        }
        assertThat(later.get()).isZero();
    }

    @Test
    @DisplayName("should leave a first device for staff when the clinic's cap is reached though this patient's count is low, without a mail lookup")
    void shouldLeaveForStaff_whenTheClinicWideCapIsReached() {
        AtomicInteger mailLookups = new AtomicInteger();

        for (var policy : new PortalMyCarlosApprovalPolicy[] {PortalMyCarlosApprovalPolicy.CODE, PortalMyCarlosApprovalPolicy.CODE_AND_STAFF}) {
            String reason = PortalMyCarlosStaffApprovalService.staffFallback(policy, () -> false, () -> false, () -> true,
                    reach(mailLookups, null));

            assertThat(reason).isEqualTo(PortalMyCarlosCodeGuessLimit.CLINIC_REASON);
        }
        assertThat(mailLookups.get()).isZero();
    }

    @Test
    @DisplayName("should ask the clinic check only after the patient check has said no")
    void shouldAskTheClinicCheckLast_beforeTheMailLookup() {
        AtomicInteger clinicChecks = new AtomicInteger();
        AtomicInteger mailLookups = new AtomicInteger();

        String reason = PortalMyCarlosStaffApprovalService.staffFallback(PortalMyCarlosApprovalPolicy.CODE, () -> false,
                () -> false, no(clinicChecks), reach(mailLookups, PortalMyCarlosStaffApprovalService.NO_USABLE_EMAIL));

        assertThat(clinicChecks.get()).isOne();
        assertThat(mailLookups.get()).isOne();
        // The mail lookup's own reason is still passed through.
        assertThat(reason).isEqualTo(PortalMyCarlosStaffApprovalService.NO_USABLE_EMAIL);
    }

    @Test
    @DisplayName("should let a first device have a code when nothing holds it back")
    void shouldAllowACode_whenNoReasonHolds() {
        assertThat(PortalMyCarlosStaffApprovalService.staffFallback(PortalMyCarlosApprovalPolicy.CODE, () -> false, () -> false,
                () -> false, () -> null)).isNull();
    }
}
