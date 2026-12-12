/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The action template of the OSCAR 19 "Rourke Baby Record" eForm, exactly as the form carries it.
 *
 * <p>On Sign &amp; Save the form copies its family-history and risk-factor boxes into two hidden
 * fields and the template files each as a chart note under the matching CPP issue; a third section
 * raises a tickler for the Nipissing screen when the form names an assignee. The template spells
 * its sections in lower case ({@code <familyhistory>}, {@code <riskfactors>}) where CARLOS names
 * them {@code FamilyHistory} and {@code RiskFactors}; these tests pin that the lower-case spelling
 * is read, so the notes a clinician expects in the chart are written.</p>
 */
@Tag("unit")
@Tag("eform")
@DisplayName("eForm template of the Rourke Baby Record")
class EFormUtilTemplateRourkeUnitTest extends CarlosUnitTestBase {

    /** The template block at the foot of Rourke-Baby-Record_April15_2016.html (release/rbr2014.zip). */
    private static final String ROURKE_TEMPLATE = """
            <!--
            <template>
            \t<tickler>
            \t\t<taskAssignedTo>$t{tickler_assignee_ndds}</taskAssignedTo>
            \t\t<tickMsg>Complete "Nipissing District Development Screen" form for $t{baby_name}</tickMsg>
            \t</tickler>

            \t<familyhistory>$t{familyHistoryUpload}</familyhistory>
            \t<riskfactors>$t{riskFactorsUpload}</riskfactors>
            </template>
            -->
            """;

    private static final String SUBMITTER = "111";
    // Held as numbers and passed as the strings the template code takes, so no assertion parses them.
    private static final int PATIENT_NO = 7;
    private static final String PATIENT = Integer.toString(PATIENT_NO);
    private static final long FORM_DATA_NO = 5L;
    private static final String FORM_DATA_ID = Long.toString(FORM_DATA_NO);
    private static final long FAMILY_HISTORY_ISSUE = 71L;
    private static final long RISK_FACTORS_ISSUE = 72L;

    private CaseManagementManager caseManagement;
    private CaseManagementNoteLinkDAO noteLinks;
    private TicklerDao ticklers;
    private ProviderDao providers;
    private ProgramManager2 programs;
    private final LoggedInInfo login = mock(LoggedInInfo.class);

    @BeforeEach
    void registerChartBeans() {
        caseManagement = createAndRegisterMock(CaseManagementManager.class);
        noteLinks = createAndRegisterMock(CaseManagementNoteLinkDAO.class);
        ticklers = createAndRegisterMock(TicklerDao.class);
        providers = createAndRegisterMock(ProviderDao.class);
        programs = createAndRegisterMock(ProgramManager2.class);

        SecRole doctor = mock(SecRole.class);
        when(doctor.getId()).thenReturn(1);
        when(createAndRegisterMock(SecRoleDao.class).findByName("doctor")).thenReturn(doctor);

        when(caseManagement.getIssueInfoByCode("FamHistory")).thenReturn(issue(FAMILY_HISTORY_ISSUE));
        when(caseManagement.getIssueInfoByCode("RiskFactors")).thenReturn(issue(RISK_FACTORS_ISSUE));
        // A saved note gets its id from the database; the note link needs one.
        doAnswer(saved -> {
            saved.<CaseManagementNote>getArgument(0).setId(900L);
            return null;
        }).when(caseManagement).saveNoteSimple(any(CaseManagementNote.class));

        when(login.getLoggedInProviderNo()).thenReturn(SUBMITTER);
    }

    private static Issue issue(long id) {
        Issue issue = new Issue();
        issue.setId(id);
        issue.setType("system");
        return issue;
    }

    /** Signs and saves the Rourke with the given posted fields. */
    private void signAndSave(Map<String, String> fields) {
        EForm eForm = new EForm();
        eForm.setFormName("Rourke Baby Record");
        eForm.setDemographicNo(PATIENT);
        eForm.setProviderNo(SUBMITTER);
        eForm.setFormDate("2026-12-09");
        eForm.setFormHtml("<html><body><form name=\"formRourke\"></form></body></html>\n\n" + ROURKE_TEMPLATE);

        EFormUtil.writeEformTemplate(login, new ArrayList<>(fields.keySet()), new ArrayList<>(fields.values()),
                eForm, FORM_DATA_ID, "10016", "/carlos");
    }

