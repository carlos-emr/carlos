/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
@DisplayName("Page models of Clinical Forms Part B")
class ClinicalPartBFormPageAssemblerUnitTest {

    private final ClinicalFormService clinicalForms = mock(ClinicalFormService.class);
    private final PropertyDao propertyDao = mock(PropertyDao.class);
    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final LoggedInInfo user = new LoggedInInfo();
    private final Properties counsellorProperties = new Properties();
    private final ClinicalPartBFormPageAssembler assembler =
            new ClinicalPartBFormPageAssembler(clinicalForms, propertyDao, providerDao) {
                @Override
                Properties loadCounsellorAssessment(LoggedInInfo actor, int demographicNo, int formId) {
                    return counsellorProperties;
                }
            };

    @Test
    void shouldReturnEmpty_whenViewIsUnownedOrNull() {
        assertThat(assembler.resolve(request("formannual", 42, 7, false, Map.of()))).isEmpty();
        assertThat(assembler.resolve(request(null, 42, 7, false, Map.of()))).isEmpty();
        assertThat(assembler.resolve(null)).isEmpty();
        verifyNoInteractions(clinicalForms, propertyDao, providerDao);
    }

    @ParameterizedTest
    @CsvSource({
            "formmmse,                formmmse.jsp",
            "formperimenopausal,      formperimenopausal.jsp",
            "formreceptionassessment, formreceptionassessment.jsp"
    })
    void shouldResolveStandardClinicalForm_withProvNoAndCheckedHelpers(String view, String expectedLink) {
        Properties stored = new Properties();
        stored.setProperty("lc_alert", "checked='checked'");
        stored.setProperty("cbox_newClient", "Y");
        stored.setProperty("month", "5");
        stored.setProperty("diagnosis", "FAKE note");
        when(clinicalForms.load(any(), any(), anyInt(), anyInt())).thenReturn(stored);

        Optional<FormPageResolution> resolved = assembler.resolve(
                request(view, 1001, 12, false, Map.of("provNo", "999998")));

        assertThat(resolved).isPresent();
        assertThat(resolved.get().resolvedView()).isNull();
        ClinicalPartBFormPageViewModel model = (ClinicalPartBFormPageViewModel) resolved.get().pageModel();
        assertThat(model.link()).isEqualTo(expectedLink);
        assertThat(model.formId()).isEqualTo(12);
        assertThat(model.viewOnly()).isFalse();
        assertThat(model.provNo()).isEqualTo("999998");
        assertThat(model.resourceUrl()).isEmpty();
        assertThat(model.checked("lc_alert")).isEqualTo("checked");
        assertThat(model.checked("diagnosis")).isEmpty();
        assertThat(model.checkedMatch("cbox_newClient", "y")).isTrue();
        assertThat(model.checkedMatch("cbox_newClient", "N")).isFalse();
        assertThat(model.selectedMatch("month", "5")).isTrue();
        assertThat(model.selectedMatch("day", "")).isTrue();
        assertThat(model.selectedMatch("month", "6")).isFalse();
        verify(clinicalForms).load(user, ClinicalForms.forView(view).orElseThrow(), 1001, 12);
    }

    @Test
    void shouldResolveCounsellorAssessment_withoutCallingClinicalFormService() {
        counsellorProperties.setProperty("clientSurname", "FAKE");
        counsellorProperties.setProperty("cbox_speakEnglish", "y");

        ClinicalPartBFormPageViewModel model = resolveModel(
                request("formcounsellorassessment", 1001, 3, false, Map.of("provNo", "100")));

        assertThat(model.link()).isEqualTo("formcounsellorassessment.jsp");
        assertThat(model.formId()).isEqualTo(3);
        assertThat(model.provNo()).isEqualTo("100");
        assertThat(model.checkedMatch("cbox_speakEnglish", "Y")).isTrue();
        assertThat(model.values()).containsEntry("clientSurname", "FAKE");
        verifyNoInteractions(clinicalForms, propertyDao, providerDao);
    }

    @Test
    void shouldUseDefaultResourceUrl_whenPalliativeCarePropertyIsMissingOrBlank() {
        when(clinicalForms.load(any(), any(), anyInt(), anyInt())).thenReturn(new Properties());
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        ClinicalPartBFormPageViewModel model = resolveModel(
                request("formpalliativecare", 1001, 0, false, Map.of("provNo", "101")));

        assertThat(model.link()).isEqualTo("formpalliativecare.jsp");
        assertThat(model.resourceUrl()).isEqualTo("http://resource.oscarmcmaster.org/oscarResource/PalliativeCare/");
        verify(clinicalForms).load(user, ClinicalForms.forView("formpalliativecare").orElseThrow(), 1001, 0);
    }

