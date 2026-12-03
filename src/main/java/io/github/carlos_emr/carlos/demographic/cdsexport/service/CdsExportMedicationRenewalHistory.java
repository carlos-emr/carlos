/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeBaselineCodec;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowState;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTextRowDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportRetainedIndexDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver.State;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsMedicationRenewalHistory;
import io.github.carlos_emr.carlos.utility.CdsImportKeys;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Resolves dispensing units from the authenticated export capture. */
final class CdsExportMedicationRenewalHistory {
    private final CdsMedicationRenewalHistory history;

    CdsExportMedicationRenewalHistory(CdsMedicationRenewalHistory history) {
        this.history = history;
    }
    private final Map<Integer, State> sourceStates = new HashMap<>();

    CdsMedicationRenewalHistory.Origin recordOrder(int patient, CdsExportCapturedTextRowDto row) throws IOException {
        return history.recordOrder(order(patient, row));
    }

    static Drug order(int patient, CdsExportCapturedTextRowDto row) throws IOException {
        var fields = row.fields();
        if (!Integer.toString(patient).equals(fields.get("demographic_no")) || fields.get("drugid") == null) {
            throw new IOException("CDS_EXPORT_MEDICATION_RENEWAL_SCOPE_INVALID");
        }
        var order = new Drug();
        order.setId(Integer.parseInt(fields.get("drugid")));
        order.setDemographicId(patient);
        order.setGcnSeqNo(fields.get("GCN_SEQNO"));
        order.setRegionalIdentifier(fields.get("regional_identifier"));
        order.setBrandName(fields.get("BN"));
        order.setGenericName(fields.get("GN"));
        order.setCustomName(fields.get("customName"));
        order.setDrugForm(fields.get("drug_form"));
        order.setUnitName(fields.get("unitName"));
        order.setCdsCurrentness(fields.get("cds_currentness"));
        order.setArchived("1".equals(fields.get("archived")));
        order.setArchivedReason(fields.get("archived_reason"));
        order.setCreateDate(transitionTime(fields.get("create_date")));
        order.setArchivedDate(transitionTime(fields.get("archived_date")));
        return order;
    }

    /** Compare SQL DATETIME wall clocks without applying the export server's time zone. */
    private static java.util.Date transitionTime(String captured) {
        if (captured == null) return null;
        try {
            var time = java.time.LocalDateTime.parse(captured.replace(' ', 'T'));
            return java.util.Date.from(time.toInstant(java.time.ZoneOffset.UTC));
        } catch (java.time.DateTimeException invalid) {
            // A zero or malformed legacy date cannot attest to a renewal event.
            return null;
        }
    }

    State dispensingUnitState(CdsExportRetainedIndexDto index, Map<String, String> imported,
            String currentId, CdsMedicationRenewalHistory.Origin evidence) throws IOException {
        // Competing sources agree on product and unit text: the unit is proven when every one is,
        // and withheld when any differs or none can be named (issue #6480).
        State shared = null;
        for (Drug source : evidence.sources()) {
            State state = sourceDispensingUnitState(index, imported, currentId, source);
            if (shared == null) shared = state;
            else if (shared != state) return State.UNCONFIRMED;
        }
        return shared != null ? shared : evidence.ambiguous() ? State.UNCONFIRMED : State.CONFIRMED;
    }

    private State sourceDispensingUnitState(CdsExportRetainedIndexDto index, Map<String, String> imported,
            String currentId, Drug origin) throws IOException {
        if (currentId.equals(origin.getId().toString())) return State.CONFIRMED;
        State known = sourceStates.get(origin.getId());
        if (known != null) return known;
        State state = sourceState(index, imported.get(origin.getId().toString()), origin);
        sourceStates.put(origin.getId(), state);
        return state;
    }

    private static State sourceState(CdsExportRetainedIndexDto index, String address, Drug origin) throws IOException {
        if (address == null) return State.UNCONFIRMED;
        var original = new CdsExportRetainedPreparationReader().medication(index, address).value().source();
        String run = address.substring(0, 36);
        String key = address.substring(37);
        var unit = index.tables().get("cds_import_unit").get(CdsImportKeys.hash(run, key)).fields();
        // Receipt verification has already authenticated the retained baseline for this capture.
        CdsNativeRowState baseline = null;
        if (unit.get("native_baseline") != null) {
            baseline = CdsNativeBaselineCodec.decode(unit.get("native_baseline"),
                    unit.get("target_references"), unit.get("target_digest")).rows().stream()
                    .filter(row -> row.table().equals("drugs") && row.id().equals(origin.getId().toString()))
                    .findFirst().orElse(null);
            if (baseline == null) return State.UNCONFIRMED;
        }
        return CdsImportedDispenseUnitResolver.fromVerifiedSource(origin, original.doseUnit(), original.quantityUnit(), baseline);
    }
}
