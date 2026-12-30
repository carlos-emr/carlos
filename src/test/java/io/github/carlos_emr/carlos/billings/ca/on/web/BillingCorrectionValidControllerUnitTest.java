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

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCorrectionReviewViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.command.BillingCorrectionValidationCommand;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionReviewPreparationService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionSubmissionService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingCorrectionReviewDraft;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingCorrectionReviewViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentCaptor.forClass;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit coverage for {@code BillingCorrectionValidController} request parsing and correction-review handoff. */
@DisplayName("BillingCorrectionValidController")
@Tag("unit")
@Tag("billing")
class BillingCorrectionValidControllerUnitTest extends CarlosUnitTestBase {

    private AutoCloseable mockitoCloseable;

    @Mock private BillingCorrectionSubmissionService submissionService;
    @Mock private BillingCorrectionReviewPreparationService preparationService;
    @Mock private BillingCorrectionReviewViewModelAssembler reviewViewModelAssembler;

    private BillingCorrectionValidController controller;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("POST");

        controller = new BillingCorrectionValidController(preparationService, reviewViewModelAssembler, submissionService);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldRequireBillingWrite_toReviewCorrections() {
        DeclaredRights.assertNeeds(controller, "execute", SecurityInfoManager.WRITE, "_billing");
    }

    @Test
    void shouldForwardReviewModel_withoutLegacySessionCarrierBeans() throws Exception {
        request.setParameter("xml_billing_no", "42");
        request.setParameter("dob", "1980-01-01");
        request.setParameter("xml_vdate", "2026-04-28");
        request.setParameter("xml_appointment_date", "2026-04-28");
        request.setParameter("update_date", "2026-04-29");
        request.setParameter("servicecode0", "A001A");
        request.setParameter("billingunit0", "1");

        BillingCorrectionReviewViewModel model = BillingCorrectionReviewViewModel.builder()
                .dataLoaded(true)
                .billingNo("42")
                .build();
        BillingCorrectionReviewDraft draft = draft();
        when(preparationService.prepareReviewDraft(any())).thenReturn(draft);
        when(submissionService.versionForReview("42")).thenReturn("version");
        when(reviewViewModelAssembler.assemble(draft)).thenReturn(model);

        String result = controller.execute(request);

        assertThat(result).isEqualTo("review");
        assertThat(request.getAttribute("correctionVersion")).isEqualTo("version");
        assertThat(request.getAttribute("reviewModel")).isSameAs(model);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(request.getSession().getAttribute("billing")).isNull();
        assertThat(request.getSession().getAttribute("billingDataBean")).isNull();
        assertThat(request.getSession().getAttribute("billingPatientDataBean")).isNull();
        verify(preparationService).prepareReviewDraft(any());
        verify(reviewViewModelAssembler).assemble(draft);
        verify(submissionService).versionForReview("42");
    }

    @ParameterizedTest
    @ValueSource(strings = {"original", ""})
    void shouldKeepOriginalVersion_whenReviewingAgain(String original) {
        request.setParameter("correctionVersion", original);
        when(preparationService.prepareReviewDraft(any())).thenReturn(draft());

        assertThat(controller.execute(request)).isEqualTo("review");

        assertThat(request.getAttribute("correctionVersion")).isEqualTo(original);
        verify(submissionService, never()).versionForReview(any());
    }

    @Test
    void shouldReturnError_whenReviewPreparationRejectsInput() throws Exception {
        when(preparationService.prepareReviewDraft(any()))
                .thenThrow(new BillingValidationException("Invalid coded field."));

        String result = controller.execute(request);

        assertThat(result).isEqualTo("error");
        assertThat(request.getAttribute("correctionError")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("correctionErrorMessage")).isEqualTo("Invalid coded field.");
        verify(reviewViewModelAssembler, never()).assemble(any());
        verify(submissionService, never()).versionForReview(any());
    }

    @Test
    void shouldReturnErrorWithoutAReview_whenTheInvoiceNoLongerExists() {
        when(preparationService.prepareReviewDraft(any())).thenReturn(draft());
        when(submissionService.versionForReview("42")).thenThrow(new BillingValidationException("FAKE missing invoice"));

        assertThat(controller.execute(request)).isEqualTo("error");
        assertThat(request.getAttribute("correctionError")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("correctionErrorMessage")).isEqualTo("FAKE missing invoice");
        assertThat(request.getAttribute("correctionVersion")).isNull();
        assertThat(request.getAttribute("reviewModel")).isNull();
    }

    @Test
    void shouldDefensivelyCopyBillingItems_whenReviewViewModelIsBuilt() {
        java.util.List<BillingCorrectionReviewViewModel.Item> items =
                new java.util.ArrayList<>();
        items.add(new BillingCorrectionReviewViewModel.Item(
                "A001A", "Minor assessment", "1", "10.00", "250"));

        BillingCorrectionReviewViewModel model = BillingCorrectionReviewViewModel.builder()
                .billingItems(items)
                .build();
        items.clear();

        assertThat(model.getBillingItems()).hasSize(1);
        assertThatThrownBy(() -> model.getBillingItems().clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shouldBindDob_fromXmlDobPostedByCorrectionForm() throws Exception {
        request.setParameter("xml_billing_no", "42");
        request.setParameter("xml_dob", "19800101");
        request.setParameter("xml_vdate", "20260428");
        request.setParameter("xml_appointment_date", "20260429");
        request.setParameter("update_date", "20260430");
        request.setParameter("servicecode0", "A001A");
        request.setParameter("billingunit0", "1");

        when(preparationService.prepareReviewDraft(any())).thenReturn(draft());

        controller.execute(request);

        ArgumentCaptor<BillingCorrectionValidationCommand> captor =
                forClass(BillingCorrectionValidationCommand.class);
        verify(preparationService).prepareReviewDraft(captor.capture());
        assertThat(captor.getValue().dobText()).isEqualTo("1980-01-01");
        assertThat(captor.getValue().visitDateText()).isEqualTo("2026-04-28");
        assertThat(captor.getValue().billingDateText()).isEqualTo("2026-04-29");
        assertThat(captor.getValue().updateDateText()).isEqualTo("2026-04-30");
    }

    @Test
    void shouldCollectOnlyXmlParameters_whenRequestContainsXmlSubstring() throws Exception {
        request.setParameter("xml_billing_no", "42");
        request.setParameter("xml_safe", "safe");
        request.setParameter("prefix_xml_bad", "bad");
        request.setParameter("not_xml_bad", "bad");
        request.setParameter("servicecode0", "A001A");
        request.setParameter("billingunit0", "1");

        when(preparationService.prepareReviewDraft(any())).thenReturn(draft());

        controller.execute(request);

        ArgumentCaptor<BillingCorrectionValidationCommand> captor =
                forClass(BillingCorrectionValidationCommand.class);
        verify(preparationService).prepareReviewDraft(captor.capture());
        assertThat(captor.getValue().xmlParameters())
                .containsEntry("xml_billing_no", "42")
                .containsEntry("xml_safe", "safe")
                .doesNotContainKeys("prefix_xml_bad", "not_xml_bad");
    }

    @Test
    void shouldOrderServiceLinesByNumericSuffix_whenRequestEnumeratesParametersOutOfOrder() throws Exception {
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

        controller.execute(request);

        ArgumentCaptor<BillingCorrectionValidationCommand> captor =
                forClass(BillingCorrectionValidationCommand.class);
        verify(preparationService).prepareReviewDraft(captor.capture());
        assertThat(captor.getValue().serviceLines())
                .extracting("serviceCode")
                .containsExactly("A001A", "C003A");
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