    @Test
    void shouldUseConfiguredResourceUrl_whenPalliativeCarePropertyIsPresent() {
        Property property = new Property();
        property.setName("resource");
        property.setValue("  https://resources.example.test/clinical/  ");
        when(clinicalForms.load(any(), any(), anyInt(), anyInt())).thenReturn(new Properties());
        when(propertyDao.findByName("resource")).thenReturn(List.of(property));

        ClinicalPartBFormPageViewModel model = resolveModel(
                request("formpalliativecare", 1001, 5, false, Map.of()));

        assertThat(model.resourceUrl()).isEqualTo("https://resources.example.test/clinical/PalliativeCare/");
    }

    @Test
    void shouldRespectReadOnlyParameterAndViewOnlyFlag_onPositionHazard() {
        Properties stored = new Properties();
        stored.setProperty("NewHire", "checked='checked'");
        when(clinicalForms.load(any(), any(), anyInt(), anyInt())).thenReturn(stored);

        ClinicalPartBFormPageViewModel viaParam = resolveModel(
                request("formPositionHazard", 1001, 4, false, Map.of("readOnly", "true")));
        ClinicalPartBFormPageViewModel viaFlag = resolveModel(
                request("formPositionHazard", 1001, 4, true, Map.of()));
        ClinicalPartBFormPageViewModel writable = resolveModel(
                request("formPositionHazard", 1001, 4, false, Map.of()));

        assertThat(viaParam.viewOnly()).isTrue();
        assertThat(viaParam.checked("NewHire")).isEqualTo("checked");
        assertThat(viaFlag.viewOnly()).isTrue();
        assertThat(writable.viewOnly()).isFalse();
        assertThat(writable.link()).isEqualTo("formPositionHazard.jsp");
    }

    @Test
    void shouldPopulateDocNameFromProviderDao_onSelfAssessment() {
        Properties stored = new Properties();
        stored.setProperty("provider_no", "100042");
        when(clinicalForms.load(any(), any(), anyInt(), anyInt())).thenReturn(stored);
        when(providerDao.getProviderName("100042")).thenReturn("FAKE, Clinician");

        ClinicalPartBFormPageViewModel model = resolveModel(
                request("formSelfAssessment", 1001, 9, false, Map.of()));

        assertThat(model.link()).isEqualTo("formSelfAssessment.jsp");
        assertThat(model.formId()).isEqualTo(9);
        assertThat(model.values()).containsEntry("doc_name", "FAKE, Clinician");
        verify(providerDao).getProviderName("100042");
    }

    @ParameterizedTest
    @CsvSource({"''", "'999998'"})
    void shouldFallbackToNotValidatedLabel_whenSelfAssessmentProviderIsBlankOrPlaceholder(String providerNo) {
        Properties stored = new Properties();
        stored.setProperty("provider_no", providerNo);
        when(clinicalForms.load(any(), any(), anyInt(), anyInt())).thenReturn(stored);

        ClinicalPartBFormPageViewModel model = resolveModel(
                request("formSelfAssessment", 1001, 0, false, Map.of()));

        assertThat(model.values().get("doc_name")).isNotBlank();
        verifyNoInteractions(providerDao);
    }

    @Test
    void shouldPropagateSecurityException_whenClinicalFormServiceDeniesAccess() {
        when(clinicalForms.load(any(), any(), anyInt(), anyInt()))
                .thenThrow(new SecurityException("missing required sec object (_form)"));

        assertThatThrownBy(() -> assembler.resolve(request("formmmse", 1001, 99, false, Map.of())))
                .isInstanceOf(SecurityException.class);
    }

    private ClinicalPartBFormPageViewModel resolveModel(FormPageRequest request) {
        return (ClinicalPartBFormPageViewModel) assembler.resolve(request).orElseThrow().pageModel();
    }

    private FormPageRequest request(
            String view, int demographicNo, int formId, boolean viewOnly, Map<String, String> params) {
        return new FormPageRequest(user, view, demographicNo, formId, viewOnly, "/carlos", Locale.ENGLISH, params,
                null, "doctor");
    }
}
