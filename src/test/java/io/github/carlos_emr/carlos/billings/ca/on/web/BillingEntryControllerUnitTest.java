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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingEditWithApptNoViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnFormViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnReviewViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingShortcutPg1ViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnReviewDiagPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReviewedBillService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingEditWithApptNoViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnFormViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnReviewViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingShortcutPg1ViewModel;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("A new bill")
class BillingEntryControllerUnitTest extends CarlosUnitTestBase {

    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final BillingOnFormViewModelAssembler form = mock(BillingOnFormViewModelAssembler.class);
    private final BillingEditWithApptNoViewModelAssembler billOfAppointment =
            mock(BillingEditWithApptNoViewModelAssembler.class);
    private final BillingShortcutPg1ViewModelAssembler hospitalBill = mock(BillingShortcutPg1ViewModelAssembler.class);
    private final BillingOnReviewDiagPersister diagnoses = mock(BillingOnReviewDiagPersister.class);
    private final BillingOnReviewViewModelAssembler review = mock(BillingOnReviewViewModelAssembler.class);
    private final BillingEntryController controller =
            new BillingEntryController(form, billOfAppointment, hospitalBill, diagnoses, review,
                    mock(ReviewedBillService.class), mock(UserPropertyDAO.class));
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final Model model = new ExtendedModelMap();

    @ParameterizedTest
    @CsvSource({"show,r", "showForAppointment,w", "showHospitalBill,r", "review,w"})
    void shouldNeedTheRightForBills_forEveryPage(String handler, String level) {
        DeclaredRights.assertNeeds(controller, handler, level, "_billing");
    }

    @Test
    void shouldShowTheForm_withItsModel() {
        BillingOnFormViewModel shown = BillingOnFormViewModel.builder().demographicNo("42").build();
        when(form.assemble(request, user)).thenReturn(shown);

        assertThat(controller.show(request, user, model)).isEqualTo("billing/CA/ON/billingON");

        assertThat(model.getAttribute("formModel")).isSameAs(shown);
    }

    @Test
    void shouldShowTheBillOfAnAppointment_withItsModel() {
        BillingEditWithApptNoViewModel shown = mock(BillingEditWithApptNoViewModel.class);
        when(billOfAppointment.assemble(request, user)).thenReturn(shown);

        assertThat(controller.showForAppointment(request, user, model)).isEqualTo("billing/CA/ON/billingEditWithApptNo");

        assertThat(model.getAttribute("editApptModel")).isSameAs(shown);
    }

    @Test
    void shouldShowAHospitalBill_withItsModel() {
        BillingShortcutPg1ViewModel shown =
                BillingShortcutPg1ViewModel.builder().userProviderNo("999998").providerView("999998").build();
        when(hospitalBill.assemble(request, user)).thenReturn(shown);

        assertThat(controller.showHospitalBill(request, user, model)).isEqualTo("billing/CA/ON/billingShortcutPg1");

        assertThat(model.getAttribute("shortcutPg1Model")).isSameAs(shown);
    }

    @Test
    void shouldShowTheReview_withATokenThatSavesOneBill() {
        BillingOnReviewViewModel shown = BillingOnReviewViewModel.builder().dxCode("401").build();
        when(review.assemble(request, user)).thenReturn(shown);
        request.setParameter("demographic_no", "42");

        assertThat(controller.review(request, user, model)).isEqualTo("billing/CA/ON/billingONReview");

        assertThat(model.getAttribute("reviewModel")).isSameAs(shown);
        String token = (String) model.getAttribute("formSubmissionToken");
        assertThat(FormSubmissionGuard.attempt(request.getSession(), token, FormSubmissionGuard.Scope.BILLING_ON_SAVE,
                "42", FormSubmissionGuard.DEFAULT_WAIT_MILLIS).verdict()).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
    }

    @Test
    void shouldShowNoReview_whenTheDiagnosisCouldNotBeAdded() {
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        doThrow(new IllegalStateException("no database")).when(diagnoses).persistIfRequested(request, "999998");

        assertThatThrownBy(() -> controller.review(request, user, model)).isInstanceOf(IllegalStateException.class);

        verifyNoInteractions(review);
    }
}
