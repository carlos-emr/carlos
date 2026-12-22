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
package io.github.carlos_emr.carlos.form.engine.store;

import io.github.carlos_emr.carlos.form.engine.store.RecordChain.Link;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord.Beginning;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

/**
 * {@code native_form_ledger}: one row for each record that an engine wrote. A mapped record and a continuation record are
 * kept under the physical name of their relation, as before, so that everything that protects such rows still finds them.
 */
@Repository
class FormLedgerDao implements FormLedger {
    static final String REVISIONS = "native_form_revision";
    private final StoreJdbc jdbc;
    private final SourceInventory inventory;

    FormLedgerDao(StoreJdbc jdbc, SourceInventory inventory) {
        this.jdbc = jdbc;
        this.inventory = inventory;
    }

    /**
     * Only a release that this engine has saved with can be asked to open the record again. The structured forms of earlier CARLOS releases
     * wrote the same kind of ledger row with a package that nobody can install any more. Their row in the original relation is complete, so it
     * is read like every other row there.
     *
     * @param base record that was edited, 0 when there was none or it is not known
     * @param formKey form of {@code manifest}
     * @param manifest null when no release of this engine wrote the record
     */
    record Pin(int record, int base, String formKey, String manifest, String origin) { }

    @Override
    public void lockPatient(int demographicNo) {
        jdbc.write(() -> jdbc.sql("SELECT demographic_no FROM demographic WHERE demographic_no = ? FOR UPDATE").param(demographicNo).query(Integer.class).optional())
                .orElseThrow(() -> new SecurityException("Patient record access denied"));
    }

    @Override
    public Optional<Receipt> receipt(UUID id) {
        record Found(String table, Receipt receipt) { }
        return jdbc.write(() -> jdbc.sql("""
                SELECT native_table, security_no, provider_no, demographic_no, record_id, source_id, form_key, edition,
                       LOWER(HEX(manifest_sha256)), LOWER(HEX(command_sha256))
                  FROM native_form_ledger WHERE editor_id = ? AND origin = 'MOUNTED' FOR UPDATE""").param(id.toString())
                .query((row, index) -> new Found(row.getString(1), new Receipt(id, row.getInt(2), row.getString(3), row.getInt(4),
                        new RecordRef(row.getString(7), row.getInt(5)), row.getInt(6), row.getString(7), row.getString(8), row.getString(9), row.getString(10))))
                .optional().map(found -> found.table().equals(REVISIONS) ? found.receipt() : withSource(found.receipt(), found.table())));
    }

    private Receipt withSource(Receipt receipt, String table) {
        String source = inventory.keyOf(table, receipt.demographicNo(), receipt.result().id()).orElse(table);
        return new Receipt(receipt.id(), receipt.securityNo(), receipt.providerNo(), receipt.demographicNo(), new RecordRef(source, receipt.result().id()),
                receipt.base(), receipt.formId(), receipt.edition(), receipt.manifest(), receipt.command());
    }

    @Override
    public void write(Receipt receipt) {
        jdbc.write(() -> {
            String table = table(receipt);
            try {
                return jdbc.sql("""
                        INSERT INTO native_form_ledger (native_table, demographic_no, record_id, form_key, edition, manifest_sha256, origin, security_no,
                                                        provider_no, editor_id, source_id, command_sha256, lastUpdateUser)
                        VALUES (?, ?, ?, ?, ?, ?, 'MOUNTED', ?, ?, ?, ?, ?, ?)""")
                        .params(table, receipt.demographicNo(), receipt.result().id(), receipt.formId(), receipt.edition(), HexFormat.of().parseHex(receipt.manifest()),
                                receipt.securityNo(), receipt.providerNo(), receipt.id().toString(), receipt.base(), HexFormat.of().parseHex(receipt.command()), receipt.providerNo())
                        .update();
            } catch (DuplicateKeyException used) {
                throw new StoreRefusal(Code.ALTERED, "The receipt or the record already has a ledger row");
            }
        });
        if (!receipt(receipt.id()).filter(receipt::equals).isPresent()) throw new StoreRefusal(Code.ALTERED, "The receipt was not stored as written");
    }

    private String table(Receipt receipt) {
        // A form id can be the same word as a source key, so the revision itself decides.
        if (receipt.result().source().equals(receipt.formId()) && jdbc.sql("""
                SELECT COUNT(*) FROM native_form_revision r JOIN native_form_instance i ON i.instance_id = r.instance_id
                 WHERE r.revision_id = ? AND r.demographic_no = ? AND r.source_key IS NULL AND i.form_key = ?""")
                .params(receipt.result().id(), receipt.demographicNo(), receipt.formId()).query(Integer.class).single() == 1) return REVISIONS;
        return inventory.find(receipt.result().source()).map(source -> source.relations().get("record").table())
                .orElseThrow(() -> new StoreRefusal(Code.UNAVAILABLE, "NOT_GRANTED: no record of source " + receipt.result().source()));
    }

    Optional<Pin> pin(String table, int demographicNo, int record) {
        return Optional.ofNullable(pins(List.of(table), demographicNo, record).get(table)).map(List::getFirst);
    }

    /** Pins of all records of one patient in the given relations. */
    Map<String, List<Pin>> pins(List<String> tables, int demographicNo) {
        return pins(tables, demographicNo, 0);
    }

    private Map<String, List<Pin>> pins(List<String> tables, int demographicNo, int record) {
        record Row(String table, Pin pin) { }
        if (tables.isEmpty()) return Map.of();
        return jdbc.sql("""
                SELECT l.native_table, l.record_id, COALESCE(l.source_id, 0), IF(r.release_id IS NULL, NULL, l.form_key), LOWER(HEX(r.manifest_sha256)), l.origin
                  FROM native_form_ledger l LEFT JOIN native_form_release r ON r.manifest_sha256 = l.manifest_sha256
                 WHERE l.native_table IN (:tables) AND l.demographic_no = :patient AND (:record = 0 OR l.record_id = :record)""")
                .param("tables", tables).param("patient", demographicNo).param("record", record)
                .query((row, index) -> new Row(row.getString(1), new Pin(row.getInt(2), row.getInt(3), row.getString(4), row.getString(5), origin(row.getString(6))))).list()
                .stream().collect(Collectors.groupingBy(Row::table, Collectors.mapping(Row::pin, Collectors.toList())));
    }

    /** The engine wrote the {@code MOUNTED} rows. The others are verified imports; of those from an earlier CARLOS nobody can say which words the answers were given to. */
    private static String origin(String stored) {
        return switch (stored) {
            case "MOUNTED" -> RecordChain.OWN;
            case "OSCAR19" -> "oscar19";
            default -> RecordChain.UNKNOWN;
        };
    }

    /** Every ledger row of one patient in one original relation. */
    RecordChain chain(String table, int demographicNo) {
        return new RecordChain(table, jdbc.sql("""
                SELECT l.record_id, COALESCE(l.source_id, 0), l.origin, LOWER(HEX(l.manifest_sha256)), r.form_release
                  FROM native_form_ledger l LEFT JOIN native_form_release r ON r.manifest_sha256 = l.manifest_sha256
                 WHERE l.native_table = ? AND l.demographic_no = ?""").params(table, demographicNo)
                .query((row, index) -> new Link(row.getInt(1), row.getInt(2), origin(row.getString(3)), new Beginning(row.getString(4), row.getString(5)))).list());
    }
}
