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

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The per-patient limit on wrong device codes (clinic code v1, mycarlos#141) and the order in which a first
 * device is left for staff. The SQL that counts the wrong codes, and the job around it, run against MariaDB in
 * {@code PortalMyCarlosDeviceCodeSyncMariaIntegrationTest}.
 *
 * @since 2026-12-03
 */
@DisplayName("Device code limit: wrong codes over a day")
@Tag("unit")
class PortalMyCarlosCodeGuessLimitUnitTest {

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
    @DisplayName("should count wrong codes over the 24 hours before now")
    void shouldStartTheWindow_24HoursBeforeNow() {
        Instant now = Instant.parse("2026-12-03T05:00:00Z");

        assertThat(PortalMyCarlosCodeGuessLimit.WINDOW).isEqualTo(Duration.ofHours(24));
        assertThat(PortalMyCarlosCodeGuessLimit.windowStart(now)).isEqualTo(Instant.parse("2026-12-02T05:00:00Z"));
    }

    @Test
    @DisplayName("should give the reason a fixed text with no patient or address in it")
    void shouldUseAFixedReasonText() {
        assertThat(PortalMyCarlosCodeGuessLimit.REASON).isEqualTo("too many wrong codes lately");
    }

    @Test
    @DisplayName("should leave a first device for staff under policy staff_only, without any check")
    void shouldLeaveForStaff_underStaffOnlyWithoutChecking() {
        AtomicInteger checks = new AtomicInteger();

        String reason = PortalMyCarlosStaffApprovalService.staffFallback(PortalMyCarlosApprovalPolicy.STAFF_ONLY,
                () -> { checks.incrementAndGet(); return false; }, () -> { checks.incrementAndGet(); return false; },
                () -> { checks.incrementAndGet(); return null; });

        assertThat(reason).isEqualTo(PortalMyCarlosStaffApprovalService.STAFF_ONLY);
        assertThat(checks.get()).isZero();
    }

    @Test
    @DisplayName("should leave a first device for staff when the patient's last code could not be emailed, before the wrong-code check")
    void shouldLeaveForStaff_whenACodeWasNotSentLately() {
        AtomicInteger checks = new AtomicInteger();

        String reason = PortalMyCarlosStaffApprovalService.staffFallback(PortalMyCarlosApprovalPolicy.CODE,
                () -> true, () -> { checks.incrementAndGet(); return true; }, () -> { checks.incrementAndGet(); return null; });

        assertThat(reason).isEqualTo(PortalMyCarlosStaffApprovalService.CODE_NOT_SENT_EARLIER);
        assertThat(checks.get()).isZero();
    }

    @Test
    @DisplayName("should leave a first device for staff when too many wrong codes were typed lately, without a mail lookup")
    void shouldLeaveForStaff_whenTooManyWrongCodesWereTypedLately() {
        AtomicInteger mailLookups = new AtomicInteger();

        for (var policy : new PortalMyCarlosApprovalPolicy[] {PortalMyCarlosApprovalPolicy.CODE, PortalMyCarlosApprovalPolicy.CODE_AND_STAFF}) {
            String reason = PortalMyCarlosStaffApprovalService.staffFallback(policy, () -> false, () -> true,
                    () -> { mailLookups.incrementAndGet(); return null; });

            assertThat(reason).isEqualTo(PortalMyCarlosCodeGuessLimit.REASON);
        }
        assertThat(mailLookups.get()).isZero();
    }

    @Test
    @DisplayName("should let a first device have a code when nothing holds it back, and ask the mail lookup last")
    void shouldAllowACode_whenNoReasonHolds() {
        assertThat(PortalMyCarlosStaffApprovalService.staffFallback(PortalMyCarlosApprovalPolicy.CODE, () -> false, () -> false,
                () -> null)).isNull();
        // The mail lookup's own reason is still passed through.
        assertThat(PortalMyCarlosStaffApprovalService.staffFallback(PortalMyCarlosApprovalPolicy.CODE, () -> false, () -> false,
                () -> PortalMyCarlosStaffApprovalService.NO_USABLE_EMAIL)).isEqualTo(PortalMyCarlosStaffApprovalService.NO_USABLE_EMAIL);
    }
}
