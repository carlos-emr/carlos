/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for the {@link ClinicalForms} registry of migrated single-table clinical forms
 * (issue #5693).
 *
 * @since 2026-12-26
 */
@Tag("unit")
@Tag("form")
@DisplayName("ClinicalForms registry")
class ClinicalFormsUnitTest {

    @Test
    void shouldHaveNoOriginalWriter_evenWithoutAnInstalledPackage() {
        assertThat(ClinicalForms.forFormClass("MentalHealth")).isEmpty();
        assertThat(FrmRecordFactory.ALLOWED_FORM_CLASSES).doesNotContain("MentalHealth");
        assertThat(new FrmRecordFactory().factory("MentalHealth")).isNull();
    }

    @Test
    void shouldRegisterAllTwentyOneMigratedForms_withUniqueNamesTablesAndViews() {
        assertThat(ClinicalForms.all()).hasSize(21);

        Set<String> formClasses = new HashSet<>();
        Set<String> tables = new HashSet<>();
        Set<String> views = new HashSet<>();

        for (ClinicalFormType<?> type : ClinicalForms.all()) {
            assertThat(formClasses.add(type.formClass())).as("unique formClass %s", type.formClass()).isTrue();
            assertThat(tables.add(type.table())).as("unique table %s", type.table()).isTrue();
            assertThat(type.views()).as("views for %s", type.formClass()).isNotEmpty();
            for (String view : type.views()) {
                assertThat(views.add(view)).as("unique view %s", view).isTrue();
                assertThat(ClinicalForms.forView(view)).contains(type);
            }
            assertThat(ClinicalForms.forFormClass(type.formClass())).contains(type);
            assertThat(FrmRecordFactory.ALLOWED_FORM_CLASSES).contains(type.formClass());
            assertThat(RehabStudyForms.forFormClass(type.formClass())).isEmpty();
        }

        assertThat(ClinicalForms.forFormClass(null)).isEmpty();
        assertThat(ClinicalForms.forFormClass("Unknown")).isEmpty();
        assertThat(ClinicalForms.forView(null)).isEmpty();
        assertThat(ClinicalForms.forView("formbcar")).isEmpty();
    }

    @Test
    void shouldKeepSixDedicatedRecordSubclasses_andRetireFifteenLegacyClasses() {
        long dedicated = ClinicalForms.all().stream().filter(ClinicalFormType::dedicatedRecordClass).count();
        long retired = ClinicalForms.all().stream().filter(t -> !t.dedicatedRecordClass()).count();

        assertThat(dedicated).isEqualTo(6);
        assertThat(retired).isEqualTo(15);
    }
}
