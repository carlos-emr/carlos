/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.PatientIssuesChangedException;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsSourceFieldPresenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SelectedRoleAccess;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.FormElement;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.context.WebApplicationContext;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Renders the three chart pages d69b0160b0f5 (#6297) changed so that an issue is deleted or
 * re-diagnosed by its persisted {@code casemgmt_issue} id and the diagnosis that the page shows, instead of its position in
 * the checklist:
 *
 * <ul>
 *   <li>the classic note editor ({@code CaseManagementEntry.jsp}, the {@code view} result of
 *       {@code CaseManagementEntry?from=casemgmt}) now prints one
 *       {@code renderedIssueIdentity} hidden input per checklist issue ({@code <id>:<issue_id>},
 *       after a leading empty one), links each checkbox to its encoded issue description with a
 *       label, and gives each row Delete ({@code caseIssueId}) and Change Issue
 *       ({@code changeDiagnosisIssueId}) submit buttons that carry the same {@code <id>:<issue_id>}, where
 *       they used to write the row index into {@code deleteId};</li>
 *   <li>the modern chart's note form ({@code ChartNotes.jsp}) carries the
 *       {@code changeDiagnosisIssueId} input the Change button fills, and no longer the
 *       {@code deleteId}, {@code lineId} or {@code change_diagnosis_id} inputs;</li>
 *   <li>the Change-diagnosis issue search ({@code IssueSearch.jsp}, the {@code IssueSearch} result of
 *       {@code changeDiagnosis} and {@code issueSearch}) echoes {@code changeDiagnosisIssueId}
 *       (was {@code change_diagnosis_id}), so "add checked issue" replaces the issue that was
 *       clicked. Each result names its issue by id, too: a search in another tab replaces the results
 *       in the session, and a position would then mean another issue. Only one can be chosen.</li>
 * </ul>
 *
 * <p>Before #6336 no test rendered these pages: the action tests stop at request attributes and
 * the Node tests read JSP text or a fake form. The request state here is what
 * {@code CaseManagementEntryController} leaves for each result: the editor's form bean in the session
 * under {@code ChartProgramContext.formKey} (no chart-context token, the legacy key
 * {@code caseManagementEntryForm<patient>}), and the {@code IssueSearch} attributes. The page servlet
 * hands {@code ${showList}} and {@code ${newIssueCheckList}} to the page from the action's getters; most
 * tests here have no action and set request attributes with the same names, and
 * {@code shouldListWhatTheSearchFound_throughTheRealAction} asks the action. The editor's billing row looks its
 * {@code CaseManagementManager} up in the root web application context, so each editor render puts
 * a mock context in the fixture's own servlet context. None of the classes these pages load keeps a
 * {@code SpringUtils} bean in a static field.</p>
 */
@Tag("integration")
@Tag("casemgmt")
class ChartIssueIdentityJspIntegrationTest {
    private static final String CLASSIC_EDITOR = "/WEB-INF/jsp/casemgmt/CaseManagementEntry.jsp";
    private static final String CHART_NOTES = "/WEB-INF/jsp/casemgmt/ChartNotes.jsp";
    private static final String NOTE_ISSUES = "/WEB-INF/jsp/casemgmt/noteIssueList.jsp";
    private static final String ISSUE_SEARCH = "/WEB-INF/jsp/casemgmt/IssueSearch.jsp";
    private static final String NOTE_SEARCH = "/WEB-INF/jsp/casemgmt/search.jsp";
    private static final String PATIENT = "1001";
    private static final String PROVIDER = "999998";
    /** {@code ChartProgramContext.formKey} for {@link #PATIENT} without a chart-context token. */
    private static final String FORM_KEY = "caseManagementEntryForm" + PATIENT;
    private static final String HOSTILE_DESCRIPTION = "FAKE <img src=x onerror=alert(1)> & co";

    private static final String PROGRAM = "7";
    /** What the search page offers for each result: a check box, or a radio button where only one can be chosen. */
    private static final String CHOICE = "input[type=checkbox], input[type=radio]";

    private static final CaseManagementManager CASES = mock(CaseManagementManager.class);
    private static final CaseManagementIssueDAO PATIENT_ISSUES = mock(CaseManagementIssueDAO.class);
    private static final DemographicManager DEMOGRAPHICS = mock(DemographicManager.class);
    private static final ProgramManager2 PROGRAM_MANAGER_2 = mock(ProgramManager2.class);
    private static final ProgramDao PROGRAM_DAO = mock(ProgramDao.class);
    private static final SystemPreferencesDao SYSTEM_PREFS = mock(SystemPreferencesDao.class);
    private static final EchartDisplayPreferenceResolver PREFERENCES = mock(EchartDisplayPreferenceResolver.class);
    private static final EchartCalculatorResolver CALCULATORS = new EchartCalculatorResolver(SYSTEM_PREFS);
    private static final SecObjPrivilegeDao EDITOR_PRIVILEGES = mock(SecObjPrivilegeDao.class);
    private static SelectedRoleAccess selectedRoles;

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        when(PREFERENCES.resolve(PROVIDER)).thenReturn(EchartDisplayPreferences.defaults());
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        when(EDITOR_PRIVILEGES.findByObjectNames(any())).thenAnswer(call -> {
            List<String> names = call.getArgument(0);
            return names.stream().map(name -> {
                SecObjPrivilege grant = new SecObjPrivilege();
                grant.setId(new SecObjPrivilegePrimaryKey("doctor", name));
                grant.setPrivilege("x");
                return grant;
            }).toList();
        });
        selectedRoles = new SelectedRoleAccess(security, EDITOR_PRIVILEGES);
        server = JspRenderServer.builder(directory)
                .jsp(CLASSIC_EDITOR, CHART_NOTES, NOTE_ISSUES, ISSUE_SEARCH, NOTE_SEARCH)
                .controller(CaseManagementIssueController.class, () -> newController(CaseManagementIssueController.class,
                        mock(CaseManagementNoteDAO.class), PATIENT_ISSUES,
                        mock(IssueDAO.class), mock(CasemgmtNoteLockDao.class),
                        mock(TicklerManager.class), security, CASES))
                .grantRole("doctor", "x", security)
                .bean(DemographicManager.class, DEMOGRAPHICS)
                .bean(ProgramManager2.class, PROGRAM_MANAGER_2)
                .bean(ProgramDao.class, PROGRAM_DAO)
                .bean(SystemPreferencesDao.class, SYSTEM_PREFS)
                .bean(EchartDisplayPreferenceResolver.class, PREFERENCES)
                .bean(CdsSourceFieldPresenceResolver.class, mock(CdsSourceFieldPresenceResolver.class))
                // ChartNotes.jsp's Calculators drop-down; EchartCalculatorsJspIntegrationTest covers it.
                .bean(EchartCalculatorResolver.class, CALCULATORS)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldRenderOneIdentityPerChecklistIssue_inTheClassicEditor() throws Exception {
        Element form = classicEditor();

        // Every checklist issue, the hidden resolved one included, in checklist order after the
        // leading empty value: the action compares this list with the session's checklist.
        assertThat(form.select("input[type=hidden][name=renderedIssueIdentity]").eachAttr("value"))
                .containsExactly("", "5101:41", "5102:42", "5103:43", "5104:44");
        assertThat(form.select("input[name=lineId]")).isEmpty();
    }

    @Test
    void shouldLabelEachIssueCheckbox_withItsEncodedDescription() throws Exception {
        JspRenderServer.RenderedPage page = renderClassicEditor();
        Element form = page.document().getElementById("caseManagementEntryForm");

        // The resolved issue (index 1) has no row; the other rows keep their server index.
        assertThat(checklistBoxes(form).eachAttr("id"))
                .containsExactly("issue-check-0", "issue-check-2", "issue-check-3");
        assertLabelled(form, 0, "FAKE Asthma");
        assertLabelled(form, 2, HOSTILE_DESCRIPTION);
        assertLabelled(form, 3, "FAKE Community issue");
        assertThat(form.select("label img")).isEmpty();
        assertThat(page.body()).contains("&lt;img src=x onerror=alert(1)&gt; &amp; co");
    }

    @Test
    void shouldSubmitTheRowsPersistedIssueId_fromTheDeleteAndChangeButtons() throws Exception {
        Element form = classicEditor();

        Element unused = row(form, 0);
        assertSubmits(unused.selectFirst("button[name=caseIssueId]"), "5101:41", "/CaseManagementEntryIssueDelete");
        assertSubmits(unused.selectFirst("button[name=changeDiagnosisIssueId]"), "5101:41", "/CaseManagementEntryChangeDiagnosis");
        // A local issue a note already uses can be re-diagnosed but not deleted.
        Element used = row(form, 2);
        assertThat(used.select("button[name=caseIssueId]")).isEmpty();
        assertSubmits(used.selectFirst("button[name=changeDiagnosisIssueId]"), "5103:43", "/CaseManagementEntryChangeDiagnosis");
        // A community issue offers neither.
        assertThat(row(form, 3).select("button")).isEmpty();

        assertThat(form.select("button[name=caseIssueId]").eachAttr("value")).containsExactly("5101:41");
        assertThat(form.select("button[name=changeDiagnosisIssueId]").eachAttr("value"))
                .containsExactly("5101:41", "5103:43");
        // The buttons no longer write a list index into deleteId.
        assertThat(form.select("[onclick*=deleteId]")).isEmpty();
    }

    /** A text field in a row of the list would press the first button of the form when Enter is pressed: "Delete". */
    @ParameterizedTest
    @ValueSource(strings = {CLASSIC_EDITOR, NOTE_ISSUES})
    void shouldShowTheRoleOfAnIssueAsText_inBothEditors(String editor) throws Exception {
        Document html = CLASSIC_EDITOR.equals(editor) ? renderClassicEditor().document()
                : server.request(NOTE_ISSUES).parameter("demographicNo", PATIENT)
                        .render(ChartIssueIdentityJspIntegrationTest::openClassicEditor).assertOk().document();

        Elements rows = new Elements(html.select("input[type=checkbox][name~=^issueCheckList\\[\\d+\\]\\.checked$]")
                .stream().map(box -> box.closest("tr")).toList());
        assertThat(rows).hasSizeGreaterThanOrEqualTo(3).allSatisfy(row -> assertThat(row.text()).contains("doctor"));
        assertThat(rows.select("input[type=text]")).isEmpty();
        assertThat(html.select("[name$=issueDisplay.role]")).isEmpty();
    }

    @Test
    void shouldCarryAnEmptyChangeDiagnosisIssueIdAndNoListIndexInputs_inTheChartNoteForm() throws Exception {
        JspRenderServer.RenderedPage page = server.request(CHART_NOTES)
                .parameter("demographicNo", PATIENT)
                .render(request -> {
                    signInToChart(request);
                    publishChartNotesModel(request);
                })
                .assertOk();

        Document html = page.document();
        // ChartNotes.jsp catches rendering errors. A partial HTTP 200 must not pass this test.
        assertThat(html.select("script[src$=/js/chartNotes.js][integrity^=sha384-]")).hasSize(1);
        assertThat(html.select("button[data-note-action=collapse]")).hasSize(1);
        // newCaseManagementView.js's changeDiagnosis(issueId) writes the clicked issue's id here.
        Element form = html.selectFirst("form[name=caseManagementEntryForm]");
        assertThat(form.id()).isEqualTo("caseManagementEntryForm");
        assertThat(form.attr("action")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/CaseManagementEntrySave");
        Elements changeTarget = form.select("input[name=changeDiagnosisIssueId]");
        assertThat(changeTarget).hasSize(1);
        assertThat(changeTarget.first().attr("type")).isEqualTo("hidden");
        assertThat(changeTarget.first().val()).isEmpty();
        assertThat(html.select("input[name=changeDiagnosisIssueId]")).hasSize(1);
        assertThat(form.select("input[name=change_diagnosis]")).hasSize(1);
        assertThat(form.select("input[name=newIssueId]")).hasSize(1);
        assertThat(html.select("input[name=deleteId], input[name=lineId], input[name=change_diagnosis_id]")).isEmpty();
        assertThat(page.body()).doesNotContain("value=\"null\"");
    }

    /**
     * CaseManagementView publishes the roles only while programs are on. Without them the filter has
     * no role column at all: "All" alone would be a filter with nothing to choose.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldOfferTheRoleFilter_onlyWhenRolesArePublished(boolean published) throws Exception {
        Document html = server.request(CHART_NOTES)
                .parameter("demographicNo", PATIENT)
                .render(request -> {
                    signInToChart(request);
                    if (published) {
                        request.setAttribute("roles", List.of(doctorRole()));
                    }
                    publishChartNotesModel(request);
                })
                .assertOk().document();

        Element filter = html.selectFirst("form[name=caseManagementViewForm] #filter table");
        assertThat(filter.select("input[name=filter_roles]").eachAttr("value"))
                .isEqualTo(published ? List.of("a", "2") : List.of());
        assertThat(filter.select("th").eachText().contains("Role")).isEqualTo(published);
        assertThat(html.select("#filteredresults [data-filter=filter_roles]")).as("line naming the chosen roles")
                .hasSize(published ? 1 : 0);
        // Headings and choices stay in step, and the other filters are untouched.
        Elements rows = filter.select("> tbody > tr");
        assertThat(rows.get(0).select("> th")).hasSize(published ? 4 : 3);
        assertThat(rows.get(1).select("> td")).hasSize(published ? 4 : 3);
        assertThat(filter.select("input[name=filter_providers][value=a], input[name=issues][value=a]")).hasSize(2);
        assertThat(html.select("button[data-note-action=collapse]")).as("the whole panel rendered").hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldOfferTheRoleOfTheNoteSearch_onlyWhenRolesArePublished(boolean published) throws Exception {
        ClassicChartViewModel model = new ClassicChartViewModel(
                JspRenderServer.CONTEXT_PATH, PATIENT, PROVIDER, null, null, "",
                List.of(), "", "", "", "", "", false,
                true, false, false, false, false,
                false, false, false, false, false,
                false, "summary", "", "", false, false,
                List.of(), List.of(), List.of(), null,
                List.of(), List.of(), List.of(), List.of(),
                List.of(),
                published ? List.of(new ClassicChartViewModel.OptionItem("2", "doctor")) : List.of(),
                List.of(),
                null);
        Document html = server.request(NOTE_SEARCH)
                .render(request -> {
                    signIn(request);
                    request.setAttribute("page", model);
                })
                .assertOk().document();

        assertThat(html.select("select[name=searchRoleId] option").eachAttr("value"))
                .isEqualTo(published ? List.of("0", "2") : List.of());
        assertThat(html.text().contains("Role:")).isEqualTo(published);
        assertThat(html.select("select[name=searchProgramId], input[type=submit]")).hasSize(2);
    }

    private static Secrole doctorRole() {
        Secrole doctor = new Secrole();
        doctor.setId(2L);
        doctor.setRoleName("doctor");
        return doctor;
    }

    @Test
    void shouldEchoChangeDiagnosisIssueIdAndIgnoreTheRetiredName_inTheChartNoteForm() throws Exception {
        String hostile = "5101\" onfocus=\"alert(1)";
        Element echoed = server.request(CHART_NOTES)
                .parameter("demographicNo", PATIENT)
                .render(request -> {
                    signInToChart(request);
                    request.setAttribute("changeDiagnosisIssueId", hostile);
                    publishChartNotesModel(request);
                })
                .assertOk()
                .document()
                .selectFirst("form[name=caseManagementEntryForm] input[name=changeDiagnosisIssueId]");
        assertThat(echoed.val()).isEqualTo(hostile);
        assertThat(echoed.hasAttr("onfocus")).isFalse();

        Element retired = server.request(CHART_NOTES)
                .parameter("demographicNo", PATIENT)
                .render(request -> {
                    signInToChart(request);
                    request.setAttribute("change_diagnosis_id", "5101");
                    publishChartNotesModel(request);
                })
                .assertOk()
                .document()
                .selectFirst("form[name=caseManagementEntryForm] input[name=changeDiagnosisIssueId]");
        assertThat(retired.val()).isEmpty();
    }

    @Test
    void shouldCarryTheClickedIssueId_onTheChangeDiagnosisSearchPage() throws Exception {
        // What CaseManagementEntryController.changeDiagnosis() leaves before its IssueSearch result.
        Document html = server.request(ISSUE_SEARCH)
                .parameter("demographicNo", PATIENT)
                .parameter("providerNo", PROVIDER)
                .parameter("from", "casemgmt")
                .parameter("changeDiagnosisIssueId", "5101")
                .render(request -> {
                    signIn(request);
                    request.setAttribute("demoName", "FAKE, Patient");
                    request.setAttribute("from", "casemgmt");
                    request.setAttribute("change_diagnosis", Boolean.TRUE);
                    request.setAttribute("changeDiagnosisIssueId", request.getParameter("changeDiagnosisIssueId"));
                    request.setAttribute("showList", "false");
                    request.setAttribute("page", IssueSearchViewModel.assemble(request, null));
                })
                .assertOk()
                .document();

        Element form = html.selectFirst("form");
        assertThat(form.attr("action")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/CaseManagementEntryIssueSearch");
        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.select("input[name=changeDiagnosisIssueId]").eachAttr("value")).containsExactly("5101");
        assertThat(form.select("input[name=change_diagnosis]").eachAttr("value")).containsExactly("true");
        assertThat(html.select("input[name=change_diagnosis_id]")).isEmpty();
        assertThat(form.select(CHOICE)).isEmpty();
        assertThat(form.select("input[name=searString]").eachAttr("id")).containsExactly("issue-search");
        assertThat(form.select("label[for=issue-search]").eachText()).containsExactly("Search the Issue");
    }

    @Test
    void shouldSubmitTheIssueIdWithTheCheckedReplacement_fromTheSearchResults() throws Exception {
        // What issueSearch() leaves after a search on the Change page: the id travels as a parameter.
        Document html = server.request(ISSUE_SEARCH)
                .parameter("demographicNo", PATIENT)
                .parameter("providerNo", PROVIDER)
                .parameter("from", "casemgmt")
                .parameter("change_diagnosis", "true")
                .parameter("changeDiagnosisIssueId", "5101")
                .render(request -> {
                    signIn(request);
                    request.setAttribute("demoName", "FAKE, Patient");
                    request.setAttribute("from", "casemgmt");
                    request.setAttribute("change_diagnosis", request.getParameter("change_diagnosis"));
                    request.setAttribute("changeDiagnosisIssueId", request.getParameter("changeDiagnosisIssueId"));
                    request.setAttribute("showList", "true");
                    CheckIssueBoxBean[] results = new CheckIssueBoxBean[] {
                            replacement(61L, "FAKE-R61", "FAKE Replacement diagnosis"),
                            replacement(62L, "FAKE-R62", "FAKE Other diagnosis")};
                    request.setAttribute("newIssueCheckList", results);
                    request.setAttribute("page", IssueSearchViewModel.assemble(request, results));
                })
                .assertOk()
                .document();

        FormElement form = (FormElement) html.selectFirst("form");
        assertThat(form.formData().stream().filter(field -> field.key().equals("changeDiagnosisIssueId"))
                .map(field -> field.value())).containsExactly("5101");
        assertThat(form.select("input[name=change_diagnosis]").eachAttr("value")).containsExactly("true");
        assertThat(form.select(CHOICE).eachAttr("name")).containsExactly("issueId", "issueId");
        assertThat(form.select(CHOICE).eachAttr("value")).containsExactly("61", "62");
        assertThat(form.select("input[checked]")).isEmpty();
        assertThat(html.select("ul.errorMessage")).isEmpty();
        Element add = form.selectFirst("input[name=submit_add_issue]");
        assertThat(add.attr("data-address")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/CaseManagementEntryChangeDiagnosisSave");
        assertThat(add.attr("data-on-click")).isEqualTo("casemgmt.issueSearch.addIssue");
        assertThat(add.hasAttr("onclick")).isFalse();
        assertThat(html.select("script[src*=/js/casemgmt/issueSearch.js]")).hasSize(1);
        assertThat(Files.readString(Path.of("src/main/webapp/js/casemgmt/issueSearch.js"), StandardCharsets.UTF_8))
                .contains("form.action = button.dataset.address;", "form.submit();");
        assertThat(html.select("input[name=change_diagnosis_id]")).isEmpty();
    }

    /** One issue takes the place of a diagnosis. Of new issues, several can be added at once. */
    @ParameterizedTest
    @CsvSource({"true, radio", "'', checkbox"})
    void shouldOfferASingleChoice_onlyForTheChangeOfADiagnosis(String changeDiagnosis, String type) throws Exception {
        Document html = server.request(ISSUE_SEARCH)
                .parameter("demographicNo", PATIENT)
                .render(request -> {
                    signIn(request);
                    request.setAttribute("change_diagnosis", changeDiagnosis);
                    request.setAttribute("showList", "true");
                    CheckIssueBoxBean[] results = new CheckIssueBoxBean[] {
                            replacement(61L, "FAKE-R61", "FAKE diagnosis 61"),
                            replacement(62L, "FAKE-R62", "FAKE diagnosis 62")};
                    request.setAttribute("newIssueCheckList", results);
                    request.setAttribute("page", IssueSearchViewModel.assemble(request, results));
                })
                .assertOk()
                .document();

        assertThat(html.select(CHOICE).eachAttr("type")).containsExactly(type, type);
        assertThat(html.select("input[name=issueId]").eachAttr("value")).containsExactly("61", "62");
        assertThat(html.select(CHOICE).eachAttr("id")).containsExactly("issue-result-0", "issue-result-1");
        assertThat(html.select("label[for=issue-result-0]").eachText()).containsExactly("FAKE diagnosis 61");
        assertThat(html.select("label[for=issue-result-1]").eachText()).containsExactly("FAKE diagnosis 62");
    }

    /** The rows are those of this search, not of the one before, on the page and in the session. */
    @Test
    void shouldListWhatTheSearchFound_throughTheRealAction() throws Exception {
        when(CASES.searchIssues(PROVIDER, null, "FAKE diagnosis")).thenReturn(List.of(
                replacement(61L, "FAKE-R61", "FAKE Replacement diagnosis").getIssue(),
                replacement(62L, "FAKE-R62", "FAKE Other diagnosis").getIssue()));
        CaseManagementEntryFormBean editor = new CaseManagementEntryFormBean();
        editor.setNewIssueCheckList(new CheckIssueBoxBean[] {replacement(60L, "FAKE-R60", "FAKE Earlier diagnosis")});

        Document html = server.open("/CaseManagementEntryIssueSearch").post()
                .parameter("demographicNo", PATIENT)
                .parameter("providerNo", PROVIDER)
                .parameter("searString", "FAKE diagnosis")
                .parameter("change_diagnosis", "true")
                .parameter("changeDiagnosisIssueId", "5101")
                .render(request -> {
                    signInToChart(request);
                    request.getSession().setAttribute(FORM_KEY, editor);
                })
                .assertOk()
                .document();

        assertThat(html.select("table tr:not(.title) td:nth-child(3)").eachText()).containsExactly("FAKE-R61", "FAKE-R62");
        assertThat(html.select("input[type=radio][name=issueId]").eachAttr("value")).containsExactly("61", "62");
        assertThat(editor.getNewIssueCheckList()).extracting(row -> row.getIssue().getCode())
                .containsExactly("FAKE-R61", "FAKE-R62");
        assertThat(html.select("input[name=changeDiagnosisIssueId]").eachAttr("value")).containsExactly("5101");
        assertThat(html.select("input[name=change_diagnosis]").eachAttr("value")).containsExactly("true");
    }

    @Test
    void shouldTakeTheIssueOfTheTickedRow_whenAnotherTabHasSearchedInTheSameChart() throws Exception {
        CaseManagementEntryFormBean editor = editorWithIssue(5101L);
        Document firstTab = searchForAnotherDiagnosis(editor, 61L, 62L);
        searchForAnotherDiagnosis(editor, 62L, 61L);
        Elements firstRow = firstTab.select(CHOICE).eq(0);
        assertThat(firstRow.first().closest("tr").text()).contains("FAKE diagnosis 61");

        tickAndSubmit(firstTab, firstRow, editor).assertOk();

        assertThat(editor.getIssueCheckList().getFirst().getIssue().getIssue().getDescription()).isEqualTo("FAKE diagnosis 61");
        verify(CASES).changeDiagnosis(argThat(shown -> shown.getId() == 5101L && shown.getIssue_id() == 41L), eq(61L));
    }

    @Test
    void shouldSayThatNothingWasSaved_whenAnotherClinicianHasReplacedTheDiagnosis() throws Exception {
        CaseManagementEntryFormBean editor = editorWithIssue(5101L);
        Document results = searchForAnotherDiagnosis(editor, 61L, 62L);
        doThrow(new PatientIssuesChangedException()).when(CASES).changeDiagnosis(any(), any());

        JspRenderServer.RenderedPage page = tickAndSubmit(results, results.select(CHOICE).eq(0), editor);

        assertThat(page.status()).isEqualTo(409);
        Document html = page.document();
        assertThat(html.select("ul.errorMessage > li").eachText()).containsExactly("This patient\u2019s issues, or the issues you "
                + "can choose from, have changed since you opened this page. Nothing was saved. Go back to the notes, save your "
                + "note and open it again to see the current issues, then repeat the change if it is still needed.");
        assertThat(html.select(CHOICE)).isEmpty();
        assertThat(html.select("input[type=submit][value='back to notes']")).hasSize(1);
        assertThat(editor.getIssueCheckList().getFirst().getIssue().getIssue_id()).isEqualTo(41L);
    }

    @Test
    void shouldAskForAnotherSearch_whenTheTickedIssueIsNotInTheLastResults() throws Exception {
        CaseManagementEntryFormBean editor = editorWithIssue(5101L);
        Document firstTab = searchForAnotherDiagnosis(editor, 61L, 62L);
        searchForAnotherDiagnosis(editor, 63L);

        JspRenderServer.RenderedPage page = tickAndSubmit(firstTab, firstTab.select(CHOICE).eq(0), editor);

        assertThat(page.status()).isEqualTo(409);
        Document html = page.document();
        assertThat(html.select("ul.errorMessage > li").eachText()).containsExactly("The list you chose from is no longer "
                + "valid: another search has replaced it, or the note was opened again. Nothing was saved. Please search again.");
        assertThat(html.select("table")).isEmpty();
        assertThat(html.select(CHOICE)).isEmpty();
        // The next search is still for the diagnosis that the user wants to change.
        assertThat(html.select("form input[name=searString]")).hasSize(1);
        assertThat(html.select("form input[name=changeDiagnosisIssueId]").eachAttr("value")).containsExactly("5101:41");
        assertThat(html.select("form input[name=change_diagnosis]").eachAttr("value")).containsExactly("true");
        verify(CASES, never()).changeDiagnosis(any(), any());
    }

    @Test
    void shouldShowTheResultsAgain_whenNothingIsChosen() throws Exception {
        CaseManagementEntryFormBean editor = editorWithIssue(5101L);
        Document results = searchForAnotherDiagnosis(editor, 61L, 62L);

        JspRenderServer.RenderedPage page = tickAndSubmit(results, new Elements(), editor);

        assertThat(page.status()).isEqualTo(400);
        Document html = page.document();
        assertThat(html.select("ul.errorMessage > li").eachText()).containsExactly("No issue is selected. Nothing was saved. "
                + "Select an issue in the list, or go back to the notes.");
        assertThat(html.select("input[type=radio][name=issueId]").eachAttr("value")).containsExactly("61", "62");
        assertThat(html.select("form input[name=changeDiagnosisIssueId]").eachAttr("value")).containsExactly("5101:41");
        verify(CASES, never()).changeDiagnosis(any(), any());
    }

    @Test
    void shouldShowTheResultsAsText_onTheSearchPage() throws Exception {
        CheckIssueBoxBean found = replacement(61L, "FAKE <i>code</i>", HOSTILE_DESCRIPTION);
        found.getIssue().setRole("FAKE <u>role</u>");
        Document html = server.request(ISSUE_SEARCH)
                .parameter("demographicNo", PATIENT)
                .render(request -> {
                    signIn(request);
                    request.setAttribute("showList", "true");
                    CheckIssueBoxBean[] results = new CheckIssueBoxBean[] {found};
                    request.setAttribute("newIssueCheckList", results);
                    request.setAttribute("page", IssueSearchViewModel.assemble(request, results));
                })
                .assertOk()
                .document();

        assertThat(html.select("table tr:not(.title) td").eachText())
                .containsExactly("Local", "FAKE <i>code</i>", HOSTILE_DESCRIPTION, "FAKE <u>role</u>");
        assertThat(html.select("table i, table u, table img")).isEmpty();
    }

    @Test
    void shouldEncodeAHostileIssueId_onTheChangeDiagnosisSearchPage() throws Exception {
        String hostile = "5101\"><b id=injected>FAKE</b>";
        Document html = server.request(ISSUE_SEARCH)
                .parameter("demographicNo", PATIENT)
                .render(request -> {
                    signIn(request);
                    request.setAttribute("change_diagnosis", Boolean.TRUE);
                    request.setAttribute("changeDiagnosisIssueId", hostile);
                    request.setAttribute("page", IssueSearchViewModel.assemble(request, null));
                })
                .assertOk()
                .document();

        assertThat(html.selectFirst("input[name=changeDiagnosisIssueId]").val()).isEqualTo(hostile);
        assertThat(html.getElementById("injected")).isNull();
    }

    /** The editor of a chart window, which all its tabs share, with one issue of the patient. */
    private static CaseManagementEntryFormBean editorWithIssue(long caseIssueId) {
        CheckBoxBean row = issue(caseIssueId, 41L, "FAKE Asthma", "local", false, false);
        row.getIssue().setDemographic_no(Integer.valueOf(PATIENT));
        CaseManagementEntryFormBean editor = new CaseManagementEntryFormBean();
        editor.setIssueCheckList(new ArrayList<>(List.of(row)));
        reset(CASES);
        when(CASES.canWriteIssue(any(), any(), any())).thenReturn(true);
        when(PATIENT_ISSUES.findById(caseIssueId)).thenReturn(row.getIssue());
        when(CASES.changeDiagnosis(any(), any())).thenAnswer(call -> {
            CaseManagementIssue changed = new CaseManagementIssue();
            changed.setIssue(CASES.getIssue(call.getArgument(1).toString()));
            return changed;
        });
        return editor;
    }

    /** A search on the Change page of the chart window, in whichever tab. */
    private static Document searchForAnotherDiagnosis(CaseManagementEntryFormBean editor, Long... found) throws Exception {
        List<Issue> issues = Stream.of(found).map(id -> replacement(id, "FAKE-R" + id, "FAKE diagnosis " + id).getIssue()).toList();
        issues.forEach(issue -> when(CASES.getIssue(issue.getId().toString())).thenReturn(issue));
        when(CASES.searchIssues(PROVIDER, PROGRAM, "FAKE diagnosis")).thenReturn(issues);
        return server.open("/CaseManagementEntryIssueSearch").post()
                .parameter("demographicNo", PATIENT)
                .parameter("providerNo", PROVIDER)
                .parameter("searString", "FAKE diagnosis")
                .parameter("change_diagnosis", "true")
                .parameter("changeDiagnosisIssueId", "5101:41")
                .render(request -> openEditor(request, editor))
                .assertOk()
                .document();
    }

    /** What a browser sends when the user chooses these results of the page and presses "add checked issue". */
    private static JspRenderServer.RenderedPage tickAndSubmit(Document page, Elements boxes,
            CaseManagementEntryFormBean editor) throws Exception {
        boxes.attr("checked", "checked");
        String address = page.selectFirst("input[name=submit_add_issue]").attr("data-address");
        assertThat(address).isEqualTo(JspRenderServer.CONTEXT_PATH + "/CaseManagementEntryChangeDiagnosisSave");
        JspRenderServer.Request submit = server.open(address.substring(JspRenderServer.CONTEXT_PATH.length())).post();
        ((FormElement) page.selectFirst("form")).formData().forEach(field -> submit.parameter(field.key(), field.value()));
        return submit.render(request -> openEditor(request, editor));
    }

    private static void openEditor(HttpServletRequest request, CaseManagementEntryFormBean editor) {
        signInToChart(request);
        request.getSession().setAttribute(ChartProgramContext.class.getName() + "." + PATIENT, PROGRAM);
        request.getSession().setAttribute(FORM_KEY, editor);
    }

    private static Element classicEditor() throws Exception {
        return renderClassicEditor().document().getElementById("caseManagementEntryForm");
    }

    /** {@code CaseManagementEntry?from=casemgmt}, as the chart's classic editor popup opens it. */
    private static JspRenderServer.RenderedPage renderClassicEditor() throws Exception {
        return server.request(CLASSIC_EDITOR)
                .parameter("from", "casemgmt")
                .parameter("demographicNo", PATIENT)
                .parameter("providerNo", PROVIDER)
                .render(ChartIssueIdentityJspIntegrationTest::openClassicEditor)
                .assertOk();
    }

    /** The session and request state CaseManagementEntryController.edit() leaves before its view result. */
    private static void openClassicEditor(HttpServletRequest request) {
        signInToChart(request);
        CaseManagementEntryFormBean form = new CaseManagementEntryFormBean();
        List<CheckBoxBean> checklist = new ArrayList<>();
        checklist.add(issue(5101L, 41L, "FAKE Asthma", "local", false, false));
        checklist.add(issue(5102L, 42L, "FAKE Resolved issue", "local", true, false));
        checklist.add(issue(5103L, 43L, HOSTILE_DESCRIPTION, "local", false, true));
        checklist.add(issue(5104L, 44L, "FAKE Community issue", "community", false, false));
        form.setIssueCheckList(checklist);
        request.getSession().setAttribute(FORM_KEY, form);
        request.setAttribute("change_flag", "false");
        request.setAttribute("from", "casemgmt");
        request.setAttribute("demoName", "FAKE, Patient");
        request.setAttribute("demoAge", "40");
        request.setAttribute("demoDOB", "1986-01-01");
        request.setAttribute("newNote", "true");
        request.setAttribute("issueStatusChanged", "false");
        request.setAttribute("noteId", "0");
        request.setAttribute("billing_url", JspRenderServer.CONTEXT_PATH
                + "/billing?billRegion=ON&demographic_no=" + PATIENT + "&bNewForm=1&status=t");
        // Retained in case a tag or helper checks the root web application context attribute.
        WebApplicationContext web = mock(WebApplicationContext.class);
        when(web.getBean(CaseManagementManager.class)).thenReturn(mock(CaseManagementManager.class));
        request.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, web);
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        request.setAttribute("page", CaseManagementEntryViewModel.assemble(request, login, selectedRoles, null));
        request.setAttribute(NoteIssueListViewModel.ATTRIBUTE,
                NoteIssueListViewModel.assemble(request, login, form, SYSTEM_PREFS, PROGRAM_DAO, null));
    }

    private static void publishChartNotesModel(HttpServletRequest request) {
        request.setAttribute("page", ChartNotesViewModel.assemble(
                request, LoggedInInfo.getLoggedInInfoFromSession(request), PATIENT, null,
                DEMOGRAPHICS, PROGRAM_MANAGER_2, CALCULATORS, PREFERENCES, SYSTEM_PREFS));
    }

    private static CheckBoxBean issue(long caseIssueId, long issueId, String description, String location,
            boolean resolved, boolean used) {
        Issue catalog = new Issue();
        catalog.setId(issueId);
        catalog.setCode("FAKE-" + issueId);
        catalog.setDescription(description);
        catalog.setRole("doctor");
        CaseManagementIssue patientIssue = new CaseManagementIssue();
        patientIssue.setId(caseIssueId);
        patientIssue.setIssue_id(issueId);
        patientIssue.setIssue(catalog);
        IssueDisplay display = new IssueDisplay();
        display.setDescription(description);
        display.setLocation(location);
        display.setAcute("chronic");
        display.setCertain("certain");
        display.setMajor("not major");
        display.setResolved(resolved ? "resolved" : "unresolved");
        display.setRole("doctor");
        display.setWriteAccess(true);
        CheckBoxBean bean = new CheckBoxBean();
        bean.setIssue(patientIssue);
        bean.setIssueDisplay(display);
        bean.setUsed(used);
        return bean;
    }

    private static CheckIssueBoxBean replacement(long issueId, String code, String description) {
        Issue catalog = new Issue();
        catalog.setId(issueId);
        catalog.setCode(code);
        catalog.setDescription(description);
        catalog.setRole("doctor");
        CheckIssueBoxBean bean = new CheckIssueBoxBean();
        bean.setIssue(catalog);
        return bean;
    }

    private static Elements checklistBoxes(Element form) {
        return form.select("input[type=checkbox][name~=^issueCheckList\\[\\d+\\]\\.checked$]");
    }

    /** The checklist table row whose checkbox has the given server index. */
    private static Element row(Element form, int index) {
        return form.getElementById("issue-check-" + index).closest("tr");
    }

    private static void assertLabelled(Element form, int index, String description) {
        Element box = form.getElementById("issue-check-" + index);
        assertThat(box.attr("name")).isEqualTo("issueCheckList[" + index + "].checked");
        Elements labels = form.select("label[for=issue-check-" + index + "]");
        assertThat(labels).hasSize(1);
        assertThat(labels.first().text()).isEqualTo(description);
        assertThat(labels.first().children()).isEmpty();
    }

    private static void assertSubmits(Element button, String persistedIssueId, String address) {
        assertThat(button.attr("type")).isEqualTo("submit");
        assertThat(button.val()).isEqualTo(persistedIssueId);
        assertThat(button.attr("formaction")).isEqualTo(JspRenderServer.CONTEXT_PATH + address);
    }

    private static void signIn(HttpServletRequest request) {
        HttpSession session = request.getSession();
        session.setAttribute("userrole", "doctor");
        session.setAttribute("user", PROVIDER);
    }

    /** The chart session ChartNotes.jsp reads: the role, and the login's LoggedInInfo with no facility. */
    private static void signInToChart(HttpServletRequest request) {
        signIn(request);
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider(PROVIDER));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
    }
}
