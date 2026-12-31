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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.EditBillingPaymentTypeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.PaymentTypeService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.EditBillingPaymentTypeViewModel;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The ways to pay a private bill")
class PaymentTypeControllerUnitTest {

    private final PaymentTypeService paymentTypes = mock(PaymentTypeService.class);
    private final EditBillingPaymentTypeViewModelAssembler editForm =
            mock(EditBillingPaymentTypeViewModelAssembler.class);
    private final PaymentTypeController controller = new PaymentTypeController(paymentTypes, editForm);
    private final Model model = new ExtendedModelMap();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    /** The scripts of the page tell the number 1 and the text "1" apart, so the answer is compared as it is sent. */
    private void assertAnswer(String json) throws Exception {
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo(json);
    }

    @ParameterizedTest
    @CsvSource({"show,_billing", "showEditForm,_admin.billing", "create,_billing", "update,_billing", "remove,_billing"})
    void shouldNeedTheRightToWrite_forEveryPage(String handler, String object) {
        DeclaredRights.assertNeeds(controller, handler, "w", object);
    }

    @Test
    void shouldListThePaymentTypes_whenThePageIsOpened() {
        List<BillingPaymentType> all = List.of(new BillingPaymentType());
        when(paymentTypes.all()).thenReturn(all);

        assertThat(controller.show(model)).isEqualTo("billing/CA/ON/manageBillingPaymentType");

        assertThat(model.getAttribute("paymentTypeList")).isEqualTo(all);
    }

    @Test
    void shouldShowTheEditForm_withItsModel() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        LoggedInInfo user = new LoggedInInfo();
        EditBillingPaymentTypeViewModel shown = mock(EditBillingPaymentTypeViewModel.class);
        when(editForm.assemble(request, user)).thenReturn(shown);

        assertThat(controller.showEditForm(request, user, model)).isEqualTo("billing/CA/ON/editBillingPaymentType");

        assertThat(model.getAttribute("paymentTypeModel")).isSameAs(shown);
    }

    @Test
    void shouldAnswerThatTheTypeIsSaved_whenNothingIsWrong() throws Exception {
        controller.create("CRYPTO", response);

        verify(paymentTypes).create("CRYPTO");
        assertAnswer("{\"ret\":\"0\"}");
    }

    @Test
    void shouldAnswerWhy_whenTheChangeIsRefused() throws Exception {
        when(paymentTypes.rename("CHEQUE", "CASH")).thenReturn("Payment type: CASH already exists!");

        controller.update("CHEQUE", "CASH", response);

        assertAnswer("{\"ret\":\"1\",\"reason\":\"Payment type: CASH already exists!\"}");
    }

    @Test
    void shouldTellNothingOfTheFailure_whenTheDatabaseFails() throws Exception {
        when(paymentTypes.create(any())).thenThrow(new IllegalStateException("host db-1 is down"));

        controller.create("CRYPTO", response);

        assertAnswer("{\"ret\":\"1\",\"reason\":\"Failed to create payment type; see server logs.\"}");
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldAnswerThatNothingIsSaved_whenANewTypeHasNoName(String name) throws Exception {
        controller.create(name, response);

        verifyNoInteractions(paymentTypes);
        assertAnswer("{\"ret\":\"1\",\"reason\":\"Payment type can not be empty!\"}");
    }

    @ParameterizedTest
    @CsvSource({"CHEQUE, ''", "CHEQUE,", "'', CASH", ", CASH"})
    void shouldAnswerThatNothingIsSaved_whenANameOfAChangeIsMissing(String oldName, String name) throws Exception {
        controller.update(oldName, name, response);

        verifyNoInteractions(paymentTypes);
        assertAnswer("{\"ret\":\"1\",\"reason\":\"Payment type can not be empty!\"}");
    }

    @ParameterizedTest
    @CsvSource(value = {";{\"ret\":0}", "In use;{\"ret\":1,\"reason\":\"In use\"}"}, delimiter = ';')
    void shouldAnswerWhetherTheTypeIsRemoved_byItsNumber(String refusal, String json) throws Exception {
        when(paymentTypes.remove(5)).thenReturn(refusal);

        controller.remove("5", response);

        assertAnswer(json);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"not-a-number", "0"})
    void shouldRemoveNothing_whenNoTypeCanHaveTheNumber(String number) throws Exception {
        controller.remove(number, response);

        verifyNoInteractions(paymentTypes);
        assertAnswer("{\"ret\":1,\"reason\":\"Invalid paymentTypeId\"}");
    }
}
