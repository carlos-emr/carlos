/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnCorrectionViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRefusedException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRefusedException.Reason;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnCorrectionViewModel;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The correction of a bill")
class BillingCorrectionControllerUnitTest extends CarlosUnitTestBase {

    private static final String PAGE = "billing/CA/ON/billingONCorrection";
    private static final String REFUSED = "billing/CA/ON/billingCorrectionRefused";
    private static final String CLOSE = "forward:/close.html";

    private final BillingOnCorrectionViewModelAssembler form = mock(BillingOnCorrectionViewModelAssembler.class);
    private final BillingCorrectionService bills = mock(BillingCorrectionService.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final BillingCorrectionController controller = new BillingCorrectionController(form, bills);
    private final BillingOnCorrectionViewModel shown = BillingOnCorrectionViewModel.builder().build();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/billing/CA/ON/UpdateBillingONCorrection");
    private MockHttpServletResponse response = new MockHttpServletResponse();
    private Model model = new ExtendedModelMap();

    @BeforeEach
    void page() {
        when(form.assemble(request, user)).thenReturn(shown);
    }

    private String save(String administration) {
        response = new MockHttpServletResponse();
        model = new ExtendedModelMap();
        return controller.save("42", administration, request, response, user, model);
    }

    private String saveAndCorrectAnother() {
        return controller.saveAndCorrectAnother("42", request, response, user, model);
    }

    @ParameterizedTest
    @ValueSource(strings = {"show", "save", "saveAndCorrectAnother"})
    void shouldNeedTheRightToWriteBills_forEveryHandler(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_billing");
    }

    @ParameterizedTest
    @CsvSource({"show,POST,GET", "save,GET,POST", "saveAndCorrectAnother,GET,POST"})
    void shouldRefuseTheOtherMethod_withTheOneItTakes(String handler, String method, String allowed) throws Exception {
        request.setMethod(method);

        DeclaredMethods.refuse(controller, handler, request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).contains(allowed);
        verifyNoInteractions(form, bills);
    }

    @Test
    void shouldShowThePage_withItsModel() {
        assertThat(controller.show(request, user, model)).isEqualTo(PAGE);

        assertThat(model.getAttribute("correctionModel")).isSameAs(shown);
        verifyNoInteractions(bills);
    }

    @Test
    void shouldCloseTheWindow_whenTheCorrectionIsSaved() {
        assertThat(save(null)).isEqualTo(CLOSE);

        verify(bills).updateInvoice(user, request);
        verifyNoInteractions(form);
    }

    @Test
    void shouldAskForTheNextBill_whenAdministrationSaves() {
        assertThat(save("adminSubmit")).isEqualTo(PAGE);

        assertPageAfterSave();
    }

    @Test
    void shouldAskForTheNextBill_whenTheUserSavesAndCorrectsAnother() {
        assertThat(saveAndCorrectAnother()).isEqualTo(PAGE);

        assertPageAfterSave();
    }

    private void assertPageAfterSave() {
        InOrder committed = inOrder(bills, form);
        committed.verify(bills).updateInvoice(user, request);
        committed.verify(form).assemble(request, user);
        assertThat(request.getAttribute("correctionModel")).isSameAs(shown);
    }

    @Test
    void shouldOnlyShowThePage_whenTheFormNamesNoBill() {
        assertThat(controller.save("", null, request, response, user, model)).isEqualTo(PAGE);
        assertThat(controller.saveAndCorrectAnother("", request, response, user, model)).isEqualTo(PAGE);

        assertThat(model.getAttribute("correctionModel")).isSameAs(shown);
        verifyNoInteractions(bills);
    }

    @Test
    void shouldNeverConfirmASave_whenThePageWithoutABillCannotBeShown() {
        when(form.assemble(request, user)).thenThrow(new IllegalStateException("read failed"));

        assertThatThrownBy(() -> controller.save("", null, request, response, user, model))
                .isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @CsvSource({"ITEM_FEE_UNAVAILABLE,A007A,itemFeeUnavailable", "INCOMPLETE_ROW,1,incompleteRow", "PAID_EXCEEDS_TOTAL,,paidExceedsTotal"})
    void shouldShowTheReasonWith409_whenTheCorrectionIsRefused(Reason reason, String argument, String message) {
        doThrow(new BillingCorrectionRefusedException(reason, argument)).when(bills).updateInvoice(user, request);

        assertThat(save(null)).isEqualTo(REFUSED);
        assertRefused(message, argument);

        response = new MockHttpServletResponse();
        model = new ExtendedModelMap();
        assertThat(saveAndCorrectAnother()).isEqualTo(REFUSED);
        assertRefused(message, argument);
        verifyNoInteractions(form);
    }

    private void assertRefused(String message, String argument) {
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(model.getAttribute("correctionRefusalKey")).isEqualTo("billing.billingCorrection.refused." + message);
        assertThat(model.getAttribute("correctionRefusalArgument")).isEqualTo(argument);
        assertThat(model.getAttribute("correctionBillingNo")).isEqualTo(42);
    }

    /** A second click of Save posts the same page once more; the service finds the bill changed by the first (#7154 A18). */
    @Test
    void shouldRefuseTheSecondSave_whenTheSameFormIsPostedTwice() {
        doNothing().doThrow(new BillingCorrectionRefusedException(Reason.STALE, null)).when(bills).updateInvoice(user, request);

        assertThat(save(null)).isEqualTo(CLOSE);
        assertThat(save(null)).isEqualTo(REFUSED);

        assertRefused("stale", null);
    }

    @Test
    void shouldLeaveOtherRefusalsToTheModule_whenTheServiceRejectsTheCorrection() {
        doThrow(new BillingValidationException("x")).when(bills).updateInvoice(user, request);

        assertThatThrownBy(() -> save(null)).isExactlyInstanceOf(BillingValidationException.class).hasMessage("x");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(model.asMap()).isEmpty();
    }

    @Test
    void shouldConfirmTheSaveWithALinkToTheBill_whenThePageCannotBeShownAfterwards() {
        when(form.assemble(request, user)).thenThrow(new IllegalStateException("read failed"));

        assertThat(saveAndCorrectAnother()).isEqualTo("billing/CA/ON/billingCorrectionSaved");

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getAttribute("correctionBillingNo")).isEqualTo(42);
    }
}
