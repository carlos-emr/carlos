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

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalTypes.Bytes;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters;

/**
 * The clinic's inbox keys: the X25519 keys patients' apps seal to when they send the clinic
 * something ({@code mycarlos-send/1}). Operator-provisioned in a file of its own; a missing, bad
 * or insecure file is never regenerated, because a new key nobody chose would silently strand
 * everything sealed to the old one.
 *
 * <p>The file is ASCII, one {@code name=value} per line, {@code #} for comments:
 *
 * <pre>
 * format=1
 * active=2
 * key.1=&lt;unpadded base64url of the 32-byte private key&gt;
 * status.1=retired
 * key.2=&lt;...&gt;
 * status.2=active
 * serial.2=3
 * </pre>
 *
 * <p>Each key has a status. {@code active}: the one key apps seal to; exactly one. {@code retired}:
 * rotated out but still held, so what was sealed to it can still be opened; it gets no statement
 * and its last one runs out by itself. {@code revoked}: recorded as never to be sealed to again.
 * The revocation is not delivered to apps yet: only the active key's statement is published, so
 * for now a revoked key stops being used the way a retired one does, by the rotation and by its
 * old statement running out (at most 30 days). The serial rules for revoked keys are enforced
 * here already, so that a keyring written today stays valid when revocations are published.
 *
 * <p>The key bytes are wiped after use, but parsing passes the file's text through strings,
 * which cannot be wiped: treat the wipe as limiting how long a key sits in memory, not as a
 * guarantee that no copy remains.
 *
 * <p>{@code serial.N} is the serial of that key's signed statement, required for the active key and
 * every revoked one. Serials are positive, each used once, and the active key's is the highest: an
 * app refuses a serial below the highest it has seen, and one serial names one key. So a rotation
 * gives the new key a higher serial than any before; a revocation takes the next serial, and the
 * active key then moves above it.
 *
 * <p>Nothing here logs, and no exception says why a file was refused: paths, contents and key
 * bytes do not cross this boundary.
 *
 * @since 2026-12-15
 */
final class PortalMyCarlosInboxKeyring {
    static final String PROPERTY = "patient_portal.mycarlos.send.inbox_keyring_file";
    /** A clinic keeps a handful of keys; a file with more is a mistake, not a keyring. */
    static final int MAX_KEYS = 32;
    private static final int MAX_FILE_BYTES = 65536;

    /** One key as a statement names it. The private key is not part of it. */
    record Entry(int id, String kid, Bytes publicKey, long serial) {}

    private final Entry active;
    private final List<Entry> revoked;
    private final Map<String, byte[]> privateKeys;

    private PortalMyCarlosInboxKeyring(Entry active, List<Entry> revoked, Map<String, byte[]> privateKeys) {
        this.active = active;
        this.revoked = List.copyOf(revoked);
        this.privateKeys = privateKeys;
    }

    /** The key apps seal to. */
    Entry active() {
        return active;
    }

    /** The revoked keys, lowest serial first. */
    List<Entry> revoked() {
        return revoked;
    }

    /** True when the keyring holds this key (active, retired or revoked), so it can open what was sealed to it. */
    boolean holds(String kid) {
        return privateKeys.containsKey(kid);
    }

    /**
     * A copy of the private key for a key id, for opening what was sealed to it.
     *
     * @return the 32 bytes, which the caller wipes after use, or {@code null} for a key not held
     */
    byte[] privateKey(String kid) {
        byte[] key = privateKeys.get(kid);
        return key == null ? null : key.clone();
    }

    @Override
    public String toString() {
        return "PortalMyCarlosInboxKeyring[REDACTED]";
    }

