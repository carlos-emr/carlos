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
package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Date;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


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

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.tickler.service.TicklerEditService;
import io.github.carlos_emr.carlos.tickler.service.TicklerEditVersion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The window to edit a tickler: what it stores, what it refuses, and that a refused form changes nothing. */
@DisplayName("Saving the window to edit a tickler")
@Tag("unit")
@Tag("fast")
@Tag("tickler")
@Tag("security")
class EditTicklerControllerUnitTest extends CarlosUnitTestBase {

    private static final String SAVED = "/WEB-INF/jsp/tickler/ticklerEditSuccess.jsp";
    private static final String REFUSED = "/WEB-INF/jsp/error/failure.jsp";
    private static final String ATTACHMENTS_REFUSED = "/WEB-INF/jsp/tickler/ticklerEditAttachmentsRefused.jsp";
    private static final String OUTDATED = "/WEB-INF/jsp/tickler/ticklerEditStaleRefused.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final TicklerManager ticklers = mock(TicklerManager.class);
    private final TicklerAttachmentService attachments = mock(TicklerAttachmentService.class);
    private final EditTicklerController controller =
            new EditTicklerController(new TicklerEditService(ticklers, rights, attachments));
    private final Tickler tickler = new Tickler();
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        when(ticklers.updateTickler(any(), any())).thenReturn(true);
        when(ticklers.getTicklerForUpdate(any(), eq(42))).thenReturn(tickler);
        tickler.setId(42);
        tickler.setDemographicNo(1001);
        tickler.setStatus(Tickler.STATUS.A);
        tickler.setPriority(Tickler.PRIORITY.Normal);
        tickler.setTaskAssignedTo("999998");
        tickler.setServiceDate(TicklerFormDate.parse("2026-09-27"));
        tickler.setUpdateDate(new Date(1000));
        tickler.setCreator("999998");
        pages = PageServletFixture.with(rights, EditTicklerController.class, () -> controller);
        request = form("POST");
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    /** The form of the tickler as it is stored. */
    private MockHttpServletRequest form(String method) {
        MockHttpServletRequest form = pages.signedIn(method, "/tickler/EditTickler");
        form.setParameter("ticklerNo", "42");
        form.setParameter("status", "A");
        form.setParameter("priority", "Normal");
        form.setParameter("assignedToProviders", "999998");
        form.setParameter("xml_appointment_date", "2026-09-27");
        return form;
    }

    private MockHttpServletResponse send() throws Exception {
        return pages.send(request);
    }

