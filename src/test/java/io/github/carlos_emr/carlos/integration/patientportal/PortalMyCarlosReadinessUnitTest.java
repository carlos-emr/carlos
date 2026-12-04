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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** The clinic-mode readiness check: each row fails independently, nothing secret is shown, and the outcome is logged once. */
@Tag("unit")
class PortalMyCarlosReadinessUnitTest {
    private static final String BASE = "https://portal.clinic.example.ca/patient";

    /** A configuration that is ready; a test breaks one fact at a time. */
    private static final class Facts implements PortalMyCarlosReadiness.Facts {
        final Map<String, String> properties = new HashMap<>(Map.of(
                PortalInviteSettings.PUBLIC_BASE_URL_KEY, BASE,
                PortalMyCarlosReadiness.GO_LIVE_REF_KEY, "FAKE-readiness-record-2026-12"));
        boolean portalSettings = true;
        boolean documentIdSecret = true;
        boolean keyring = true;
        final Set<PortalJob> jobKeys = new HashSet<>(Set.of(PortalJob.DEVICE_APPROVAL_SYNC, PortalJob.DELIVERY_SYNC));

        @Override public String property(String key) { return properties.get(key); }
        @Override public boolean portalSettingsLoad() { return portalSettings; }
        @Override public boolean jobKeyPresent(PortalJob job) { return jobKeys.contains(job); }
        @Override public boolean documentIdSecretPresent() { return documentIdSecret; }
        @Override public boolean sealingKeyringLoads() { return keyring; }
    }

    @BeforeEach
    @AfterEach
    void forgetLogged() {
        PortalMyCarlosReadiness.forgetLoggedOutcomes();
    }

    @Test
    void shouldBeReady_whenEveryRowHolds() {
        for (var level : PortalMyCarlosReadiness.Level.values()) {
            var result = PortalMyCarlosReadiness.check(level, new Facts());
            assertThat(result.ready()).as(level.name()).isTrue();
            assertThat(result.firstFailure()).isEmpty();
        }
    }

    @Test
    void shouldHaveTheSenderRowsOnlyAtTheSenderLevel_whenTheLevelsAreCompared() {
        var approval = PortalMyCarlosReadiness.check(PortalMyCarlosReadiness.Level.APPROVAL, new Facts());
        var sender = PortalMyCarlosReadiness.check(PortalMyCarlosReadiness.Level.SENDER, new Facts());
        assertThat(approval.rows()).extracting(PortalMyCarlosReadiness.Row::id)
                .containsExactly("portalSettings", "publicBase", "goLiveRef", "approvalJobKey");
        assertThat(sender.rows()).extracting(PortalMyCarlosReadiness.Row::id).containsExactly("portalSettings", "publicBase",
                "goLiveRef", "approvalJobKey", "deliveryJobKey", "documentIdSecret", "sealingKeyring");
    }

