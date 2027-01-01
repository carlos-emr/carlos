/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import java.sql.Timestamp;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.pageUtil.WaitingListViewModel.Refused;
import io.github.carlos_emr.carlos.waitinglist.service.WaitingListService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The addresses of the waiting lists, sent through the page servlet. */
@Tag("unit")
@Tag("waitinglist")
@Tag("security")
@DisplayName("Addresses of the waiting lists")
class WaitingListControllerUnitTest extends CarlosUnitTestBase {

    private static final String ADD = "/waitinglist/Add2WaitingList";
    private static final String REMOVE = "/waitinglist/RemoveFromWaitingList";
    private static final String SAVE_ROW = "/waitinglist/WaitingListEntryUpdate";
    private static final String OF_PATIENT = "/waitinglist/SetupDisplayPatientWaitingList";
    private static final String TOO_LONG = "N".repeat(WaitingList.NOTE_MAX_LENGTH + 1);

    private final ProviderPreference preference = new ProviderPreference();
    private SecurityInfoManager rights;
    private WaitingListService waitingLists;
    private WaitingListViewModelAssembler listPage;
    private WaitingListDao entries;
    private DemographicManager patients;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_demographic"), any(), isNull())).thenReturn(true);
        waitingLists = createAndRegisterMock(WaitingListService.class);
        listPage = createAndRegisterMock(WaitingListViewModelAssembler.class);
        entries = createAndRegisterMock(WaitingListDao.class);
        patients = createAndRegisterMock(DemographicManager.class);
        preference.setMyGroupNo("clinicA");
        pages = PageServletFixture.withRegisteredMocks(WaitingListController.class);
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    /** The locks of a patient's record, which the changes ask for after the right to change patients. */
    private void lockEverybodyBut(int... writable) {
        SecurityInfoManager.PrivilegeSnapshot snapshot = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        for (int patient : writable) {
            when(snapshot.isAllowedAccessToPatientRecord(patient)).thenReturn(true);
            when(snapshot.hasPrivilege("_demographic", SecurityInfoManager.WRITE, String.valueOf(patient))).thenReturn(true);
        }
        when(rights.readOnlySnapshot(any(), any())).thenReturn(snapshot);
    }

