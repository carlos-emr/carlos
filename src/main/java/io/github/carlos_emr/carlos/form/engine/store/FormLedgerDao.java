/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
import io.github.carlos_emr.carlos.form.model.nativeforms.NativeFormLedger;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Tuple;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

/**
 * {@code native_form_ledger}: one row for each record that an engine wrote. A mapped record and a continuation record are
 * kept under the physical name of their relation, as before, so that everything that protects such rows still finds them.
 */
@Repository
class FormLedgerDao implements FormLedger {
    static final String REVISIONS = "native_form_revision";
    private final FormPersistence persistence;
    private final SourceInventory inventory;

    FormLedgerDao(FormPersistence persistence, SourceInventory inventory) {
        this.persistence = persistence;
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
        if (persistence.write(() -> persistence.em.createNativeQuery("SELECT demographic_no FROM demographic WHERE demographic_no = ? FOR UPDATE")
                .setParameter(1, demographicNo).getSingleResultOrNull()) == null) throw new SecurityException("Patient record access denied");
    }

    @Override
    public Optional<Receipt> receipt(UUID id) {
        return persistence.write(() -> Optional.ofNullable(persistence.em.createQuery("""
                select l from NativeFormLedger l where l.editorId = :id and l.origin = 'MOUNTED'
                """, NativeFormLedger.class).setParameter("id", id.toString()).setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getSingleResultOrNull()).map(row -> {
                    Receipt receipt = new Receipt(id, row.securityNo(), row.providerNo(), row.demographicNo(),
                            new RecordRef(row.formKey(), row.recordId()), row.sourceId() == null ? 0 : row.sourceId(), row.formKey(), row.edition(),
                            HexFormat.of().formatHex(row.manifestSha256()), HexFormat.of().formatHex(row.commandSha256()));
                    return row.nativeTable().equals(REVISIONS) ? receipt : withSource(receipt, row.nativeTable());
                }));
    }

    private Receipt withSource(Receipt receipt, String table) {
        String source = inventory.keyOf(table, receipt.demographicNo(), receipt.result().id()).orElse(table);
        return new Receipt(receipt.id(), receipt.securityNo(), receipt.providerNo(), receipt.demographicNo(), new RecordRef(source, receipt.result().id()),
                receipt.base(), receipt.formId(), receipt.edition(), receipt.manifest(), receipt.command());
    }

    @Override
    public void write(Receipt receipt) {
        persistence.write(() -> {
            String table = table(receipt);
            try {
                return persistence.insert(new NativeFormLedger(table, receipt.demographicNo(), receipt.result().id(), receipt.formId(),
                        receipt.edition(), HexFormat.of().parseHex(receipt.manifest()), "MOUNTED", receipt.securityNo(), receipt.providerNo(),
                        receipt.id().toString(), receipt.base(), HexFormat.of().parseHex(receipt.command())));
            } catch (PersistenceException failure) {
                if (StoreRefusal.vendorCode(failure) != 1062) throw failure;
                throw new StoreRefusal(Code.ALTERED, "The receipt or the record already has a ledger row");
            }
        });
        if (!receipt(receipt.id()).filter(receipt::equals).isPresent()) throw new StoreRefusal(Code.ALTERED, "The receipt was not stored as written");
    }

    private String table(Receipt receipt) {
        // A form id can be the same word as a source key, so the revision itself decides.
        if (receipt.result().source().equals(receipt.formId()) && persistence.em.createQuery("""
                select count(r) from NativeFormRevision r join NativeFormInstance i on i.instanceId = r.instanceId
                 where r.revisionId = :id and r.demographicNo = :patient and r.sourceKey is null and i.formKey = :form
                """, Long.class).setParameter("id", receipt.result().id()).setParameter("patient", receipt.demographicNo())
                .setParameter("form", receipt.formId()).getSingleResult() == 1) return REVISIONS;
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
        return persistence.em.createQuery("""
                select l.nativeTable, l.recordId, coalesce(l.sourceId, 0), l.formKey, r.manifestSha256, l.origin
                  from NativeFormLedger l left join NativeFormRelease r on r.manifestSha256 = l.manifestSha256
                 where l.nativeTable in :tables and l.demographicNo = :patient and (:record = 0 or l.recordId = :record)
                """, Tuple.class).setParameter("tables", tables).setParameter("patient", demographicNo).setParameter("record", record)
                .getResultList().stream().map(row -> new Row(row.get(0, String.class), new Pin(row.get(1, Integer.class),
                        row.get(2, Integer.class), row.get(4) == null ? null : row.get(3, String.class),
                        row.get(4) == null ? null : HexFormat.of().formatHex(row.get(4, byte[].class)), origin(row.get(5, String.class)))))
                .collect(Collectors.groupingBy(Row::table, Collectors.mapping(Row::pin, Collectors.toList())));
    }

    private static String origin(String stored) {
        return switch (stored) {
            case "MOUNTED" -> RecordChain.OWN;
            case "OSCAR19" -> "oscar19";
            default -> RecordChain.UNKNOWN;
        };
    }

    /** Every ledger row of one patient in one original relation. */
    RecordChain chain(String table, int demographicNo) {
        return new RecordChain(table, persistence.em.createQuery("""
                select l.recordId, coalesce(l.sourceId, 0), l.origin, l.manifestSha256, r.formRelease
                  from NativeFormLedger l left join NativeFormRelease r on r.manifestSha256 = l.manifestSha256
                 where l.nativeTable = :table and l.demographicNo = :patient
                """, Tuple.class).setParameter("table", table).setParameter("patient", demographicNo)
                .getResultList().stream().map(row -> new Link(row.get(0, Integer.class), row.get(1, Integer.class),
                        origin(row.get(2, String.class)), new Beginning(HexFormat.of().formatHex(row.get(3, byte[].class)), row.get(4, String.class)))).toList());
    }
}
