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


import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billing.CA.BillingPatientNameLoader;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipBillingHistoryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnHistorySpecialistViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnHistoryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOhipBillingHistoryViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnHistorySpecialistViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnHistoryViewModel;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The bills of a patient")
class BillingHistoryControllerUnitTest extends CarlosUnitTestBase {

    private final LoggedInInfo user = new LoggedInInfo();
    private final BillingOnHistoryViewModelAssembler history = mock(BillingOnHistoryViewModelAssembler.class);
    private final BillingOnHistorySpecialistViewModelAssembler historyForSpecialist =
            mock(BillingOnHistorySpecialistViewModelAssembler.class);
    private final BillingOhipBillingHistoryViewModelAssembler retiredBill =
            mock(BillingOhipBillingHistoryViewModelAssembler.class);
    private final DemographicManager patients = mock(DemographicManager.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BillingHistoryController controller = new BillingHistoryController(history, historyForSpecialist,
            mock(BillingOnDisplayViewModelAssembler.class), retiredBill, new BillingPatientNameLoader(patients), rights);
    private final Model model = new ExtendedModelMap();

    @BeforeEach
    void allowTheBillsOfPatient42Alone() {
        when(rights.hasPrivilege(user, "_billing", "r", "42")).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(user, 42)).thenReturn(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"showForSpecialist", "showBill", "showRetiredBill"})
    void shouldNeedTheRightToReadBills_forThePagesThatDoNotAskForThePatient(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "r", "_billing");
    }

    @Test
    void shouldShowTheHistory_whenTheRightIsForThisPatientAlone() throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), eq("42"))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, BillingHistoryController.class, () -> controller)) {
            MockHttpServletRequest request = pages.signedIn("GET", "/billing/CA/ON/ViewBillingONHistory");
            request.setParameter("demographic_no", "42");

            assertThat(pages.send(request).getStatus()).isEqualTo(200);

            request = pages.signedIn("GET", "/billing/CA/ON/ViewBillingONHistory");
            request.setParameter("demographic_no", "43");
            assertThat(pages.send(request).getStatus()).isEqualTo(403);
        }
    }

    @Test
    void shouldRefuseTheHistory_whenTheUserMayNotReadTheBillsOfThePatient() {
        when(rights.hasPrivilege(user, "_billing", "r", "42")).thenReturn(false);

        assertThatThrownBy(() -> controller.show("42", user, model)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");

        verifyNoInteractions(history);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRefuseTheHistory_whenTheRecordOfThePatientIsLocked() {
        when(rights.isAllowedAccessToPatientRecord(user, 42)).thenReturn(false);

        assertThatThrownBy(() -> controller.show("042", user, model)).isInstanceOf(SecurityException.class);

        verifyNoInteractions(history);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRefuseTheEmptyHistory_withoutTheRightToReadBills() {
        assertThatThrownBy(() -> controller.show(null, user, model)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");
    }

    @Test
    void shouldAuditOneRead_whenTheHistoryIsOpened() {
        BillingOnHistoryViewModel shown = mock(BillingOnHistoryViewModel.class);
        when(history.assemble(user, "42")).thenReturn(shown);

        assertThat(controller.show("42", user, model)).isEqualTo("billing/CA/ON/billingONHistory");

        assertThat(model.getAttribute("historyModel")).isSameAs(shown);
        verifyOneReadOfPatient42();
    }

    @Test
    void shouldAuditOneRead_whenTheHistoryForASpecialistIsOpened() {
        BillingOnHistorySpecialistViewModel shown = mock(BillingOnHistorySpecialistViewModel.class);
        when(historyForSpecialist.assemble(eq("42"), any(), eq("30"), eq("A007A"))).thenReturn(shown);

        assertThat(controller.showForSpecialist("42", "30", "A007A", new MockHttpServletRequest(), user, model))
                .isEqualTo("billing/CA/ON/billingONHistorySpec");

        assertThat(model.getAttribute("historySpecModel")).isNotNull();
        verifyOneReadOfPatient42();
    }

    @Test
    void shouldNameThePatient_asTheRecordOfThePatientDoes() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        request.setParameter("demographic_no", "42");
        request.setParameter("demo_name", "FAKE-Other, Name");
        Demographic alice = new Demographic();
        alice.setLastName("FAKE-History");
        alice.setFirstName("Alice");
        when(patients.getDemographic(user, 42)).thenReturn(alice);

        controller.showForSpecialist("42", null, null, request, user, model);

        verify(historyForSpecialist).assemble("42", "FAKE-History, Alice", null, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"042", "+42", " 42 "})
    void shouldAuditThePatientThatIsShown_whenTheNumberIsWrittenAnotherWay(String patient) {
        controller.show(patient, user, model);

        verify(history).assemble(user, "42");
        verifyOneReadOfPatient42();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "abc", "42 OR 1=1", "-5", "0"})
    void shouldAuditNothing_whenNoPatientIsNamed(String patient) {
        when(rights.hasPrivilege(user, "_billing", "r", null)).thenReturn(true);

        controller.show(patient, user, model);

        logActionMock.verifyNoInteractions();
    }

    private void verifyOneReadOfPatient42() {
        logActionMock.verify(() -> LogAction.addLog(user, LogConst.READ, LogConst.CON_BILLING_HISTORY, "42", "42", null));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldShowABillOfTheOldTable_byItsNumber() {
        BillingOhipBillingHistoryViewModel shown = mock(BillingOhipBillingHistoryViewModel.class);
        when(retiredBill.assemble("123456789")).thenReturn(shown);

        assertThat(controller.showRetiredBill(new RetiredBillForm("123456789"), model)).isEqualTo("billing/CA/ON/billingOB2");

        assertThat(model.getAttribute("ob2Model")).isSameAs(shown);
    }

    @Test
    void shouldPreserveLeadingZeros_whenTheOldBillNumberIsBound() throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(retiredBill.assemble("000001234")).thenReturn(mock(BillingOhipBillingHistoryViewModel.class));
        try (PageServletFixture pages = PageServletFixture.with(rights, BillingHistoryController.class, () -> controller)) {
            MockHttpServletRequest request = pages.signedIn("GET", "/billing/CA/ON/ViewBillingOB2");
            request.setParameter("billing_no", "000001234");

            assertThat(pages.send(request).getStatus()).isEqualTo(200);
        }
        verify(retiredBill).assemble("000001234");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "12a", "-1", "+1", "1234567890", "99999999999"})
    void shouldAnswerBadRequest_whenNoBillCanHaveTheNumber(String billingNo) throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, BillingHistoryController.class, () -> controller)) {
            MockHttpServletRequest request = pages.signedIn("GET", "/billing/CA/ON/ViewBillingOB2");
            Optional.ofNullable(billingNo).ifPresent(sent -> request.setParameter("billing_no", sent));

            assertThat(pages.send(request).getStatus()).isEqualTo(400);
        }
        verifyNoInteractions(retiredBill);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "0", "-5", "99999999999"})
    void shouldAnswerBadRequest_whenNoPatientCanHaveTheNumber(String patient) throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, BillingHistoryController.class, () -> controller)) {
            MockHttpServletRequest request = pages.signedIn("GET", "/billing/CA/ON/ViewBillingONHistorySpec");
            request.setParameter("demographic_no", patient);

            assertThat(pages.send(request).getStatus()).isEqualTo(400);
        }
    }
}
