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
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.ManageBillingFormBillTypeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.ManageBillingFormViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.ManageBillingFormBillTypeViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.ManageBillingFormViewModel;
import io.github.carlos_emr.carlos.commn.model.CtlBillingService;
import io.github.carlos_emr.carlos.commn.model.CtlBillingServicePremium;
import io.github.carlos_emr.carlos.commn.model.CtlDiagCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
    private static final String PAGE = "billing/CA/ON/manageBillingform";

    private final BillingFormConfigurationService forms = mock(BillingFormConfigurationService.class);
    private final ManageBillingFormViewModelAssembler pages = mock(ManageBillingFormViewModelAssembler.class);
    private final ManageBillingFormBillTypeViewModelAssembler billTypes =
            mock(ManageBillingFormBillTypeViewModelAssembler.class);
    private final ServiceCodeFormController controller = new ServiceCodeFormController(forms, pages, billTypes);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final Model model = new ExtendedModelMap();
    private final PageMessages messages = PageRequests.messages();

    @ParameterizedTest
    @ValueSource(strings = {"show", "add", "saveServices", "showBillType", "saveBillType", "saveDiagnoses", "savePremium",
            "deletePremium", "delete"})
    void shouldNeedTheRightToAdministerBilling_forEveryPage(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_admin.billing");
    }

    @Test
    void shouldShowThePage_withItsModel() {
        ManageBillingFormViewModel shown = mock(ManageBillingFormViewModel.class);
        when(pages.assemble("MFP", "dxcode")).thenReturn(shown);

        assertThat(controller.show("MFP", "dxcode", model)).isEqualTo(PAGE);

        assertThat(model.getAttribute("manageBillingformModel")).isSameAs(shown);
    }

    @Test
    void shouldShowTheTypeOfBill_withItsModel() {
        ManageBillingFormBillTypeViewModel shown = mock(ManageBillingFormBillTypeViewModel.class);
        when(billTypes.assemble(request)).thenReturn(shown);

        assertThat(controller.showBillType(request, model)).isEqualTo("billing/CA/ON/manageBillingform_billtype");

        assertThat(model.getAttribute("billtypeModel")).isSameAs(shown);
    }

    @Test
    void shouldSaveTheTypeOfBill_ofAForm() throws Exception {
        when(forms.updateBillingTypeAssociation("ABC", "PAT", "no")).thenReturn(true);

        assertThat(call("saveBillType", new DefaultBillTypeForm("ABC", "PAT", "no")))
                .isEqualTo("billing/CA/ON/dbManageBillingform_billtype");
    }

    @Test
    void shouldAnswerNotFound_whenTheFormHasNoTypeToChange() throws Exception {
        assertThat(call("saveBillType", new DefaultBillTypeForm("ABC", "PAT", "HCP"))).isNull();

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
    }

    @Nested
    @DisplayName("A new form")
    class Added {

        @Test
        void shouldBeStored_withItsGroupsAndTypeOfBill() throws Exception {
            when(forms.add("Z01", "x".repeat(150), List.of("y".repeat(30), "Two", "Three"), "PAT")).thenReturn(true);

            assertThat(call("add", new NewServiceCodeForm("Z01", "x".repeat(150), "y".repeat(30), "Two", "Three", "PAT")))
                    .isEqualTo(FORMS);
        }

        @Test
        @DisplayName("should be refused with what was typed if there is a form with this id")
        void shouldBeRefused_whenTheIdIsTaken() throws Exception {
            assertRefused(new NewServiceCodeForm("Z01", "A&B #1", "One", "Two", "Three", "no"),
                    "Error: Service Type ID 'Z01' already exists.");
        }

        @ParameterizedTest
        @CsvSource(textBlock = """
                '', Name, One, no,  Service Type ID must be 1 to 3
                A&B, Name, One, no,  Service Type ID must be 1 to 3
                ABCD, Name, One, no, Service Type ID must be 1 to 3
                Z01, ' ', One, no,   Groups Description must be entered
                Z01, Name, '', no,   Groups Description must be entered
                Z01, 151, One, no,   at most 150 characters
                Z01, Name, 31, no,   at most 150 characters
                Z01, Name, One, '',  Invalid bill type
                Z01, Name, One, pat, Invalid bill type
                """)
        void shouldBeRefused_whenAFieldIsWrong(String id, String name, String group, String billType, String problem)
                throws Exception {
            String tooLongIfANumber = name.equals("151") ? "x".repeat(151) : name;

            assertRefused(new NewServiceCodeForm(id, tooLongIfANumber, "One", group.equals("31") ? "y".repeat(31) : group,
                    "Three", billType), problem);
            verifyNoInteractions(forms);
        }

        private void assertRefused(NewServiceCodeForm form, String problem) throws Exception {
            ManageBillingFormViewModel shown = mock(ManageBillingFormViewModel.class);
            when(pages.assemble("000", null)).thenReturn(shown);

            assertThat(call("add", form)).isEqualTo(PAGE);

            assertThat(Stream.concat(messages.errors().stream(), messages.fieldErrors().values().stream().flatMap(List::stream)))
                    .singleElement().asString().contains(problem);
            assertThat(model.getAttribute("newForm")).isEqualTo(form);
            assertThat(model.getAttribute("manageBillingformModel")).isSameAs(shown);
        }

        @ParameterizedTest
        @ValueSource(strings = {"Bad\tName", "Bad\nName"})
        void shouldBeRefused_whenANameHasAControlCharacter(String name) throws Exception {
            assertRefused(new NewServiceCodeForm("Z01", name, "One", "Two", "Three", "no"),
                    "without line breaks or other control characters");
        }

        @Test
        void shouldBeRefused_whenANameOfAGroupHasAControlCharacter() throws Exception {
            assertRefused(new NewServiceCodeForm("Z01", "Name", "One", "Two", "Bad\nName", "no"),
                    "without line breaks or other control characters");
        }

        @ParameterizedTest
        @ValueSource(strings = {"no", "ODP", "WCB", "NOT", "IFH", "PAT", "OCF", "ODS", "CPP", "STD"})
        void shouldBeAccepted_withEachTypeOfBillOfThePage(String billType) throws Exception {
            when(forms.add("Z01", "Name", List.of("One", "Two", "Three"), billType)).thenReturn(true);

            assertThat(call("add", new NewServiceCodeForm("Z01", "Name", "One", "Two", "Three", billType))).isEqualTo(FORMS);
        }

        @Test
        void shouldBeRefused_whenNoFieldIsSent() throws Exception {
            assertThat(call("add", new NewServiceCodeForm(null, null, null, null, null, null))).isEqualTo(PAGE);

            verifyNoInteractions(forms);
        }
    }

    @Nested
    @DisplayName("The service codes of a form")
    class Services {

        @Test
        @DisplayName("should replace the old ones with those that are filled in, without the spaces around them")
        void shouldReplaceTheOldOnes_withThoseThatAreFilledIn() throws Exception {
            request.setParameter("group1", "Common Codes");
            request.setParameter("group1_service0", "\t A007A \r\n");
            request.setParameter("group1_service0_order", "7");
            request.setParameter("group1_service1", " ");
            request.setParameter("group1_service1_order", "invalid");
            request.setParameter("group3_service19", "K005A");
            request.setParameter("group3_service19_order", "");
            request.setParameter("group3_service20", "K130A");

            assertThat(call("saveServices", new BillingFormServicesForm("42", "Family Medicine"))).isEqualTo(FORMS);

            ArgumentCaptor<List<CtlBillingService>> saved = ArgumentCaptor.captor();
            verify(forms).replaceServiceCodes(eq("42"), saved.capture());
            assertThat(saved.getValue())
                    .extracting(CtlBillingService::getServiceType, CtlBillingService::getServiceTypeName,
                            CtlBillingService::getServiceGroup, CtlBillingService::getServiceGroupName,
                            CtlBillingService::getServiceCode, CtlBillingService::getServiceOrder, CtlBillingService::getStatus)
                    .containsExactly(tuple("42", "Family Medicine", "Group1", "Common Codes", "A007A", 7, "A"),
                            tuple("42", "Family Medicine", "Group3", "", "K005A", 0, "A"));
        }

        @Test
        @DisplayName("should all stay as they are if one order is no number")
        void shouldStay_whenAnOrderIsNoNumber() {
            request.setParameter("group1_service0", "A007A");
            request.setParameter("group1_service0_order", "1");
            request.setParameter("group1_service1", "K005A");
            request.setParameter("group1_service1_order", "1,2");

            assertThatThrownBy(() -> call("saveServices", new BillingFormServicesForm("42", "Family Medicine")))
                    .isInstanceOfSatisfying(ResponseStatusException.class, refused -> {
                        assertThat(refused.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                        assertThat(refused.getReason()).isEqualTo("Invalid service order: group1_service1=1,2");
                    });
            verifyNoInteractions(forms);
        }

        /** Otherwise it would delete them all. */
        @Test
        void shouldStay_whenARequestHasNoFieldForThem() {
            assertThatThrownBy(() -> call("saveServices", new BillingFormServicesForm("42", "Family Medicine")))
                    .isInstanceOf(ResponseStatusException.class);
            verifyNoInteractions(forms);
        }
    }

    @Test
    void shouldReplaceTheDiagnoses_withThoseThatAreFilledIn() throws Exception {
        assertThat(call("saveDiagnoses", new BillingFormDiagnosesForm("ABC", List.of("250", "", "401")))).isEqualTo(FORMS);

        ArgumentCaptor<List<CtlDiagCode>> saved = ArgumentCaptor.captor();
        verify(forms).replaceDiagCodes(eq("ABC"), saved.capture());
        assertThat(saved.getValue())
                .extracting(CtlDiagCode::getServiceType, CtlDiagCode::getDiagnosticCode, CtlDiagCode::getStatus)
                .containsExactly(tuple("ABC", "250", "A"), tuple("ABC", "401", "A"));
    }

    /** Otherwise it would delete them all. */
    @Test
    void shouldKeepTheDiagnoses_whenARequestHasNoFieldForThem() {
        assertThatThrownBy(() -> call("saveDiagnoses", new BillingFormDiagnosesForm("ABC", null)))
                .isInstanceOfSatisfying(MethodArgumentNotValidException.class,
                        failure -> assertThat(failure.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(forms);
    }

    @Test
    void shouldAddAPremium_forEachCodeThatIsFilledIn() {
        assertThat(controller.savePremium(List.of("K130A", "", "Q012A"))).isEqualTo(FORMS);

        ArgumentCaptor<List<CtlBillingServicePremium>> added = ArgumentCaptor.captor();
        verify(forms).addPremiumServiceCodes(added.capture());
        assertThat(added.getValue())
                .extracting(CtlBillingServicePremium::getServiceTypeName, CtlBillingServicePremium::getServiceCode,
                        CtlBillingServicePremium::getStatus)
                .containsExactly(tuple("Office", "K130A", "A"), tuple("Office", "Q012A", "A"));
    }

    @Test
    void shouldDeleteThePremiums_ofTheCheckedCodes() {
        assertThat(controller.deletePremium(List.of("K130A", "Q012A"))).isEqualTo(FORMS);

        verify(forms).removePremiumServiceCodes(List.of("K130A", "Q012A"));
    }

    @Test
    void shouldDeleteNoPremium_whenNoCodeIsChecked() {
        assertThat(controller.deletePremium(null)).isEqualTo(FORMS);

        verifyNoInteractions(forms);
    }

    @Test
    void shouldDeleteTheForm_withEverythingThatBelongsToIt() throws Exception {
        assertThat(call("delete", new BillingFormDeletionForm("ABC"))).isEqualTo("billing/CA/ON/dbManageBillingform_delete");

        verify(forms).deleteServiceTypeAndCascade("ABC");
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldChangeNothing_whenTheRequestNamesNoForm(String form) {
        request.setParameter("group1_service0", "A007A");

        assertThatThrownBy(() -> call("saveBillType", new DefaultBillTypeForm(form, "PAT", "HCP")))
                .isInstanceOfSatisfying(MethodArgumentNotValidException.class,
                        failure -> assertThat(failure.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> call("saveDiagnoses", new BillingFormDiagnosesForm(form, List.of("250"))))
                .isInstanceOfSatisfying(MethodArgumentNotValidException.class,
                        failure -> assertThat(failure.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> call("saveServices", new BillingFormServicesForm(form, "")))
                .isInstanceOfSatisfying(MethodArgumentNotValidException.class,
                        failure -> assertThat(failure.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> call("delete", new BillingFormDeletionForm(form)))
                .isInstanceOfSatisfying(MethodArgumentNotValidException.class,
                        failure -> assertThat(failure.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(forms);
    }

    /** As the page servlet does it: the rules of the form are checked before the handler runs. */
    private String call(String handler, Object form) throws Exception {
        return PageRequests.call(controller, handler, request, response, form, messages, model);
    }
}