    /**
     * Reads the keyring file. The file must belong to the service account with no access for group
     * or others, and every directory above it must be the service account's or root's and not
     * writable by group or others: a secure file in a replaceable directory still lets a key be
     * swapped.
     *
     * @throws IllegalStateException when the file is missing, invalid or insecure
     */
    static PortalMyCarlosInboxKeyring load(String configuredFile) {
        try {
            if (configuredFile == null || configuredFile.isBlank() || Files.isSymbolicLink(Path.of(configuredFile))) {
                throw invalid();
            }
            Path path = PathValidationUtils.validateConfiguredFile(configuredFile, "myCarlos inbox keyring").toPath();
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(path, LinkOption.NOFOLLOW_LINKS);
            String account = System.getProperty("user.name");
            if (permissions.stream().anyMatch(permission -> permission.name().startsWith("GROUP_")
                    || permission.name().startsWith("OTHERS_"))
                    || !Files.getOwner(path, LinkOption.NOFOLLOW_LINKS).getName().equals(account)) {
                throw invalid();
            }
            for (Path parent = path.getParent(); parent != null; parent = parent.getParent()) {
                Set<PosixFilePermission> directory = Files.getPosixFilePermissions(parent, LinkOption.NOFOLLOW_LINKS);
                String owner = Files.getOwner(parent, LinkOption.NOFOLLOW_LINKS).getName();
                if (directory.contains(PosixFilePermission.GROUP_WRITE)
                        || directory.contains(PosixFilePermission.OTHERS_WRITE)
                        || !(owner.equals(account) || owner.equals("root"))) {
                    throw invalid();
                }
            }
            byte[] content;
            try (var channel = Files.newByteChannel(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
                if (channel.size() == 0 || channel.size() > MAX_FILE_BYTES) {
                    throw invalid();
                }
                ByteBuffer buffer = ByteBuffer.allocate(MAX_FILE_BYTES + 1);
                while (channel.read(buffer) > 0) {
                    if (!buffer.hasRemaining()) {
                        throw invalid();
                    }
                }
                content = Arrays.copyOf(buffer.array(), buffer.position());
                Arrays.fill(buffer.array(), (byte) 0);
            }
            try {
                return parse(content);
            } finally {
                Arrays.fill(content, (byte) 0);
            }
        } catch (Exception failure) {
            throw invalid();
        }
    }

    /**
     * Reads the keyring from the file's bytes.
     *
     * @throws IllegalStateException when the content breaks any rule in the class description
     */
    static PortalMyCarlosInboxKeyring parse(byte[] content) {
        try {
            if (content == null || content.length == 0 || content.length > MAX_FILE_BYTES) {
                throw invalid();
            }
            String text = StandardCharsets.US_ASCII.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(content)).toString();
            Map<String, String> values = new HashMap<>();
            for (String line : text.split("\\r?\\n", -1)) {
                String entry = line.strip();
                if (entry.isEmpty() || entry.startsWith("#")) {
                    continue;
                }
                int separator = entry.indexOf('=');
                if (separator <= 0 || entry.indexOf('=', separator + 1) >= 0) {
                    throw invalid();
                }
                if (values.putIfAbsent(entry.substring(0, separator), entry.substring(separator + 1)) != null) {
                    throw invalid();
                }
            }
            if (!"1".equals(values.remove("format"))) {
                throw invalid();
            }
            int activeId = id(values.remove("active"));
            Map<Integer, byte[]> keys = new HashMap<>();
            Map<Integer, String> statuses = new HashMap<>();
            Map<Integer, Long> serials = new HashMap<>();
            for (Map.Entry<String, String> entry : values.entrySet()) {
                String name = entry.getKey();
                if (name.startsWith("key.")) {
                    byte[] key = PortalMyCarlosSendJson.base64UrlDecode(entry.getValue());
                    if (key == null || key.length != 32) {
                        throw invalid();
                    }
                    keys.put(id(name.substring(4)), key);
                } else if (name.startsWith("status.")) {
                    statuses.put(id(name.substring(7)), entry.getValue());
                } else if (name.startsWith("serial.")) {
                    serials.put(id(name.substring(7)), serial(entry.getValue()));
                } else {
                    throw invalid();
                }
            }
            if (keys.isEmpty() || keys.size() > MAX_KEYS || !keys.keySet().equals(statuses.keySet())
                    || !keys.keySet().containsAll(serials.keySet())) {
                throw invalid();
            }
            Entry active = null;
            List<Entry> revoked = new ArrayList<>();
            Map<String, byte[]> privateKeys = new HashMap<>();
            Set<Long> usedSerials = new HashSet<>();
            for (Map.Entry<Integer, byte[]> key : keys.entrySet()) {
                int id = key.getKey();
                String status = statuses.get(id);
                Long serial = serials.get(id);
                byte[] publicKey = new X25519PrivateKeyParameters(key.getValue(), 0).generatePublicKey().getEncoded();
                String kid = PortalMyCarlosSendContract.inboxKeyKid(publicKey);
                // The same key under two ids would be one kid with two statuses.
                if (privateKeys.put(kid, key.getValue()) != null) {
                    throw invalid();
                }
                switch (status) {
                    case "active" -> {
                        if (active != null || id != activeId || serial == null || !usedSerials.add(serial)) {
                            throw invalid();
                        }
                        active = new Entry(id, kid, new Bytes(publicKey), serial);
                    }
                    case "revoked" -> {
                        if (serial == null || !usedSerials.add(serial)) {
                            throw invalid();
                        }
                        revoked.add(new Entry(id, kid, new Bytes(publicKey), serial));
                    }
                    case "retired" -> {
                        if (serial != null) {
                            throw invalid();
                        }
                    }
                    default -> throw invalid();
                }
            }
            if (active == null) {
                throw invalid();
            }
            for (Entry entry : revoked) {
                // An app that has seen a revocation refuses any lower serial, so the active key's
                // statement must be above every revocation.
                if (entry.serial() >= active.serial()) {
                    throw invalid();
                }
            }
            revoked.sort(Comparator.comparingLong(Entry::serial));
            return new PortalMyCarlosInboxKeyring(active, revoked, privateKeys);
        } catch (Exception failure) {
            throw invalid();
        }
    }

    private static int id(String value) {
        long parsed = PortalMyCarlosDeviceApprovalCodec.decimal(value);
        if (parsed <= 0 || parsed > Integer.MAX_VALUE) {
            throw invalid();
        }
        return (int) parsed;
    }

    private static long serial(String value) {
        long parsed = PortalMyCarlosDeviceApprovalCodec.decimal(value);
        if (parsed < 1 || parsed > PortalMyCarlosSendJson.MAX_SAFE_INTEGER) {
            throw invalid();
        }
        return parsed;
    }

    private static IllegalStateException invalid() {
        return new IllegalStateException("myCarlos inbox keyring is missing, invalid, or insecure");
    }
}
