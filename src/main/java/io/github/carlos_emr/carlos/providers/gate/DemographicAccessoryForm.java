/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.providers.gate;

import java.util.List;
import org.springframework.util.CollectionUtils;

/**
 * The encounter window receives the first text for each field, just as the XML writer does.
 * Binding repeated values to one String would join them and show a different text from the saved one.
 */
public record DemographicAccessoryForm(List<String> xml_Problem_List, List<String> xml_Medication,
                                       List<String> xml_Alert, List<String> xml_Family_Social_History) {

    /** An empty text clears a field. An omitted field means the form is incomplete. */
    boolean complete() {
        return !CollectionUtils.isEmpty(xml_Problem_List) && !CollectionUtils.isEmpty(xml_Medication)
                && !CollectionUtils.isEmpty(xml_Alert) && !CollectionUtils.isEmpty(xml_Family_Social_History);
    }
}
