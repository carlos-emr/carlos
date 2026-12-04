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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.log.LogAction;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * The two gates and the staff state under each mode, against the real property lookup. Every gate defaults off; the mode is
 * what decides which public bases are acceptable; clinic mode also needs the readiness check.
 */
@Tag("unit")
class PortalMyCarlosModeGateUnitTest {
    private static final List<String> KEYS = List.of(PatientPortalSettings.ENABLED_KEY, PortalMyCarlosDeliverySettings.ENABLED_KEY,
            "patient_portal.mycarlos_approval.enabled", PortalMyCarlosDeliveryApplicationService.ENABLED, PortalMyCarlosMode.KEY,
            PortalInviteSettings.PUBLIC_BASE_URL_KEY, PortalMyCarlosReadiness.GO_LIVE_REF_KEY);
    private final Map<String, Object> saved = new HashMap<>();
    private MockedStatic<LogAction> log;

    @BeforeEach
    void clearAndRemember() {
        CarlosProperties properties = CarlosProperties.getInstance();
        for (String key : KEYS) {
            saved.put(key, properties.get(key));
            properties.remove(key);
        }
        PortalMyCarlosReadiness.forgetLoggedOutcomes();
        log = Mockito.mockStatic(LogAction.class);
    }

    @AfterEach
    void restore() {
        log.close();
        CarlosProperties properties = CarlosProperties.getInstance();
        for (String key : KEYS) {
            Object previous = saved.get(key);
            if (previous == null) properties.remove(key);
            else properties.put(key, previous);
        }
        PortalMyCarlosReadiness.forgetLoggedOutcomes();
        PortalMyCarlosReadiness.useFacts(null);
    }

    private static void set(String key, String value) {
        CarlosProperties.getInstance().setProperty(key, value);
    }

    private static void allGatesOn(String mode, String base) {
        set(PatientPortalSettings.ENABLED_KEY, "true");
        set(PortalMyCarlosDeliverySettings.ENABLED_KEY, "true");
        set("patient_portal.mycarlos_approval.enabled", "true");
        set(PortalMyCarlosDeliveryApplicationService.ENABLED, "true");
        if (mode != null) set(PortalMyCarlosMode.KEY, mode);
        if (base != null) set(PortalInviteSettings.PUBLIC_BASE_URL_KEY, base);
    }

    private static PortalMyCarlosReadiness.StaffState sender() {
        return PortalMyCarlosReadiness.staffState(PortalMyCarlosReadiness.Level.SENDER);
    }

    @Test
    void shouldHaveEveryGateOffAndNotEnabled_whenNothingIsConfigured() {
        assertThat(PortalMyCarlosStaffApprovalService.isEnabled()).isFalse();
        assertThat(PortalMyCarlosDeliveryApplicationService.isEnabled()).isFalse();
        assertThat(sender()).isEqualTo(new PortalMyCarlosReadiness.StaffState(PortalMyCarlosReadiness.Kind.NOT_ENABLED, null));
    }

    @Test
    void shouldStayOff_whenAllGatesAreOnButTheModeIsAbsent() {
        allGatesOn(null, "https://localhost:8455/patient");
        assertThat(PortalMyCarlosStaffApprovalService.isEnabled()).isFalse();
        assertThat(PortalMyCarlosDeliveryApplicationService.isEnabled()).isFalse();
        assertThat(sender().kind()).isEqualTo(PortalMyCarlosReadiness.Kind.NOT_ENABLED);
    }

    @Test
    void shouldStayOff_whenAllGatesAreOnAndTheModeIsOff() {
        allGatesOn("off", "https://localhost:8455/patient");
        assertThat(PortalMyCarlosStaffApprovalService.isEnabled()).isFalse();
        assertThat(PortalMyCarlosDeliveryApplicationService.isEnabled()).isFalse();
        assertThat(sender().kind()).isEqualTo(PortalMyCarlosReadiness.Kind.NOT_ENABLED);
    }

    @Test
    void shouldBehaveAsTheSyntheticMilestone_whenTheModeIsDemoAndTheBaseIsLocalhost() {
        allGatesOn("demo", "https://localhost:8455/patient");
        assertThat(PortalMyCarlosStaffApprovalService.isEnabled()).isTrue();
        assertThat(PortalMyCarlosDeliveryApplicationService.isEnabled()).isTrue();
        assertThat(sender().kind()).isEqualTo(PortalMyCarlosReadiness.Kind.DEMO);
        assertThat(PortalMyCarlosReadiness.staffState(PortalMyCarlosReadiness.Level.APPROVAL).kind())
                .isEqualTo(PortalMyCarlosReadiness.Kind.DEMO);
    }

    @Test
    void shouldRefuseARealName_whenTheModeIsDemo() {
        allGatesOn("demo", "https://portal.clinic.example.ca/patient");
        assertThatThrownBy(PortalMyCarlosStaffApprovalService::isEnabled).isInstanceOf(PatientPortalConfigurationException.class);
        assertThat(sender()).isEqualTo(new PortalMyCarlosReadiness.StaffState(PortalMyCarlosReadiness.Kind.PAUSED, "publicBase"));
    }

