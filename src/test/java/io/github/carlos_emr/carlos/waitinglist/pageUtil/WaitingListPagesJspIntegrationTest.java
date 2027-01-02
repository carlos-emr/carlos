/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.waitinglist.pageUtil;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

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

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.WaitingList;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.waitinglist.service.WaitingListNameService;
import io.github.carlos_emr.carlos.waitinglist.service.WaitingListService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/** The pages of the waiting lists, drawn by Tomcat from what their controllers give them. */
@Tag("integration")
@Tag("jsp")
@Tag("waitinglist")
@DisplayName("Pages of the waiting lists")
class WaitingListPagesJspIntegrationTest {

    private static final String LIST = "/waitinglist/SetupDisplayWaitingList";
    private static final String TOO_LONG = "N".repeat(WaitingList.NOTE_MAX_LENGTH + 1);

    private static final SecurityInfoManager RIGHTS = mock(SecurityInfoManager.class);
    private static final WaitingListService WAITING_LISTS = mock(WaitingListService.class);
    private static final WaitingListNameService NAMES = mock(WaitingListNameService.class);
    private static final WaitingListNameDao LISTS = mock(WaitingListNameDao.class);
    private static final WaitingListDao ENTRIES = mock(WaitingListDao.class);
    private static final MyGroupDao GROUPS = mock(MyGroupDao.class);
    private static final ProviderDataDao PROVIDERS = mock(ProviderDataDao.class);
    private static final DemographicManager PATIENTS = mock(DemographicManager.class);
    private static final ReportCohortAccessResolver COHORT_ACCESS = new ReportCohortAccessResolver(
            RIGHTS, PROVIDERS, mock(DemographicDao.class), mock(SiteDao.class), () -> false);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/waitinglist/DisplayWaitingList.jsp", "/WEB-INF/jsp/waitinglist/EditWaitingListName.jsp",
                        "/WEB-INF/jsp/waitinglist/DisplayPatientWaitingList.jsp",
                        "/WEB-INF/jsp/demographic/demographicupdatearecord.jsp")
                .controller(WaitingListController.class, () -> new WaitingListController(WAITING_LISTS,
                        new WaitingListViewModelAssembler(RIGHTS, LISTS, ENTRIES, GROUPS, PROVIDERS, COHORT_ACCESS),
                        ENTRIES, PATIENTS, COHORT_ACCESS))
                .controller(WaitingListNameController.class, () -> new WaitingListNameController(NAMES, LISTS))
                .grantRole("doctor", "x", RIGHTS)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** Two patients on a list; a third one is locked for the user. */
    @BeforeEach
    void fillOneList() {
        reset(RIGHTS, WAITING_LISTS, NAMES, LISTS, ENTRIES, GROUPS, PROVIDERS, PATIENTS);
        when(RIGHTS.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        SecurityInfoManager.PrivilegeSnapshot records = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(records.isAllowedAccessToPatientRecord(anyInt())).thenAnswer(asked -> !Integer.valueOf(103).equals(asked.getArgument(0)));
        when(records.hasPrivilege(eq("_demographic"), any(), any())).thenReturn(true);
        when(RIGHTS.readOnlySnapshot(any(), any())).thenReturn(records);
        WaitingListName physio = list(7, "FAKE <Physio> & \"more\"");
        when(LISTS.find(7)).thenReturn(physio);
        when(LISTS.findCurrentByGroup("FAKE")).thenReturn(List.of(list(6, "FAKE other"), physio));
        when(ENTRIES.findWaitingListsAndDemographics(7)).thenReturn(List.<Object[]>of(
                new Object[]{entry(101, 1), patient("FAKE-<Doe>")}, new Object[]{entry(103, 2), patient("FAKE-Locked")},
                new Object[]{entry(102, 3), patient("FAKE-Roe")}));
        when(GROUPS.getGroupByGroupNo(anyString())).thenReturn(List.of(
                new MyGroup(new MyGroupPrimaryKey("FAKE", "999997"), "FAKE-Zoe", "Zoe"),
                new MyGroup(new MyGroupPrimaryKey("FAKE", "999998"), "FAKE-Ann", "Ann")));
    }

    private static WaitingListName list(int id, String name) {
        WaitingListName list = new WaitingListName();
        list.setId(id);
        list.setName(name);
        return list;
    }

    private static WaitingList entry(int patient, int position) {
        WaitingList entry = new WaitingList();
        entry.setListId(7);
        entry.setDemographicNo(patient);
        entry.setPosition(position);
        entry.setNote("FAKE saved </textarea> " + patient);
        entry.setOnListSince(Timestamp.valueOf("2026-01-05 00:00:00"));
        return entry;
    }

    private static Demographic patient(String lastName) {
        Demographic patient = new Demographic();
        patient.setLastName(lastName);
        patient.setFirstName("Pat");
        return patient;
    }

    private static void signIn(HttpServletRequest request) {
        PageServletFixture.signIn(request.getSession());
        request.getSession().setAttribute("userrole", "doctor");
        ProviderPreference preference = new ProviderPreference();
        preference.setMyGroupNo("FAKE");
        request.getSession().setAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE, preference);
    }

    private static JspRenderServer.RenderedPage draw(JspRenderServer.Request request) throws Exception {
        return request.render(WaitingListPagesJspIntegrationTest::signIn);
    }

    private static Document listPage() throws Exception {
        return draw(server.open(LIST).parameter("waitingListId", "7")).assertOk().document();
    }

    /** Sends the second row of the page, with the names that its own fields have. */
    private static Document rowRefused(int status, String note, String since) throws Exception {
        Document page = listPage();
        JspRenderServer.Request request = server.open(
                page.selectFirst("form").attr("action").replaceFirst("^/carlos", "")).post();
        for (String field : List.of("waitingListId", "waitingListBean[0].demographicNo", "waitingListBean[1].demographicNo")) {
            request.parameter(field, page.select("[name=" + quoted(field) + "]").val());
        }
        JspRenderServer.RenderedPage answer = draw(request
                .parameter("demographicNumSelected", "waitingListBean[1].demographicNo")
                .parameter("wlNoteSelected", page.getElementById("waitingListNote_1").attr("name"))
                .parameter("onListSinceSelected", page.getElementById("waitingListOnListSince_1").attr("name"))
                .parameter("waitingListBean[1].note", note).parameter("waitingListBean[1].onListSince", since));

        assertThat(answer.status()).isEqualTo(status);
        return answer.document();
    }

    private static String quoted(String name) {
        return "\"" + name + "\"";
    }

    @Test
    void shouldShowTheListAndItsPatients_withoutTheLockedOne() throws Exception {
        Document page = listPage();

        assertThat(page.select(".TopStatusBar td").first().text()).endsWith("FAKE <Physio> & \"more\"");
        assertThat(page.select("#selectedWL option").eachText()).containsExactly("FAKE other", "FAKE <Physio> & \"more\"");
        assertThat(page.select("#selectedWL option").eachAttr("value")).containsExactly("", "6", "7");
        assertThat(page.select("#selectedWL option[selected]").val()).isEqualTo("7");
        assertThat(page.select(".master-record-button").eachText()).containsExactly("FAKE-<Doe>, Pat", "FAKE-Roe, Pat");
        assertThat(page.select("input[name$=.demographicNo]").eachAttr("value")).containsExactly("101", "102");
        assertThat(page.getElementById("waitingListNote_1").wholeText().strip()).isEqualTo("FAKE saved </textarea> 102");
        assertThat(page.getElementById("waitingListOnListSince_1").val()).isEqualTo("2026-01-05");
        assertThat(page.select("select[name=selectedProvider]").first().select("option").eachText())
                .containsExactly("FAKE-Ann, Ann", "FAKE-Zoe, Zoe");
        assertThat(page.select("[role=alert], [aria-invalid]")).isEmpty();
        assertThat(page.html()).doesNotContain("FAKE-Locked", "103");
        assertThat(page.select("a[data-on-click=waitinglist.editNames]")).as("only an administrator edits the names").isEmpty();
    }

    /** The script reads the number of a row out of the name of a field and sends the names back. */
    @Test
    void shouldNameTheFieldsByRow_andCheckTheNoteBeforeItIsSent() throws Exception {
        Document page = listPage();
        Element form = page.selectFirst("form");
        String script = Files.readString(Path.of("src/main/webapp/js/waitinglist/displayWaitingList.js"));

        assertThat(page.select("textarea").eachAttr("name")).containsExactly("waitingListBean[0].note", "waitingListBean[1].note");
        assertThat(page.select("[name=note], [name=onListSince], [indexed]")).isEmpty();
        assertThat(form.attr("data-note-max")).isEqualTo("255");
        assertThat(form.attr("data-note-limit-message")).isEqualTo("Maximum {0} characters.");
        assertThat(page.select("script[src*=displayWaitingList.js][integrity^=sha384-]")).hasSize(1);
        assertThat(page.select("script:not([src])")).isEmpty();
        assertThat(script).contains("var wlCount = 0;", "noteMaxLength = Number(form.dataset.noteMax || '255');",
                "replace(/\\r?\\n/g, '\\r\\n')", "Array.from(submitted).length <= noteMaxLength")
                .doesNotContain("wlcount");
        String update = script.substring(script.indexOf("function updateWaitingList("));
        assertThat(update.indexOf("waitingListNoteFits(selectedNote)")).isPositive()
                .isLessThan(update.indexOf("document.forms[0].submit()"));
    }

    @Test
    void shouldOfferTheNamesOfTheLists_toAnAdministrator() throws Exception {
        Secuserrole admin = new Secuserrole();
        admin.setRoleName("admin");
        admin.setActiveyn(1);
        when(RIGHTS.getRoles(any())).thenReturn(List.of(admin));

        assertThat(listPage().select("a[data-on-click=waitinglist.editNames]")).hasSize(1);
    }

    @Test
    void shouldOnlyOfferTheLists_whenNoneWasChosen() throws Exception {
        Document page = draw(server.open(LIST)).assertOk().document();

        assertThat(page.select("#selectedWL option")).hasSize(3);
        assertThat(page.select("#selectedWL option[selected], .master-record-button")).isEmpty();
    }

    @Test
    void shouldMarkTheNoteOfTheRefusedRowOnly_andKeepWhatWasTyped() throws Exception {
        Document page = rowRefused(400, TOO_LONG, "2026-02-05");

        assertThat(page.select("[data-carlos-waiting-list-note-error]").text())
                .isEqualTo("Waiting list note exceeds maximum length of 255 characters.");
        Element note = page.getElementById("waitingListNote_1");
        assertThat(note.wholeText().strip()).isEqualTo(TOO_LONG);
        assertThat(note.attr("aria-invalid")).isEqualTo("true");
        Element problem = page.getElementById(note.attr("aria-describedby"));
        assertThat(problem.attr("role")).isEqualTo("alert");
        assertThat(problem.hasAttr("data-carlos-waiting-list-note-row-error")).isTrue();
        assertThat(problem.text()).contains("255");
        Element date = page.getElementById("waitingListOnListSince_1");
        assertThat(date.val()).isEqualTo("2026-02-05");
        assertThat(date.hasAttr("aria-invalid")).isFalse();
        assertThat(page.getElementById("waitingListNote_0").hasAttr("aria-invalid")).isFalse();
        assertThat(page.getElementById("waitingListNote_0").wholeText().strip()).isEqualTo("FAKE saved </textarea> 101");
    }

    @Test
    void shouldMarkTheDateAndKeepWhatWasTyped_whenTheDateIsRefused() throws Exception {
        Document page = rowRefused(400, "FAKE typed </textarea>", "05/02/\"2026");

        Element date = page.getElementById("waitingListOnListSince_1");
        assertThat(date.val()).isEqualTo("05/02/\"2026");
        assertThat(date.attr("aria-invalid")).isEqualTo("true");
        assertThat(page.getElementById(date.attr("aria-describedby")).text()).contains("yyyy-mm-dd", "Nothing was saved");
        assertThat(page.getElementById("waitingListNote_1").wholeText().strip()).isEqualTo("FAKE typed </textarea>");
        assertThat(page.getElementById("waitingListOnListSince_0").hasAttr("aria-invalid")).isFalse();
    }

    /** The list was put in order meanwhile: the note must not stand beside another patient. */
    @Test
    void shouldMarkNoRow_whenAnotherPatientStandsThereNow() throws Exception {
        when(ENTRIES.findWaitingListsAndDemographics(7))
                .thenReturn(List.<Object[]>of(new Object[]{entry(101, 1), patient("FAKE-Doe")},
                        new Object[]{entry(102, 2), patient("FAKE-Roe")}))
                .thenReturn(List.<Object[]>of(new Object[]{entry(102, 1), patient("FAKE-Roe")},
                        new Object[]{entry(101, 2), patient("FAKE-Doe")}));

        Document page = rowRefused(400, "FAKE typed", "never");

        assertThat(page.select("[data-carlos-waiting-list-note-error]")).hasSize(1);
        assertThat(page.select("[aria-invalid]")).isEmpty();
        assertThat(page.select("textarea").eachText()).noneMatch(note -> note.contains("typed"));
    }

    @Test
    void shouldSayThatThePatientIsOffTheListAndShowTheTypedNote_whenTheEntryIsGone() throws Exception {
        Document page = rowRefused(409, "FAKE typed <b>note</b>\nsecond line", "2026-02-05");

        Element alert = page.selectFirst("[data-carlos-waiting-list-entry-gone]");
        assertThat(alert.attr("role")).isEqualTo("alert");
        assertThat(alert.text()).contains("no longer on this waiting list", "not saved", "FAKE typed <b>note</b>");
        assertThat(alert.select("b")).isEmpty();
        assertThat(page.getElementById("waitingListNote_1").wholeText().strip()).isEqualTo("FAKE saved </textarea> 102");
        assertThat(page.select("[aria-invalid]")).isEmpty();
        assertThat(rowRefused(409, "", "2026-02-05").selectFirst("[data-carlos-waiting-list-entry-gone]").text())
                .as("no note was typed").endsWith("not saved.");
    }

    @Test
    void shouldShowTheListsOfOnePatient_eachWithItsRemoval() throws Exception {
        Demographic patient = patient("FAKE-<Doe>");
        patient.setSex("F");
        when(PATIENTS.getDemographic(any(), eq(Integer.valueOf(101)))).thenReturn(patient);
        when(ENTRIES.findByDemographic(101)).thenReturn(List.<Object[]>of(new Object[]{list(7, "FAKE <Physio>"), entry(101, 1)}));

        Document page = draw(server.open("/waitinglist/SetupDisplayPatientWaitingList").parameter("demographic_no", "101"))
                .assertOk().document();

        assertThat(page.select(".TopStatusBar").text()).startsWith("FAKE-<Doe>, Pat F");
        assertThat(page.select("tr.data td").eachText()).startsWith("FAKE <Physio>", "1", "FAKE saved </textarea> 101", "2026-01-05");
        Element removeLink = page.selectFirst("tr.data a");
        assertThat(removeLink.attr("data-on-click")).isEqualTo("waitinglist.removePatient");
        assertThat(removeLink.attr("data-patient")).isEqualTo("101");
        assertThat(removeLink.attr("data-list-id")).isEqualTo("7");
        assertThat(page.select("input[name=CSRF-TOKEN]")).hasSize(1);
    }

    @Test
    void shouldAnswer403_whenPatientWaitingListIsClosed() throws Exception {
        when(PATIENTS.getDemographic(any(), eq(Integer.valueOf(103))))
                .thenThrow(new SecurityException("missing required sec object (_demographic)"));

        JspRenderServer.RenderedPage answer = draw(server.open("/waitinglist/SetupDisplayPatientWaitingList")
                .parameter("demographic_no", "103"));

        assertThat(answer.status()).isEqualTo(403);
    }

    @ParameterizedTest
    @CsvSource({"en, Enter a name.", "fr, Entrez un nom.", "es, Escriba un nombre.", "pl, Wpisz nazwę.", "pt-BR, Digite um nome."})
    void shouldShowTheTypedNameAgain_whenANewListIsRefused(String language, String problem) throws Exception {
        when(NAMES.create(any(), any(), any())).thenReturn(WaitingListNameService.Outcome.NO_NAME);
        Element form = namesPage().getElementById("wlNewName").closest("form");

        JspRenderServer.RenderedPage answer = draw(server.open(form.attr("action").replaceFirst("^/carlos", "")).post()
                .header("Accept-Language", language).parameter("name", "FAKE \"new\""));

        assertThat(answer.status()).isEqualTo(400);
        assertThat(answer.document().select("[role=alert]").text()).isEqualTo(problem);
        assertThat(answer.document().getElementById("wlNewName").val()).isEqualTo("FAKE \"new\"");
        assertThat(answer.document().getElementById("wlChangedName").val()).isEmpty();
    }

    @Test
    void shouldOfferTheLists_withTheOpenOneChosenToBeRenamed() throws Exception {
        Document page = namesPage();

        assertThat(page.select("form[method=post]").eachAttr("action")).containsExactly("/carlos/waitinglist/WaitingListNameRename",
                "/carlos/waitinglist/WaitingListNameCreate", "/carlos/waitinglist/WaitingListNameRemove");
        assertThat(page.select("#selectedWL option[selected]").val()).isEqualTo("7");
        assertThat(page.select("#selectedWL2 option").eachText()).contains("FAKE other", "FAKE <Physio> & \"more\"");
        assertThat(page.select("#selectedWL2 option[selected], [role=alert]")).isEmpty();
        assertThat(page.select("input[name=name]").eachAttr("maxlength")).containsExactly("80", "80");
    }

    /** The master record adds a patient to a list, too. */
    @Test
    void shouldSayWhyNothingWasSaved_whenTheMasterRecordSentAnUnreadableDate() throws Exception {
        Document page = server.request("/WEB-INF/jsp/demographic/demographicupdatearecord.jsp").post().render(request -> {
            signIn(request);
            request.setAttribute("invalidWaitingListDate", Boolean.TRUE);
        }).assertOk().document();

        assertThat(page.select("[role=alert]").text()).contains("Date of Request", "yyyy-mm-dd", "Nothing was saved");
        assertThat(page.select("button[data-record-click=back]")).hasSize(1);
        assertThat(page.select("form")).isEmpty();
    }

    private static Document namesPage() throws Exception {
        return draw(server.open("/waitinglist/WLEditWaitingListNameAction").parameter("waitingListId", "7")).assertOk().document();
    }
}
