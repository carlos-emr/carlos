/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.persistence;

import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import java.io.Serial;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Coordinates appends to existing native form tables with durable receipts and release pins.
 * All entry points are called through the Spring proxy, including recovery after a lost response.
 * The editor UUID is server-issued. It conveys no permission to save, read or import a chart.
 */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
public class NativeFormLedger {
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,127}");
    private static final Pattern TABLE = Pattern.compile("[A-Za-z][A-Za-z\\d_]{0,63}");
    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

    private final SecurityInfoManager security;
    private final NativeFormLedgerDao ledger;
    private final RecordDirectory records;

    public NativeFormLedger(SecurityInfoManager security, NativeFormLedgerDao ledger, RecordDirectory records) {
        this.security = security;
        this.ledger = ledger;
        this.records = records;
    }

    /** Identifies the verified package by the SHA-256 of its exact manifest bytes. */
    public record Release(String form, String edition, String digest) {
        public Release {
            if (!TOKEN.matcher(form).matches() || !TOKEN.matcher(edition).matches()
                    || !SHA256.matcher(digest).matches()) {
                throw new IllegalArgumentException("Invalid native form release");
            }
        }
    }

    /** Posted values include the operation and every form parameter after transport validation. */
    public record Command(UUID editor, String table, int patient, int source, Release release,
                          Map<String, String> posted) {
        public Command {
            Objects.requireNonNull(editor);
            Objects.requireNonNull(release);
            checkKey(table, patient, source, true);
            posted = Map.copyOf(posted);
        }

        @Override public String toString() { return "Command[redacted]"; }
    }

    public enum ImportSource { OSCAR19, CARLOS }

    /** Server-side import evidence only. No controller may bind this from a browser request. */
    public record ImportedRow(String table, int patient, int record, Release release, ImportSource origin) {
        public ImportedRow {
            checkKey(table, patient, record, false);
            Objects.requireNonNull(release);
            Objects.requireNonNull(origin);
        }

        @Override public String toString() { return "ImportedRow[redacted]"; }
    }

    /** A reused command or a change to immutable provenance requires explicit resolution. */
    public static final class Conflict extends IllegalStateException {
        @Serial private static final long serialVersionUID = 1L;

        private Conflict() {
            super("The saved form identity or submission does not match");
        }
    }

    record Actor(int account, String provider) {
        @Override public String toString() { return "Actor[redacted]"; }
    }

    /**
     * Serializes concurrent attempts on the same patient lock used by native adapters.
     * The callback must check the opening ticket and append on this same transaction.
     * It is never executed on recovery. A failed insert rolls back the adapter's changes too.
     *
     * @return the positive ID assigned to this save, including on an exact retry
     */
    public int save(LoggedInInfo actor, Command command, IntSupplier append) {
        return save(actor, command, Set.of(), append);
    }

    /**
     * The adapter supplies every additional physical table it writes, including optional
     * archive, note and child tables. Neither client input nor the package selects these names.
     * An old installation with a nontransactional table must fail before the first clinical write.
     */
    public int save(LoggedInInfo actor, Command command, Set<String> additionalTables, IntSupplier append) {
        var owner = authorize(actor, command.patient(), true);
        ledger.lockPatient(command.patient());
        var previous = ledger.receipt(command.editor(), true);
        if (previous.isPresent()) return previous.get().recover(owner, command);
        if (command.source() > 0) {
            var origin = ledger.pin(command.table(), command.patient(), command.source(), true);
            if (origin.isPresent() && !origin.get().release().equals(command.release())) throw new Conflict();
        }
        OriginalFormTable.requireWritable(records, command.table());
        requireTransactional(command.table(), additionalTables);
        int result = append.getAsInt();
        if (result <= 0 || result == command.source()) {
            throw new IllegalStateException("Native form adapter did not append a version");
        }
        ledger.insert(owner, command, result, fingerprint(owner, command, result));
        return result;
    }

    /**
     * Reauthorize before lookup. The retained table and release permit exact recovery even
     * when the package is offline. Empty means no committed receipt, never a failed lookup.
     */
    public OptionalInt replay(LoggedInInfo actor, UUID editor, int patient, int source, Map<String, String> posted) {
        Objects.requireNonNull(editor);
        if (source < 0) throw new IllegalArgumentException("Invalid source");
        var owner = authorize(actor, patient, true);
        var previous = ledger.receipt(editor, false);
        if (previous.isEmpty()) return OptionalInt.empty();
        var receipt = previous.get();
        var command = new Command(editor, receipt.table(), patient, source, receipt.release(), posted);
        return OptionalInt.of(receipt.recover(owner, command));
    }

    /**
     * Installation check for the trusted route registry. Once any version is pinned, a missing
     * release policy must never silently redirect that table to an incompatible legacy writer.
     * Returns no identifiers and grants no permission to open any chart.
     */
    @Transactional(readOnly = true)
    public boolean hasReferences(String table) {
        if (table == null || !TABLE.matcher(table).matches()) {
            throw new IllegalArgumentException("Invalid native form table");
        }
        return ledger.hasReferences(table);
    }

    /**
     * Fallback check for a known chart. The caller must independently authorize the chart and
     * verify ownership before opening it. Zero selects the chart-wide check for latest selectors.
     */
    @Transactional(readOnly = true)
    public boolean hasReferences(String table, int patient, int record) {
        checkKey(table, patient, record, true);
        return ledger.hasReferences(table, patient, record);
    }

    /** The caller still verifies ownership of the clinical row through its trusted adapter. */
    public Optional<Release> provenance(LoggedInInfo actor, String table, int patient, int record) {
        checkKey(table, patient, record, false);
        authorize(actor, patient, false);
        return ledger.pin(table, patient, record, false).map(Pin::release);
    }

    /**
     * Bind an already imported version only after the trusted import adapter verifies its
     * ownership, source evidence and exact approved manifest under the patient lock.
     * Idempotent for the same evidence. Never invoked by rendering or by first save.
     *
     * @return true on a new binding, false for a previously verified identical binding
     */
    public boolean bindImported(LoggedInInfo actor, ImportedRow row, Predicate<ImportedRow> verify) {
        var owner = authorize(actor, row.patient(), true);
        ledger.lockPatient(row.patient());
        if (!verify.test(row)) throw new Conflict();
        var previous = ledger.pin(row.table(), row.patient(), row.record(), true);
        if (previous.isPresent()) {
            if (!previous.get().equals(new Pin(row.release(), row.origin().name()))) throw new Conflict();
            return false;
        }
        // The imported form itself is read only. Only the provenance binding is written.
        requireTransactional("native_form_ledger", Set.of());
        ledger.insertImport(owner, row);
        return true;
    }

    record Pin(Release release, String origin) {}

    record Receipt(Actor owner, String table, int patient, int source, int result,
                   Release release, byte[] digest) {
        Receipt {
            digest = digest == null ? null : digest.clone();
        }

        @Override public byte[] digest() { return digest == null ? null : digest.clone(); }

        @Override public boolean equals(Object obj) {
            return this == obj || obj instanceof Receipt other
                    && patient == other.patient && source == other.source && result == other.result
                    && Objects.equals(owner, other.owner) && Objects.equals(table, other.table)
                    && Objects.equals(release, other.release) && Arrays.equals(digest, other.digest);
        }

        @Override public int hashCode() {
            return Objects.hash(owner, table, patient, source, result, release, Arrays.hashCode(digest));
        }

        int recover(Actor actor, Command command) {
            if (!owner.equals(actor) || patient != command.patient()) {
                throw new SecurityException("Native form access denied");
            }
            if (source != command.source() || !table.equals(command.table()) || !release.equals(command.release())
                    || !MessageDigest.isEqual(digest, fingerprint(actor, command, result))) throw new Conflict();
            return result;
        }

        @Override public String toString() { return "Receipt[redacted]"; }
    }

    private Actor authorize(LoggedInInfo actor, int patient, boolean write) {
        var account = actor == null ? null : actor.getLoggedInSecurity();
        if (account == null || account.getSecurityNo() == null || account.getSecurityNo() <= 0
                || actor.getLoggedInProviderNo() == null || actor.getLoggedInProviderNo().isBlank()) {
            throw new SecurityException("Authenticated actor required");
        }
        String chart = Integer.toString(patient);
        PatientRecordAccess.require(security, actor, chart, "_form", "r");
        PatientRecordAccess.require(security, actor, chart, "_demographic", "r");
        if (write) PatientRecordAccess.require(security, actor, chart, "_form", "w");
        return new Actor(account.getSecurityNo(), actor.getLoggedInProviderNo());
    }

    private void requireTransactional(String table, Set<String> additionalTables) {
        var required = new TreeSet<>(additionalTables);
        required.add(table);
        required.add("native_form_ledger");
        required.add("demographic");
        if (required.stream().anyMatch(name -> !TABLE.matcher(name).matches())) {
            throw new IllegalArgumentException("Invalid native form table");
        }
        ledger.requireTransactional(required);
    }

    private static void checkKey(String table, int patient, int recordId, boolean allowNew) {
        if (table == null || !TABLE.matcher(table).matches() || patient <= 0 || recordId < (allowNew ? 0 : 1)) {
            throw new IllegalArgumentException("Invalid native form reference");
        }
    }

    // Keep this encoding stable for the retention period. A digest binds both the command and
    // its result. Sorting removes transport order, while length prefixes preserve exact strings.
    private static byte[] fingerprint(Actor actor, Command command, int result) {
        final MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 unavailable", failure);
        }
        encode(digest, "native-form-save-v1");
        encode(digest, command.editor().toString());
        encode(digest, Integer.toString(actor.account()));
        encode(digest, actor.provider());
        encode(digest, command.table());
        encode(digest, Integer.toString(command.patient()));
        encode(digest, Integer.toString(command.source()));
        encode(digest, command.release().form());
        encode(digest, command.release().edition());
        encode(digest, command.release().digest());
        encode(digest, Integer.toString(result));
        new TreeMap<>(command.posted()).forEach((key, value) -> {
            encode(digest, key);
            encode(digest, value);
        });
        return digest.digest();
    }

    private static void encode(MessageDigest digest, String text) {
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(text)) {
            throw new IllegalArgumentException("Invalid native form text encoding");
        }
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        digest.update((byte) (bytes.length >>> 24));
        digest.update((byte) (bytes.length >>> 16));
        digest.update((byte) (bytes.length >>> 8));
        digest.update((byte) bytes.length);
        digest.update(bytes);
    }
}
