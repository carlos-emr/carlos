/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.PMmodule.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.PMmodule.dao.ClientReferralDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramQueueDao;
import io.github.carlos_emr.carlos.PMmodule.dao.VacancyDao;
import io.github.carlos_emr.carlos.PMmodule.dao.VacancyTemplateDao;
import io.github.carlos_emr.carlos.PMmodule.model.ClientReferral;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramQueue;
import io.github.carlos_emr.carlos.PMmodule.model.Vacancy;
import io.github.carlos_emr.carlos.PMmodule.model.VacancyTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;

/**
 * Unit tests for {@link ProgramQueueManagerImpl}, which had no test of its own.
 *
 * <p>The four collaborating DAOs are mocks, so the tests pin what the manager decides: how a
 * rejection changes the referral and the queue entry, what it does when there is no active entry or
 * no referral, and how the active queue is decorated with the vacancy and template names.
 * All data is invented.</p>
 *
 * <p>{@code getClientReferral} on the real DAO throws {@code IllegalArgumentException} for a null or
 * non-positive id; the stand-in used for a queue entry without a referral id answers the same way, so
 * the test shows what {@code rejectQueue} does with it, as it is.</p>
 */
@DisplayName("ProgramQueueManagerImpl")
@Tag("unit")
class ProgramQueueManagerImplUnitTest {

    private ProgramQueueDao queueDao;
    private ClientReferralDAO referralDao;
    private VacancyDao vacancyDao;
    private VacancyTemplateDao templateDao;
    private ProgramQueueManagerImpl manager;

    @BeforeEach
    void setUp() {
        queueDao = mock(ProgramQueueDao.class);
        referralDao = mock(ClientReferralDAO.class);
        vacancyDao = mock(VacancyDao.class);
        templateDao = mock(VacancyTemplateDao.class);
        manager = new ProgramQueueManagerImpl();
        manager.setProgramQueueDao(queueDao);
        manager.setClientReferralDAO(referralDao);
        manager.setVacancyDao(vacancyDao);
        manager.setVacancyTemplateDao(templateDao);
    }

    private static ProgramQueue activeEntry(Long referralId) {
        ProgramQueue entry = new ProgramQueue();
        entry.setStatus(ProgramQueue.STATUS_ACTIVE);
        entry.setReferralId(referralId);
        return entry;
    }

    @Test
    @DisplayName("should ask for the active entry by the program and client as numbers")
    void shouldAskForTheActiveEntry_byProgramAndClient() {
        ProgramQueue entry = activeEntry(11L);
        when(queueDao.getActiveProgramQueue(7L, 42L)).thenReturn(entry);

        assertThat(manager.getActiveProgramQueue("7", "42")).isSameAs(entry);
    }

