/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosUploadSyncService.Steps;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The upload-sync job's wiring: when it stays off, the order of its steps, and the inbox keys it reads from the
 * keyring. The steps themselves have their own tests.
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosUploadSyncServiceUnitTest {
    private enum Fake { DONE }

    private final List<String> calls = new ArrayList<>();
    private final AtomicReference<PortalJob> askedFor = new AtomicReference<>();
    private boolean enabled = true;
    private boolean portalConfigured = true;
    private Optional<PortalJobKey> jobKey = Optional.of(uploadSyncKey());

    private static PortalJobKey uploadSyncKey() {
        return new PortalJobKey(PortalJob.UPLOAD_SYNC, PortalSecret.of(PortalTestKeys.JOB_PRIVATE_KEY),
                "upload-sync-FAKE-key");
    }

    private Steps steps() {
        return new Steps(step("collect"), step("scan"), step("file"), step("close"));
    }

    private PortalMyCarlosUploadSyncService.Step step(String name) {
        return () -> {
            calls.add(name);
            return Map.of(Fake.DONE, 1);
        };
    }

    private PortalMyCarlosUploadSyncService service(Function<PortalJobAssertionSigner, Steps> assemble) {
        return new PortalMyCarlosUploadSyncService(() -> enabled, () -> portalConfigured, job -> {
            askedFor.set(job);
            return jobKey;
        }, assemble);
    }

    @Test
    @DisplayName("should assemble the steps with the upload-sync job's identity when everything is configured")
    void shouldAssembleTheSteps_whenEverythingIsConfigured() {
        AtomicReference<PortalJobAssertionSigner> given = new AtomicReference<>();
        Steps assembled = steps();

        assertThat(service(job -> {
            given.set(job);
            return assembled;
        }).configured()).isSameAs(assembled);

        assertThat(askedFor.get()).isEqualTo(PortalJob.UPLOAD_SYNC);
        assertThat(given.get().job()).isEqualTo(PortalJob.UPLOAD_SYNC);
    }

    @Test
    @DisplayName("should stay off, reading no key, when the feature is off or the portal is not configured")
    void shouldStayOff_whenTheFeatureOrPortalIsOff() {
        enabled = false;
        assertThat(service(job -> steps()).configured()).isNull();
        enabled = true;
        portalConfigured = false;
        assertThat(service(job -> steps()).configured()).isNull();

        assertThat(askedFor.get()).as("no job key read").isNull();
    }

    @Test
    @DisplayName("should stay off when the job key is missing or a setting the steps need is bad")
    void shouldStayOff_whenTheJobKeyOrASettingIsMissing() {
        jobKey = Optional.empty();
        List<PortalJobAssertionSigner> assembled = new ArrayList<>();
        assertThat(service(job -> {
            assembled.add(job);
            return steps();
        }).configured()).isNull();
        assertThat(assembled).as("nothing assembled without the job's identity").isEmpty();

        jobKey = Optional.of(uploadSyncKey());
        assertThat(service(job -> {
            throw new PatientPortalConfigurationException("FAKE quarantine directory is not set");
        }).configured()).isNull();
    }

    @Test
    @DisplayName("should schedule nothing when the feature is off or the portal is not configured")
    void shouldScheduleNothing_whenTheFeatureOrPortalIsOff() {
        enabled = false;
        PortalMyCarlosUploadSyncService off = service(job -> steps());
        off.start();
        assertThat(off.scheduled()).isFalse();

        enabled = true;
        portalConfigured = false;
        PortalMyCarlosUploadSyncService unconfigured = service(job -> steps());
        unconfigured.start();
        assertThat(unconfigured.scheduled()).isFalse();
    }

    @Test
    @DisplayName("should assemble the steps at the first run, not at start, and only once")
    void shouldAssembleAtTheFirstRun_andRunEveryTick() {
        int[] assembled = {0};
        PortalMyCarlosUploadSyncService service = service(job -> {
            assembled[0]++;
            return steps();
        });
        try {
            service.start();
            assertThat(service.scheduled()).isTrue();
            assertThat(askedFor.get()).as("nothing read while the context starts").isNull();

            service.tick();
            service.tick();

            assertThat(assembled[0]).isEqualTo(1);
            assertThat(calls).containsExactly("collect", "scan", "file", "close", "collect", "scan", "file", "close");
        } finally {
            service.close();
        }
        assertThat(service.scheduled()).isFalse();
    }

    @Test
    @DisplayName("should keep the schedule after a run that ends in an Error")
    void shouldKeepTheSchedule_whenARunEndsInAnError() {
        boolean[] broken = {true};
        PortalMyCarlosUploadSyncService service = service(job -> new Steps(() -> {
            calls.add("collect");
            if (broken[0]) {
                throw new NoClassDefFoundError("FAKE missing library class");
            }
            return Map.of(Fake.DONE, 1);
        }, step("scan"), step("file"), step("close")));
        try {
            service.start();
            service.tick();
            assertThat(service.scheduled()).as("a scheduled task that throws is never run again").isTrue();

            broken[0] = false;
            service.tick();
            assertThat(calls).containsExactly("collect", "collect", "scan", "file", "close");
        } finally {
            service.close();
        }
    }

    @Test
    @DisplayName("should stop the schedule when the steps cannot be assembled")
    void shouldStopTheSchedule_whenTheStepsCannotBeAssembled() {
        jobKey = Optional.empty();
        PortalMyCarlosUploadSyncService service = service(job -> steps());
        try {
            service.start();
            service.tick();

            assertThat(service.scheduled()).isFalse();
            assertThat(calls).isEmpty();
        } finally {
            service.close();
        }
    }

    @Test
    @DisplayName("should run collect, scan, file and close in that order, going on when one step fails")
    void shouldRunTheStepsInOrder_andGoOnAfterAFailure() {
        PortalMyCarlosUploadSyncService service = service(job -> steps());

        assertThat(service.runOnce(steps())).containsOnlyKeys("collect", "scan", "file", "close");
        assertThat(calls).containsExactly("collect", "scan", "file", "close");

        calls.clear();
        Steps failingScan = new Steps(step("collect"), () -> {
            calls.add("scan");
            throw new IllegalStateException("FAKE scanner fault");
        }, step("file"), step("close"));
        assertThat(service.runOnce(failingScan)).containsOnlyKeys("collect", "file", "close");
        assertThat(calls).containsExactly("collect", "scan", "file", "close");

        calls.clear();
        Steps failingClaim = new Steps(() -> {
            calls.add("collect");
            throw new IOException("FAKE claim failed");
        }, step("scan"), step("file"), step("close"));
        assertThat(service.runOnce(failingClaim)).containsOnlyKeys("scan", "file", "close");
        assertThat(calls).as("what already waits is still scanned, filed and closed")
                .containsExactly("collect", "scan", "file", "close");

        calls.clear();
        Steps failingClose = new Steps(step("collect"), step("scan"), step("file"), () -> {
            calls.add("close");
            throw new IOException("FAKE closed-requests call failed");
        });
        assertThat(service.runOnce(failingClose)).containsOnlyKeys("collect", "scan", "file");
        assertThat(calls).containsExactly("collect", "scan", "file", "close");
    }

    @Test
    @DisplayName("should run no step when the feature was switched off since the job started")
    void shouldRunNothing_whenTheFeatureIsOff() {
        PortalMyCarlosUploadSyncService service = service(job -> steps());
        enabled = false;

        assertThat(service.runOnce(steps())).isEmpty();
        assertThat(calls).isEmpty();
    }

    @Test
    @DisplayName("should open with any held key, derive its public half, and name revoked keys")
    void shouldReadTheInboxKeys_fromTheKeyring() {
        byte[] active = new X25519PrivateKeyParameters(new SecureRandom()).getEncoded();
        byte[] retired = new X25519PrivateKeyParameters(new SecureRandom()).getEncoded();
        byte[] revoked = new X25519PrivateKeyParameters(new SecureRandom()).getEncoded();
        String text = String.join("\n", "format=1", "active=3",
                "key.1=" + PortalMyCarlosSendJson.base64Url(retired), "status.1=retired",
                "key.2=" + PortalMyCarlosSendJson.base64Url(revoked), "status.2=revoked", "serial.2=3",
                "key.3=" + PortalMyCarlosSendJson.base64Url(active), "status.3=active", "serial.3=4");
        int[] reads = {0};
        var keys = new PortalMyCarlosUploadSyncService.KeyringKeys(() -> {
            reads[0]++;
            return PortalMyCarlosInboxKeyring.parse(text.getBytes(StandardCharsets.US_ASCII));
        });

        for (byte[] secret : List.of(active, retired, revoked)) {
            byte[] publicKey = new X25519PrivateKeyParameters(secret, 0).generatePublicKey().getEncoded();
            String kid = PortalMyCarlosSendContract.inboxKeyKid(publicKey);
            assertThat(keys.privateKey(kid)).isEqualTo(secret);
            assertThat(keys.publicKey(kid)).isEqualTo(publicKey);
            assertThat(keys.revoked(kid)).isEqualTo(secret == revoked);
        }
        String unknown = PortalMyCarlosSendContract.inboxKeyKid(
                new X25519PrivateKeyParameters(new SecureRandom()).generatePublicKey().getEncoded());
        assertThat(keys.privateKey(unknown)).isNull();
        assertThat(keys.publicKey(unknown)).isNull();
        assertThat(keys.revoked(unknown)).isFalse();
        assertThat(reads[0]).as("read again at each use, so a rotated keyring needs no restart").isGreaterThan(3);
    }
}
