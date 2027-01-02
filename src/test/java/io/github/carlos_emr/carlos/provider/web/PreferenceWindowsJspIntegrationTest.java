/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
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
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.Hashtable;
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
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Opens each window, fills in its form and sends it, with the real pages and their controller. */
@Tag("integration")
@Tag("provider")
@DisplayName("Windows for one preference")
class PreferenceWindowsJspIntegrationTest {
    private static final StoredPreferences STORED = new StoredPreferences();
    private static final QueueDao QUEUES = mock(QueueDao.class);
    private static String labelPrinting;

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        labelPrinting = CarlosProperties.getInstance().getProperty("new_label_print");
        CarlosProperties.getInstance().setProperty("new_label_print", "true");
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getActiveProviders()).thenReturn(List.of(colleague("101", "FAKE-Adams"), colleague("102", "FAKE-<b>Baker</b>")));
        Hashtable<String, Object> queue = new Hashtable<>(Map.of("id", 7, "queue", "FAKE <Referrals>"));
        when(QUEUES.getQueues()).thenReturn(List.of(queue));
        when(QUEUES.lockExistingQueue(7)).thenReturn(true);
        when(QUEUES.addNewQueueAndGetId("FAKE Mine")).thenReturn(42);
        PreferenceWindowsController windows = new PreferenceWindowsController(STORED.dao,
                new ProviderSettingsPersister(STORED.dao), QUEUES,
                new ProviderDocumentQueueService(QUEUES, mock(SecObjectNameDao.class), STORED.dao),
                new SelectableProviderLoader(providers, mock(ProviderSiteDao.class), rights));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/provider/rxProfileView.jsp", "/WEB-INF/jsp/provider/ontarioMdAccount.jsp",
                        "/WEB-INF/jsp/provider/setDocDefaultQueue.jsp", "/WEB-INF/jsp/provider/setTicklerPreferences.jsp",
                        "/WEB-INF/jsp/provider/providerColourPicker.jsp", "/WEB-INF/jsp/provider/providerPrinter.jsp")
                .bean(SecurityInfoManager.class, rights)
                .controller(PreferenceWindowsController.class, () -> windows)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (labelPrinting == null) {
            CarlosProperties.getInstance().remove("new_label_print");
        } else {
            CarlosProperties.getInstance().setProperty("new_label_print", labelPrinting);
        }
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void forgetSettings() {
        STORED.values.clear();
    }

    private static Provider colleague(String number, String lastName) {
        Provider provider = new Provider();
        provider.setProviderNo(number);
        provider.setLastName(lastName);
        provider.setFirstName("Provider");
        return provider;
    }

    private static Document open(String address) throws Exception {
        return server.open(address).render(_ -> { }).assertOk().document();
    }

    private static Document save(Document page) throws Exception {
        return save(page.expectFirst("form"));
    }

    private static Document save(Element form) throws Exception {
        return server.press(form.expectFirst("input[type=submit]")).render(_ -> { }).assertOk().document();
    }

    private static List<String> ticked(Document page) {
        return page.select("input[type=checkbox][checked], input[type=radio][checked]").eachAttr("value");
    }

    @Test
    void shouldStoreTheTickedDrugLists_andShowThemNextTime() throws Exception {
        STORED.values.put(UserProperty.RX_PROFILE_VIEW, " show_all ");
        Document page = open("/viewRxProfileView");
        assertThat(ticked(page)).containsExactly("show_all");

        page.select("[value=show_all]").removeAttr("checked");
        page.select("[value=active], [value=longterm_acute]").attr("checked", "checked");
        assertThat(save(page).text()).contains("Rx Profile View saved");

        assertThat(STORED.values).containsEntry(UserProperty.RX_PROFILE_VIEW, "active longterm_acute");
        assertThat(ticked(open("/viewRxProfileView"))).containsExactly("active", "longterm_acute");
    }

    /** Without a choice the prescription page shows every list, so the window shows every box ticked. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  ", " unknown "})
    void shouldTickEveryDrugList_whenNoneIsStored(String stored) throws Exception {
        STORED.values.put(UserProperty.RX_PROFILE_VIEW, stored);

        assertThat(ticked(open("/viewRxProfileView"))).containsExactly("show_current", "show_all", "active", "inactive",
                "longterm_acute", "longterm_acute_inactive_external");
    }

    @Test
    void shouldKeepTheOntarioMdPassword_whenItsBoxStaysEmpty() throws Exception {
        STORED.values.put(UserProperty.ONTARIO_MD_USERNAME, "fake.user");
        STORED.values.put(UserProperty.ONTARIO_MD_PASSWORD, "FAKE-stored-secret");
        Document page = open("/viewOntarioMDId");
        assertThat(page.html()).contains("fake.user").doesNotContain("FAKE-stored-secret");

        page.getElementById("dateProperty.value").val("fake.other");
        assertThat(save(page).text()).contains("OntarioMD.ca username/password saved");

        assertThat(STORED.values).containsEntry(UserProperty.ONTARIO_MD_USERNAME, "fake.other")
                .containsEntry(UserProperty.ONTARIO_MD_PASSWORD, "FAKE-stored-secret");
    }

    @Test
    void shouldReplaceTheOntarioMdPassword_whenANewOneIsTyped() throws Exception {
        STORED.values.put(UserProperty.ONTARIO_MD_PASSWORD, "FAKE-stored-secret");
        Document page = open("/viewOntarioMDId");
        Element password = page.getElementById("dateProperty2.value");
        assertThat(password.attr("type")).isEqualTo("password");
        assertThat(password.attr("autocomplete")).as("the browser must not fill in the password for CARLOS")
                .isEqualTo("new-password");

        password.val("FAKE-new-secret");
        assertThat(save(page).html()).doesNotContain("FAKE-new-secret");

        assertThat(STORED.values).containsEntry(UserProperty.ONTARIO_MD_PASSWORD, "FAKE-new-secret");
    }

    @Test
    void shouldStoreTheChosenDocumentQueue_fromTheList() throws Exception {
        Document page = open("/viewDefaultDocumentQueue");
        Element queue = page.expectFirst("#existingQueue option[value=7]");
        assertThat(queue.text()).isEqualTo("FAKE <Referrals>");

        queue.attr("selected", "selected");
        assertThat(save(queue.closest("form")).text()).contains("Default Document Queue saved");

        assertThat(STORED.values).containsEntry(UserProperty.DOC_DEFAULT_QUEUE, "7");
    }

    @Test
    void shouldOpenWithTheStoredDocumentQueue_inItsList() throws Exception {
        STORED.values.put(UserProperty.DOC_DEFAULT_QUEUE, "7");

        Document page = open("/viewDefaultDocumentQueue");

        assertThat(page.select("#existingQueue option[selected]").eachAttr("value")).containsExactly("7");
    }

    @Test
    void shouldStoreTheNewDocumentQueue_afterCreatingIt() throws Exception {
        Element name = open("/viewDefaultDocumentQueue").getElementById("newQueue");

        name.val("FAKE Mine");
        assertThat(save(name.closest("form")).text()).contains("Default Document Queue saved");

        assertThat(STORED.values).containsEntry(UserProperty.DOC_DEFAULT_QUEUE, "42");
    }

    @Test
    void shouldShowTheQueueWindowAgain_whenTheNewQueueHasNoName() throws Exception {
        STORED.values.put(UserProperty.DOC_DEFAULT_QUEUE, "7");
        Element name = open("/viewDefaultDocumentQueue").getElementById("newQueue");

        Document answer = save(name.closest("form"));

        assertThat(answer.select(".error").text()).isEqualTo("Default Document Queue has NOT been saved");
        assertThat(answer.select("#newQueue, #existingQueue option[value=7]")).hasSize(2);
        assertThat(STORED.values).containsEntry(UserProperty.DOC_DEFAULT_QUEUE, "7");
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"none, default, ''", "'', default, ''", "default, default, ''", "mrp, mrp, ''", "102, provider, 102"})
    void shouldShowTheStoredTicklerAssignee_inItsWindow(String stored, String choice, String colleague) throws Exception {
        STORED.values.put(UserProperty.TICKLER_TASK_ASSIGNEE, stored);

        Document page = open("/viewTicklerTaskAssignee");

        assertThat(ticked(page)).containsExactly(choice);
        assertThat(page.select("#assigneeSelect option[selected]").eachAttr("value")).isEqualTo(
                colleague.isEmpty() ? List.of() : List.of(colleague));
        assertThat(page.select("#assigneeSelect option").eachAttr("value")).containsExactly("", "101", "102");
        assertThat(page.select("#assigneeSelect option").eachText())
                .containsExactly("Choose", "FAKE-Adams, Provider", "FAKE-<b>Baker</b>, Provider");
    }

    @Test
    void shouldStoreTheChosenColleague_asTicklerAssignee() throws Exception {
        Document page = open("/viewTicklerTaskAssignee");

        page.select("[type=radio]").removeAttr("checked");
        page.getElementById("taskAssigneeProvider").attr("checked", "checked");
        page.getElementById("taskAssignee").val("101");
        assertThat(save(page).text()).contains("Tickler preference has been saved!");

        assertThat(STORED.values).containsEntry(UserProperty.TICKLER_TASK_ASSIGNEE, "101");
    }

    @Test
    void shouldStoreTheColour_andPutItIntoTheWindowAsText() throws Exception {
        STORED.values.put(UserPropertyDAO.COLOR_PROPERTY, "\"><b>old</b>");
        Document page = open("/setProviderColour");
        assertThat(page.getElementById("colour").val()).isEqualTo("\"><b>old</b>");

        page.getElementById("colour").val("#12aBcD");
        assertThat(save(page).text()).contains("Your colour has been set.");

        assertThat(STORED.values).containsEntry(UserPropertyDAO.COLOR_PROPERTY, "#12aBcD");
    }

    @Test
    void shouldStoreThePrinters_andShowThemNextTime() throws Exception {
        STORED.values.put(UserProperty.DEFAULT_PRINTER_PDF_LABEL, "FAKE \"old\" printer");
        STORED.values.put(UserProperty.DEFAULT_PRINTER_PDF_LABEL_SILENT_PRINT, "yes");
        Document page = open("/EditPrinter");
        Element name = page.expectFirst("[name=defaultPrinterNamePDFLabel]");
        assertThat(name.val()).isEqualTo("FAKE \"old\" printer");
        assertThat(page.select("[type=checkbox][checked]").eachAttr("name")).containsExactly("silentPrintPDFLabel");

        name.val("FAKE Clinic's Label Printer");
        page.select("[type=checkbox]").removeAttr("checked");
        assertThat(save(page).text()).contains("Default printer saved.");

        assertThat(STORED.values).containsEntry(UserProperty.DEFAULT_PRINTER_PDF_LABEL, "FAKE Clinic's Label Printer")
                .containsEntry(UserProperty.DEFAULT_PRINTER_PDF_LABEL_SILENT_PRINT, "no")
                .containsEntry(UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT, "").hasSize(12);
    }

    @ParameterizedTest
    @ValueSource(strings = {"silentPrintAppointmentReceipt", "silentPrintPDFEnvelope", "silentPrintPDFLabel",
            "silentPrintPDFAddressLabel", "silentPrintPDFChartLabel", "silentPrintClientLabLabel"})
    void shouldPrintWithoutAsking_whereTheBoxIsTicked(String box) throws Exception {
        Document page = open("/EditPrinter");

        page.expectFirst("[name=" + box + "]").attr("checked", "checked");
        save(page);

        assertThat(open("/EditPrinter").select("[type=checkbox][checked]").eachAttr("name")).containsExactly(box);
    }
}