    private static Map<String, String> fields(String familyHistory, String riskFactors, String ticklerAssignee) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("baby_name", "FAKE-Baby, Test");
        fields.put("familyHistoryUpload", familyHistory);
        fields.put("riskFactorsUpload", riskFactors);
        fields.put("tickler_assignee_ndds", ticklerAssignee);
        return fields;
    }

    private List<CaseManagementNote> savedNotes(int expected) {
        ArgumentCaptor<CaseManagementNote> notes = ArgumentCaptor.forClass(CaseManagementNote.class);
        verify(caseManagement, times(expected)).saveNoteSimple(notes.capture());
        return notes.getAllValues();
    }

    private static long onlyIssueOf(CaseManagementNote note) {
        assertThat(note.getIssues()).hasSize(1);
        return note.getIssues().iterator().next().getIssue_id();
    }

    @Test
    @DisplayName("should file the family history and the risk factors as chart notes under their CPP issues")
    void shouldFileFamilyHistoryAndRiskFactorNotes_whenBothBoxesAreFilled() {
        signAndSave(fields("Mother: asthma", "Second-hand smoke", ""));

        List<CaseManagementNote> notes = savedNotes(2);
        CaseManagementNote familyHistory = notes.get(0);
        assertThat(familyHistory.getNote()).isEqualTo("Mother: asthma");
        assertThat(onlyIssueOf(familyHistory)).isEqualTo(FAMILY_HISTORY_ISSUE);
        assertThat(familyHistory.getDemographic_no()).isEqualTo(PATIENT);
        assertThat(familyHistory.getProviderNo()).isEqualTo(SUBMITTER);
        assertThat(familyHistory.isSigned()).isTrue();

        CaseManagementNote riskFactors = notes.get(1);
        assertThat(riskFactors.getNote()).isEqualTo("Second-hand smoke");
        assertThat(onlyIssueOf(riskFactors)).isEqualTo(RISK_FACTORS_ISSUE);

        // Each note is tied back to the saved form it came from.
        ArgumentCaptor<CaseManagementNoteLink> links = ArgumentCaptor.forClass(CaseManagementNoteLink.class);
        verify(noteLinks, times(2)).save(links.capture());
        assertThat(links.getAllValues()).allSatisfy(link -> {
            assertThat(link.getTableName()).isEqualTo(CaseManagementNoteLink.EFORMDATA);
            assertThat(link.getTableId()).isEqualTo(FORM_DATA_NO);
            assertThat(link.getNoteId()).isEqualTo(900L);
        });
    }

    @Test
    @DisplayName("should file only the box that was filled")
    void shouldFileOnlyRiskFactorNote_whenFamilyHistoryIsBlank() {
        signAndSave(fields("  ", "Second-hand smoke", ""));

        List<CaseManagementNote> notes = savedNotes(1);
        assertThat(notes.get(0).getNote()).isEqualTo("Second-hand smoke");
        assertThat(onlyIssueOf(notes.get(0))).isEqualTo(RISK_FACTORS_ISSUE);
    }

    @Test
    @DisplayName("should write nothing to the chart when a draft leaves both upload fields empty")
    void shouldWriteNothing_whenUploadFieldsAreEmpty() {
        signAndSave(fields("", "", ""));

        verify(caseManagement, never()).saveNoteSimple(any());
        verify(noteLinks, never()).save(any(CaseManagementNoteLink.class));
        verify(ticklers, never()).persist(any());
    }

    @Test
    void shouldRequireTicklerWriteAndPersistTheValidatedAssignee_whenFilingRestActions() {
        var security = createAndRegisterMock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        var form = new EForm();
        form.setDemographicNo(PATIENT);
        form.setProviderNo(SUBMITTER);
        Runnable file = () -> EFormUtil.writeInstanceTemplate(login, new ArrayList<>(List.of("owner", "body")),
                new ArrayList<>(List.of(" 222 ", " Keep this wording ")), form, FORM_DATA_ID, null, "/carlos",
                "<tickler><taskAssignedTo>$t{owner}</taskAssignedTo><tickMsg>$t{body}</tickMsg></tickler>");
        org.assertj.core.api.Assertions.assertThatThrownBy(file::run).isInstanceOf(SecurityException.class);
        verify(ticklers, never()).persist(any());
        when(security.hasPrivilege(login, "_tickler", "w", PATIENT_NO)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, PATIENT_NO)).thenReturn(true);
        when(providers.getProvider("222")).thenReturn(new Provider());
        file.run();
        var filed = ArgumentCaptor.forClass(Tickler.class);
        verify(ticklers).persist(filed.capture());
        assertThat(filed.getValue().getTaskAssignedTo()).isEqualTo("222");
        assertThat(filed.getValue().getMessage()).isEqualTo(" Keep this wording ");
    }

    @Test
    @DisplayName("should raise the Nipissing tickler for the assignee the form names")
    void shouldRaiseNipissingTickler_whenFormNamesAKnownAssignee() {
        when(providers.getProvider("222")).thenReturn(new Provider());
        ProgramProvider program = mock(ProgramProvider.class);
        when(program.getProgramId()).thenReturn(10016L);
        when(programs.getCurrentProgramInDomain(login, SUBMITTER)).thenReturn(program);

        signAndSave(fields("", "", "222"));

        ArgumentCaptor<Tickler> raised = ArgumentCaptor.forClass(Tickler.class);
        verify(ticklers).persist(raised.capture());
        Tickler tickler = raised.getValue();
        assertThat(tickler.getTaskAssignedTo()).isEqualTo("222");
        assertThat(tickler.getMessage())
                .isEqualTo("Complete \"Nipissing District Development Screen\" form for FAKE-Baby, Test");
        assertThat(tickler.getDemographicNo()).isEqualTo(PATIENT_NO);
        assertThat(tickler.getCreator()).isEqualTo(SUBMITTER);
        assertThat(tickler.getProgramId()).isEqualTo(10016);
    }

    @Test
    @DisplayName("should raise no tickler when the assignee is not a provider here")
    void shouldRaiseNoTickler_whenAssigneeIsUnknown() {
        when(providers.getProvider("404")).thenReturn(null);

        signAndSave(fields("", "", "404"));

        verify(ticklers, never()).persist(any());
    }
}
