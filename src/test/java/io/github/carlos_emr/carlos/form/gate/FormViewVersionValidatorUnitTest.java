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
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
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
    private ClinicalFormService clinicalForms;
    private LoggedInInfo actor;
    private FormViewVersionValidator validator;

    @BeforeEach
    void prepare() {
        clinicalForms = mock(ClinicalFormService.class);
        actor = mock(LoggedInInfo.class);
        validator = new FormViewVersionValidator(clinicalForms);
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
    }

    @Test
    void shouldRefuseForeignClinicalFormVersion_beforeThePageRenders() {
        var annual = ClinicalForms.forFormClass("Annual").orElseThrow();
        doThrow(new SecurityException("missing required sec object (_form)"))
                .when(clinicalForms).requireReadable(actor, annual, 123, 44);
        assertThatThrownBy(() -> validator.requireReadable("formannual", actor, "123", "44"))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_form)");
    }

    @ParameterizedTest(name = "view {0}")
    @CsvSource({"formbcar", "formGrowth0_36", "formGrowth0_36Print", "formGrowthChartPrint", "formSF36", "formsf36",
            "formlatelifedisabilityvisualAid1", "''"})
    void shouldAskNoService_forAnyOtherPage(String view) {
        assertThatCode(() -> validator.requireReadable(view, actor, "123", "44")).doesNotThrowAnyException();
        verifyNoInteractions(clinicalForms);
    }

    @ParameterizedTest(name = "patient \"{0}\", formId \"{1}\"")
    @CsvSource(value = {"NULL,44", "123,NULL", "abc,44", "123,4x", "' 123',44", "0,44", "-5,44"}, nullValues = "NULL")
    void shouldLeaveTheParametersThePageCannotReadToThePage(String patient, String formId) {
        validator.requireReadable("formDischargeSummary", actor, patient, formId);
        validator.requireReadable("formannual", actor, patient, formId);
        verifyNoInteractions(clinicalForms);
    }
}
