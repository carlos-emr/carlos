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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.BillingBean;
import io.github.carlos_emr.BillingDataBean;
import io.github.carlos_emr.BillingPatientDataBean;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BcCorrectionStaging.StagedCorrection;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/**
 * The correction of a BC bill: every window keeps its own correction and the state of the bill that it started from
 * (#7114), and each step asks for the patient of the stored bill.
 *
 * @since 2026-12-09
 */
@DisplayName("BC billing correction")
@Tag("unit")
@Tag("billing")
@Tag("security")
class BcCorrectionControllerUnitTest {

    private static final String OPEN = "/billing/CA/BC/ViewBillingCorrection";
    private static final String CHECK = "/billing/CA/BC/ViewBillingCorrectionValid";
    private static final String REVIEW = "/billing/CA/BC/ViewBillingCorrectionReview";
    private static final String SAVE = "/billing/CA/BC/BillingCorrectionSubmit";
    private static final String STATE = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final String UNKNOWN_KEY = "AAAAAAAAAAAAAAAAAAAAAA";
    private static final int PATIENT = 42;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BillingCorrectionSubmitService corrections = mock(BillingCorrectionSubmitService.class);
    private final BcCorrectionViewModelAssembler correctionViewModel = mock(BcCorrectionViewModelAssembler.class);
    private final BcCorrectionValidationService validationService = mock(BcCorrectionValidationService.class);
    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    private final PageServletFixture pages = PageServletFixture.with(rights, BcCorrectionController.class,
            () -> new BcCorrectionController(rights, corrections, correctionViewModel, validationService));
    private final MockHttpSession session = new MockHttpSession();
    private MockHttpServletRequest request;

