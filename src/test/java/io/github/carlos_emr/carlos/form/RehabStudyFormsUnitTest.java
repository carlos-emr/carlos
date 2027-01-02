/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The form router reaches every rehabilitation-study questionnaire through the typed service,
 * under the {@code form_class} names its pages and encounter registrations already post.
 *
 * @since 2026-11-26
 */
@Tag("unit")
@Tag("form")
@DisplayName("Rehabilitation study form routing")
class RehabStudyFormsUnitTest {
    private static final List<String> FORM_CLASSES = List.of("2MinWalk", "CESD", "Caregiver", "CostQuestionnaire",
            "Falls", "GripStrength", "HomeFalls", "IntakeInfo", "InternetAccess", "LateLifeFDIDisability",
            "LateLifeFDIFunction", "SF36", "SF36Caregiver", "SatisfactionScale", "SelfAdministered", "SelfEfficacy",
            "SelfManagement", "TreatmentPref");

    @Test
    void shouldRegisterTheEighteenRetiredRecordNames_eachOnceAndMarkedRetiredByTheRouter() {
        assertThat(RehabStudyForms.all()).extracting(RehabStudyFormType::formClass)
                .containsExactlyElementsOf(FORM_CLASSES);
        assertThat(RehabStudyForms.all()).extracting(RehabStudyFormType::table).doesNotHaveDuplicates();
        assertThat(RehabStudyForms.all()).extracting(RehabStudyFormType::entity).doesNotHaveDuplicates();
        assertThat(FrmRecordFactory.RETIRED_FORM_CLASSES).containsAll(FORM_CLASSES);
        for (String formClass : FORM_CLASSES) {
            assertThat(RehabStudyForms.forFormClass(formClass).orElseThrow().table())
                    .isEqualToIgnoringCase("form" + formClass);
        }
    }

    @Test
    void shouldNameUniqueRetiredViews_inRehabStudyRegistry() {
        assertThat(RehabStudyForms.all()).extracting(RehabStudyFormType::view).doesNotHaveDuplicates();
        for (RehabStudyFormType<?> type : RehabStudyForms.all()) {
            assertThat(io.github.carlos_emr.carlos.form.gate.FormViewRoutes.resolveInternalViewFromFormLink(type.view()))
                    .isEqualTo("/WEB-INF/jsp/form/" + type.view() + ".jsp");
            assertThat(RehabStudyForms.forView(type.view())).containsSame(type);
        }
        assertThat(RehabStudyForms.forView("formsf36")).isEmpty();
        assertThat(RehabStudyForms.forView(null)).isEmpty();
    }

    @Test
    void shouldRemoveEveryRetiredRecordClass_fromTheClasspath() {
        for (String formClass : FORM_CLASSES) {
            String retired = "io.github.carlos_emr.carlos.form.Frm" + formClass + "Record";
            assertThatThrownBy(() -> Class.forName(retired, false, getClass().getClassLoader()))
                    .as(retired).isInstanceOf(ClassNotFoundException.class);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"sf36", "SF36 ", "Rourke2020", "RhImmuneGlobulin", "FrmSF36Record"})
    void shouldNotMatchOtherNames_exactlyAsTheRouterDoes(String formClass) {
        assertThat(RehabStudyForms.forFormClass(formClass)).isEmpty();
    }

    @Test
    void shouldReturnNullFromFactory_forEveryRetiredQuestionnaire() {
        FrmRecordFactory factory = new FrmRecordFactory();
        for (String formClass : FORM_CLASSES) {
            assertThat(FrmRecordFactory.isRetired(formClass)).isTrue();
            assertThat(factory.factory(formClass)).as(formClass).isNull();
        }
    }
}
