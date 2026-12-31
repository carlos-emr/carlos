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

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.ManageBillingFormBillTypeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.ManageBillingFormBillTypeViewModel;
import io.github.carlos_emr.carlos.commn.model.CtlBillingServicePremium;
import io.github.carlos_emr.carlos.commn.model.CtlDiagCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The forms with the service codes")
class ServiceCodeFormControllerUnitTest {

    private static final String FORMS = "redirect:/billing/CA/ON/ManageBillingform";

    private final BillingFormConfigurationService forms = mock(BillingFormConfigurationService.class);
    private final ManageBillingFormBillTypeViewModelAssembler billTypes =
            mock(ManageBillingFormBillTypeViewModelAssembler.class);
    private final ServiceCodeFormController controller = new ServiceCodeFormController(forms, billTypes);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @ParameterizedTest
    @ValueSource(strings = {"showBillType", "saveBillType", "saveDiagnoses", "savePremium", "deletePremium", "delete"})
    void shouldNeedTheRightToAdministerBilling_forEveryPage(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_admin.billing");
    }

    @Test
    void shouldShowTheTypeOfBill_withItsModel() {
        ManageBillingFormBillTypeViewModel shown = mock(ManageBillingFormBillTypeViewModel.class);
        when(billTypes.assemble(request)).thenReturn(shown);
        Model model = new ExtendedModelMap();

        assertThat(controller.showBillType(request, model)).isEqualTo("billing/CA/ON/manageBillingform_billtype");

        assertThat(model.getAttribute("billtypeModel")).isSameAs(shown);
    }

    @Test
    void shouldSaveTheTypeOfBill_ofAForm() throws Exception {
        when(forms.updateBillingTypeAssociation("ABC", "PAT", "no")).thenReturn(true);

        assertThat(controller.saveBillType("ABC", "PAT", "no", response))
                .isEqualTo("billing/CA/ON/dbManageBillingform_billtype");
    }

    @Test
    void shouldAnswerNotFound_whenTheFormHasNoTypeToChange() throws Exception {
        assertThat(controller.saveBillType("ABC", "PAT", "HCP", response)).isNull();

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    void shouldReplaceTheDiagnoses_withThoseThatAreFilledIn() throws Exception {
        request.setParameter("diagcode0", "250");
        request.setParameter("diagcode1", "");
        request.setParameter("diagcode44", "401");
        request.setParameter("diagcode45", "780");

        assertThat(controller.saveDiagnoses("ABC", request, response)).isEqualTo(FORMS);

        ArgumentCaptor<List<CtlDiagCode>> saved = ArgumentCaptor.captor();
        verify(forms).replaceDiagCodes(eq("ABC"), saved.capture());
        assertThat(saved.getValue())
                .extracting(CtlDiagCode::getServiceType, CtlDiagCode::getDiagnosticCode, CtlDiagCode::getStatus)
                .containsExactly(tuple("ABC", "250", "A"), tuple("ABC", "401", "A"));
    }

    @Test
    void shouldAddAPremium_forEachCodeThatIsFilledIn() {
        request.setParameter("service1", "K130A");
        request.setParameter("service2", "");
        request.setParameter("service10", "Q012A");

        assertThat(controller.savePremium(request)).isEqualTo(FORMS);

        ArgumentCaptor<List<CtlBillingServicePremium>> added = ArgumentCaptor.captor();
        verify(forms).addPremiumServiceCodes(added.capture());
        assertThat(added.getValue())
                .extracting(CtlBillingServicePremium::getServiceTypeName, CtlBillingServicePremium::getServiceCode,
                        CtlBillingServicePremium::getStatus)
                .containsExactly(tuple("Office", "K130A", "A"), tuple("Office", "Q012A", "A"));
    }

    @Test
    void shouldDeleteThePremiums_ofTheCheckedCodes() {
        request.setParameter("serviceK130A", "K130A");
        request.setParameter("serviceQ012A", "Q012A");
        request.setParameter("submit", "Delete");

        assertThat(controller.deletePremium(request)).isEqualTo(FORMS);

        verify(forms).removePremiumServiceCodes(List.of("K130A", "Q012A"));
    }

    @Test
    void shouldDeleteTheForm_withEverythingThatBelongsToIt() throws Exception {
        assertThat(controller.delete("ABC", response)).isEqualTo("billing/CA/ON/dbManageBillingform_delete");

        verify(forms).deleteServiceTypeAndCascade("ABC");
    }

    @Nested
    @DisplayName("A request that names no form")
    class WithoutAForm {

        @AfterEach
        void nothingIsChanged() {
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            verifyNoInteractions(forms);
        }

        @ParameterizedTest
        @NullAndEmptySource
        void shouldChangeNothing_whenATypeOfBillIsSent(String form) throws Exception {
            assertThat(controller.saveBillType(form, "PAT", "HCP", response)).isNull();
        }

        @ParameterizedTest
        @NullAndEmptySource
        void shouldChangeNothing_whenDiagnosesAreSent(String form) throws Exception {
            assertThat(controller.saveDiagnoses(form, request, response)).isNull();
        }

        @ParameterizedTest
        @NullAndEmptySource
        void shouldDeleteNothing_whenAFormIsToBeDeleted(String form) throws Exception {
            assertThat(controller.delete(form, response)).isNull();
        }
    }
}
