/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.WebApplicationContext;

import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.form.OriginalFormFixture;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

/**
 * {@link WCBAction22Action}, the BC WCB form's save ({@code billing/CA/BC/formwcb}): it writes a
 * {@code wcb} row, so it takes only the form's POST (issue #4864 item 8). A GET or HEAD used to save
 * a form as well.
 */
@Tag("unit")
@Tag("billing")
@DisplayName("WCBAction22Action")
class WCBAction22ActionUnitTest extends CarlosUnitTestBase {

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servlet;
    private BillingmasterDAO billingmasterDao;
    private OriginalFormTable originals;
    private SecurityInfoManager security;

    @BeforeEach
    void wire() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        lenient().when(security.hasPrivilege(any(), eq("_billing"), eq("w"),
                org.mockito.ArgumentMatchers.anyString())).thenReturn(true);
        lenient().when(security.isAllowedAccessToPatientRecord(any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        lenient().when(security.hasPrivilege(any(), eq("_billing"), eq("r"), org.mockito.ArgumentMatchers.anyString())).thenReturn(true);
        billingmasterDao = createAndRegisterMock(BillingmasterDAO.class);
        lenient().doAnswer(call -> {
            WCB report = call.getArgument(0);
            report.setId(55);
            return null;
        }).when(billingmasterDao).save(any(WCB.class), any(FormSubmissionGuard.Claim.class));
        originals = spy(OriginalFormFixture.writableTables());
        registerMock(OriginalFormTable.class, originals);

        // The save also finds the DAO through the web context, where it holds two beans of the type
        // until #4864 Part 1 resolves it through SpringUtils; either way this DAO answers.
        MockServletContext context = new MockServletContext();
        WebApplicationContext web = mock(WebApplicationContext.class);
        lenient().when(web.getBean(BillingmasterDAO.class)).thenReturn(billingmasterDao);
        context.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, web);

        request = new MockHttpServletRequest(context);
        request.setContextPath("/carlos");
        MockHttpSession session = new MockHttpSession(context);
        session.setAttribute("user", "97001");
        LoggedInInfo.setLoggedInInfoIntoSession(session, mock(LoggedInInfo.class));
        request.setSession(session);
        request.setParameter("demographic_no", "42");
        request.setParameter(FormSubmissionGuard.PARAMETER,
                FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.WCB_REPORT_ADD, "42"));
        response = new MockHttpServletResponse();
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
    }

    @Test
    void shouldRefuseReportSave_withoutGeneralWritePrivilege() {
        request.setMethod("POST");
        when(security.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);

        assertThatThrownBy(postedForm()::execute)
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_billing)");
        verifyNoInteractions(billingmasterDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "saveAndClose", "saveandbill"})
    void shouldReplaySavedReport_whenSubmittedTwice(String button) throws Exception {
        request.setMethod("POST");
        request.setParameter(button, "FAKE");

        WCBAction22Action first = postedForm();
        first.setW_feeitem("19950");
        first.setW_icd9("250");
        first.setW_servicedate("2026-11-01");
        String result = first.execute();
        Object handoff = request.getAttribute(BillingBCSetup2Action.WCB_HANDOFF);
        request.removeAttribute(BillingBCSetup2Action.WCB_HANDOFF);
        var stored = ArgumentCaptor.forClass(WCB.class);
        verify(billingmasterDao).save(stored.capture(), any(FormSubmissionGuard.Claim.class));
        when(billingmasterDao.getWCBForm("55")).thenReturn(stored.getValue());

        response = new MockHttpServletResponse();
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        request.removeAttribute("WCBFormId");
        request.removeAttribute("billingcodes");
        request.removeAttribute("icd9");
        request.removeParameter(button);
        request.setParameter("saveandbill".equals(button) ? "saveAndClose" : "saveandbill", "FAKE");
        WCBAction22Action repeat = postedForm();
        repeat.setW_feeitem("19950");
        repeat.setW_icd9("250");
        repeat.setW_servicedate("2026-11-01");
        assertThat(repeat.execute()).isEqualTo(result);
        verify(billingmasterDao).save(any(WCB.class), any(FormSubmissionGuard.Claim.class));
        if ("save".equals(button)) {
            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing/CA/BC/viewformwcb?demographic_no=42&formId=55");
        } else {
            assertThat(request.getAttribute("WCBFormId")).isEqualTo(55);
            if ("saveandbill".equals(button)) {
                assertThat(result).isEqualTo("newbill");
                assertThat(request.getAttribute(BillingBCSetup2Action.WCB_HANDOFF)).isNotNull().isEqualTo(handoff);
                assertThat(request.getAttribute("billingcodes")).isEqualTo(java.util.List.of("19950"));
                assertThat(request.getAttribute("icd9")).isEqualTo("250");
            } else {
                assertThat(result).isEqualTo("saveAndClose");
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"billRegion", "billForm", "providerview", "apptProvider_no", "xml_provider", "user_no"})
    void shouldNotRerouteTheBill_whenBillingContextChanges(String field) throws Exception {
        request.setMethod("POST");
        request.setParameter("saveandbill", "FAKE");
        request.setParameter("billRegion", "BC");
        assertThat(postedForm().execute()).isEqualTo("newbill");
        request.removeAttribute(BillingBCSetup2Action.WCB_HANDOFF);
        request.setParameter(field, "ON");

        assertThat(postedForm().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.wcb.savedReportUnchanged");
        assertThat(request.getAttribute(BillingBCSetup2Action.WCB_HANDOFF)).isNull();
        verify(billingmasterDao).save(any(WCB.class), any(FormSubmissionGuard.Claim.class));
    }

    @Test
    void shouldNotInsert_whenChartIsLockedDespiteBillingWrite() {
        request.setMethod("POST");
        when(security.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(false);

        assertThatThrownBy(postedForm()::execute).isInstanceOf(SecurityException.class).hasMessage("Patient record access denied");
        verifyNoInteractions(billingmasterDao);
    }

    @Test
    void shouldNotReplay_whenChartLocksAfterSaveDespiteBillingRead() throws Exception {
        request.setMethod("POST");
        request.setParameter("saveandbill", "FAKE");
        assertThat(postedForm().execute()).isEqualTo("newbill");
        when(security.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(false);

        assertThatThrownBy(postedForm()::execute).isInstanceOf(SecurityException.class).hasMessage("Patient record access denied");
        verify(billingmasterDao, never()).getWCBForm(any());
        verify(billingmasterDao).save(any(WCB.class), any(FormSubmissionGuard.Claim.class));
    }

    @Test
    void shouldWarnInsteadOfClosing_whenAnswersChangedAfterSaving() throws Exception {
        request.setMethod("POST");
        request.setParameter("saveAndClose", "FAKE");
        assertThat(postedForm().execute()).isEqualTo("saveAndClose");
        request.removeAttribute("WCBFormId");
        WCBAction22Action changed = postedForm();
        changed.setW_diagnosis("FAKE revised diagnosis");

        assertThat(changed.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.wcb.savedReportUnchanged");
        assertThat(request.getAttribute("WCBFormId")).isNull();
        verify(billingmasterDao).save(any(WCB.class), any(FormSubmissionGuard.Claim.class));
    }

    @Test
    void shouldPreserveAccessDenial_whenCheckingTheOriginalTable() {
        request.setMethod("POST");
        doThrow(new SecurityException()).when(originals).requireWritable("wcb");

        assertThatThrownBy(postedForm()::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(billingmasterDao);
    }

    @Test
    void shouldSaveAndReplay_whenPatientAndReportAreTheLargestPositiveIntegers() throws Exception {
        String patient = Integer.toString(Integer.MAX_VALUE);
        request.setParameter("demographic_no", patient);
        request.setMethod("POST");
        request.setParameter("saveAndClose", "FAKE");
        request.setParameter(FormSubmissionGuard.PARAMETER,
                FormSubmissionGuard.issue(request.getSession(), FormSubmissionGuard.Scope.WCB_REPORT_ADD, patient));

        doAnswer(call -> {
            WCB report = call.getArgument(0);
            report.setId(Integer.MAX_VALUE);
            return null;
        }).when(billingmasterDao).save(any(WCB.class), any(FormSubmissionGuard.Claim.class));
        var first = postedForm();
        first.setDemographic_no(patient);
        assertThat(first.execute()).isEqualTo("saveAndClose");
        var stored = ArgumentCaptor.forClass(WCB.class);
        verify(billingmasterDao).save(stored.capture(), any(FormSubmissionGuard.Claim.class));
        assertThat(stored.getValue().getDemographic_no()).isEqualTo(Integer.MAX_VALUE);
        when(billingmasterDao.getWCBForm("2147483647")).thenReturn(stored.getValue());

        request.removeAttribute("WCBFormId");
        var repeat = postedForm();
        repeat.setDemographic_no(patient);
        assertThat(repeat.execute()).isEqualTo("saveAndClose");
        assertThat(request.getAttribute("WCBFormId")).isEqualTo(Integer.MAX_VALUE);
        verify(billingmasterDao).save(any(WCB.class), any(FormSubmissionGuard.Claim.class));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {" 42 ", "042", "+42", "0", "-1", "2147483648"})
    void shouldRejectNonCanonicalPatient_onReplay(String patient) throws Exception {
        request.setMethod("POST");
        request.setParameter("saveAndClose", "FAKE");
        assertThat(postedForm().execute()).isEqualTo("saveAndClose");
        if (patient == null) request.removeParameter("demographic_no");
        else request.setParameter("demographic_no", patient);
        WCBAction22Action repeat = postedForm();
        repeat.setDemographic_no(patient);
        assertThat(repeat.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(billingmasterDao).save(any(WCB.class), any(FormSubmissionGuard.Claim.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"42", "43"})
    void shouldRejectRepeatedPatients_beforeClaimAndOnReplay(String second) throws Exception {
        request.setMethod("POST");
        request.setParameter("saveandbill", "FAKE");
        request.addParameter("demographic_no", second);
        assertThat(postedForm().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(billingmasterDao);

        response = new MockHttpServletResponse();
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        request.setParameter("demographic_no", "42");
        assertThat(postedForm().execute()).isEqualTo("newbill");
        request.addParameter("demographic_no", second);
        assertThat(postedForm().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(billingmasterDao).save(any(WCB.class), any(FormSubmissionGuard.Claim.class));
        org.mockito.Mockito.verifyNoMoreInteractions(billingmasterDao);
    }

    @Test
    void shouldRejectThePost_whenBoundAndForwardedPatientsDisagree() throws Exception {
        request.setMethod("POST");
        request.setParameter("demographic_no", "43");
        assertThat(postedForm().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(billingmasterDao);
    }

    @Test
    void shouldRefuseBothAttempts_whenStorageReturnsNoReportId() throws Exception {
        request.setMethod("POST");
        request.setParameter("saveandbill", "FAKE");
        doAnswer(call -> {
            FormSubmissionGuard.Claim claim = call.getArgument(1);
            claim.storageStarted();
            return null;
        }).when(billingmasterDao).save(any(WCB.class), any(FormSubmissionGuard.Claim.class));

        assertThat(postedForm().execute()).isEqualTo("submissionRefused");
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(postedForm().execute()).isEqualTo("submissionRefused");
        assertThat(request.getAttribute("WCBFormId")).isNull();
        verify(billingmasterDao).save(any(WCB.class), any(FormSubmissionGuard.Claim.class));
    }

    @Test
    void shouldNotSave_whenPatientWriteAccessWasRevokedAfterOpening() {
        request.setMethod("POST");
        when(security.hasPrivilege(any(), eq("_billing"), eq("w"), eq("42"))).thenReturn(false);
        assertThatThrownBy(postedForm()::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(billingmasterDao);
    }

    @Test
    void shouldNotReadTheReport_whenPatientAccessWasRevokedBeforeReplay() throws Exception {
        request.setMethod("POST");
        request.setParameter("saveandbill", "FAKE");
        assertThat(postedForm().execute()).isEqualTo("newbill");
        when(security.hasPrivilege(any(), eq("_billing"), eq("r"), eq("42"))).thenReturn(false);

        assertThatThrownBy(postedForm()::execute).isInstanceOf(SecurityException.class);
        verify(billingmasterDao, never()).getWCBForm(any());
    }

    @Test
    void shouldRefuseBilling_whenSavedReportNoLongerBelongsToPatient() throws Exception {
        request.setMethod("POST");
        request.setParameter("saveAndClose", "FAKE");
        assertThat(postedForm().execute()).isEqualTo("saveAndClose");
        request.removeParameter("saveAndClose");
        request.removeAttribute("WCBFormId");
        request.setParameter("saveandbill", "FAKE");
        WCB transferred = new WCB();
        transferred.setDemographic_no(43);
        when(billingmasterDao.getWCBForm("55")).thenReturn(transferred);

        assertThat(postedForm().execute()).isEqualTo("submissionRefused");
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute("WCBFormId")).isNull();
        verify(billingmasterDao).save(any(WCB.class), any(FormSubmissionGuard.Claim.class));
    }

    @Test
    void shouldRefuseMissingTokenOrDifferentPatient_beforeSaving() throws Exception {
        request.setMethod("POST");
        var other = postedForm();
        request.setParameter("demographic_no", "43");
        other.setDemographic_no("43");
        assertThat(other.execute()).isEqualTo("submissionRefused");
        assertThat(response.getStatus()).isEqualTo(409);
        request.setParameter("demographic_no", "42");
        request.removeParameter(FormSubmissionGuard.PARAMETER);
        assertThat(postedForm().execute()).isEqualTo("submissionRefused");
        verifyNoInteractions(billingmasterDao);
    }

    @Test
    void shouldAllowRetry_whenConversionFailsBeforeStorage() throws Exception {
        request.setMethod("POST");
        var invalid = postedForm();
        invalid.setW_duration("invalid");
        assertThat(invalid.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(billingmasterDao);
        response = new MockHttpServletResponse();
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        request.setParameter("saveAndClose", "FAKE");
        assertThat(postedForm().execute()).isEqualTo("saveAndClose");
        verify(billingmasterDao).save(any(WCB.class), any(FormSubmissionGuard.Claim.class));
    }

    @AfterEach
    void close() {
        servlet.close();
    }

    private WCBAction22Action postedForm() {
        WCBAction22Action action = new WCBAction22Action();
        action.setDemographic_no("42");
        action.setW_duration("1");
        action.setW_lname("FAKE-PW-saved");
        return action;
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should refuse a save that is not a POST, and write nothing")
    void shouldRefuseWithoutSaving_forMethodOtherThanPost(String method) throws Exception {
        request.setMethod(method);

        assertThat(postedForm().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(billingmasterDao);
    }

    /** The second report would be the one that goes to billing. */
    @ParameterizedTest
    @ValueSource(strings = {"save", "saveAndClose", "saveandbill"})
    void shouldNeitherSaveNorBill_whenTheReportsBelongToAnInstalledForm(String button) throws Exception {
        request.setMethod("POST");
        request.setParameter(button, "FAKE");
        doThrow(new StaleFormRevisionException()).when(originals).requireWritable("wcb");

        assertThat(postedForm().execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.nativeForm.staleEditor");
        assertThat(request.getAttribute("WCBFormId")).isNull();
        assertThat(request.getAttribute("billingcodes")).isNull();
        verifyNoInteractions(billingmasterDao);
    }

    @Test
    void shouldNotHandOffToBilling_whenTheGuardCannotCheckTheSource() throws Exception {
        request.setMethod("POST");
        request.setParameter("saveandbill", "FAKE");
        doThrow(new IllegalStateException("Source not available")).when(originals).requireWritable("wcb");

        assertThat(postedForm().execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(request.getAttribute("billingcodes")).isNull();
        verifyNoInteractions(billingmasterDao);
    }

    @Test
    void shouldPropagateDeniedAccess_fromTheGuardedInsert() {
        request.setMethod("POST");
        doThrow(new SecurityException()).when(billingmasterDao).save(any(WCB.class), any(FormSubmissionGuard.Claim.class));
        assertThatThrownBy(postedForm()::execute).isInstanceOf(SecurityException.class);
        assertThat(request.getAttribute("WCBFormId")).isNull();
    }

    @Test
    void shouldPreserveExistingDates_throughTheGuardedInsert() throws Exception {
        request.setMethod("POST");
        var report = postedForm().getWCB();
        var created = new java.util.Date(1000);
        var edited = new java.util.Date(2000);
        report.setFormCreated(created);
        report.setFormEdited(edited);
        var action = new WCBAction22Action() {
            @Override
            public WCB getWCB() {
                return report;
            }
        };
        action.setDemographic_no("42");
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(billingmasterDao).save(eq(report), any(FormSubmissionGuard.Claim.class));
        assertThat(report.getFormCreated()).isEqualTo(created);
        assertThat(report.getFormEdited()).isEqualTo(edited);
    }

    @Test
    @DisplayName("should save the form's POST as a new wcb row")
    void shouldSaveTheForm_forPost() throws Exception {
        request.setMethod("POST");

        assertThat(postedForm().execute()).isEqualTo(ActionSupport.NONE);

        ArgumentCaptor<WCB> saved = ArgumentCaptor.forClass(WCB.class);
        verify(billingmasterDao).save(saved.capture(), any(FormSubmissionGuard.Claim.class));
        assertThat(saved.getValue().getDemographic_no()).isEqualTo(42);
        assertThat(saved.getValue().getW_lname()).isEqualTo("FAKE-PW-saved");
        assertThat(saved.getValue().getProvider_no()).isEqualTo("97001");
        assertThat(response.getStatus()).isNotEqualTo(405);
    }

    @Test
    @DisplayName("should store a report typed on several lines as the one line WorkSafeBC receives")
    void shouldStoreASpaceForEachLineBreak_inTheReportTexts() throws Exception {
        request.setMethod("POST");
        WCBAction22Action action = postedForm();
        action.setW_clinicinfo("FAKE fracture seen.\r\nNo numbness.");
        action.setW_problem("FAKE none.\r\nOld strain.");
        action.setW_capreason("No lifting.\r\nNo bending.");
        action.setW_diagnosis("FAKE sprain\r\nleft wrist");
        action.setW_ftreatment("FAKE\r\nclinic");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        ArgumentCaptor<WCB> saved = ArgumentCaptor.forClass(WCB.class);
        verify(billingmasterDao).save(saved.capture(), any(FormSubmissionGuard.Claim.class));
        assertThat(saved.getValue().getW_clinicinfo()).isEqualTo("FAKE fracture seen. No numbness.");
        assertThat(saved.getValue().getW_problem()).isEqualTo("FAKE none. Old strain.");
        assertThat(saved.getValue().getW_capreason()).isEqualTo("No lifting. No bending.");
        assertThat(saved.getValue().getW_diagnosis()).isEqualTo("FAKE sprain left wrist");
        assertThat(saved.getValue().getW_ftreatment()).isEqualTo("FAKE clinic");
    }

    /** Each text goes into one line of the claim, which sent "??" in the place of a line break. OSCAR 19 stores a blank as well. */
    @Test
    @DisplayName("should store one blank in the place of each line break")
    void shouldStoreOneBlank_forEachLineBreak() throws Exception {
        request.setMethod("POST");
        WCBAction22Action action = postedForm();
        action.setW_ftreatment("FAKE a\r\nb");
        action.setW_problem("FAKE first line\r\nsecond line");
        action.setW_diagnosis("FAKE c\nd");
        action.setW_clinicinfo("FAKE one\r\n\r\ntwo");
        action.setW_capreason("FAKE lifting\r\nbending");

        action.execute();

        ArgumentCaptor<WCB> saved = ArgumentCaptor.forClass(WCB.class);
        verify(billingmasterDao).save(saved.capture(), any(FormSubmissionGuard.Claim.class));
        assertThat(saved.getValue().getW_ftreatment()).isEqualTo("FAKE a b");
        assertThat(saved.getValue().getW_problem()).isEqualTo("FAKE first line second line");
        assertThat(saved.getValue().getW_diagnosis()).isEqualTo("FAKE c d");
        assertThat(saved.getValue().getW_clinicinfo()).isEqualTo("FAKE one  two");
        assertThat(saved.getValue().getW_capreason()).isEqualTo("FAKE lifting bending");
    }
}
