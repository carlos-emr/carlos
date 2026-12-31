/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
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
/**
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 *
 * AddTicklerController Struts2 Action Test Suite
 *
 * This test class provides comprehensive testing for the AddTicklerController
 * Struts2 action, including security, validation, and business logic.
 *
 * @author yingbull
 * @since 2025-09-15
 */
/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Modifications by CARLOS Contributors, 2026: rewritten from AddTickler2Action.java, DbTicklerAdd2ActionUnitTest.java, AddTickler2ActionTest.java and TicklerFormSaveIntegrationTest.java.
 */

package io.github.carlos_emr.carlos.tickler.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.logging.log4j.core.LogEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.tickler.service.TicklerCreationCommand;
import io.github.carlos_emr.carlos.tickler.service.TicklerCreationService;
import io.github.carlos_emr.carlos.tickler.service.TicklerNoteService;

/**
 * New ticklers. The provider 999997 is active, and the stored tickler gets the number 77.
 *
 * @since 2026-12-31
 */
@DisplayName("New ticklers")
@Tag("unit")
@Tag("tickler")
@Tag("create")
class AddTicklerControllerUnitTest {

    private static final String FORM = "/tickler/DbTicklerAdd";
    private static final String FOR_PATIENTS = "/tickler/AddTickler";
    private static final String USER = "999998";
    private static final String ANSWER = "/WEB-INF/jsp/tickler/dbTicklerAdd.jsp";
    private static final String TEXT = "FAKE call about results";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final TicklerCreationService ticklers = mock(TicklerCreationService.class);
    private final TicklerAttachmentService attachments = mock(TicklerAttachmentService.class);
    private final TicklerNoteService notes = mock(TicklerNoteService.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, AddTicklerController.class,
            () -> new AddTicklerController(providers, ticklers, attachments, notes));
    private final Provider recipient = new Provider();
    private final Tickler stored = new Tickler();
    private MockHttpServletRequest request;

    @BeforeEach
    void allow() {
        when(rights.hasPrivilege(any(), eq("_tickler"), eq("w"), isNull())).thenReturn(true);
        recipient.setStatus("1");
        when(providers.getProvider("999997")).thenReturn(recipient);
        stored.setId(77);
        when(ticklers.create(any(), any(), any())).thenReturn(List.of(stored));
        form();
    }

    @AfterEach
    void close() {
        pages.close();
    }

    /** The form for a new tickler as its page sends it. */
    private void form() {
        request = pages.signedIn("POST", FORM);
        request.setParameter("demographic_no", "1001");
        request.setParameter("user_no", "111111");
        request.setParameter("ticklerMessage", TEXT);
        request.setParameter("task_assigned_to", "999997");
        request.setParameter("priority", "Normal");
        request.setParameter("xml_appointment_date", "2026-09-27");
    }

    private void forPatients(String... patients) {
        request = pages.signedIn("POST", FOR_PATIENTS);
        if (patients.length > 0) request.setParameter("demo", patients);
        request.setParameter("message", TEXT);
    }

    private TicklerCreationCommand wanted(Integer... patients) {
        ArgumentCaptor<TicklerCreationCommand> wanted = ArgumentCaptor.captor();
        verify(ticklers).create(any(), eq(List.of(patients)), wanted.capture());
        return wanted.getValue();
    }

    private Map<DocumentType, ? extends Collection<String>> attached() {
        ArgumentCaptor<Map<DocumentType, ? extends Collection<String>>> attached = ArgumentCaptor.captor();
        verify(attachments).syncAttachments(any(), same(stored), attached.capture());
        return attached.getValue();
    }

