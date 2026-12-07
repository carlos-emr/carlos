/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.PMmodule.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ClientReferralDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramClientStatusDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramQueueDao;
import io.github.carlos_emr.carlos.PMmodule.dao.VacancyDao;
import io.github.carlos_emr.carlos.PMmodule.exception.AdmissionException;
import io.github.carlos_emr.carlos.PMmodule.exception.AlreadyAdmittedException;
import io.github.carlos_emr.carlos.PMmodule.exception.ProgramFullException;
import io.github.carlos_emr.carlos.PMmodule.exception.ServiceRestrictionException;
import io.github.carlos_emr.carlos.PMmodule.model.ClientReferral;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramClientRestriction;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramClientStatus;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramQueue;
import io.github.carlos_emr.carlos.PMmodule.model.Vacancy;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the admission side of {@link AdmissionManagerImpl}: {@code processAdmission} (the one
 * nine-argument form and the six shorter forms that fix its defaults) and
 * {@code processInitialAdmission}.
 *
 * <p>An admission puts a client into a program, so the order of the checks (is the program full, is there
 * a service restriction, is the client already in a temporary program), the fields written to the new
 * admission, the clean-up of the client's queue entry, referral and vacancy, and the admission of the
 * client's dependents are pinned as the code does them today. Some of those are pinned as they are, for a
 * maintainer to judge: a queue entry whose referral row is missing ends in a NullPointerException after the
 * admission and the queue entry were already saved, and a dependent that is already in a temporary program
 * stops the admission of the dependents after the head's admission was saved.</p>
 */
class AdmissionManagerImplUnitTest extends CarlosUnitTestBase {

    private static final int PROGRAM_ID = 5;
    private static final int CLIENT_ID = 42;
    private static final String PROVIDER = "999998";

    private AdmissionDao admissionDao;
    private ProgramDao programDao;
    private ProgramQueueDao queueDao;
    private ClientReferralDAO referralDao;
    private ProgramClientStatusDAO statusDao;
    private ClientRestrictionManager restrictionManager;
    private VacancyDao vacancyDao;
    private AdmissionManagerImpl manager;
    private Program program;

    @BeforeEach
    void wireTheManager() {
        admissionDao = mock(AdmissionDao.class);
        programDao = mock(ProgramDao.class);
        queueDao = mock(ProgramQueueDao.class);
        referralDao = mock(ClientReferralDAO.class);
        statusDao = mock(ProgramClientStatusDAO.class);
        restrictionManager = mock(ClientRestrictionManager.class);
        vacancyDao = createAndRegisterMock(VacancyDao.class);
        manager = new AdmissionManagerImpl();
        manager.setAdmissionDao(admissionDao);
        manager.setProgramDao(programDao);
        manager.setProgramQueueDao(queueDao);
        manager.setClientReferralDAO(referralDao);
        manager.setProgramClientStatusDAO(statusDao);
        manager.setClientRestrictionManager(restrictionManager);
        program = programWithRoom(PROGRAM_ID, 3, 10);
    }

    private static Program programWithRoom(int id, int members, int max) {
        Program program = new Program();
        program.setId(id);
        program.setNumOfMembers(members);
        program.setMaxAllowed(max);
        return program;
    }

    private void admit(Integer client, String notes, boolean temporary, Date date, boolean override, List<Integer> dependents)
            throws Exception {
        manager.processAdmission(client, PROVIDER, program, "discharge notes", notes, temporary, date, override, dependents);
    }

    private List<Admission> savedAdmissions(int expected) {
        ArgumentCaptor<Admission> captor = ArgumentCaptor.forClass(Admission.class);
        verify(admissionDao, times(expected)).saveAdmission(captor.capture());
        return captor.getAllValues();
    }

    private ProgramQueue activeQueueEntry(Long referralId) {
        ProgramQueue queue = new ProgramQueue();
        queue.setId(7L);
        queue.setReferralId(referralId);
        queue.setStatus(ProgramQueue.STATUS_ACTIVE);
        when(queueDao.getActiveProgramQueue((long) PROGRAM_ID, (long) CLIENT_ID)).thenReturn(queue);
        return queue;
    }

    // ---------------------------------------------------------------- the new admission