    @Test
    @DisplayName("should refuse a program or client id that is not a number")
    void shouldThrowNumberFormat_whenAnIdIsNotANumber() {
        assertThatThrownBy(() -> manager.getActiveProgramQueue("seven", "42"))
                .isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> manager.getActiveProgramQueue("7", "forty-two"))
                .isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> manager.getProgramQueue("q"))
                .isInstanceOf(NumberFormatException.class);
        verifyNoInteractions(queueDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {" 12", "12 "})
    @DisplayName("should refuse an id with a space around it and not trim it")
    void shouldThrowNumberFormat_whenAnIdHasASpaceAround(String padded) {
        assertThatThrownBy(() -> manager.getProgramQueue(padded)).isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> manager.getActiveProgramQueue(padded, "42")).isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> manager.getActiveProgramQueue("7", padded)).isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> manager.rejectQueue(padded, "42", "n", "r")).isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> manager.rejectQueue("7", padded, "n", "r")).isInstanceOf(NumberFormatException.class);
        verifyNoInteractions(queueDao, referralDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "1.5"})
    @DisplayName("should refuse an empty or a decimal id")
    void shouldThrowNumberFormat_whenAnIdIsEmptyOrDecimal(String bad) {
        assertThatThrownBy(() -> manager.getProgramQueue(bad)).isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> manager.getActiveProgramQueue(bad, "42")).isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> manager.getActiveProgramQueue("7", bad)).isInstanceOf(NumberFormatException.class);
        verifyNoInteractions(queueDao, referralDao);
    }

    @Test
    @DisplayName("should load a queue entry by its id as a number")
    void shouldLoadTheEntry_byIdAsNumber() {
        ProgramQueue entry = activeEntry(null);
        when(queueDao.getProgramQueue(5L)).thenReturn(entry);

        assertThat(manager.getProgramQueue("5")).isSameAs(entry);
    }

    @Test
    @DisplayName("should hand back the list the dao returns for a program")
    void shouldReturnTheDaoList_forAProgram() {
        List<ProgramQueue> entries = List.of(activeEntry(null));
        when(queueDao.getProgramQueuesByProgramId(7L)).thenReturn(entries);

        assertThat(manager.getProgramQueuesByProgramId(7L)).isSameAs(entries);
    }

    @Test
    @DisplayName("should save the queue entry through the dao")
    void shouldSaveTheEntry_throughTheDao() {
        ProgramQueue entry = activeEntry(null);

        manager.saveProgramQueue(entry);

        verify(queueDao).saveProgramQueue(entry);
    }

    @Test
    @DisplayName("should return without touching anything when the client has no active entry")
    void shouldReturnWithoutChange_whenThereIsNoActiveEntry() {
        when(queueDao.getActiveProgramQueue(7L, 42L)).thenReturn(null);

        manager.rejectQueue("7", "42", "fake notes", "fake reason");

        verify(queueDao).getActiveProgramQueue(7L, 42L);
        verifyNoInteractions(referralDao);
        verify(queueDao, never()).saveProgramQueue(any());
    }

    @Test
    @DisplayName("should reject the referral with the date, notes and reason")
    void shouldRejectTheReferral_whenTheEntryHasOne() {
        ProgramQueue entry = activeEntry(11L);
        ClientReferral referral = new ClientReferral();
        referral.setStatus("active");
        when(queueDao.getActiveProgramQueue(7L, 42L)).thenReturn(entry);
        when(referralDao.getClientReferral(11L)).thenReturn(referral);
        Date before = new Date();

        manager.rejectQueue("7", "42", "fake notes", "fake reason");

        Date after = new Date();
        assertThat(referral.getStatus()).isEqualTo(ClientReferral.STATUS_REJECTED);
        assertThat(referral.getCompletionNotes()).isEqualTo("fake notes");
        assertThat(referral.getRadioRejectionReason()).isEqualTo("fake reason");
        assertThat(referral.getCompletionDate()).isBetween(before, after, true, true);
        verify(referralDao).saveClientReferral(referral);
    }

    @Test
    @DisplayName("should overwrite the referral's earlier notes and reason with null when none are given")
    void shouldOverwriteWithNull_whenNoNotesOrReasonAreGiven() {
        ProgramQueue entry = activeEntry(11L);
        ClientReferral referral = new ClientReferral();
        referral.setCompletionNotes("earlier notes");
        referral.setRadioRejectionReason("earlier reason");
        when(queueDao.getActiveProgramQueue(7L, 42L)).thenReturn(entry);
        when(referralDao.getClientReferral(11L)).thenReturn(referral);

        manager.rejectQueue("7", "42", null, null);

        assertThat(referral.getStatus()).isEqualTo(ClientReferral.STATUS_REJECTED);
        assertThat(referral.getCompletionNotes()).isNull();
        assertThat(referral.getRadioRejectionReason()).isNull();
        verify(referralDao).saveClientReferral(referral);
    }

    @Test
    @DisplayName("should mark the queue entry rejected and save it")
    void shouldRejectTheEntry_whenTheReferralExists() {
        ProgramQueue entry = activeEntry(11L);
        when(queueDao.getActiveProgramQueue(7L, 42L)).thenReturn(entry);
        when(referralDao.getClientReferral(11L)).thenReturn(new ClientReferral());

        manager.rejectQueue("7", "42", "fake notes", "fake reason");

        assertThat(entry.getStatus()).isEqualTo(ProgramQueue.STATUS_REJECTED);
        verify(queueDao).saveProgramQueue(entry);
    }

    @Test
    @DisplayName("should save the referral before the queue entry")
    void shouldSaveTheReferral_beforeTheEntry() {
        ProgramQueue entry = activeEntry(11L);
        ClientReferral referral = new ClientReferral();
        when(queueDao.getActiveProgramQueue(7L, 42L)).thenReturn(entry);
        when(referralDao.getClientReferral(11L)).thenReturn(referral);

        manager.rejectQueue("7", "42", "fake notes", "fake reason");

        InOrder order = inOrder(referralDao, queueDao);
        order.verify(referralDao).saveClientReferral(referral);
        order.verify(queueDao).saveProgramQueue(entry);
    }

    @Test
    @DisplayName("should reject only the queue entry when its referral is not found")
    void shouldRejectOnlyTheEntry_whenTheReferralIsNotFound() {
        ProgramQueue entry = activeEntry(11L);
        when(queueDao.getActiveProgramQueue(7L, 42L)).thenReturn(entry);
        when(referralDao.getClientReferral(11L)).thenReturn(null);

        manager.rejectQueue("7", "42", "fake notes", "fake reason");

        assertThat(entry.getStatus()).isEqualTo(ProgramQueue.STATUS_REJECTED);
        verify(referralDao, never()).saveClientReferral(any());
        verify(queueDao).saveProgramQueue(entry);
    }

    @Test
    @DisplayName("should pass the failure on and change nothing when the entry has no referral id")
    void shouldPassTheFailureOn_whenTheEntryHasNoReferralId() {
        ProgramQueue entry = activeEntry(null);
        when(queueDao.getActiveProgramQueue(7L, 42L)).thenReturn(entry);
        // Stands in for the real dao, which throws for a null id (ClientReferralDAOImpl.getClientReferral).
        when(referralDao.getClientReferral(null)).thenThrow(new IllegalArgumentException());

        assertThatThrownBy(() -> manager.rejectQueue("7", "42", "fake notes", "fake reason"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(entry.getStatus()).isEqualTo(ProgramQueue.STATUS_ACTIVE);
        verify(referralDao, never()).saveClientReferral(any());
        verify(queueDao, never()).saveProgramQueue(any());
    }

    @Test
    @DisplayName("should refuse a program id that is not a number before looking for the entry")
    void shouldThrowNumberFormat_whenRejectingWithABadProgramId() {
        assertThatThrownBy(() -> manager.rejectQueue("seven", "42", "n", "r"))
                .isInstanceOf(NumberFormatException.class);

        verifyNoInteractions(queueDao, referralDao);
    }

    @Test
    @DisplayName("should return each active entry unchanged when it has no referral id")
    void shouldReturnEntriesUnchanged_whenThereIsNoReferralId() {
        ProgramQueue first = activeEntry(null);
        ProgramQueue second = activeEntry(null);
        List<ProgramQueue> fromDao = List.of(first, second);
        when(queueDao.getActiveProgramQueuesByProgramId(7L)).thenReturn(fromDao);

        List<ProgramQueue> result = manager.getActiveProgramQueuesByProgramId(7L);

        // ProgramQueue.equals compares ids and these entries have none, so the same entries are compared by identity.
        assertThat(result).usingElementComparator((a, b) -> a == b ? 0 : 1).containsExactly(first, second);
        assertThat(result).isNotSameAs(fromDao);
        assertThat(first.getVacancyName()).isNull();
        verifyNoInteractions(referralDao, vacancyDao, templateDao);
    }

    @Test
    @DisplayName("should return a new empty list and ask nothing else when there are no active entries")
    void shouldReturnAnEmptyList_whenThereAreNoActiveEntries() {
        List<ProgramQueue> fromDao = List.of();
        when(queueDao.getActiveProgramQueuesByProgramId(7L)).thenReturn(fromDao);

        List<ProgramQueue> result = manager.getActiveProgramQueuesByProgramId(7L);

        assertThat(result).isEmpty();
        assertThat(result).isNotSameAs(fromDao);
        verifyNoInteractions(referralDao, vacancyDao, templateDao);
    }

    @Test
    @DisplayName("should leave the names empty when the referral names no vacancy")
    void shouldLeaveTheNamesEmpty_whenTheReferralNamesNoVacancy() {
        ProgramQueue entry = activeEntry(11L);
        ClientReferral referral = new ClientReferral();
        referral.setSelectVacancy(null);
        referral.setVacancyId(3);
        when(queueDao.getActiveProgramQueuesByProgramId(7L)).thenReturn(List.of(entry));
        when(referralDao.getClientReferral(11L)).thenReturn(referral);

        manager.getActiveProgramQueuesByProgramId(7L);

        assertThat(entry.getVacancyName()).isNull();
        assertThat(entry.getVacancyTemplateName()).isNull();
        verifyNoInteractions(vacancyDao, templateDao);
    }

    @Test
    @DisplayName("should set the vacancy name and the template name of a referral that names a vacancy")
    void shouldSetBothNames_whenTheVacancyAndTemplateExist() {
        ProgramQueue entry = activeEntry(11L);
        ClientReferral referral = new ClientReferral();
        referral.setSelectVacancy("Fake vacancy");
        referral.setVacancyId(3);
        Vacancy vacancy = new Vacancy();
        vacancy.setTemplateId(9);
        VacancyTemplate template = new VacancyTemplate();
        template.setName("Fake template");
        when(queueDao.getActiveProgramQueuesByProgramId(7L)).thenReturn(List.of(entry));
        when(referralDao.getClientReferral(11L)).thenReturn(referral);
        when(vacancyDao.getVacancyById(3)).thenReturn(vacancy);
        when(templateDao.getVacancyTemplate(9)).thenReturn(template);

        manager.getActiveProgramQueuesByProgramId(7L);

        assertThat(entry.getVacancyName()).isEqualTo("Fake vacancy");
        assertThat(entry.getVacancyTemplateName()).isEqualTo("Fake template");
    }

    @Test
    @DisplayName("should set the vacancy name only when the vacancy is not found")
    void shouldSetOnlyTheVacancyName_whenTheVacancyIsNotFound() {
        ProgramQueue entry = activeEntry(11L);
        ClientReferral referral = new ClientReferral();
        referral.setSelectVacancy("Fake vacancy");
        referral.setVacancyId(3);
        when(queueDao.getActiveProgramQueuesByProgramId(7L)).thenReturn(List.of(entry));
        when(referralDao.getClientReferral(11L)).thenReturn(referral);
        when(vacancyDao.getVacancyById(3)).thenReturn(null);

        manager.getActiveProgramQueuesByProgramId(7L);

        assertThat(entry.getVacancyName()).isEqualTo("Fake vacancy");
        assertThat(entry.getVacancyTemplateName()).isNull();
        verifyNoInteractions(templateDao);
    }

    @Test
    @DisplayName("should give an empty template name when the template is not found")
    void shouldGiveAnEmptyTemplateName_whenTheTemplateIsNotFound() {
        ProgramQueue entry = activeEntry(11L);
        ClientReferral referral = new ClientReferral();
        referral.setSelectVacancy("Fake vacancy");
        referral.setVacancyId(3);
        Vacancy vacancy = new Vacancy();
        vacancy.setTemplateId(9);
        when(queueDao.getActiveProgramQueuesByProgramId(7L)).thenReturn(List.of(entry));
        when(referralDao.getClientReferral(11L)).thenReturn(referral);
        when(vacancyDao.getVacancyById(3)).thenReturn(vacancy);
        when(templateDao.getVacancyTemplate(9)).thenReturn(null);

        manager.getActiveProgramQueuesByProgramId(7L);

        assertThat(entry.getVacancyTemplateName()).isEmpty();
    }

    @Test
    @DisplayName("should look up vacancy 0 and template 0 when the ids are missing")
    void shouldLookUpZero_whenTheVacancyAndTemplateIdsAreMissing() {
        ProgramQueue entry = activeEntry(11L);
        ClientReferral referral = new ClientReferral();
        referral.setSelectVacancy("Fake vacancy");
        referral.setVacancyId(null);
        Vacancy vacancy = new Vacancy();
        vacancy.setTemplateId(null);
        VacancyTemplate template = new VacancyTemplate();
        template.setName("Fake template");
        when(queueDao.getActiveProgramQueuesByProgramId(7L)).thenReturn(List.of(entry));
        when(referralDao.getClientReferral(11L)).thenReturn(referral);
        when(vacancyDao.getVacancyById(0)).thenReturn(vacancy);
        when(templateDao.getVacancyTemplate(0)).thenReturn(template);

        manager.getActiveProgramQueuesByProgramId(7L);

        verify(vacancyDao).getVacancyById(0);
        verify(templateDao).getVacancyTemplate(0);
        assertThat(entry.getVacancyTemplateName()).isEqualTo("Fake template");
    }

    @Test
    @DisplayName("should decorate every entry and keep their order")
    void shouldDecorateEveryEntry_inTheDaoOrder() {
        ProgramQueue plain = activeEntry(null);
        ProgramQueue named = activeEntry(11L);
        ProgramQueue another = activeEntry(12L);
        ClientReferral firstReferral = new ClientReferral();
        firstReferral.setSelectVacancy("Fake vacancy A");
        ClientReferral secondReferral = new ClientReferral();
        secondReferral.setSelectVacancy("Fake vacancy B");
        when(queueDao.getActiveProgramQueuesByProgramId(7L)).thenReturn(List.of(plain, named, another));
        when(referralDao.getClientReferral(11L)).thenReturn(firstReferral);
        when(referralDao.getClientReferral(12L)).thenReturn(secondReferral);

        List<ProgramQueue> result = manager.getActiveProgramQueuesByProgramId(7L);

        assertThat(result).usingElementComparator((a, b) -> a == b ? 0 : 1).containsExactly(plain, named, another);
        assertThat(plain.getVacancyName()).isNull();
        assertThat(named.getVacancyName()).isEqualTo("Fake vacancy A");
        assertThat(another.getVacancyName()).isEqualTo("Fake vacancy B");
    }

    @Test
    @DisplayName("should fail with a null pointer when the referral of an active entry is missing")
    void shouldThrowNullPointer_whenTheReferralOfAnActiveEntryIsMissing() {
        ProgramQueue entry = activeEntry(11L);
        when(queueDao.getActiveProgramQueuesByProgramId(7L)).thenReturn(List.of(entry));
        when(referralDao.getClientReferral(11L)).thenReturn(null);

        assertThatThrownBy(() -> manager.getActiveProgramQueuesByProgramId(7L))
                .isInstanceOf(NullPointerException.class);
    }
}