    private static Date day(String day) {
        return Date.from(LocalDate.parse(day).atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private void assertAnswer(boolean attached, boolean noted) throws Exception {
        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(ANSWER);
        assertThat(request.getAttribute("rowsAffected")).isEqualTo(true);
        assertThat(request.getAttribute("ticklerLinkFailed")).isEqualTo(!attached);
        assertThat(request.getAttribute("writeToEncounterFailed")).isEqualTo(!noted);
    }

    private void assertNothingStored(int status) throws Exception {
        assertThat(pages.send(request).getStatus()).isEqualTo(status);
        assertThat(request.getAttribute("rowsAffected")).isNull();
        verifyNoInteractions(ticklers, attachments, notes);
    }

    // The form

    @Test
    void shouldStoreTheTickler_asItWasEntered() throws Exception {
        assertAnswer(true, true);

        assertThat(wanted(1001)).isEqualTo(new TicklerCreationCommand(TEXT, Tickler.STATUS.A, Tickler.PRIORITY.Normal,
                "999997", day("2026-09-27")));
        verifyNoInteractions(attachments, notes);
    }

    @Test
    void shouldStoreTheLeapDay_ofAYearThatHasOne() throws Exception {
        request.setParameter("xml_appointment_date", "2028-02-29");

        assertAnswer(true, true);

        assertThat(wanted(1001).serviceDate()).isEqualTo(day("2028-02-29"));
    }

    @ParameterizedTest
    @CsvSource(value = {"High, High", "HIGH, High", "low, Low", "Normal, Normal", "urgent, Normal", "NULL, Normal"},
            nullValues = "NULL")
    void shouldTakeThePriority_fromTheForm(String entered, Tickler.PRIORITY priority) throws Exception {
        request.removeParameter("priority");
        if (entered != null) request.setParameter("priority", entered);

        assertAnswer(true, true);

        assertThat(wanted(1001).priority()).isEqualTo(priority);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "2026-02-29", "2026-13-01", "2026-03-04junk", "2026-3-4", "0000-01-01"})
    void shouldStoreNothing_whenTheDayCannotBeRead(String day) throws Exception {
        request.removeParameter("xml_appointment_date");
        if (day != null) request.setParameter("xml_appointment_date", day);

        assertNothingStored(400);
    }

    @ParameterizedTest
    @CsvSource(value = {"demographic_no, NULL", "demographic_no, ''", "demographic_no, x1", "demographic_no, 0",
            "demographic_no, -1", "task_assigned_to, NULL", "task_assigned_to, ' '"}, nullValues = "NULL")
    void shouldStoreNothing_whenTheTicklerLacksSomething(String field, String value) throws Exception {
        request.removeParameter(field);
        if (value != null) request.setParameter(field, value);

        assertNothingStored(400);
    }

    @ParameterizedTest
    @CsvSource({"missing-provider, 1", "999997, 0"})
    void shouldSayThatTheRecipientIsRefused_whenItIsNoActiveProvider(String provider, String status) throws Exception {
        recipient.setStatus(status);
        request.setParameter("task_assigned_to", provider);

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/tickler/ticklerRecipientRefused.jsp");
        verifyNoInteractions(ticklers, attachments, notes);
    }

    @ParameterizedTest
    @ValueSource(strings = {FORM, FOR_PATIENTS})
    void shouldStoreNothing_whenTheUserMayNotWriteTicklers(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_tickler"), eq("w"), isNull())).thenReturn(false);
        request = pages.signedIn("POST", address);

        assertNothingStored(403);
    }

    @ParameterizedTest
    @CsvSource({"GET, " + FORM, "HEAD, " + FORM, "PUT, " + FORM, "GET, " + FOR_PATIENTS, "HEAD, " + FOR_PATIENTS})
    void shouldStoreNothing_whenItIsNotPosted(String method, String address) throws Exception {
        request = pages.signedIn(method, address);
        request.setParameter("demo", "1001");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(ticklers, attachments, notes);
    }

    @Test
    void shouldRefuse_whenTheUserMayNotWriteTicklersOfThePatient() throws Exception {
        when(ticklers.create(any(), any(), any())).thenThrow(new SecurityException("missing required sec object (_tickler)"));

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
        assertThat(request.getAttribute("rowsAffected")).isNull();
        verifyNoInteractions(attachments, notes);
    }

    @ParameterizedTest
    @CsvSource({"java.lang.IllegalArgumentException, 400", "java.lang.IllegalStateException, 500"})
    void shouldNotReportATickler_thatCouldNotBeStored(Class<? extends RuntimeException> failure, int status) throws Exception {
        when(ticklers.create(any(), any(), any())).thenThrow(failure);

        assertThat(pages.send(request).getStatus()).isEqualTo(status);

        assertThat(request.getAttribute("rowsAffected")).isNull();
        verifyNoInteractions(attachments, notes);
    }

    // Attachments

    private void pick(String field, String number) {
        request.setParameter("attachmentsSubmitted", "1");
        request.addParameter(field, number);
    }

    private void openedFor(String type, String number) {
        request.setParameter("docType", type);
        if (number != null) request.setParameter("docId", number);
    }

    @Test
    void shouldAttachWhatWasPicked_togetherWithTheDocumentOfTheForm() throws Exception {
        pick("docNo", "11");
        pick("labNo", "77");
        openedFor("DOC", "12");

        assertAnswer(true, true);

        assertThat(attached().get(DocumentType.DOC)).containsExactly("11", "12");
        assertThat(attached().get(DocumentType.LAB)).containsExactly("77");
    }

    @Test
    void shouldAttachALabResult_withItsSource() throws Exception {
        openedFor("mds", "5");

        assertAnswer(true, true);

        assertThat(attached()).containsOnlyKeys(DocumentType.LAB);
        assertThat(attached().get(DocumentType.LAB)).containsExactly("MDS:5");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "null", " NULL "})
    void shouldAttachNothing_whenTheFormWasOpenedForNoItem(String number) throws Exception {
        openedFor("DOC", number);

        assertAnswer(true, true);

        verifyNoInteractions(attachments);
    }

    @Test
    void shouldSayThatAnAttachmentIsMissing_whenItsKindIsUnknown() throws Exception {
        openedFor("XYZ", "5");

        try (LogCapture logs = LogCapture.forLogger(AddTicklerController.class)) {
            assertAnswer(false, true);
            assertThat(logs.messages()).singleElement().asString().contains("ticklerNo=77").doesNotContain("XYZ");
        }
        verifyNoInteractions(attachments);
    }

