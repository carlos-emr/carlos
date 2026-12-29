/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form.gate;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.form.Growth0To36FormService;
import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.RehabStudyForms;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The view gate refuses a typed form page's record before the page renders (issue #5693).
 *
 * @since 2026-11-26
 */
@Tag("unit")
@Tag("form")
@DisplayName("Form view version validator")
class FormViewVersionValidatorUnitTest {
    private RehabStudyFormService rehabStudyForms;
    private Growth0To36FormService growthForms;
    private ClinicalFormService clinicalForms;
    private LoggedInInfo actor;
    private FormViewVersionValidator validator;

    @BeforeEach
    void prepare() {
        rehabStudyForms = mock(RehabStudyFormService.class);
        growthForms = mock(Growth0To36FormService.class);
        clinicalForms = mock(ClinicalFormService.class);
        actor = mock(LoggedInInfo.class);
        validator = new FormViewVersionValidator(() -> rehabStudyForms, () -> growthForms, () -> clinicalForms);
    }

    @Test
    void shouldAskTheQuestionnaireService_beforeARehabilitationStudyPageRenders() {
        var sf36 = RehabStudyForms.forFormClass("SF36").orElseThrow();
        doThrow(new SecurityException("missing required sec object (_form)"))
                .when(rehabStudyForms).requireReadable(actor, sf36, 123, 44);
        assertThatThrownBy(() -> validator.requireReadable("formSF36", actor, "123", "44"))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_form)");
        verifyNoInteractions(growthForms, clinicalForms);
    }

    @Test
    void shouldCheckAccessToTheNewFormsPatient_whenNoVersionIsNamed() {
        var intake = RehabStudyForms.forFormClass("IntakeInfo").orElseThrow();
        validator.requireReadable("formintakeinfo", actor, "123", "0");
        verify(rehabStudyForms).requireReadable(actor, intake, 123, 0);
        verifyNoInteractions(growthForms, clinicalForms);
    }

    @Test
    void shouldAskTheGrowthService_beforeTheGrowthPageRenders() {
        validator.requireReadable("formGrowth0_36", actor, "123", "44");
        verify(growthForms).requireReadable(actor, 123, 44);
        verifyNoInteractions(rehabStudyForms, clinicalForms);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "formadfv2, AdfV2",
            "formannualfemale, Annual",
            "formmhreferral, MentalHealth",
            "formDischargeSummaryPrint, DischargeSummary",
            "formchf, chf"
    })
    void shouldAskTheClinicalFormService_beforeAMigratedClinicalFormPageRenders(String view, String formClass) {
        var type = ClinicalForms.forFormClass(formClass).orElseThrow();
        validator.requireReadable(view, actor, "123", "44");
        verify(clinicalForms).requireReadable(actor, type, 123, 44);
        verifyNoInteractions(rehabStudyForms, growthForms);
    }

    @Test
    void shouldRefuseForeignClinicalFormVersion_beforeThePageRenders() {
        var annual = ClinicalForms.forFormClass("Annual").orElseThrow();
        doThrow(new SecurityException("missing required sec object (_form)"))
                .when(clinicalForms).requireReadable(actor, annual, 123, 44);
        assertThatThrownBy(() -> validator.requireReadable("formannual", actor, "123", "44"))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_form)");
        verifyNoInteractions(rehabStudyForms, growthForms);
    }

    @ParameterizedTest(name = "view {0}")
    @CsvSource({"formbcar", "formGrowth0_36Print", "formGrowthChartPrint", "formsf36",
            "formlatelifedisabilityvisualAid1", "''"})
    void shouldLookUpNoService_forAnyOtherPage(String view) {
        Supplier<RehabStudyFormService> unused = () -> { throw new AssertionError("looked up"); };
        Supplier<Growth0To36FormService> unusedGrowth = () -> { throw new AssertionError("looked up"); };
        Supplier<ClinicalFormService> unusedClinical = () -> { throw new AssertionError("looked up"); };
        var untouched = new FormViewVersionValidator(unused, unusedGrowth, unusedClinical);
        assertThatCode(() -> untouched.requireReadable(view, actor, "123", "44")).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "patient \"{0}\", formId \"{1}\"")
    @CsvSource(value = {"NULL,44", "123,NULL", "abc,44", "123,4x", "' 123',44", "0,44", "-5,44"}, nullValues = "NULL")
    void shouldLeaveTheParametersThePageCannotReadToThePage(String patient, String formId) {
        validator.requireReadable("formSF36", actor, patient, formId);
        validator.requireReadable("formannual", actor, patient, formId);
        verifyNoInteractions(rehabStudyForms, growthForms, clinicalForms);
    }

    @Test
    void shouldResolveServicesFromSpring_whenDefaultConstructorIsUsed() {
        try (var springUtils = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.utility.SpringUtils.class)) {
            springUtils.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(RehabStudyFormService.class))
                    .thenReturn(rehabStudyForms);
            springUtils.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(Growth0To36FormService.class))
                    .thenReturn(growthForms);
            springUtils.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(ClinicalFormService.class))
                    .thenReturn(clinicalForms);

            var defaultValidator = new FormViewVersionValidator();
            defaultValidator.requireReadable("formSF36", actor, "123", "44");
            defaultValidator.requireReadable("formGrowth0_36", actor, "123", "44");
            defaultValidator.requireReadable("formannual", actor, "123", "44");

            verify(rehabStudyForms).requireReadable(actor, RehabStudyForms.forFormClass("SF36").orElseThrow(), 123, 44);
            verify(growthForms).requireReadable(actor, 123, 44);
            verify(clinicalForms).requireReadable(actor, ClinicalForms.forFormClass("Annual").orElseThrow(), 123, 44);
        }
    }
}