    private void assertRefused(int status, String page) throws Exception {
        MockHttpServletResponse response = send();

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getForwardedUrl()).isEqualTo(page);
        assertUnchanged();
    }

    private void assertUnchanged() {
        assertThat(tickler.getComments()).isEmpty();
        assertThat(tickler.getUpdates()).isEmpty();
        assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.A);
        assertThat(tickler.getPriority()).isEqualTo(Tickler.PRIORITY.Normal);
        assertThat(tickler.getServiceDate()).isEqualTo(TicklerFormDate.parse("2026-09-27"));
        assertThat(tickler.getUpdateDate()).isEqualTo(new Date(1000));
        verify(ticklers, never()).updateTickler(any(), any());
    }

    @Test
    void shouldNeedTheRightToChangeTicklers_always() {
        DeclaredRights.assertNeeds(controller, "editTickler", "u", "_tickler");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "post", "Post", "PO\u017fT"})
    void shouldReadAndChangeNothing_whenTheRequestIsNoPost(String verb) throws Exception {
        request = form(verb);

        MockHttpServletResponse response = send();

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(ticklers, attachments);
    }

    @Test
    void shouldRefuse_whenTheUserMayNotOpenTheRecordOfThePatient() throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(false);
        request.setParameter("status", "C");
        request.setParameter("newMessage", "must not be stored");

        try (LogCapture log = LogCapture.forLogger(IncidentLog.class)) {
            assertRefused(403, "/WEB-INF/jsp/error/securityError.jsp");

            // Only a refusal that names a right is written out: other texts can name a patient.
            assertThat(log.messages()).singleElement().asString().startsWith("Authorization refused")
                    .endsWith(": refusal message withheld");
        }
        verifyNoInteractions(attachments);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "2026-02-29", "2026-13-01", "2026-03-04junk", "2026-3-4", "0000-01-01"})
    void shouldRefuse_whenTheDayIsNoDay(String day) throws Exception {
        if (day == null) {
            request.removeParameter("xml_appointment_date");
        } else {
            request.setParameter("xml_appointment_date", day);
        }
        request.setParameter("status", "C");
        request.setParameter("newMessage", "must not be stored");

        assertRefused(400, REFUSED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ticklerNo", "status", "priority", "assignedToProviders"})
    void shouldRefuse_whenAFieldIsEmptyOrMissing(String field) throws Exception {
        request.setParameter("newMessage", "must not be stored");
        request.setParameter(field, "");
        assertRefused(400, REFUSED);

        request.removeParameter(field);
        assertRefused(400, REFUSED);
    }

    @ParameterizedTest
    @CsvSource({"ticklerNo, FAKE", "status, Unknown", "priority, urgent"})
    void shouldRefuse_whenAFieldIsUnreadable(String field, String value) throws Exception {
        request.setParameter("newMessage", "must not be stored");
        request.setParameter(field, value);

        assertThat(send().getStatus()).isEqualTo(400);
        assertUnchanged();
        verifyNoInteractions(ticklers);
    }

    @Test
    void shouldRefuse_whenThereIsNoSuchTicklerOrItsRecordIsIncomplete() throws Exception {
        request.setParameter("newMessage", "must not be stored");
        when(ticklers.getTicklerForUpdate(any(), eq(42))).thenReturn(null);
        assertRefused(400, REFUSED);

        when(ticklers.getTicklerForUpdate(any(), eq(42))).thenReturn(tickler);
        tickler.setCreator(null);
        assertRefused(400, REFUSED);

        tickler.setCreator("999998");
        tickler.setDemographicNo(0);
        assertRefused(400, REFUSED);
    }

    @Test
    void shouldRefuse_whenTheTicklerIsNotStored() throws Exception {
        when(ticklers.updateTickler(any(), any())).thenReturn(false);
        request.setParameter("status", "C");

        MockHttpServletResponse response = send();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo(REFUSED);
    }

    @Test
    void shouldStoreTheFieldsWithTheirHistory_whenTheyHaveChanged() throws Exception {
        request.setParameter("status", "C");
        request.setParameter("priority", "High");
        request.setParameter("assignedToProviders", "999999");
        request.setParameter("parentAjaxId", "tickler");

        assertThat(send().getForwardedUrl()).isEqualTo(SAVED);

        assertThat(request.getAttribute("parentAjaxId")).isEqualTo("tickler");
        assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.C);
        assertThat(tickler.getPriority()).isEqualTo(Tickler.PRIORITY.High);
        assertThat(tickler.getTaskAssignedTo()).isEqualTo("999999");
        assertThat(tickler.getUpdates()).hasSize(2);
        assertThat(tickler.getUpdates()).anySatisfy(update -> {
            assertThat(update.getStatus()).isEqualTo(Tickler.STATUS.A);
            assertThat(update.getAssignedTo()).isEqualTo("999998");
            assertThat(update.getUpdateDate()).isEqualTo(new Date(1000));
        });
        assertThat(tickler.getUpdates()).anySatisfy(update -> {
            assertThat(update.getStatus()).isEqualTo(Tickler.STATUS.C);
            assertThat(update.getPriority()).isEqualTo("High");
            assertThat(update.getAssignedTo()).isEqualTo("999999");
            assertThat(update.getProviderNo()).isEqualTo("999998");
        });
        verify(ticklers).updateTickler(any(), eq(tickler));
    }

    @Test
    void shouldStoreACommentAndTheOriginalState_whenACommentIsAdded() throws Exception {
        request.setParameter("newMessage", "FAKE comment");

        assertThat(send().getForwardedUrl()).isEqualTo(SAVED);

        assertThat(tickler.getComments()).singleElement().satisfies(comment -> {
            assertThat(comment.getMessage()).isEqualTo("FAKE comment");
            assertThat(comment.getTicklerNo()).isEqualTo(42);
            assertThat(comment.getProviderNo()).isEqualTo("999998");
        });
        assertThat(tickler.getUpdates()).singleElement()
                .satisfies(update -> assertThat(update.getUpdateDate()).isEqualTo(new Date(1000)));
        assertThat(tickler.getUpdateDate()).isAfter(new Date(1000));
        verify(ticklers).updateTickler(any(), eq(tickler));
    }

    @Test
    void shouldStoreNothing_whenNothingHasChanged() throws Exception {
        assertThat(send().getForwardedUrl()).isEqualTo(SAVED);

        assertUnchanged();
        verifyNoInteractions(attachments);
    }

    @ParameterizedTest
    @CsvSource({"2026-09-27, false", "2026-09-28, true"})
    void shouldKeepTheStoredTime_unlessTheDayChanges(String day, boolean changed) throws Exception {
        Date stored = Date.from(LocalDateTime.of(2026, 9, 27, 14, 35).atZone(ZoneId.systemDefault()).toInstant());
        tickler.setServiceDate(stored);
        request.setParameter("xml_appointment_date", day);

        assertThat(send().getForwardedUrl()).isEqualTo(SAVED);

        assertThat(tickler.getServiceDate()).isEqualTo(changed ? TicklerFormDate.parse(day) : stored);
        assertThat(tickler.getUpdates()).hasSize(changed ? 2 : 0);
        if (changed) {
            assertThat(tickler.getUpdates()).anySatisfy(update -> assertThat(update.getServiceDate()).isEqualTo(stored));
            assertThat(tickler.getUpdates()).anySatisfy(update -> assertThat(update.getServiceDate())
                    .isEqualTo(TicklerFormDate.parse(day)));
        }
    }

    @Test
    @DisplayName("should refuse a form that is older than the change of another user, and write nothing")
    void shouldRefuse_whenAnotherUserHasChangedTheTickler() throws Exception {
        String shown = TicklerEditVersion.of(tickler);
        tickler.setStatus(Tickler.STATUS.C);
        request.setParameter("priority", "High");
        request.setParameter("newMessage", "typed in an old window");
        request.setParameter("attachmentsSubmitted", "1");
        request.setParameter("docNo", "11");
        request.setParameter(TicklerEditVersion.PARAMETER, shown);

        MockHttpServletResponse response = send();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getForwardedUrl()).isEqualTo(OUTDATED);
        assertThat(tickler.getStatus()).isEqualTo(Tickler.STATUS.C);
        assertThat(tickler.getPriority()).isEqualTo(Tickler.PRIORITY.Normal);
        assertThat(tickler.getComments()).isEmpty();
        assertThat(tickler.getUpdates()).isEmpty();
        verify(ticklers, never()).updateTickler(any(), any());
        verifyNoInteractions(attachments);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should lock the tickler before it reads it, also for a form that does not say what it showed")
    void shouldLockTheTickler_beforeItIsRead(boolean withVersion) throws Exception {
        request.setParameter("priority", "High");
        if (withVersion) {
            request.setParameter(TicklerEditVersion.PARAMETER, TicklerEditVersion.of(tickler));
        }

        assertThat(send().getForwardedUrl()).isEqualTo(SAVED);

        assertThat(tickler.getPriority()).isEqualTo(Tickler.PRIORITY.High);
        verify(ticklers).getTicklerForUpdate(any(), eq(42));
        verify(ticklers, never()).getTickler(any(), anyInt());
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldHandOverTheAttachments_whenTheirWindowWasOpened() throws Exception {
        request.setParameter("attachmentsSubmitted", "1");
        request.addParameter("docNo", "11", "12");
        request.addParameter("labNo", "77");
        ArgumentCaptor<Map<DocumentType, Set<String>>> chosen = ArgumentCaptor.forClass(Map.class);

        assertThat(send().getForwardedUrl()).isEqualTo(SAVED);

        verify(attachments).syncAttachments(any(), eq(tickler), chosen.capture(), isNull());
        assertThat(chosen.getValue().get(DocumentType.DOC)).containsExactly("11", "12");
        assertThat(chosen.getValue().get(DocumentType.LAB)).containsExactly("77");
        assertThat(chosen.getValue().get(DocumentType.EFORM)).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldHandOverTheAttachmentsThatWereShown_whenTheFormSaysSo() throws Exception {
        request.setParameter("attachmentsSubmitted", "1");
        request.setParameter("attachmentsRendered", "1");
        request.addParameter("docNo", "11");
        request.addParameter("renderedDocNo", "11", "12");
        request.addParameter("renderedLabNo", "HL7:77");
        ArgumentCaptor<Map<DocumentType, Set<String>>> chosen = ArgumentCaptor.forClass(Map.class);
        ArgumentCaptor<Map<DocumentType, Set<String>>> shown = ArgumentCaptor.forClass(Map.class);

        assertThat(send().getForwardedUrl()).isEqualTo(SAVED);

        verify(attachments).syncAttachments(any(), eq(tickler), chosen.capture(), shown.capture());
        assertThat(chosen.getValue().get(DocumentType.DOC)).containsExactly("11");
        assertThat(shown.getValue().get(DocumentType.DOC)).containsExactly("11", "12");
        assertThat(shown.getValue().get(DocumentType.LAB)).containsExactly("HL7:77");
        assertThat(shown.getValue().get(DocumentType.EFORM)).isEmpty();
    }

    @Test
    void shouldLeaveTheAttachmentsAlone_whenTheirWindowWasNotOpened() throws Exception {
        request.addParameter("docNo", "11");
        request.setParameter("newMessage", "FAKE comment");

        assertThat(send().getForwardedUrl()).isEqualTo(SAVED);

        verifyNoInteractions(attachments);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldChangeNothing_whenAnAttachmentIsRefused(boolean malformed) throws Exception {
        doThrow(malformed ? new IllegalArgumentException("malformed lab attachment id")
                : new SecurityException("doc attachment does not belong to the patient"))
                .when(attachments).syncAttachments(any(), any(), any(), any());
        request.setParameter("status", "C");
        request.setParameter("newMessage", "must not be stored");
        request.setParameter("attachmentsSubmitted", "1");
        request.setParameter("docNo", "11");

        assertRefused(400, ATTACHMENTS_REFUSED);
    }

    @Test
    void shouldSetTheAttachments_beforeTheTicklerIsStored() throws Exception {
        request.setParameter("status", "C");
        request.setParameter("attachmentsSubmitted", "1");

        assertThat(send().getForwardedUrl()).isEqualTo(SAVED);

        var order = inOrder(attachments, ticklers);
        order.verify(ticklers).getTicklerForUpdate(any(), eq(42));
        order.verify(attachments).syncAttachments(any(), eq(tickler), any(), any());
        order.verify(ticklers).updateTickler(any(), eq(tickler));
    }

    @Test
    void shouldShowTheErrorPage_whenTheAttachmentsCannotBeStored() throws Exception {
        doThrow(new IllegalStateException("storage unavailable")).when(attachments).syncAttachments(any(), any(), any(), any());
        request.setParameter("status", "C");
        request.setParameter("attachmentsSubmitted", "1");

        try (LogCapture log = LogCapture.forLogger(IncidentLog.class)) {
            assertRefused(500, "/WEB-INF/jsp/error/errorpage.jsp");

            assertThat(log.messages()).singleElement().asString().startsWith("Unhandled java.lang.IllegalStateException");
        }
    }

    @Test
    void shouldKeepTheTextOfTheFormOutOfTheLog_whenTheFormIsRefused() throws Exception {
        String text = "FAKE private detail";
        doThrow(new IllegalArgumentException(text)).when(attachments).syncAttachments(any(), any(), any(), any());
        request.setParameter("newMessage", text);
        request.setParameter("attachmentsSubmitted", "1");

        try (LogCapture log = LogCapture.forLogger(TicklerEditService.class)) {
            assertRefused(400, ATTACHMENTS_REFUSED);

            assertThat(log.messages()).singleElement().asString().contains("ticklerNo=42", "IllegalArgumentException")
                    .doesNotContain(text);
            assertThat(log.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
        }
    }

    /**
     * Every control in the window is either read when the form is saved or only helps with typing.
     * A box that nothing reads looks like a request CARLOS accepted: a nurse who ticks it believes that it was done.
     */
    @Test
    @DisplayName("should read every control that the window offers")
    void shouldReadEveryControl_thatTheWindowOffers() throws IOException {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/tickler/ticklerEdit.jsp"), StandardCharsets.UTF_8);
        Set<String> offered = new TreeSet<>();
        Matcher control = Pattern.compile("<(?:select|textarea|input)\\b(?![^>]*type=\"button\")[^>]*?\\bname=\"(\\w+)\"").matcher(page);
        while (control.find()) {
            offered.add(control.group(1));
        }
        assertThat(offered).contains("newMessage", "status", "priority", "assignedToProviders", "xml_appointment_date");
        // The list the page pastes a ready text from; the pasted text is saved through newMessage.
        offered.remove("suggestedText");

        assertThat(Arrays.stream(TicklerEditForm.class.getRecordComponents()).map(RecordComponent::getName)).containsAll(offered);
    }
}