    private MockHttpServletRequest request(String method, String address, String... parameters) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.getSession().setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, preference);
        for (int i = 0; i < parameters.length; i += 2) {
            request.setParameter(parameters[i], parameters[i + 1]);
        }
        return request;
    }

    private MockHttpServletResponse post(String address, String... parameters) throws Exception {
        return pages.send(request("POST", address, parameters));
    }

    private MockHttpServletRequest row(int index, String patient, String note, String since) {
        String field = "waitingListBean[" + index + "].";
        return request("POST", SAVE_ROW, "waitingListId", "7", "demographicNumSelected", field + "demographicNo",
                "wlNoteSelected", field + "note", "onListSinceSelected", field + "onListSince",
                field + "demographicNo", patient, field + "note", note, field + "onListSince", since,
                "waitingListBean[9].demographicNo", "99", "waitingListBean[9].note", "FAKE other row",
                "waitingListBean[9].onListSince", "2026-01-01");
    }

    @ParameterizedTest
    @CsvSource({ADD + ",GET", ADD + ",HEAD", REMOVE + ",GET", REMOVE + ",HEAD", SAVE_ROW + ",GET", SAVE_ROW + ",HEAD",
            SAVE_ROW + ",PUT"})
    void shouldRefuseEveryOtherMethod_beforeAnyRight(String address, String method) throws Exception {
        MockHttpServletResponse response = pages.send(request(method, address, "listId", "7", "waitingListId", "7",
                "demographicNo", "42"));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(rights, waitingLists);
    }

    @ParameterizedTest
    @CsvSource({ADD + ",w", REMOVE + ",w", SAVE_ROW + ",w"})
    void shouldRefuse_withoutTheRightToChangePatients(String address, String level) throws Exception {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq(level), isNull())).thenReturn(false);

        assertThat(post(address, "listId", "7", "waitingListId", "7", "demographicNo", "42").getStatus()).isEqualTo(403);

        verifyNoInteractions(waitingLists);
    }

    @ParameterizedTest
    @ValueSource(strings = {OF_PATIENT, "/waitinglist/SetupDisplayWaitingList"})
    void shouldRefuse_withoutTheRightToReadPatients(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(false);

        assertThat(pages.send(request("GET", address, "demographic_no", "42", "waitingListId", "7")).getStatus())
                .isEqualTo(403);

        verifyNoInteractions(listPage, patients, entries);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "0", "-1", "abc", "1 OR 1=1", "123<script>"})
    void shouldAnswer400AndAskNothing_whenANumberIsNoneOfARecord(String number) throws Exception {
        for (String address : List.of(ADD, REMOVE)) {
            assertThat(post(address, "listId", number, "demographicNo", "42").getStatus()).isEqualTo(400);
            assertThat(post(address, "listId", "7", "demographicNo", number).getStatus()).isEqualTo(400);
        }
        assertThat(post(SAVE_ROW, "waitingListId", number).getStatus()).isEqualTo(400);

        verifyNoInteractions(waitingLists);
    }

    @Test
    void shouldAnswer400_whenANumberIsMissing() throws Exception {
        assertThat(post(ADD, "listId", "7").getStatus()).isEqualTo(400);
        assertThat(post(REMOVE, "demographicNo", "42").getStatus()).isEqualTo(400);
        assertThat(post(SAVE_ROW).getStatus()).isEqualTo(400);

        verifyNoInteractions(waitingLists);
    }

    @Test
    void shouldAddOnceAndReturnToThePatient_whenTheListIsOffered() throws Exception {
        lockEverybodyBut(123);
        when(waitingLists.addIfOffered(preference, 7, 123, "Needs evening slot", "2026-04-14")).thenReturn(true);

        MockHttpServletResponse response = post(ADD, "listId", "7", "demographicNo", "123",
                "waitingListNote", "Needs evening slot", "onListSince", "2026-04-14");

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/demographic/DemographicEdit?demographic_no=123");
        verify(waitingLists).addIfOffered(preference, 7, 123, "Needs evening slot", "2026-04-14");
    }

    @Test
    void shouldAnswer409WithoutARedirect_whenTheListIsNotOfferedAnyMore() throws Exception {
        lockEverybodyBut(123);

        MockHttpServletResponse response = post(ADD, "listId", "7", "demographicNo", "123");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(response.getErrorMessage()).contains("no longer available");
    }

    @Test
    void shouldAnswer400AndAddNobody_whenNoteOrDateCannotBeStored() throws Exception {
        lockEverybodyBut(123);

        MockHttpServletResponse longNote = post(ADD, "listId", "7", "demographicNo", "123", "waitingListNote", TOO_LONG);
        MockHttpServletResponse noDate = post(ADD, "listId", "7", "demographicNo", "123", "onListSince", "14/04/2026");

        assertThat(longNote.getStatus()).isEqualTo(400);
        assertThat(longNote.getErrorMessage()).isEqualTo("Waiting list note exceeds maximum length of 255 characters.");
        assertThat(noDate.getStatus()).isEqualTo(400);
        assertThat(noDate.getErrorMessage()).contains("yyyy-mm-dd");
        verifyNoInteractions(waitingLists);
    }

    @Test
    void shouldRefuseALockedPatient_beforeAnyListIsAsked() throws Exception {
        lockEverybodyBut(123);

        assertThat(post(ADD, "listId", "7", "demographicNo", "42").getStatus()).isEqualTo(403);
        assertThat(post(REMOVE, "listId", "7", "demographicNo", "42").getStatus()).isEqualTo(403);
        assertThat(pages.send(row(0, "42", "FAKE", "2026-06-01")).getStatus()).isEqualTo(403);

        verifyNoInteractions(waitingLists);
    }

    @Test
    void shouldCloseItsWindow_whenThePatientWasTakenOffTheList() throws Exception {
        lockEverybodyBut(42);
        when(waitingLists.remove(7, 42)).thenReturn(true);

        MockHttpServletResponse removed = post(REMOVE, "listId", "7", "demographicNo", "42");
        MockHttpServletResponse unknownList = post(REMOVE, "listId", "8", "demographicNo", "42");

        assertThat(removed.getStatus()).isEqualTo(200);
        assertThat(removed.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/waitinglist/removeFromWaitingListResult.jsp");
        assertThat(unknownList.getStatus()).isEqualTo(409);
    }

    @Test
    void shouldSaveTheNamedRowAndShowTheList_whenOneRowIsNamed() throws Exception {
        lockEverybodyBut(42);
        when(waitingLists.change(7, 42, "reviewed & ready", "2026-06-01")).thenReturn(true);

        MockHttpServletResponse response = pages.send(row(3, "42", "reviewed & ready", "2026-06-01"));

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/waitinglist/SetupDisplayWaitingList?waitingListId=7");
        InOrder order = inOrder(rights, waitingLists);
        order.verify(rights).readOnlySnapshot(any(), any());
        order.verify(waitingLists).change(7, 42, "reviewed & ready", "2026-06-01");
        order.verifyNoMoreInteractions();
    }

    @Test
    void shouldClearTheNote_whenTheNoteOfTheRowIsEmpty() throws Exception {
        lockEverybodyBut(42);
        when(waitingLists.change(7, 42, "", "2026-06-01")).thenReturn(true);

        assertThat(pages.send(row(0, "42", "", "2026-06-01")).getStatus()).isEqualTo(302);

        verify(waitingLists).change(7, 42, "", "2026-06-01");
    }

    @Test
    void shouldOnlyPutTheListInOrder_whenNoRowIsNamed() throws Exception {
        MockHttpServletResponse response = post(SAVE_ROW, "waitingListId", "7", "demographicNumSelected", "",
                "wlNoteSelected", "", "onListSinceSelected", "");

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/waitinglist/SetupDisplayWaitingList?waitingListId=7");
        verify(waitingLists).putInOrder(7);
        verify(waitingLists, never()).change(anyInt(), anyInt(), any(), any());
    }

    /** The names come with the request: any other name could store the note of one patient for another. */
    @ParameterizedTest
    @CsvSource({"waitingListBean[0].demographicNo, waitingListBean[1].note, waitingListBean[0].onListSince",
            "waitingListBean[0].demographicNo, waitingListBean[0].note, waitingListBean[1].onListSince",
            "waitingListBean[0].note, waitingListBean[0].note, waitingListBean[0].onListSince",
            "waitingListBean[0].demographicNo, waitingListBean[0].onListSince, waitingListBean[0].note",
            "waitingListId, waitingListBean[0].note, waitingListBean[0].onListSince",
            "waitingListBean[0].demographicNo, '', ''", "'', waitingListBean[0].note, waitingListBean[0].onListSince",
            "waitingListBean[-1].demographicNo, waitingListBean[-1].note, waitingListBean[-1].onListSince",
            "waitingListBean[99999999999].demographicNo, waitingListBean[99999999999].note, waitingListBean[99999999999].onListSince",
            "waitingListBean.demographicNo, waitingListBean.note, waitingListBean.onListSince"})
    void shouldAnswer400_whenTheNamesAreNotThoseOfOneRow(String patient, String note, String since) throws Exception {
        lockEverybodyBut(42, 43);
        MockHttpServletRequest request = request("POST", SAVE_ROW, "waitingListId", "7", "demographicNumSelected", patient,
                "wlNoteSelected", note, "onListSinceSelected", since);
        for (int row = 0; row < 2; row++) {
            request.setParameter("waitingListBean[" + row + "].demographicNo", String.valueOf(42 + row));
            request.setParameter("waitingListBean[" + row + "].note", "FAKE " + row);
            request.setParameter("waitingListBean[" + row + "].onListSince", "2026-06-01");
        }

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(waitingLists);
    }

    @ParameterizedTest
    @ValueSource(strings = {"demographicNo", "note", "onListSince"})
    void shouldAnswer400_whenTheNamedRowHasNoSuchField(String missing) throws Exception {
        lockEverybodyBut(42);
        MockHttpServletRequest request = row(0, "42", "FAKE", "2026-06-01");
        request.removeParameter("waitingListBean[0]." + missing);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        assertThat(pages.send(row(0, "42", "FAKE", " ")).getStatus()).as("an empty date").isEqualTo(400);
        assertThat(pages.send(row(0, "", "FAKE", "2026-06-01")).getStatus()).as("no patient").isEqualTo(400);

        verifyNoInteractions(waitingLists);
    }

    @ParameterizedTest
    @CsvSource({"FAKE typed, 05/02/2026, true, 1", "TOO_LONG, 2026-02-05, false, 1", "TOO_LONG, 2026-02-31, true, 2"})
    void shouldShowThePageWithWhatWasTyped_whenTheRowCannotBeStored(String typed, String since, boolean dateRefused,
            int problems) throws Exception {
        lockEverybodyBut(42);
        String note = typed.replace("TOO_LONG", TOO_LONG);
        when(listPage.assemble(any(), eq("clinicA"), eq(7), any())).thenReturn(emptyPage());

        MockHttpServletResponse response = pages.send(row(3, "42", note, since));

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/waitinglist/DisplayWaitingList.jsp");
        Refused refused = refused();
        assertThat(refused).isEqualTo(new Refused(refused.problems(), dateRefused, false, 3, 42, note, since));
        assertThat(refused.problems()).hasSize(problems);
        verifyNoInteractions(waitingLists);
    }

    @Test
    void shouldAnswer409AndKeepTheTypedNote_whenThePatientWasTakenOffTheListMeanwhile() throws Exception {
        lockEverybodyBut(42);
        when(listPage.assemble(any(), eq("clinicA"), eq(7), any())).thenReturn(emptyPage());

        MockHttpServletResponse response = pages.send(row(3, "42", "FAKE typed", "2026-06-01"));

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/waitinglist/DisplayWaitingList.jsp");
        assertThat(refused()).isEqualTo(new Refused(List.of(), false, true, 3, 42, "FAKE typed", "2026-06-01"));
    }

    private static WaitingListViewModel emptyPage() {
        return new WaitingListViewModel(7, "FAKE list", List.of(), List.of(), List.of(), "2026-06-01", false, null,
                WaitingList.NOTE_MAX_LENGTH);
    }

    private Refused refused() {
        ArgumentCaptor<Refused> captor = ArgumentCaptor.forClass(Refused.class);
        verify(listPage).assemble(any(), eq("clinicA"), eq(7), captor.capture());
        return captor.getValue();
    }

    @Test
    void shouldKeepTheNoteOutOfPageAndLog_whenItCannotBeStored() throws Exception {
        lockEverybodyBut(42);
        when(waitingLists.change(anyInt(), anyInt(), any(), any()))
                .thenThrow(new IllegalStateException("FAKE private failure"));

        try (LogCapture log = LogCapture.forLogger("io.github.carlos_emr.carlos")) {
            MockHttpServletResponse response = pages.send(row(0, "42", "FAKE private note", "2026-06-01"));

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getContentAsString()).doesNotContain("private");
            assertThat(log.messages()).noneMatch(message -> message.contains("FAKE private"));
            assertThat(log.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    @Test
    void shouldShowTheChosenList_orOnlyTheListsToChooseFrom() throws Exception {
        when(listPage.assemble(any(), any(), anyInt(), any())).thenReturn(emptyPage());

        for (String chosen : List.of("7", "", "-3")) {
            assertThat(pages.send(request("GET", "/waitinglist/SetupDisplayWaitingList", "waitingListId", chosen))
                    .getForwardedUrl()).isEqualTo("/WEB-INF/jsp/waitinglist/DisplayWaitingList.jsp");
        }
        MockHttpServletRequest withoutPreference = pages.signedIn("GET", "/waitinglist/SetupDisplayWaitingList");
        assertThat(pages.send(withoutPreference).getStatus()).isEqualTo(200);

        verify(listPage).assemble(any(), eq("clinicA"), eq(7), isNull());
        verify(listPage, times(2)).assemble(any(), eq("clinicA"), eq(0), isNull());
        verify(listPage).assemble(any(), eq(""), eq(0), isNull());
        assertThat(pages.send(request("GET", "/waitinglist/SetupDisplayWaitingList", "waitingListId", "abc")).getStatus())
                .isEqualTo(400);
        assertThat(pages.send(request("GET", "/waitinglist/SetupDisplayWaitingList", "waitingListId", "7", "update", "Y"))
                .getStatus()).as("a change has an address of its own").isEqualTo(400);
        verifyNoInteractions(waitingLists);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "abc", "<script>alert(1)</script>", "1; DROP TABLE demographic"})
    void shouldAnswer400_whenThePatientHasNoNumber(String number) throws Exception {
        assertThat(pages.send(request("GET", OF_PATIENT, "demographic_no", number)).getStatus()).isEqualTo(400);
        assertThat(pages.send(request("GET", OF_PATIENT)).getStatus()).isEqualTo(400);

        verifyNoInteractions(patients, entries);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "404"})
    void shouldAnswer404_whenThePatientDoesNotExist(String number) throws Exception {
        assertThat(pages.send(request("GET", OF_PATIENT, "demographic_no", number)).getStatus()).isEqualTo(404);

        verifyNoInteractions(entries);
    }

    @Test
    void shouldAnswer403_whenPatientWaitingListIsClosedByPrivilege() throws Exception {
        when(patients.getDemographic(any(), eq(Integer.valueOf(42))))
                .thenThrow(new SecurityException("missing required sec object (_demographic)"));

        assertThat(pages.send(request("GET", OF_PATIENT, "demographic_no", "42")).getStatus()).isEqualTo(403);

        verifyNoInteractions(entries);
    }

    @Test
    void shouldAnswer403_whenPatientWaitingListIsClosedByDirective() throws Exception {
        when(patients.getDemographic(any(), eq(Integer.valueOf(42))))
                .thenThrow(new PatientDirectiveException("directive refused"));

        assertThat(pages.send(request("GET", OF_PATIENT, "demographic_no", "42")).getStatus()).isEqualTo(403);

        verifyNoInteractions(entries);
    }

    /** Two windows can show two patients: nothing about them is kept in the session. */
    @Test
    void shouldShowTheListsOfThisPatient_andKeepNothingInTheSession() throws Exception {
        Demographic patient = mock(Demographic.class);
        when(patient.getLastName()).thenReturn("FAKE-Doe");
        when(patient.getFirstName()).thenReturn("Jane");
        when(patient.getSex()).thenReturn("F");
        when(patient.getAge()).thenReturn("46");
        when(patients.getDemographic(any(), eq(Integer.valueOf(42)))).thenReturn(patient);
        when(entries.findByDemographic(42)).thenReturn(List.<Object[]>of(new Object[]{list(), entry()}));
        MockHttpServletRequest request = request("GET", OF_PATIENT, "demographic_no", "042");
        List<String> before = Collections.list(request.getSession().getAttributeNames());

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/waitinglist/DisplayPatientWaitingList.jsp");
        assertThat(request.getAttribute("page")).isEqualTo(new PatientWaitingListsViewModel(42, "FAKE-Doe, Jane F 46",
                List.of(new PatientWaitingListsViewModel.Entry(7, "FAKE list", 3, "FAKE note", "2026-06-01"))));
        assertThat(Collections.list(request.getSession().getAttributeNames())).isEqualTo(before);
    }

    private static WaitingListName list() {
        WaitingListName list = new WaitingListName();
        list.setId(7);
        list.setName("FAKE list");
        return list;
    }

    private static WaitingList entry() {
        WaitingList entry = new WaitingList();
        entry.setListId(7);
        entry.setDemographicNo(42);
        entry.setPosition(3);
        entry.setNote("FAKE note");
        entry.setOnListSince(Timestamp.valueOf("2026-06-01 00:00:00"));
        return entry;
    }
}
