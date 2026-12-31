/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

/**
 * Offline inputs for both the HTTPS peer and Metro. An explicit directory selects the
 * entire 2021-11-05 reference set. Never mix a partial snapshot with synthetic fixtures.
 */
public final class OntarioTestContracts {
    public static final String PREFIX = "META-INF/ontario/";
    private final Map<String, URL> references;

    private OntarioTestContracts(Map<String, URL> references) {
        this.references = references;
    }

    public static OntarioTestContracts load() {
        return load(System.getProperty("carlos.ontario.contracts"));
    }

    static OntarioTestContracts load(String directory) {
        if (directory == null) return new OntarioTestContracts(Map.of());
        if (directory.isBlank()) throw new IllegalArgumentException("Empty carlos.ontario.contracts directory");

        // Check every sibling before Metro can follow any WSDL imports.
        var root = Path.of(directory);
        var pins = new Properties();
        var verified = new HashMap<String, URL>();
        try (var stream = OntarioTestContracts.class.getResourceAsStream("/wsdl/models.properties")) {
            pins.load(Objects.requireNonNull(stream));
            var digest = MessageDigest.getInstance("SHA-256");
            for (String key : pins.stringPropertyNames()) {
                if (!key.startsWith(PREFIX)) continue;
                String name = key.substring(PREFIX.length());
                var file = root.resolve(name);
                if (!Files.isRegularFile(file)) throw new IllegalArgumentException("Missing Ontario contract: " + name);
                String actual = HexFormat.of().formatHex(digest.digest(Files.readAllBytes(file)));
                if (!actual.equals(pins.getProperty(key))) {
                    throw new IllegalArgumentException("Ontario contract SHA-256 mismatch: " + name);
                }
                verified.put(name, file.toUri().toURL());
            }
        } catch (IOException | java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("Could not verify Ontario test inputs", e);
        }
        if (verified.size() != 12) throw new IllegalStateException("Expected twelve Ontario contract pins");
        return new OntarioTestContracts(verified);
    }

    public URL select(String fixture, String reference) {
        if (!references.isEmpty()) return Objects.requireNonNull(references.get(reference), reference);
        return Objects.requireNonNull(getClass().getResource("/ebs/fixture/" + fixture), fixture);
    }
}