    @Test
    void shouldPauseWithoutThrowing_whenTheModeIsClinicAndReadinessFails() {
        // A real name and every gate on, but no portal connection settings, job keys or go-live reference: not ready.
        allGatesOn("clinic", "https://portal.clinic.example.ca/patient");
        assertThat(PortalMyCarlosStaffApprovalService.isEnabled()).isFalse();
        assertThat(PortalMyCarlosDeliveryApplicationService.isEnabled()).isFalse();
        assertThat(sender()).isEqualTo(new PortalMyCarlosReadiness.StaffState(PortalMyCarlosReadiness.Kind.PAUSED, "portalSettings"));
    }

    @Test
    void shouldPauseWithThePublicBaseReason_whenTheModeIsClinicAndTheBaseIsLocalhost() {
        // Every other readiness row holds, so the base alone decides; a pause with a reason, not an exception (a typo in the
        // address must not break the whole Portal page).
        PortalMyCarlosReadiness.useFacts(new AllReadyFacts());
        allGatesOn("clinic", "https://localhost:8455/patient");
        assertThat(PortalMyCarlosStaffApprovalService.isEnabled()).isFalse();
        assertThat(PortalMyCarlosDeliveryApplicationService.isEnabled()).isFalse();
        assertThat(sender()).isEqualTo(new PortalMyCarlosReadiness.StaffState(PortalMyCarlosReadiness.Kind.PAUSED, "publicBase"));
    }

    @Test
    void shouldPauseWithThePublicBaseReason_whenTheModeIsClinicAndTheBaseIsAPrivateLanName() {
        PortalMyCarlosReadiness.useFacts(new AllReadyFacts());
        allGatesOn("clinic", "https://portal.clinic.lan");
        assertThat(PortalMyCarlosStaffApprovalService.isEnabled()).isFalse();
        assertThat(sender().reason()).isEqualTo("publicBase");
    }

    @Test
    void shouldEnableBothGates_whenTheModeIsClinicAndEveryReadinessRowHolds() {
        PortalMyCarlosReadiness.useFacts(new AllReadyFacts());
        allGatesOn("clinic", "https://portal.clinic.example.ca/patient");
        set(PortalMyCarlosReadiness.GO_LIVE_REF_KEY, "FAKE-readiness-record-2026-12");
        assertThat(PortalMyCarlosStaffApprovalService.isEnabled()).isTrue();
        assertThat(PortalMyCarlosDeliveryApplicationService.isEnabled()).isTrue();
        assertThat(sender()).isEqualTo(new PortalMyCarlosReadiness.StaffState(PortalMyCarlosReadiness.Kind.ENABLED, null));
        assertThat(PortalMyCarlosMode.canonicalPublicBase(PortalMyCarlosMode.mode(),
                PatientPortalSettings.rawProperty(PortalInviteSettings.PUBLIC_BASE_URL_KEY)))
                .isEqualTo("https://portal.clinic.example.ca/patient");
    }

    @Test
    void shouldAuditEnablingSwitchingOffAndEnablingAgain_onceEach() {
        PortalMyCarlosReadiness.useFacts(new AllReadyFacts());
        // A JVM that starts with the feature off writes nothing.
        PortalMyCarlosDeliveryApplicationService.isEnabled();
        log.verifyNoInteractions();

        allGatesOn("clinic", "https://portal.clinic.example.ca");
        set(PortalMyCarlosReadiness.GO_LIVE_REF_KEY, "FAKE-readiness-record-2026-12");
        PortalMyCarlosDeliveryApplicationService.isEnabled();
        PortalMyCarlosDeliveryApplicationService.isEnabled();
        verifyAudit("mode=clinic level=sender outcome=ready goLiveRef=FAKE-readiness-record-2026-12", 1);

        set(PortalMyCarlosDeliveryApplicationService.ENABLED, "false");
        PortalMyCarlosDeliveryApplicationService.isEnabled();
        PortalMyCarlosDeliveryApplicationService.isEnabled();
        verifyAudit("mode=clinic level=sender outcome=off", 1);

        set(PortalMyCarlosDeliveryApplicationService.ENABLED, "true");
        PortalMyCarlosDeliveryApplicationService.isEnabled();
        verifyAudit("mode=clinic level=sender outcome=ready goLiveRef=FAKE-readiness-record-2026-12", 2);
    }

