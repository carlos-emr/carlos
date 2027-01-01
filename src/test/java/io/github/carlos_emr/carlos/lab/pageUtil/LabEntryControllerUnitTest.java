/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 * <p>
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.net.URI;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Lab;
import io.github.carlos_emr.carlos.commn.model.LabTest;
import io.github.carlos_emr.carlos.lab.ca.all.web.ManualLabSubmissionReceipt;
import io.github.carlos_emr.carlos.lab.service.ManualLabEntryService;
import io.github.carlos_emr.carlos.lab.service.ManualLabEntryService.Outcome;
import io.github.carlos_emr.carlos.lab.service.ManualLabEntryService.Result;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The form shows what became of a report, and keeps everything typed when the report was refused. */
@Tag("unit")
@Tag("lab")
@DisplayName("The window for typing in a laboratory report")
class LabEntryControllerUnitTest extends CarlosUnitTestBase {

    private static final String VIEW = "/oscarMDS/ViewCreateLab";
    private static final String SAVE = "/oscarMDS/SaveManualLab";
    private static final String PAGE = "/WEB-INF/jsp/oscarMDS/CreateLab.jsp";
    private static final String NOTES = "actionMessages";
    private static final String ERRORS = "actionErrors";

    private SecurityInfoManager rights;
    private ManualLabEntryService labs;
    private PageServletFixture pages;

    @BeforeEach
    void open() {
        rights = authorizeEndpoint("w", "_lab");
        labs = createAndRegisterMock(ManualLabEntryService.class);
        pages = PageServletFixture.withRegisteredMocks(LabEntryController.class);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    /** The form with one complete test, as the page sends it. */
    private MockHttpServletRequest typedReport() {
        MockHttpServletRequest request = pages.signedIn("POST", SAVE);
        request.setParameter("labname", "CML");
        request.setParameter("accession", "ACC001");
        request.setParameter("lab_req_date", "2026-04-03 10:00");
        request.setParameter("billingNo", "B001");
        request.setParameter("pLastname", "Doc");
        request.setParameter("pFirstname", "Test");
        request.setParameter("cc", "FAKE copy");
        request.setParameter("lastname", "FAKE-Test");
        request.setParameter("firstname", "Patient");
        request.setParameter("sex", "M");
        request.setParameter("dob", "1990-01-01");
        request.setParameter("hin", "1234567890");
        request.setParameter("phone", "555-0100");
        request.setParameter("test_num", "1");
        addTest(request, 1);
        return request;
    }

    private static void addTest(MockHttpServletRequest request, int row) {
        String prefix = "test_" + row + ".";
        request.setParameter(prefix + "id", Integer.toString(row));
        request.setParameter(prefix + "valDate", "2026-04-03 10:00");
        request.setParameter(prefix + "lab_test_name", "Test " + row);
        request.setParameter(prefix + "codeVal", "value " + row);
        request.setParameter(prefix + "codeUnit", "unit " + row);
        request.setParameter(prefix + "flag", row % 2 == 0 ? "A" : "N");
    }

    private Lab submitted() {
        ArgumentCaptor<Lab> lab = ArgumentCaptor.forClass(Lab.class);
        verify(labs).submit(lab.capture(), any(), any());
        return lab.getValue();
    }

    private void assertShownAgain(MockHttpServletRequest request, String message, Integer... rows) throws Exception {
        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute(ERRORS)).isEqualTo(List.of(message));
        assertThat(request.getAttribute("submittedLabRows")).isEqualTo(List.of(rows));
        assertThat(request.getAttribute("lastSubmittedLabRow")).isEqualTo(rows.length == 0 ? 0 : rows[rows.length - 1]);
    }

    @Test
    void shouldHandOverEverythingTyped_inOneReport() throws Exception {
        when(labs.submit(any(), any(), any())).thenReturn(new Result(Outcome.STORED, null));

        pages.send(typedReport());

        Lab lab = submitted();
        assertThat(lab).extracting(Lab::getLabName, Lab::getAccession, Lab::getBillingNo, Lab::getProviderLastName,
                Lab::getProviderFirstName, Lab::getCc, Lab::getLastName, Lab::getFirstName, Lab::getSex, Lab::getHin,
                Lab::getPhone).containsExactly("CML", "ACC001", "B001", "Doc", "Test", "FAKE copy", "FAKE-Test",
                "Patient", "M", "1234567890", "555-0100");
        assertThat(lab.getLabReqDate()).isEqualTo("2026-04-03T10:00:00");
        assertThat(lab.getDob()).isEqualTo("1990-01-01");
        assertThat(lab.getTests()).extracting(LabTest::getDate).satisfiesExactly(
                date -> assertThat(date).isEqualTo("2026-04-03T10:00:00"));
    }

