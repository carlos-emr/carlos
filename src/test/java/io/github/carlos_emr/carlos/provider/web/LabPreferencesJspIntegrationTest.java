/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.ProviderSettingsPersister;
import io.github.carlos_emr.carlos.provider.service.SelectableProviderLoader;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The windows for lab results with their controller: who recalls a patient, the macros, and filing for a colleague. */
@Tag("integration")
@Tag("lab")
@DisplayName("Windows for lab results")
class LabPreferencesJspIntegrationTest {
    private static final StoredPreferences STORED = new StoredPreferences();

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        ProviderDao providers = mock(ProviderDao.class);
        Provider colleague = new Provider();
        colleague.setProviderNo("101");
        colleague.setLastName("FAKE-<b>Adams</b>");
        colleague.setFirstName("Provider");
        when(providers.getActiveProviders()).thenReturn(List.of(colleague));
        ProviderManager2 filing = mock(ProviderManager2.class);
        when(filing.isHl7OfferFileForOthers(any(), eq(StoredPreferences.PROVIDER))).thenReturn(true);
        LabPreferencesController windows = new LabPreferencesController(STORED.dao,
                new ProviderSettingsPersister(STORED.dao), filing,
                new SelectableProviderLoader(providers, mock(ProviderSiteDao.class), rights), rights,
                new LabMacroPrefsViewModelAssembler(providers, STORED.dao));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/provider/setLabRecallPrefs.jsp", "/WEB-INF/jsp/provider/setLabMacroPrefs.jsp",
                        "/WEB-INF/jsp/provider/setHl7LabResultPrefs.jsp")
                .bean(SecurityInfoManager.class, rights)
                .bean(UserPropertyDAO.class, STORED.dao)
                .bean(ProviderDao.class, providers)
                .controller(LabPreferencesController.class, () -> windows)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void forgetSettings() {
        STORED.values.clear();
    }

    private static Document open(String address) throws Exception {
        return server.open(address).render(_ -> { }).assertOk().document();
    }

    private static Document press(Element button) throws Exception {
        return server.press(button).render(_ -> { }).assertOk().document();
    }

    private static void choose(Document page, String list, String value) {
        page.getElementById(list).select("option").removeAttr("selected")
                .select("[value=" + value + "]").attr("selected", "selected");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldStoreWhoRecallsPatients_andShowItNextTime(boolean ticklerToDelegate) throws Exception {
        STORED.values.put(UserProperty.LAB_RECALL_DELEGATE, "999998");
        STORED.values.put(UserProperty.LAB_RECALL_TICKLER_ASSIGNEE, ticklerToDelegate ? "no" : "yes");
        Document page = open("/viewLabRecallPreferences");

        choose(page, "labRecallDelegate.value", "101");
        page.getElementById("labRecallMsgSubject.value").val("FAKE please book a follow-up");
        page.getElementById("labRecallTicklerAssignee.checked").attr("checked", ticklerToDelegate);
        choose(page, "labRecallTicklerPriority.value", "High");
        Document answer = press(page.expectFirst("[name=btnApply]"));

        assertThat(answer.select(".alert-success").text()).isEqualTo("Lab Recall Settings Saved!");
        assertThat(STORED.values).isEqualTo(Map.of(UserProperty.LAB_RECALL_DELEGATE, "101",
                UserProperty.LAB_RECALL_MSG_SUBJECT, "FAKE please book a follow-up",
                UserProperty.LAB_RECALL_TICKLER_ASSIGNEE, ticklerToDelegate ? "yes" : "no",
                UserProperty.LAB_RECALL_TICKLER_PRIORITY, "High"));
        Document again = open("/viewLabRecallPreferences");
        assertThat(again.select("option[selected]").eachAttr("value")).containsExactly("101", "High");
        assertThat(again.getElementById("labRecallMsgSubject.value").val()).isEqualTo("FAKE please book a follow-up");
        assertThat(again.getElementById("labRecallTicklerAssignee.checked").hasAttr("checked")).isEqualTo(ticklerToDelegate);
    }

    @Test
    void shouldOfferColleagues_byName() throws Exception {
        assertThat(open("/viewLabRecallPreferences").getElementById("labRecallDelegate.value").select("option").eachText())
                .containsExactly("Choose", "FAKE-<b>Adams</b>, Provider");
    }

    /** Once the subject had a name that the messenger does not read (#4720). */
    @Test
    void shouldMoveTheSubjectToTheNameTheMessengerReads_whenItIsSavedAgain() throws Exception {
        STORED.values.put(UserProperty.LAB_RECALL_MSG_SUBJECT_LEGACY, "FAKE old subject");
        Document page = open("/viewLabRecallPreferences");
        assertThat(page.getElementById("labRecallMsgSubject.value").val()).isEqualTo("FAKE old subject");

        choose(page, "labRecallDelegate.value", "101");
        press(page.expectFirst("[name=btnApply]"));

        assertThat(STORED.values).containsEntry(UserProperty.LAB_RECALL_MSG_SUBJECT, "FAKE old subject")
                .doesNotContainKey(UserProperty.LAB_RECALL_MSG_SUBJECT_LEGACY);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "es", "fr", "pl", "pt-BR"})
    void shouldSayWhyNothingIsStored_whenTheDelegateIsNotOffered(String language) throws Exception {
        Document page = open("/viewLabRecallPreferences");
        page.getElementById("labRecallDelegate.value").child(0).val("102").attr("selected", "selected");

        Document answer = server.press(page.expectFirst("[name=btnApply]")).header("Accept-Language", language)
                .render(_ -> { }).assertOk().document();

        assertThat(answer.select(".alert-danger li").text()).isNotBlank().doesNotContain("provider.setLabRecall");
        assertThat(answer.select("form [name=btnApply]")).as("the form, to choose somebody else").hasSize(1);
        assertThat(STORED.values).isEmpty();
    }

    @Test
    void shouldForgetEverySettingForRecalls_whenTheyAreDeleted() throws Exception {
        STORED.values.putAll(Map.of(UserProperty.LAB_RECALL_DELEGATE, "101", UserProperty.LAB_RECALL_MSG_SUBJECT, "FAKE",
                UserProperty.LAB_RECALL_MSG_SUBJECT_LEGACY, "FAKE", UserProperty.LAB_RECALL_TICKLER_ASSIGNEE, "yes",
                UserProperty.LAB_RECALL_TICKLER_PRIORITY, "Low", UserProperty.RX_PAGE_SIZE, "PageSize.A4"));

        Document answer = press(open("/viewLabRecallPreferences").expectFirst("[name=delete]"));

        assertThat(answer.select(".alert-success").text()).isEqualTo("Lab Recall Settings Deleted!");
        assertThat(STORED.values).containsOnlyKeys(UserProperty.RX_PAGE_SIZE);
    }

    @Test
    void shouldOfferNoDelete_whenNobodyIsStored() throws Exception {
        assertThat(open("/viewLabRecallPreferences").select("[name=delete]")).isEmpty();
    }

    @Test
    void shouldStoreTheMacros_ofTheMacroWindow() throws Exception {
        Document page = open("/viewLabMacroPreferences");

        page.getElementById("macroJSON").val("[{\"name\":\"FAKE\"}]");
        Document answer = press(page.getElementById("macroJSON").closest("form").expectFirst("[type=submit]"));

        assertThat(answer.select(".alert-success")).isNotEmpty();
        assertThat(STORED.values).isEqualTo(Map.of(UserProperty.LAB_MACRO_JSON, "[{\"name\":\"FAKE\"}]"));
    }

    @Test
    void shouldShowBothSwitches_asTheyAreStored() throws Exception {
        Document page = open("/viewHl7LabResultPreferences");

        assertThat(page.getElementById("offerFileForOthers").hasAttr("checked")).isTrue();
        assertThat(page.getElementById("allowOthersFileForYou").hasAttr("checked")).isFalse();
    }
}
