/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.flowsheet;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;

/**
 * The form for a new flowsheet.
 *
 * @param template the flowsheet to start from, or blank for an empty one
 * @param scope whether the flowsheet is for the clinic, for one provider or for one patient
 * @param triggers the diagnoses that offer the flowsheet, as {@code icd9:250,icd9:401}
 */
public record FlowsheetForm(String name, String template, String scope, String providerNo, Integer demographicNo,
                            String triggers, String recommendationColour, String warningColour) {

    /**
     * Without the provider or the patient whom it is for, a flowsheet would be offered to nobody. Without a scope it
     * would be offered to the whole clinic, but stand in no list of the flowsheet manager.
     */
    boolean namesWhomItIsFor() {
        if (FlowSheetUserCreated.isProviderScope(scope)) {
            return StringUtils.isNotBlank(providerNo);
        }
        return FlowSheetUserCreated.SCOPE_PATIENT.equals(scope) ? demographicNo != null
                : FlowSheetUserCreated.SCOPE_CLINIC.equals(scope);
    }
}
