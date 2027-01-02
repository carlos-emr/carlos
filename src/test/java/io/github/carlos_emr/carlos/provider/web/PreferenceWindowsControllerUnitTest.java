/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.service.ProviderDocumentQueueService;
import io.github.carlos_emr.carlos.daos.security.SecObjectNameDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.ProviderSettingsPersister;
import io.github.carlos_emr.carlos.provider.service.SelectableProviderLoader;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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

/** What the windows for one preference refuse, and whose setting they store. */
@Tag("unit")
@Tag("provider")
@DisplayName("Windows for one preference")
class PreferenceWindowsControllerUnitTest {
    private final StoredPreferences stored = new StoredPreferences();
    private final QueueDao queues = mock(QueueDao.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture pages;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), eq("_pref"), anyString(), any())).thenReturn(true);
        ProviderDao providers = mock(ProviderDao.class);
        Provider colleague = new Provider();
        colleague.setProviderNo("101");
        when(providers.getActiveProviders()).thenReturn(List.of(colleague));
        pages = PageServletFixture.with(rights, PreferenceWindowsController.class, () -> new PreferenceWindowsController(
                stored.dao, new ProviderSettingsPersister(stored.dao), queues,
                new ProviderDocumentQueueService(queues, mock(SecObjectNameDao.class), stored.dao),
                new SelectableProviderLoader(providers, mock(ProviderSiteDao.class), rights)));
    }

    @AfterEach
    void stopServlet() {
        pages.close();
    }

    private MockHttpServletResponse post(String address, Map<String, String> form) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        form.forEach(request::setParameter);
        return pages.send(request);
    }

    @ParameterizedTest
    @CsvSource({"/setProviderColour, colour, #123456", "/EditPrinter, defaultPrinterNamePDFLabel, FAKE printer"})
    void shouldOnlyShowTheWindow_whenAGetCarriesValues(String address, String field, String value) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", address);
        request.setParameter(field, value);

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        assertThat(stored.values).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/saveRxProfileView", "/saveOntarioMDId", "/saveDefaultDocumentQueue",
            "/createDefaultDocumentQueue", "/saveTicklerTaskAssignee", "/setProviderColour", "/EditPrinter"})
    void shouldRefuseToSave_whenTheUserMayOnlyReadPreferences(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_pref"), eq(SecurityInfoManager.WRITE), any())).thenReturn(false);

        assertThat(post(address, Map.of("colour", "#123456")).getStatus()).isEqualTo(403);

        assertThat(stored.values).isEmpty();
    }

    @Test
    void shouldStoreTheAccountOfTheUser_whenTheFormNamesAnother() throws Exception {
        post("/saveOntarioMDId", Map.of("dateProperty.value", "fake.user", "dateProperty.providerNo", "101",
                "dateProperty2.value", "FAKE-secret", "dateProperty2.providerNo", "101"));

        assertThat(stored.values).isEqualTo(Map.of(UserProperty.ONTARIO_MD_USERNAME, "fake.user",
                UserProperty.ONTARIO_MD_PASSWORD, "FAKE-secret"));
    }

    /** The user name is stored already when the password fails. Neither the log nor the answer may repeat the password. */
    @Test
    void shouldNotLogTheOntarioMdPassword_whetherItIsStoredOrNot() throws Exception {
        Map<String, String> form = Map.of("dateProperty.value", "fake.user", "dateProperty2.value", "FAKE-secret");
        try (LogCapture log = LogCapture.forLogger("io.github.carlos_emr.carlos")) {
            assertThat(post("/saveOntarioMDId", form).getStatus()).isEqualTo(200);
            doThrow(new IllegalStateException("could not store FAKE-secret"))
                    .when(stored.dao).saveProp(anyString(), eq(UserProperty.ONTARIO_MD_PASSWORD), anyString());

            MockHttpServletResponse failed = post("/saveOntarioMDId", form);

            assertThat(failed.getStatus()).isEqualTo(500);
            assertThat(failed.getContentAsString()).doesNotContain("FAKE-secret");
            assertThat(Objects.toString(failed.getErrorMessage())).doesNotContain("FAKE-secret");
            assertThat(log.messages()).isNotEmpty().noneMatch(message -> message.contains("FAKE-secret"));
        }
    }

    @Test
    void shouldCreateNoOntarioMdPassword_whenNoneWasTyped() throws Exception {
        post("/saveOntarioMDId", Map.of("dateProperty.value", "fake.user"));

        assertThat(stored.values).containsOnlyKeys(UserProperty.ONTARIO_MD_USERNAME);
    }

    /** The queue is gone, or the request names none. */
    @ParameterizedTest
    @ValueSource(strings = {"8", "", "seven"})
    void shouldKeepTheDocumentQueue_whenTheChosenOneDoesNotExist(String queue) throws Exception {
        stored.values.put(UserProperty.DOC_DEFAULT_QUEUE, "7");

        MockHttpServletResponse response = post("/saveDefaultDocumentQueue",
                Map.of("existingDefaultDocQueueProperty.value", queue));

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/provider/setDocDefaultQueue.jsp");
        assertThat(stored.values).containsEntry(UserProperty.DOC_DEFAULT_QUEUE, "7");
    }

    @Test
    void shouldNotReportTheDocumentQueueAsSaved_whenItCannotBeCreated() throws Exception {
        when(queues.addNewQueueAndGetId("FAKE Mine")).thenReturn(null);
        MockHttpServletRequest request = pages.signedIn("POST", "/createDefaultDocumentQueue");
        request.setParameter("newDefaultDocQueueProperty.value", "FAKE Mine");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/provider/setDocDefaultQueue.jsp");

        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("Default Document Queue has NOT been saved"));
        assertThat(request.getAttribute("typedQueue")).isEqualTo("FAKE Mine");
        assertThat(request.getAttribute("saved")).isNull();
        assertThat(stored.values).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"mrp, '', mrp", "mrp, 101, mrp", "provider, 101, 101"})
    void shouldStoreTheTicklerAssignee_ofTheChoice(String choice, String colleague, String expected) throws Exception {
        post("/saveTicklerTaskAssignee", Map.of("taskAssigneeMRP.value", choice, "taskAssigneeSelection.value", colleague));

        assertThat(stored.values).isEqualTo(Map.of(UserProperty.TICKLER_TASK_ASSIGNEE, expected));
    }

    @Test
    void shouldForgetTheTicklerAssignee_whenTheDefaultIsChosen() throws Exception {
        stored.values.put(UserProperty.TICKLER_TASK_ASSIGNEE, "101");

        post("/saveTicklerTaskAssignee", Map.of("taskAssigneeMRP.value", "default"));

        assertThat(stored.values).isEmpty();
    }

    /** The page offers only active colleagues, so an inactive or unknown one is a number the page never sends. */
    @ParameterizedTest
    @CsvSource({"'', 101", "unknown, 101", "provider, ''", "provider, ' '", "provider, -1", "provider, 102"})
    void shouldKeepTheTicklerAssignee_whenTheChoiceIsNotOffered(String choice, String colleague) throws Exception {
        stored.values.put(UserProperty.TICKLER_TASK_ASSIGNEE, "mrp");
        MockHttpServletRequest request = pages.signedIn("POST", "/saveTicklerTaskAssignee");
        request.setParameter("taskAssigneeMRP.value", choice);
        request.setParameter("taskAssigneeSelection.value", colleague);

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/provider/setTicklerPreferences.jsp");
        assertThat(request.getAttribute("ticklerPreferenceError")).isEqualTo(true);
        assertThat(request.getAttribute("assignee")).as("what the window shows").isEqualTo("mrp");
        assertThat(stored.values).containsEntry(UserProperty.TICKLER_TASK_ASSIGNEE, "mrp");
    }

    @Test
    void shouldNotReportTheTicklerAssigneeAsSaved_whenTheDatabaseFails() throws Exception {
        doThrow(new IllegalStateException("FAKE database unavailable")).when(stored.dao)
                .replaceTicklerTaskAssignee(anyString(), any());

        assertThat(post("/saveTicklerTaskAssignee", Map.of("taskAssigneeMRP.value", "mrp")).getStatus()).isEqualTo(500);
    }

    @ParameterizedTest
    @ValueSource(strings = {"#FF0000", "#0a0", ""})
    void shouldStoreTheColour_whenItIsAHexadecimalNumber(String colour) throws Exception {
        assertThat(post("/setProviderColour", Map.of("colour", colour)).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/provider/providerColourPicker.jsp");

        assertThat(stored.values).isEqualTo(Map.of(UserPropertyDAO.COLOR_PROPERTY, colour));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"red;background:url(x)", "\"><script>alert(1)</script>", "#GGGGGG", "#12345", "#123456\n"})
    void shouldRefuseTheColour_whenItIsNoHexadecimalNumber(String colour) throws Exception {
        MockHttpServletResponse response = post("/setProviderColour", colour == null ? Map.of() : Map.of("colour", colour));

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/provider/providerColourErr.jsp");
        assertThat(stored.values).isEmpty();
    }
}
