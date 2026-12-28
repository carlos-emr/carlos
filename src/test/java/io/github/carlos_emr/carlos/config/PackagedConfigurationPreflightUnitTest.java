/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.config;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
class PackagedConfigurationPreflightUnitTest {

    @Test
    void shouldReconcileAndVerifyValidConfiguration_withoutRewritingWhenAlreadyEnabled(@TempDir Path dir) throws Exception {
        String key = Base64.getEncoder().encodeToString(new byte[32]);
        Path managed = dir.resolve("carlos.properties");
        Files.writeString(managed, "encryption.util.secret.key=" + key + "\n", StandardCharsets.ISO_8859_1);

        PackagedConfigurationPreflight.reconcile(managed, false);
        String afterFirst = Files.readString(managed, StandardCharsets.ISO_8859_1);
        assertThat(afterFirst).contains("AbandonOldChart=true");

        PackagedConfigurationPreflight.reconcile(managed, false);
        assertThat(Files.readString(managed, StandardCharsets.ISO_8859_1)).isEqualTo(afterFirst);

        Path unusedHome = dir.resolve("missing-home.properties");
        assertThat(PackagedConfigurationPreflight.verify(managed, unusedHome)).isEqualTo(key);

        Path overrideHome = dir.resolve("home-carlos.properties");
        Files.writeString(overrideHome, "AbandonOldChart=false\nencryption.util.secret.key=" + key + "\n", StandardCharsets.ISO_8859_1);
        assertThat(PackagedConfigurationPreflight.verify(managed, overrideHome)).isEqualTo(key);
        assertThat(Files.readString(overrideHome, StandardCharsets.ISO_8859_1)).contains("AbandonOldChart=true");
    }

    @Test
    void shouldRejectInvalidKeysAndMalformedProperties_duringVerifyAndReconcile(@TempDir Path dir) throws Exception {
        Path malformed = dir.resolve("malformed.properties");
        Files.writeString(malformed, "bad=\\uXXXX\n", StandardCharsets.ISO_8859_1);
        assertThatThrownBy(() -> PackagedConfigurationPreflight.reconcile(malformed, false))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Malformed Java properties");

        Path missingKey = dir.resolve("nokey.properties");
        Files.writeString(missingKey, "AbandonOldChart=true\n", StandardCharsets.ISO_8859_1);
        assertThatThrownBy(() -> PackagedConfigurationPreflight.verify(missingKey, dir.resolve("absent")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("No persisted encryption key");

        Path shortKey = dir.resolve("shortkey.properties");
        Files.writeString(shortKey, "AbandonOldChart=true\nencryption.util.secret.key="
                + Base64.getEncoder().encodeToString(new byte[5]) + "\n", StandardCharsets.ISO_8859_1);
        assertThatThrownBy(() -> PackagedConfigurationPreflight.verify(shortKey, dir.resolve("absent")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Invalid persisted encryption key");

        assertThatThrownBy(() -> PackagedConfigurationPreflight.reconcile(dir, false))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("not a regular file");
    }

    @Test
    void shouldWalkIntermediateSymlinksAndEnforceHopLimit_inRequireRootControlled(@TempDir Path dir) throws Exception {
        Path trustedDir = dir.resolve("etc/carlos-emr");
        Path target = trustedDir.resolve("carlos.properties");
        Files.createDirectories(trustedDir);
        Files.writeString(target, "AbandonOldChart=true\n", StandardCharsets.ISO_8859_1);

        // Permitted relative symlink (including '..') resolves cleanly when every entry is trusted.
        Path realTarget = target.toRealPath();
        Path sub = trustedDir.resolve("nested");
        Files.createDirectories(sub);
        Path relativeLink = sub.resolve("link.properties");
        Files.createSymbolicLink(relativeLink, Path.of("..", "carlos.properties"));
        PackagedConfigurationPreflight.EntryVerifier allowAll = Files::isSymbolicLink;
        PackagedConfigurationPreflight.requireRootControlled(relativeLink, realTarget, allowAll);

        // Mismatched final real path after traversal is rejected.
        Path mismatchedResolved = dir.resolve("other").toAbsolutePath();
        assertThatThrownBy(() -> PackagedConfigurationPreflight.requireRootControlled(
                relativeLink, mismatchedResolved, allowAll))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("changed during verification");

        // Multi-hop symlink chain where the final target is trusted, but an intermediate link is untrusted.
        Path untrustedDir = dir.resolve("untrusted");
        Files.createDirectories(untrustedDir);
        Path hop1 = trustedDir.resolve("hop1.properties");
        Path hop2 = untrustedDir.resolve("hop2.properties");
        Files.createSymbolicLink(hop2, realTarget);
        Files.createSymbolicLink(hop1, hop2);
        PackagedConfigurationPreflight.EntryVerifier rejectUntrusted = path -> {
            if (path.equals(untrustedDir) || path.equals(hop2)) {
                throw new IOException("Packaged configuration path is not root-controlled: " + path);
            }
            return Files.isSymbolicLink(path);
        };
        assertThatThrownBy(() -> PackagedConfigurationPreflight.requireRootControlled(
                hop1, realTarget, rejectUntrusted))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("not root-controlled")
                .hasMessageContaining("untrusted");

        // Symlink loop exceeds MAX_SYMLINK_HOPS (40) and is rejected cleanly.
        Path loopA = trustedDir.resolve("loopA");
        Path loopB = trustedDir.resolve("loopB");
        Files.createSymbolicLink(loopA, loopB);
        Files.createSymbolicLink(loopB, loopA);
        assertThatThrownBy(() -> PackagedConfigurationPreflight.requireRootControlled(
                loopA, realTarget, allowAll))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("Too many symbolic links");

        // Real root-owned check: non-root file is rejected and genuine root file (/etc/hosts) passes.
        Method requireRootControlled = PackagedConfigurationPreflight.class
                .getDeclaredMethod("requireRootControlled", Path.class, Path.class);
        requireRootControlled.setAccessible(true);
        assertThatThrownBy(() -> invoke(requireRootControlled, target, realTarget))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("not root-controlled");

        Path rootFile = Path.of("/etc/hosts");
        if (Files.isRegularFile(rootFile)) {
            int uid = ((Number) Files.getAttribute(rootFile, "unix:uid")).intValue();
            if (uid == 0) {
                invoke(requireRootControlled, rootFile, rootFile.toRealPath());
            }
        }
    }

    @Test
    @org.junit.jupiter.api.parallel.ResourceLock(org.junit.jupiter.api.parallel.Resources.SYSTEM_PROPERTIES)
    void shouldVerifyFingerprintMismatch_inRequireVerifiedKey() {
        String keyProp = "carlos.packaged.verifiedEncryptionKeySha256";
        String previous = System.getProperty(keyProp);
        try {
            System.setProperty(keyProp, "0000000000000000000000000000000000000000000000000000000000000000");
            assertThatThrownBy(() -> PackagedConfigurationPreflight.requireVerifiedKey("wrong"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("encryption key changed");
            assertThatThrownBy(() -> PackagedConfigurationPreflight.requireVerifiedKey(null))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            if (previous == null) {
                System.clearProperty(keyProp);
            } else {
                System.setProperty(keyProp, previous);
            }
        }
    }

    private static void invoke(Method method, Object... args) throws Exception {
        try {
            method.invoke(null, args);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof Exception ex) {
                throw ex;
            }
            throw e;
        }
    }
}
