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
package io.github.carlos_emr.carlos.form;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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

        var printed = new Properties();
        printed.putAll(invalid);
        var printError = assertThrows(LabCoverage.ConflictException.class,
                () -> LabCoverage.preparePrint("LabReq10", printed));
        assertThat(printError.getMessage()).contains("Vitamin D", "payment");
        assertThat(printed).containsEntry("vitd_insured", "2");
    }

    @Test
    void shouldAllowSubmission_whenAtMostOneOptionIsChosenPerTest() {
        assertDoesNotThrow(() -> LabCoverage.validateSubmission("LabReq10",
                Map.of("psa_insured", "on", "vitd_uninsured", "checked='checked'")));
        assertDoesNotThrow(() -> LabCoverage.validateSubmission("LabReq10",
                Map.of("aci", "FAKE routine panel")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "off"})
    void shouldLeaveUnselectedBoxesBlank_whenLegacyPdfTreatsAllNonEmptyValuesAsChecked(String unset) {
        var projection = new Properties();
        projection.setProperty("psa_insured", "checked='checked'");
        projection.setProperty("psa_uninsured", unset);
        projection.setProperty("vitd_insured", unset);
        projection.setProperty("otherTest", "0");
        LabCoverage.preparePrint("LabReq10", projection);
        assertThat(projection).containsEntry("psa_insured", "checked='checked'")
                .containsEntry("psa_uninsured", "").containsEntry("vitd_insured", "")
                .containsEntry("otherTest", "0").doesNotContainKey("vitd_uninsured");
    }
}