    @ParameterizedTest
    @CsvSource({"2,3", "1,3", "3,4"})
    void shouldFileTheTestsThatAreLeft_inTheirOrder(int first, int second) throws Exception {
        when(labs.submit(any(), any(), any())).thenReturn(new Result(Outcome.STORED, null));
        MockHttpServletRequest request = typedReport();
        request.removeParameter("test_1.id");
        // The boxes of a later test can arrive first, because each test is loaded by itself.
        addTest(request, second);
        addTest(request, first);
        request.setParameter("test_num", "2");

        pages.send(request);

        assertThat(submitted().getTests())
                .extracting(LabTest::getName, LabTest::getCodeValue, LabTest::getCodeUnit, LabTest::getFlag)
                .containsExactly(tuple("Test " + first, "value " + first, "unit " + first, first % 2 == 0 ? "A" : "N"),
                        tuple("Test " + second, "value " + second, "unit " + second, second % 2 == 0 ? "A" : "N"));
    }

    @Test
    void shouldRefuseTheReport_withoutATest() throws Exception {
        MockHttpServletRequest request = typedReport();
        request.removeParameter("test_1.id");
        request.setParameter("test_num", "0");

        assertShownAgain(request, "Add at least one test before submitting the lab.");

        verifyNoInteractions(labs);
    }

    @ParameterizedTest
    @CsvSource({"test_1.lab_test_name,", "test_1.valDate,", "test_1.valDate, ' '", "test_1.id, 2", "test_num, 2"})
    void shouldRefuseTheReport_withAnIncompleteTest(String field, String value) throws Exception {
        MockHttpServletRequest request = typedReport();
        request.removeParameter(field);
        if (value != null) {
            request.setParameter(field, value);
        }

        assertShownAgain(request, "A test row is invalid. Review the tests and try again.", 1);

        verifyNoInteractions(labs);
    }

