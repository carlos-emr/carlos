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
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramAccess;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.utility.ProgramAccessCache;
import io.github.carlos_emr.carlos.PMmodule.utility.RoleCache;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.*;
import io.github.carlos_emr.carlos.casemgmt.model.*;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManagerImpl;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementTmpSaveDao;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDao;
import io.github.carlos_emr.carlos.commn.dao.GroupNoteDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.HashAuditDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.services.security.RolesManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;

import java.io.IOException;
import java.sql.Clob;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

/**
 * Drives the real compact action into a proxied manager and real note/issue/draft DAOs.
 * Service calls commit or roll back themselves; no surrounding test transaction hides partial writes.
 *
 * @since 2026-10-24
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CaseManagementCompactSaveTransactionIntegrationTest extends CaseManagementNoteDaoBaseIntegrationTest {
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired @Qualifier("CaseManagementNoteExtDAO") private CaseManagementNoteExtDAO extensions;
    @Autowired @Qualifier("CaseManagementNoteLinkDAO") private CaseManagementNoteLinkDAO links;
    @Autowired @Qualifier("CaseManagementTmpSaveDao") private CaseManagementTmpSaveDao drafts;
    @Autowired @Qualifier("CaseManagementCPPDAO") private CaseManagementCPPDAO cpps;
    @Autowired private HashAuditDao hashes;
    @Autowired private CasemgmtNoteLockDao storedLocks;

    private final List<Integer> draftIds = new ArrayList<>();
    private final List<Long> ownedLockIds = new ArrayList<>();
    private final Set<Long> attemptedNoteIds = new HashSet<>();
    private String marker;
    private boolean createdProvider;
    private String ownedProviderName;
    private String submittedText;
    private Long lookupId;
    private Long pendingLookupId;
    private Long originalId;
    private Long caseIssueId;
    private CaseManagementNote original;
    private CaseManagementEntryFormBean form;
    private CaseManagementEntry2Action action;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private CaseManagementManagerImpl target;
    private CaseManagementManager manager;
    private CasemgmtNoteLockDao locks;
    private CasemgmtNoteLock lock;
    private ProgramManager programs;
    private AdmissionManager admissions;
    private DemographicDao patients;
    private SecurityInfoManager security;
    private LoggedInInfo login;
    private MockedStatic<SpringUtils> beans;
    private MockedStatic<CarlosProperties> configuration;
    private CarlosProperties properties;
    private MockedStatic<RoleCache> roles;
    private MockedStatic<ProgramAccessCache> access;
    private final Map<String, ProgramAccess> readGrants = new HashMap<>();

    @BeforeEach
    void prepareChartAndIndependentDrafts() {
        marker = "compact-" + UUID.randomUUID();
        submittedText = marker + " revised\n<literal>& unchanged";
        createdProvider = false;
        ownedProviderName = "CMP" + UUID.randomUUID().toString().substring(0, 12);
        Provider author = tx().execute(status -> {
            Provider existing = entityManager.find(Provider.class, "999998");
            if (existing == null) {
                existing = new Provider("999998", ownedProviderName, "doctor", "M", "GP", "Compact");
                existing.setStatus("1");
                entityManager.persist(existing);
                entityManager.flush();
                createdProvider = true;
                entityManager.clear();
                existing = entityManager.find(Provider.class, "999998");
            }
            return existing;
        });
        original = tx().execute(status -> {
            Issue lookup = new Issue();
            lookup.setCode("CMP" + UUID.randomUUID().toString().substring(0, 8));
            lookup.setDescription("Compact transaction issue");
            lookup.setRole("doctor");
            lookup.setType("system");
            issueDAO.saveIssue(lookup);
            lookupId = lookup.getId();
            CaseManagementIssue issue = new CaseManagementIssue();
            issue.setDemographic_no(1);
            issue.setIssue_id(lookupId);
            issue.setIssue(lookup);
            issue.setProgram_id(8);
            issue.setType("doctor");
            issue.setUpdate_date(new Date(1_700_000_000_000L));
            entityManager.persist(issue);
            caseIssueId = issue.getId();
            CaseManagementNote source = newNoteFixture();
            source.setDemographic_no("1");
            source.setProviderNo("999998");
            source.setProgram_no("8");
            source.setReporter_program_team("83");
            source.setReporter_caisi_role("801");
            source.setUuid(UUID.randomUUID().toString());
            source.setEncounter_type("office");
            source.setNote(marker + " original");
            source.setHistory("Original compact history");
            source.setRevision("1"); // The database Formula also counts this sole UUID row as revision 1.
            source.setObservation_date(new Date(1_700_000_000_000L));
            source.getIssues().add(issue);
            caseManagementNoteDAO.saveNote(source);
            originalId = source.getId();
            seedDraft("999998", 1, 7, "Originating draft");
            seedDraft("999998", 1, 8, "Other program draft");
            seedDraft("999998", 1, 0, "Global chart draft");
            seedDraft("999997", 1, 7, "Another provider draft");
            seedDraft("999998", 2, 7, "Another patient draft");
            CaseManagementNote selected = source.copyForRevision();
            selected.setId(source.getId());
            selected.setRevision("1");
            return selected;
        });
        target = spy(new CaseManagementManagerImpl());
        target.setCaseManagementNoteDAO(caseManagementNoteDAO);
        target.setCaseManagementNoteExtDAO(extensions);
        target.setCaseManagementNoteLinkDAO(links);
        target.setCaseManagementIssueDAO(caseManagementIssueDAO);
        target.setIssueDAO(issueDAO);
        target.setCaseManagementTmpSaveDao(drafts);
        target.setCaseManagementCPPDAO(cpps);
        target.seteChartDao(mock(io.github.carlos_emr.carlos.commn.dao.EChartDao.class));
        ReflectionTestUtils.setField(target, "hashAuditDao", hashes);
        programs = mock(ProgramManager.class);
        admissions = mock(AdmissionManager.class);
        target.setAdmissionManager(admissions);
        ProgramProvider originRole = membership(701L, "Origin nurse");
        ProgramProvider storedRole = membership(801L, "Stored doctor");
        when(programs.getProgramProvider("999998", "7")).thenReturn(originRole);
        when(programs.getProgramProvider("999998", "8")).thenReturn(storedRole);
        target.setProgramManager(programs);
        ProgramProviderDAO memberships = mock(ProgramProviderDAO.class);
        when(memberships.getProgramProviderByProviderProgramId("999998", 7L)).thenReturn(List.of(originRole));
        when(memberships.getProgramProviderByProviderProgramId("999998", 0L)).thenReturn(List.of(originRole));
        target.setProgramProviderDao(memberships);
        target.setProgramAccessDAO(mock(io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO.class));
        patients = mock(DemographicDao.class);
        when(patients.lockForMerge(1)).thenReturn(true);
        target.setDemographicDao(patients);
        var issueAccess = mock(io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO.class);
        var issueRoleAccess = mock(RoleProgramAccessDAO.class);
        when(issueRoleAccess.hasAccess(matches("write .+ issues"), anyLong())).thenReturn(true);
        target.setRoleProgramAccessDAO(issueRoleAccess);
        // Clinic charts authorize edited issue flags by the writer's clinic roles.
        SecUserRoleDao assignments = mock(SecUserRoleDao.class);
        SecUserRole assignment = new SecUserRole();
        assignment.setRoleName("doctor");
        assignment.setActive(true);
        when(assignments.getUserRoles("999998")).thenReturn(List.of(assignment));
        ReflectionTestUtils.setField(target, "secUserRoleDao", assignments);
        RolesManager clinicRoles = mock(RolesManager.class);
        when(clinicRoles.getRoles()).thenReturn(List.of(membership(801L, "doctor").getRole()));
        target.setRolesManager(clinicRoles);
        ProxyFactory proxy = new ProxyFactory(target);
        proxy.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
        manager = (CaseManagementManager) proxy.getProxy();
        properties = spy(CarlosProperties.getInstance());
        doReturn(true).when(properties).isProgramsEnabled();
        configuration = mockStatic(CarlosProperties.class, CALLS_REAL_METHODS);
        configuration.when(CarlosProperties::getInstance).thenReturn(properties);
        beans = mockStatic(SpringUtils.class, CALLS_REAL_METHODS);
        beans.when(() -> SpringUtils.getBean(ProgramManager.class)).thenReturn(programs);
        beans.when(() -> SpringUtils.getBean(AdmissionManager.class)).thenReturn(admissions);
        beans.when(() -> SpringUtils.getBean(ProgramProviderDAO.class)).thenReturn(memberships);
        beans.when(() -> SpringUtils.getBean(io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO.class)).thenReturn(issueAccess);
        beans.when(() -> SpringUtils.getBean(RoleProgramAccessDAO.class)).thenReturn(issueRoleAccess);
        roles = mockStatic(RoleCache.class);
        roles.when(() -> RoleCache.getRole(701L)).thenReturn(originRole.getRole());
        roles.when(() -> RoleCache.getRole(801L)).thenReturn(storedRole.getRole());
        access = mockStatic(ProgramAccessCache.class);
        ProgramAccess allowed = new ProgramAccess();
        allowed.setAllRoles(true);
        readGrants.put("read stored doctor notes", allowed);
        access.when(() -> ProgramAccessCache.getAccessMap(7L)).thenReturn(readGrants);

        action = mock(CaseManagementEntry2Action.class, CALLS_REAL_METHODS);
        request = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        response = new MockHttpServletResponse();
        action.request = request;
        action.response = response;
        action.caseManagementMgr = manager;
        ReflectionTestUtils.setField(action, "caseManagementIssueDao", caseManagementIssueDAO);
        ReflectionTestUtils.setField(action, "issueDao", issueDAO);
        ReflectionTestUtils.setField(action, "caseManagementNoteDao", caseManagementNoteDAO);
        request.setParameter("demographicNo", "1");
        request.setParameter("nId", originalId.toString());
        request.setParameter("noteTxt", submittedText);
        request.setParameter("obsDate", "14-Oct-2026 10:00");
        request.setParameter("numIssues", "1");
        request.setParameter("issue0", "on");
        request.setParameter("hourOfEncounterTime", "2");
        request.setParameter("minuteOfEncounterTime", "17");
        request.getSession().setAttribute("userrole", "doctor");
        ChartProgramContext.remember(request, "7");
        login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("999998");
        when(login.getLoggedInProvider()).thenReturn(author);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(login, "_eChart", "w", "1")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "w", "1")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(login, 1)).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.issues", "w", "1")).thenReturn(true);
        when(security.hasPrivilege(login, "_demographic", "r", "1")).thenReturn(true);
        ReflectionTestUtils.setField(target, "securityInfoManager", security);
        ReflectionTestUtils.setField(action, "securityInfoManager", security);
        locks = mock(CasemgmtNoteLockDao.class);
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", locks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", locks);
        when(locks.lockOwnedNote(any(), any(), any(), any(), any())).thenReturn(true);
        lock = new CasemgmtNoteLock();
        lock.setId(10L);
        lock.setNoteId(originalId);
        lock.setDemographicNo(1);
        lock.setProviderNo("999998");
        lock.setSessionId(request.getSession().getId());
        lock.setLockAcquired(new java.util.Date());
        when(locks.find(10L)).thenReturn(lock);
        request.getSession().setAttribute("casemgmtNoteLock1", lock);
        form = new CaseManagementEntryFormBean();
        form.setCaseNote(original);
        CaseManagementIssue staged = tx().execute(status -> {
            CaseManagementIssue stored = entityManager.find(CaseManagementIssue.class, caseIssueId);
            CaseManagementIssue copy = new CaseManagementIssue(stored);
            copy.setId(stored.getId());
            copy.setProgram_id(stored.getProgram_id());
            copy.setNotes(new HashSet<>());
            return copy;
        });
        CheckBoxBean checkbox = new CheckBoxBean();
        checkbox.setIssue(staged);
        staged.setResolved(true); // Simulate an edit after the original values were rendered.
        checkbox.setChecked("off");
        form.setIssueCheckList(new ArrayList<>(List.of(checkbox)));
        request.setParameter("renderedIssueIdentity", "", renderedIdentity(checkbox));
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "1"), form);
        WebApplicationContext spring = mock(WebApplicationContext.class);
        when(spring.getBean(AdmissionManager.class)).thenReturn(admissions);
        doReturn(spring).when(action).getSpringContext();
        Admission admission = new Admission();
        admission.setTeamId(73);
        when(admissions.getAdmission("7", 1)).thenReturn(admission);
        Admission storedAdmission = new Admission();
        storedAdmission.setTeamId(83);
        when(admissions.getAdmission("8", 1)).thenReturn(storedAdmission);
    }

    @AfterEach
    void removeOnlyOwnedFixtures() {
        if (configuration != null) configuration.close();
        if (access != null) access.close();
        if (roles != null) roles.close();
        if (beans != null) beans.close();
        tx().executeWithoutResult(status -> {
            if (!ownedLockIds.isEmpty()) entityManager.createQuery("delete CasemgmtNoteLock l where l.id in :ids")
                    .setParameter("ids", ownedLockIds).executeUpdate();
            for (Long id : attemptedNoteIds) entityManager.createQuery("delete HashAudit h where h.type='enc' and h.id2=:id")
                    .setParameter("id", id.toString()).executeUpdate();
            if (!draftIds.isEmpty()) entityManager.createQuery("delete CaseManagementTmpSave d where d.id in :ids")
                    .setParameter("ids", draftIds).executeUpdate();
            List<CaseManagementNote> notes = entityManager.createQuery("from CaseManagementNote n where n.note like :marker", CaseManagementNote.class)
                    .setParameter("marker", marker + "%").getResultList();
            for (CaseManagementNote note : notes) {
                entityManager.createQuery("delete HashAudit h where h.type = 'enc' and h.id2 = :id")
                        .setParameter("id", note.getId().toString()).executeUpdate();
                entityManager.createQuery("delete GroupNoteLink l where l.noteId = :id")
                        .setParameter("id", note.getId().intValue()).executeUpdate();
                entityManager.remove(note);
            }
            entityManager.flush();
            if (pendingLookupId != null) {
                // Include any duplicate of the original diagnosis if a stale-save assertion fails.
                for (CaseManagementIssue issue : entityManager.createQuery(
                        "from CaseManagementIssue i where i.issue_id in :lookups", CaseManagementIssue.class)
                        .setParameter("lookups", List.of(lookupId, pendingLookupId)).getResultList()) {
                    entityManager.remove(issue);
                }
            }
            if (caseIssueId != null) {
                CaseManagementIssue remaining = entityManager.find(CaseManagementIssue.class, caseIssueId);
                if (remaining != null) entityManager.remove(remaining);
            }
            entityManager.flush();
            // Staged saves read the catalogue through IssueDAO. Evict these synthetic
            // entries when deleting them so a later schema can reuse their IDs safely.
            if (pendingLookupId != null) issueDAO.delete(pendingLookupId);
            if (lookupId != null) issueDAO.delete(lookupId);
            entityManager.flush();
            if (createdProvider) {
                Provider owned = entityManager.find(Provider.class, "999998");
                assertThat(owned).isNotNull();
                assertThat(owned.getLastName()).isEqualTo(ownedProviderName);
                assertThat(owned.getFirstName()).isEqualTo("Compact");
                entityManager.remove(owned);
            }
        });
    }

    @ParameterizedTest
    @CsvSource({"true,false,false", "true,false,true", "true,true,false", "true,true,true",
            "false,false,false", "false,false,true", "false,true,false", "false,true,true"})
    void shouldCommitSharedCompactRevision_withoutMovingItsProgramOrTeam(boolean memberOfStoredProgram, boolean signed, boolean legacy) throws Exception {
        if (!memberOfStoredProgram) when(programs.getProgramProvider("999998", "8")).thenReturn(null);
        setSigned(signed);
        useOrigin(legacy);
        Snapshot before = snapshot();

        assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");

        assertSuccessfulCompactSave(before, memberOfStoredProgram ? "801" : "701", signed);
        assertThat(original.getNote()).isEqualTo(marker + " original");
        assertThat(original.getProgram_no()).isEqualTo("8");
    }

    /** The network can drop the answer to an autosave that the server stored. */
    @ParameterizedTest
    @CsvSource({"1,false", "2,false", "3,false", "1,true", "3,true"})
    void shouldLeaveNoDraftOfTheSavedNote_whenAnAutosaveAnswerWasLost(int lost, boolean fullSave) throws Exception {
        doReturn(false).when(properties).isProgramsEnabled();
        doReturn(false).when(properties).isFacilityFilteringEnabled();
        ChartProgramContext.remember(request, "0");
        access.when(() -> ProgramAccessCache.getAccessMap(0L)).thenReturn(readGrants);
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "1"), form);
        List<List<String>> otherDrafts = snapshot().drafts();
        request.setParameter("note_id", originalId.toString());
        request.setParameter("encounterDraftEditor", UUID.randomUUID().toString());
        request.setParameter("encounterDraftId", "");
        action.setCaseNote(new CaseManagementNote()); // execute() fills it from the session's form
        for (int turn = 1; turn <= 3; turn++) {
            request.setParameter("note", marker + " words typed by turn " + turn);
            action.autosave();
            assertThat(response.getStatus()).isEqualTo(200);
            String stored = response.getHeader("X-Carlos-Encounter-Draft-Id");
            draftIds.add(Integer.valueOf(stored));
            if (turn != lost) request.setParameter("encounterDraftId", stored);
        }
        assertThat(snapshot().drafts()).as("each autosave replaces the one before").hasSize(otherDrafts.size() + 1);

        if (fullSave) {
            prepareFullSave(submittedText);
            assertThat(action.save()).isEqualTo("view");
        } else {
            assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");
        }

        assertThat(snapshot().drafts()).isEqualTo(otherDrafts);
    }

    @ParameterizedTest
    @CsvSource(value = {"false,true", "true,true", "false,false", "true,false", "false,-", "true,-"}, nullValues = "-")
    void shouldMoveTheGroupLinksToTheNewRevision_onlyWhenTheUserChoseItForThisSave(boolean fullSave, String answer) throws Exception {
        shareTheNoteWithTwoCharts();
        // The user can no longer write in the second chart.
        when(security.isAllowedAccessToPatientRecord(login, 203)).thenReturn(false);
        if (answer != null) request.setParameter("replaceGroupNote", answer);

        if (fullSave) {
            prepareFullSave(submittedText);
            assertThat(action.save()).isEqualTo("view");
        } else {
            assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");
        }

        Long saved = form.getCaseNote().getId();
        assertThat(saved).isGreaterThan(originalId);
        assertThat(activeGroupLinks()).containsExactlyInAnyOrder(
                "202 shows " + ("true".equals(answer) ? saved : originalId), "203 shows " + originalId);
    }

    @Test
    void shouldStoreNeitherTheNoteNorANewLink_whenReplacingInAnotherChartFails() throws Exception {
        GroupNoteDao failing = shareTheNoteWithTwoCharts();
        doThrow(new IllegalStateException("FAKE link failure")).when(failing)
                .persist(argThat((GroupNoteLink link) -> link != null && link.getDemographicNo() == 203));
        request.setParameter("replaceGroupNote", "true");
        Snapshot before = snapshot();

        assertThatThrownBy(() -> action.ajaxsave()).hasStackTraceContaining("FAKE link failure");

        assertThat(snapshot()).isEqualTo(before);
        assertThat(activeGroupLinks()).containsExactlyInAnyOrder("202 shows " + originalId, "203 shows " + originalId);
    }

    /** Charts 202 and 203 show the note as it was before this save. */
    private GroupNoteDao shareTheNoteWithTwoCharts() {
        GroupNoteDaoImpl groups = spy(new GroupNoteDaoImpl());
        ReflectionTestUtils.setField(groups, "entityManager", entityManager);
        tx().executeWithoutResult(status -> {
            for (int patient : new int[]{202, 203}) {
                GroupNoteLink link = new GroupNoteLink();
                link.setNoteId(originalId.intValue());
                link.setDemographicNo(patient);
                link.setActive(true);
                entityManager.persist(link);
            }
        });
        for (String patient : List.of("202", "203")) {
            when(security.hasPrivilege(eq(login), anyString(), anyString(), eq(patient))).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(login, Integer.parseInt(patient))).thenReturn(true);
            doReturn(true).when(target).isClientInProgramDomain("999998", patient);
            doReturn(false).when(target).hasAccessRight(eq("note-read-only"), eq("access"), eq("999998"), eq(patient), anyString());
        }
        SystemPreferencesDao preferences = mock(SystemPreferencesDao.class);
        when(preferences.isReadBooleanPreference(SystemPreferences.CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(true);
        beans.when(() -> SpringUtils.getBean(GroupNoteDao.class)).thenReturn(groups);
        beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
        beans.when(() -> SpringUtils.getBean(CaseManagementManager.class)).thenReturn(manager);
        beans.when(() -> SpringUtils.getBean(SystemPreferencesDao.class)).thenReturn(preferences);
        return groups;
    }

    /** The active links to any revision of this test's note, as "chart shows revision". */
    private List<String> activeGroupLinks() {
        return tx().execute(status -> entityManager.createQuery("select l from GroupNoteLink l where l.active = true and l.noteId in"
                        + " (select n.id from CaseManagementNote n where n.note like :marker)", GroupNoteLink.class)
                .setParameter("marker", marker + "%").getResultList().stream()
                .map(link -> link.getDemographicNo() + " shows " + link.getNoteId()).toList());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReturn409WithoutIssueOrDraftWrites_whenTheSelectedRevisionBecameStale(boolean signed) throws Exception {
        setSigned(signed);
        tx().executeWithoutResult(status -> {
            CaseManagementNote concurrent = original.copyForRevision();
            concurrent.setNote(marker + " concurrent");
            caseManagementNoteDAO.saveNote(concurrent);
        });
        Snapshot before = snapshot();
        CheckBoxBean retained = form.getIssueCheckList().getFirst();

        assertThat(action.ajaxsave()).isNull();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(form.getIssueCheckList().getFirst()).isSameAs(retained);
        assertThat(retained.getChecked()).isEqualTo("off");
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
        verify(target, never()).saveAndUpdateCaseIssues(anyList());
    }

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void shouldRollBackIssueRevisionHashAndDeletedDrafts_thenRetryTheSameEditorAfterCleanupFailure(boolean signed, boolean legacyUuid) throws Exception {
        setSigned(signed);
        if (legacyUuid) {
            original.setUuid(null);
            tx().executeWithoutResult(status -> entityManager.createQuery("update CaseManagementNote n set n.uuid=null where n.id=:id")
                    .setParameter("id", originalId).executeUpdate());
        }
        Snapshot before = snapshot();
        CheckBoxBean retained = form.getIssueCheckList().getFirst();
        CaseManagementTmpSaveDao failing = mock(CaseManagementTmpSaveDao.class, delegatesTo(drafts));
        doAnswer(call -> {
            int removed = drafts.removeCaptured(call.getArgument(0));
            if (!raw("SELECT * FROM casemgmt_tmpsave WHERE provider_no='999998' AND demographic_no=1 AND program_id=7").isEmpty()) return removed;
            assertThat(entityManager.find(CaseManagementIssue.class, caseIssueId).isResolved()).isTrue();
            assertThat(entityManager.createQuery("select count(n) from CaseManagementNote n where n.note like :marker", Long.class)
                    .setParameter("marker", marker + "%").getSingleResult()).isEqualTo(2L);
            attemptedNoteIds.add(entityManager.createQuery("select max(n.id) from CaseManagementNote n where n.note like :marker", Long.class)
                    .setParameter("marker", marker + "%").getSingleResult());
            throw new IllegalStateException("Compact cleanup failed");
        }).when(failing).removeCaptured(anyInt());
        target.setCaseManagementTmpSaveDao(failing);

        assertThatThrownBy(() -> action.ajaxsave()).isInstanceOf(IllegalStateException.class).hasMessage("Compact cleanup failed");

        assertThat(snapshot()).isEqualTo(before);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(form.getIssueCheckList().getFirst()).isSameAs(retained);
        assertThat(original.getRevision()).isEqualTo("1");
        assertThat(original.getNote()).isEqualTo(marker + " original");
        for (Long id : attemptedNoteIds) {
            Long orphanHashes = tx().execute(status -> entityManager.createQuery(
                            "select count(h) from HashAudit h where h.type='enc' and h.id2=:id", Long.class)
                    .setParameter("id", id.toString()).getSingleResult());
            assertThat(orphanHashes).isZero();
        }
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
        target.setCaseManagementTmpSaveDao(drafts);

        assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");

        assertSuccessfulCompactSave(before, "801", signed);
    }

    @ParameterizedTest
    @ValueSource(strings = {"unselected", "foreign", "hidden"})
    void shouldRefuseForgedOrHiddenCompactReferences_withoutChangingClinicalOrEditorState(String boundary) throws Exception {
        if ("hidden".equals(boundary)) readGrants.clear();
        else {
            Long otherId = tx().execute(status -> {
                CaseManagementNote other = original.copyForRevision();
                other.setUuid(UUID.randomUUID().toString());
                other.setDemographic_no("foreign".equals(boundary) ? "2" : "1");
                other.setNote(marker + " " + boundary);
                caseManagementNoteDAO.saveNote(other);
                return other.getId();
            });
            request.setParameter("nId", otherId.toString());
        }
        Snapshot before = snapshot();

        assertThat(action.ajaxsave()).isNull();

        assertThat(response.getStatus()).isEqualTo("hidden".equals(boundary) ? 403 : 409);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(form.getIssueCheckList().getFirst().getChecked()).isEqualTo("off");
        verify(target, never()).saveCompactNoteRevision(any(), any(), anyList(), any());
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({"7,0", "7,01", "7,0.1", "0,0", "0,01", "0,0.1"})
    void shouldSaveANewCompactEditorInItsOriginProgram_forCanonicalClientIds(String origin, String id) throws Exception {
        if ("0".equals(origin)) {
            doReturn(false).when(properties).isProgramsEnabled();
            tx().executeWithoutResult(status -> entityManager.createQuery("""
                    update CaseManagementTmpSave draft set draft.noteId=0
                    where draft.id in :draftIds and draft.providerNo='999998' and draft.demographicNo=1 and draft.programId=0
                    """).setParameter("draftIds", draftIds).executeUpdate());
        }
        original.setId(null);
        lock.setNoteId(0L);
        request.setParameter("nId", id);
        ChartProgramContext.remember(request, origin);
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "1"), form);
        Snapshot before = snapshot();

        assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");

        assertThat(response.getStatus()).isEqualTo(200);
        CaseManagementNote saved = form.getCaseNote();
        assertThat(saved.getId()).isPositive();
        assertThat(saved.getProgram_no()).isEqualTo(origin);
        assertThat(saved.getReporter_program_team()).isEqualTo("0".equals(origin) ? "0" : "73");
        assertThat(saved.getReporter_caisi_role()).isEqualTo("0".equals(origin) ? "0" : "701");
        assertThat(saved.getNote()).isEqualTo(submittedText);
        assertThat(saved.getUuid()).isNotBlank();
        assertThat(saved.getUuid()).isNotEqualTo(tx().execute(status -> caseManagementNoteDAO.getNote(originalId).getUuid()));
        assertThat(snapshot().notes().getFirst()).isEqualTo(before.notes().getFirst());
        assertTimes(saved);
        tx().executeWithoutResult(status -> assertTimes(caseManagementNoteDAO.getNote(saved.getId())));
        assertThat(snapshot().identities()).isEqualTo(before.identities());
        String removed = marker + ("0".equals(origin) ? " Global chart draft" : " Originating draft");
        assertThat(snapshot().drafts()).containsExactlyElementsOf(before.drafts().stream().filter(row -> !row.contains(removed)).toList());
    }

    private void assertSuccessfulCompactSave(Snapshot before, String role, boolean sourceSigned) {
        assertThat(response.getStatus()).isEqualTo(200);
        CaseManagementNote saved = form.getCaseNote();
        assertThat(saved.getId()).isNotEqualTo(originalId);
        assertThat(saved.getProgram_no()).isEqualTo("8");
        assertThat(saved.getReporter_program_team()).isEqualTo("83");
        assertThat(saved.getReporter_caisi_role()).isEqualTo(role);
        assertThat(saved.getUuid()).isNotBlank();
        assertThat(saved.getRevision()).isEqualTo("2");
        assertThat(saved.getNote()).isEqualTo(submittedText);
        assertThat(saved.getHistory()).containsOnlyOnce("---------History Record---------").endsWith("Original compact history");
        assertThat(saved.isSigned()).isFalse();
        assertThat(saved.getSigning_provider_no()).isEmpty();
        Snapshot after = snapshot();
        assertThat(after.identities()).isEqualTo(before.identities());
        assertThat(after.drafts()).containsExactlyElementsOf(otherDrafts(before));
        assertThat(after.notes()).hasSize(2);
        if (original.getUuid() == null) {
            List<Integer> changed = java.util.stream.IntStream.range(0, before.notes().getFirst().size())
                    .filter(i -> !Objects.equals(before.notes().getFirst().get(i), after.notes().getFirst().get(i)))
                    .boxed().toList();
            assertThat(changed).singleElement().satisfies(i -> {
                assertThat(before.notes().getFirst().get(i)).isNull();
                assertThat(after.notes().getFirst().get(i)).isEqualTo(saved.getUuid());
            });
        } else assertThat(after.notes().getFirst()).isEqualTo(before.notes().getFirst());
        tx().executeWithoutResult(status -> {
            CaseManagementNote persisted = caseManagementNoteDAO.getNote(saved.getId());
            CaseManagementNote previous = caseManagementNoteDAO.getNote(originalId);
            assertThat(previous.getUuid()).isEqualTo(persisted.getUuid());
            assertThat(previous.isSigned()).isEqualTo(sourceSigned);
            assertThat(persisted.isSigned()).isFalse();
            assertThat(persisted.getSigning_provider_no()).isNullOrEmpty();
            assertThat(previous.getIssues()).extracting(CaseManagementIssue::getId).containsExactly(caseIssueId);
            assertThat(persisted.getProgram_no()).isEqualTo("8");
            assertThat(persisted.getReporter_program_team()).isEqualTo("83");
            assertThat(persisted.getReporter_caisi_role()).isEqualTo(role);
            assertThat(persisted.getNote()).isEqualTo(submittedText);
            assertThat(persisted.getRevision()).isEqualTo("2");
            assertTimes(persisted);
            assertThat(entityManager.find(CaseManagementIssue.class, caseIssueId).isResolved()).isTrue();
            assertThat(persisted.getIssues()).extracting(CaseManagementIssue::getId).containsExactly(caseIssueId);
            assertThat(entityManager.createQuery("select count(h) from HashAudit h where h.type='enc' and h.id2=:id", Long.class)
                    .setParameter("id", saved.getId().toString()).getSingleResult()).isZero();
        });
        assertThat(manager.filterNotes(login, "999998", List.of(saved), "7")).containsExactly(saved);
        assertThat(form.getIssueCheckList().getFirst().getChecked()).isEqualTo("on");
        assertThat(form.getIssueCheckList().getFirst().getIssue().getId()).isEqualTo(caseIssueId);
        verify(target, never()).getSignature(any(), any(), any(), any(), anyInt());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldClearExplicitlyBlankDurationsAndPreserveAbsentFields_withoutChangingTheHistoricalNote(boolean blank) throws Exception {
        tx().executeWithoutResult(status -> {
            CaseManagementNote stored = entityManager.find(CaseManagementNote.class, originalId);
            stored.setHourOfEncounterTime(5);
            stored.setMinuteOfEncounterTime(6);
        });
        original.setHourOfEncounterTime(5);
        original.setMinuteOfEncounterTime(6);
        for (String field : List.of("hourOfEncounterTime", "minuteOfEncounterTime")) {
            if (blank) request.setParameter(field, "");
            else request.removeParameter(field);
        }
        Snapshot before = snapshot();

        assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");

        assertThat(response.getStatus()).isEqualTo(200);
        CaseManagementNote saved = form.getCaseNote();
        assertDurations(saved, blank ? null : 5, blank ? null : 6);
        tx().executeWithoutResult(status -> assertDurations(caseManagementNoteDAO.getNote(saved.getId()),
                blank ? null : 5, blank ? null : 6));
        Snapshot after = snapshot();
        assertThat(after.notes().getFirst()).isEqualTo(before.notes().getFirst());
        assertThat(after.identities()).isEqualTo(before.identities());
        assertThat(after.drafts()).containsExactlyElementsOf(otherDrafts(before));
        assertDurations(original, 5, 6);
    }

    @ParameterizedTest
    @CsvSource({"hourOfEncounterTime,not-a-duration", "minuteOfEncounterTime,not-a-duration",
            "hourOfEncounterTime,' '", "minuteOfEncounterTime,' 2'"})
    void shouldRefuseMalformedDurationBeforeWrites_andKeepTheSelectedEditor(String field, String value) throws Exception {
        request.setParameter(field, value);
        Snapshot before = snapshot();

        assertThat(action.ajaxsave()).isNull();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(form.getIssueCheckList().getFirst().getChecked()).isEqualTo("off");
        verify(target, never()).saveCompactNoteRevision(any(), any(), anyList(), any());
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    private void assertTimes(CaseManagementNote note) {
        assertDurations(note, 2, 17);
    }

    @ParameterizedTest
    @CsvSource({"save,true", "save,false", "saveAndExit,true", "saveAndExit,false"})
    void shouldClearExplicitlyBlankFullSaveDurations_andPreserveAbsentFields(String operation, boolean blank) throws Exception {
        prepareFullSave(submittedText);
        seedFullSaveDurations();
        for (String field : List.of("hourOfEncounterTime", "minuteOfEncounterTime")) {
            if (blank) request.setParameter(field, "");
            else request.removeParameter(field);
        }
        Snapshot before = snapshot();

        assertThat("save".equals(operation) ? action.save() : action.saveAndExit())
                .isEqualTo("save".equals(operation) ? "view" : "windowClose");

        assertThat(response.getStatus()).isEqualTo(200);
        CaseManagementNote saved = form.getCaseNote();
        assertThat(saved.getNote()).isEqualTo(submittedText);
        assertThat(saved.getProgram_no()).isEqualTo("8");
        assertDurations(saved, blank ? null : 5, blank ? null : 6);
        tx().executeWithoutResult(status -> assertDurations(caseManagementNoteDAO.getNote(saved.getId()),
                blank ? null : 5, blank ? null : 6));
        Snapshot after = snapshot();
        assertThat(after.notes().getFirst()).isEqualTo(before.notes().getFirst());
        assertThat(after.issues()).isEqualTo(before.issues());
        assertThat(after.identities()).isEqualTo(before.identities());
        assertThat(after.drafts()).containsExactlyElementsOf(otherDrafts(before));
    }

    /** A save that rolled back stored nothing, so the next click has to store the note; the one after that must not. */
    @Test
    void shouldStoreOneNote_whenTheFirstOfThreeSignAndSaveClicksRollsBack() throws Exception {
        prepareFullIssueSave(true, false);
        lock = storeLock(originalId, "999998", request.getSession().getId());
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        request.getSession().setAttribute("casemgmtNoteLock1", lock);
        String page = UUID.randomUUID().toString();
        form.setPageId(page);
        request.setParameter("encounterDraftEditor", page + ".1");
        request.setParameter("releaseEditor", "true");
        request.setParameter("toBill", "true");
        request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(request));
        request.setParameter(FormSubmissionGuard.PARAMETER, FormSubmissionGuard.issue(request.getSession(),
                FormSubmissionGuard.Scope.CHART_NOTE_EXIT, "1"));
        Snapshot before = snapshot();
        IllegalStateException failure = new IllegalStateException("Synthetic failure after writing the note");
        doAnswer(call -> {
            call.callRealMethod();
            entityManager.flush();
            assertThat(raw("SELECT * FROM casemgmt_note WHERE note LIKE :marker", Map.of("marker", marker + "%"))).hasSize(2);
            throw failure;
        }).doCallRealMethod().when(target).saveCaseManagementNote(any(), any(), anyList(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());

        assertThatThrownBy(action::saveAndExit).isSameAs(failure);
        assertThat(snapshot()).as("the first click stored nothing").isEqualTo(before);

        assertThat(sendSameFormAgain().saveAndExit()).isEqualTo("none");
        String billing = response.getRedirectedUrl();
        Snapshot saved = snapshot();
        assertThat(saved.notes()).hasSize(before.notes().size() + 1);
        assertThat(billing).startsWith("/billing?").contains("&dxCode=CMP");
        assertThat(request.getSession().getAttribute(ChartProgramContext.formKey(request, "1"))).isNull();

        assertThat(sendSameFormAgain().saveAndExit()).isEqualTo("none");
        assertThat(response.getRedirectedUrl()).isEqualTo(billing);
        assertThat(snapshot()).as("the last click stored nothing").isEqualTo(saved);
        assertThat(storedLockRows(lock.getId())).isEmpty();
    }

    private CaseManagementEntry2Action sendSameFormAgain() {
        MockHttpServletRequest next = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        next.setSession(request.getSession());
        request.getParameterMap().forEach(next::setParameter);
        request = next;
        response = new MockHttpServletResponse();
        action.request = request;
        action.response = response;
        return action;
    }

    @ParameterizedTest
    @CsvSource({"save,hourOfEncounterTime,not-a-duration", "saveAndExit,minuteOfEncounterTime,not-a-duration",
            "save,hourOfEncounterTime,' '", "saveAndExit,minuteOfEncounterTime,' 2'"})
    void shouldRefuseMalformedFullSaveDurationsBeforeSessionMutation_andPublishTheRawRecoveryDraft(
            String operation, String field, String value) throws Exception {
        String raw = "\n" + submittedText + "  ";
        prepareFullSave(raw);
        seedFullSaveDurations();
        request.setParameter(field, value);
        Snapshot before = snapshot();

        assertThat("save".equals(operation) ? action.save() : action.saveAndExit()).isEqualTo("windowCloseError");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(original.getNote()).isEqualTo(marker + " original");
        assertDurations(original, 5, 6);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(raw);
        assertThat(request.getAttribute("noteInputRejected")).isEqualTo(Boolean.TRUE);
        assertThat(request.getAttribute("observationDateRejected")).isNull();
        verify(target, never()).saveCaseManagementNote(any(), any(), anyList(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({"true,true,success,false", "true,false,success,false", "false,true,success,false", "false,false,success,false",
            "true,true,stale,false", "true,false,stale,false", "false,true,stale,false", "false,false,stale,false",
            "true,true,checked,false", "true,false,checked,false", "false,true,checked,false", "false,false,checked,false",
            "true,false,success,true", "false,false,success,true", "true,false,stale,true", "false,false,stale,true",
            "true,false,checked,true", "false,false,checked,true"})
    void shouldCommitFullIssueChanges_withTheRevisionOrRollThemBackBeforeRetry(
            boolean modern, boolean freshIssue, String scenario, boolean readOnly) throws Exception {
        CheckBoxBean input = prepareFullIssueSave(modern, freshIssue);
        if (readOnly) {
            input.getIssueDisplay().setWriteAccess(false);
            request.removeParameter("issueCheckList[0].checked"); // A disabled native checkbox is not serialized.
        }
        if (!modern && !freshIssue) {
            // Legacy markup also omits the checked attribute for enabled server-selected issues.
            request.removeParameter("issueCheckList[0].checked");
        }
        CaseManagementIssue inputIssue = input.getIssue();
        if ("stale".equals(scenario)) {
            tx().executeWithoutResult(status -> {
                CaseManagementNote concurrent = original.copyForRevision();
                concurrent.setNote(marker + " concurrent");
                caseManagementNoteDAO.saveNote(concurrent);
            });
        }
        Snapshot before = snapshot();
        IOException failure = new IOException("Checked failure after full issue save and draft deletion");
        if ("checked".equals(scenario)) {
            doAnswer(call -> {
                entityManager.flush();
                assertThat(raw("SELECT * FROM casemgmt_tmpsave WHERE provider_no='999998' AND demographic_no=1 AND program_id=7")).isEmpty();
                CaseManagementIssue attempted = caseManagementIssueDAO.getIssuebyId("1", String.valueOf(inputIssue.getIssue_id()));
                assertThat(attempted).isNotNull();
                assertThat(attempted.isAcute()).isEqualTo(!readOnly);
                assertThat(attempted.isCertain()).isEqualTo(!readOnly);
                assertThat(attempted.isMajor()).isEqualTo(!readOnly);
                assertThat(attempted.isResolved()).isEqualTo(!readOnly);
                throw failure;
            }).when(target).getLinkByTableIdDesc(CaseManagementNoteLink.CASEMGMTNOTE, originalId);
            assertThatThrownBy(() -> action.save()).isSameAs(failure);
            assertThat(snapshot()).isEqualTo(before);
            assertThat(input.getIssue()).isSameAs(inputIssue);
            assertThat(inputIssue.getId()).isEqualTo(freshIssue ? null : caseIssueId);
            doCallRealMethod().when(target).getLinkByTableIdDesc(CaseManagementNoteLink.CASEMGMTNOTE, originalId);
        }
        if ("stale".equals(scenario)) {
            assertThat(action.save()).isEqualTo("windowCloseError");
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(snapshot()).isEqualTo(before);
            assertThat(input.getIssue()).isSameAs(inputIssue);
            assertThat(inputIssue.getId()).isEqualTo(freshIssue ? null : caseIssueId);
            verify(locks, never()).pointAtRevision(any(), any(), any(), any());
            return;
        }

        assertThat(action.save()).isEqualTo("view");

        assertThat(response.getStatus()).isEqualTo(200);
        CaseManagementNote saved = form.getCaseNote();
        assertThat(saved.getProgram_no()).isEqualTo("8");
        assertThat(saved.getReporter_program_team()).isEqualTo("83");
        assertThat(saved.getRevision()).isEqualTo("2");
        assertThat(input.getIssue().getId()).isNotNull();
        assertThat(input.getIssue().getId()).isPositive();
        assertThat(input.getChecked()).isEqualTo("on");
        assertThat(input.isUsed()).isEqualTo(!readOnly);
        assertThat(input.getIssue().getProgram_id()).isEqualTo(freshIssue ? 7 : 8);
        tx().executeWithoutResult(status -> {
            CaseManagementNote reloaded = caseManagementNoteDAO.getNote(saved.getId());
            assertThat(reloaded.getIssues()).hasSize(1);
            CaseManagementIssue savedIssue = reloaded.getIssues().iterator().next();
            assertThat(savedIssue.getIssue_id()).isEqualTo(inputIssue.getIssue_id());
            assertThat(savedIssue.getId()).isEqualTo(input.getIssue().getId());
            assertThat(savedIssue.getProgram_id()).isEqualTo(freshIssue ? 7 : 8);
            assertThat(savedIssue.isAcute()).isEqualTo(!readOnly);
            assertThat(savedIssue.isCertain()).isEqualTo(!readOnly);
            assertThat(savedIssue.isMajor()).isEqualTo(!readOnly);
            assertThat(savedIssue.isResolved()).isEqualTo(!readOnly);
            assertThat(caseManagementNoteDAO.getNote(originalId).getIssues()).extracting(CaseManagementIssue::getId)
                    .containsExactly(caseIssueId);
            assertThat(entityManager.createQuery("select count(i) from CaseManagementIssue i where i.demographic_no=1 and i.issue_id=:lookup", Long.class)
                    .setParameter("lookup", inputIssue.getIssue_id()).getSingleResult()).isEqualTo(1L);
        });
        Snapshot after = snapshot();
        assertThat(after.notes().getFirst()).isEqualTo(before.notes().getFirst());
        if (readOnly) assertThat(after.issues()).isEqualTo(before.issues());
        assertThat(after.identities()).isEqualTo(before.identities());
        assertThat(after.drafts()).containsExactlyElementsOf(otherDrafts(before));
    }

    @ParameterizedTest
    @CsvSource({"compact,true", "compact,false", "full,true", "full,false", "legacy,true", "disabled,true"})
    void shouldKeepTheReplacementDiagnosisAndSaveText_whenAnotherChartStillShowsTheOldIssue(
            String editor, boolean linked) throws Exception {
        CheckBoxBean checkbox = prepareFullIssueSave(!"legacy".equals(editor), false);
        boolean compact = "compact".equals(editor);
        var display = checkbox.getIssueDisplay();
        display.setAcute("chronic");
        display.setCertain("uncertain");
        display.setMajor("not major");
        display.setResolved("unresolved");
        display.setWriteAccess(!"disabled".equals(editor));
        if (!linked || !display.isWriteAccess()) request.removeParameter(compact ? "issue0" : "issueCheckList[0].checked");
        if (!compact && linked) request.setParameter("includeIssue", "on");

        tx().executeWithoutResult(status -> {
            Issue replacement = new Issue();
            replacement.setCode("REP" + UUID.randomUUID().toString().substring(0, 8));
            replacement.setDescription("FAKE croup");
            replacement.setRole("doctor");
            replacement.setType("replacement");
            issueDAO.saveIssue(replacement);
            pendingLookupId = replacement.getId();
            CaseManagementIssue stored = entityManager.find(CaseManagementIssue.class, caseIssueId);
            stored.setIssue_id(pendingLookupId);
            stored.setIssue(replacement);
            stored.setType(replacement.getType());
            stored.setAcute(true);
            stored.setMajor(true);
            stored.setCertain(true);
            stored.setResolved(true);
        });
        Snapshot before = snapshot();

        if (compact) assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");
        else assertThat(action.save()).isEqualTo("view");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(snapshot().issues()).isEqualTo(before.issues());
        tx().executeWithoutResult(status -> {
            CaseManagementNote saved = caseManagementNoteDAO.getNote(form.getCaseNote().getId());
            assertThat(saved.getNote()).startsWith(submittedText).doesNotContain("Compact transaction issue");
            assertThat(saved.getEncounter_type()).isEqualTo("office");
            if (!compact && linked) assertThat(saved.getNote()).contains("FAKE croup");
            assertThat(saved.getIssues()).extracting(CaseManagementIssue::getId)
                    .containsExactlyElementsOf(linked ? List.of(caseIssueId) : List.of());
            assertThat(entityManager.find(CaseManagementIssue.class, caseIssueId).getIssue_id()).isEqualTo(pendingLookupId);
            assertThat(caseManagementIssueDAO.getIssuebyId("1", lookupId.toString())).isNull();
        });
        CheckBoxBean refreshed = form.getIssueCheckList().getFirst();
        assertThat(refreshed.getIssue().getIssue_id()).isEqualTo(pendingLookupId);
        assertThat(refreshed.getIssueDisplay().getDescription()).isEqualTo("FAKE croup");
        assertThat(refreshed.getIssueDisplay().getResolved()).isEqualTo("resolved");
        assertThat(refreshed.getIssueDisplay().isWriteAccess()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldApplyOnlyTheEditedFlag_whenAnotherClinicianChangesOtherFlags(boolean compact) throws Exception {
        CheckBoxBean checkbox = prepareFullIssueSave(true, false);
        checkbox.getIssueDisplay().setAcute("chronic");
        checkbox.getIssueDisplay().setCertain("uncertain");
        checkbox.getIssueDisplay().setMajor("not major");
        if (compact) checkbox.getIssue().setResolved(true);
        tx().executeWithoutResult(status -> {
            CaseManagementIssue stored = entityManager.find(CaseManagementIssue.class, caseIssueId);
            stored.setAcute(true);
            stored.setCertain(true);
            stored.setMajor(true);
        });

        if (compact) assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");
        else assertThat(action.save()).isEqualTo("view");

        tx().executeWithoutResult(status -> {
            CaseManagementIssue stored = entityManager.find(CaseManagementIssue.class, caseIssueId);
            assertThat(stored.isResolved()).isTrue();
            assertThat(stored.isAcute()).isTrue();
            assertThat(stored.isCertain()).isTrue();
            assertThat(stored.isMajor()).isTrue();
            assertThat(caseManagementNoteDAO.getNote(form.getCaseNote().getId()).getNote()).isEqualTo(submittedText);
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldSaveTextWithoutRecreatingTheIssue_whenTheListedRowWasDeleted(boolean compact) throws Exception {
        prepareIssueDeletion();
        tx().executeWithoutResult(status -> entityManager.remove(entityManager.find(CaseManagementIssue.class, caseIssueId)));

        if (compact) assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");
        else assertThat(action.save()).isEqualTo("view");

        assertThat(form.getIssueCheckList()).isEmpty();
        tx().executeWithoutResult(status -> {
            CaseManagementNote saved = caseManagementNoteDAO.getNote(form.getCaseNote().getId());
            assertThat(saved.getNote()).isEqualTo(submittedText);
            assertThat(saved.getIssues()).isEmpty();
            assertThat(caseManagementIssueDAO.getIssuebyId("1", lookupId.toString())).isNull();
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldSaveTextWithoutApplyingFlagChanges_whenIssueWriteAccessWasRevoked(boolean compact) throws Exception {
        if (!compact) prepareFullIssueSave(true, false);
        doReturn(false).when(target).canWriteIssue(eq(login), any(), eq(7));
        Snapshot before = snapshot();

        if (compact) assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");
        else assertThat(action.save()).isEqualTo("view");

        assertThat(snapshot().issues()).isEqualTo(before.issues());
        assertThat(form.getCaseNote().getNote()).isEqualTo(submittedText);
        assertThat(form.getIssueCheckList().getFirst().getIssue().isResolved()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldSaveTextAndOnlyLinkAnAuthorizedNewIssue_whenTheCompactEditorStagesOne(boolean allowed) throws Exception {
        prepareFullIssueSave(true, true).getIssue().setProgram_id(8);
        doReturn(allowed).when(target).canWriteIssue(eq(login), any(), eq(7));

        assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");

        tx().executeWithoutResult(status -> {
            CaseManagementNote saved = caseManagementNoteDAO.getNote(form.getCaseNote().getId());
            assertThat(saved.getNote()).isEqualTo(submittedText);
            assertThat(saved.getIssues()).hasSize(allowed ? 1 : 0);
            CaseManagementIssue stored = caseManagementIssueDAO.getIssuebyId("1", pendingLookupId.toString());
            if (allowed) {
                assertThat(saved.getIssues()).containsExactly(stored);
                assertThat(stored.getProgram_id()).isEqualTo(7);
            } else assertThat(stored).isNull();
        });
    }

    @Test
    void shouldClearTheUnlinkedSelection_whenANewIssueIsDeniedOnFullSave() throws Exception {
        CheckBoxBean box = prepareFullIssueSave(true, true);
        when(security.hasPrivilege(login, "_casemgmt.issues", "w", "1")).thenReturn(false);

        assertThat(action.save()).isEqualTo("view");

        assertThat(form.getIssueCheckList()).containsExactly(box);
        assertThat(box.getChecked()).isEqualTo("off");
        assertThat(form.getCaseNote().getIssues()).isEmpty();
        assertThat(form.getCaseNote().getNote()).isEqualTo(submittedText);
        tx().executeWithoutResult(status ->
                assertThat(caseManagementIssueDAO.getIssuebyId("1", pendingLookupId.toString())).isNull());
    }

    @Test
    void shouldRejectAnUnauthorizedNewIssue_whenCompactSaveIsCalledDirectly() {
        CaseManagementIssue staged = prepareFullIssueSave(true, true).getIssue();
        original.setIssues(Set.of(staged));
        doReturn(false).when(target).canWriteIssue(eq(login), any(), eq(7));
        Snapshot before = snapshot();

        assertThatThrownBy(() -> manager.saveCompactNoteRevision(login, original, List.of(staged), "7"))
                .isInstanceOf(SecurityException.class).hasMessageContaining("Cannot add this issue");

        assertThat(snapshot()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKeepTheLinkAndSaveText_whenThePatientIssuePrivilegeWasRevoked(boolean compact) throws Exception {
        if (!compact) prepareFullIssueSave(true, false);
        when(security.hasPrivilege(login, "_casemgmt.issues", "w", "1")).thenReturn(false);
        Snapshot before = snapshot();

        if (compact) assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");
        else assertThat(action.save()).isEqualTo("view");

        assertThat(snapshot().issues()).isEqualTo(before.issues());
        assertThat(form.getCaseNote().getNote()).isEqualTo(submittedText);
        assertThat(form.getCaseNote().getIssues()).extracting(CaseManagementIssue::getId).containsExactly(caseIssueId);
        assertThat(form.getIssueCheckList().getFirst().getIssueDisplay().isWriteAccess()).isFalse();
    }

    @Test
    void shouldApplyOnlyValidPostedDropdownEdits_whenTheLegacyChartIsStale() throws Exception {
        CheckBoxBean checkbox = prepareFullIssueSave(false, false);
        checkbox.getIssueDisplay().setAcute("chronic");
        checkbox.getIssueDisplay().setCertain("uncertain");
        checkbox.getIssueDisplay().setMajor("not major");
        checkbox.getIssueDisplay().setResolved("unresolved");
        request.setParameter("issueCheckList[0].issueDisplay.acute", "acute");
        request.setParameter("issueCheckList[0].issueDisplay.certain", "invalid");
        request.setParameter("issueCheckList[0].issueDisplay.major", "major", "not major");
        tx().executeWithoutResult(status -> entityManager.find(CaseManagementIssue.class, caseIssueId).setResolved(true));

        assertThat(action.save()).isEqualTo("view");

        tx().executeWithoutResult(status -> {
            CaseManagementIssue saved = entityManager.find(CaseManagementIssue.class, caseIssueId);
            assertThat(saved.isAcute()).isTrue();
            assertThat(saved.isResolved()).isTrue();
            assertThat(saved.isCertain()).isFalse();
            assertThat(saved.isMajor()).isFalse();
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefreshOnlyAnUntouchedGeneratedSummary_whenSwitchingNotes(boolean edited) throws Exception {
        String summary = action.createIssueString(original.getIssues());
        String previous = original.getNote() + summary;
        original.setIncludeissue(true);
        original.setNote(previous);
        tx().executeWithoutResult(status -> {
            CaseManagementNote stored = entityManager.find(CaseManagementNote.class, originalId);
            stored.setIncludeissue(true);
            stored.setNote(previous);
            entityManager.find(CaseManagementIssue.class, caseIssueId).setAcute(true);
        });
        String posted = submittedText + (edited ? summary.replace("chronic", "clinician wording") : summary);
        request.setParameter("noteTxt", posted);

        assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");

        tx().executeWithoutResult(status -> {
            CaseManagementNote saved = caseManagementNoteDAO.getNote(form.getCaseNote().getId());
            if (edited) assertThat(saved.getNote()).isEqualTo(posted);
            else assertThat(saved.getNote()).startsWith(submittedText).contains("acute").doesNotContain("chronic");
            assertThat(request.getAttribute("noteTxt")).isEqualTo(saved.getNote());
            assertThat(saved.getHistory()).startsWith(saved.getNote());
            assertThat(caseManagementNoteDAO.getNote(originalId).getNote()).isEqualTo(previous);
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReuseTheStoredIssueWithoutChangingFlags_whenTheStagedDiagnosisAlreadyExists(boolean compact) throws Exception {
        CheckBoxBean box = prepareFullIssueSave(true, false);
        box.getIssue().setId(null);
        request.setParameter("renderedIssueIdentity", "", renderedIdentity(box));
        Snapshot before = snapshot();

        if (compact) assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");
        else assertThat(action.save()).isEqualTo("view");

        assertThat(snapshot().issues()).isEqualTo(before.issues());
        assertThat(form.getCaseNote().getIssues()).extracting(CaseManagementIssue::getId).containsExactly(caseIssueId);
        tx().executeWithoutResult(status -> assertThat(caseManagementIssueDAO.getIssuebyId("1", lookupId.toString()))
                .extracting(CaseManagementIssue::getId).isEqualTo(caseIssueId));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReuseTheOtherNotesIssue_whenItsInsertCommitsDuringThePatientLockWait(boolean compact) throws Exception {
        CheckBoxBean box = prepareFullIssueSave(true, true);
        TransactionTemplate competingSave = tx();
        competingSave.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        // Model the other note's commit just before this transaction acquires the patient lock.
        // The catalogue read has already established our snapshot under REPEATABLE READ.
        when(patients.lockForMerge(1)).thenAnswer(call -> {
            competingSave.executeWithoutResult(status -> {
                CaseManagementIssue other = new CaseManagementIssue(box.getIssue());
                other.setId(null);
                other.setProgram_id(8);
                other.setMajor(true);
                other.setUpdate_date(new Date());
                entityManager.persist(other);
            });
            return true;
        });

        if (compact) assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");
        else assertThat(action.save()).isEqualTo("view");

        verify(patients).lockForMerge(1);
        tx().executeWithoutResult(status -> assertThat(caseManagementIssueDAO.findCandidatesByDemographicAndIssue(1, pendingLookupId))
                .singleElement().satisfies(saved -> {
                    assertThat(saved.isMajor()).isTrue();
                    assertThat(saved.getProgram_id()).isEqualTo(8);
                    assertThat(form.getCaseNote().getIssues()).extracting(CaseManagementIssue::getId).containsExactly(saved.getId());
                }));
    }

    @ParameterizedTest
    @ValueSource(strings = {"compact", "legacy", "codeOnly", "restoredAccess"})
    void shouldKeepExplicitEditsToTheMatchedIssue_whenStagingOrRegainingAccess(String scenario) throws Exception {
        CheckBoxBean box = prepareFullIssueSave(false, false);
        if ("restoredAccess".equals(scenario)) box.getIssueDisplay().setWriteAccess(false);
        else box.getIssue().setId(null);
        if ("codeOnly".equals(scenario)) box.getIssue().setIssue_id(0);
        request.setParameter("renderedIssueIdentity", "", renderedIdentity(box));
        if ("compact".equals(scenario)) box.getIssue().setMajor(true);
        else request.setParameter("issueCheckList[0].issueDisplay.major", "major");

        if ("compact".equals(scenario)) assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");
        else assertThat(action.save()).isEqualTo("view");

        tx().executeWithoutResult(status -> {
            CaseManagementIssue saved = caseManagementIssueDAO.getIssuebyId("1", lookupId.toString());
            assertThat(saved.getId()).isEqualTo(caseIssueId);
            assertThat(saved.isMajor()).isTrue();
            assertThat(saved.isAcute()).isFalse();
            assertThat(saved.isCertain()).isFalse();
            assertThat(saved.isResolved()).isFalse();
        });
    }

    /**
     * Finding 361: the compact save lists every issue of the editor, linked or not. Only an issue
     * whose own values the save changes is written and gets a new update_date.
     */
    @ParameterizedTest
    @CsvSource({"true,false", "false,false", "true,true", "false,true"})
    void shouldWriteTheListedIssueRowOnlyWhenItChanges_forACompactSave(boolean linked, boolean changed) throws Exception {
        // The staged editor copy resolves the stored, unresolved issue unless the editor left it alone.
        if (!changed) form.getIssueCheckList().getFirst().getIssue().setResolved(false);
        if (!linked) request.removeParameter("issue0");
        Snapshot before = snapshot();
        long start = System.currentTimeMillis();

        assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");

        assertThat(response.getStatus()).isEqualTo(200);
        assertListedIssueWrite(before, start, linked, changed);
    }

    /** Finding 361: the full Save writes the listed issue only when the editor changed its flags. */
    @ParameterizedTest
    @CsvSource({"true,true,false", "false,true,false", "true,false,false", "true,true,true", "false,true,true"})
    void shouldWriteTheListedIssueRowOnlyWhenItChanges_forAFullSave(boolean modern, boolean linked, boolean changed) throws Exception {
        CheckBoxBean checkbox = prepareFullIssueSave(modern, false);
        if (!changed) {
            // The stored issue is chronic, uncertain, not major and unresolved.
            checkbox.getIssueDisplay().setAcute("chronic");
            checkbox.getIssueDisplay().setCertain("uncertain");
            checkbox.getIssueDisplay().setMajor("not major");
            checkbox.getIssueDisplay().setResolved("unresolved");
        }
        // A modern enabled checkbox the user unchecks is absent from Form.serialize.
        if (!linked) request.removeParameter("issueCheckList[0].checked");
        Snapshot before = snapshot();
        long start = System.currentTimeMillis();

        assertThat(action.save()).isEqualTo("view");

        assertThat(response.getStatus()).isEqualTo(200);
        assertListedIssueWrite(before, start, linked, changed);
    }

    private void assertListedIssueWrite(Snapshot before, long start, boolean linked, boolean changed) {
        Snapshot after = snapshot();
        assertThat(after.notes()).hasSize(2);
        if (changed) assertThat(after.issues()).isNotEqualTo(before.issues());
        else assertThat(after.issues()).isEqualTo(before.issues());
        tx().executeWithoutResult(status -> {
            CaseManagementIssue stored = entityManager.find(CaseManagementIssue.class, caseIssueId);
            assertThat(stored.isResolved()).isEqualTo(changed);
            if (changed) assertThat(stored.getUpdate_date().getTime()).isGreaterThanOrEqualTo(start - 1000);
            else assertThat(stored.getUpdate_date().getTime()).isEqualTo(1_700_000_000_000L);
            assertThat(caseManagementNoteDAO.getNote(form.getCaseNote().getId()).getIssues())
                    .extracting(CaseManagementIssue::getId)
                    .containsExactlyElementsOf(linked ? List.of(caseIssueId) : List.of());
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPreserveLegacyNullIssueProgram_forANewGlobalChartIssue(boolean modern) throws Exception {
        prepareFullIssueSave(modern, true);
        ChartProgramContext.remember(request, "0");
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "1"), form);
        List<List<String>> draftsBefore = snapshot().drafts();

        assertThat(action.save()).isEqualTo("view");

        tx().executeWithoutResult(status -> assertThat(caseManagementNoteDAO.getNote(form.getCaseNote().getId()).getIssues())
                .singleElement().satisfies(issue -> assertThat(issue.getProgram_id()).isNull()));
        assertThat(snapshot().drafts()).containsExactlyElementsOf(draftsBefore.stream()
                .filter(row -> !row.contains(marker + " Global chart draft")).toList());
        assertThat(form.getCaseNote().getProgram_no()).isEqualTo("8");
    }

    @ParameterizedTest
    @ValueSource(strings = {"local", "community"})
    void shouldDeselectAWritableModernIssue_withoutRemovingItsHistoricalAssociation(String location) throws Exception {
        CheckBoxBean checkbox = prepareFullIssueSave(true, false);
        checkbox.getIssueDisplay().setLocation(location);
        checkbox.setUsed(!"local".equals(location));
        checkbox.getIssueDisplay().setAcute("chronic");
        checkbox.getIssueDisplay().setCertain("uncertain");
        checkbox.getIssueDisplay().setMajor("not major");
        checkbox.getIssueDisplay().setResolved("unresolved");
        // A writable native checkbox that the user unchecks is absent from Form.serialize.
        request.removeParameter("issueCheckList[0].checked");
        Snapshot before = snapshot();

        assertThat(action.save()).isEqualTo("view");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(checkbox.getChecked()).isEqualTo("off");
        assertThat(checkbox.isUsed()).isEqualTo("local".equals(location));
        CaseManagementNote saved = form.getCaseNote();
        assertThat(saved.getProgram_no()).isEqualTo("8");
        assertThat(saved.getReporter_program_team()).isEqualTo("83");
        tx().executeWithoutResult(status -> {
            assertThat(caseManagementNoteDAO.getNote(saved.getId()).getIssues()).isEmpty();
            assertThat(caseManagementNoteDAO.getNote(originalId).getIssues()).extracting(CaseManagementIssue::getId)
                    .containsExactly(caseIssueId);
            CaseManagementIssue retained = entityManager.find(CaseManagementIssue.class, caseIssueId);
            assertThat(retained).isNotNull();
            assertThat(retained.isAcute()).isFalse();
            assertThat(retained.isCertain()).isFalse();
            assertThat(retained.isMajor()).isFalse();
            assertThat(retained.isResolved()).isFalse();
        });
        Snapshot after = snapshot();
        assertThat(after.notes().getFirst()).isEqualTo(before.notes().getFirst());
        assertThat(after.identities()).isEqualTo(before.identities());
        assertThat(after.drafts()).containsExactlyElementsOf(otherDrafts(before));
    }

    @ParameterizedTest
    @ValueSource(strings = {"missingLock", "blankText", "staleRevision"})
    void shouldKeepIssueNoteAndDraftsUnchanged_whenIssueDeletionCannotSaveItsNote(String refusal) throws Exception {
        CheckBoxBean checkbox = prepareIssueDeletion();
        if ("missingLock".equals(refusal)) request.getSession().removeAttribute("casemgmtNoteLock1");
        if ("blankText".equals(refusal)) doReturn(" \t\n").when(action).getCaseNote_note();
        if ("staleRevision".equals(refusal)) {
            tx().executeWithoutResult(status -> {
                CaseManagementNote concurrent = original.copyForRevision();
                concurrent.setNote(marker + " concurrent");
                caseManagementNoteDAO.saveNote(concurrent);
            });
        }
        Snapshot before = snapshot();
        List<List<String>> cppBefore = tx().execute(status -> raw("SELECT * FROM casemgmt_cpp WHERE demographic_no='1' ORDER BY id"));
        var originalIssues = form.getIssueCheckList();

        action.issueDelete();

        assertThat(response.getStatus()).isEqualTo("blankText".equals(refusal) ? 400 : 409);
        assertThat(snapshot()).isEqualTo(before);
        List<List<String>> cppAfter = tx().execute(status -> raw("SELECT * FROM casemgmt_cpp WHERE demographic_no='1' ORDER BY id"));
        assertThat(cppAfter).isEqualTo(cppBefore);
        assertThat(request.getSession().getAttribute(ChartProgramContext.formKey(request, "1"))).isSameAs(form);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(form.getIssueCheckList()).isSameAs(originalIssues).containsExactly(checkbox);
        assertThat(original.getNote()).isEqualTo(marker + " original");
        verify(target, never()).deleteIssueById(any());
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    @Test
    void shouldRefuseFullSave_whenAnOlderFormOmitsTheIssueLayoutAndCheckboxes() throws Exception {
        CheckBoxBean selected = prepareFullIssueSave(true, false);
        request.removeParameter("renderedIssueIdentity");
        request.removeParameter("issueCheckList[0].checked");
        Snapshot before = snapshot();

        assertThat(action.save()).isEqualTo("windowCloseError");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(form.getIssueCheckList()).containsExactly(selected);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(submittedText);
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    @Test
    void shouldRefuseNewFullSave_whenAnOlderFormPostsCheckboxesWithoutTheIssueLayout() throws Exception {
        original.setId(null);
        lock.setNoteId(0L);
        CheckBoxBean selected = prepareFullIssueSave(true, false);
        CheckBoxBean other = prepareFullIssueSave(true, true);
        List<CheckBoxBean> current = new ArrayList<>(List.of(other, selected));
        form.setIssueCheckList(current);
        request.removeParameter("renderedIssueIdentity");
        Snapshot before = snapshot();

        assertThat(action.save()).isEqualTo("windowCloseError");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(form.getIssueCheckList()).isSameAs(current).containsExactly(other, selected);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(submittedText);
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    @Test
    void shouldSaveNewFullForm_whenAnOlderEmptyFormHasNoIssueLayoutOrCheckboxes() throws Exception {
        original.setId(null);
        lock.setNoteId(0L);
        prepareFullSave(submittedText);
        request.removeParameter("renderedIssueIdentity");
        request.removeParameter("issueCheckList[0].checked");
        Snapshot before = snapshot();

        assertThat(action.save()).isEqualTo("view");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(snapshot().notes()).hasSize(before.notes().size() + 1);
        tx().executeWithoutResult(status -> assertThat(caseManagementNoteDAO.getNote(form.getCaseNote().getId()).getIssues())
                .isEmpty());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefuseSave_whenPositionalIssueIdentitiesWereRenderedInADifferentOrder(boolean compact) throws Exception {
        CheckBoxBean selected;
        if (compact) {
            selected = form.getIssueCheckList().getFirst();
            request.setParameter("numIssues", "2");
        } else {
            original.setId(null);
            lock.setNoteId(0L);
            selected = prepareFullIssueSave(true, false);
        }
        CaseManagementIssue otherIssue = new CaseManagementIssue();
        otherIssue.setId(caseIssueId + 1);
        otherIssue.setIssue_id(selected.getIssue().getIssue_id() + 1);
        otherIssue.setDemographic_no(1);
        CheckBoxBean other = new CheckBoxBean();
        other.setIssue(otherIssue);
        List<CheckBoxBean> current = new ArrayList<>(List.of(other, selected));
        form.setIssueCheckList(current);
        request.setParameter("renderedIssueIdentity", "", renderedIdentity(selected), renderedIdentity(other));
        Snapshot before = snapshot();

        if (compact) {
            assertThat(action.ajaxsave()).isNull();
        } else {
            assertThat(action.save()).isEqualTo("windowCloseError");
        }

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(form.getIssueCheckList()).isSameAs(current).containsExactly(other, selected);
        assertThat(form.getCaseNote()).isSameAs(original);
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    @Test
    void shouldRefuseIssueDeletion_whenTheRenderedChecklistOrderIsStale() throws Exception {
        CheckBoxBean selected = prepareIssueDeletion();
        CaseManagementIssue otherIssue = new CaseManagementIssue();
        otherIssue.setId(caseIssueId + 1);
        otherIssue.setIssue_id(selected.getIssue().getIssue_id() + 1);
        otherIssue.setDemographic_no(1);
        CheckBoxBean other = new CheckBoxBean();
        other.setIssue(otherIssue);
        List<CheckBoxBean> current = new ArrayList<>(List.of(other, selected));
        form.setIssueCheckList(current);
        request.setParameter("renderedIssueIdentity", "", renderedIdentity(selected), renderedIdentity(other));
        Snapshot before = snapshot();

        action.issueDelete();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(form.getIssueCheckList()).isSameAs(current).containsExactly(other, selected);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(submittedText);
        verify(target, never()).deleteIssueById(any());
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    @Test
    void shouldRollBackIssueDeletionAndItsNote_whenStorageFailsAfterTheDelete() throws Exception {
        CheckBoxBean checkbox = prepareIssueDeletion();
        Snapshot before = snapshot();
        List<List<String>> cppBefore = tx().execute(status -> raw("SELECT * FROM casemgmt_cpp WHERE demographic_no='1' ORDER BY id"));
        var originalIssues = form.getIssueCheckList();
        IllegalStateException failure = new IllegalStateException("Synthetic failure after deleting the issue");
        doAnswer(call -> {
            entityManager.flush();
            assertThat(entityManager.find(CaseManagementIssue.class, caseIssueId)).isNull();
            assertThat(raw("SELECT * FROM casemgmt_note WHERE note LIKE :marker", Map.of("marker", marker + "%"))).hasSize(2);
            assertThat(raw("SELECT * FROM casemgmt_tmpsave WHERE provider_no='999998' AND demographic_no=1 AND program_id=7")).isEmpty();
            throw failure;
        }).when(target).getLinkByTableIdDesc(CaseManagementNoteLink.CASEMGMTNOTE, originalId);

        assertThatThrownBy(action::issueDelete).isSameAs(failure);

        assertThat(snapshot()).isEqualTo(before);
        List<List<String>> cppAfter = tx().execute(status -> raw("SELECT * FROM casemgmt_cpp WHERE demographic_no='1' ORDER BY id"));
        assertThat(cppAfter).isEqualTo(cppBefore);
        assertThat(request.getSession().getAttribute(ChartProgramContext.formKey(request, "1"))).isSameAs(form);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(form.getIssueCheckList()).isSameAs(originalIssues).containsExactly(checkbox);
        assertThat(original.getNote()).isEqualTo(marker + " original");
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
    }

    @Test
    void shouldKeepPendingEditsToTheRemainingIssue_whenDeletingAnotherIssue() throws Exception {
        CheckBoxBean removed = prepareIssueDeletion();
        CheckBoxBean retained = prepareFullIssueSave(true, true);
        CaseManagementIssue issue = retained.getIssue();
        tx().executeWithoutResult(status -> entityManager.persist(issue));
        // The editor can update the session issue as well as the dropdown before deletion.
        issue.setResolved(true);
        form.setIssueCheckList(new ArrayList<>(List.of(removed, retained)));
        request.setParameter("renderedIssueIdentity", "", renderedIdentity(removed), renderedIdentity(retained));
        request.setParameter("issueCheckList[1].checked", "on");

        assertThat(action.issueDelete()).isEqualTo("view");

        tx().executeWithoutResult(status -> {
            assertThat(entityManager.find(CaseManagementIssue.class, caseIssueId)).isNull();
            assertThat(entityManager.find(CaseManagementIssue.class, issue.getId()).isResolved()).isTrue();
        });
    }

    @Test
    void shouldCommitIssueDeletionWithItsNoteAndDraftCleanup_whenAllWritesSucceed() throws Exception {
        prepareIssueDeletion();
        Snapshot before = snapshot();

        assertThat(action.issueDelete()).isEqualTo("view");

        assertThat(response.getStatus()).isEqualTo(200);
        var committed = (CaseManagementEntryFormBean) request.getSession().getAttribute(ChartProgramContext.formKey(request, "1"));
        assertThat(committed).isNotSameAs(form);
        assertThat(committed.getIssueCheckList()).isEmpty();
        assertThat(committed.getCaseNote().getId()).isNotEqualTo(originalId);
        assertThat(committed.getCaseNote().getNote()).contains(submittedText);
        assertThat(snapshot().notes()).hasSize(2);
        assertThat(snapshot().issues()).isEmpty();
        assertThat(snapshot().drafts()).containsExactlyElementsOf(otherDrafts(before));
        tx().executeWithoutResult(status -> assertThat(caseManagementNoteDAO.getNote(committed.getCaseNote().getId()).getIssues()).isEmpty());
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(form.getIssueCheckList()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "saveAndExit"})
    void shouldPreserveBothStoredNotesAndDrafts_whenAStaleFullFormTargetsAnotherWindowsEditor(String operation) throws Exception {
        String rawDraft = marker + " Window A unsaved draft\n  Exact spacing ";
        prepareFullSave(rawDraft);
        Long windowANoteId = tx().execute(status -> {
            CaseManagementNote other = original.copyForRevision();
            other.setUuid(UUID.randomUUID().toString());
            other.setNote(marker + " Window A stored note");
            other.setHistory("Window A stored history");
            other.setIssues(new HashSet<>());
            caseManagementNoteDAO.saveNote(other);
            return other.getId();
        });
        // Window B owns the current same-patient/program form and its lock; Window A
        // still submits the identity it rendered before that form was replaced.
        request.setParameter("noteId", windowANoteId.toString());
        Snapshot before = snapshot();

        assertThat("save".equals(operation) ? action.save() : action.saveAndExit()).isEqualTo("windowCloseError");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(rawDraft);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(original.getNote()).isEqualTo(marker + " original");
        assertThat(lock.getNoteId()).isEqualTo(originalId);
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
        verify(target, never()).saveCaseManagementNote(any(), any(), any(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "empty", "malformed", "conflicting"})
    void shouldPreserveClinicalRowsAndExactDraft_whenFullSaveIdentityIsMissingOrAmbiguous(String boundary) throws Exception {
        String rawDraft = "\n" + submittedText + "  ";
        prepareFullSave(rawDraft);
        switch (boundary) {
            case "missing" -> request.removeParameter("noteId");
            case "empty" -> request.setParameter("noteId", new String[0]);
            case "malformed" -> request.setParameter("noteId", new String[]{originalId.toString(), "not-a-note"});
            case "conflicting" -> request.setParameter("noteId", new String[]{originalId.toString(), "0"});
            default -> throw new IllegalArgumentException(boundary);
        }
        Snapshot before = snapshot();

        assertThat(action.save()).isEqualTo("windowCloseError");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(rawDraft);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(original.getNote()).isEqualTo(marker + " original");
        assertThat(lock.getNoteId()).isEqualTo(originalId);
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
        verify(target, never()).saveCaseManagementNote(any(), any(), anyList(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldCommitOneRevision_whenRepeatedFullSaveIdentitiesAllMatchTheRenderedNote() throws Exception {
        prepareFullSave(submittedText);
        request.setParameter("noteId", new String[]{originalId.toString(), originalId.toString()});
        Snapshot before = snapshot();

        assertThat(action.save()).isEqualTo("view");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(form.getCaseNote().getId()).isNotEqualTo(originalId);
        Snapshot after = snapshot();
        assertThat(after.notes()).hasSize(before.notes().size() + 1);
        assertThat(after.notes().getFirst()).isEqualTo(before.notes().getFirst());
        assertThat(after.drafts()).containsExactlyElementsOf(otherDrafts(before));
        verify(locks).pointAtRevision(lock.getId(), lock.getProviderNo(), lock.getSessionId(), form.getCaseNote().getId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"patient", "provider", "session", "note", "missing", "unavailable"})
    void shouldPreserveClinicalRowsAndEditor_whenTheStoredFullSaveLockNoLongerMatches(String boundary) throws Exception {
        String rawDraft = "\n" + submittedText + "  ";
        prepareFullSave(rawDraft);
        CasemgmtNoteLock stored = new CasemgmtNoteLock();
        org.springframework.beans.BeanUtils.copyProperties(lock, stored);
        switch (boundary) {
            case "patient" -> stored.setDemographicNo(2);
            case "provider" -> stored.setProviderNo("999997");
            case "session" -> stored.setSessionId("another-login");
            case "note" -> stored.setNoteId(0L);
            case "missing", "unavailable" -> { /* The DAO outcome below is the boundary. */ }
            default -> throw new IllegalArgumentException(boundary);
        }
        if ("unavailable".equals(boundary)) when(locks.find(10L)).thenThrow(new IllegalStateException("Lock read unavailable"));
        else when(locks.find(10L)).thenReturn("missing".equals(boundary) ? null : stored);
        Snapshot before = snapshot();

        assertThat(action.save()).isEqualTo("windowCloseError");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(request.getAttribute("unsavedNoteText")).isEqualTo(rawDraft);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(original.getNote()).isEqualTo(marker + " original");
        assertThat(lock.getNoteId()).isEqualTo(originalId);
        verify(locks, never()).pointAtRevision(any(), any(), any(), any());
        verify(target, never()).saveCaseManagementNote(any(), any(), anyList(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void shouldUpdateOnlyTheOwnedTargetLock_whenAnotherProgramWindowReplacesThePatientLockCache() throws Exception {
        prepareFullSave(submittedText);
        CasemgmtNoteLock otherWindow = new CasemgmtNoteLock();
        org.springframework.beans.BeanUtils.copyProperties(lock, otherWindow);
        otherWindow.setId(11L);
        otherWindow.setNoteId(originalId + 1000);
        request.getSession().setAttribute("casemgmtNoteLock1", otherWindow);
        when(locks.findBySession(request.getSession().getId())).thenReturn(List.of(otherWindow, lock));
        Snapshot before = snapshot();

        assertThat(action.save()).isEqualTo("view");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(form.getCaseNote().getId()).isNotEqualTo(originalId);
        assertThat(lock.getNoteId()).isEqualTo(form.getCaseNote().getId());
        assertThat(otherWindow.getNoteId()).isEqualTo(originalId + 1000);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isSameAs(otherWindow);
        verify(locks).pointAtRevision(lock.getId(), lock.getProviderNo(), lock.getSessionId(), form.getCaseNote().getId());
        verify(locks, never()).pointAtRevision(eq(otherWindow.getId()), any(), any(), any());
        Snapshot after = snapshot();
        assertThat(after.notes()).hasSize(before.notes().size() + 1);
        assertThat(after.notes().getFirst()).isEqualTo(before.notes().getFirst());
        assertThat(after.drafts()).containsExactlyElementsOf(otherDrafts(before));
    }

    @Test
    void shouldAdvanceOnlyItsOwnStoredLock_whenACompactSaveRunsAfterAnotherProgramEditorOpened() throws Exception {
        CaseManagementNote other = anotherStoredNote();
        MockHttpServletRequest otherRequest = otherProgramEditor(other);
        lock = storeLock(originalId, "999998", request.getSession().getId());
        CasemgmtNoteLock otherLock = storeLock(other.getId(), "999998", request.getSession().getId());
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        request.getSession().setAttribute("casemgmtNoteLock1", otherLock);
        request.setParameter("numIssues", "0");
        form.setIssueCheckList(new ArrayList<>());
        request.setParameter("renderedIssueIdentity", "");
        Snapshot before = snapshot();
        List<List<String>> otherLockBefore = storedLockRows(otherLock.getId());

        assertThat(action.ajaxsave()).isEqualTo("issueList_ajax");

        Long savedA = form.getCaseNote().getId();
        assertThat(savedA).isNotEqualTo(originalId);
        assertThat(storedLockRows(otherLock.getId())).isEqualTo(otherLockBefore);
        Long advancedA = tx().execute(status -> storedLocks.find(lock.getId()).getNoteId());
        assertThat(advancedA).isEqualTo(savedA);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isSameAs(otherLock);
        Snapshot afterA = snapshot();
        assertThat(afterA.notes()).hasSize(before.notes().size() + 1);
        assertThat(afterA.notes().subList(0, before.notes().size())).isEqualTo(before.notes());
        assertThat(afterA.identities()).isEqualTo(before.identities());

        // The other still-open editor must retain a usable full-save lock after A commits.
        List<List<String>> lockABefore = storedLockRows(lock.getId());
        request = otherRequest;
        response = new MockHttpServletResponse();
        action.request = request;
        action.response = response;
        form = (CaseManagementEntryFormBean) request.getSession().getAttribute(ChartProgramContext.formKey(request, "1"));
        prepareFullSave(marker + " program B revision");

        assertThat(action.save()).isEqualTo("view");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(form.getCaseNote().getId()).isNotEqualTo(other.getId());
        assertThat(form.getCaseNote().getProgram_no()).isEqualTo("8");
        assertThat(storedLockRows(lock.getId())).isEqualTo(lockABefore);
        Long advancedB = tx().execute(status -> storedLocks.find(otherLock.getId()).getNoteId());
        assertThat(advancedB).isEqualTo(form.getCaseNote().getId());
        Snapshot afterB = snapshot();
        assertThat(afterB.notes()).hasSize(afterA.notes().size() + 1);
        assertThat(afterB.notes().subList(0, afterA.notes().size())).isEqualTo(afterA.notes());
        assertThat(afterB.identities()).isEqualTo(before.identities());
    }

    @ParameterizedTest
    @ValueSource(strings = {"compact", "full"})
    void shouldStoreNothingAndReportALostLock_whenAnotherProviderIsHandedTheLockAfterTheSaveWasAdmitted(String path) throws Exception {
        lock = storeLock(originalId, "999998", request.getSession().getId());
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        request.getSession().setAttribute("casemgmtNoteLock1", lock);
        if ("full".equals(path)) {
            prepareFullSave(submittedText);
        } else {
            request.setParameter("numIssues", "0");
            form.setIssueCheckList(new ArrayList<>());
            request.setParameter("renderedIssueIdentity", "");
        }
        // The action has already found its lock when it calls the manager. Hand the row to another
        // provider at exactly that point, in a transaction of its own, the way a takeover of an
        // idle lock commits while a stalled save is still on its way to the database.
        TransactionTemplate takeover = tx();
        takeover.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        doAnswer(call -> {
            takeover.executeWithoutResult(status -> entityManager.createQuery("update CasemgmtNoteLock l"
                    + " set l.providerNo = '999997', l.sessionId = 'FAKE-other-provider' where l.id = :id")
                    .setParameter("id", lock.getId()).executeUpdate());
            return call.callRealMethod();
        }).when(target).saveWithOwnedNoteLock(any(), any(), any());
        Snapshot before = snapshot();

        if ("full".equals(path)) assertThat(action.save()).isEqualTo("windowCloseError");
        else assertThat(action.ajaxsave()).isNull();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isEqualTo("true");
        assertThat(snapshot()).isEqualTo(before);
        assertThat(form.getCaseNote()).isSameAs(original);
        CasemgmtNoteLock after = tx().execute(status -> storedLocks.find(lock.getId()));
        assertThat(after.getProviderNo()).isEqualTo("999997");
        assertThat(after.getSessionId()).isEqualTo("FAKE-other-provider");
        assertThat(after.getNoteId()).isEqualTo(originalId);
        verify(target, never()).saveCompactNoteRevision(any(), any(), anyList(), any());
        verify(target, never()).saveCaseManagementNote(any(), any(), anyList(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "other-session", "other-provider"})
    void shouldRefuseTheCompactWrite_whenOnlyAnotherEditorsStoredLockIsOwned(String boundary) throws Exception {
        CaseManagementNote other = anotherStoredNote();
        otherProgramEditor(other);
        if (!"missing".equals(boundary)) storeLock(originalId,
                "other-provider".equals(boundary) ? "999997" : "999998",
                "other-session".equals(boundary) ? "another-login" : request.getSession().getId());
        CasemgmtNoteLock otherLock = storeLock(other.getId(), "999998", request.getSession().getId());
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        request.getSession().setAttribute("casemgmtNoteLock1", otherLock);
        Snapshot before = snapshot();
        List<List<String>> locksBefore = storedLockRows(ownedLockIds.toArray(Long[]::new));

        assertThat(action.ajaxsave()).isNull();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(storedLockRows(ownedLockIds.toArray(Long[]::new))).isEqualTo(locksBefore);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(form.getIssueCheckList().getFirst().getChecked()).isEqualTo("off");
        assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isSameAs(otherLock);
        verify(target, never()).saveCompactNoteRevision(any(), any(), anyList(), any());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"missing,false", "missing,true", "other-note,false", "other-note,true",
            "matching,false", "foreign-session,false", "foreign-provider,false", "foreign-patient,false"})
    void shouldReleaseOnlyItsPersistedSessionLock_whenAnotherWindowOwnsThePatientCache(String cache, boolean force) {
        CaseManagementNote other = anotherStoredNote();
        CasemgmtNoteLock selected = storeLock(originalId, "999998", request.getSession().getId());
        CasemgmtNoteLock otherLock = storeLock(other.getId(), "999998", request.getSession().getId());
        CasemgmtNoteLock foreignSession = storeLock(originalId, "999998", "foreign-login-session");
        CasemgmtNoteLock foreignProvider = storeLock(originalId, "999997", request.getSession().getId());
        CasemgmtNoteLock foreignPatientCache = new CasemgmtNoteLock();
        foreignPatientCache.setId(999L);
        foreignPatientCache.setDemographicNo(2);
        foreignPatientCache.setProviderNo("999998");
        foreignPatientCache.setNoteId(originalId);
        foreignPatientCache.setSessionId(request.getSession().getId());
        foreignPatientCache.setLockAcquired(new java.util.Date());
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        Object cached = switch (cache) {
            case "missing" -> null;
            case "matching" -> selected;
            case "foreign-session" -> foreignSession;
            case "foreign-provider" -> foreignProvider;
            case "foreign-patient" -> foreignPatientCache;
            default -> otherLock;
        };
        request.getSession().setAttribute("casemgmtNoteLock1", cached);
        request.setParameter("noteId", originalId.toString());
        if (force) request.setParameter("force", "true");
        Snapshot before = snapshot();
        List<List<String>> controlsBefore = storedLockRows(otherLock.getId(), foreignSession.getId(), foreignProvider.getId());

        String result = tx().execute(status -> action.releaseNoteLock());

        assertThat(result).isNull();
        assertThat(storedLockRows(selected.getId())).as("requested own-session lock must be released").isEmpty();
        assertThat(storedLockRows(otherLock.getId(), foreignSession.getId(), foreignProvider.getId())).isEqualTo(controlsBefore);
        assertThat(snapshot()).isEqualTo(before);
        Object cachedAfter = request.getSession().getAttribute("casemgmtNoteLock1");
        if ("matching".equals(cache)) {
            // The session still holds otherLock on this patient (another editor of this login), so
            // the chart's cache moves to that row instead of going empty.
            assertThat(cachedAfter).isInstanceOf(CasemgmtNoteLock.class);
            assertThat(((CasemgmtNoteLock) cachedAfter).getId()).isEqualTo(otherLock.getId());
        } else {
            assertThat(cachedAfter).isSameAs(cached);
        }
    }

    @Test
    void shouldClearDeletedLockAndSignalFailure_whenReplacementLookupFails() {
        var session = request.getSession();
        request.setParameter("noteId", originalId.toString());
        when(locks.removeForSession("999998", 1, originalId, session.getId())).thenReturn(1);
        when(locks.findBySession(session.getId())).thenThrow(new IllegalStateException("lookup failed"));

        assertThat(action.releaseNoteLock()).isEqualTo(org.apache.struts2.ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(session.getAttribute("casemgmtNoteLock1")).isNull();
    }

    @Test
    void shouldRetainConcurrentEditor_whenAnotherLockIsFoundDuringRelease() {
        var session = request.getSession();
        request.setParameter("noteId", originalId.toString());
        var newEditor = new CasemgmtNoteLock();
        var remaining = new CasemgmtNoteLock();
        remaining.setProviderNo("999998");
        remaining.setSessionId(session.getId());
        remaining.setDemographicNo(1);
        remaining.setNoteId(0L);
        when(locks.removeForSession("999998", 1, originalId, session.getId())).thenReturn(1);
        when(locks.findBySession(session.getId())).thenAnswer(invocation -> {
            assertThat(Thread.holdsLock(org.springframework.web.util.WebUtils.getSessionMutex(session))).isFalse();
            assertThat(session.getAttribute("casemgmtNoteLock1")).isNull();
            session.setAttribute("casemgmtNoteLock1", newEditor);
            return List.of(remaining);
        });

        assertThat(action.releaseNoteLock()).isNull();
        assertThat(session.getAttribute("casemgmtNoteLock1")).isSameAs(newEditor);
    }

    @Test
    void shouldKeepTheOpenNotesLockCached_whenAnAbandonedSwitchReleasesTheNoteItTook() {
        CaseManagementNote other = anotherStoredNote();
        long now = System.currentTimeMillis();
        String session = request.getSession().getId();
        CasemgmtNoteLock olderOpen = storeLock(1, other.getId(), "999998", session, new Date(now - 120_000));
        CasemgmtNoteLock open = storeLock(1, 0L, "999998", session, new Date(now - 60_000));
        CasemgmtNoteLock taken = storeLock(1, originalId, "999998", session, new Date(now));
        // Newer rows this login holds for another patient or as another provider are not the chart's.
        storeLock(2, originalId, "999998", session, new Date(now + 60_000));
        storeLock(1, other.getId(), "999997", session, new Date(now + 60_000));
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        request.getSession().setAttribute("casemgmtNoteLock1", taken);
        request.setParameter("noteId", originalId.toString());
        List<List<String>> openBefore = storedLockRows(olderOpen.getId(), open.getId());

        String result = tx().execute(status -> action.releaseNoteLock());

        assertThat(result).isNull();
        assertThat(storedLockRows(taken.getId())).isEmpty();
        assertThat(storedLockRows(olderOpen.getId(), open.getId())).isEqualTo(openBefore);
        CasemgmtNoteLock cachedAfter = (CasemgmtNoteLock) request.getSession().getAttribute("casemgmtNoteLock1");
        assertThat(cachedAfter.getId()).isEqualTo(open.getId());
        // CPP saves and issue deletes find the chart's lock through this cache.
        Boolean held = tx().execute(status -> ReflectionTestUtils.invokeMethod(action, "hasNoteLock", "1"));
        assertThat(held).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"none", "another-patient", "another-provider", "another-session"})
    void shouldClearTheChartCache_whenThisLoginHoldsNoOtherLockOnThePatient(String remaining) {
        String session = request.getSession().getId();
        CasemgmtNoteLock taken = storeLock(originalId, "999998", session);
        Date later = new Date(System.currentTimeMillis() + 60_000);
        CasemgmtNoteLock control = switch (remaining) {
            case "another-patient" -> storeLock(2, 0L, "999998", session, later);
            case "another-provider" -> storeLock(1, 0L, "999997", session, later);
            case "another-session" -> storeLock(1, 0L, "999998", "foreign-login-session", later);
            default -> null;
        };
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        request.getSession().setAttribute("casemgmtNoteLock1", taken);
        request.setParameter("noteId", originalId.toString());
        List<List<String>> controlBefore = control == null ? List.of() : storedLockRows(control.getId());

        String result = tx().execute(status -> action.releaseNoteLock());

        assertThat(result).isNull();
        assertThat(storedLockRows(taken.getId())).isEmpty();
        if (control != null) assertThat(storedLockRows(control.getId())).isEqualTo(controlBefore);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isNull();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKeepForeignPersistedLocksAndCache_whenThisSessionOwnsNoRequestedLock(boolean force) {
        CasemgmtNoteLock foreignSession = storeLock(originalId, "999998", "foreign-login-session");
        CasemgmtNoteLock foreignProvider = storeLock(originalId, "999997", request.getSession().getId());
        request.getSession().setAttribute("casemgmtNoteLock1", foreignSession);
        request.setParameter("noteId", originalId.toString());
        if (force) request.setParameter("force", "true");
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        Snapshot before = snapshot();
        List<List<String>> locksBefore = storedLockRows(foreignSession.getId(), foreignProvider.getId());

        String result = tx().execute(status -> action.releaseNoteLock());

        assertThat(result).isNull();
        assertThat(storedLockRows(foreignSession.getId(), foreignProvider.getId())).isEqualTo(locksBefore);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isSameAs(foreignSession);
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L})
    void shouldClearOnlyTheExactDeletedUnsavedEditorCache_whenReleasingLegacySentinels(long noteId) {
        CasemgmtNoteLock selected = storeLock(noteId, "999998", request.getSession().getId());
        request.getSession().setAttribute("casemgmtNoteLock1", selected);
        request.setParameter("noteId", Long.toString(noteId));
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        Snapshot before = snapshot();

        String result = tx().execute(status -> action.releaseNoteLock());

        assertThat(result).isNull();
        assertThat(storedLockRows(selected.getId())).isEmpty();
        assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isNull();
        assertThat(snapshot()).isEqualTo(before);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"0,-1", "-1,0"})
    void shouldNotConflateDistinctUnsavedLockTuples_whenAnotherSentinelIsCached(long selectedId, long cachedId) {
        CasemgmtNoteLock selected = storeLock(selectedId, "999998", request.getSession().getId());
        CasemgmtNoteLock cached = storeLock(cachedId, "999998", request.getSession().getId());
        request.getSession().setAttribute("casemgmtNoteLock1", cached);
        request.setParameter("noteId", Long.toString(selectedId));
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        List<List<String>> cachedBefore = storedLockRows(cached.getId());
        Snapshot before = snapshot();

        String result = tx().execute(status -> action.releaseNoteLock());

        assertThat(result).isNull();
        assertThat(storedLockRows(selected.getId())).isEmpty();
        assertThat(storedLockRows(cached.getId())).isEqualTo(cachedBefore);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isSameAs(cached);
        assertThat(snapshot()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"forged", "foreign-patient"})
    void shouldPreserveEveryLockAndCache_whenSuppliedReleaseContextIsUnauthorized(String boundary) {
        CasemgmtNoteLock selected = storeLock(originalId, "999998", request.getSession().getId());
        request.getSession().setAttribute("casemgmtNoteLock1", selected);
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        String context = ChartProgramContext.token(request);
        if ("foreign-patient".equals(boundary)) {
            MockHttpServletRequest otherPatient = new MockHttpServletRequest("POST", "/CaseManagementEntry");
            otherPatient.setSession(request.getSession());
            otherPatient.setParameter("demographicNo", "2");
            ChartProgramContext.remember(otherPatient, "7");
            context = ChartProgramContext.token(otherPatient);
        } else {
            int signature = context.lastIndexOf('_') + 1;
            context = context.substring(0, signature) + (context.charAt(signature) == '0' ? '1' : '0')
                    + context.substring(signature + 1);
        }
        MockHttpServletRequest refused = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        refused.setSession(request.getSession());
        refused.setParameter("demographicNo", "1");
        refused.setParameter("noteId", originalId.toString());
        refused.setParameter(ChartProgramContext.PARAMETER, context);
        action.request = refused;
        List<List<String>> locksBefore = storedLockRows(selected.getId());
        Snapshot before = snapshot();

        assertThatThrownBy(action::releaseNoteLock).isInstanceOf(SecurityException.class);

        assertThat(storedLockRows(selected.getId())).isEqualTo(locksBefore);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isSameAs(selected);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"GET,false", "HEAD,false", "PUT,false", "GET,true", "HEAD,true", "PUT,true"})
    void shouldRefuseReleaseBeforeAnyFormOrPersistedMutation_whenMethodIsNotPost(String verb, boolean routed) {
        CasemgmtNoteLock selected = storeLock(originalId, "999998", request.getSession().getId());
        request.getSession().setAttribute("casemgmtNoteLock1", selected);
        request.setMethod(verb);
        request.setParameter("method", "releaseNoteLock");
        request.setParameter("noteId", originalId.toString());
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        SecurityInfoManager security = (SecurityInfoManager) ReflectionTestUtils.getField(action, "securityInfoManager");
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        when(security.hasPrivilege(login, "_demographic", "r", (String) null)).thenReturn(true);
        CaseManagementEntryFormBean observed = spy(form);
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "1"), observed);
        Snapshot before = snapshot();
        List<List<String>> locksBefore = storedLockRows(selected.getId());
        clearInvocations(observed);

        String result = tx().execute(status -> {
            try {
                return routed ? action.execute() : action.releaseNoteLock();
            } catch (Exception failed) {
                throw new IllegalStateException(failed);
            }
        });

        assertThat(storedLockRows(selected.getId())).isEqualTo(locksBefore);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isSameAs(selected);
        assertThat(request.getSession().getAttribute(ChartProgramContext.formKey(request, "1"))).isSameAs(observed);
        if (routed) verifyNoInteractions(observed);
        assertThat(result).isEqualTo(org.apache.struts2.ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldAllowPostedOwnLockRelease_withoutClinicalWritePermissions(boolean routed) {
        CasemgmtNoteLock selected = storeLock(originalId, "999998", request.getSession().getId());
        CasemgmtNoteLock other = storeLock(originalId + 100L, "999998", request.getSession().getId());
        request.getSession().setAttribute("casemgmtNoteLock1", other);
        request.setParameter("method", "releaseNoteLock");
        request.setParameter("noteId", originalId.toString());
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        SecurityInfoManager security = (SecurityInfoManager) ReflectionTestUtils.getField(action, "securityInfoManager");
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        when(security.hasPrivilege(login, "_demographic", "r", (String) null)).thenReturn(true);
        when(security.hasPrivilege(login, "_eChart", "w", "1")).thenReturn(false);
        when(security.hasPrivilege(login, "_casemgmt.notes", "w", "1")).thenReturn(false);
        when(security.isAllowedAccessToPatientRecord(login, 1)).thenReturn(false);
        Snapshot before = snapshot();
        List<List<String>> otherBefore = storedLockRows(other.getId());

        String result = tx().execute(status -> {
            try {
                return routed ? action.execute() : action.releaseNoteLock();
            } catch (Exception failed) {
                throw new IllegalStateException(failed);
            }
        });

        assertThat(result).isNull();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(storedLockRows(selected.getId())).isEmpty();
        assertThat(storedLockRows(other.getId())).isEqualTo(otherBefore);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isSameAs(other);
    }

    @ParameterizedTest
    @ValueSource(strings = {"compact-edit", "delete-edit", "compact-cleanup", "delete-cleanup",
            "compact-cache-edit", "save-cache-edit", "delete-cache-edit", "save-exit-cache-edit", "release-cache-edit"})
    void shouldKeepTheCurrentEditorSelection_whenAnOlderSaveCompletesAfterAnotherRequest(String scenario) throws Exception {
        boolean deleteIssue = scenario.startsWith("delete");
        boolean fullSave = scenario.startsWith("save");
        boolean saveAndExit = scenario.startsWith("save-exit");
        boolean releaseOnly = scenario.startsWith("release");
        boolean cleanup = scenario.endsWith("cleanup");
        boolean cacheInterleave = scenario.endsWith("cache-edit");
        var sharedSession = spy((org.springframework.mock.web.MockHttpSession) request.getSession());
        request.setSession(sharedSession);
        CaseManagementNote other = anotherStoredNote();
        lock = storeLock(originalId, "999998", request.getSession().getId());
        CasemgmtNoteLock otherLock = storeLock(other.getId(), "999998", request.getSession().getId());
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        request.getSession().setAttribute("casemgmtNoteLock1", lock);
        request.getSession().setAttribute("newCaseManagement", "true");
        request.setParameter("ajax", "true");
        if (deleteIssue) prepareIssueDeletion();
        else if (fullSave) prepareFullSave(submittedText);
        else {
            request.setParameter("numIssues", "0");
            form.setIssueCheckList(new ArrayList<>());
            request.setParameter("renderedIssueIdentity", "");
        }
        if (releaseOnly) request.setParameter("noteId", originalId.toString());
        String token = ChartProgramContext.token(request);
        String key = ChartProgramContext.formKey(request, "1");
        request.setParameter(ChartProgramContext.PARAMETER, token);
        MockHttpServletRequest next = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        next.setSession(request.getSession());
        next.setParameter("demographicNo", "1");
        next.setParameter("noteId", other.getId().toString());
        next.setParameter("forceNote", "true");
        next.setParameter("from", "casemgmt");
        next.setParameter("ajax", "true");
        next.setParameter(ChartProgramContext.PARAMETER, token);
        assertThat(ChartProgramContext.formKey(next, "1")).isEqualTo(key);
        CaseManagementEntry2Action editor = mock(CaseManagementEntry2Action.class, CALLS_REAL_METHODS);
        editor.request = next;
        MockHttpServletResponse nextResponse = new MockHttpServletResponse();
        editor.response = nextResponse;
        editor.caseManagementMgr = manager;
        editor.withSession(new org.apache.struts2.dispatcher.SessionMap(next));
        SecurityInfoManager security = (SecurityInfoManager) ReflectionTestUtils.getField(action, "securityInfoManager");
        ReflectionTestUtils.setField(editor, "securityInfoManager", security);
        ReflectionTestUtils.setField(editor, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        when(security.hasPrivilege(login, "_eChart", "r", "1")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "1")).thenReturn(true);
        doReturn(true).when(target).isClientInProgramDomain("999998", "1");
        doReturn("Owned patient").when(editor).getDemoName("1");
        doReturn("46").when(editor).getDemoAge("1");
        doReturn("1980-01-02").when(editor).getDemoDOB("1");
        beans.when(() -> SpringUtils.getBean(CasemgmtNoteLockDao.class)).thenReturn(storedLocks);
        var encounter = new io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean();
        encounter.demographicNo = "1";
        encounter.patientFirstName = "Owned";
        encounter.patientLastName = "Patient";
        encounter.appointmentNo = "0";
        io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext.rememberEncounter(next, encounter);
        var opened = new java.util.concurrent.atomic.AtomicReference<CaseManagementEntryFormBean>();
        var lockB = new java.util.concurrent.atomic.AtomicReference<List<List<String>>>();
        var stateWithB = new java.util.concurrent.atomic.AtomicReference<Snapshot>();
        org.mockito.stubbing.Answer<Object> replaceSelection = invocation -> {
            if (cleanup) {
                assertThat(editor.cleanup()).isEqualTo("none");
                assertThat(next.getSession().getAttribute(key)).isNull();
                stateWithB.set(snapshot());
                return null;
            }
            try (var views = mockConstruction(CaseManagementView2Action.class)) {
                assertThat(editor.edit()).isEqualTo("issueList_ajax");
            }
            opened.set((CaseManagementEntryFormBean) next.getSession().getAttribute(key));
            assertThat(opened.get()).isNotSameAs(form);
            assertThat(opened.get().getCaseNote().getId()).isEqualTo(other.getId());
            assertThat(next.getSession().getAttribute("casemgmtNoteLock1")).isInstanceOf(CasemgmtNoteLock.class);
            assertThat(((CasemgmtNoteLock) next.getSession().getAttribute("casemgmtNoteLock1")).getId()).isEqualTo(otherLock.getId());
            tx().executeWithoutResult(status -> seedDraft("999998", 1, 7, other.getId(), "B newly opened draft"));
            lockB.set(storedLockRows(otherLock.getId()));
            stateWithB.set(snapshot());
            return null;
        };
        var cacheReadsBeforeInterleave = new java.util.concurrent.atomic.AtomicInteger();
        var cacheInterleaved = new java.util.concurrent.atomic.AtomicBoolean();
        doAnswer(invocation -> {
            Object captured = invocation.callRealMethod();
            if (cacheReadsBeforeInterleave.getAndUpdate(count -> Math.max(0, count - 1)) == 1) {
                assertThat(Thread.holdsLock(org.springframework.web.util.WebUtils.getSessionMutex(sharedSession))).isFalse();
                assertThat(((CasemgmtNoteLock) captured).getId()).isEqualTo(lock.getId());
                if (releaseOnly) assertThat(storedLockRows(lock.getId())).isEmpty();
                replaceSelection.answer(null);
                cacheInterleaved.set(true);
            }
            return captured;
        }).when(sharedSession).getAttribute("casemgmtNoteLock1");
        var interleaveArmed = new java.util.concurrent.atomic.AtomicBoolean(true);
        org.mockito.stubbing.Answer<Object> interleave = invocation -> {
            assertThat(Thread.holdsLock(org.springframework.web.util.WebUtils.getSessionMutex(request.getSession()))).isFalse();
            Object committed = invocation.callRealMethod();
            if (interleaveArmed.compareAndSet(true, false)) {
                if (cacheInterleave) cacheReadsBeforeInterleave.set(saveAndExit ? 2 : 1);
                else replaceSelection.answer(null);
            }
            return committed;
        };
        if (deleteIssue) doAnswer(interleave).when(target).saveCaseManagementNote(any(), any(), anyList(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any(), any(CaseManagementIssue.class));
        else if (fullSave) doAnswer(interleave).when(target).saveCaseManagementNote(any(), any(), anyList(), any(), any(), anyBoolean(),
                any(), any(), any(), any(), any(), any(), any());
        else if (!releaseOnly) doAnswer(interleave).when(target).saveCompactNoteRevision(any(), any(), anyList(), any());

        if (releaseOnly) {
            cacheReadsBeforeInterleave.set(1);
            assertThat(action.releaseNoteLock()).isNull();
        } else {
            assertThat(deleteIssue ? action.issueDelete() : saveAndExit ? action.saveAndExit() : fullSave ? action.save() : action.ajaxsave())
                    .isEqualTo(saveAndExit ? "windowClose" : fullSave ? "view" : "issueList_ajax");
        }

        if (cacheInterleave) assertThat(cacheInterleaved).isTrue();
        CaseManagementNote rendered = releaseOnly ? original : fullSave ? action.getCaseNote()
                : ((CaseManagementEntryFormBean) request.getAttribute("caseManagementEntryForm")).getCaseNote();
        Long savedA = rendered.getId();
        if (!releaseOnly) assertThat(savedA).isNotEqualTo(originalId);
        if (!deleteIssue && !fullSave && !releaseOnly) assertThat(request.getAttribute("ajaxsave")).isEqualTo(savedA);
        if (releaseOnly || saveAndExit) assertThat(storedLockRows(lock.getId())).isEmpty();
        else {
            Long advancedA = tx().execute(status -> storedLocks.find(lock.getId()).getNoteId());
            assertThat(advancedA).isEqualTo(savedA);
        }
        assertThat(snapshot()).isEqualTo(stateWithB.get());
        if (cleanup) {
            assertThat(request.getSession().getAttribute(key)).as("a completed save must not resurrect a cleaned editor").isNull();
            return;
        }
        assertThat(storedLockRows(otherLock.getId())).isEqualTo(lockB.get());
        CasemgmtNoteLock selectedCache = (CasemgmtNoteLock) request.getSession().getAttribute("casemgmtNoteLock1");
        assertThat(selectedCache).as("the newly opened editor must retain its cached lock").isNotNull();
        assertThat(selectedCache.getId()).isEqualTo(otherLock.getId());
        assertThat(opened.get().getCaseNote().getId()).isEqualTo(other.getId());
        boolean keptB = request.getSession().getAttribute(key) == opened.get();
        List<List<String>> lockABefore = storedLockRows(lock.getId());
        Snapshot beforeBSave = snapshot();
        List<List<String>> bDraftScope = tx().execute(status -> raw("SELECT * FROM casemgmt_tmpsave"
                + " WHERE provider_no='999998' AND demographic_no=1 AND program_id=7 AND note LIKE :marker ORDER BY id",
                Map.of("marker", marker + "%")));
        assertThat(bDraftScope).hasSize(releaseOnly ? 2 : 1)
                .anySatisfy(row -> assertThat(row).contains(marker + " B newly opened draft"));
        if (releaseOnly) assertThat(bDraftScope)
                .anySatisfy(row -> assertThat(row).contains(marker + " Originating draft"));
        request = next;
        response = nextResponse;
        action.request = request;
        action.response = response;
        form = opened.get();
        prepareFullSave(marker + " B full save after A");
        String bResult = action.save();
        org.assertj.core.api.SoftAssertions.assertSoftly(soft -> {
            soft.assertThat(keptB).as("actual edit(B) must remain the selected form after A publishes").isTrue();
            soft.assertThat(bResult).as("B native full Save remains usable").isEqualTo("view");
            soft.assertThat(response.getStatus()).isEqualTo(200);
            soft.assertThat(form.getCaseNote().getId()).isNotEqualTo(other.getId());
            soft.assertThat(form.getCaseNote().getNote()).isEqualTo(marker + " B full save after A");
        });
        assertThat(storedLockRows(lock.getId())).isEqualTo(lockABefore);
        Long advancedB = tx().execute(status -> storedLocks.find(otherLock.getId()).getNoteId());
        assertThat(advancedB).isEqualTo(form.getCaseNote().getId());
        Snapshot afterB = snapshot();
        assertThat(afterB.notes()).hasSize(beforeBSave.notes().size() + 1);
        assertThat(afterB.notes().subList(0, beforeBSave.notes().size())).isEqualTo(beforeBSave.notes());
        assertThat(afterB.drafts()).containsExactlyElementsOf(beforeBSave.drafts().stream()
                .filter(row -> !bDraftScope.contains(row)).toList());
    }

    private CaseManagementNote anotherStoredNote() {
        return tx().execute(status -> {
            CaseManagementNote other = original.copyForRevision();
            other.setUuid(UUID.randomUUID().toString());
            other.setNote(marker + " program B original");
            other.setHistory("Program B stored history");
            other.setIssues(new HashSet<>());
            caseManagementNoteDAO.saveNote(other);
            CaseManagementNote selected = other.copyForRevision();
            selected.setId(other.getId());
            return selected;
        });
    }

    private MockHttpServletRequest otherProgramEditor(CaseManagementNote other) {
        request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(request));
        MockHttpServletRequest otherRequest = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        otherRequest.setSession(request.getSession());
        otherRequest.setParameter("demographicNo", "1");
        ChartProgramContext.remember(otherRequest, "8");
        otherRequest.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(otherRequest));
        CaseManagementEntryFormBean otherForm = new CaseManagementEntryFormBean();
        otherForm.setCaseNote(other);
        otherForm.setIssueCheckList(new ArrayList<>());
        otherRequest.getSession().setAttribute(ChartProgramContext.formKey(otherRequest, "1"), otherForm);
        assertThat(ChartProgramContext.resolve(request)).isEqualTo("7");
        assertThat(ChartProgramContext.formKey(otherRequest, "1")).isNotEqualTo(ChartProgramContext.formKey(request, "1"));
        return otherRequest;
    }

    static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> nativeLockAccessCases() {
        var paired = java.util.stream.Stream.of("isNoteEdited", "updateNoteLock").flatMap(operation ->
                java.util.stream.Stream.of(false, true).flatMap(dispatch ->
                        java.util.stream.Stream.of("record", "chart-write", "note-write", "chart-read", "note-read",
                                "readonly", "hidden", "foreign-note", "get", "forged", "foreign-context",
                                "allowed", "other-session", "foreign-provider", "zero", "minus-one")
                                .map(boundary -> org.junit.jupiter.params.provider.Arguments.of(operation, dispatch, boundary))));
        var legacy = java.util.stream.Stream.of(false, true).flatMap(dispatch -> java.util.stream.Stream.concat(
                java.util.stream.Stream.of("cache", "cache-null", "cache-foreign-provider", "cache-foreign-patient",
                        "cache-zero-shared", "cache-zero-foreign")
                        .map(boundary -> org.junit.jupiter.params.provider.Arguments.of("updateNoteLock", dispatch, boundary)),
                java.util.stream.Stream.of(org.junit.jupiter.params.provider.Arguments.of("isNoteEdited", dispatch, "zero-new"))));
        return java.util.stream.Stream.concat(paired, legacy);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("nativeLockAccessCases")
    void shouldAuthorizeNativeLockOperationsBeforeAnyStoredOrEditorChange_whenCalledDirectlyOrThroughDispatch(
            String operation, boolean dispatch, String boundary) throws Exception {
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        String editorKey = ChartProgramContext.formKey(request, "1");
        SecurityInfoManager security = (SecurityInfoManager) ReflectionTestUtils.getField(action, "securityInfoManager");
        for (String module : List.of("_demographic", "_eChart", "_casemgmt.notes")) {
            when(security.hasPrivilege(login, module, "r", "1")).thenReturn(true);
        }
        when(security.hasPrivilege(login, "_demographic", "r", (String) null)).thenReturn(true);
        when(security.hasPrivilege(login, "_demographic", "w", (String) null)).thenReturn(true);
        target.setAdmissionManager(admissions);
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        beans.when(() -> SpringUtils.getBean(CasemgmtNoteLockDao.class)).thenReturn(storedLocks);
        long selectedId = originalId;
        if ("foreign-note".equals(boundary)) {
            CaseManagementNote foreign = anotherStoredNote();
            selectedId = foreign.getId();
            long id = selectedId;
            tx().executeWithoutResult(status -> entityManager.createQuery(
                    "update CaseManagementNote n set n.demographic_no='2' where n.id=:id")
                    .setParameter("id", id).executeUpdate());
        } else if ("zero".equals(boundary) || "zero-new".equals(boundary) || boundary.startsWith("cache-zero")) selectedId = 0;
        else if ("minus-one".equals(boundary)) selectedId = -1;
        if ("record".equals(boundary)) when(security.isAllowedAccessToPatientRecord(login, 1)).thenReturn(false);
        if ("chart-write".equals(boundary)) when(security.hasPrivilege(login, "_eChart", "w", "1")).thenReturn(false);
        if ("note-write".equals(boundary)) when(security.hasPrivilege(login, "_casemgmt.notes", "w", "1")).thenReturn(false);
        if ("chart-read".equals(boundary)) when(security.hasPrivilege(login, "_eChart", "r", "1")).thenReturn(false);
        if ("note-read".equals(boundary)) when(security.hasPrivilege(login, "_casemgmt.notes", "r", "1")).thenReturn(false);
        if ("readonly".equals(boundary)) {
            io.github.carlos_emr.carlos.PMmodule.model.AccessType type = new io.github.carlos_emr.carlos.PMmodule.model.AccessType();
            type.setId(771L);
            type.setName("note-read-only");
            type.setType("access");
            ProgramAccess grant = new ProgramAccess();
            grant.setAccessType(type);
            grant.setAllRoles(true);
            var dao = (io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO)
                    ReflectionTestUtils.getField(target, "programAccessDAO");
            when(dao.getAccessListByProgramId(7L)).thenReturn(List.of(grant));
            assertThat(manager.hasAccessRight("note-read-only", "access", "999998", "1", "7")).isTrue();
        }
        if ("hidden".equals(boundary)) {
            readGrants.clear();
            assertThat(manager.filterNotes(login, "999998", List.of(original), "7")).isEmpty();
        }
        boolean contextDenied = "forged".equals(boundary) || "foreign-context".equals(boundary);
        if ("forged".equals(boundary)) request.setParameter(ChartProgramContext.PARAMETER, "forged.context");
        if ("foreign-context".equals(boundary)) {
            MockHttpServletRequest foreignWindow = new MockHttpServletRequest();
            foreignWindow.setSession(request.getSession());
            foreignWindow.setParameter("demographicNo", "2");
            ChartProgramContext.remember(foreignWindow, "7");
            request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(foreignWindow));
        }
        boolean update = "updateNoteLock".equals(operation);
        CasemgmtNoteLock sharedForeignZero = boundary.startsWith("cache-zero")
                ? storeLock(0L, "999997", "foreign-zero-session") : null;
        if (update || List.of("other-session", "foreign-provider", "zero", "minus-one").contains(boundary)) {
            CasemgmtNoteLock stored = storeLock(selectedId,
                    boundary.contains("foreign-provider") ? "999997" : "999998", "previous-owned-session");
            if ("cache-foreign-patient".equals(boundary)) {
                tx().executeWithoutResult(status -> entityManager.createQuery(
                        "update CasemgmtNoteLock l set l.demographicNo=2 where l.id=:id").setParameter("id", stored.getId()).executeUpdate());
                stored.setDemographicNo(2);
            }
            request.getSession().setAttribute("casemgmtNoteLock1",
                    "cache-zero-foreign".equals(boundary) ? sharedForeignZero : stored);
        }
        if (boundary.startsWith("cache")) {
            // Classic callers can omit the token as well as noteId: retain the patient's legacy capture.
            MockHttpServletRequest legacy = new MockHttpServletRequest("POST", "/CaseManagementEntry");
            legacy.setSession(request.getSession());
            legacy.setParameter("demographicNo", "1");
            request = legacy;
            action.request = request;
        }
        request.setParameter("method", operation);
        request.setParameter("noteId", Long.toString(selectedId));
        if (boundary.startsWith("cache")) {
            request.removeParameter("noteId");
            if ("cache-null".equals(boundary)) request.setParameter("noteId", "null");
        }
        if ("get".equals(boundary)) request.setMethod("GET");
        Object cachedBefore = request.getSession().getAttribute("casemgmtNoteLock1");
        Snapshot clinicalBefore = snapshot();
        List<List<String>> sharedForeignBefore = sharedForeignZero == null ? List.of() : storedLockRows(sharedForeignZero.getId());
        List<List<String>> allLocksBefore = tx().execute(status -> raw("SELECT * FROM casemgmt_note_lock WHERE id IS NOT NULL ORDER BY id"));
        Set<Long> existingIds = new HashSet<>(tx().execute(status -> entityManager.createQuery(
                "select l.id from CasemgmtNoteLock l", Long.class).getResultList()));
        Throwable failure = catchThrowable(() -> tx().executeWithoutResult(status -> {
            try {
                if (dispatch) action.execute();
                else if (update) action.updateNoteLock();
                else action.isNoteEdited();
            } catch (RuntimeException e) { throw e; }
            catch (Exception e) { throw new IllegalStateException(e); }
        }));
        // Record only newly created rows from this invocation, before any assertion can fail.
        long exactId = selectedId;
        tx().executeWithoutResult(status -> entityManager.createQuery(
                "from CasemgmtNoteLock l where l.demographicNo=1 and l.noteId=:note and l.providerNo='999998'", CasemgmtNoteLock.class)
                .setParameter("note", exactId).getResultList().stream().map(CasemgmtNoteLock::getId)
                .filter(id -> !existingIds.contains(id)).forEach(ownedLockIds::add));
        boolean foreignProvider = "foreign-provider".equals(boundary);
        boolean allowed = List.of("allowed", "other-session", "zero", "minus-one", "zero-new", "cache", "cache-null", "cache-zero-shared").contains(boundary)
                || (foreignProvider && !update);
        if (!allowed || contextDenied || foreignProvider || "other-session".equals(boundary) && !update) {
            List<List<String>> allLocksAfter = tx().execute(status -> raw("SELECT * FROM casemgmt_note_lock WHERE id IS NOT NULL ORDER BY id"));
            assertThat(allLocksAfter).as("refused native operation must preserve every actual lock row").isEqualTo(allLocksBefore);
            assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isSameAs(cachedBefore);
        }
        if (allowed && !update) {
            String expected = foreignProvider ? "other" : List.of("other-session", "zero", "minus-one").contains(boundary) ? "user" : "unlocked";
            assertThat(response.getContentAsString()).contains("\"isNoteEdited\":\"" + expected + "\"");
        }
        if (contextDenied) assertThat(failure).isInstanceOf(SecurityException.class);
        else {
            assertThat(failure).isNull();
            assertThat(response.getStatus()).isEqualTo(allowed ? 200 : "get".equals(boundary) ? 405 : 403);
        }
        assertThat(snapshot()).isEqualTo(clinicalBefore);
        if (sharedForeignZero != null) assertThat(storedLockRows(sharedForeignZero.getId())).isEqualTo(sharedForeignBefore);
        assertThat(request.getSession().getAttribute(editorKey)).isSameAs(form);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(original.getNote()).isEqualTo(marker + " original");
        if (allowed && !contextDenied && !foreignProvider && !("other-session".equals(boundary) && !update)) {
            CasemgmtNoteLock stored = tx().execute(status -> "cache-zero-shared".equals(boundary)
                    ? storedLocks.find(((CasemgmtNoteLock) cachedBefore).getId()) : storedLocks.findByNoteDemo(1, exactId));
            assertThat(stored).isNotNull();
            assertThat(stored.getProviderNo()).isEqualTo("999998");
            if (update || "allowed".equals(boundary) || "zero-new".equals(boundary)) {
                assertThat(stored.getSessionId()).isEqualTo(request.getSession().getId());
                assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isInstanceOf(CasemgmtNoteLock.class);
            }
        }
    }

    static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> noteLockRenewalCases() {
        return java.util.stream.Stream.of(false, true).flatMap(dispatch ->
                java.util.stream.Stream.of("held", "held-new-note", "recent", "other-session", "other-provider", "released",
                        "other-note-selected", "get", "chart-write", "note-read", "record", "malformed", "forged")
                        .map(boundary -> org.junit.jupiter.params.provider.Arguments.of(dispatch, boundary)));
    }

    /**
     * The editor's keep-alive (method=renewNoteLock) moves the lease time of a lock this session
     * holds and changes nothing else: it never takes a lock, never touches another holder's row
     * and never writes clinical data. A lock this session no longer holds is not an error for a
     * report that only asks: it answers 200, marked as lost when the editor still shows that note.
     */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("noteLockRenewalCases")
    void shouldRenewOnlyTheLeaseThisSessionHolds_whenTheEditorReportsItIsStillOpen(boolean dispatch, String boundary)
            throws Exception {
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        SecurityInfoManager security = (SecurityInfoManager) ReflectionTestUtils.getField(action, "securityInfoManager");
        for (String module : List.of("_demographic", "_eChart", "_casemgmt.notes")) {
            when(security.hasPrivilege(login, module, "r", "1")).thenReturn(true);
        }
        when(security.hasPrivilege(login, "_demographic", "r", (String) null)).thenReturn(true);
        when(security.hasPrivilege(login, "_demographic", "w", (String) null)).thenReturn(true);
        target.setAdmissionManager(admissions);
        ReflectionTestUtils.setField(action, "casemgmtNoteLockDao", storedLocks);
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        beans.when(() -> SpringUtils.getBean(CasemgmtNoteLockDao.class)).thenReturn(storedLocks);
        boolean newNote = "held-new-note".equals(boundary);
        long selectedId = newNote ? 0L : originalId;
        if (newNote) form.setCaseNote(new CaseManagementNote());
        if ("other-note-selected".equals(boundary)) form.setCaseNote(anotherStoredNote());
        Date renewedBefore = new Date(System.currentTimeMillis() - ("recent".equals(boundary) ? 5_000L : 120_000L));
        CasemgmtNoteLock stored = storeLock(selectedId, "other-provider".equals(boundary) ? "999997" : "999998",
                "other-session".equals(boundary) ? "another-window-session" : request.getSession().getId(), renewedBefore);
        if ("released".equals(boundary) || "other-note-selected".equals(boundary)) {
            tx().executeWithoutResult(status -> entityManager.createQuery("delete CasemgmtNoteLock l where l.id=:id")
                    .setParameter("id", stored.getId()).executeUpdate());
        }
        request.getSession().setAttribute("casemgmtNoteLock1", stored);
        if ("record".equals(boundary)) when(security.isAllowedAccessToPatientRecord(login, 1)).thenReturn(false);
        if ("chart-write".equals(boundary)) when(security.hasPrivilege(login, "_eChart", "w", "1")).thenReturn(false);
        if ("note-read".equals(boundary)) when(security.hasPrivilege(login, "_casemgmt.notes", "r", "1")).thenReturn(false);
        if ("forged".equals(boundary)) request.setParameter(ChartProgramContext.PARAMETER, "forged.context");
        if ("get".equals(boundary)) request.setMethod("GET");
        request.setParameter("method", "renewNoteLock");
        // An unsaved note's field holds "0" followed by a random number in the page.
        request.setParameter("noteId", "malformed".equals(boundary) ? "12abc" : newNote ? "0.4711" : Long.toString(selectedId));
        Snapshot clinicalBefore = snapshot();
        List<List<String>> locksBefore = tx().execute(status -> raw("SELECT * FROM casemgmt_note_lock WHERE id IS NOT NULL ORDER BY id"));

        Throwable failure = catchThrowable(() -> tx().executeWithoutResult(status -> {
            try {
                if (dispatch) action.execute();
                else action.renewNoteLock();
            } catch (RuntimeException e) { throw e; }
            catch (Exception e) { throw new IllegalStateException(e); }
        }));

        assertThat(snapshot()).isEqualTo(clinicalBefore);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isSameAs(stored);
        List<List<String>> locksAfter = tx().execute(status -> raw("SELECT * FROM casemgmt_note_lock WHERE id IS NOT NULL ORDER BY id"));
        if ("forged".equals(boundary)) {
            assertThat(failure).isInstanceOf(SecurityException.class);
            assertThat(locksAfter).isEqualTo(locksBefore);
            return;
        }
        assertThat(failure).isNull();
        if ("held".equals(boundary) || newNote) {
            assertThat(response.getStatus()).isEqualTo(204);
            assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isNull();
            assertThat(locksAfter).hasSameSizeAs(locksBefore);
            CasemgmtNoteLock renewed = tx().execute(status -> storedLocks.find(stored.getId()));
            assertThat(renewed.getLockAcquired()).isAfter(new Date(renewedBefore.getTime() + 60_000L));
            assertThat(renewed.getProviderNo()).isEqualTo("999998");
            assertThat(renewed.getSessionId()).isEqualTo(request.getSession().getId());
            assertThat(renewed.getNoteId()).isEqualTo(selectedId);
            assertThat(renewed.getDemographicNo()).isEqualTo(1);
            return;
        }
        // Every other answer leaves each lock row exactly as it was.
        assertThat(locksAfter).isEqualTo(locksBefore);
        switch (boundary) {
            case "recent" -> assertThat(response.getStatus()).isEqualTo(204);
            case "other-session", "other-provider", "released" -> {
                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isEqualTo("true");
            }
            case "other-note-selected" -> {
                // The editor has moved on to another note: a late report is not a lost lock.
                assertThat(response.getStatus()).isEqualTo(200);
                assertThat(response.getHeader("X-Carlos-Note-Lock-Lost")).isNull();
            }
            case "get" -> assertThat(response.getStatus()).isEqualTo(405);
            case "malformed" -> assertThat(response.getStatus()).isEqualTo(400);
            default -> assertThat(response.getStatus()).isEqualTo(403);
        }
        if (!"recent".equals(boundary)) assertThat(response.getHeader("X-Carlos-Note-Lock-Lost"))
                .isEqualTo(List.of("other-session", "other-provider", "released").contains(boundary) ? "true" : null);
    }

    private CasemgmtNoteLock storeLock(Long noteId, String provider, String sessionId) {
        return storeLock(noteId, provider, sessionId, new Date());
    }

    private CasemgmtNoteLock storeLock(Long noteId, String provider, String sessionId, Date renewed) {
        return storeLock(1, noteId, provider, sessionId, renewed);
    }

    private CasemgmtNoteLock storeLock(int demographicNo, Long noteId, String provider, String sessionId, Date renewed) {
        return tx().execute(status -> {
            CasemgmtNoteLock owned = new CasemgmtNoteLock();
            owned.setDemographicNo(demographicNo);
            owned.setNoteId(noteId);
            owned.setProviderNo(provider);
            owned.setSessionId(sessionId);
            owned.setIpAddress("127.0.0.1");
            owned.setLockAcquired(renewed);
            storedLocks.persist(owned);
            entityManager.flush();
            ownedLockIds.add(owned.getId());
            entityManager.detach(owned);
            return owned;
        });
    }

    private List<List<String>> storedLockRows(Long... ids) {
        return tx().execute(status -> raw("SELECT * FROM casemgmt_note_lock WHERE id IN ("
                + String.join(",", Arrays.stream(ids).map(String::valueOf).toList()) + ") ORDER BY id"));
    }

    private CheckBoxBean prepareIssueDeletion() {
        CheckBoxBean checkbox = prepareFullIssueSave(true, false);
        // Native Delete is offered only for an issue not referenced by any saved note.
        tx().executeWithoutResult(status -> entityManager.find(CaseManagementNote.class, originalId).getIssues().clear());
        original.getIssues().clear();
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        SecurityInfoManager security = (SecurityInfoManager) ReflectionTestUtils.getField(action, "securityInfoManager");
        when(security.hasPrivilege(login, "_demographic", "r", "1")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.issues", "w", "1")).thenReturn(true);
        request.setParameter("caseIssueId", Long.toString(caseIssueId));
        return checkbox;
    }

    @Test
    void shouldPreserveHistoricalAssociations_whenAnUnusedIssueWasLinkedAfterTheEditorOpened() throws Exception {
        prepareIssueDeletion();
        tx().executeWithoutResult(status -> entityManager.find(CaseManagementNote.class, originalId)
                .getIssues().add(entityManager.find(CaseManagementIssue.class, caseIssueId)));
        Snapshot before = snapshot();

        action.issueDelete();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(snapshot()).isEqualTo(before);
        tx().executeWithoutResult(status -> assertThat(caseManagementNoteDAO.getNote(originalId).getIssues())
                .extracting(CaseManagementIssue::getId).containsExactly(caseIssueId));
        assertThat(form.getIssueCheckList()).hasSize(1);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(request.getSession().getAttribute(ChartProgramContext.formKey(request, "1"))).isSameAs(form);
    }

    @ParameterizedTest
    @ValueSource(strings = {"success", "stale", "runtime", "checked"})
    void shouldCommitOrRollBackRealCaisiCppWithIssueDeletion_whenSavingTheRequiredRevision(String scenario) throws Exception {
        prepareIssueDeletion();
        CaseManagementCPP backup = tx().execute(status -> {
            CaseManagementCPP stored = cpps.getCPP("1");
            if (stored == null) return null;
            CaseManagementCPP copy = new CaseManagementCPP();
            org.springframework.beans.BeanUtils.copyProperties(stored, copy);
            return copy;
        });
        Long seededCppId = tx().execute(status -> {
            CaseManagementCPP stored = cpps.getCPP("1");
            if (stored == null) {
                stored = new CaseManagementCPP();
                stored.setDemographic_no("1");
                stored.setUpdate_date(new Date());
            }
            stored.setProviderNo("999998");
            stored.setOngoingConcerns("Compact transaction issue\n");
            stored.setMedicalHistory("");
            stored.setReminders(marker + " retained reminder");
            // Identity generation can insert immediately. Populate the required provider first.
            if (stored.getId() == null) entityManager.persist(stored);
            CaseManagementIssue issue = entityManager.find(CaseManagementIssue.class, caseIssueId);
            issue.setMajor(true);
            issue.setResolved(true);
            entityManager.flush();
            return stored.getId();
        });
        var securityRoles = mock(io.github.carlos_emr.carlos.commn.dao.SecRoleDao.class);
        when(securityRoles.findAllNames()).thenReturn(List.of("doctor"));
        target.setSecRoleDao(securityRoles);
        target.setProgramAccessDAO(mock(io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO.class));
        try {
            if ("stale".equals(scenario)) {
                tx().executeWithoutResult(status -> {
                    CaseManagementNote concurrent = original.copyForRevision();
                    concurrent.setNote(marker + " concurrent");
                    caseManagementNoteDAO.saveNote(concurrent);
                });
            }
            Snapshot before = snapshot();
            List<List<String>> cppBefore = tx().execute(status -> raw("SELECT * FROM casemgmt_cpp WHERE id=" + seededCppId));
            Exception failure = "checked".equals(scenario)
                    ? new IOException("Synthetic checked failure after real CPP and issue writes")
                    : new IllegalStateException("Synthetic runtime failure after real CPP and issue writes");
            if ("runtime".equals(scenario) || "checked".equals(scenario)) {
                doAnswer(call -> {
                    entityManager.flush();
                    assertThat(entityManager.find(CaseManagementIssue.class, caseIssueId)).isNull();
                    CaseManagementCPP written = cpps.getCPP("1");
                    assertThat(written.getReminders()).isEqualTo(marker + " retained reminder");
                    assertThat(raw("SELECT * FROM casemgmt_note WHERE note LIKE :marker", Map.of("marker", marker + "%"))).hasSize(2);
                    throw failure;
                }).when(target).getLinkByTableIdDesc(CaseManagementNoteLink.CASEMGMTNOTE, originalId);
                assertThatThrownBy(action::issueDelete).isSameAs(failure);
            } else {
                action.issueDelete();
            }
            if ("success".equals(scenario)) {
                assertThat(response.getStatus()).isEqualTo(200);
                tx().executeWithoutResult(status -> {
                    assertThat(entityManager.find(CaseManagementIssue.class, caseIssueId)).isNull();
                    CaseManagementCPP committed = cpps.getCPP("1");
                    assertThat(committed.getOngoingConcerns()).isEqualTo("Compact transaction issue\n");
                    assertThat(committed.getReminders()).isEqualTo(marker + " retained reminder");
                });
                assertThat(snapshot().notes()).hasSize(2);
                assertThat(snapshot().drafts()).containsExactlyElementsOf(otherDrafts(before));
            } else {
                assertThat(snapshot()).isEqualTo(before);
                List<List<String>> cppAfter = tx().execute(status -> raw("SELECT * FROM casemgmt_cpp WHERE id=" + seededCppId));
                assertThat(cppAfter).isEqualTo(cppBefore);
                assertThat(request.getSession().getAttribute(ChartProgramContext.formKey(request, "1"))).isSameAs(form);
                assertThat(form.getCaseNote()).isSameAs(original);
                assertThat(form.getIssueCheckList()).hasSize(1);
                if ("stale".equals(scenario)) assertThat(response.getStatus()).isEqualTo(409);
            }
        } finally {
            tx().executeWithoutResult(status -> {
                if (backup != null) entityManager.merge(backup);
                else entityManager.remove(entityManager.find(CaseManagementCPP.class, seededCppId));
            });
        }
    }

    @Test
    void shouldDeleteOnlyTheSelectedPrimaryIssue_whenAnotherProgramHasTheSameCatalogIssue() throws Exception {
        prepareIssueDeletion();
        Long otherId = tx().execute(status -> {
            CaseManagementIssue other = new CaseManagementIssue();
            other.setDemographic_no(1);
            other.setIssue_id(lookupId);
            other.setIssue(entityManager.find(Issue.class, lookupId));
            other.setProgram_id(9);
            other.setType("doctor");
            entityManager.persist(other);
            return other.getId();
        });
        try {
            List<List<String>> otherBefore = tx().execute(status -> raw("SELECT * FROM casemgmt_issue WHERE id=" + otherId));

            assertThat(action.issueDelete()).isEqualTo("view");

            assertThat(response.getStatus()).isEqualTo(200);
            List<List<String>> otherAfter = tx().execute(status -> raw("SELECT * FROM casemgmt_issue WHERE id=" + otherId));
            assertThat(otherAfter).isEqualTo(otherBefore);
            tx().executeWithoutResult(status -> assertThat(entityManager.find(CaseManagementIssue.class, caseIssueId)).isNull());
        } finally {
            tx().executeWithoutResult(status -> entityManager.remove(entityManager.find(CaseManagementIssue.class, otherId)));
        }
    }

    private CheckBoxBean prepareFullIssueSave(boolean modern, boolean freshIssue) {
        prepareFullSave(submittedText);
        request.getSession().setAttribute("newCaseManagement", String.valueOf(modern));
        Issue catalog = tx().execute(status -> {
            if (!freshIssue) return entityManager.find(Issue.class, lookupId);
            Issue created = new Issue();
            created.setCode("PND" + UUID.randomUUID().toString().substring(0, 8));
            created.setDescription("Pending full save issue");
            created.setRole("doctor");
            created.setType("system");
            issueDAO.saveIssue(created);
            entityManager.flush();
            pendingLookupId = created.getId();
            return created;
        });
        CaseManagementIssue inputIssue = new CaseManagementIssue();
        inputIssue.setId(freshIssue ? null : caseIssueId);
        inputIssue.setDemographic_no(1);
        inputIssue.setIssue_id(catalog.getId());
        inputIssue.setIssue(catalog);
        inputIssue.setProgram_id(freshIssue ? 7 : 8);
        inputIssue.setType("doctor");
        CheckBoxBean checkbox = new CheckBoxBean();
        checkbox.setIssue(inputIssue);
        checkbox.setChecked("on");
        var display = checkbox.getIssueDisplay();
        display.setCode(catalog.getCode());
        display.setDescription(catalog.getDescription());
        display.setWriteAccess(true);
        display.setAcute("acute");
        display.setCertain("certain");
        display.setMajor("major");
        display.setResolved("resolved");
        form.setIssueCheckList(new ArrayList<>(List.of(checkbox)));
        request.setParameter("issueCheckList[0].checked", "on");
        request.setParameter("renderedIssueIdentity", "", renderedIdentity(checkbox));
        return checkbox;
    }

    private static String renderedIdentity(CheckBoxBean checkbox) {
        CaseManagementIssue issue = checkbox.getIssue();
        return java.util.Objects.toString(issue.getId(), "") + ":" + issue.getIssue_id();
    }

    private void prepareFullSave(String rawNote) {
        request.setParameter("noteId", form.getCaseNote().getId() == null ? "0" : form.getCaseNote().getId().toString());
        form.setIssueCheckList(new ArrayList<>());
        request.setParameter("renderedIssueIdentity", "");
        request.getSession().setAttribute("newCaseManagement", "true");
        request.setParameter("caseNote_note", rawNote);
        action.setObservation_date("14-Oct-2026 10:00");
        doReturn(rawNote).when(action).getCaseNote_note();
        doReturn("Owned patient").when(action).getDemoName(anyString());
        doReturn("46").when(action).getDemoAge(anyString());
        doReturn("1980-01-02").when(action).getDemoDOB(anyString());
        doReturn("Note saved").when(action).getText("note.saved");
        doNothing().when(action).addActionMessage(anyString());
    }

    private void seedFullSaveDurations() {
        tx().executeWithoutResult(status -> {
            CaseManagementNote stored = entityManager.find(CaseManagementNote.class, originalId);
            stored.setHourOfEncounterTime(5);
            stored.setMinuteOfEncounterTime(6);
        });
        original.setHourOfEncounterTime(5);
        original.setMinuteOfEncounterTime(6);
    }

    private void assertDurations(CaseManagementNote note, Integer hours, Integer minutes) {
        assertThat(note.getHourOfEncounterTime()).isEqualTo(hours);
        assertThat(note.getMinuteOfEncounterTime()).isEqualTo(minutes);
    }

    private void setSigned(boolean signed) {
        original.setSigned(signed);
        tx().executeWithoutResult(status -> entityManager.createQuery("update CaseManagementNote n set n.signed=:signed where n.id=:id")
                .setParameter("signed", signed).setParameter("id", originalId).executeUpdate());
    }

    private void useOrigin(boolean legacy) {
        if (legacy) {
            request.removeAttribute(ChartProgramContext.class.getName() + ".requestContext");
            request.getSession().setAttribute(ChartProgramContext.formKey(request, "1"), form);
        } else {
            request.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(request));
            MockHttpServletRequest other = new MockHttpServletRequest();
            other.setSession(request.getSession());
            other.setParameter("demographicNo", "1");
            ChartProgramContext.remember(other, "8");
        }
    }

    private void seedDraft(String provider, int patient, int program, String text) {
        seedDraft(provider, patient, program, originalId, text);
    }

    private void seedDraft(String provider, int patient, int program, Long noteId, String text) {
        CaseManagementTmpSave draft = new CaseManagementTmpSave();
        draft.setProviderNo(provider);
        draft.setDemographicNo(patient);
        draft.setProgramId(program);
        draft.setNoteId(Math.toIntExact(noteId));
        draft.setNote(marker + " " + text);
        draft.setUpdateDate(new Date(1_700_000_000_000L));
        entityManager.persist(draft);
        entityManager.flush();
        draftIds.add(draft.getId());
    }

    private TransactionTemplate tx() { return new TransactionTemplate(transactionManager); }

    private Snapshot snapshot() {
        return tx().execute(status -> new Snapshot(
                raw("SELECT * FROM casemgmt_note WHERE note LIKE :marker ORDER BY note_id", Map.of("marker", marker + "%")),
                raw("SELECT * FROM casemgmt_issue WHERE id=" + caseIssueId
                        + (pendingLookupId == null ? "" : " OR issue_id=" + pendingLookupId) + " ORDER BY id"),
                raw("SELECT * FROM casemgmt_tmpsave WHERE id IN (" + String.join(",", draftIds.stream().map(String::valueOf).toList()) + ") ORDER BY id"),
                List.of(raw("SELECT * FROM provider WHERE provider_no IN ('999998','999997') ORDER BY provider_no"),
                        raw("SELECT * FROM demographic WHERE demographic_no IN (1,2) ORDER BY demographic_no"))));
    }

    @SuppressWarnings("unchecked")
    private List<List<String>> raw(String query) {
        return raw(query, Map.of());
    }

    @SuppressWarnings("unchecked")
    private List<List<String>> raw(String query, Map<String, Object> parameters) {
        var statement = entityManager.createNativeQuery(query);
        parameters.forEach(statement::setParameter);
        List<Object[]> rows = statement.getResultList();
        return rows.stream().map(row -> Arrays.stream(row).map(value -> {
            if (value == null) return (String) null;
            try {
                if (value instanceof Clob clob) return clob.getSubString(1, Math.toIntExact(clob.length()));
                if (value instanceof java.sql.Blob blob) return HexFormat.of().formatHex(blob.getBytes(1, Math.toIntExact(blob.length())));
                if (value instanceof byte[] bytes) return HexFormat.of().formatHex(bytes);
                return value.toString();
            }
            catch (java.sql.SQLException failure) { throw new IllegalStateException(failure); }
        }).toList()).toList();
    }

    private List<List<String>> otherDrafts(Snapshot before) {
        // The run-specific exact text identifies our captured origin row regardless of
        // physical column order; every field of each unrelated row is compared intact.
        return before.drafts().stream().filter(row -> !row.contains(marker + " Originating draft")).toList();
    }

    private static ProgramProvider membership(long id, String name) {
        Secrole role = new Secrole();
        role.setId(id);
        role.setName(name);
        ProgramProvider provider = new ProgramProvider();
        provider.setRole(role);
        return provider;
    }

    private record Snapshot(List<List<String>> notes, List<List<String>> issues,
                            List<List<String>> drafts, List<List<List<String>>> identities) { }
}
