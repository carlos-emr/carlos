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
/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */

package io.github.carlos_emr.carlos.tickler.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;

/**
 * The record of patient 7 is locked, that of patient 8 is open.
 *
 * @since 2026-12-31
 */
@DisplayName("Windows of the ticklers")
@Tag("unit")
@Tag("tickler")
@Tag("security")
class TicklerWindowControllerUnitTest {

    private static final String LIST_OF_PATIENT = "/tickler/ViewTicklerDemoMain";
    private static final String EDIT = "/tickler/ViewTicklerEdit";
    private static final String CREATE = "/tickler/ViewAddTickler";
    private static final String CREATE_ABOUT = "/tickler/ForwardDemographicTickler";
    private static final String REFUSED = "/WEB-INF/jsp/error/securityError.jsp";
    private static final int PATIENT_DOCUMENT = 12;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final TicklerManager ticklers = mock(TicklerManager.class);
    private final TicklerAttachmentService attachments = mock(TicklerAttachmentService.class);
    private final TicklerMainViewModelAssembler mainView = mock(TicklerMainViewModelAssembler.class);
    private final TicklerDemoMainViewModelAssembler demoMainView = mock(TicklerDemoMainViewModelAssembler.class);
    private final TicklerAddViewModelAssembler addView = mock(TicklerAddViewModelAssembler.class);
    private final TicklerEditViewModelAssembler editView = mock(TicklerEditViewModelAssembler.class);
    private final TicklerSuggestedTextViewModelAssembler suggestedTextView = mock(TicklerSuggestedTextViewModelAssembler.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, TicklerWindowController.class,
            () -> new TicklerWindowController(rights, ticklers, attachments, mainView, demoMainView,
                    addView, editView, suggestedTextView));
    private MockHttpServletRequest request;