    @Test
    void shouldAttachWhatWasPicked_evenIfTheKindOfTheOtherItemIsUnknown() throws Exception {
        pick("docNo", "11");
        openedFor("XYZ", "5");

        assertAnswer(false, true);

        assertThat(attached().get(DocumentType.DOC)).containsExactly("11");
    }

    @ParameterizedTest
    @ValueSource(classes = {SecurityException.class, IllegalArgumentException.class, IllegalStateException.class})
    void shouldKeepTheTickler_whenAnAttachmentCannotBeStored(Class<? extends RuntimeException> failure) throws Exception {
        pick("docNo", "11");
        doThrow(failure.getConstructor(String.class).newInstance("FAKE detail")).when(attachments)
                .syncAttachments(any(), any(), any());

        try (LogCapture logs = LogCapture.forLogger(AddTicklerController.class)) {
            assertAnswer(false, true);
            assertThatOnlyTheTraceIsLogged(logs, failure);
        }
    }

    private static void assertThatOnlyTheTraceIsLogged(LogCapture logs, Class<? extends RuntimeException> failure) {
        assertThat(logs.events()).singleElement().satisfies(event -> {
            assertThat(event).extracting(LogEvent::getThrown).isNull();
            assertThat(event.getMessage().getFormattedMessage()).contains("ticklerNo=77", failure.getName())
                    .doesNotContain("FAKE detail");
        });
    }

    // The note in the chart

    @Test
    void shouldWriteTheTextIntoTheChart_whenTheUserWantsIt() throws Exception {
        // The button puts the wish into the address; the hidden field of the form stays "false".
        request.setParameter("writeToEncounter", "true", "false");
        request.addPreferredLocale(Locale.ENGLISH);

        assertAnswer(true, true);

        verify(notes).write(any(), same(stored), eq("Tickler"));
    }

    @Test
    void shouldKeepTheTickler_whenTheNoteCannotBeWritten() throws Exception {
        request.setParameter("writeToEncounter", "true");
        doThrow(new IllegalStateException("FAKE detail")).when(notes).write(any(), any(), anyString());

        try (LogCapture logs = LogCapture.forLogger(AddTicklerController.class)) {
            assertAnswer(true, false);
            assertThatOnlyTheTraceIsLogged(logs, IllegalStateException.class);
        }
    }

    // The same tickler for several patients

    @Test
    void shouldStoreTheSameTickler_forAllPatients() throws Exception {
        forPatients("12345", "12346", "12347");
        request.setParameter("status", "C");
        request.setParameter("date", "2025-10-15");
        request.setParameter("priority", "High");
        request.setParameter("assignedTo", "999997");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/close.html");

        assertThat(wanted(12345, 12346, 12347)).isEqualTo(new TicklerCreationCommand(TEXT, Tickler.STATUS.C,
                Tickler.PRIORITY.High, "999997", day("2025-10-15")));
    }

    @Test
    void shouldAssignAnActiveTicklerOfTodayToTheUser_whenNothingElseIsSaid() throws Exception {
        forPatients("12345");
        Date before = Date.from(Instant.now());

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/close.html");

        TicklerCreationCommand wanted = wanted(12345);
        assertThat(wanted.status()).isEqualTo(Tickler.STATUS.A);
        assertThat(wanted.priority()).isEqualTo(Tickler.PRIORITY.Normal);
        assertThat(wanted.assignedTo()).isEqualTo(USER);
        assertThat(wanted.serviceDate()).isBetween(before, new Date(), true, true);
    }

    @ParameterizedTest
    @CsvSource({"A, A", "C, C", "D, D", "x, A"})
    void shouldTakeTheStatus_fromItsLetter(String letter, Tickler.STATUS status) throws Exception {
        forPatients("12345");
        request.setParameter("status", letter);

        pages.send(request);

        assertThat(wanted(12345).status()).isEqualTo(status);
    }

    @ParameterizedTest
    @CsvSource({"demo, invalid-number", "demo, ''", "date, 2025-02-30", "date, now"})
    void shouldAnswerBadRequest_whenAValueCannotBeRead(String field, String value) throws Exception {
        forPatients("12345");
        request.setParameter(field, value);

        assertNothingStored(400);
    }

    @Test
    void shouldCloseTheWindow_whenNoPatientWasChosen() throws Exception {
        forPatients();

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/close.html");

        verify(ticklers).create(any(), eq(List.of()), any());
    }

    @Test
    void shouldRefuse_whenOneOfThePatientsIsClosedToTheUser() throws Exception {
        forPatients("12345", "12346");
        when(ticklers.create(any(), any(), any())).thenThrow(new SecurityException("Patient record access denied"));

        assertThat(pages.send(request).getStatus()).isEqualTo(403);
    }
}