    @DisplayName("should save a current admission with the fields it was given")
    @Test
    void shouldSaveACurrentAdmission_whenTheProgramHasRoom() throws Exception {
        Date date = new Date(1_700_000_000_000L);

        admit(CLIENT_ID, "intake notes", true, date, false, null);

        Admission saved = savedAdmissions(1).get(0);
        assertThat(saved.getClientId()).isEqualTo(CLIENT_ID);
        assertThat(saved.getProgramId()).isEqualTo(PROGRAM_ID);
        assertThat(saved.getProviderNo()).isEqualTo(PROVIDER);
        assertThat(saved.getAdmissionNotes()).isEqualTo("intake notes");
        assertThat(saved.getAdmissionStatus()).isEqualTo(Admission.STATUS_CURRENT);
        assertThat(saved.getAdmissionDate()).isEqualTo(date);
        assertThat(saved.isTemporaryAdmission()).isTrue();
        assertThat(saved.isAdmissionFromTransfer()).isFalse();
        assertThat(saved.getTeamId()).isNull();
        assertThat(saved.getDischargeDate()).isNull();
        assertThat(saved.getDischargeNotes()).isNull();
    }

    @DisplayName("should date the admission now when no date is given")
    @Test
    void shouldDateTheAdmissionNow_whenNoDateIsGiven() throws Exception {
        long before = System.currentTimeMillis();

        admit(CLIENT_ID, "n", false, null, false, null);

        long after = System.currentTimeMillis();
        Date date = savedAdmissions(1).get(0).getAdmissionDate();
        assertThat(date.getTime()).isBetween(before, after);
    }

    // ---------------------------------------------------------------- the checks, and their order

    @DisplayName("should refuse a full program and save nothing, but admit one place below the limit")
    @ParameterizedTest(name = "{0} members of {1} allowed: full is {2}")
    @CsvSource({"10, 10, true", "11, 10, true", "9, 10, false", "0, 1, false", "1, 1, true"})
    void shouldRefuseTheAdmission_whenTheProgramIsFull(int members, int max, boolean full) throws Exception {
        program = programWithRoom(PROGRAM_ID, members, max);

        if (full) {
            assertThatThrownBy(() -> admit(CLIENT_ID, "n", false, null, false, null)).isInstanceOf(ProgramFullException.class);
            verify(admissionDao, never()).saveAdmission(any());
            verifyNoInteractions(restrictionManager, queueDao);
        } else {
            admit(CLIENT_ID, "n", false, null, false, null);
            savedAdmissions(1);
        }
    }

    @DisplayName("should refuse the admission with the restriction in place, asking as of now, and save nothing")
    @Test
    void shouldRefuseTheAdmission_whenARestrictionIsInPlace() {
        ProgramClientRestriction restriction = new ProgramClientRestriction();
        when(restrictionManager.checkClientRestriction(eq(PROGRAM_ID), eq(CLIENT_ID), any(Date.class))).thenReturn(restriction);
        long before = System.currentTimeMillis();

        assertThatThrownBy(() -> admit(CLIENT_ID, "n", false, null, false, null))
                .isInstanceOfSatisfying(ServiceRestrictionException.class, e -> {
                    assertThat(e.getRestriction()).isSameAs(restriction);
                    assertThat(e).hasMessage("service restriction in place");
                });

        ArgumentCaptor<Date> asOf = ArgumentCaptor.forClass(Date.class);
        verify(restrictionManager).checkClientRestriction(eq(PROGRAM_ID), eq(CLIENT_ID), asOf.capture());
        assertThat(asOf.getValue().getTime()).isBetween(before, System.currentTimeMillis());
        verify(admissionDao, never()).saveAdmission(any());
    }

    @DisplayName("should not look for a restriction at all when the restriction is overridden")
    @Test
    void shouldNotLookForARestriction_whenItIsOverridden() throws Exception {
        admit(CLIENT_ID, "n", false, null, true, null);

        verifyNoInteractions(restrictionManager);
        savedAdmissions(1);
    }

    @DisplayName("should report the full program before it looks at restrictions")
    @Test
    void shouldReportTheFullProgram_beforeLookingAtRestrictions() {
        program = programWithRoom(PROGRAM_ID, 10, 10);
        when(restrictionManager.checkClientRestriction(anyInt(), anyInt(), any(Date.class)))
                .thenReturn(new ProgramClientRestriction());

        assertThatThrownBy(() -> admit(CLIENT_ID, "n", true, null, false, null)).isInstanceOf(ProgramFullException.class);
    }