    @Test
    void shouldFailOnlyThePortalSettingsRow_whenTheConnectionSettingsDoNotLoad() {
        var facts = new Facts();
        facts.portalSettings = false;
        assertOnlyFails(facts, PortalMyCarlosReadiness.Level.APPROVAL, "portalSettings");
        assertOnlyFails(facts, PortalMyCarlosReadiness.Level.SENDER, "portalSettings");
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://localhost", "https://portal.lan/patient", "https://203.0.113.9", "http://portal.clinic.example.ca",
            "https://portal.clinic.example.ca/patient/", "https://Portal.clinic.example.ca"})
    void shouldFailOnlyThePublicBaseRow_whenTheBaseIsNotARealCanonicalName(String base) {
        var facts = new Facts();
        facts.properties.put(PortalInviteSettings.PUBLIC_BASE_URL_KEY, base);
        assertOnlyFails(facts, PortalMyCarlosReadiness.Level.APPROVAL, "publicBase");
    }

    @Test
    void shouldFailOnlyThePublicBaseRow_whenTheBaseIsAbsent() {
        var facts = new Facts();
        facts.properties.remove(PortalInviteSettings.PUBLIC_BASE_URL_KEY);
        assertOnlyFails(facts, PortalMyCarlosReadiness.Level.APPROVAL, "publicBase");
    }

    @Test
    void shouldFailOnlyTheGoLiveRow_whenTheReferenceIsAbsentBlankOrUnusable() {
        for (String reference : new String[] {null, "", "   ", "x".repeat(201), "FAKE\u0000ref", "FAKE\nref"}) {
            var facts = new Facts();
            if (reference == null) facts.properties.remove(PortalMyCarlosReadiness.GO_LIVE_REF_KEY);
            else facts.properties.put(PortalMyCarlosReadiness.GO_LIVE_REF_KEY, reference);
            assertOnlyFails(facts, PortalMyCarlosReadiness.Level.APPROVAL, "goLiveRef");
        }
    }

    @Test
    void shouldAcceptAFreeTextReference_whenItIsPrintableAndShort() {
        for (String reference : new String[] {"FAKE-record-1", "signed portal readiness record 2026-12-03, privacy sign-off ref 7",
                "x".repeat(200), "  padded  "}) {
            var facts = new Facts();
            facts.properties.put(PortalMyCarlosReadiness.GO_LIVE_REF_KEY, reference);
            assertThat(PortalMyCarlosReadiness.check(PortalMyCarlosReadiness.Level.APPROVAL, facts).ready()).as(reference).isTrue();
        }
        assertThat(PortalMyCarlosReadiness.goLiveReference("  padded  ")).isEqualTo("padded");
    }

    @Test
    void shouldFailOnlyTheApprovalJobRow_whenTheApprovalJobKeyIsMissing() {
        var facts = new Facts();
        facts.jobKeys.remove(PortalJob.DEVICE_APPROVAL_SYNC);
        assertOnlyFails(facts, PortalMyCarlosReadiness.Level.APPROVAL, "approvalJobKey");
        assertOnlyFails(facts, PortalMyCarlosReadiness.Level.SENDER, "approvalJobKey");
    }

    @Test
    void shouldFailOnlyTheSenderRows_atTheSenderLevelAndNotAtTheApprovalLevel() {
        var noDeliveryKey = new Facts();
        noDeliveryKey.jobKeys.remove(PortalJob.DELIVERY_SYNC);
        var noSecret = new Facts();
        noSecret.documentIdSecret = false;
        var noKeyring = new Facts();
        noKeyring.keyring = false;
        assertOnlyFails(noDeliveryKey, PortalMyCarlosReadiness.Level.SENDER, "deliveryJobKey");
        assertOnlyFails(noSecret, PortalMyCarlosReadiness.Level.SENDER, "documentIdSecret");
        assertOnlyFails(noKeyring, PortalMyCarlosReadiness.Level.SENDER, "sealingKeyring");
        for (var facts : List.of(noDeliveryKey, noSecret, noKeyring)) {
            assertThat(PortalMyCarlosReadiness.check(PortalMyCarlosReadiness.Level.APPROVAL, facts).ready())
                    .as("the approval route does not need the sender's key material").isTrue();
        }
    }

    @Test
    void shouldShowOnlyFixedIds_whenARowFails() {
        var facts = new Facts();
        facts.properties.put(PortalInviteSettings.PUBLIC_BASE_URL_KEY, "https://FAKE-secret-host.local/FAKE-secret-path");
        facts.properties.put(PortalMyCarlosReadiness.GO_LIVE_REF_KEY, "");
        facts.portalSettings = false;
        facts.keyring = false;
        var result = PortalMyCarlosReadiness.check(PortalMyCarlosReadiness.Level.SENDER, facts);
        assertThat(result.toString()).doesNotContain("FAKE-secret");
        assertThat(result.rows()).extracting(PortalMyCarlosReadiness.Row::id).allMatch(id -> id.matches("[a-zA-Z]+"));
    }

    @Test
    void shouldGiveEachStateKeyAndReasonKey_whenAStaffStateIsRendered() {
        for (var kind : PortalMyCarlosReadiness.Kind.values()) {
            var state = new PortalMyCarlosReadiness.StaffState(kind, null);
            assertThat(state.getStateKey()).startsWith("mycarlos.mode.state.");
            assertThat(state.getReasonKey()).isNull();
        }
        assertThat(new PortalMyCarlosReadiness.StaffState(PortalMyCarlosReadiness.Kind.PAUSED, "goLiveRef").getReasonKey())
                .isEqualTo("mycarlos.mode.reason.goLiveRef");
    }

    @Test
    void shouldFindEveryStateAndReasonKey_inAllFiveLocales() throws java.io.IOException {
        // Every key a staff page can render: each state, the two non-row reasons, and every readiness row id.
        Set<String> keys = new HashSet<>();
        for (var kind : PortalMyCarlosReadiness.Kind.values()) {
            keys.add(new PortalMyCarlosReadiness.StaffState(kind, null).getStateKey());
        }
        Set<String> reasons = new HashSet<>(Set.of("switchOff", "configuration"));
        reasons.addAll(PortalMyCarlosReadiness.check(PortalMyCarlosReadiness.Level.SENDER, new Facts()).rows().stream()
                .map(PortalMyCarlosReadiness.Row::id).toList());
        for (String reason : reasons) {
            keys.add(new PortalMyCarlosReadiness.StaffState(PortalMyCarlosReadiness.Kind.PAUSED, reason).getReasonKey());
        }
        for (String locale : List.of("en", "fr", "es", "pl", "pt_BR")) {
            var bundle = new java.util.Properties();
            try (var in = getClass().getClassLoader().getResourceAsStream("oscarResources_" + locale + ".properties")) {
                assertThat(in).as(locale).isNotNull();
                bundle.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
            }
            for (String key : keys) {
                assertThat(bundle.getProperty(key)).as(locale + " " + key).isNotBlank();
            }
        }
    }

    @Test
    void shouldLogOnce_whenTheSameOutcomeIsCheckedAgainAndAgainWhenItChanges() {
        try (MockedStatic<LogAction> log = Mockito.mockStatic(LogAction.class)) {
            var facts = new Facts();
            PortalMyCarlosReadiness.checkAndLog(PortalMyCarlosReadiness.Level.SENDER, facts);
            PortalMyCarlosReadiness.checkAndLog(PortalMyCarlosReadiness.Level.SENDER, facts);
            log.verify(() -> LogAction.addLog(eq("-1"), eq(LogConst.UPDATE), eq("mycarlosReadiness"), isNull(), isNull(), isNull(),
                    eq("mode=clinic level=sender outcome=ready goLiveRef=FAKE-readiness-record-2026-12")), Mockito.times(1));

            facts.keyring = false;
            PortalMyCarlosReadiness.checkAndLog(PortalMyCarlosReadiness.Level.SENDER, facts);
            PortalMyCarlosReadiness.checkAndLog(PortalMyCarlosReadiness.Level.SENDER, facts);
            log.verify(() -> LogAction.addLog(eq("-1"), eq(LogConst.UPDATE), eq("mycarlosReadiness"), isNull(), isNull(), isNull(),
                    eq("mode=clinic level=sender outcome=failed:sealingKeyring goLiveRef=FAKE-readiness-record-2026-12")),
                    Mockito.times(1));

            facts.keyring = true;
            PortalMyCarlosReadiness.checkAndLog(PortalMyCarlosReadiness.Level.SENDER, facts);
            log.verify(() -> LogAction.addLog(eq("-1"), eq(LogConst.UPDATE), eq("mycarlosReadiness"), isNull(), isNull(), isNull(),
                    any(String.class)), Mockito.times(3));
        }
    }

    @Test
    void shouldLogTheLevelsSeparately_whenBothAreChecked() {
        try (MockedStatic<LogAction> log = Mockito.mockStatic(LogAction.class)) {
            var facts = new Facts();
            PortalMyCarlosReadiness.checkAndLog(PortalMyCarlosReadiness.Level.APPROVAL, facts);
            PortalMyCarlosReadiness.checkAndLog(PortalMyCarlosReadiness.Level.SENDER, facts);
            log.verify(() -> LogAction.addLog(eq("-1"), eq(LogConst.UPDATE), eq("mycarlosReadiness"), isNull(), isNull(), isNull(),
                    any(String.class)), Mockito.times(2));
        }
    }

    @Test
    void shouldLogNoGoLiveReference_whenItIsNotUsable() {
        try (MockedStatic<LogAction> log = Mockito.mockStatic(LogAction.class)) {
            var facts = new Facts();
            facts.properties.remove(PortalMyCarlosReadiness.GO_LIVE_REF_KEY);
            PortalMyCarlosReadiness.checkAndLog(PortalMyCarlosReadiness.Level.APPROVAL, facts);
            log.verify(() -> LogAction.addLog(eq("-1"), eq(LogConst.UPDATE), eq("mycarlosReadiness"), isNull(), isNull(), isNull(),
                    eq("mode=clinic level=approval outcome=failed:goLiveRef")), Mockito.times(1));
        }
    }

    private static void assertOnlyFails(Facts facts, PortalMyCarlosReadiness.Level level, String id) {
        var result = PortalMyCarlosReadiness.check(level, facts);
        assertThat(result.ready()).as(level + " must not be ready").isFalse();
        assertThat(result.rows()).filteredOn(row -> !row.ok()).extracting(PortalMyCarlosReadiness.Row::id).containsExactly(id);
        assertThat(result.firstFailure()).contains(id);
    }
}