    @ParameterizedTest
    @ValueSource(strings = {"   ", "\t", "\u00a0", "\ufeff"})
    void shouldKeepAllTests_whenOneNameIsBlank(String blank) throws Exception {
        MockHttpServletRequest request = typedReport();
        addTest(request, 4);
        request.setParameter("test_4.lab_test_name", blank);
        request.setParameter("test_num", "2");

        assertShownAgain(request, "A test row is invalid. Review the tests and try again.", 1, 4);

        verifyNoInteractions(labs);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"3 April 2026", "2026-02-30 10:00"})
    void shouldKeepEverythingTyped_whenTheDateOfTheRequestIsUnreadable(String date) throws Exception {
        MockHttpServletRequest request = typedReport();
        request.removeParameter("lab_req_date");
        if (date != null) {
            request.setParameter("lab_req_date", date);
        }

        assertShownAgain(request, "Please enter a lab request date.", 1);

        verifyNoInteractions(labs);
    }

    @ParameterizedTest
    @CsvSource({"dob, 1 January 1990, Please enter a date of birth.",
            "dob, 1990-13-01, Please enter a date of birth.",
            "test_1.valDate, 2026-04-03, Please enter a test date."})
    void shouldKeepEverythingTyped_whenAnotherDateIsUnreadable(String field, String date, String message)
            throws Exception {
        MockHttpServletRequest request = typedReport();
        request.setParameter(field, date);

        assertShownAgain(request, message, 1);

        verifyNoInteractions(labs);
    }

    @Test
    void shouldReportAllDateAndTestErrorsInOrder_whenMultipleChecksFail() throws Exception {
        MockHttpServletRequest request = typedReport();
        request.setParameter("lab_req_date", "bad-date");
        request.setParameter("dob", "1990-02-30");
        request.removeParameter("test_1.id");
        request.setParameter("test_num", "0");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute(ERRORS)).isEqualTo(List.of(
                "Please enter a lab request date.",
                "Please enter a date of birth.",
                "Add at least one test before submitting the lab."));
        assertThat(request.getAttribute("submittedLabRows")).isEqualTo(List.of());
        assertThat(request.getAttribute("lastSubmittedLabRow")).isEqualTo(0);
        verifyNoInteractions(labs);
    }

    @Test
    void shouldAllowSubmission_whenTestCountIsOmitted() throws Exception {
        when(labs.submit(any(), any(), any())).thenReturn(new Result(Outcome.STORED, null));
        MockHttpServletRequest request = typedReport();
        request.removeParameter("test_num");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(submitted().getTests()).hasSize(1);
    }

    @Test
    void shouldKeepEverythingTyped_whenTheReportIsNotStored() throws Exception {
        when(labs.submit(any(), any(), any())).thenReturn(new Result(null, "oscarMDS.createLab.submitError"));

        assertShownAgain(typedReport(), "Lab submission failed. Please check the server log for details.", 1);
    }

    @ParameterizedTest
    @EnumSource(Outcome.class)
    void shouldShowWhatBecameOfTheReportOnce_afterItWasSent(Outcome outcome) throws Exception {
        when(labs.submit(any(), any(), any())).thenReturn(new Result(outcome, null));
        MockHttpServletRequest sent = typedReport();

        MockHttpServletResponse answer = pages.send(sent);

        // 303 makes the browser ask with GET, so that a reload does not send the report again.
        assertThat(answer.getStatus()).isEqualTo(303);
        String address = answer.getHeader("Location");
        assertThat(address).startsWith("/carlos" + VIEW + "?submission=").doesNotContain("jsessionid");
        MockHttpServletRequest next = pages.signedIn("GET", VIEW);
        next.setSession(sent.getSession());
        next.setParameter("submission", URI.create(address).getQuery().substring("submission=".length()));
        assertThat(pages.send(next).getForwardedUrl()).isEqualTo(PAGE);
        String note = "Lab submitted successfully. It will appear in your inbox shortly.";
        String duplicate = "This lab file has already been submitted (duplicate detected).";
        String unknown = "The lab submission could not be confirmed. Check your inbox before trying again.";
        switch (outcome) {
            case STORED -> assertThat(next.getAttribute(NOTES)).isEqualTo(List.of(note));
            case ALREADY_RECORDED -> assertThat(next.getAttribute(ERRORS)).isEqualTo(List.of(duplicate));
            case UNKNOWN -> assertThat(next.getAttribute(ERRORS)).isEqualTo(List.of(unknown));
        }

        MockHttpServletRequest reloaded = pages.signedIn("GET", VIEW);
        reloaded.setSession(sent.getSession());
        reloaded.setParameter("submission", next.getParameter("submission"));
        pages.send(reloaded);
        assertNoMessage(reloaded);
    }

    private static void assertNoMessage(MockHttpServletRequest request) {
        assertThat(List.of(NOTES, ERRORS)).allSatisfy(name ->
                assertThat(request.getAttribute(name)).satisfiesAnyOf(
                        none -> assertThat(none).isNull(), none -> assertThat(none).isEqualTo(List.of())));
    }

    @Test
    void shouldClaimNoSuccess_withAnUnknownReceipt() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", VIEW);
        request.setParameter("submission", "STORED");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        assertNoMessage(request);
    }

    @ParameterizedTest
    @CsvSource({"HEAD, 200", "POST, 405"})
    void shouldKeepTheMessageForTheUser_whenAnotherMethodComesFirst(String method, int status) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, VIEW);
        String receipt = ManualLabSubmissionReceipt.save(request.getSession(), Outcome.STORED);
        request.setParameter("submission", receipt);

        assertThat(pages.send(request).getStatus()).isEqualTo(status);

        assertThat(ManualLabSubmissionReceipt.consume(request.getSession(), receipt)).isEqualTo(Outcome.STORED);
    }

    @Test
    void shouldStoreAndTellNothing_withoutTheRight() throws Exception {
        when(rights.hasPrivilege(any(), eq("_lab"), eq("w"), isNull())).thenReturn(false);
        MockHttpServletRequest view = pages.signedIn("GET", VIEW);
        String receipt = ManualLabSubmissionReceipt.save(view.getSession(), Outcome.STORED);
        view.setParameter("submission", receipt);

        assertThat(pages.send(typedReport()).getStatus()).isEqualTo(403);
        assertThat(pages.send(view).getStatus()).isEqualTo(403);

        verifyNoInteractions(labs);
        assertThat(ManualLabSubmissionReceipt.consume(view.getSession(), receipt)).isEqualTo(Outcome.STORED);
    }

    @Test
    void shouldStoreNothing_forAGetRequest() throws Exception {
        MockHttpServletRequest request = typedReport();
        request.setMethod("GET");

        assertThat(pages.send(request).getStatus()).isEqualTo(405);

        verifyNoInteractions(labs);
    }
}