    @DisplayName("should report a restriction before it looks at a temporary admission")
    @Test
    void shouldReportTheRestriction_beforeLookingAtTheTemporaryAdmission() {
        when(restrictionManager.checkClientRestriction(anyInt(), anyInt(), any(Date.class)))
                .thenReturn(new ProgramClientRestriction());
        when(admissionDao.getTemporaryAdmission(CLIENT_ID)).thenReturn(new Admission());

        assertThatThrownBy(() -> admit(CLIENT_ID, "n", true, null, false, null)).isInstanceOf(ServiceRestrictionException.class);
        verify(admissionDao, never()).getTemporaryAdmission(any());
    }

    @DisplayName("should refuse a temporary admission when the client is already in a temporary program")
    @Test
    void shouldRefuseTheAdmission_whenTheClientIsAlreadyInATemporaryProgram() {
        when(admissionDao.getTemporaryAdmission(CLIENT_ID)).thenReturn(new Admission());

        assertThatThrownBy(() -> admit(CLIENT_ID, "n", true, null, false, null))
                .isInstanceOf(AdmissionException.class)
                .hasMessage("Already in a temporary program.");
        verify(admissionDao, never()).saveAdmission(any());
    }

    @DisplayName("should not look at temporary admissions for an ordinary admission")
    @Test
    void shouldNotLookAtTemporaryAdmissions_whenTheAdmissionIsNotTemporary() throws Exception {
        when(admissionDao.getTemporaryAdmission(CLIENT_ID)).thenReturn(new Admission());

        admit(CLIENT_ID, "n", false, null, false, null);

        verify(admissionDao, never()).getTemporaryAdmission(any());
        savedAdmissions(1);
    }

    // ---------------------------------------------------------------- the client status kept from before

    @DisplayName("should keep the client status of the client's last admission to this program when that status still exists")
    @Test
    void shouldKeepTheClientStatus_whenItStillExists() throws Exception {
        when(admissionDao.getLastClientStatusFromAdmissionByProgramIdAndClientId(PROGRAM_ID, CLIENT_ID)).thenReturn(7);
        when(statusDao.getProgramClientStatus("7")).thenReturn(new ProgramClientStatus());

        admit(CLIENT_ID, "n", false, null, false, null);

        assertThat(savedAdmissions(1).get(0).getClientStatusId()).isEqualTo(7);
    }

    @DisplayName("should drop the client status when its row no longer exists")
    @Test
    void shouldDropTheClientStatus_whenItsRowIsGone() throws Exception {
        when(admissionDao.getLastClientStatusFromAdmissionByProgramIdAndClientId(PROGRAM_ID, CLIENT_ID)).thenReturn(7);
        when(statusDao.getProgramClientStatus("7")).thenReturn(null);

        admit(CLIENT_ID, "n", false, null, false, null);

        assertThat(savedAdmissions(1).get(0).getClientStatusId()).isNull();
    }

    @DisplayName("should drop client status 0 even when a row exists for it")
    @Test
    void shouldDropClientStatusZero_whenARowExistsForIt() throws Exception {
        when(admissionDao.getLastClientStatusFromAdmissionByProgramIdAndClientId(PROGRAM_ID, CLIENT_ID)).thenReturn(0);
        when(statusDao.getProgramClientStatus("0")).thenReturn(new ProgramClientStatus());

        admit(CLIENT_ID, "n", false, null, false, null);

        assertThat(savedAdmissions(1).get(0).getClientStatusId()).isNull();
        verify(statusDao).getProgramClientStatus("0");
    }

    // ---------------------------------------------------------------- the queue entry, referral and vacancy

    @DisplayName("should leave the queue alone when the client has no active queue entry")
    @Test
    void shouldLeaveTheQueueAlone_whenThereIsNoActiveEntry() throws Exception {
        admit(CLIENT_ID, "n", false, null, false, null);

        verify(queueDao).getActiveProgramQueue((long) PROGRAM_ID, (long) CLIENT_ID);
        verify(queueDao, never()).saveProgramQueue(any());
        verifyNoInteractions(referralDao, vacancyDao);
    }