    @BeforeEach
    void allow() {
        when(rights.hasPrivilege(any(), eq("_tickler"), anyString(), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_tickler"), anyString(), anyString())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(8))).thenReturn(true);
        when(attachments.belongsToPatient(any(), eq(DocumentType.DOC), eq(PATIENT_DOCUMENT), isNull(), eq(8))).thenReturn(true);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private MockHttpServletResponse open(String method, String address, String name, String... values) throws Exception {
        request = pages.signedIn(method, address);
        if (values != null && values.length > 0) request.setParameter(name, values);
        return pages.send(request);
    }

    private Object patientOfThePage() {
        return request.getAttribute(PatientReadAccess.AUTHORIZED_PATIENT_ATTRIBUTE);
    }

    private void verifyNoPatientWasAskedFor() {
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    @ParameterizedTest
    @CsvSource({"/tickler/ViewIndex, index, r", "/tickler/ViewTicklerMain, ticklerMain, r",
            "/tickler/ViewTicklerDemoMain, ticklerDemoMain, w", "/tickler/ViewTicklerSuggestedText, ticklerSuggestedText, w",
            "/tickler/ViewAddTickler, ticklerAdd, w", "/tickler/ForwardDemographicTickler, ticklerAdd, u"})
    void shouldShowTheWindow_onlyWithTheRightItAsksFor(String address, String page, String level) throws Exception {
        assertThat(open("GET", address, null).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/tickler/" + page + ".jsp");

        when(rights.hasPrivilege(any(), eq("_tickler"), eq(level), isNull())).thenReturn(false);

        MockHttpServletResponse refused = open("GET", address, null);
        assertThat(refused.getStatus()).isEqualTo(403);
        assertThat(refused.getForwardedUrl()).isEqualTo(REFUSED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/tickler/ViewIndex", "/tickler/ViewTicklerMain", LIST_OF_PATIENT, EDIT,
            "/tickler/ViewTicklerSuggestedText", CREATE_ABOUT})
    void shouldRefusePost_whereAWindowIsOnlyRead(String address) throws Exception {
        assertThat(open("POST", address, "tickler_no", "19").getStatus()).isEqualTo(405);
    }

    // The list of one patient

    @ParameterizedTest
    @ValueSource(strings = {"8", "0008"})
    void shouldListTheTicklersOfThePatient_whoseRecordIsOpen(String patient) throws Exception {
        assertThat(open("GET", LIST_OF_PATIENT, "demoview", patient).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/tickler/ticklerDemoMain.jsp");

        assertThat(patientOfThePage()).isEqualTo("8");
        verify(rights).hasPrivilege(any(), eq("_tickler"), eq(SecurityInfoManager.READ), eq("8"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRefuseTheList_whenTheRecordIsLocked(String method) throws Exception {
        assertThat(open(method, LIST_OF_PATIENT, "demoview", "7").getStatus()).isEqualTo(403);

        assertThat(patientOfThePage()).isNull();
        verifyNoInteractions(ticklers);
    }

    @Test
    void shouldRefuseTheList_whenTicklersOfThePatientAreClosedToTheUser() throws Exception {
        when(rights.hasPrivilege(any(), eq("_tickler"), eq(SecurityInfoManager.READ), eq("8"))).thenReturn(false);

        assertThat(open("GET", LIST_OF_PATIENT, "demoview", "8").getStatus()).isEqualTo(403);
        assertThat(patientOfThePage()).isNull();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "all", "0", "00"})
    void shouldShowAnEmptyList_whenNoPatientIsNamed(String none) throws Exception {
        String[] values = none == null ? new String[0] : new String[] {none};

        assertThat(open("GET", LIST_OF_PATIENT, "demoview", values).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/tickler/ticklerDemoMain.jsp");

        assertThat(patientOfThePage()).isNull();
        verifyNoPatientWasAskedFor();
    }

    @ParameterizedTest
    @ValueSource(strings = {"-7", "+7", " 7", "7.0", "abc", "ALL", "null", "2147483648", "99999999999999999999"})
    void shouldAnswerBadRequest_whenThePatientOfTheListCannotBeRead(String patient) throws Exception {
        assertThat(open("GET", LIST_OF_PATIENT, "demoview", patient).getStatus()).isEqualTo(400);

        assertThat(patientOfThePage()).isNull();
        verifyNoPatientWasAskedFor();
    }

    @ParameterizedTest
    @CsvSource({"8, 7", "all, 7", "all, 8"})
    void shouldAnswerBadRequest_whenTheListNamesTwoPatients(String first, String second) throws Exception {
        assertThat(open("GET", LIST_OF_PATIENT, "demoview", first, second).getStatus()).isEqualTo(400);

        verifyNoPatientWasAskedFor();
    }

    @Test
    void shouldAskForTheRight_beforeItReadsThePatient() throws Exception {
        when(rights.hasPrivilege(any(), eq("_tickler"), eq("w"), isNull())).thenReturn(false);

        assertThat(open("GET", LIST_OF_PATIENT, "demoview", "not-a-patient").getStatus()).isEqualTo(403);
        verifyNoPatientWasAskedFor();
    }

    /** The page and assembler have to take only the patient that was checked here, not the raw demoview text. */
    @Test
    void shouldReadOnlyTheCheckedPatient_inThePageOfTheList() throws Exception {
        open("GET", LIST_OF_PATIENT, "demoview", "0008");
        verify(demoMainView).assemble(any(), eq(8), any(), any(), any(), any(), any());

        open("GET", LIST_OF_PATIENT, "demoview", "all");
        verify(demoMainView).assemble(any(), isNull(), any(), any(), any(), any(), any());

        String assembler = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil/TicklerDemoMainViewModelAssembler.java"),
                StandardCharsets.UTF_8);
        assertThat(assembler)
                .contains("demographicDao.getDemographicById(authorizedPatient)")
                .contains("ticklerManager.search_tickler_bydemo(user, authorizedPatient,")
                .doesNotContain("Integer.parseInt(demoview)")
                .doesNotContain("Integer.valueOf(demoview)");
    }

    // Edit

    private Tickler stored(Integer patient) {
        Tickler tickler = new Tickler();
        tickler.setId(19);
        tickler.setDemographicNo(patient);
        when(ticklers.getTickler(any(), eq(Integer.valueOf(19)))).thenReturn(tickler);
        return tickler;
    }

    @Test
    void shouldOpenTheTickler_ofAPatientWhoseRecordIsOpen() throws Exception {
        Tickler tickler = stored(8);

        assertThat(open("GET", EDIT, "tickler_no", "19").getForwardedUrl()).isEqualTo("/WEB-INF/jsp/tickler/ticklerEdit.jsp");
        assertThat(request.getAttribute("authorizedTickler")).isSameAs(tickler);
    }

    @Test
    void shouldRefuseTheTickler_whenTheRecordIsLocked() throws Exception {
        stored(7);

        assertThat(open("GET", EDIT, "tickler_no", "19").getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("authorizedTickler")).isNull();
    }

    /** Nobody learns from the answer which numbers exist. */
    @Test
    void shouldAnswerAnUnknownTickler_likeAClosedOne() throws Exception {
        assertThat(open("GET", EDIT, "tickler_no", "20").getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void shouldRefuseATickler_withoutAPatient(Integer patient) throws Exception {
        stored(patient);

        assertThat(open("GET", EDIT, "tickler_no", "19").getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "abc", "2147483648"})
    void shouldAnswerBadRequest_whenTheNumberOfTheTicklerCannotBeRead(String number) throws Exception {
        String[] values = number == null ? new String[0] : new String[] {number};

        assertThat(open("GET", EDIT, "tickler_no", values).getStatus()).isEqualTo(400);
        verifyNoInteractions(ticklers);
    }

    // A new tickler

    /** The search for the patient sends the text that was begun back to the form as a POST. */
    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldOpenTheForm_forThePatientOfTheLink(String method) throws Exception {
        assertThat(open(method, CREATE, "demographic_no", "000008").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/tickler/ticklerAdd.jsp");

        assertThat(patientOfThePage()).isEqualTo("8");
        verify(rights).hasPrivilege(any(), eq("_tickler"), eq(SecurityInfoManager.WRITE), eq("8"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "POST"})
    void shouldRefuseTheForm_whenTheRecordIsLocked(String method) throws Exception {
        assertThat(open(method, CREATE, "demographic_no", "7").getStatus()).isEqualTo(403);
        assertThat(patientOfThePage()).isNull();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0"})
    void shouldOpenAnEmptyForm_whenNoPatientIsNamed(String none) throws Exception {
        String[] values = none == null ? new String[0] : new String[] {none};

        assertThat(open("GET", CREATE, "demographic_no", values).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/tickler/ticklerAdd.jsp");

        assertThat(patientOfThePage()).isNull();
        verifyNoPatientWasAskedFor();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2147483648", "not-a-patient", "-1"})
    void shouldAnswerBadRequest_whenThePatientOfTheFormCannotBeRead(String patient) throws Exception {
        assertThat(open("GET", CREATE, "demographic_no", patient).getStatus()).isEqualTo(400);
        verifyNoPatientWasAskedFor();
    }

    @Test
    void shouldAnswerBadRequest_whenTheLinkNamesTwoPatients() throws Exception {
        request = pages.signedIn("GET", CREATE);
        request.setParameter("demographic_no", "8");
        request.setParameter("demographicNo", "7");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoPatientWasAskedFor();
    }

    // A new tickler about a document

    /** @return whether the form asks for the patient, because the document is not theirs */
    private boolean isPatientDropped(String type, String document, String patient) throws Exception {
        request = pages.signedIn("GET", CREATE_ABOUT);
        if (type != null) request.setParameter("docType", type);
        if (document != null) request.setParameter("docId", document);
        if (patient != null) request.setParameter("demographic_no", patient);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/tickler/ticklerAdd.jsp");
        return Boolean.TRUE.equals(request.getAttribute(TicklerWindowController.PATIENT_DROPPED_FOR_DOCUMENT));
    }

    @Test
    void shouldKeepThePatient_whenTheDocumentIsTheirs() throws Exception {
        assertThat(isPatientDropped("DOC", "12", "8")).isFalse();
    }

    /** The document of a provider sends the number of the provider as the patient. */
    @ParameterizedTest
    @CsvSource({"13, 999998", "12, 9", "99999, 8"})
    void shouldDropThePatient_whenTheDocumentIsNotTheirs(String document, String patient) throws Exception {
        assertThat(isPatientDropped("DOC", document, patient)).isTrue();

        verify(attachments).belongsToPatient(any(), eq(DocumentType.DOC), eq(Integer.parseInt(document)), isNull(),
                eq(Integer.valueOf(patient)));
    }

    @ParameterizedTest
    @CsvSource(value = {"'', 8", "' ', 8", "abc, 8", "12;13, 8", "NULL, 8", "12, x1001"}, nullValues = "NULL")
    void shouldDropThePatient_whenANumberCannotBeRead(String document, String patient) throws Exception {
        assertThat(isPatientDropped("DOC", document, patient)).isTrue();
        verifyNoInteractions(attachments);
    }

    @ParameterizedTest
    @CsvSource(value = {"HRM, 5, 8", "HL7, 5, 8", "MDS, 5, 8", "NULL, NULL, 8", "DOC, 12, ''"}, nullValues = "NULL")
    void shouldNotLookForADocument_whenTheLinkIsNotAboutTheDocumentOfAPatient(String type, String document, String patient)
            throws Exception {
        assertThat(isPatientDropped(type, document, patient)).isFalse();
        verifyNoInteractions(attachments);
    }
}