    @Test
    void shouldAuditTheSenderOnce_whenAnApprovalRowFailsAndTheGateAndStateAlternate() {
        // Clinic mode with every switch on but no go-live reference: the approval check fails, so the approval gate is off.
        // The sender gate and the staff line, called in turn as a send-page view and a job tick do, must record one
        // sender outcome, not flip between "off" and "failed" (agent 2's #6500 review).
        PortalMyCarlosReadiness.useFacts(new AllReadyFacts());
        allGatesOn("clinic", "https://portal.clinic.example.ca");
        for (int i = 0; i < 3; i++) {
            assertThat(PortalMyCarlosDeliveryApplicationService.isEnabled()).isFalse();
            assertThat(sender()).isEqualTo(new PortalMyCarlosReadiness.StaffState(PortalMyCarlosReadiness.Kind.PAUSED, "goLiveRef"));
        }
        verifyAudit("mode=clinic level=sender outcome=failed:goLiveRef", 1);
        verifyAudit("mode=clinic level=sender outcome=off", 0);
        verifyAudit("mode=clinic level=approval outcome=failed:goLiveRef", 1);

        // A sender switched off under the same failing approval check is still recorded as off, once.
        set(PortalMyCarlosDeliveryApplicationService.ENABLED, "false");
        PortalMyCarlosDeliveryApplicationService.isEnabled();
        PortalMyCarlosDeliveryApplicationService.isEnabled();
        verifyAudit("mode=clinic level=sender outcome=off", 1);
    }

    @Test
    void shouldAuditDemoModeAndTurningTheModeOff_onceEach() {
        allGatesOn("demo", "https://localhost:8455/patient");
        PortalMyCarlosStaffApprovalService.isEnabled();
        PortalMyCarlosStaffApprovalService.isEnabled();
        verifyAudit("mode=demo level=approval outcome=ready", 1);

        set(PortalMyCarlosMode.KEY, "off");
        PortalMyCarlosStaffApprovalService.isEnabled();
        verifyAudit("mode=off level=approval outcome=off", 1);
    }

    private void verifyAudit(String data, int times) {
        log.verify(() -> LogAction.addLog("-1", "update", "mycarlosReadiness", null, null, null, data), Mockito.times(times));
    }

    /** Every readiness row that is not a property holds; properties are read from the real configuration. */
    private static final class AllReadyFacts implements PortalMyCarlosReadiness.Facts {
        @Override public String property(String key) { return PatientPortalSettings.rawProperty(key); }
        @Override public boolean portalSettingsLoad() { return true; }
        @Override public boolean jobKeyPresent(PortalJob job) { return true; }
        @Override public boolean documentIdSecretPresent() { return true; }
        @Override public boolean sealingKeyringLoads() { return true; }
    }

    @Test
    void shouldFailClosedAndSayWhy_whenTheModeIsNotAKnownWord() {
        allGatesOn("Clinic", "https://portal.clinic.example.ca/patient");
        assertThatThrownBy(PortalMyCarlosStaffApprovalService::isEnabled).isInstanceOf(PatientPortalConfigurationException.class);
        assertThat(sender()).isEqualTo(new PortalMyCarlosReadiness.StaffState(PortalMyCarlosReadiness.Kind.PAUSED, "configuration"));
    }

    @Test
    void shouldPauseWithTheSwitchReason_whenAGateIsOffUnderAnEnabledMode() {
        allGatesOn("demo", "https://localhost:8455/patient");
        set(PortalMyCarlosDeliveryApplicationService.ENABLED, "false");
        assertThat(PortalMyCarlosStaffApprovalService.isEnabled()).isTrue();
        assertThat(PortalMyCarlosDeliveryApplicationService.isEnabled()).isFalse();
        assertThat(sender()).isEqualTo(new PortalMyCarlosReadiness.StaffState(PortalMyCarlosReadiness.Kind.PAUSED, "switchOff"));
        assertThat(PortalMyCarlosReadiness.staffState(PortalMyCarlosReadiness.Level.APPROVAL).kind())
                .isEqualTo(PortalMyCarlosReadiness.Kind.DEMO);

        set("patient_portal.mycarlos_approval.enabled", "false");
        assertThat(PortalMyCarlosStaffApprovalService.isEnabled()).isFalse();
        assertThat(PortalMyCarlosReadiness.staffState(PortalMyCarlosReadiness.Level.APPROVAL))
                .isEqualTo(new PortalMyCarlosReadiness.StaffState(PortalMyCarlosReadiness.Kind.PAUSED, "switchOff"));
    }

    @Test
    void shouldKeepTheStateAndTheGateInStep_whenTheConfigurationVaries() {
        String[][] cases = {{null, "https://localhost"}, {"off", "https://localhost"}, {"demo", "https://localhost"},
                {"demo", "https://portal.clinic.example.ca"}, {"clinic", "https://portal.clinic.example.ca"},
                {"clinic", "https://localhost"}, {"bogus", "https://localhost"}};
        for (String[] each : cases) {
            for (String key : KEYS) CarlosProperties.getInstance().remove(key);
            allGatesOn(each[0], each[1]);
            boolean enabled;
            try {
                enabled = PortalMyCarlosDeliveryApplicationService.isEnabled();
            } catch (PatientPortalConfigurationException refused) {
                enabled = false;
            }
            var kind = sender().kind();
            assertThat(enabled).as(String.join(" | ", String.valueOf(each[0]), each[1]))
                    .isEqualTo(kind == PortalMyCarlosReadiness.Kind.DEMO || kind == PortalMyCarlosReadiness.Kind.ENABLED);
        }
    }
}