    @DisplayName("should mark the active queue entry admitted and save it, after the admission was saved")
    @Test
    void shouldMarkTheEntryAdmitted_whenTheClientIsQueued() throws Exception {
        ProgramQueue queue = activeQueueEntry(null);

        admit(CLIENT_ID, "n", false, null, false, null);

        assertThat(queue.getStatus()).isEqualTo(ProgramQueue.STATUS_ADMITTED);
        org.mockito.InOrder order = org.mockito.Mockito.inOrder(admissionDao, queueDao);
        order.verify(admissionDao).saveAdmission(any(Admission.class));
        order.verify(queueDao).saveProgramQueue(queue);
        verifyNoInteractions(referralDao);
    }

    @DisplayName("should look the referral up only when the entry's referral id is above zero")
    @ParameterizedTest(name = "referral id [{0}]: looked up is {1}")
    @CsvSource(value = {"NULL, false", "0, false", "-1, false", "1, true", "9, true"}, nullValues = "NULL")
    void shouldLookTheReferralUp_whenTheReferralIdIsAboveZero(Long referralId, boolean lookedUp) throws Exception {
        activeQueueEntry(referralId);
        if (lookedUp) {
            when(referralDao.getClientReferral(referralId)).thenReturn(new ClientReferral());
        }

        admit(CLIENT_ID, "n", false, null, false, null);

        if (lookedUp) {
            verify(referralDao).getClientReferral(referralId);
        } else {
            verifyNoInteractions(referralDao);
        }
    }

    @DisplayName("should set the referral current, with the date and the admission notes, and save it")
    @Test
    void shouldSetTheReferralCurrent_whenTheEntryHasOne() throws Exception {
        activeQueueEntry(9L);
        ClientReferral referral = new ClientReferral();
        referral.setStatus(ClientReferral.STATUS_ACTIVE);
        when(referralDao.getClientReferral(9L)).thenReturn(referral);
        long before = System.currentTimeMillis();

        admit(CLIENT_ID, "intake notes", false, null, false, null);

        assertThat(referral.getStatus()).isEqualTo(ClientReferral.STATUS_CURRENT);
        assertThat(referral.getCompletionNotes()).isEqualTo("intake notes");
        assertThat(referral.getCompletionDate().getTime()).isBetween(before, System.currentTimeMillis());
        verify(referralDao).saveClientReferral(referral);
        verifyNoInteractions(vacancyDao);
    }

    @DisplayName("should set the vacancy filled and save it when the referral names a vacancy that exists")
    @Test
    void shouldFillTheVacancy_whenTheReferralNamesOne() throws Exception {
        activeQueueEntry(9L);
        ClientReferral referral = new ClientReferral();
        referral.setVacancyId(11);
        when(referralDao.getClientReferral(9L)).thenReturn(referral);
        Vacancy vacancy = new Vacancy();
        vacancy.setStatus("active");
        // The manager passes the referral's Integer to find(Object); a stub on find(int) would never match it.
        when(vacancyDao.find(Integer.valueOf(11))).thenReturn(vacancy);

        admit(CLIENT_ID, "n", false, null, false, null);

        assertThat(vacancy.getStatus()).isEqualTo("filled");
        verify(vacancyDao).saveEntity(vacancy);
    }

    @DisplayName("should save no vacancy when the referral's vacancy is not found")
    @Test
    void shouldSaveNoVacancy_whenTheVacancyIsNotFound() throws Exception {
        activeQueueEntry(9L);
        ClientReferral referral = new ClientReferral();
        referral.setVacancyId(11);
        when(referralDao.getClientReferral(9L)).thenReturn(referral);
        when(vacancyDao.find(Integer.valueOf(11))).thenReturn(null);

        admit(CLIENT_ID, "n", false, null, false, null);

        verify(vacancyDao).find(Integer.valueOf(11));
        verify(vacancyDao, never()).saveEntity(any());
    }

