/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import java.util.Optional;

/**
 * Reviewed locations for the laboratory pilot in both provincial schemas.
 *
 * <p>These roles describe columns, not eligibility for conversion. The same table can
 * hold other feeds, manual entries or a generated mirror. Confirm source, patient,
 * report version, occurrence and access before using any row. A legacy projection
 * cannot establish source precision, an offset or an instant.
 */
public enum TemporalFields {
    /** Lexical report sort key. EPSILON can fall back from service to message time. */
    REPORT_SORT_KEY("hl7TextInfo", "obr_date"),

    /** Local measurement projection. Retain the source observation separately. */
    OBSERVATION("measurements", "dateObserved"),

    /** Historical copy. Link through originalId without replacing the archived value. */
    ARCHIVED_OBSERVATION("measurementsDeleted", "dateObserved"),

    /** Read the structured CDS value and its precision together, including blocked status. */
    CDS_COLLECTION("cds_laboratory_result", "collectionDate", "collectionPrecision"),

    /** Requisition has its own precision and must remain distinct from collection. */
    CDS_REQUISITION("cds_laboratory_result", "requisitionDate", "requisitionPrecision");

    private final String table;
    private final String column;
    private final String precisionColumn;

    TemporalFields(String table, String column) {
        this(table, column, null);
    }

    TemporalFields(String table, String column, String precisionColumn) {
        this.table = table;
        this.column = column;
        this.precisionColumn = precisionColumn;
    }

    /** {@return the physical table containing this role} */
    public String table() {
        return table;
    }

    /** {@return the physical column holding the temporal value} */
    public String column() {
        return column;
    }

    /** {@return the source precision column, or empty for legacy projections without one} */
    public Optional<String> precisionColumn() {
        return Optional.ofNullable(precisionColumn);
    }
}
