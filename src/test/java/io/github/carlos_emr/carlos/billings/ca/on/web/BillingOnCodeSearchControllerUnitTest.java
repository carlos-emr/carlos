/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCodeSearchAjaxViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCodeSearchViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingDiagCodeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.DiagCodeDescriptionPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingCodeSearchAjaxViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingDiagCodeSearchAjaxViewModel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The search for a service code or a diagnosis")
class BillingOnCodeSearchControllerUnitTest {

    private final BillingCodeSearchViewModelAssembler codes = mock(BillingCodeSearchViewModelAssembler.class);
    private final BillingCodeSearchAjaxViewModelAssembler codeSuggestions =
            mock(BillingCodeSearchAjaxViewModelAssembler.class);
    private final BillingDiagCodeViewModelAssembler diagnoses = mock(BillingDiagCodeViewModelAssembler.class);
    private final ServiceCodePersister codeDescriptions = mock(ServiceCodePersister.class);
    private final DiagCodeDescriptionPersister diagnosisDescriptions = mock(DiagCodeDescriptionPersister.class);
    private final BillingOnCodeSearchController controller =
            new BillingOnCodeSearchController(codes, codeSuggestions, diagnoses, codeDescriptions, diagnosisDescriptions);
    private final Model model = new ExtendedModelMap();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @ParameterizedTest
    @ValueSource(strings = {"showServiceCodes", "searchServiceCodes", "showDiagnoses", "searchDiagnoses",
            "describeDiagnosis", "showResearchCodes"})
    void shouldNeedTheRightToReadBills_forEverySearch(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "r", "_billing");
    }

    @ParameterizedTest
    @ValueSource(strings = {"confirmServiceCodes", "confirmResearchCodes", "updateServiceCode", "updateDiagnosis"})
    void shouldNeedTheRightToWriteBills_forEveryAnswerToAForm(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_billing");
    }

    @Test
    void shouldSayNotFound_whenTheCodeIsUnknown() {
        assertThatThrownBy(() -> controller.updateServiceCode("Z999Z", "FAKE text"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
        assertThatThrownBy(() -> controller.updateDiagnosis("999", "FAKE text"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("404");
    }

    @Test
    void shouldSearchForWhatStandsInTheFieldOfThePage_whenAWindowIsOpened() {
        controller.showServiceCodes(Forms.of(BillingOnCodeSearchForm.class, Map.of("name", "A007", "nameF", "serviceCode0")),
                model);
        controller.showDiagnoses(Forms.of(BillingOnDiagnosisSearchForm.class, Map.of("name", "250", "name2", "dxCode")),
                model);

        verify(codes).assembleService("A007", null, null, "serviceCode0");
        verify(diagnoses).assembleSearch(null, "250", "dxCode");
    }

    @Test
    void shouldSearchForWhatTheWindowSends_whenItsFormIsSubmitted() {
        controller.showDiagnoses(Forms.of(BillingOnDiagnosisSearchForm.class,
                Map.of("name", "250", "coderange", "4", "codedesc", "asthma")), model);
        controller.showDiagnoses(Forms.of(BillingOnDiagnosisSearchForm.class,
                Map.of("name", "250", "coderange", "4", "codedesc", "")), model);

        verify(diagnoses).assembleSearch("4", "asthma", null);
        verify(diagnoses).assembleSearch("4", "", null);
    }

    @Test
    void shouldSearchForNothing_whenTheWindowIsOpenedWithoutAText() {
        assertThat(controller.showDiagnoses(Forms.of(BillingOnDiagnosisSearchForm.class, Map.of()), model))
                .isEqualTo("billing/CA/ON/billingDigSearch");

        verify(diagnoses).assembleSearch(null, null, null);
    }

    @Test
    void shouldSuggestServiceCodes_whileOneIsTyped() throws Exception {
        when(codeSuggestions.assemble("A00")).thenReturn(BillingCodeSearchAjaxViewModel.builder().suggestions(List.of(
                new BillingCodeSearchAjaxViewModel.Suggestion("A007", "A007 - Office visit", "A007", "Office visit"),
                new BillingCodeSearchAjaxViewModel.Suggestion("A008", "A008 - Mini \"visit\"", "A008", "Mini \"visit\"")))
                .build());

        controller.searchServiceCodes("A00", response);

        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo("""
                [{"value":"A007","label":"A007 - Office visit","code":"A007","description":"Office visit"},\
                {"value":"A008","label":"A008 - Mini \\"visit\\"","code":"A008","description":"Mini \\"visit\\""}]""");
    }

    @Test
    void shouldSuggestDiagnoses_whileOneIsTyped() throws Exception {
        when(diagnoses.assembleAjax("4")).thenReturn(BillingDiagCodeSearchAjaxViewModel.builder().suggestions(List.of(
                new BillingDiagCodeSearchAjaxViewModel.Suggestion("401", "401 - Hypertension", "401", "Hypertension")))
                .build());

        controller.searchDiagnoses("4", response);

        assertThat(response.getContentAsString()).isEqualTo("""
                [{"value":"401","label":"401 - Hypertension","code":"401","description":"Hypertension"}]""");
    }

    @Test
    void shouldSuggestNothing_whenNoCodeFits() throws Exception {
        when(codeSuggestions.assemble("ZZZ"))
                .thenReturn(BillingCodeSearchAjaxViewModel.builder().suggestions(List.of()).build());

        controller.searchServiceCodes("ZZZ", response);

        assertThat(response.getContentAsString()).isEqualTo("[]");
    }
}