    @DisplayName("should end in a NullPointerException, after saving the admission and the queue entry, when the referral is missing")
    @Test
    void shouldEndInANullPointer_whenTheReferralRowIsMissing() {
        ProgramQueue queue = activeQueueEntry(9L);
        when(referralDao.getClientReferral(9L)).thenReturn(null);

        assertThatThrownBy(() -> admit(CLIENT_ID, "n", false, null, false, null)).isInstanceOf(NullPointerException.class);

        verify(admissionDao).saveAdmission(any(Admission.class));
        assertThat(queue.getStatus()).isEqualTo(ProgramQueue.STATUS_ADMITTED);
        verify(queueDao).saveProgramQueue(queue);
    }

    // ---------------------------------------------------------------- the client's dependents

    @DisplayName("should admit each dependent after the head, with the same date, notes and provider, and no restriction check")
    @Test
    void shouldAdmitTheDependents_whenTheyAreGiven() throws Exception {
        Date date = new Date(1_700_000_000_000L);

        admit(CLIENT_ID, "family notes", true, date, false, List.of(43, 44));

        List<Admission> saved = savedAdmissions(3);
        assertThat(saved).extracting(Admission::getClientId).containsExactly(CLIENT_ID, 43, 44);
        for (Admission admission : saved) {
            assertThat(admission.getAdmissionDate()).isEqualTo(date);
            assertThat(admission.getAdmissionNotes()).isEqualTo("family notes");
            assertThat(admission.getProviderNo()).isEqualTo(PROVIDER);
            assertThat(admission.isTemporaryAdmission()).isTrue();
            assertThat(admission.getProgramId()).isEqualTo(PROGRAM_ID);
        }
        verify(restrictionManager, times(1)).checkClientRestriction(anyInt(), anyInt(), any(Date.class));
        verify(restrictionManager).checkClientRestriction(eq(PROGRAM_ID), eq(CLIENT_ID), any(Date.class));
        verify(queueDao).getActiveProgramQueue((long) PROGRAM_ID, 43L);
        verify(queueDao).getActiveProgramQueue((long) PROGRAM_ID, 44L);
    }

    @DisplayName("should give a dependent the head's date, now, when no date was given")
    @Test
    void shouldGiveTheDependentTheHeadsDate_whenNoDateWasGiven() throws Exception {
        admit(CLIENT_ID, "n", false, null, false, List.of(43));

        List<Admission> saved = savedAdmissions(2);
        assertThat(saved.get(1).getAdmissionDate()).isEqualTo(saved.get(0).getAdmissionDate());
    }

    @DisplayName("should admit no dependents for a null or an empty list")
    @Test
    void shouldAdmitNoDependents_whenTheListIsNullOrEmpty() throws Exception {
        admit(CLIENT_ID, "n", false, null, false, null);
        admit(CLIENT_ID, "n", false, null, false, List.of());

        savedAdmissions(2);
    }

    @DisplayName("should stop at a dependent already in a temporary program, after the head's admission was saved")
    @Test
    void shouldStopAtTheDependent_whenItIsAlreadyInATemporaryProgram() {
        when(admissionDao.getTemporaryAdmission(43)).thenReturn(new Admission());

        assertThatThrownBy(() -> admit(CLIENT_ID, "n", true, null, false, List.of(43, 44)))
                .isInstanceOf(AdmissionException.class)
                .hasMessage("Already in a temporary program.");

        assertThat(savedAdmissions(1)).extracting(Admission::getClientId).containsExactly(CLIENT_ID);
    }

    // ---------------------------------------------------------------- the shorter forms fix the defaults

    @DisplayName("should admit with no temporary bed, no date, no override and no dependents from the five-argument form")
    @Test
    void shouldFixTheDefaults_whenTheFiveArgumentFormIsUsed() throws Exception {
        manager.processAdmission(CLIENT_ID, PROVIDER, program, "d", "notes");

        Admission saved = savedAdmissions(1).get(0);
        assertThat(saved.isTemporaryAdmission()).isFalse();
        assertThat(saved.getAdmissionNotes()).isEqualTo("notes");
        verify(restrictionManager).checkClientRestriction(eq(PROGRAM_ID), eq(CLIENT_ID), any(Date.class));
        verify(admissionDao, never()).getTemporaryAdmission(any());
    }

