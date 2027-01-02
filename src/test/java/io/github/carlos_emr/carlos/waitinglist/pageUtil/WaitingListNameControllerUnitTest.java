/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.pageUtil.WaitingListViewModel.ListName;
import io.github.carlos_emr.carlos.waitinglist.service.WaitingListNameService;
import io.github.carlos_emr.carlos.waitinglist.service.WaitingListNameService.Outcome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** The addresses for the names of the waiting lists, sent through the page servlet. */
@Tag("unit")
@Tag("waitinglist")
@Tag("security")
@DisplayName("Addresses for the names of the waiting lists")
class WaitingListNameControllerUnitTest extends CarlosUnitTestBase {

    private static final String SHOW = "/waitinglist/WLEditWaitingListNameAction";
    private static final String CREATE = "/waitinglist/WaitingListNameCreate";
    private static final String RENAME = "/waitinglist/WaitingListNameRename";
    private static final String REMOVE = "/waitinglist/WaitingListNameRemove";

    private SecurityInfoManager rights;
    private WaitingListNameService names;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_demographic"), any(), isNull())).thenReturn(true);
        names = createAndRegisterMock(WaitingListNameService.class);
        WaitingListNameDao lists = createAndRegisterMock(WaitingListNameDao.class);
        WaitingListName physio = new WaitingListName();
        physio.setId(3);
        physio.setName("FAKE Physiotherapy");
        when(lists.findCurrentByGroup("clinicA")).thenReturn(List.of(physio));
        pages = PageServletFixture.withRegisteredMocks(WaitingListNameController.class);
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    private MockHttpServletRequest request(String method, String address, String... parameters) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        ProviderPreference preference = new ProviderPreference();
        preference.setMyGroupNo("clinicA");
        request.getSession().setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, preference);
        for (int i = 0; i < parameters.length; i += 2) {
            request.setParameter(parameters[i], parameters[i + 1]);
        }
        return request;
    }

    /** The page shown again after a refusal. */
    private WaitingListNamesViewModel refused(int status, MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/waitinglist/EditWaitingListName.jsp");
        return (WaitingListNamesViewModel) request.getAttribute("page");
    }

    /** The page can be opened with the right to read patients; every change needs the right to change them. */
    @ParameterizedTest
    @ValueSource(strings = {CREATE, RENAME, REMOVE})
    void shouldRefuseAChange_withTheRightToReadOnly(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("w"), isNull())).thenReturn(false);

        assertThat(pages.send(request("POST", address, "waitingListId", "3", "name", "Physiotherapy")).getStatus())
                .isEqualTo(403);
        assertThat(pages.send(request("GET", SHOW)).getStatus()).isEqualTo(200);

        verifyNoInteractions(names);
    }

    @ParameterizedTest
    @ValueSource(strings = {CREATE, RENAME, REMOVE})
    void shouldRefuseEveryMethodButPost_forAChange(String address) throws Exception {
        MockHttpServletResponse response = pages.send(request("GET", address, "waitingListId", "3", "name", "FAKE"));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(names);
    }

    @Test
    void shouldRefuseTheOldFormOfAChange_onThePage() throws Exception {
        assertThat(pages.send(request("GET", SHOW, "actionChosen", "remove")).getStatus()).isEqualTo(400);

        verifyNoInteractions(names);
    }

    /** Another window can belong to another group: nothing about the lists is kept in the session. */
    @Test
    void shouldShowTheListsOfTheGroup_andKeepNothingInTheSession() throws Exception {
        MockHttpServletRequest request = request("GET", SHOW, "waitingListId", "3");
        List<String> before = Collections.list(request.getSession().getAttributeNames());

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/waitinglist/EditWaitingListName.jsp");

        assertThat(request.getAttribute("page")).isEqualTo(new WaitingListNamesViewModel(
                List.of(new ListName(3, "FAKE Physiotherapy")), 3, null, null, null, 80));
        assertThat(Collections.list(request.getSession().getAttributeNames())).isEqualTo(before);
        assertThat(pages.send(request("GET", SHOW, "waitingListId", "")).getStatus()).as("no list was open").isEqualTo(200);
    }

    @Test
    void shouldChangeOnceAndShowThePageAgain_whenTheNameIsAccepted() throws Exception {
        when(names.create("clinicA", "Physiotherapy", "999998")).thenReturn(Outcome.DONE);
        when(names.rename("clinicA", 3, "Physio & more")).thenReturn(Outcome.DONE);
        when(names.remove("clinicA", 3)).thenReturn(Outcome.DONE);

        assertThat(pages.send(request("POST", CREATE, "name", "Physiotherapy")).getRedirectedUrl())
                .isEqualTo("/carlos" + SHOW + "?done=CREATED");
        assertThat(pages.send(request("POST", RENAME, "waitingListId", "3", "name", "Physio & more")).getRedirectedUrl())
                .isEqualTo("/carlos" + SHOW + "?done=RENAMED&waitingListId=3");
        assertThat(pages.send(request("POST", REMOVE, "waitingListId", "3")).getRedirectedUrl())
                .isEqualTo("/carlos" + SHOW + "?done=REMOVED");

        verify(names).create("clinicA", "Physiotherapy", "999998");
        verify(names).rename("clinicA", 3, "Physio & more");
        verify(names).remove("clinicA", 3);
        verifyNoMoreInteractions(names);
    }

    @ParameterizedTest
    @CsvSource({"CREATED, created", "RENAMED, changed", "REMOVED, removed"})
    void shouldSayWhatWasDone_afterAChange(String done, String word) throws Exception {
        MockHttpServletRequest request = request("GET", SHOW, "done", done);
        pages.send(request);

        assertThat(((WaitingListNamesViewModel) request.getAttribute("page")).message())
                .isEqualTo("The Waiting List name is " + word + " successfully.");
        assertThat(pages.send(request("GET", SHOW, "done", "<b>FAKE</b>")).getStatus()).isEqualTo(400);
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            NO_NAME,        400, Enter a name.
            NAME_TOO_LONG,  400, Maximum 80 characters.
            NAME_EXISTS,    409, The Waiting List name already exists.
            NO_GROUP,       409, The system encountered unexpected error.
            """)
    void shouldSayWhyAndKeepTheTypedName_whenANewListIsRefused(Outcome outcome, int status, String text) throws Exception {
        when(names.create(eq("clinicA"), any(), any())).thenReturn(outcome);

        assertThat(refused(status, request("POST", CREATE, "name", " FAKE <new>"))).isEqualTo(new WaitingListNamesViewModel(
                List.of(new ListName(3, "FAKE Physiotherapy")), 0, text, " FAKE <new>", null, 80));
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            NO_LIST_CHOSEN, 400, Choose a waiting list.
            NO_NAME,        400, Enter a name.
            NAME_EXISTS,    409, The Waiting List name already exists.
            NO_SUCH_LIST,   409, There is no such Waiting List name.
            """)
    void shouldSayWhyAndKeepListAndName_whenAnotherNameIsRefused(Outcome outcome, int status, String text) throws Exception {
        when(names.rename(eq("clinicA"), anyInt(), any())).thenReturn(outcome);

        assertThat(refused(status, request("POST", RENAME, "waitingListId", "3", "name", "FAKE other")))
                .isEqualTo(new WaitingListNamesViewModel(List.of(new ListName(3, "FAKE Physiotherapy")), 3, text, null,
                        "FAKE other", 80));
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            NO_LIST_CHOSEN, 400, Choose a waiting list.
            IN_USE,         409, The Waiting List name is currently being used.
            NO_SUCH_LIST,   409, There is no such Waiting List name.
            """)
    void shouldSayWhy_whenAListCannotBeRemoved(Outcome outcome, int status, String text) throws Exception {
        when(names.remove(eq("clinicA"), anyInt())).thenReturn(outcome);

        assertThat(refused(status, request("POST", REMOVE, "waitingListId", "3")).message()).isEqualTo(text);
    }

    @Test
    void shouldAskTheServiceWithoutAList_whenNoneWasChosen() throws Exception {
        when(names.rename("clinicA", 0, "FAKE")).thenReturn(Outcome.NO_LIST_CHOSEN);
        when(names.remove("clinicA", 0)).thenReturn(Outcome.NO_LIST_CHOSEN);

        refused(400, request("POST", RENAME, "waitingListId", "", "name", "FAKE"));
        refused(400, request("POST", REMOVE, "waitingListId", ""));
        assertThat(pages.send(request("POST", REMOVE, "waitingListId", "abc")).getStatus()).isEqualTo(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void shouldGiveFeedback_whenCreateOrRenameNameIsBlank(String blank) throws Exception {
        WaitingListNameDao listDao = mock(WaitingListNameDao.class);
        WaitingListName existing = new WaitingListName();
        existing.setId(3);
        existing.setGroupNo("clinicA");
        existing.setIsHistory("N");
        when(listDao.lockForMembershipChange(3)).thenReturn(existing);
        WaitingListNameService service = new WaitingListNameService(listDao, mock(WaitingListDao.class));

        Outcome createOutcome = service.create("clinicA", blank, "999998");
        Outcome renameOutcome = service.rename("clinicA", 3, blank);
        assertThat(createOutcome).isEqualTo(Outcome.NO_NAME);
        assertThat(renameOutcome).isEqualTo(Outcome.NO_NAME);

        when(names.create("clinicA", blank, "999998")).thenReturn(createOutcome);
        when(names.rename("clinicA", 3, blank)).thenReturn(renameOutcome);

        assertThat(refused(400, request("POST", CREATE, "name", blank)).message()).isEqualTo("Enter a name.");
        WaitingListNamesViewModel renameView = refused(400, request("POST", RENAME, "waitingListId", "3", "name", blank));
        assertThat(renameView.message()).isEqualTo("Enter a name.");
        assertThat(renameView.selectedId()).isEqualTo(3);
    }
}