    @BeforeEach
    void allow() {
        PageServletFixture.signIn(session);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), eq(String.valueOf(PATIENT)))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(true);
        for (int invoice : new int[] {101, 202, Integer.MAX_VALUE}) {
            when(corrections.invoicePatient(invoice)).thenReturn(PATIENT);
        }
        when(validationService.validate(any(), any(boolean.class), anyString())).thenAnswer(inv -> {
            BillingDataBean data = new BillingDataBean();
            data.setBilling_no("101");
            return new StagedCorrection(new BillingBean(), data, new BillingPatientDataBean(), inv.getArgument(2));
        });
    }

    @AfterEach
    void close() {
        pages.close();
        settings.close();
    }

    private MockHttpServletResponse send(String method, String address, Map<String, String> values) throws Exception {
        request = pages.request(method, address);
        request.setSession(session);
        values.forEach(request::setParameter);
        return pages.send(request);
    }

    private void lockPatient() {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(false);
    }

    private void assertPage(MockHttpServletResponse answer, String page) {
        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/" + page + ".jsp");
    }

    private Object shown(String name) {
        return request.getAttribute(name);
    }

    @Test
    void shouldRefuseEveryStep_whenTheRoleMayNotWriteBills() throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);
        String key = stage("101");

        assertThat(send("GET", OPEN, Map.of("billing_no", "101")).getStatus()).isEqualTo(403);
        assertThat(send("POST", CHECK, checked("101", STATE)).getStatus()).isEqualTo(403);
        assertThat(send("GET", REVIEW, Map.of("correctionKey", key)).getStatus()).isEqualTo(403);
        assertThat(send("POST", SAVE, reviewed(key, mark(key))).getStatus()).isEqualTo(403);
        verifyNoInteractions(corrections);
    }

    @ParameterizedTest
    @CsvSource({"GET," + CHECK, "HEAD," + CHECK, "GET," + SAVE, "HEAD," + SAVE})
    void shouldChangeNothing_whenAStepIsNotPosted(String method, String address) throws Exception {
        String key = stage("101");
        Map<String, String> values = address.equals(SAVE) ? reviewed(key, mark(key)) : checked("101", STATE);

        MockHttpServletResponse answer = send(method, address, values);

        assertThat(answer.getStatus()).isEqualTo(405);
        assertThat(answer.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(corrections);
    }

    // The bill

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldShowTheBillAndItsState_whenItsNumberIsEntered(String method) throws Exception {
        when(corrections.rowState(101)).thenReturn(STATE);

        assertPage(send(method, OPEN, Map.of("billing_no", "101")), "billingCorrection");

        assertThat(shown("correctionRowState")).isEqualTo(STATE);
        assertThat(shown("correctionInvoiceNumber")).isEqualTo(101);
    }

    @Test
    void shouldReadTheWholeNumber_whenItHasTenDigitsAndBlanksAround() throws Exception {
        when(corrections.rowState(Integer.MAX_VALUE)).thenReturn(STATE);

        assertPage(send("GET", OPEN, Map.of("billing_no", " 2147483647 ")), "billingCorrection");

        assertThat(shown("correctionRowState")).isEqualTo(STATE);
        // The page uses this number, not the text, which it could not read with the blanks.
        assertThat(shown("correctionInvoiceNumber")).isEqualTo(Integer.MAX_VALUE);
    }

    /** The page reads no number itself. When it did, most of these ended in an error, and "+7" opened bill 7. */
    @ParameterizedTest(name = "billing_no=[{0}]")
    @NullSource
    @ValueSource(strings = {"", " ", "abc", "12a", "-5", "1.5", "+7", "2147483648"})
    void shouldOnlyAskForANumber_whenNoneWasEntered(String entered) throws Exception {
        assertPage(send("GET", OPEN, entered == null ? Map.of() : Map.of("billing_no", entered)), "billingCorrection");

        assertThat(shown("correctionInvoiceNumber")).isNull();
        assertThat(shown("correctionRowState")).isNull();
        verify(corrections, never()).rowState(anyInt());
    }

    @Test
    void shouldKeepTheNumberInTheField_whenNoBillHasIt() throws Exception {
        when(corrections.invoicePatient(4711)).thenReturn(null);

        assertPage(send("POST", OPEN, Map.of("billing_no", "4711")), "billingCorrection");

        assertThat(shown("correctionInvoiceNumber")).isEqualTo(4711);
        assertThat(shown("correctionRowState")).isNull();
    }

    @Test
    void shouldNotShowTheBill_whenItsPatientIsLocked() throws Exception {
        when(corrections.rowState(101)).thenReturn(STATE);
        lockPatient();

        assertThat(send("GET", OPEN, Map.of("billing_no", "101")).getStatus()).isEqualTo(403);
        assertThat(shown("correctionInvoiceNumber")).isNull();
        assertThat(shown("correctionRowState")).isNull();
    }

    @Test
    void shouldNotShowTheBill_whenItNamesNoPatient() throws Exception {
        when(corrections.rowState(4711)).thenReturn(STATE);
        when(corrections.invoicePatient(4711)).thenReturn(null);

        assertThat(send("GET", OPEN, Map.of("billing_no", "4711")).getStatus()).isEqualTo(403);
        assertThat(shown("correctionRowState")).isNull();
    }

    // The check of what was entered

    private static Map<String, String> checked(String billNo, String state) {
        return Map.of("xml_billing_no", billNo, "correctionRowState", state);
    }

    @Test
    void shouldKeepTheStateThatThePageShowed_whenTheEntriesAreChecked() throws Exception {
        MockHttpServletResponse answer = send("POST", CHECK, checked("101", STATE));

        assertThat(answer.getStatus()).isEqualTo(302);
        String location = answer.getRedirectedUrl();
        assertThat(location).contains("/billing/CA/BC/ViewBillingCorrectionReview?correctionKey=");
        String key = location.substring(location.indexOf("correctionKey=") + "correctionKey=".length());
        assertThat(waiting(key)).isNotNull();
        assertThat(waiting(key).rowState()).isEqualTo(STATE);
        verify(validationService).validate(any(), eq(false), eq(STATE));
        verify(corrections, never()).rowState(anyInt());
    }

    @ParameterizedTest
    @CsvSource({"101,''", "101,<not a state>", "FAKE-NUMBER," + STATE, "''," + STATE})
    void shouldRefuseTheCheck_whenNumberOrStateIsNone(String billNo, String state) throws Exception {
        assertThat(send("POST", CHECK, checked(billNo, state)).getStatus()).isEqualTo(400);
        verifyNoInteractions(corrections);
    }

    @ParameterizedTest
    @ValueSource(strings = {"xml_billing_no", "correctionRowState"})
    void shouldRefuseTheCheck_whenAFieldIsMissing(String only) throws Exception {
        assertThat(send("POST", CHECK, Map.of(only, only.startsWith("xml") ? "101" : STATE)).getStatus()).isEqualTo(400);
        verifyNoInteractions(corrections);
    }

    @Test
    void shouldRefuseTheCheck_whenThereIsNoSuchBill() throws Exception {
        when(corrections.invoicePatient(4711)).thenReturn(null);

        assertThat(send("POST", CHECK, checked("4711", STATE)).getStatus()).isEqualTo(403);
    }

    @Test
    void shouldRefuseTheCheck_whenThePatientIsLocked() throws Exception {
        lockPatient();

        assertThat(send("POST", CHECK, checked("101", STATE)).getStatus()).isEqualTo(403);
    }

    // The review

    @Test
    void shouldShowTheWaitingCorrection_whenTheReviewNamesItsKey() throws Exception {
        BillingDataBean data = new BillingDataBean();
        data.setBilling_no("101");
        BillingBean lines = new BillingBean();
        BillingPatientDataBean patient = new BillingPatientDataBean();
        String key = stage(new StagedCorrection(lines, data, patient, STATE));

        assertPage(send("GET", REVIEW, Map.of("correctionKey", key)), "billingCorrectionReview");

        assertThat(shown("billingDataBean")).isSameAs(data);
        assertThat(shown("billing")).isSameAs(lines);
        assertThat(shown("billingPatientDataBean")).isSameAs(patient);
        assertThat(shown("correctionKey")).isEqualTo(key);
        assertThat(session.getAttribute("billingDataBean")).isNull();
        // The mark of the page counts for exactly this correction.
        assertThat(FormSubmissionGuard.attempt(session, (String) shown("formSubmissionToken"),
                FormSubmissionGuard.Scope.BILLING_BC_CORRECTION, key, 0).verdict())
                .isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
    }

    @Test
    void shouldSayThatTheCorrectionIsGone_whenTheReviewNamesNone() throws Exception {
        assertPage(send("GET", REVIEW, Map.of("correctionKey", UNKNOWN_KEY)), "billingCorrectionSubmit");

        assertThat(shown("correctionExpired")).isEqualTo(true);
        assertThat(shown("correctionError")).isEqualTo(true);
        assertThat(shown("billingDataBean")).isNull();
    }

    @Test
    void shouldNotShowTheReview_whenThePatientWasLockedMeanwhile() throws Exception {
        String key = stage("101");
        lockPatient();

        assertThat(send("GET", REVIEW, Map.of("correctionKey", key)).getStatus()).isEqualTo(403);
        assertThat(shown("billingDataBean")).isNull();
    }

    // The save

    @Test
    void shouldSaveTheCorrectionThatItsReviewShowed_whenAnotherWindowStartedOneSince() throws Exception {
        String first = stage("101");
        String firstMark = mark(first);
        String second = stage("202");
        mark(second);

        assertPage(send("POST", SAVE, reviewed(first, firstMark)), "billingCorrectionSubmit");

        assertThat(shown("correctionError")).isNull();
        ArgumentCaptor<BillingDataBean> saved = ArgumentCaptor.forClass(BillingDataBean.class);
        verify(corrections).submit(eq("999998"), saved.capture(), any(BillingBean.class), eq("state-101"),
                any(FormSubmissionGuard.Claim.class));
        assertThat(saved.getValue().getBilling_no()).isEqualTo("101");
        // It is gone; the one of the other window still waits.
        assertThat(waiting(first)).isNull();
        assertThat(waiting(second).data().getBilling_no()).isEqualTo("202");
    }

    @Test
    void shouldSaveOnceAndShowTheSameResult_whenAReviewIsSentTwice() throws Exception {
        String key = stage("101");
        String mark = mark(key);

        for (int click = 0; click < 2; click++) {
            assertPage(send("POST", SAVE, reviewed(key, mark)), "billingCorrectionSubmit");
            assertThat(shown("correctionError")).isNull();
        }

        verify(corrections, times(1)).submit(anyString(), any(), any(), any(), any());
    }

    @Test
    void shouldRefuseTheSave_whenItComesFromNoReview() throws Exception {
        MockHttpServletResponse answer = send("POST", SAVE, Map.of("correctionKey", stage("101")));

        assertThat(answer.getStatus()).isEqualTo(409);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        verifyNoInteractions(corrections);
    }

    @Test
    void shouldRefuseTheSave_whenItsMarkBelongsToAnotherCorrection() throws Exception {
        String first = stage("101");
        String second = stage("202");

        assertThat(send("POST", SAVE, reviewed(first, mark(second))).getStatus()).isEqualTo(409);
        verifyNoInteractions(corrections);
    }

    @Test
    void shouldSayThatTheCorrectionIsGone_whenTheSaveNamesNone() throws Exception {
        assertPage(send("POST", SAVE, reviewed(UNKNOWN_KEY, mark(UNKNOWN_KEY))), "billingCorrectionSubmit");

        assertThat(shown("correctionExpired")).isEqualTo(true);
        assertThat(shown("correctionError")).isEqualTo(true);
        verifyNoInteractions(corrections);
    }

    @Test
    void shouldSaveNothing_whenThePatientWasLockedMeanwhile() throws Exception {
        String key = stage("101");
        lockPatient();

        assertThat(send("POST", SAVE, reviewed(key, mark(key))).getStatus()).isEqualTo(403);
        verify(corrections, never()).submit(any(), any(), any(), any(), any());
    }

    @Test
    void shouldDropTheCorrection_whenTheBillChangedSinceItStarted() throws Exception {
        String key = stage("101");
        doThrow(new BillingCorrectionSubmitService.StaleCorrectionException())
                .when(corrections).submit(any(), any(), any(), any(), any());

        assertPage(send("POST", SAVE, reviewed(key, mark(key))), "billingCorrectionSubmit");

        assertThat(shown("correctionStale")).isEqualTo(true);
        assertThat(shown("correctionError")).isEqualTo(true);
        assertThat(waiting(key)).isNull();
    }

    static Stream<RuntimeException> unreadable() {
        return Stream.of(new NumberFormatException("FAKE billing number"),
                new ArrayIndexOutOfBoundsException("FAKE service line"));
    }

    @ParameterizedTest
    @MethodSource("unreadable")
    void shouldSayThatNothingWasSaved_whenTheCorrectionCannotBeRead(RuntimeException unreadable) throws Exception {
        String key = stage("101");
        doThrow(unreadable).when(corrections).submit(any(), any(), any(), any(), any());

        assertPage(send("POST", SAVE, reviewed(key, mark(key))), "billingCorrectionSubmit");

        assertThat(shown("correctionError")).isEqualTo(true);
        assertThat(shown("correctionStale")).isNull();
        assertThat(shown("correctionExpired")).isNull();
        assertThat(waiting(key)).as("it can be sent again").isNotNull();
    }

    @Test
    void shouldCarryKeyMarkAndState_throughThePages() throws IOException {
        Path folder = Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/BC");
        Path controller = Path.of("src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BcCorrectionController.java");
        assertThat(Files.readString(folder.resolve("billingCorrection.jsp"))).contains("name=\"correctionRowState\"");
        assertThat(Files.readString(folder.resolve("billingCorrectionValid.jsp")))
                .doesNotContain("session.setAttribute(");
        assertThat(Files.readString(controller)).contains("BcCorrectionStaging.stage(");
        assertThat(Files.readString(folder.resolve("billingCorrectionReview.jsp"))).doesNotContain("scope=\"session\"")
                .contains("name=\"correctionKey\"", "name=\"carlosFormSubmission\"");
    }

    /** Keeps a checked correction of a bill in the session, as the page of the check does. */
    private String stage(String billNo) {
        BillingDataBean data = new BillingDataBean();
        data.setBilling_no(billNo);
        return stage(new StagedCorrection(new BillingBean(), data, new BillingPatientDataBean(), "state-" + billNo));
    }

    private String stage(StagedCorrection correction) {
        MockHttpServletRequest check = new MockHttpServletRequest();
        check.setSession(session);
        return BcCorrectionStaging.stage(check, correction);
    }

    private StagedCorrection waiting(String key) {
        MockHttpServletRequest look = new MockHttpServletRequest();
        look.setSession(session);
        look.setParameter("correctionKey", key);
        return BcCorrectionStaging.find(look);
    }

    /** The mark that the review of this correction carries. */
    private String mark(String key) {
        return FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.BILLING_BC_CORRECTION, key);
    }

    private static Map<String, String> reviewed(String key, String mark) {
        return Map.of("correctionKey", key, "carlosFormSubmission", mark);
    }
}