    @DisplayName("should pass the temporary-bed flag on from the six-argument form")
    @Test
    void shouldPassTheTemporaryFlagOn_whenTheSixArgumentFormIsUsed() throws Exception {
        manager.processAdmission(CLIENT_ID, PROVIDER, program, "d", "notes", true);

        assertThat(savedAdmissions(1).get(0).isTemporaryAdmission()).isTrue();
        verify(admissionDao).getTemporaryAdmission(CLIENT_ID);
        verify(restrictionManager).checkClientRestriction(eq(PROGRAM_ID), eq(CLIENT_ID), any(Date.class));
    }

    @DisplayName("should admit the dependents, and ask for the restriction, from the form with a dependents list")
    @Test
    void shouldAdmitTheDependents_whenTheDependentsFormIsUsed() throws Exception {
        manager.processAdmission(CLIENT_ID, PROVIDER, program, "d", "notes", true, List.of(43));

        List<Admission> saved = savedAdmissions(2);
        assertThat(saved).extracting(Admission::getClientId).containsExactly(CLIENT_ID, 43);
        assertThat(saved.get(0).isTemporaryAdmission()).isTrue();
        verify(restrictionManager).checkClientRestriction(eq(PROGRAM_ID), eq(CLIENT_ID), any(Date.class));
    }

    @DisplayName("should skip the restriction check from the form with an override flag, and pass the temporary flag on")
    @Test
    void shouldSkipTheRestrictionCheck_whenTheOverrideFormIsUsed() throws Exception {
        manager.processAdmission(CLIENT_ID, PROVIDER, program, "d", "notes", true, true);

        assertThat(savedAdmissions(1).get(0).isTemporaryAdmission()).isTrue();
        verifyNoInteractions(restrictionManager);
    }

    @DisplayName("should use the given date, with no temporary bed, from the form with a date")
    @Test
    void shouldUseTheDate_whenTheDateFormIsUsed() throws Exception {
        Date date = new Date(1_700_000_000_000L);

        manager.processAdmission(CLIENT_ID, PROVIDER, program, "d", "notes", date);

        Admission saved = savedAdmissions(1).get(0);
        assertThat(saved.getAdmissionDate()).isEqualTo(date);
        assertThat(saved.isTemporaryAdmission()).isFalse();
        verify(restrictionManager).checkClientRestriction(eq(PROGRAM_ID), eq(CLIENT_ID), any(Date.class));
    }

    @DisplayName("should use the given date and admit the dependents from the form with both")
    @Test
    void shouldUseTheDateAndTheDependents_whenTheLongestShortFormIsUsed() throws Exception {
        Date date = new Date(1_700_000_000_000L);

        manager.processAdmission(CLIENT_ID, PROVIDER, program, "d", "notes", true, List.of(43), date);

        List<Admission> saved = savedAdmissions(2);
        assertThat(saved).extracting(Admission::getClientId).containsExactly(CLIENT_ID, 43);
        assertThat(saved).extracting(Admission::getAdmissionDate).containsExactly(date, date);
        assertThat(saved.get(0).isTemporaryAdmission()).isTrue();
        verify(restrictionManager).checkClientRestriction(eq(PROGRAM_ID), eq(CLIENT_ID), any(Date.class));
    }

    // ---------------------------------------------------------------- the initial admission

    @DisplayName("should save a current admission, with no temporary flag, status or transfer, for an initial admission")
    @Test
    void shouldSaveACurrentAdmission_whenTheInitialAdmissionIsAllowed() throws Exception {
        Date date = new Date(1_700_000_000_000L);

        manager.processInitialAdmission(CLIENT_ID, PROVIDER, program, "initial notes", date);

        Admission saved = savedAdmissions(1).get(0);
        assertThat(saved.getClientId()).isEqualTo(CLIENT_ID);
        assertThat(saved.getProgramId()).isEqualTo(PROGRAM_ID);
        assertThat(saved.getProviderNo()).isEqualTo(PROVIDER);
        assertThat(saved.getAdmissionNotes()).isEqualTo("initial notes");
        assertThat(saved.getAdmissionStatus()).isEqualTo(Admission.STATUS_CURRENT);
        assertThat(saved.getAdmissionDate()).isEqualTo(date);
        assertThat(saved.getTeamId()).isNull();
        assertThat(saved.isTemporaryAdmission()).isFalse();
        assertThat(saved.getClientStatusId()).isNull();
        verifyNoInteractions(queueDao, referralDao, statusDao, vacancyDao);
        verify(admissionDao, never()).getTemporaryAdmission(any());
    }

