/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("unit")
@Tag("form")
class LabCoverageUnitTest {
    @Test
    void shouldShowEveryConflictingTest_withoutChangingEarlierEditionsOrOtherForms() {
        var values = Map.of("vitd_uninsured", "checked", "vitd_insured", "1",
                "psa_insured", "on", "psa_uninsured", "checked=\"checked\"");
        assertThat(LabCoverage.warning("LabReq10", values::get)).get().asString()
                .contains("PSA", "Vitamin D", "before saving or printing");
        assertThat(LabCoverage.warning("LabReq07", values::get)).get().asString()
                .contains("PSA").doesNotContain("Vitamin D");
        assertThat(LabCoverage.warning("LabReq", values::get)).isEmpty();
        assertThat(LabCoverage.warning("CounselingNote", values::get)).isEmpty();
        assertThat(LabCoverage.warning(null, values::get)).isEmpty();
    }

    @Test
    void shouldMaskInheritedDeclarations_whenOpeningADetachedDraft() {
        var original = new Properties();
        original.setProperty("psa_insured", "on");
        original.setProperty("vitd_uninsured", "unknown");
        var draft = new Properties(original);
        var messages = new ArrayList<String>();
        LabCoverage.reviewDraft("LabReq10", draft, messages);
        assertThat(draft.getProperty("psa_insured")).isEmpty();
        assertThat(draft.getProperty("vitd_uninsured")).isEmpty();
        assertThat(messages).hasSize(2).allSatisfy(note -> assertThat(note).contains("coverage manually"));
        assertThat(original).containsEntry("psa_insured", "on").containsEntry("vitd_uninsured", "unknown");
    }

    @Test
    void shouldBlockOutright_whenAnyCoverageGroupConflictsOrIsUnreadable() {
        var conflictWithUnrelatedEdit = Map.of(
                "aci", "FAKE updated note",
                "psa_insured", "checked='checked'",
                "psa_uninsured", "checked='checked'");
        var conflictError = assertThrows(LabCoverage.ConflictException.class,
                () -> LabCoverage.validateSubmission("LabReq07", conflictWithUnrelatedEdit));
        assertThat(conflictError.getMessage()).contains("PSA", "payment");

        var invalid = Map.of("aci", "FAKE updated note", "vitd_insured", "2");
        assertThrows(LabCoverage.ConflictException.class,
                () -> LabCoverage.validateSubmission("LabReq10", invalid));

        var candidate = new Properties();
        candidate.putAll(invalid);
        var error = assertThrows(LabCoverage.ConflictException.class,
                () -> LabCoverage.validateSubmission("LabReq10", candidate));
        assertThat(error.getMessage()).contains("Vitamin D", "payment");
        assertThat(candidate).containsEntry("vitd_insured", "2");
    }

    @Test
    void shouldAllowSubmission_whenAtMostOneOptionIsChosenPerTest() {
        assertDoesNotThrow(() -> LabCoverage.validateSubmission("LabReq10",
                Map.of("psa_insured", "on", "vitd_uninsured", "checked='checked'")));
        assertDoesNotThrow(() -> LabCoverage.validateSubmission("LabReq10",
                Map.of("aci", "FAKE routine panel")));
        assertThat(LabCoverage.flag(null)).isFalse();
        assertDoesNotThrow(() -> LabCoverage.validateSubmission("LabReq10",
                Map.of("psa_insured", "on", "psa_uninsured", "off")));
        var validProps = new Properties();
        validProps.setProperty("psa_insured", "on");
        assertDoesNotThrow(() -> LabCoverage.validateSubmission("LabReq07", validProps));
    }
}
