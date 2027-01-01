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
import io.github.carlos_emr.carlos.PMmodule.model.ProgramAccess;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.utility.ProgramAccessCache;
import io.github.carlos_emr.carlos.PMmodule.utility.RoleCache;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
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

import java.io.IOException;
import java.sql.Clob;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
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
    private Long ownedCppId;
    private final List<Long> otherLookupIds = new ArrayList<>();
    private Long originalId;
    private Long caseIssueId;
    private CaseManagementNote original;
    private CaseManagementEntryFormBean form;
    private CaseManagementEntryController action;
    private CaseManagementIssueController issueAction;
    private CaseManagementNoteLockController lockAction;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private CaseManagementManagerImpl target;
    private CaseManagementManager manager;
    private CasemgmtNoteLockDao locks;
    private CasemgmtNoteLock lock;
    private ProgramManager programs;
    private AdmissionManager admissions;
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
            entityManager.persist(lookup);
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
            CaseManagementNote source = new CaseManagementNote();
            source.setDemographic_no("1");
            source.setProviderNo("999998");
            source.setProgram_no("8");
            source.setReporter_program_team("83");
            source.setReporter_caisi_role("801");
            source.setUuid(UUID.randomUUID().toString());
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
        target.setProgramProviderDao(memberships);
        target.setProgramAccessDAO(mock(io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO.class));
        target.setDemographicDao(mock(DemographicDao.class));
        var issueAccess = mock(io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO.class);
        var issueRoleAccess = mock(RoleProgramAccessDAO.class);
        when(issueRoleAccess.hasAccess(matches("write .+ issues"), anyLong())).thenReturn(true);
        target.setRoleProgramAccessDAO(issueRoleAccess);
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

        request = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        response = new MockHttpServletResponse();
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
        locks = mock(CasemgmtNoteLockDao.class);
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
            copy.setResolved(true);
            return copy;
        });
        CheckBoxBean checkbox = new CheckBoxBean();
        checkbox.setIssue(staged);
        checkbox.setChecked("off");
        form.setIssueCheckList(new ArrayList<>(List.of(checkbox)));
        request.setParameter("renderedIssueIdentity", "", renderedIdentity(checkbox));
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "1"), form);
        Admission admission = new Admission();
        admission.setTeamId(73);
        when(admissions.getAdmission("7", 1)).thenReturn(admission);
        Admission storedAdmission = new Admission();
        storedAdmission.setTeamId(83);
        when(admissions.getAdmission("8", 1)).thenReturn(storedAdmission);
        action = editor(locks);
    }

    private CaseManagementEntryController editor(CasemgmtNoteLockDao locks, Object... replaced) {
        List<Object> collaborators = new ArrayList<>(List.of(manager, security, locks, caseManagementIssueDAO, issueDAO,
                caseManagementNoteDAO, programs, admissions));
        collaborators.addAll(List.of(replaced));
        Object[] args = collaborators.toArray();
        Object[] nonProgramArgs = collaborators.stream().filter(c -> c != programs).toArray();
        issueAction = newController(CaseManagementIssueController.class, nonProgramArgs);
        lockAction = newController(CaseManagementNoteLockController.class, nonProgramArgs);
        return newController(CaseManagementEntryController.class, args);
    }

    /** The editor and the save take the note lock from its table instead of a mock. */
    private void useStoredLocks() {
        ReflectionTestUtils.setField(target, "casemgmtNoteLockDao", storedLocks);
        action = editor(storedLocks);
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
            if (ownedCppId != null) entityManager.createQuery("delete CaseManagementCPP c where c.id = :id")
                    .setParameter("id", ownedCppId).executeUpdate();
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
            List<Long> lookups = new ArrayList<>(otherLookupIds);
            lookups.addAll(java.util.Arrays.asList(pendingLookupId, lookupId));
            for (Long lookup : lookups) {
                if (lookup == null) continue;
                // Eager note loading has materialized these owned issues. Remove the
                // entities too, so none remains managed when its catalog row is removed.
                for (CaseManagementIssue issue : entityManager.createQuery(
                        "from CaseManagementIssue i where i.issue_id=:lookup", CaseManagementIssue.class)
                        .setParameter("lookup", lookup).getResultList()) {
                    entityManager.remove(issue);
                }
            }
            if (caseIssueId != null) {
                CaseManagementIssue remaining = entityManager.find(CaseManagementIssue.class, caseIssueId);
                if (remaining != null) entityManager.remove(remaining);
            }
            entityManager.flush();
            for (Long lookup : lookups) {
                if (lookup != null) entityManager.remove(entityManager.find(Issue.class, lookup));
            }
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

        assertThat(action.ajaxsave(request, response)).isEqualTo("casemgmt/noteIssueList");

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
        for (int turn = 1; turn <= 3; turn++) {
            request.setParameter("note", marker + " words typed by turn " + turn);
            action.autosave(request, response);
            assertThat(response.getStatus()).isEqualTo(200);
            String stored = response.getHeader("X-Carlos-Encounter-Draft-Id");
            draftIds.add(Integer.valueOf(stored));
            if (turn != lost) request.setParameter("encounterDraftId", stored);
        }
        assertThat(snapshot().drafts()).as("each autosave replaces the one before").hasSize(otherDrafts.size() + 1);

        if (fullSave) {
            prepareFullSave(submittedText);
            assertThat(action.save(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        } else {
            assertThat(action.ajaxsave(request, response)).isEqualTo("casemgmt/noteIssueList");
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
            assertThat(action.save(request, response)).isEqualTo("casemgmt/CaseManagementEntry");
        } else {
            assertThat(action.ajaxsave(request, response)).isEqualTo("casemgmt/noteIssueList");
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

        assertThatThrownBy(() -> action.ajaxsave(request, response)).hasStackTraceContaining("FAKE link failure");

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
        action = editor(locks, groups, preferences);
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

        assertThat(action.ajaxsave(request, response)).isNull();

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

        assertThatThrownBy(() -> action.ajaxsave(request, response)).isInstanceOf(IllegalStateException.class).hasMessage("Compact cleanup failed");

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

        assertThat(action.ajaxsave(request, response)).isEqualTo("casemgmt/noteIssueList");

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

        assertThat(action.ajaxsave(request, response)).isNull();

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

        assertThat(action.ajaxsave(request, response)).isEqualTo("casemgmt/noteIssueList");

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
        assertThat(manager.filterNotes(null, "999998", List.of(saved), "7")).containsExactly(saved);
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

        assertThat(action.ajaxsave(request, response)).isEqualTo("casemgmt/noteIssueList");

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

        assertThat(action.ajaxsave(request, response)).isNull();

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

        assertThat("save".equals(operation) ? action.save(request, response) : action.saveAndExit(request, response))
                .isEqualTo("save".equals(operation) ? "casemgmt/CaseManagementEntry" : "casemgmt/close");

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
        useStoredLocks();
        prepareFullIssueSave(true, false);
        lock = storeLock(originalId, "999998", request.getSession().getId());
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

        assertThatThrownBy(() -> action.saveAndExit(request, response)).isSameAs(failure);
        assertThat(snapshot()).as("the first click stored nothing").isEqualTo(before);

        assertThat(sendSameFormAgain().saveAndExit(request, response)).isNull();
        String billing = response.getRedirectedUrl();
        Snapshot saved = snapshot();
        assertThat(saved.notes()).hasSize(before.notes().size() + 1);
        assertThat(billing).startsWith("/billing?").contains("&dxCode=CMP");
        assertThat(request.getSession().getAttribute(ChartProgramContext.formKey(request, "1"))).isNull();

        assertThat(sendSameFormAgain().saveAndExit(request, response)).isNull();
        assertThat(response.getRedirectedUrl()).isEqualTo(billing);
        assertThat(snapshot()).as("the last click stored nothing").isEqualTo(saved);
        assertThat(storedLockRows(lock.getId())).isEmpty();
    }

    private CaseManagementEntryController sendSameFormAgain() {
        MockHttpServletRequest next = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        next.setSession(request.getSession());
        request.getParameterMap().forEach(next::setParameter);
        request = next;
        response = new MockHttpServletResponse();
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

        assertThat("save".equals(operation) ? action.save(request, response) : action.saveAndExit(request, response)).isEqualTo("casemgmt/closeWithError");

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
            assertThatThrownBy(() -> action.save(request, response)).isSameAs(failure);
            assertThat(snapshot()).isEqualTo(before);
            assertThat(input.getIssue()).isSameAs(inputIssue);
            assertThat(inputIssue.getId()).isEqualTo(freshIssue ? null : caseIssueId);
            doCallRealMethod().when(target).getLinkByTableIdDesc(CaseManagementNoteLink.CASEMGMTNOTE, originalId);
        }
        if ("stale".equals(scenario)) {
            assertThat(action.save(request, response)).isEqualTo("casemgmt/closeWithError");
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(snapshot()).isEqualTo(before);
            assertThat(input.getIssue()).isSameAs(inputIssue);
            assertThat(inputIssue.getId()).isEqualTo(freshIssue ? null : caseIssueId);
            verify(locks, never()).pointAtRevision(any(), any(), any(), any());
            return;
        }

        assertThat(action.save(request, response)).isEqualTo("casemgmt/CaseManagementEntry");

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

        assertThat(action.ajaxsave(request, response)).isEqualTo("casemgmt/noteIssueList");

        assertThat(response.getStatus()).isEqualTo(200);
        assertListedIssueWrite(before, start, linked, changed);
    }

    @ParameterizedTest(name = "full form {0}, ticked {1}, may not write the issue {2}")
    @CsvSource({"false,false,false", "false,true,false", "true,false,false", "true,true,false", "true,true,true"})
    void shouldLeaveTheNewDiagnosisInPlace_whenTheEditorStillListsTheReplacedOne(boolean fullForm, boolean ticked,
            boolean readOnly) throws Exception {
        CheckBoxBean listed = openEditor(fullForm, ticked);
        listed.getIssueDisplay().setWriteAccess(!readOnly);
        if (readOnly) {
            listed.setChecked("on");
            request.removeParameter("issueCheckList[0].checked"); // A disabled native checkbox is not serialized.
        }
        request.setParameter("includeIssue", "on");
        replaceTheDiagnosisMeanwhile();

        saveTheNote(fullForm);

        tx().executeWithoutResult(status -> {
            assertThat(storedIssuesOfThePatient()).containsExactly(caseIssueId + ":" + pendingLookupId);
            assertThat(cpps.getCPP("1").getOngoingConcerns()).isEqualTo("FAKE replacement\nFAKE unrelated line");
            CaseManagementNote saved = caseManagementNoteDAO.getNote(form.getCaseNote().getId());
            assertThat(saved.getId()).isNotEqualTo(originalId);
            assertThat(saved.getNote()).startsWith(submittedText).doesNotContain("Compact transaction issue");
            if (fullForm && ticked) assertThat(saved.getNote()).contains("FAKE replacement");
            assertThat(saved.getIssues()).extracting(CaseManagementIssue::getId)
                    .containsExactlyElementsOf(ticked ? List.of(caseIssueId) : List.of());
        });
        assertThat(form.getIssueCheckList()).singleElement().satisfies(entry -> {
            assertThat(renderedIdentity(entry)).isEqualTo(caseIssueId + ":" + pendingLookupId);
            assertThat(entry.getIssueDisplay().getDescription()).isEqualTo("FAKE replacement");
            assertThat(entry.getChecked()).isEqualTo(ticked ? "on" : "off");
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldWriteOnlyTheStatusThatThisEditorHasChanged_whenAnotherClinicianHasChangedMore(boolean fullForm) throws Exception {
        CheckBoxBean listed = openEditor(fullForm, true);
        listed.getIssue().setResolved(true);
        listed.getIssueDisplay().setResolved("resolved");
        setStatusMeanwhile("i.acute = true, i.type = 'nurse'");

        saveTheNote(fullForm);

        assertThat(storedStatus()).containsExactly("nurse", true, false, false, true);
        assertThat(form.getIssueCheckList()).singleElement().satisfies(entry -> {
            assertThat(entry.getIssueDisplay().getAcute()).isEqualTo("acute");
            assertThat(entry.getIssueDisplay().getResolved()).isEqualTo("resolved");
        });

        // What the first save has stored is no change of this editor any more.
        setStatusMeanwhile("i.resolved = false");
        // Two saves with this text do not fit into the history column of the test database.
        form.getCaseNote().setHistory("");
        tx().executeWithoutResult(status -> entityManager.createQuery("update CaseManagementNote n set n.history = '' where n.id = :id")
                .setParameter("id", form.getCaseNote().getId()).executeUpdate());
        request.setParameter("nId", form.getCaseNote().getId().toString());
        request.setParameter("noteId", form.getCaseNote().getId().toString());
        saveTheNote(fullForm);

        assertThat(storedStatus()).containsExactly("nurse", true, false, false, false);
    }

    /** The user has not chosen the deleted issue for this note, or may not write it. */
    @ParameterizedTest(name = "full form {0}, ticked {1}, may not write the issue {2}")
    @CsvSource({"false,false,false", "true,false,false", "false,true,true", "true,true,true"})
    void shouldSaveTheNoteWithoutTheIssue_whenAnotherClinicianHasDeletedIt(boolean fullForm, boolean ticked,
            boolean readOnly) throws Exception {
        unlinkTheIssue();
        Long alsoTicked = giveThePatient("FAKE second issue").getId();
        Long notTicked = giveThePatient("FAKE third issue").getId();
        List<CheckBoxBean> entries = openList(fullForm, ticked ? List.of(caseIssueId, alsoTicked) : List.of(alsoTicked));
        CheckBoxBean deleted = entries.getFirst();
        deleted.getIssueDisplay().setWriteAccess(!readOnly);
        if (readOnly) deleted.setChecked("on");
        deleteTheIssueMeanwhile();

        saveTheNote(fullForm);

        assertThat(linkedIssues()).containsExactly(alsoTicked);
        assertThat(storedIssues()).extracting(row -> row.split(":")[0])
                .containsExactly(alsoTicked.toString(), notTicked.toString());
        assertThat(form.getIssueCheckList()).extracting(entry -> entry.getIssueDisplay().getDescription() + " " + entry.getChecked())
                .containsExactly("FAKE second issue on", "FAKE third issue off");
    }

    /** The user has chosen this diagnosis for this note, so the note does not lose it without a word. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldStoreTheTickedIssueAgain_whenAnotherClinicianHasDeletedIt(boolean fullForm) throws Exception {
        unlinkTheIssue();
        setStatusMeanwhile("i.acute = true, i.major = true");
        Long notTicked = giveThePatient("FAKE second issue").getId();
        Long alsoTicked = giveThePatient("FAKE third issue").getId();
        openList(fullForm, List.of(caseIssueId, alsoTicked));
        deleteTheIssueMeanwhile();

        saveTheNote(fullForm);

        Long again = tx().execute(status -> caseManagementIssueDAO.findCandidatesByDemographicAndIssue(1, lookupId))
                .getFirst().getId();
        assertThat(again).isNotEqualTo(caseIssueId);
        assertThat(linkedIssues()).containsExactlyInAnyOrder(again, alsoTicked);
        assertThat(storedStatus(again)).containsExactly("doctor", true, false, true, false);
        assertThat(storedIssues()).extracting(row -> Long.valueOf(row.split(":")[0]))
                .containsExactly(notTicked, alsoTicked, again);
        assertThat(form.getIssueCheckList()).extracting(entry -> entry.getIssue().getId() + " " + entry.getChecked())
                .containsExactly(again + " on", notTicked + " off", alsoTicked + " on");
    }

    /** The chart can have the deleted diagnosis again: added anew, or in the place of another one that this editor lists. */
    @ParameterizedTest(name = "full form {0}, in the place of a listed one {1}")
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void shouldLinkTheIssueThatHasTheDiagnosisNow_whenTheTickedOneIsDeleted(boolean fullForm, boolean listed) throws Exception {
        unlinkTheIssue();
        CaseManagementIssue second = giveThePatient("FAKE second issue");
        openList(fullForm, List.of(caseIssueId));
        deleteTheIssueMeanwhile();
        Long now = tx().execute(status -> {
            CaseManagementIssue row = listed ? entityManager.find(CaseManagementIssue.class, second.getId())
                    : issueOfThePatient(entityManager.find(Issue.class, lookupId));
            row.setIssue_id(lookupId);
            row.setIssue(entityManager.find(Issue.class, lookupId));
            row.setResolved(true);
            entityManager.persist(row);
            return row.getId();
        });

        saveTheNote(fullForm);

        assertThat(linkedIssues()).containsExactly(now);
        assertThat(storedStatus(now)).containsExactly("doctor", false, false, false, true);
        List<String> stored = storedIssues();
        assertThat(stored).hasSize(listed ? 1 : 2).contains(now + ":" + lookupId);
        assertThat(form.getIssueCheckList()).hasSize(listed ? 1 : 2).first().satisfies(entry -> {
            assertThat(renderedIdentity(entry)).isEqualTo(now + ":" + lookupId);
            assertThat(entry.getChecked()).isEqualTo("on");
            assertThat(entry.getIssueDisplay().getResolved()).isEqualTo("resolved");
        });
    }

    /** A code does not name a diagnosis for good: another one can have the same code, and a code can be edited. */
    @ParameterizedTest(name = "full form {0}, code edited {1}")
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void shouldStoreTheSameDiagnosisAgain_whenItsCodeLeadsElsewhere(boolean fullForm, boolean edited) throws Exception {
        unlinkTheIssue();
        CaseManagementIssue other = giveThePatient("FAKE diagnosis of another system");
        openList(fullForm, List.of(caseIssueId));
        tx().executeWithoutResult(status -> {
            Issue ticked = entityManager.find(Issue.class, lookupId);
            if (edited) ticked.setCode("CMPEDITED");
            else entityManager.find(Issue.class, other.getIssue_id()).setCode(ticked.getCode());
        });
        deleteTheIssueMeanwhile();

        saveTheNote(fullForm);

        assertThat(linkedIssues()).singleElement().satisfies(row ->
                assertThat(storedIssues()).containsExactly(other.getId() + ":" + other.getIssue_id(), row + ":" + lookupId));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldLinkOneOfThem_whenThePatientStillHasTheDeletedDiagnosisTwice(boolean fullForm) throws Exception {
        unlinkTheIssue();
        openEditor(fullForm, true);
        List<Long> twice = Stream.of(1, 2).map(copy -> tx().execute(status -> {
            CaseManagementIssue row = issueOfThePatient(entityManager.find(Issue.class, lookupId));
            entityManager.persist(row);
            return row.getId();
        })).toList();
        deleteTheIssueMeanwhile();

        saveTheNote(fullForm);

        assertThat(storedIssues()).containsExactly(twice.getFirst() + ":" + lookupId, twice.getLast() + ":" + lookupId);
        assertThat(linkedIssues()).singleElement().isIn(twice);
    }

    /** The next try finds the issue deleted and stores it again. */
    @Test
    void shouldRefuseTheCompactSave_whenItsTickedIssueIsDeletedAtTheSameMoment() throws Exception {
        unlinkTheIssue();
        openEditor(false, true);
        List<CheckBoxBean> entries = form.getIssueCheckList();
        doAnswer(call -> {
            separateTx().executeWithoutResult(status -> entityManager.remove(entityManager.find(CaseManagementIssue.class, caseIssueId)));
            return call.callRealMethod();
        }).doCallRealMethod().when(target).saveCompactNoteRevision(any(), any(), anyList(), any());

        assertThat(action.ajaxsave(request, response)).isNull();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(form.getCaseNote()).isSameAs(original);
        assertThat(form.getIssueCheckList()).isSameAs(entries).hasSize(1);
        assertThat(storedIssues()).isEmpty();

        response = new MockHttpServletResponse();
        saveTheNote(false);

        assertThat(linkedIssues()).hasSize(1).doesNotContain(caseIssueId);
    }

    @ParameterizedTest(name = "full form {0}, chosen in the modern chart {1}")
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void shouldKeepTheStatusOfAnotherClinician_whenThisOneReplacesTheDiagnosis(boolean fullForm, boolean modernChart)
            throws Exception {
        CheckBoxBean listed = openEditor(fullForm, true);
        setStatusMeanwhile("i.acute = true, i.certain = true, i.major = true, i.resolved = true");
        Issue replacement = storeReplacement();

        sendFromTheSameWindow(modernChart ? "ajaxChangeDiagnosis" : "submitChangeDiagnosis", modernChart
                ? Map.of("newIssueId", replacement.getId().toString(), "ajax", "true",
                        "changeDiagnosisIssueId", caseIssueId + ":" + lookupId)
                : Map.of("change_diagnosis", "true", "issueId", replacement.getId().toString(),
                        "changeDiagnosisIssueId", caseIssueId + ":" + lookupId));

        List<String> shown = shownStatus(listed);
        request.setParameter("renderedIssueIdentity", "", renderedIdentity(listed));
        saveTheNote(fullForm);

        assertThat(storedIssues()).containsExactly(caseIssueId + ":" + pendingLookupId);
        // The type is that of the new diagnosis.
        assertThat(storedStatus()).containsExactly("system", true, true, true, true);
        assertThat(shown).containsExactly("acute", "certain", "major", "resolved");
        String ongoing = tx().execute(status -> cpps.getCPP("1").getOngoingConcerns());
        assertThat(ongoing).isEqualTo("FAKE replacement\nFAKE unrelated line");
    }

    /** The list has the issue, or another clinician has added it since the editor was opened. */
    @ParameterizedTest(name = "full form {0}, assigned in the modern chart {1}, listed {2}")
    @CsvSource({"false,false,true", "false,true,true", "true,false,true", "true,true,true",
            "false,false,false", "false,true,false", "true,false,false", "true,true,false"})
    void shouldOpenAResolvedIssueWithItsOtherMarks_whenItIsAssigned(boolean fullForm, boolean modernChart, boolean listed)
            throws Exception {
        setStatusMeanwhile("i.acute = true, i.certain = true, i.major = true, i.resolved = true");
        openEditor(fullForm, true);
        if (!listed) form.getIssueCheckList().clear();
        allowIssueChanges();
        form.setNewIssueCheckList(searchResult(tx().execute(status -> entityManager.find(Issue.class, lookupId))));

        sendFromTheSameWindow(modernChart ? "makeIssue" : "issueAdd", modernChart
                ? Map.of("newIssueId", lookupId.toString(), "ajax", "true")
                : Map.of("issueId", lookupId.toString()));

        assertThat(form.getIssueCheckList()).singleElement()
                .satisfies(entry -> assertThat(entry.getChecked()).isEqualTo("on"));
        List<String> shown = shownStatus(form.getIssueCheckList().getFirst());
        saveTheNote(fullForm);

        assertThat(storedStatus()).containsExactly("doctor", true, true, true, false);
        assertThat(shown).containsExactly("acute", "certain", "major", "unresolved");
        assertThat(shownStatus(form.getIssueCheckList().getFirst())).isEqualTo(shown);
    }

    /** One transaction holds the row of the issue, and the other request waits for it. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldNotDeleteTheReplacement_whenAnIssueIsReplacedWhileItIsDeletedWithTheNote(boolean replacedFirst) throws Exception {
        prepareIssueDeletion();
        CaseManagementIssue shown = tx().execute(status -> caseManagementIssueDAO.findById(caseIssueId));
        storeReplacement();
        CompletableFuture<Void> replaced = new CompletableFuture<>();
        Runnable replacement = () -> tx().executeWithoutResult(status -> {
            manager.changeDiagnosis(shown, pendingLookupId);
            entityManager.flush();
            replaced.complete(null);
            if (replacedFirst) waitUntilARequestIsBlockedOr(() -> false);
        });
        AtomicReference<CompletableFuture<Void>> other = new AtomicReference<>();
        Runnable start = () -> other.set(CompletableFuture.runAsync(replacement, task -> new Thread(task, "other-chart").start()));
        if (replacedFirst) {
            start.run();
            replaced.orTimeout(20, TimeUnit.SECONDS).join();
        } else {
            doAnswer(call -> {
                start.run();
                waitUntilARequestIsBlockedOr(() -> other.get().isDone());
                return call.callRealMethod();
            }).when(target).deleteIssueById(any());
        }

        issueAction.issueDelete(request, response);

        Throwable refused = catchThrowable(() -> other.get().orTimeout(20, TimeUnit.SECONDS).join());
        List<String> stored = storedIssues();
        String ongoing = tx().execute(status -> cpps.getCPP("1").getOngoingConcerns());
        if (replacedFirst) {
            assertThat(stored).containsExactly(caseIssueId + ":" + pendingLookupId);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(refused).isNull();
            assertThat(ongoing).startsWith("FAKE replacement\n");
        } else {
            assertThat(refused).as("the replacement").isNotNull();
            assertThat(stored).isEmpty();
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(ongoing).startsWith("Compact transaction issue\n");
        }
    }

    /** The mark was meant for the diagnosis that the editor shows, so the save has to wait for the row and look at it again. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldNotMarkTheReplacement_whenTheNoteIsSavedWhileTheDiagnosisIsReplaced(boolean fullForm) throws Exception {
        CheckBoxBean listed = openEditor(fullForm, true);
        listed.getIssue().setAcute(true);
        listed.getIssueDisplay().setAcute("acute");
        CaseManagementIssue shown = tx().execute(status -> caseManagementIssueDAO.findById(caseIssueId));
        storeReplacement();
        CompletableFuture<Void> replaced = new CompletableFuture<>();
        CompletableFuture<Void> other = CompletableFuture.runAsync(() -> tx().executeWithoutResult(status -> {
            manager.changeDiagnosis(shown, pendingLookupId);
            entityManager.flush();
            replaced.complete(null);
            waitUntilARequestIsBlockedOr(() -> false);
        }), task -> new Thread(task, "other-chart").start());
        replaced.orTimeout(20, TimeUnit.SECONDS).join();

        saveTheNote(fullForm);

        other.orTimeout(20, TimeUnit.SECONDS).join();
        assertThat(storedIssues()).containsExactly(caseIssueId + ":" + pendingLookupId);
        assertThat(storedStatus()).containsExactly("system", false, false, false, false);
        assertThat(linkedIssues()).containsExactly(caseIssueId);
        assertThat(shownStatus(form.getIssueCheckList().getFirst())).containsExactly("chronic", "uncertain", "not major", "unresolved");
    }

    /** The list has the diagnosis twice. One of the two is deleted, and the other stands for another diagnosis by now. */
    @ParameterizedTest(name = "full form {0}, the first one deleted {1}")
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void shouldStoreTheTickedDiagnosisAgain_whenTheOtherIssueWithItHasAnotherOneNow(boolean fullForm, boolean firstDeleted)
            throws Exception {
        unlinkTheIssue();
        tx().executeWithoutResult(status -> entityManager.persist(issueOfThePatient(entityManager.find(Issue.class, lookupId))));
        List<Long> twins = openList(fullForm, List.of()).stream().map(entry -> entry.getIssue().getId()).toList();
        assertThat(twins).hasSize(2);
        Long deleted = firstDeleted ? twins.getFirst() : twins.getLast();
        Long kept = firstDeleted ? twins.getLast() : twins.getFirst();
        openList(fullForm, List.of(deleted));
        Long another = tx().execute(status -> {
            Issue diagnosis = storeInCatalogue("FAKE other diagnosis");
            otherLookupIds.add(diagnosis.getId());
            entityManager.remove(entityManager.find(CaseManagementIssue.class, deleted));
            CaseManagementIssue row = entityManager.find(CaseManagementIssue.class, kept);
            row.setIssue_id(diagnosis.getId());
            row.setIssue(diagnosis);
            return diagnosis.getId();
        });

        saveTheNote(fullForm);

        assertThat(linkedIssues()).singleElement().satisfies(again -> {
            assertThat(again).isNotIn(twins);
            assertThat(storedIssues()).containsExactlyInAnyOrder(kept + ":" + another, again + ":" + lookupId);
        });
    }

    /** The classic editor has a menu for each mark of an issue. */
    @ParameterizedTest(name = "may write the issue {0}, page of the same list {1}")
    @CsvSource({"true,true", "false,true", "true,false"})
    void shouldStoreTheMarksOfTheClassicEditor_onlyForAnIssueThatTheUserMayWrite(boolean writable, boolean sameList)
            throws Exception {
        CheckBoxBean listed = openEditor(true, true);
        request.getSession().setAttribute("newCaseManagement", null);
        listed.getIssueDisplay().setWriteAccess(writable);
        if (!sameList) request.setParameter("renderedIssueIdentity", "", caseIssueId + ":0");
        Map.of("acute", "acute", "certain", "certain", "major", "FAKE word", "resolved", "resolved")
                .forEach((mark, chosen) -> request.setParameter("issueCheckList[0].issueDisplay." + mark, chosen));

        String outcome = action.save(request, response);

        assertThat(response.getStatus()).isEqualTo(sameList ? 200 : 409);
        assertThat(outcome).isEqualTo(sameList ? "casemgmt/CaseManagementEntry" : "casemgmt/closeWithError");
        boolean stored = writable && sameList;
        assertThat(storedStatus()).containsExactly("doctor", stored, stored, false, stored);
        if (sameList) {
            assertThat(shownStatus(form.getIssueCheckList().getFirst())).containsExactly(stored ? "acute" : "chronic",
                    stored ? "certain" : "uncertain", "not major", stored ? "resolved" : "unresolved");
        }
    }

    /** The other clinician's marks stay, where the menus of this editor still show what they showed when it was opened. */
    @Test
    void shouldKeepTheMarksOfAnotherClinician_whenTheClassicEditorHasNotChangedThem() throws Exception {
        openEditor(true, true);
        request.getSession().setAttribute("newCaseManagement", null);
        Map.of("acute", "chronic", "certain", "certain", "major", "not major", "resolved", "unresolved")
                .forEach((mark, chosen) -> request.setParameter("issueCheckList[0].issueDisplay." + mark, chosen));
        setStatusMeanwhile("i.acute = true, i.resolved = true");

        saveTheNote(true);

        assertThat(storedStatus()).containsExactly("doctor", true, true, false, true);
        assertThat(shownStatus(form.getIssueCheckList().getFirst())).containsExactly("acute", "certain", "not major", "resolved");
    }

    /** The editor as a chart opens it: its list holds the issue as it is stored at this moment. */
    private CheckBoxBean openEditor(boolean fullForm, boolean ticked) {
        List<CheckBoxBean> entries = openList(fullForm, ticked ? List.of(caseIssueId) : List.of());
        assertThat(entries).singleElement()
                .satisfies(entry -> assertThat(renderedIdentity(entry)).isEqualTo(caseIssueId + ":" + lookupId));
        return entries.getFirst();
    }

    private List<CheckBoxBean> openList(boolean fullForm, List<Long> ticked) {
        target.setIssueDAO(issueDAO);
        CaseManagementIssueListLoader loader = new CaseManagementIssueListLoader(manager, issueDAO, caseManagementNoteDAO);
        action = editor(locks, loader);
        if (fullForm) prepareFullSave(submittedText);
        List<CheckBoxBean> entries = new ArrayList<>();
        loader.addLocalIssues(login, "999998", entries, 1, false, 7);
        form.setIssueCheckList(entries);
        request.setParameter("numIssues", Integer.toString(entries.size()));
        request.setParameter("renderedIssueIdentity", Stream.concat(Stream.of(""),
                entries.stream().map(CaseManagementCompactSaveTransactionIntegrationTest::renderedIdentity)).toArray(String[]::new));
        for (int i = 0; i < entries.size(); i++) {
            request.removeParameter("issue" + i);
            if (ticked.contains(entries.get(i).getIssue().getId())) {
                request.setParameter(fullForm ? "issueCheckList[" + i + "].checked" : "issue" + i, "on");
            }
        }
        return entries;
    }

    private void saveTheNote(boolean fullForm) throws Exception {
        String outcome = fullForm ? action.save(request, response) : action.ajaxsave(request, response);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(outcome).isEqualTo(fullForm ? "casemgmt/CaseManagementEntry" : "casemgmt/noteIssueList");
    }

    /** What another clinician does in a chart of their own. */
    private void replaceTheDiagnosisMeanwhile() {
        CaseManagementIssue shown = tx().execute(status -> caseManagementIssueDAO.findById(caseIssueId));
        storeReplacement();
        manager.changeDiagnosis(shown, pendingLookupId);
    }

    /** Something to replace the diagnosis by, and the ongoing concerns that name the present one. */
    private Issue storeReplacement() {
        allowIssueChanges();
        Issue stored = tx().execute(status -> {
            Issue replacement = storeInCatalogue("FAKE replacement");
            pendingLookupId = replacement.getId();
            CaseManagementCPP cpp = new CaseManagementCPP();
            cpp.setDemographic_no("1");
            cpp.setProviderNo("999997");
            cpp.setOngoingConcerns("Compact transaction issue\nFAKE unrelated line");
            entityManager.persist(cpp);
            ownedCppId = cpp.getId();
            return replacement;
        });
        form.setNewIssueCheckList(searchResult(stored));
        return stored;
    }

    /** What adding or replacing an issue needs besides the tables of this test. */
    private void allowIssueChanges() {
        target.setIssueDAO(issueDAO);
        DemographicDao patients = mock(DemographicDao.class);
        when(patients.lockForMerge(1)).thenReturn(true);
        target.setDemographicDao(patients);
    }

    private Issue storeInCatalogue(String description) {
        Issue lookup = new Issue();
        lookup.setCode("CMP" + UUID.randomUUID().toString().substring(0, 8));
        lookup.setDescription(description);
        lookup.setRole("doctor");
        lookup.setType("system");
        entityManager.persist(lookup);
        return lookup;
    }

    private static CheckIssueBoxBean[] searchResult(Issue found) {
        CheckIssueBoxBean row = new CheckIssueBoxBean();
        row.setIssue(found);
        return new CheckIssueBoxBean[]{row};
    }

    private CaseManagementIssue giveThePatient(String description) {
        return tx().execute(status -> {
            Issue lookup = storeInCatalogue(description);
            otherLookupIds.add(lookup.getId());
            CaseManagementIssue issue = issueOfThePatient(lookup);
            entityManager.persist(issue);
            return issue;
        });
    }

    private static CaseManagementIssue issueOfThePatient(Issue lookup) {
        CaseManagementIssue issue = new CaseManagementIssue();
        issue.setDemographic_no(1);
        issue.setIssue_id(lookup.getId());
        issue.setIssue(lookup);
        issue.setProgram_id(8);
        issue.setType("doctor");
        issue.setUpdate_date(new Date());
        return issue;
    }

    /** Only an issue that no saved note has can be deleted. */
    private void unlinkTheIssue() {
        tx().executeWithoutResult(status -> entityManager.find(CaseManagementNote.class, originalId).getIssues().clear());
        original.getIssues().clear();
    }

    private void deleteTheIssueMeanwhile() {
        tx().executeWithoutResult(status -> entityManager.remove(entityManager.find(CaseManagementIssue.class, caseIssueId)));
    }

    private List<Long> linkedIssues() {
        return tx().execute(status -> caseManagementNoteDAO.getNote(form.getCaseNote().getId()).getIssues().stream()
                .map(CaseManagementIssue::getId).toList());
    }

    private static List<String> shownStatus(CheckBoxBean entry) {
        IssueDisplay display = entry.getIssueDisplay();
        return List.of(display.getAcute(), display.getCertain(), display.getMajor(), display.getResolved());
    }

    private void sendFromTheSameWindow(String operation, Map<String, String> fields) throws Exception {
        when(security.hasPrivilege(login, "_demographic", "r", null)).thenReturn(true);
        when(security.hasPrivilege(login, "_demographic", "r", "1")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.issues", "w", "1")).thenReturn(true);
        MockHttpServletRequest sent = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        sent.setSession(request.getSession());
        sent.setParameter("demographicNo", "1");
        sent.setParameter(ChartProgramContext.PARAMETER, ChartProgramContext.token(request));
        fields.forEach(sent::setParameter);
        MockHttpServletResponse answer = new MockHttpServletResponse();
        CaseManagementIssueController issueController = newController(CaseManagementIssueController.class,
                manager, security, locks, caseManagementIssueDAO, issueDAO, caseManagementNoteDAO, admissions,
                new CaseManagementIssueListLoader(manager, issueDAO, caseManagementNoteDAO));
        PageRequests.call(issueController, operation, sent, answer, PageRequests.messageKeys());
        assertThat(answer.getStatus()).isEqualTo(200);
    }

    /** Returns when the database makes a transaction wait for another one, or when the condition holds. */
    private void waitUntilARequestIsBlockedOr(java.util.function.BooleanSupplier condition) {
        TransactionTemplate look = separateTx();
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!condition.getAsBoolean()) {
            Number blocked = look.execute(status -> (Number) entityManager.createNativeQuery(
                    "select count(*) from information_schema.sessions where blocker_id is not null").getSingleResult());
            if (blocked.intValue() > 0) return;
            assertThat(System.nanoTime()).as("neither blocked nor finished").isLessThan(end);
            Thread.onSpinWait();
        }
    }

    private void setStatusMeanwhile(String values) {
        tx().executeWithoutResult(status -> entityManager.createQuery("update CaseManagementIssue i set " + values + " where i.id = :id")
                .setParameter("id", caseIssueId).executeUpdate());
    }

    private Object[] storedStatus() {
        return storedStatus(caseIssueId);
    }

    private Object[] storedStatus(Long row) {
        return tx().execute(status -> entityManager.createQuery("select i.type, i.acute, i.certain, i.major, i.resolved"
                + " from CaseManagementIssue i where i.id = :id", Object[].class).setParameter("id", row).getSingleResult());
    }

    private List<String> storedIssues() {
        return tx().execute(status -> storedIssuesOfThePatient());
    }

    private List<String> storedIssuesOfThePatient() {
        return entityManager.createQuery("select i.id, i.issue_id from CaseManagementIssue i where i.demographic_no = 1 order by i.id",
                Object[].class).getResultList().stream().map(row -> row[0] + ":" + row[1]).toList();
    }

    /** Another clinician has given the patient this issue since the editor was opened, so the editor does not list it. */
    @Test
    void shouldLinkTheIssueOnce_whenItWasAddedByAnotherClinicianMeanwhile() throws Exception {
        Long addedByAnother = tx().execute(status -> {
            Issue lookup = new Issue();
            lookup.setCode("CMP" + UUID.randomUUID().toString().substring(0, 8));
            lookup.setDescription("Issue of another clinician");
            lookup.setRole("doctor");
            lookup.setType("system");
            entityManager.persist(lookup);
            pendingLookupId = lookup.getId();
            CaseManagementIssue issue = new CaseManagementIssue();
            issue.setDemographic_no(1);
            issue.setIssue_id(pendingLookupId);
            issue.setProgram_id(8);
            issue.setType("doctor");
            issue.setUpdate_date(new Date());
            entityManager.persist(issue);
            return issue.getId();
        });
        DemographicDao patients = mock(DemographicDao.class);
        when(patients.lockForMerge(1)).thenReturn(true);
        target.setDemographicDao(patients);
        target.setIssueDAO(issueDAO);
        when(security.hasPrivilege(login, "_demographic", "r", "1")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.issues", "w", "1")).thenReturn(true);
        request.setParameter("newIssueId", pendingLookupId.toString());
        request.setParameter("ajax", "true");

        assertThat(issueAction.makeIssue(request, response)).isEqualTo("casemgmt/noteIssueList");
        List<CheckBoxBean> listed = form.getIssueCheckList();
        request.setParameter("numIssues", Integer.toString(listed.size()));
        request.setParameter("renderedIssueIdentity", Stream.concat(Stream.of(""),
                listed.stream().map(CaseManagementCompactSaveTransactionIntegrationTest::renderedIdentity)).toArray(String[]::new));
        if (listed.size() > 1) request.setParameter("issue1", listed.get(1).getChecked());
        assertThat(action.ajaxsave(request, response)).isEqualTo("casemgmt/noteIssueList");

        tx().executeWithoutResult(status -> {
            assertThat(caseManagementNoteDAO.getNote(form.getCaseNote().getId()).getIssues())
                    .extracting(CaseManagementIssue::getId).containsExactlyInAnyOrder(caseIssueId, addedByAnother);
            assertThat(caseManagementIssueDAO.findCandidatesByDemographicAndIssue(1, pendingLookupId))
                    .extracting(CaseManagementIssue::getId).containsExactly(addedByAnother);
        });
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

        assertThat(action.save(request, response)).isEqualTo("casemgmt/CaseManagementEntry");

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

        assertThat(action.save(request, response)).isEqualTo("casemgmt/CaseManagementEntry");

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

        assertThat(action.save(request, response)).isEqualTo("casemgmt/CaseManagementEntry");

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
        if ("blankText".equals(refusal)) request.setParameter("caseNote_note", " \t\n");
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

        issueAction.issueDelete(request, response);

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

        assertThat(action.save(request, response)).isEqualTo("casemgmt/closeWithError");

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

        assertThat(action.save(request, response)).isEqualTo("casemgmt/closeWithError");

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

        assertThat(action.save(request, response)).isEqualTo("casemgmt/CaseManagementEntry");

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
            assertThat(action.ajaxsave(request, response)).isNull();
        } else {
            assertThat(action.save(request, response)).isEqualTo("casemgmt/closeWithError");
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

        issueAction.issueDelete(request, response);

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

        assertThatThrownBy(() -> issueAction.issueDelete(request, response)).isSameAs(failure);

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
    void shouldCommitIssueDeletionWithItsNoteAndDraftCleanup_whenAllWritesSucceed() throws Exception {
        prepareIssueDeletion();
        Snapshot before = snapshot();

        assertThat(issueAction.issueDelete(request, response)).isEqualTo("casemgmt/CaseManagementEntry");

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

        assertThat("save".equals(operation) ? action.save(request, response) : action.saveAndExit(request, response)).isEqualTo("casemgmt/closeWithError");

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

        assertThat(action.save(request, response)).isEqualTo("casemgmt/closeWithError");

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

        assertThat(action.save(request, response)).isEqualTo("casemgmt/CaseManagementEntry");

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

        assertThat(action.save(request, response)).isEqualTo("casemgmt/closeWithError");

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

        assertThat(action.save(request, response)).isEqualTo("casemgmt/CaseManagementEntry");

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
        useStoredLocks();
        request.getSession().setAttribute("casemgmtNoteLock1", otherLock);
        request.setParameter("numIssues", "0");
        form.setIssueCheckList(new ArrayList<>());
        request.setParameter("renderedIssueIdentity", "");
        Snapshot before = snapshot();
        List<List<String>> otherLockBefore = storedLockRows(otherLock.getId());

        assertThat(action.ajaxsave(request, response)).isEqualTo("casemgmt/noteIssueList");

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
        form = (CaseManagementEntryFormBean) request.getSession().getAttribute(ChartProgramContext.formKey(request, "1"));
        prepareFullSave(marker + " program B revision");

        assertThat(action.save(request, response)).isEqualTo("casemgmt/CaseManagementEntry");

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
        useStoredLocks();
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

        if ("full".equals(path)) assertThat(action.save(request, response)).isEqualTo("casemgmt/closeWithError");
        else assertThat(action.ajaxsave(request, response)).isNull();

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
        useStoredLocks();
        request.getSession().setAttribute("casemgmtNoteLock1", otherLock);
        Snapshot before = snapshot();
        List<List<String>> locksBefore = storedLockRows(ownedLockIds.toArray(Long[]::new));

        assertThat(action.ajaxsave(request, response)).isNull();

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
        useStoredLocks();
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

        tx().executeWithoutResult(status -> lockAction.releaseNoteLock(request, response));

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

        lockAction.releaseNoteLock(request, response);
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

        lockAction.releaseNoteLock(request, response);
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
        useStoredLocks();
        request.getSession().setAttribute("casemgmtNoteLock1", taken);
        request.setParameter("noteId", originalId.toString());
        List<List<String>> openBefore = storedLockRows(olderOpen.getId(), open.getId());

        tx().executeWithoutResult(status -> lockAction.releaseNoteLock(request, response));

        assertThat(storedLockRows(taken.getId())).isEmpty();
        assertThat(storedLockRows(olderOpen.getId(), open.getId())).isEqualTo(openBefore);
        CasemgmtNoteLock cachedAfter = (CasemgmtNoteLock) request.getSession().getAttribute("casemgmtNoteLock1");
        assertThat(cachedAfter.getId()).isEqualTo(open.getId());
        // CPP saves and issue deletes find the chart's lock through this cache.
        Boolean held = tx().execute(status -> new NoteLockService(storedLocks,
                new NoteLockLeaseService(storedLocks, transactionManager)).hasNoteLock(request, "1"));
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
        useStoredLocks();
        request.getSession().setAttribute("casemgmtNoteLock1", taken);
        request.setParameter("noteId", originalId.toString());
        List<List<String>> controlBefore = control == null ? List.of() : storedLockRows(control.getId());

        tx().executeWithoutResult(status -> lockAction.releaseNoteLock(request, response));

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
        useStoredLocks();
        Snapshot before = snapshot();
        List<List<String>> locksBefore = storedLockRows(foreignSession.getId(), foreignProvider.getId());

        tx().executeWithoutResult(status -> lockAction.releaseNoteLock(request, response));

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
        useStoredLocks();
        Snapshot before = snapshot();

        tx().executeWithoutResult(status -> lockAction.releaseNoteLock(request, response));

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
        useStoredLocks();
        List<List<String>> cachedBefore = storedLockRows(cached.getId());
        Snapshot before = snapshot();

        tx().executeWithoutResult(status -> lockAction.releaseNoteLock(request, response));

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
        useStoredLocks();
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
        List<List<String>> locksBefore = storedLockRows(selected.getId());
        Snapshot before = snapshot();

        assertThatThrownBy(() -> lockAction.releaseNoteLock(refused, response)).isInstanceOf(SecurityException.class);

        assertThat(storedLockRows(selected.getId())).isEqualTo(locksBefore);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isSameAs(selected);
    }

    /** Sends {@link #request} the whole way from the address to the handler of {@link #action}. */
    private void sendTo(String address, SecurityInfoManager security) throws Exception {
        request.setContextPath(PageServletFixture.CONTEXT_PATH);
        request.setServletPath(address);
        request.setRequestURI(PageServletFixture.CONTEXT_PATH + address);
        try (PageServletFixture pages = PageServletFixture.with(security, CaseManagementNoteLockController.class,
                () -> lockAction)) {
            response = tx().execute(status -> {
                try {
                    return pages.send(request);
                } catch (Exception failed) {
                    throw new IllegalStateException(failed);
                }
            });
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT"})
    void shouldRefuseReleaseBeforeAnyFormOrPersistedMutation_whenMethodIsNotPost(String verb) throws Exception {
        CasemgmtNoteLock selected = storeLock(originalId, "999998", request.getSession().getId());
        request.getSession().setAttribute("casemgmtNoteLock1", selected);
        request.setMethod(verb);
        request.setParameter("noteId", originalId.toString());
        useStoredLocks();
        SecurityInfoManager security = this.security;
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        when(security.hasPrivilege(login, "_demographic", "r", (String) null)).thenReturn(true);
        CaseManagementEntryFormBean observed = spy(form);
        request.getSession().setAttribute(ChartProgramContext.formKey(request, "1"), observed);
        Snapshot before = snapshot();
        List<List<String>> locksBefore = storedLockRows(selected.getId());
        clearInvocations(observed);

        sendTo("/CaseManagementEntryReleaseNoteLock", security);

        assertThat(storedLockRows(selected.getId())).isEqualTo(locksBefore);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(request.getSession().getAttribute("casemgmtNoteLock1")).isSameAs(selected);
        assertThat(request.getSession().getAttribute(ChartProgramContext.formKey(request, "1"))).isSameAs(observed);
        verifyNoInteractions(observed);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    void shouldAllowPostedOwnLockRelease_withoutClinicalWritePermissions() throws Exception {
        CasemgmtNoteLock selected = storeLock(originalId, "999998", request.getSession().getId());
        CasemgmtNoteLock other = storeLock(originalId + 100L, "999998", request.getSession().getId());
        request.getSession().setAttribute("casemgmtNoteLock1", other);
        request.setParameter("noteId", originalId.toString());
        useStoredLocks();
        SecurityInfoManager security = this.security;
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        when(security.hasPrivilege(login, "_demographic", "r", (String) null)).thenReturn(true);
        when(security.hasPrivilege(login, "_eChart", "w", "1")).thenReturn(false);
        when(security.hasPrivilege(login, "_casemgmt.notes", "w", "1")).thenReturn(false);
        when(security.isAllowedAccessToPatientRecord(login, 1)).thenReturn(false);
        Snapshot before = snapshot();
        List<List<String>> otherBefore = storedLockRows(other.getId());

        sendTo("/CaseManagementEntryReleaseNoteLock", security);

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
        useStoredLocks();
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
        MockHttpServletResponse nextResponse = new MockHttpServletResponse();
        // The page's issue list has tests of its own.
        CaseManagementEntryController editor = editor(storedLocks, mock(CaseManagementIssueListLoader.class));
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        when(security.hasPrivilege(login, "_eChart", "r", "1")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.notes", "r", "1")).thenReturn(true);
        doReturn(true).when(target).isClientInProgramDomain("999998", "1");
        doReturn("Owned patient").when(manager).getDemoName("1");
        doReturn("46").when(manager).getDemoAge("1");
        doReturn("1980-01-02").when(manager).getDemoDOB("1");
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
                editor.cleanup(next, nextResponse);
                assertThat(next.getSession().getAttribute(key)).isNull();
                stateWithB.set(snapshot());
                return null;
            }
            assertThat(editor.edit(next, nextResponse)).isEqualTo("casemgmt/noteIssueList");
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
            lockAction.releaseNoteLock(request, response);
        } else {
            assertThat(deleteIssue ? issueAction.issueDelete(request, response) : saveAndExit ? action.saveAndExit(request, response) : fullSave ? action.save(request, response) : action.ajaxsave(request, response))
                    .isEqualTo(saveAndExit ? "casemgmt/close" : fullSave ? "casemgmt/CaseManagementEntry" : "casemgmt/noteIssueList");
        }

        if (cacheInterleave) assertThat(cacheInterleaved).isTrue();
        CaseManagementNote rendered = releaseOnly ? original : fullSave ? form.getCaseNote()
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
        form = opened.get();
        prepareFullSave(marker + " B full save after A");
        String bResult = action.save(request, response);
        org.assertj.core.api.SoftAssertions.assertSoftly(soft -> {
            soft.assertThat(keptB).as("actual edit(B) must remain the selected form after A publishes").isTrue();
            soft.assertThat(bResult).as("B native full Save remains usable").isEqualTo("casemgmt/CaseManagementEntry");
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
                java.util.stream.Stream.of("record", "chart-write", "note-write", "chart-read", "note-read",
                        "readonly", "hidden", "foreign-note", "get", "forged", "foreign-context",
                        "allowed", "other-session", "foreign-provider", "zero", "minus-one")
                        .map(boundary -> org.junit.jupiter.params.provider.Arguments.of(operation, boundary)));
        var legacy = java.util.stream.Stream.concat(
                java.util.stream.Stream.of("cache", "cache-null", "cache-foreign-provider", "cache-foreign-patient",
                        "cache-zero-shared", "cache-zero-foreign")
                        .map(boundary -> org.junit.jupiter.params.provider.Arguments.of("updateNoteLock", boundary)),
                java.util.stream.Stream.of(org.junit.jupiter.params.provider.Arguments.of("isNoteEdited", "zero-new")));
        return java.util.stream.Stream.concat(paired, legacy);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("nativeLockAccessCases")
    void shouldAuthorizeNativeLockOperations_beforeAnyStoredOrEditorChange(String operation, String boundary) throws Exception {
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        String editorKey = ChartProgramContext.formKey(request, "1");
        SecurityInfoManager security = this.security;
        for (String module : List.of("_demographic", "_eChart", "_casemgmt.notes")) {
            when(security.hasPrivilege(login, module, "r", "1")).thenReturn(true);
        }
        when(security.hasPrivilege(login, "_demographic", "r", (String) null)).thenReturn(true);
        when(security.hasPrivilege(login, "_demographic", "w", (String) null)).thenReturn(true);
        target.setAdmissionManager(admissions);
        useStoredLocks();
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
        }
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
                if (update) lockAction.updateNoteLock(request, response);
                else lockAction.isNoteEdited(request, response);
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

    /**
     * The editor's keep-alive (/CaseManagementEntryRenewNoteLock) moves the lease time of a lock this session
     * holds and changes nothing else: it never takes a lock, never touches another holder's row
     * and never writes clinical data. A lock this session no longer holds is not an error for a
     * report that only asks: it answers 200, marked as lost when the editor still shows that note.
     */
    @ParameterizedTest
    @ValueSource(strings = {"held", "held-new-note", "recent", "other-session", "other-provider", "released",
            "other-note-selected", "get", "chart-write", "note-read", "record", "malformed", "forged"})
    void shouldRenewOnlyTheLeaseThisSessionHolds_whenTheEditorReportsItIsStillOpen(String boundary) throws Exception {
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        SecurityInfoManager security = this.security;
        for (String module : List.of("_demographic", "_eChart", "_casemgmt.notes")) {
            when(security.hasPrivilege(login, module, "r", "1")).thenReturn(true);
        }
        when(security.hasPrivilege(login, "_demographic", "r", (String) null)).thenReturn(true);
        when(security.hasPrivilege(login, "_demographic", "w", (String) null)).thenReturn(true);
        target.setAdmissionManager(admissions);
        useStoredLocks();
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
        // An unsaved note's field holds "0" followed by a random number in the page.
        request.setParameter("noteId", "malformed".equals(boundary) ? "12abc" : newNote ? "0.4711" : Long.toString(selectedId));
        Snapshot clinicalBefore = snapshot();
        List<List<String>> locksBefore = tx().execute(status -> raw("SELECT * FROM casemgmt_note_lock WHERE id IS NOT NULL ORDER BY id"));

        Throwable failure = catchThrowable(() -> tx().executeWithoutResult(status -> {
            try {
                lockAction.renewNoteLock(request, response);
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
        SecurityInfoManager security = this.security;
        when(security.hasPrivilege(login, "_demographic", "r", "1")).thenReturn(true);
        when(security.hasPrivilege(login, "_casemgmt.issues", "w", "1")).thenReturn(true);
        request.setParameter("caseIssueId", caseIssueId + ":" + lookupId);
        return checkbox;
    }

    @Test
    void shouldPreserveHistoricalAssociations_whenAnUnusedIssueWasLinkedAfterTheEditorOpened() throws Exception {
        prepareIssueDeletion();
        tx().executeWithoutResult(status -> entityManager.find(CaseManagementNote.class, originalId)
                .getIssues().add(entityManager.find(CaseManagementIssue.class, caseIssueId)));
        Snapshot before = snapshot();

        issueAction.issueDelete(request, response);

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
                entityManager.persist(stored);
            }
            stored.setProviderNo("999998");
            stored.setOngoingConcerns("Compact transaction issue\n");
            stored.setMedicalHistory("");
            stored.setReminders(marker + " retained reminder");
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
                assertThatThrownBy(() -> issueAction.issueDelete(request, response)).isSameAs(failure);
            } else {
                issueAction.issueDelete(request, response);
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

            assertThat(issueAction.issueDelete(request, response)).isEqualTo("casemgmt/CaseManagementEntry");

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
            entityManager.persist(created);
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
        request.setParameter("observation_date", "14-Oct-2026 10:00");
        doReturn("Owned patient").when(manager).getDemoName(anyString());
        doReturn("46").when(manager).getDemoAge(anyString());
        doReturn("1980-01-02").when(manager).getDemoDOB(anyString());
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

    private TransactionTemplate separateTx() {
        TransactionTemplate separate = tx();
        separate.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return separate;
    }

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