    @DisplayName("should date an initial admission now when no date is given")
    @Test
    void shouldDateTheInitialAdmissionNow_whenNoDateIsGiven() throws Exception {
        long before = System.currentTimeMillis();

        manager.processInitialAdmission(CLIENT_ID, PROVIDER, program, "n", null);

        assertThat(savedAdmissions(1).get(0).getAdmissionDate().getTime()).isBetween(before, System.currentTimeMillis());
    }

    @DisplayName("should refuse an initial admission to a full program and save nothing")
    @ParameterizedTest(name = "{0} members of {1} allowed: full is {2}")
    @CsvSource({"10, 10, true", "11, 10, true", "9, 10, false"})
    void shouldRefuseTheInitialAdmission_whenTheProgramIsFull(int members, int max, boolean full) throws Exception {
        program = programWithRoom(PROGRAM_ID, members, max);

        if (full) {
            assertThatThrownBy(() -> manager.processInitialAdmission(CLIENT_ID, PROVIDER, program, "n", null))
                    .isInstanceOf(ProgramFullException.class);
            verify(admissionDao, never()).saveAdmission(any());
            verifyNoInteractions(restrictionManager);
        } else {
            manager.processInitialAdmission(CLIENT_ID, PROVIDER, program, "n", null);
            savedAdmissions(1);
        }
    }

    @DisplayName("should refuse an initial admission when a restriction is in place, with no way to override it")
    @Test
    void shouldRefuseTheInitialAdmission_whenARestrictionIsInPlace() {
        ProgramClientRestriction restriction = new ProgramClientRestriction();
        when(restrictionManager.checkClientRestriction(eq(PROGRAM_ID), eq(CLIENT_ID), any(Date.class))).thenReturn(restriction);
        long before = System.currentTimeMillis();

        assertThatThrownBy(() -> manager.processInitialAdmission(CLIENT_ID, PROVIDER, program, "n", null))
                .isInstanceOfSatisfying(ServiceRestrictionException.class, e -> {
                    assertThat(e.getRestriction()).isSameAs(restriction);
                    assertThat(e).hasMessage("service restriction in place");
                });

        ArgumentCaptor<Date> asOf = ArgumentCaptor.forClass(Date.class);
        verify(restrictionManager).checkClientRestriction(eq(PROGRAM_ID), eq(CLIENT_ID), asOf.capture());
        assertThat(asOf.getValue().getTime()).isBetween(before, System.currentTimeMillis());
        verify(admissionDao, never()).saveAdmission(any());
        verify(admissionDao, never()).getCurrentAdmission(any(), any());
    }

    @DisplayName("should refuse an initial admission when the client is already in the program")
    @Test
    void shouldRefuseTheInitialAdmission_whenTheClientIsAlreadyAdmitted() {
        when(admissionDao.getCurrentAdmission(PROGRAM_ID, CLIENT_ID)).thenReturn(new Admission());

        assertThatThrownBy(() -> manager.processInitialAdmission(CLIENT_ID, PROVIDER, program, "n", null))
                .isInstanceOf(AlreadyAdmittedException.class);
        verify(admissionDao, never()).saveAdmission(any());
    }

    @DisplayName("should report a full program, then a restriction, then an existing admission, in that order")
    @Test
    void shouldCheckInOrder_whenTheInitialAdmissionHasSeveralProblems() {
        program = programWithRoom(PROGRAM_ID, 10, 10);
        when(restrictionManager.checkClientRestriction(anyInt(), anyInt(), any(Date.class)))
                .thenReturn(new ProgramClientRestriction());
        when(admissionDao.getCurrentAdmission(PROGRAM_ID, CLIENT_ID)).thenReturn(new Admission());

        assertThatThrownBy(() -> manager.processInitialAdmission(CLIENT_ID, PROVIDER, program, "n", null))
                .isInstanceOf(ProgramFullException.class);

        program = programWithRoom(PROGRAM_ID, 1, 10);
        assertThatThrownBy(() -> manager.processInitialAdmission(CLIENT_ID, PROVIDER, program, "n", null))
                .isInstanceOf(ServiceRestrictionException.class);
    }
}
