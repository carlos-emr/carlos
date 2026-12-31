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
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BatchBillingViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BatchBillingRow;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingEntryPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingRemovalService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingRemovalService.RemovalRowMissingException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingSubmissionService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingSubmissionService.BatchRefusedException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingSubmissionService.Reason;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BatchBillingViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The batch billing page: what a refused batch says, that nothing the user chose is lost, and that nothing about a
 * patient gets into a message or the log.
 *
 * @since 2026-04-27
 */
@DisplayName("BatchBillingController")
@Tag("unit")
@Tag("billing")
class BatchBillingControllerUnitTest {

    private static final String PAGE = "/billing/CA/ON/BatchBill";
    private static final String LIST_JSP = "/WEB-INF/jsp/billing/CA/ON/batchBilling.jsp";
    private static final String MESSAGE_JSP = "/WEB-INF/jsp/billing/CA/ON/batcherror.jsp";
    private static final String FIRST = "A007A;250;41;999998";
    private static final String SECOND = "A007A;250;42;999998";
    private static final String THIRD = "A007A;250;43;999998";
    private static final Date SERVICE_DATE =
            Date.from(LocalDate.of(2026, 4, 27).atStartOfDay(ZoneId.systemDefault()).toInstant());

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BatchBillingViewModelAssembler batchPage = mock(BatchBillingViewModelAssembler.class);
    private final BatchBillingSubmissionService submission = mock(BatchBillingSubmissionService.class);
    private final BatchBillingRemovalService removal = mock(BatchBillingRemovalService.class);
    private final BatchBillingEntryPersister entries = mock(BatchBillingEntryPersister.class);
    private final BatchBillingController controller =
            new BatchBillingController(batchPage, submission, removal, entries);
    private final PageServletFixture pages =
            PageServletFixture.with(rights, BatchBillingController.class, () -> controller, OntarioBillingFailures.class);
    private final BatchBillingViewModel shown = BatchBillingViewModel.builder().build();

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), any())).thenReturn(true);
        when(batchPage.afterRefusal(any(), any(), any())).thenReturn(shown);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"list", "generate", "remove", "add"})
    void shouldNeedTheRightToWriteBills_forEveryOperation(String handler) {
        DeclaredRights.assertNeeds(controller, handler, SecurityInfoManager.WRITE, "_billing");
    }

    @Test
    void shouldListTheEntries_ofTheChosenProviderAndCode() throws Exception {
        when(batchPage.list("999998", "all")).thenReturn(shown);
        MockHttpServletRequest request = pages.signedIn("GET", PAGE);
        request.setParameter("provider_no", "999998");
        request.setParameter("service_code", "all");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(LIST_JSP);
        assertThat(request.getAttribute("batchModel")).isSameAs(shown);
    }

    @Test
    void shouldBillTheTickedRows_forTheServiceDateOfTheForm() throws Exception {
        MockHttpServletResponse response = pages.send(form("Generate", FIRST, SECOND));

        assertThat(response.getRedirectedUrl())
                .isEqualTo("/carlos/billing/CA/ON/BatchBill?provider_no=999998&service_code=A007A");
        verify(submission).submitAll(List.of(new BatchBillingRow("A007A", "250", 41, "999998"),
                new BatchBillingRow("A007A", "250", 42, "999998")), "clinic-a", SERVICE_DATE, "999998");
    }

    /** One ticked box is one text of the form, and a text with a comma stays one row. */
    @Test
    void shouldReadOneRow_whenItsDiagnosisHasAComma() throws Exception {
        pages.send(form("Generate", "A007A;250,401;41;999998"));

        verify(submission).submitAll(List.of(new BatchBillingRow("A007A", "250,401", 41, "999998")), "clinic-a",
                SERVICE_DATE, "999998");
    }

    /** The calendar writes 2026-04-27; a date typed by hand may leave the zeros out. */
    @Test
    void shouldReadTheServiceDate_whenItsMonthHasOneDigit() throws Exception {
        MockHttpServletRequest request = form("Generate", FIRST);
        request.setParameter("BillDate", "2026-4-27");

        pages.send(request);

        verify(submission).submitAll(any(), any(), eq(SERVICE_DATE), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "27/04/2026", "2026-02-30"})
    void shouldKeepTheTicks_whenTheServiceDateCannotBeRead(String serviceDate) throws Exception {
        MockHttpServletRequest request = form("Generate", FIRST, SECOND);
        request.setParameter("BillDate", serviceDate);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(LIST_JSP);

        assertMessages(request, "The billing date is in the wrong format");
        verify(batchPage).afterRefusal(new BatchBillingForm("999998", "A007A", "clinic-a", serviceDate,
                List.of(FIRST, SECOND)), List.of(), "");
        verifyNoInteractions(submission);
    }

    /** Whatever is wrong with one row, the rows before it are not billed and not removed. */
    @ParameterizedTest
    @CsvSource({"Generate, A007A;42;999998", "Generate, A008A;251;NOT_NUMERIC;999998", "Remove, A008A;251;-1;999998"})
    void shouldTouchNoRow_whenOneCannotBeRead(String operation, String unreadable) throws Exception {
        MockHttpServletRequest request = form(operation, FIRST, unreadable);

        assertThat(pages.send(request).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/billing/CA/ON/billingValidationError.jsp");

        verifyNoInteractions(submission, removal);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            PATIENT_NOT_FOUND | billing.batchbilling.rowNotFound | 2 of the 3 selected rows name a patient record that \
            could not be found. They are marked below and have been unticked. Nothing in this batch was billed.
            REMOVED | billing.batchbilling.rowRemoved | 2 of the 3 selected rows are no longer in the batch (removed, \
            perhaps in another window). They are marked below and have been unticked. Nothing in this batch was billed.
            NOT_BILLED | billing.batchbilling.rowNotBilled | Row 2 of the 3 selected rows could not be billed. It is \
            marked below and has been unticked. Nothing in this batch was billed: generate the batch again to bill the \
            other selected rows.""")
    void shouldSayWhy_whenTheBatchIsRefused(Reason reason, String label, String message) throws Exception {
        refuse(new BatchRefusedException(reason, List.of(2, 3), 3, null));
        MockHttpServletRequest request = form("Generate", FIRST, SECOND, THIRD);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(LIST_JSP);

        assertThat(request.getAttribute("batchModel")).isSameAs(shown);
        assertMessages(request, message);
        verify(batchPage).afterRefusal(new BatchBillingForm("999998", "A007A", "clinic-a", "2026-04-27",
                List.of(FIRST, SECOND, THIRD)), List.of(2, 3), label);
    }

    @Test
    void shouldSayThatNothingWasBilled_whenSomeRowsWereBilledBefore() throws Exception {
        refuse(new BatchRefusedException(Reason.ALREADY_BILLED, List.of(1), 2, null));
        MockHttpServletRequest request = form("Generate", FIRST, SECOND);

        pages.send(request);

        assertMessages(request, "One or more selected patients were already billed for this service code on this service"
                + " date. Nothing in this batch was billed.", "1 of the 2 selected rows already have a bill on this service"
                + " date. They are marked below and have been unticked. Generate the batch again to bill the other"
                + " selected rows.");
        verify(batchPage).afterRefusal(any(), eq(List.of(1)), eq("billing.batchbilling.rowAlreadyBilled"));
    }

    @Test
    void shouldNameTheRowByItsPlace_inTheLog() throws Exception {
        refuse(new BatchRefusedException(Reason.NOT_BILLED, List.of(2), 3, new IllegalStateException("FAKE")));

        try (LogCapture logs = LogCapture.forLogger(BatchBillingController.class)) {
            pages.send(form("Generate", FIRST, SECOND, THIRD));

            assertThat(logs.messages()).singleElement().asString().contains("NOT_BILLED: rows [2] of 3")
                    .contains("IllegalStateException").doesNotContain("A007A").doesNotContain("999998");
        }
    }

    /** The answer to a commit can be lost, so the page says "not confirmed" and no more. */
    @Test
    void shouldKeepEveryTick_whenBillingFailsAsAWhole() throws Exception {
        refuse(new IllegalStateException("FAKE outage"));
        MockHttpServletRequest request = form("Generate", FIRST, SECOND);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(LIST_JSP);

        assertThat(errors(request)).singleElement().asString().startsWith("The batch was not confirmed as billed.");
        verify(batchPage).afterRefusal(any(), eq(List.of()), eq(""));
    }

    @ParameterizedTest
    @CsvSource({"Generate, The batch was not confirmed as billed.",
            "Remove, 'A selected row is no longer in the batch list, so nothing was removed.'"})
    void shouldStillSayWhatHappened_whenTheListCannotBeShownAgain(String operation, String message) throws Exception {
        refuse(new IllegalStateException("FAKE outage"));
        doThrow(new RemovalRowMissingException(1, 1)).when(removal).removeAll(any());
        when(batchPage.afterRefusal(any(), any(), any())).thenThrow(new IllegalStateException("FAKE outage"));
        MockHttpServletRequest request = form(operation, FIRST);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(MESSAGE_JSP);

        assertThat(errors(request)).singleElement().asString().startsWith(message);
        assertThat(request.getAttribute("batchModel")).isNull();
    }

    @Test
    void shouldRemoveTheTickedRows_andShowTheListAgain() throws Exception {
        assertThat(pages.send(form("Remove", FIRST, SECOND)).getRedirectedUrl())
                .isEqualTo("/carlos/billing/CA/ON/BatchBill?provider_no=999998&service_code=A007A");

        verify(removal).removeAll(List.of(new BatchBillingRow("A007A", "250", 41, "999998"),
                new BatchBillingRow("A007A", "250", 42, "999998")));
        verifyNoInteractions(submission);
    }

    @Test
    void shouldKeepTheTicks_whenARowLeftTheListBeforeItsRemoval() throws Exception {
        doThrow(new RemovalRowMissingException(2, 2)).when(removal).removeAll(any());
        MockHttpServletRequest request = form("Remove", FIRST, SECOND);

        try (LogCapture logs = LogCapture.forLogger(BatchBillingController.class)) {
            assertThat(pages.send(request).getForwardedUrl()).isEqualTo(LIST_JSP);

            assertThat(logs.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.INFO);
                assertThat(event.getThrown()).isNull();
                assertThat(event.getMessage().getFormattedMessage())
                        .isEqualTo("Nothing removed: row 2 of 2 is no longer in the batch billing list");
            });
        }
        assertThat(errors(request)).singleElement().asString()
                .startsWith("A selected row is no longer in the batch list, so nothing was removed.");
        verify(batchPage).afterRefusal(any(), eq(List.of()), eq(""));
    }

    /** No sentence of the page fits, so the user gets the page with the number of the incident. */
    @Test
    void shouldAnswerWithAFailure_whenTheRemovalFailsForAnotherReason() throws Exception {
        doThrow(new IllegalStateException("FAKE outage")).when(removal).removeAll(any());

        assertThat(pages.send(form("Remove", FIRST)).getStatus()).isEqualTo(500);
    }

    /** The user of the session made the entry, whatever the request says (#7154). */
    @Test
    void shouldAddAnEntry_madeByTheSignedInUser() throws Exception {
        MockHttpServletRequest request = entry("2026/04/26 10:00:05");
        request.setParameter("creator", "spoofed");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/ON/batchsaved.jsp");

        verify(entries).save(41, "A007A", "250", "100001", LocalDateTime.of(2026, 4, 26, 10, 0, 5), "999998");
    }

    /** The page that made these requests left the zeros out. */
    @Test
    void shouldReadTheTimeOfTheEntry_withoutLeadingZeros() throws Exception {
        pages.send(entry("2026/4/6 9:5:7"));

        verify(entries).save(41, "A007A", "250", "100001", LocalDateTime.of(2026, 4, 6, 9, 5, 7), "999998");
    }

    @ParameterizedTest
    @CsvSource({"demographic_no, ''", "demographic_no, one", "createdate, ''", "createdate, 2026-04-26"})
    void shouldAddNothing_whenAValueCannotBeRead(String field, String value) throws Exception {
        MockHttpServletRequest request = entry("2026/04/26 10:00:00");
        request.setParameter(field, value);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(entries);
    }

    private void refuse(RuntimeException reason) {
        doThrow(reason).when(submission).submitAll(any(), any(), any(), any());
    }

    private MockHttpServletRequest form(String operation, String... ticked) {
        MockHttpServletRequest request = pages.signedIn("POST", PAGE + operation);
        request.setParameter("providers", "999998");
        request.setParameter("service_code", "A007A");
        request.setParameter("clinic_view", "clinic-a");
        request.setParameter("BillDate", "2026-04-27");
        request.setParameter("bill", ticked);
        return request;
    }

    private MockHttpServletRequest entry(String created) {
        MockHttpServletRequest request = pages.signedIn("POST", PAGE + "Add");
        request.setParameter("demographic_no", "41");
        request.setParameter("providers", " 100001 ");
        request.setParameter("xml_other1", " A007A");
        request.setParameter("xml_diagnostic_detail", "250|DIABETES");
        request.setParameter("createdate", created);
        return request;
    }

    @SuppressWarnings("unchecked")
    private static List<String> errors(MockHttpServletRequest request) {
        return (List<String>) request.getAttribute("actionErrors");
    }

    private static void assertMessages(MockHttpServletRequest request, String... messages) {
        assertThat(errors(request)).containsExactly(messages);
    }
}
