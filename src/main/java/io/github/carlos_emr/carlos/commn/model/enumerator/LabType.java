/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * SPDX-FileCopyrightText: 2001-2002 Department of Family Medicine, McMaster University
 * SPDX-FileCopyrightText: 2024 Colcamex Resources Inc.
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.model.enumerator;

/**
 * Lab type values used for initialization of a matching handler/parser for
 * processing incoming lab reports.
 */
public enum LabType {
    ALPHA,
    CML,
    EPSILON,
    ExcellerisON,
    PATHL7,
    EXCELLERIS,
    GDML,
    HHSEMR,
    HRMXML,
    IHAPOI,
    MDS,
    HL7,
    OLIS_HL7,
    SIOUX,
    Spire,
    OUL_R21,
    ORU_R01,
    BIOTEST,
    CLS,
    CDL,
    TRUENORTH,
    MEDITECH
}
