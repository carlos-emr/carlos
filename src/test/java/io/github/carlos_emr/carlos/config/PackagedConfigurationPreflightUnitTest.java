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
    void shouldRejectNonRootEntriesAndSymlinkLoops_inRequireRootControlled(@TempDir Path dir) throws Exception {
        Method requireRootControlled = PackagedConfigurationPreflight.class
                .getDeclaredMethod("requireRootControlled", Path.class, Path.class);
        requireRootControlled.setAccessible(true);

        Path target = dir.resolve("carlos.properties");
        Files.writeString(target, "AbandonOldChart=true\n", StandardCharsets.ISO_8859_1);

        // Non-root file is rejected during hop-by-hop walk.
        assertThatThrownBy(() -> invoke(requireRootControlled, target, target.toRealPath()))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("not root-controlled");

        // Relative and dot-segment paths through a non-root directory are also rejected.
        Path sub = dir.resolve("sub");
        Files.createDirectories(sub);
        Path link = sub.resolve("link.properties");
        Files.createSymbolicLink(link, Path.of("..", "carlos.properties"));
        assertThatThrownBy(() -> invoke(requireRootControlled, link, target.toRealPath()))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("not root-controlled");

        // Verification against a genuine root-owned path (/etc/hosts) succeeds when all hops are root-controlled.
        Path rootFile = Path.of("/etc/hosts");
        if (Files.isRegularFile(rootFile)) {
            int uid = ((Number) Files.getAttribute(rootFile, "unix:uid")).intValue();
            if (uid == 0) {
                invoke(requireRootControlled, rootFile, rootFile.toRealPath());
                assertThatThrownBy(() -> invoke(requireRootControlled, rootFile, Path.of("/etc/passwd")))
                        .isInstanceOf(IOException.class)
                        .hasMessageContaining("changed during verification");
            }
        }
    }

    @Test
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
