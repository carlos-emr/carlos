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

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementCPPDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDaoBaseIntegrationTest;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementCPP;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManagerImpl;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SelectedRoleAccess;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

/**
 * Two clinicians who have the chart of one patient open change its issues, one after the other or at the same time.
 *
 * <p>Every request goes through a controller of its own to the real manager and tables, and commits its own transactions. An
 * editor keeps the issues in the session as they were when it was opened.</p>
 *
 * @since 2026-12-31
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("Issues of a patient whose chart is open twice")
class ChartIssueTwoEditorsIntegrationTest extends CaseManagementNoteDaoBaseIntegrationTest {

    private static final String ISSUES_CHANGED = "casemgmt.issueSearch.msgIssuesChanged";

    @Autowired private PlatformTransactionManager transactions;
    @Autowired private DemographicDao patients;
    @Autowired @Qualifier("CaseManagementCPPDAO") private CaseManagementCPPDAO cpps;

    private final CompletableFuture<Void> waiting = new CompletableFuture<>();
    private final AtomicReference<Runnable> beforeTheFirstWrite = new AtomicReference<>();
    private final AtomicReference<Runnable> afterTheFirstWrite = new AtomicReference<>();
    private final List<Long> catalogue = new ArrayList<>();
    private final SecurityInfoManager permissions = mock(SecurityInfoManager.class);
    private SelectedRoleAccess selectedRoles;

    private TransactionTemplate tx;
    private CaseManagementManager manager;
    private CaseManagementIssueDAO rows;
    private String patient;
    private Issue asthma;
    private Issue bronchitis;
    private Issue croup;

    /** One chart window: the session of its user and the note editor in it. */
    private record Editor(MockHttpSession session, CaseManagementEntryFormBean form) {
        CheckBoxBean entry(Issue issue) {
            return form.getIssueCheckList().stream().filter(entry -> entry.getIssue().getIssue_id() == issue.getId())
                    .findFirst().orElseThrow();
        }

        List<String> issues() {
            return form.getIssueCheckList().stream().map(entry -> entry.getIssueDisplay().getDescription()
                    + (entry.getIssue().isAcute() ? " acute" : "") + " " + entry.getChecked()).toList();
        }
    }

    /** @param issuesChanged the header that tells the chart script to say so and to load the issues again */
    private record Answer(String outcome, int status, List<String> errors, String issuesChanged) { }

    @BeforeEach
    void storeChart() {
        tx = new TransactionTemplate(transactions);
        tx.executeWithoutResult(status -> {
            Demographic stored = Demographic.create("FAKE-Issues", "Patient", "U", "01", "01", "1980", "", "");
            stored.setPrefName("");
            entityManager.persist(stored);
            patient = stored.getDemographicNo().toString();
            asthma = storeInCatalogue("asthma");
            bronchitis = storeInCatalogue("bronchitis");
            croup = storeInCatalogue("croup");
            CaseManagementCPP cpp = new CaseManagementCPP();
            cpp.setDemographic_no(patient);
            cpp.setProviderNo("999998");
            cpp.setOngoingConcerns("FAKE asthma\nFAKE unrelated line");
            cpps.saveCPP(cpp);
        });

        rows = mock(CaseManagementIssueDAO.class, delegatesTo(caseManagementIssueDAO));
        doAnswer(call -> {
            letTheOtherRequestStart(beforeTheFirstWrite);
            caseManagementIssueDAO.saveIssue(call.getArgument(0));
            return letTheOtherRequestStart(afterTheFirstWrite);
        }).when(rows).saveIssue(any());
        doAnswer(call -> {
            letTheOtherRequestStart(beforeTheFirstWrite);
            caseManagementIssueDAO.saveAndUpdateCaseIssues(call.getArgument(0));
            return letTheOtherRequestStart(afterTheFirstWrite);
        }).when(rows).saveAndUpdateCaseIssues(any());
        doAnswer(call -> {
            letTheOtherRequestStart(beforeTheFirstWrite);
            caseManagementIssueDAO.deleteIssueById(call.getArgument(0));
            return letTheOtherRequestStart(afterTheFirstWrite);
        }).when(rows).deleteIssueById(any());
        DemographicDao lockedPatients = mock(DemographicDao.class, delegatesTo(patients));
        Thread firstRequest = Thread.currentThread();
        doAnswer(call -> {
            if (Thread.currentThread() != firstRequest) waiting.complete(null);
            return patients.lockForMerge(call.getArgument(0));
        }).when(lockedPatients).lockForMerge(any());

        CaseManagementManagerImpl target = spy(new CaseManagementManagerImpl());
        target.setCaseManagementIssueDAO(rows);
        target.setCaseManagementNoteDAO(caseManagementNoteDAO);
        target.setIssueDAO(issueDAO);
        target.setCaseManagementCPPDAO(cpps);
        target.setDemographicDao(lockedPatients);
        target.seteChartDao(mock(EChartDao.class));
        // Which roles may write an issue has tests of its own.
        doReturn(true).when(target).canWriteIssue(any(), any(), any());
        doAnswer(call -> call.<List<CaseManagementIssue>>getArgument(2).stream().map(CaseManagementIssue::getId)
                .collect(Collectors.toSet())).when(target).writableIssueIdsForDisplay(any(), any(), any());
        ProxyFactory proxy = new ProxyFactory(target);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        manager = (CaseManagementManager) proxy.getProxy();

        when(permissions.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(permissions.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        Secuserrole doctorRole = new Secuserrole();
        doctorRole.setRoleName("doctor");
        when(permissions.getRoles(any())).thenReturn(List.of(doctorRole));
        SecObjPrivilegeDao privileges = mock(SecObjPrivilegeDao.class);
        SecObjPrivilege issueWrite = new SecObjPrivilege();
        issueWrite.setId(new SecObjPrivilegePrimaryKey("doctor", "_casemgmt.issues"));
        issueWrite.setPrivilege("w");
        when(privileges.findByObjectNames(List.of("_casemgmt.issues"))).thenReturn(List.of(issueWrite));
        selectedRoles = new SelectedRoleAccess(permissions, privileges);
    }

    @AfterEach
    void removeChart() {
        tx.executeWithoutResult(status -> {
            entityManager.createQuery("delete CaseManagementIssue i where i.demographic_no = :patient")
                    .setParameter("patient", Integer.valueOf(patient)).executeUpdate();
            entityManager.createQuery("delete CaseManagementCPP c where c.demographic_no = :patient")
                    .setParameter("patient", patient).executeUpdate();
            entityManager.createQuery("delete Issue i where i.id in :ids").setParameter("ids", catalogue).executeUpdate();
            entityManager.remove(entityManager.find(Demographic.class, Integer.valueOf(patient)));
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should refuse to replace a diagnosis that another clinician has replaced since")
    void shouldRefuseTheChange_whenAnotherClinicianHasReplacedTheDiagnosis(boolean modernChart) {
        storeForPatient(asthma);
        Editor first = open("999998");
        Editor second = open("999997");

        assertThat(change(false, first, shown(first, asthma), bronchitis).status()).isEqualTo(200);
        Answer answer = change(modernChart, second, shown(second, asthma), croup);

        assertThat(storedIssues()).containsExactly("FAKE bronchitis");
        assertThat(ongoingConcerns()).isEqualTo("FAKE bronchitis\nFAKE unrelated line");
        assertRefused(answer, modernChart);
        assertThat(second.issues()).containsExactly("FAKE asthma off");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should refuse to replace a diagnosis that the same user has replaced in another tab")
    void shouldRefuseTheChange_whenAnotherTabHasReplacedTheDiagnosis(boolean modernChart) {
        storeForPatient(asthma);
        Editor editor = open("999998");
        String shownInTheOtherTab = shown(editor, asthma);

        assertThat(change(false, editor, shownInTheOtherTab, bronchitis).status()).isEqualTo(200);
        Answer answer = change(modernChart, editor, shownInTheOtherTab, croup);

        assertThat(storedIssues()).containsExactly("FAKE bronchitis");
        assertThat(ongoingConcerns()).isEqualTo("FAKE bronchitis\nFAKE unrelated line");
        assertRefused(answer, modernChart);
        assertThat(editor.issues()).containsExactly("FAKE bronchitis off");
    }

    @Test
    @DisplayName("should let only one of two clinicians replace the same diagnosis at the same time")
    void shouldRefuseTheChangeThatHadToWait_whenBothReplaceTheSameDiagnosis() {
        storeForPatient(asthma);
        Editor first = open("999998");
        Editor second = open("999997");
        CompletableFuture<Answer> other = meanwhile(afterTheFirstWrite, () -> change(false, second, shown(second, asthma), croup));

        assertThat(change(false, first, shown(first, asthma), bronchitis).status()).isEqualTo(200);

        Answer answer = other.orTimeout(20, TimeUnit.SECONDS).join();
        assertThat(storedIssues()).containsExactly("FAKE bronchitis");
        assertThat(ongoingConcerns()).isEqualTo("FAKE bronchitis\nFAKE unrelated line");
        assertRefused(answer, false);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should refuse a diagnosis that the patient has got since the search")
    void shouldRefuseTheChange_whenThePatientHasTheReplacementByNow(boolean modernChart) {
        storeForPatient(asthma);
        storeForPatient(bronchitis);
        Editor first = open("999998");
        Editor second = open("999997");

        assertThat(change(modernChart, first, shown(first, asthma), croup).status()).isEqualTo(200);
        Answer answer = change(modernChart, second, shown(second, bronchitis), croup);

        assertThat(storedIssues()).containsExactly("FAKE croup", "FAKE bronchitis");
        assertRefused(answer, modernChart);
        assertThat(second.issues()).containsExactly("FAKE asthma off", "FAKE bronchitis off");
    }

    @Test
    @DisplayName("should give a diagnosis to one of two issues only, when both are replaced by it at the same time")
    void shouldRefuseTheChangeThatHadToWait_whenBothChooseTheSameReplacement() {
        storeForPatient(asthma);
        storeForPatient(bronchitis);
        Editor first = open("999998");
        Editor second = open("999997");
        CompletableFuture<Answer> other = meanwhile(afterTheFirstWrite,
                () -> change(false, second, shown(second, bronchitis), croup));

        assertThat(change(false, first, shown(first, asthma), croup).status()).isEqualTo(200);

        Answer answer = other.orTimeout(20, TimeUnit.SECONDS).join();
        assertThat(storedIssues()).containsExactly("FAKE croup", "FAKE bronchitis");
        assertRefused(answer, false);
    }

    @ParameterizedTest
    @ValueSource(strings = {"issueDelete", "issueChange"})
    @DisplayName("should not delete or mark the diagnosis that has taken the place of the clicked one")
    void shouldLeaveTheIssueAlone_whenItStandsForAnotherDiagnosisByNow(String operation) {
        storeForPatient(asthma);
        Editor first = open("999998");
        Editor second = open("999997");
        assertThat(change(false, first, shown(first, asthma), bronchitis).status()).isEqualTo(200);

        Answer answer = send(second, operation, Map.of("caseIssueId", shown(second, asthma), "issueAcute", "true"));

        assertThat(storedIssues()).containsExactly("FAKE bronchitis");
        // The page of a refused deletion gives the text of the note back.
        assertThat(answer).isEqualTo(new Answer("issueDelete".equals(operation) ? "casemgmt/closeWithError" : null,
                409, List.of(), "true"));
        assertThat(second.issues()).containsExactly("FAKE asthma off");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should show the new diagnosis in the editor that has replaced the old one")
    void shouldListTheNewDiagnosis_whenTheChangeIsStored(boolean modernChart) {
        storeForPatient(asthma);
        Editor editor = open("999998");

        assertThat(change(modernChart, editor, shown(editor, asthma), bronchitis).status()).isEqualTo(200);

        assertThat(storedIssues()).containsExactly("FAKE bronchitis");
        assertThat(editor.issues()).containsExactly("FAKE bronchitis off");
    }

    @Test
    @DisplayName("should let a replacement wait for the status that is being stored, and keep both")
    void shouldKeepStatusAndReplacement_whenBothAreStoredAtTheSameTime() {
        storeForPatient(asthma);
        Editor first = open("999998");
        Editor second = open("999997");
        CompletableFuture<Answer> replacement = meanwhile(beforeTheFirstWrite,
                () -> change(false, second, shown(second, asthma), bronchitis));

        Answer status = send(first, "issueChange", Map.of("caseIssueId", shown(first, asthma), "issueAcute", "true"));

        assertThat(replacement.orTimeout(20, TimeUnit.SECONDS).join().status()).isEqualTo(200);
        assertThat(status.status()).isEqualTo(200);
        assertThat(storedIssues()).containsExactly("FAKE bronchitis acute");
        assertThat(ongoingConcerns()).isEqualTo("FAKE bronchitis\nFAKE unrelated line");
    }

    @Test
    @DisplayName("should refuse the replacement of an issue that is being deleted")
    void shouldRefuseTheReplacement_whenTheIssueIsDeletedAtTheSameTime() {
        storeForPatient(asthma);
        Editor first = open("999998");
        Editor second = open("999997");
        String shown = shown(second, asthma);
        CompletableFuture<Answer> replacement = meanwhile(beforeTheFirstWrite, () -> change(false, second, shown, bronchitis));

        Answer deletion = send(first, "issueDelete", Map.of("caseIssueId", shown(first, asthma)));

        assertRefused(replacement.orTimeout(20, TimeUnit.SECONDS).join(), false);
        assertThat(deletion.status()).isEqualTo(200);
        assertThat(storedIssues()).isEmpty();
        assertThat(ongoingConcerns()).isEqualTo("FAKE asthma\nFAKE unrelated line");
        assertThat(first.issues()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should refuse a replacement whose lock the database has given to another transaction")
    void shouldRefuseTheChange_whenItsLockIsLost(boolean modernChart) {
        storeForPatient(asthma);
        Editor editor = open("999998");
        doThrow(new CannotAcquireLockException("FAKE deadlock")).when(rows).saveIssue(any());

        Answer answer = change(modernChart, editor, shown(editor, asthma), bronchitis);

        assertRefused(answer, modernChart);
        assertThat(storedIssues()).containsExactly("FAKE asthma");
        assertThat(ongoingConcerns()).isEqualTo("FAKE asthma\nFAKE unrelated line");
        assertThat(editor.issues()).containsExactly("FAKE asthma off");
    }

    @Test
    @DisplayName("should keep the typed text of the note while another diagnosis is chosen")
    void shouldKeepTheTypedText_whileAnotherDiagnosisIsChosen() {
        storeForPatient(asthma);
        Editor editor = open("999998");
        editor.form().setCaseNote_note("FAKE saved text");

        Answer answer = send(editor, "changeDiagnosis",
                Map.of("changeDiagnosisIssueId", shown(editor, asthma), "caseNote_note", "FAKE saved text, and more"));

        assertThat(answer.outcome()).isEqualTo("casemgmt/IssueSearch");
        assertThat(editor.form().getCaseNote_note()).isEqualTo("FAKE saved text, and more");
    }

    @Test
    @DisplayName("should save none of the ticked issues, when the catalogue has lost one of them since the search")
    void shouldSaveNoneOfTheIssues_whenTheCatalogueHasLostOne() {
        storeForPatient(asthma);
        Editor editor = open("999998");
        editor.entry(asthma).getIssue().setAcute(true);
        issueDAO.delete(croup.getId());

        AtomicReference<Answer> answer = new AtomicReference<>();
        Throwable failure = catchThrowable(() -> answer.set(add(editor, asthma, bronchitis, croup)));

        assertThat(storedIssues()).containsExactly("FAKE asthma");
        assertThat(editor.issues()).containsExactly("FAKE asthma acute off");
        assertThat(failure).isNull();
        assertRefused(answer.get(), false);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should tick an issue for the note that another clinician has added since the editor was opened")
    void shouldTickTheStoredIssue_whenAnotherClinicianHasJustAddedIt(boolean modernChart) {
        Editor editor = open("999998");
        storeForPatient(croup);
        tx.executeWithoutResult(status -> entityManager.createQuery(
                "update CaseManagementIssue i set i.acute = true where i.demographic_no = :patient")
                .setParameter("patient", Integer.valueOf(patient)).executeUpdate());

        Answer answer = modernChart
                ? send(editor, "makeIssue", Map.of("newIssueId", croup.getId().toString(), "ajax", "true"))
                : add(editor, croup);

        assertThat(answer.status()).isEqualTo(200);
        assertThat(storedIssues()).containsExactly("FAKE croup acute");
        assertThat(editor.issues()).containsExactly("FAKE croup acute on");
    }

    @Test
    @DisplayName("should show an added issue in the place of the one that another clinician has replaced by it")
    void shouldTickTheIssueInItsPlace_whenAnotherClinicianHasReplacedAListedOneByIt() {
        storeForPatient(asthma);
        Editor first = open("999998");
        Editor second = open("999997");
        assertThat(change(false, first, shown(first, asthma), croup).status()).isEqualTo(200);

        assertThat(add(second, croup).status()).isEqualTo(200);

        assertThat(storedIssues()).containsExactly("FAKE croup");
        assertThat(second.issues()).containsExactly("FAKE croup on");
    }

    @Test
    @DisplayName("should store an issue once and tick it in both editors, when two clinicians add it at the same time")
    void shouldStoreTheIssueOnce_whenBothAddItAtTheSameTime() {
        Editor first = open("999998");
        Editor second = open("999997");
        CompletableFuture<Answer> other = meanwhile(afterTheFirstWrite, () -> add(second, croup));

        assertThat(add(first, croup).status()).isEqualTo(200);

        assertThat(other.orTimeout(20, TimeUnit.SECONDS).join().status()).isEqualTo(200);
        assertThat(storedIssues()).containsExactly("FAKE croup");
        assertThat(first.issues()).containsExactly("FAKE croup on");
        assertThat(second.issues()).containsExactly("FAKE croup on");
    }

    /** Assigning opens a resolved issue again. The save of the note stores that, so the row says "resolved" until then. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should keep an assigned issue open in the editor, when another mark of it is clicked before the note is saved")
    void shouldKeepTheAssignedIssueOpen_whenAnotherMarkIsClicked(boolean modernChart) {
        storeForPatient(asthma);
        markResolved();
        Editor editor = open("999998");
        assertThat((modernChart ? send(editor, "makeIssue", Map.of("newIssueId", asthma.getId().toString(), "ajax", "true"))
                : add(editor, asthma)).status()).isEqualTo(200);

        assertThat(send(editor, "issueChange", Map.of("caseIssueId", shown(editor, asthma), "issueAcute", "true")).status())
                .isEqualTo(200);

        assertThat(editor.issues()).containsExactly("FAKE asthma acute on");
        assertThat(editor.entry(asthma).getIssueDisplay().getResolved()).isEqualTo("unresolved");
        assertThat(editor.entry(asthma).getIssue().isResolved()).isFalse();
        assertThat(storedIssues()).as("the click stores its own mark only").containsExactly("FAKE asthma acute resolved");
    }

    @ParameterizedTest
    @CsvSource({"999999, ", "FAKE, ", "missing, ", "croup, no editor"})
    @DisplayName("should store nothing and answer 400, when the assigned issue is not in the catalogue or no editor is open")
    void shouldRefuseTheAssignment_whenTheIssueOrTheEditorIsMissing(String chosen, String state) {
        Editor editor = open("999998");
        if (state != null) editor.session().removeAttribute("caseManagementEntryForm" + patient);
        Map<String, Object> fields = switch (chosen) {
            case "missing" -> Map.of("ajax", "true");
            case "croup" -> Map.of("ajax", "true", "newIssueId", croup.getId().toString());
            default -> Map.of("ajax", "true", "newIssueId", chosen);
        };

        assertThat(send(editor, "makeIssue", fields)).isEqualTo(new Answer(null, 400, List.of(), null));

        assertThat(storedIssues()).isEmpty();
        assertThat(editor.issues()).isEmpty();
    }

    private void markResolved() {
        tx.executeWithoutResult(status -> entityManager.createQuery(
                "update CaseManagementIssue i set i.resolved = true where i.demographic_no = :patient")
                .setParameter("patient", Integer.valueOf(patient)).executeUpdate());
    }

    /** Starts a request at a moment of the one that the test sends next, which goes on when the new one waits for it or has ended. */
    private CompletableFuture<Answer> meanwhile(AtomicReference<Runnable> moment, Supplier<Answer> request) {
        CompletableFuture<Answer> answer = new CompletableFuture<>();
        moment.set(() -> {
            answer.completeAsync(request, task -> new Thread(task, "second-request").start());
            CompletableFuture.anyOf(waiting, answer).orTimeout(20, TimeUnit.SECONDS).join();
        });
        return answer;
    }

    private static Object letTheOtherRequestStart(AtomicReference<Runnable> moment) {
        Runnable other = moment.getAndSet(null);
        if (other != null) other.run();
        return null;
    }

    /** What the page sends to name one of its issues. */
    private static String shown(Editor editor, Issue issue) {
        CaseManagementIssue row = editor.entry(issue).getIssue();
        return row.getId() + ":" + row.getIssue_id();
    }

    private Answer change(boolean modernChart, Editor editor, String shown, Issue replacement) {
        if (modernChart) {
            return send(editor, "ajaxChangeDiagnosis",
                    Map.of("changeDiagnosisIssueId", shown, "newIssueId", replacement.getId().toString(), "ajax", "true"));
        }
        found(editor, replacement);
        return send(editor, "submitChangeDiagnosis",
                Map.of("change_diagnosis", "true", "changeDiagnosisIssueId", shown, "issueId", replacement.getId().toString()));
    }

    /** The button "add checked issue" of the search page. */
    private Answer add(Editor editor, Issue... ticked) {
        found(editor, ticked);
        return send(editor, "issueAdd", Map.of("issueId", Stream.of(ticked).map(issue -> issue.getId().toString())
                .toArray(String[]::new)));
    }

    private static void found(Editor editor, Issue... issues) {
        editor.form().setNewIssueCheckList(Stream.of(issues).map(issue -> {
            CheckIssueBoxBean row = new CheckIssueBoxBean();
            row.setIssue(issue);
            return row;
        }).toArray(CheckIssueBoxBean[]::new));
    }

    private Answer send(Editor editor, String operation, Map<String, Object> fields) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/CaseManagementEntry");
        request.setSession(editor.session());
        request.setParameter("demographicNo", patient);
        request.setParameters(fields);
        MockHttpServletResponse response = new MockHttpServletResponse();
        PageMessages messages = PageRequests.messageKeys();
        CaseManagementIssueController controller = newController(CaseManagementIssueController.class, manager,
                permissions, selectedRoles, caseManagementIssueDAO, issueDAO,
                new CaseManagementIssueListLoader(manager, issueDAO, caseManagementNoteDAO));
        try {
            String outcome = PageRequests.call(controller, operation, request, response, messages);
            return new Answer(outcome, response.getStatus(), messages.errors(), response.getHeader("X-Carlos-Issues-Changed"));
        } catch (RuntimeException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IllegalStateException(failure);
        }
    }

    private Editor open(String provider) {
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(session, user);
        session.setAttribute("userrole", "doctor");
        MockHttpServletRequest chart = new MockHttpServletRequest();
        chart.setSession(session);
        chart.setParameter("demographicNo", patient);
        ChartProgramContext.remember(chart, "7");
        CaseManagementEntryFormBean form = new CaseManagementEntryFormBean();
        CaseManagementNote note = new CaseManagementNote();
        note.setDemographic_no(patient);
        form.setCaseNote(note);
        List<CheckBoxBean> entries = new ArrayList<>();
        new CaseManagementIssueListLoader(manager, issueDAO, caseManagementNoteDAO)
                .addLocalIssues(user, provider, entries, Integer.valueOf(patient), false, 7);
        form.setIssueCheckList(entries);
        session.setAttribute("caseManagementEntryForm" + patient, form);
        return new Editor(session, form);
    }

    /** The classic page comes back with the reason. The chart script has a text of its own for the header. */
    private static void assertRefused(Answer answer, boolean modernChart) {
        assertThat(answer).isEqualTo(modernChart ? new Answer(null, 409, List.of(), "true")
                : new Answer("casemgmt/IssueSearch", 409, List.of(ISSUES_CHANGED), null));
    }

    private Issue storeInCatalogue(String name) {
        Issue issue = new Issue();
        issue.setCode("TWO" + UUID.randomUUID().toString().substring(0, 8));
        issue.setDescription("FAKE " + name);
        issue.setRole("doctor");
        issue.setType("system");
        entityManager.persist(issue);
        catalogue.add(issue.getId());
        return issue;
    }

    private void storeForPatient(Issue issue) {
        tx.executeWithoutResult(status -> {
            CaseManagementIssue row = new CaseManagementIssue();
            row.setDemographic_no(Integer.valueOf(patient));
            row.setIssue_id(issue.getId());
            row.setProgram_id(7);
            row.setType("doctor");
            row.setUpdate_date(new Date());
            entityManager.persist(row);
        });
    }

    /** The issues of the patient in the database, the oldest row first. */
    private List<String> storedIssues() {
        return tx.execute(status -> entityManager.createQuery("select i.description, c.acute, c.resolved from CaseManagementIssue c"
                        + " join Issue i on i.id = c.issue_id where c.demographic_no = :patient order by c.id", Object[].class)
                .setParameter("patient", Integer.valueOf(patient)).getResultList().stream()
                .map(row -> row[0] + (Boolean.TRUE.equals(row[1]) ? " acute" : "")
                        + (Boolean.TRUE.equals(row[2]) ? " resolved" : "")).toList());
    }

    private String ongoingConcerns() {
        return tx.execute(status -> cpps.getCPP(patient).getOngoingConcerns());
    }
}
