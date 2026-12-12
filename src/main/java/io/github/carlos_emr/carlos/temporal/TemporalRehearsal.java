/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import io.github.carlos_emr.carlos.utility.TemporalSessionValidator;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Operator-selected, disposable database only. There is deliberately no active
 * mode or fallback to the host zone. The run binds a restored snapshot and build.
 */
public final class TemporalRehearsal {
    private static final String DATABASE = "CARLOS_TEMPORAL_REHEARSAL";
    private static final SecureRandom RANDOM = new SecureRandom();
    private final String database;
    private final byte[] generation;
    private final byte[] snapshot;
    private final byte[] rules;
    private final SecretKeySpec key;
    private final ClinicZone clinic;
    private final long revision;
    private final Optional<ZoneId> sender;
    private final String actor;

    public TemporalRehearsal(String database, UUID generation, byte[] snapshot, byte[] key,
                             ClinicZone clinic, long revision, Optional<ZoneId> sender, String actor,
                             String build) {
        if (!database.matches("temporal_rehearsal_[a-z0-9_]{1,44}") || revision <= 0
                || snapshot.length != 32 || key.length != 32 || !actor.matches("[a-zA-Z0-9._-]{1,64}")
                || !build.matches("(?:[a-f0-9]{40}|[a-f0-9]{64})")) {
            throw new IllegalArgumentException("Invalid temporal rehearsal settings");
        }
        this.database = database;
        this.generation = ByteBuffer.allocate(16).putLong(generation.getMostSignificantBits())
                .putLong(generation.getLeastSignificantBits()).array();
        this.snapshot = snapshot.clone();
        this.key = new SecretKeySpec(key, "AES");
        this.clinic = clinic;
        this.revision = revision;
        sender.ifPresent(ClinicZone::requireNamed);
        this.sender = sender;
        this.actor = actor;
        rules = hash(("EPSILON-v1\n" + build + "\n" + clinic.zone().getId() + "\n"
                + sender.map(ZoneId::getId).orElse("-") + "\n"
                + java.time.zone.ZoneRulesProvider.getVersions(clinic.zone().getId()).lastKey() + "\n"
                + HexFormat.of().formatHex(hash(key)))
                .getBytes(StandardCharsets.UTF_8));
    }

    public static boolean enabled() { return System.getenv(DATABASE) != null; }

    private static final class Settings {
        private static final TemporalRehearsal INSTANCE = load();
    }

    public static TemporalRehearsal configured() {
        if (!enabled()) throw new IllegalStateException("No temporal rehearsal selected");
        return Settings.INSTANCE;
    }

    private static TemporalRehearsal load() {
        try {
            Path path = Path.of(required("KEY_FILE"));
            if (!path.isAbsolute() || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)
                    || !Files.getPosixFilePermissions(path).stream()
                    .allMatch(PosixFilePermissions.fromString("rw-------")::contains)) {
                throw new IllegalArgumentException();
            }
            try (var in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                byte[] key = in.readNBytes(33);
                try {
                    return new TemporalRehearsal(System.getenv(DATABASE), UUID.fromString(required("RUN")),
                            HexFormat.of().parseHex(required("SNAPSHOT")), key,
                            new ClinicZone(ZoneId.of(required("ZONE"))), Long.parseLong(required("REVISION")),
                            Optional.ofNullable(System.getenv("CARLOS_TEMPORAL_SENDER")).map(ZoneId::of),
                            required("ACTOR"), required("BUILD"));
                } finally {
                    Arrays.fill(key, (byte) 0);
                }
            }
        } catch (IOException | RuntimeException failure) {
            throw new IllegalStateException("Invalid temporal rehearsal configuration");
        }
    }

    private static String required(String name) {
        String value = System.getenv("CARLOS_TEMPORAL_" + name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException();
        return value;
    }

    public void requireDatabase(Connection connection) throws SQLException {
        if (!database.equals(connection.getCatalog())) throw new SQLException("Wrong temporal rehearsal database");
    }

    public void verify(Connection connection, Properties settings, boolean reporting) throws SQLException {
        requireDatabase(connection);
        String launcher = System.getenv("CARLOS_TEMPORAL_ORIGINAL_TZ");
        if (launcher == null) launcher = System.getenv("CARLOS_TZ");
        if (reporting) {
            clinic.verifySettings(launcher, ZoneId.systemDefault(), settings.getProperty("cds.import.clinicalZone"),
                    settings.getProperty("cds.export.clinicalZone"));
            TemporalSessionValidator.verifyClinical(connection, clinic);
        } else {
            TemporalSessionValidator.verifySite(connection, clinic, revision, launcher, settings);
        }
    }

    /** Recheck on application leases. The offline converter alone may open a building generation. */
    public void requireVerifiedRun(Connection connection) throws SQLException {
        requireDatabase(connection);
        try (var query = connection.prepareStatement("""
                SELECT run_id,snapshot_id,rules_id,site_revision FROM temporal_run
                WHERE state='VERIFIED' LIMIT 2
                """)) {
            query.setQueryTimeout(5);
            try (var row = query.executeQuery()) {
                if (!row.next() || !Arrays.equals(row.getBytes(1), generation)
                        || !Arrays.equals(row.getBytes(2), snapshot)
                        || !MessageDigest.isEqual(row.getBytes(3), rules)
                        || row.getLong(4) != revision || row.getWarnings() != null
                        || row.next() || query.getWarnings() != null) {
                    throw new SQLException("Temporal rehearsal generation mismatch");
                }
            }
        }
    }

    public ClinicZone clinic() { return clinic; }
    public Optional<ZoneId> sender() { return sender; }
    public long revision() { return revision; }
    public String actor() { return actor; }
    public byte[] generation() { return generation.clone(); }
    public byte[] snapshot() { return snapshot.clone(); }
    public byte[] rules() { return rules.clone(); }

    public static byte[] hash(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (GeneralSecurityException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    byte[] seal(byte[] plain, String kind) throws SQLException {
        byte[] iv = new byte[12];
        RANDOM.nextBytes(iv);
        byte[] sealed = crypt(Cipher.ENCRYPT_MODE, plain, iv, hash(plain), kind);
        return ByteBuffer.allocate(iv.length + sealed.length).put(iv).put(sealed).array();
    }

    byte[] open(byte[] sealed, byte[] digest, String kind) throws SQLException {
        if (sealed.length < 29 || sealed.length > EpsilonEnvelope.MAX_BYTES + 28) throw new SQLException("Invalid evidence");
        byte[] value = crypt(Cipher.DECRYPT_MODE, Arrays.copyOfRange(sealed, 12, sealed.length),
                Arrays.copyOf(sealed, 12), digest, kind);
        if (!MessageDigest.isEqual(hash(value), digest)) throw new SQLException("Temporal digest mismatch");
        return value;
    }

    private byte[] crypt(int mode, byte[] input, byte[] iv, byte[] digest, String kind) throws SQLException {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, key, new GCMParameterSpec(128, iv));
            cipher.updateAAD(generation);
            cipher.updateAAD(snapshot);
            cipher.updateAAD(rules);
            cipher.updateAAD(kind.getBytes(StandardCharsets.US_ASCII));
            cipher.updateAAD(digest);
            return cipher.doFinal(input);
        } catch (GeneralSecurityException failure) {
            throw new SQLException("Temporal evidence authentication failed");
        }
    }
}
