/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.commn.model.CdsClinicalException;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeExtensionContract;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.*;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsInputException;
import java.io.*;
import java.util.*;

/** Exact versioned CPP carriers. Invalid known values never default to an active note. */
final class CdsHistoryResidualReader {
    private static final Set<String> KNOWN =
            Set.of(
                    CdsNativeExtensionContract.HISTORY_ARCHIVED,
                    CdsNativeExtensionContract.HISTORY_PERSONAL_NARRATIVE,
                    CdsNativeExtensionContract.HISTORY_NARRATIVE,
                    CdsNativeExtensionContract.PATIENT_ALERT);
    private static final Set<String> CPP =
            Set.of(
                    "PersonalHistory",
                    "FamilyHistory",
                    "PastHealth",
                    "ProblemList",
                    "RiskFactors",
                    "AlertsAndSpecialNeeds");
    private final CdsFieldParser fields;

    CdsHistoryResidualReader(CdsFieldParser fields) {
        this.fields = Objects.requireNonNull(fields);
    }

    /**
     * @param screening a PastHealth entry carrying the CARLOS prevention marker
     * @param personalNarrative the earlier raw PersonalHistory narrative carrier, or null
     * @param narrative the encoded narrative carrier (PersonalHistory, or another CPP item whose
     *     text did not fit its description element), or null; the persister uses it only when
     *     the description element is absent, and in preference to the raw carrier
     * @param alert the exact patient Alert carried beside an AlertDescription that could not
     *     hold it, or null; the persister uses it only after proving it against the element
     * @param revisionDetails the item's {@code CARLOS.NativeHistory.v1} revision details, or
     *     null: the last such element in document order (a sender that edited an imported item
     *     writes its own after the one it received). It carries the exact text of an item whose
     *     element shows U+FFFD; the persister uses it only after proving it against the element
     */
    record NativeState(
            boolean archived,
            boolean screening,
            CdsFieldDto personalNarrative,
            CdsFieldDto narrative,
            CdsFieldDto alert,
            CdsFieldDto revisionDetails) {}

    NativeState read(CdsRecordDto record) throws IOException {
        if (!CPP.contains(record.section())) return new NativeState(false, false, null, null, null, null);
        var state = new State(record);
        try {
            fields.forEachField(
                    record,
                    field -> {
                        try {
                            state.accept(field);
                        } catch (IOException failure) {
                            throw new UncheckedIOException(failure);
                        }
                    });
            state.finish();
            return new NativeState(
                    Boolean.TRUE.equals(state.archived),
                    state.screening,
                    state.personalNarrative,
                    state.narrative,
                    state.alert,
                    state.revisionDetails);
        } catch (UncheckedIOException failure) {
            throw failure.getCause();
        }
    }

    private final class State {
        private final CdsRecordDto record;
        private final Map<String, CdsFieldDto> values = new HashMap<>();
        private final Set<String> seen = new HashSet<>();
        private String group;
        private Boolean archived;
        private boolean screening;
        private CdsFieldDto personalNarrative;
        private CdsFieldDto narrative;
        private CdsFieldDto alert;
        private CdsFieldDto revisionDetails;

        State(CdsRecordDto record) {
            this.record = record;
        }

        void accept(CdsFieldDto field) throws IOException {
            if (!Set.of("cds", "cds_dt").contains(field.namespace())) return;
            int slash = field.path().lastIndexOf('/');
            if (slash < 0) return;
            String parent = field.path().substring(0, slash);
            if (!CdsFieldParser.unindexed(parent).equals("ResidualInfo/DataElement")) return;
            String leaf = CdsFieldParser.unindexed(field.path().substring(slash + 1));
            if (!Set.of("Name", "DataType", "Content").contains(leaf)) return;
            if (!parent.equals(group)) {
                finish();
                values.clear();
                group = parent;
            }
            if (!field.kind().equals("TEXT") || values.putIfAbsent(leaf, field) != null) invalid();
        }

        void finish() throws IOException {
            var descriptor = values.get("Name");
            if (descriptor == null) return;
            String name;
            try {
                name = fields.readToken(record, descriptor, 64);
            } catch (CdsInputException capacity) {
                if (!capacity.code().equals("CDS_TARGET_TEXT_CAPACITY_EXCEEDED")) throw capacity;
                fields.verifyLogicalValue(record, descriptor);
                return;
            }
            // A screening is filed as PastHealth. Only the marker identifies it here.
            // No date or other clinical field is taken from the residual JSON.
            if (name.equals(CdsNativeExtensionContract.PREVENTION_SOURCE_CONTEXT)
                    && record.section().equals("PastHealth")
                    && values.keySet().equals(Set.of("Name", "DataType", "Content"))
                    && isString(record, values.get("DataType"))) screening = true;
            if (name.equals(CdsNativeExtensionContract.NATIVE_HISTORY)) {
                // Not one of the interpreted markers: an element that is not a readable string
                // carrier is left as source data, never a reason to refuse the record. The
                // persister proves what it reads before using it.
                if (values.keySet().equals(Set.of("Name", "DataType", "Content"))
                        && isString(record, values.get("DataType")))
                    revisionDetails = values.get("Content");
                values.clear();
                return;
            }
            if (!KNOWN.contains(name)) return;
            if (!seen.add(name) || !values.keySet().equals(Set.of("Name", "DataType", "Content")))
                invalid();
            boolean archive = name.equals(CdsNativeExtensionContract.HISTORY_ARCHIVED);
            String type = fields.readToken(record, values.get("DataType"), 7);
            if (!type.equals(
                    archive
                            ? CdsNativeExtensionContract.BOOLEAN_TYPE
                            : CdsNativeExtensionContract.STRING_TYPE)) invalid();
            if (archive) {
                String value = fields.readToken(record, values.get("Content"), 5);
                archived =
                        switch (value) {
                            case "true", "1" -> true;
                            case "false", "0" -> false;
                            default -> throw invalidValue();
                        };
            } else if (name.equals(CdsNativeExtensionContract.HISTORY_PERSONAL_NARRATIVE)) {
                if (!record.section().equals("PersonalHistory")) invalid();
                personalNarrative = values.get("Content");
            } else if (name.equals(CdsNativeExtensionContract.PATIENT_ALERT)) {
                if (!record.section().equals("AlertsAndSpecialNeeds")) invalid();
                alert = values.get("Content");
            } else narrative = values.get("Content");
            values.clear();
        }
    }

    private boolean isString(CdsRecordDto record, CdsFieldDto type) throws IOException {
        try {
            return CdsNativeExtensionContract.STRING_TYPE.equals(fields.readToken(record, type, 7));
        } catch (CdsInputException capacity) {
            if (!capacity.code().equals("CDS_TARGET_TEXT_CAPACITY_EXCEEDED")) throw capacity;
            return false;
        }
    }

    private static CdsClinicalException invalidValue() {
        return new CdsClinicalException("CDS_HISTORY_NATIVE_STATE_REQUIRES_REVIEW", "ResidualInfo");
    }

    private static void invalid() {
        throw invalidValue();
    }
}
