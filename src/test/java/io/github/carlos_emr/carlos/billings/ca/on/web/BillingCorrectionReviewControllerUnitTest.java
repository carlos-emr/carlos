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
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCorrectionReviewViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.command.BillingCorrectionSubmitCommand;
import io.github.carlos_emr.carlos.billings.ca.on.command.BillingCorrectionValidationCommand;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionReviewPreparationService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionSubmissionService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingCorrectionReviewDraft;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingCorrectionReviewViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentCaptor.forClass;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The older correction of a bill: what it reads from the form, and how it ends. */
@Tag("unit")
@Tag("billing")
@DisplayName("The older correction of a bill")
class BillingCorrectionReviewControllerUnitTest extends CarlosUnitTestBase {

    private static final String REVIEW = "billing/CA/ON/billingCorrectionReview";
    private static final String RESULT = "billing/CA/ON/billingCorrectionSubmit";

    private final BillingCorrectionReviewPreparationService preparationService =
            mock(BillingCorrectionReviewPreparationService.class);
    private final BillingCorrectionReviewViewModelAssembler reviewViewModelAssembler =
            mock(BillingCorrectionReviewViewModelAssembler.class);
    private final BillingCorrectionSubmissionService submissionService = mock(BillingCorrectionSubmissionService.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final BillingCorrectionReviewController controller = new BillingCorrectionReviewController(
            preparationService, reviewViewModelAssembler, submissionService);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final Model model = new ExtendedModelMap();

    @ParameterizedTest
    @ValueSource(strings = {"show", "review", "save"})
    void shouldNeedPostAndTheRightToWriteBills_forEveryHandler(String handler) throws Exception {
        DeclaredRights.assertNeeds(controller, handler, SecurityInfoManager.WRITE, "_billing");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setMethod("GET");

        DeclaredMethods.refuse(controller, handler, request, response);

        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(preparationService, submissionService);
    }

    @Test
    void shouldShowTheReviewPage_withoutABill() {
        assertThat(controller.show(model)).isEqualTo(REVIEW);

        assertThat(model.getAttribute("reviewModel")).isInstanceOf(BillingCorrectionReviewViewModel.class);
    }

    @Test
    void shouldForwardReviewModel_withoutLegacySessionCarrierBeans() {
        request.setParameter("xml_billing_no", "42");
        request.setParameter("dob", "1980-01-01");
        request.setParameter("xml_vdate", "2026-04-28");
        request.setParameter("xml_appointment_date", "2026-04-28");
        request.setParameter("update_date", "2026-04-29");
        request.setParameter("servicecode0", "A001A");
        request.setParameter("billingunit0", "1");

        BillingCorrectionReviewViewModel reviewed = BillingCorrectionReviewViewModel.builder()
                .dataLoaded(true)
                .billingNo("42")
                .build();
        BillingCorrectionReviewDraft draft = draft();
        when(preparationService.prepareReviewDraft(any())).thenReturn(draft);
        when(submissionService.versionForReview("42")).thenReturn("version");
        when(reviewViewModelAssembler.assemble(draft)).thenReturn(reviewed);

        String result = controller.review(request, model);

        assertThat(result).isEqualTo(REVIEW);
        assertThat(model.getAttribute("correctionVersion")).isEqualTo("version");
        assertThat(model.getAttribute("reviewModel")).isSameAs(reviewed);
        assertThat(request.getSession().getAttributeNames().hasMoreElements()).isFalse();
        verify(preparationService).prepareReviewDraft(any());
        verify(reviewViewModelAssembler).assemble(draft);
        verify(submissionService).versionForReview("42");
    }

    @ParameterizedTest
    @ValueSource(strings = {"original", ""})
    void shouldKeepOriginalVersion_whenReviewingAgain(String original) {
        request.setParameter("correctionVersion", original);
        when(preparationService.prepareReviewDraft(any())).thenReturn(draft());

        assertThat(controller.review(request, model)).isEqualTo(REVIEW);

        assertThat(model.getAttribute("correctionVersion")).isEqualTo(original);
        verify(submissionService, never()).versionForReview(any());
    }

    @Test
    void shouldReturnError_whenReviewPreparationRejectsInput() {
        when(preparationService.prepareReviewDraft(any()))
                .thenThrow(new BillingValidationException("Invalid coded field."));

        String result = controller.review(request, model);

        assertThat(result).isEqualTo(RESULT);
        assertThat(model.getAttribute("correctionError")).isEqualTo(Boolean.TRUE);
        assertThat(model.getAttribute("correctionErrorMessage")).isEqualTo("Invalid coded field.");
        verify(reviewViewModelAssembler, never()).assemble(any());
        verify(submissionService, never()).versionForReview(any());
    }

    @Test
    void shouldReturnErrorWithoutAReview_whenTheInvoiceNoLongerExists() {
        when(preparationService.prepareReviewDraft(any())).thenReturn(draft());
        when(submissionService.versionForReview("42")).thenThrow(new BillingValidationException("FAKE missing invoice"));

        assertThat(controller.review(request, model)).isEqualTo(RESULT);
        assertThat(model.getAttribute("correctionError")).isEqualTo(Boolean.TRUE);
        assertThat(model.getAttribute("correctionErrorMessage")).isEqualTo("FAKE missing invoice");
        assertThat(model.getAttribute("correctionVersion")).isNull();
        assertThat(model.getAttribute("reviewModel")).isNull();
    }

    @Test
    void shouldDefensivelyCopyBillingItems_whenReviewViewModelIsBuilt() {
        java.util.List<BillingCorrectionReviewViewModel.Item> items =
                new java.util.ArrayList<>();
        items.add(new BillingCorrectionReviewViewModel.Item(
                "A001A", "Minor assessment", "1", "10.00", "250"));

        BillingCorrectionReviewViewModel reviewed = BillingCorrectionReviewViewModel.builder()
                .billingItems(items)
                .build();
        items.clear();

        assertThat(reviewed.getBillingItems()).hasSize(1);
        var shown = reviewed.getBillingItems();
        assertThatThrownBy(shown::clear)
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shouldBindDob_fromXmlDobPostedByCorrectionForm() {
        request.setParameter("xml_billing_no", "42");
        request.setParameter("xml_dob", "19800101");
        request.setParameter("xml_vdate", "20260428");
        request.setParameter("xml_appointment_date", "20260429");
        request.setParameter("update_date", "20260430");
        request.setParameter("servicecode0", "A001A");
        request.setParameter("billingunit0", "1");

        when(preparationService.prepareReviewDraft(any())).thenReturn(draft());

        controller.review(request, model);

        ArgumentCaptor<BillingCorrectionValidationCommand> captor =
                forClass(BillingCorrectionValidationCommand.class);
        verify(preparationService).prepareReviewDraft(captor.capture());
        assertThat(captor.getValue().dobText()).isEqualTo("1980-01-01");
        assertThat(captor.getValue().visitDateText()).isEqualTo("2026-04-28");
        assertThat(captor.getValue().billingDateText()).isEqualTo("2026-04-29");
        assertThat(captor.getValue().updateDateText()).isEqualTo("2026-04-30");
    }

    @Test
    void shouldCollectOnlyXmlParameters_whenRequestContainsXmlSubstring() {
        request.setParameter("xml_billing_no", "42");
        request.setParameter("xml_safe", "safe");
        request.setParameter("prefix_xml_bad", "bad");
        request.setParameter("not_xml_bad", "bad");
        request.setParameter("servicecode0", "A001A");
        request.setParameter("billingunit0", "1");

        when(preparationService.prepareReviewDraft(any())).thenReturn(draft());

        controller.review(request, model);

        ArgumentCaptor<BillingCorrectionValidationCommand> captor =
                forClass(BillingCorrectionValidationCommand.class);
        verify(preparationService).prepareReviewDraft(captor.capture());
        assertThat(captor.getValue().xmlParameters())
                .containsEntry("xml_billing_no", "42")
                .containsEntry("xml_safe", "safe")
                .doesNotContainKeys("prefix_xml_bad", "not_xml_bad");
    }

    @Test
    void shouldOrderServiceLinesByNumericSuffix_whenRequestEnumeratesParametersOutOfOrder() {
        request.setParameter("xml_billing_no", "42");
        request.setParameter("xml_dob", "19800101");
        request.setParameter("servicecode2", "C003A");
        request.setParameter("billingunit2", "3");
        request.setParameter("billingamount2", "30.00");
        request.setParameter("servicecode0", "A001A");
        request.setParameter("billingunit0", "1");
        request.setParameter("billingamount0", "10.00");
        request.setParameter("servicecode1", "");
        request.setParameter("billingunit1", "");
        request.setParameter("billingamount1", "");

        when(preparationService.prepareReviewDraft(any())).thenReturn(draft());

        controller.review(request, model);

        ArgumentCaptor<BillingCorrectionValidationCommand> captor =
                forClass(BillingCorrectionValidationCommand.class);
        verify(preparationService).prepareReviewDraft(captor.capture());
        assertThat(captor.getValue().serviceLines())
                .extracting("serviceCode")
                .containsExactly("A001A", "C003A");
    }

    @Test
    void shouldSaveTheReviewedBill_withTheVersionOfTheReview() {
        reviewedBill();

        assertThat(controller.save("original", request, user, model)).isEqualTo(RESULT);

        assertThat(model.asMap()).isEmpty();
        verify(submissionService).submit(eq(user), any(BillingCorrectionSubmitCommand.class), eq("original"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "stale"})
    void shouldShowTheReason_whenTheReviewIsMissingOrStale(String version) {
        reviewedBill();
        doThrow(new BillingValidationException("FAKE review expired"))
                .when(submissionService).submit(eq(user), any(BillingCorrectionSubmitCommand.class), eq(version));

        assertThat(controller.save(version, request, user, model)).isEqualTo(RESULT);

        assertThat(model.getAttribute("correctionError")).isEqualTo(true);
        assertThat(model.getAttribute("correctionErrorMessage")).isEqualTo("FAKE review expired");
        verify(submissionService, never()).versionForReview(any());
    }

    @Test
    void shouldKeepLineBreaksOutOfTheReason_whenTheItemCountIsMalformed() {
        reviewedBill();
        request.setParameter("itemCount", "1\nWARN forged");

        assertThat(controller.save("original", request, user, model)).isEqualTo(RESULT);

        assertThat((String) model.getAttribute("correctionErrorMessage"))
                .contains("invalid item count").doesNotContain("\n").doesNotContain("\r");
        verifyNoInteractions(submissionService);
    }

    private void reviewedBill() {
        request.setParameter("billingNo", "42");
        request.setParameter("content", "<rd>Ref Doctor</rd>");
        request.setParameter("total", "3000");
        request.setParameter("hin", "1234567890");
        request.setParameter("dob", "1980-01-01");
        request.setParameter("visitType", "00");
        request.setParameter("visitDate", "2026-04-28");
        request.setParameter("status", "O");
        request.setParameter("clinicRefCode", "0000");
        request.setParameter("providerNo", "999998");
        request.setParameter("billingDate", "2026-04-28");
        request.setParameter("itemCount", "1");
        request.setParameter("serviceCode_0", "A001A");
        request.setParameter("description_0", "Minor assessment");
        request.setParameter("serviceValue_0", "2000");
        request.setParameter("diagCode_0", "250");
        request.setParameter("quantity_0", "2");
    }

    private static BillingCorrectionReviewDraft draft() {
        return new BillingCorrectionReviewDraft(
                true,
                "",
                "42",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "0",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                "",
                List.of());
    }
}
