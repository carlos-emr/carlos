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

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingShortcutPg1ViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingShortcutPg2Service;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingShortcutPg1ViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingShortcutPg2ViewModel;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("A hospital bill")
class HospitalBillControllerUnitTest extends CarlosUnitTestBase {

    private static final String CONFIRMATION = "billing/CA/ON/billingShortcutPg2";

    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final BillingShortcutPg1ViewModelAssembler form = mock(BillingShortcutPg1ViewModelAssembler.class);
    private final BillingShortcutPg2Service bills = mock(BillingShortcutPg2Service.class);
    private final HospitalBillController controller = new HospitalBillController(form, bills);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final Model model = new ExtendedModelMap();
    private final BillingShortcutPg2ViewModel priced = BillingShortcutPg2ViewModel.builder().totalAmount("46.90").build();

    @BeforeEach
    void billOfPatient() {
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        request.setParameter("demographic_no", "42");
    }

    @ParameterizedTest
    @CsvSource({"show,r", "review,w", "save,w", "saveAndGoBack,w"})
    void shouldNeedTheRightForBills_forEveryPage(String handler, String level) {
        DeclaredRights.assertNeeds(controller, handler, level, "_billing");
    }

    @Test
    void shouldShowTheFirstPage_withItsModel() {
        BillingShortcutPg1ViewModel shown =
                BillingShortcutPg1ViewModel.builder().userProviderNo("999998").providerView("999998").build();
        when(form.assemble(request, user)).thenReturn(shown);

        assertThat(controller.show(request, user, model)).isEqualTo("billing/CA/ON/billingShortcutPg1");

        assertThat(model.getAttribute("shortcutPg1Model")).isSameAs(shown);
    }

    @Test
    void shouldSaveNothing_whenTheBillIsReviewed() {
        when(bills.review(request)).thenReturn(priced);

        assertThat(controller.review(request, model)).isEqualTo(CONFIRMATION);

        assertThat(model.getAttribute("shortcutPg2Model")).isSameAs(priced);
        assertThat(model.getAttribute("hospitalBillSaved")).isNull();
        verify(bills).review(request);
        verifyNoMoreInteractions(bills);
    }

    @Test
    void shouldShowWhatWasSaved_whenTheBillIsSaved() {
        when(bills.review(request)).thenReturn(priced);

        assertThat(controller.save(request, response, user, model)).isEqualTo(CONFIRMATION);

        verify(bills).save(request, "999998", null);
        assertThat(model.getAttribute("shortcutPg2Model")).isSameAs(priced);
        assertThat(model.getAttribute("hospitalBillSaved")).isEqualTo(true);
    }

    @Test
    void shouldOpenTheFirstPageForThePatient_whenTheUserSavesAndGoesBack() {
        assertThat(controller.saveAndGoBack(request, response, user))
                .startsWith("redirect:/billing/CA/ON/billingShortcutPg1View?billRegion=&billForm=")
                .contains("&appointment_no=0&demographic_no=42&", "&user_no=999998&",
                        // Two digits each for the month and the day, as the calendar of the page reads them.
                        "&appointment_date=" + LocalDate.now() + "&");
        verify(bills).save(request, "999998", null);
    }

    @Test
    void shouldLeaveTheReasonToTheFailurePage_whenTheBillIsRefused() {
        doThrow(new BillingValidationException("FAKE reason")).when(bills).save(request, "999998", null);

        assertThatThrownBy(() -> controller.save(request, response, user, model))
                .isInstanceOf(BillingValidationException.class);
        assertThatThrownBy(() -> controller.saveAndGoBack(request, response, user))
                .isInstanceOf(BillingValidationException.class);
    }

    @ParameterizedTest
    @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    void shouldSaveTheBillOnce_whenItsConfirmationIsSentTwice(boolean firstCloses, boolean secondCloses) {
        showConfirmation();

        send(firstCloses, model);
        Model repeated = new ExtendedModelMap();
        String answer = send(secondCloses, repeated);

        verify(bills, times(1)).save(eq(request), eq("999998"), any());
        assertThat(answer).startsWith(secondCloses ? CONFIRMATION : "redirect:/billing/CA/ON/billingShortcutPg1View?");
        assertThat(repeated.getAttribute("hospitalBillSaved")).isEqualTo(secondCloses ? true : null);
    }

    @Test
    void shouldSaveTheNextBill_whenItsOwnConfirmationIsShown() {
        showConfirmation();
        send(true, model);

        showConfirmation();
        send(true, model);

        verify(bills, times(2)).save(eq(request), eq("999998"), any());
    }

    @Test
    void shouldSaveAgain_whenTheFirstSaveWroteNothing() {
        showConfirmation();
        doThrow(new BillingValidationException("FAKE reason")).doNothing().when(bills).save(eq(request), eq("999998"), any());
        assertThatThrownBy(() -> send(true, model)).isInstanceOf(BillingValidationException.class);

        assertThat(send(true, model)).isEqualTo(CONFIRMATION);

        verify(bills, times(2)).save(eq(request), eq("999998"), any());
    }

    @Test
    void shouldRefuseTheBill_whenItsConfirmationBelongsToAnotherPatient() {
        showConfirmation();
        request.setParameter("demographic_no", "43");

        assertThat(send(true, model)).isEqualTo("common/formSubmissionRefused");

        assertThat(response.getStatus()).isEqualTo(409);
        verify(bills, never()).save(any(), any(), any());
    }

    /** Shows the confirmation and fills in the token as its form sends it. */
    private void showConfirmation() {
        Model shown = new ExtendedModelMap();
        controller.review(request, shown);
        request.setParameter(FormSubmissionGuard.PARAMETER, (String) shown.getAttribute("formSubmissionToken"));
    }

    private String send(boolean closeTheWindow, Model answer) {
        return closeTheWindow ? controller.save(request, response, user, answer)
                : controller.saveAndGoBack(request, response, user);
    }
}
