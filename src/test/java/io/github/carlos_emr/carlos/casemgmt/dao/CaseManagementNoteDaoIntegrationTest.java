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
package io.github.carlos_emr.carlos.casemgmt.dao;

import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementSearchBean;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.model.Provider;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledIfEnvironmentVariable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link CaseManagementNoteDAO} multi-parameter query methods.
 *
 * <p>These tests validate HQL queries with positional parameters (?1, ?2, ...)
 * bind correctly, ensuring safe migration to Hibernate 6 named parameter syntax.
 * Tests cover CRUD operations, multi-parameter searches, and edge cases.</p>
 *
 * <p><b>Test Strategy:</b> Create distinct test data where incorrect parameter
 * binding would return wrong results, then verify only correct data is returned.</p>
 *
 * @since 2026-02-26
 * @see CaseManagementNoteDAO
 * @see CaseManagementNote
 */
@DisplayName("CaseManagementNoteDAO Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("casemgmt")
public class CaseManagementNoteDaoIntegrationTest extends CaseManagementNoteDaoBaseIntegrationTest {

    @Test
    void shouldKeepUnknownDatedLatestNotesVisible_inDefaultCppAndIssueLists() {
        Issue issue = createIssue("CDS_UNDATED", "Synthetic undated source history");
        CaseManagementIssue patientIssue = createCaseManagementIssue("4512", issue);
        Date current = Date.from(java.time.Instant.parse("2025-01-02T10:00:00Z"));
        CaseManagementNote prior = createNoteWithIssue("4512", "Earlier dated revision", current, patientIssue);
        CaseManagementNote undated = createNoteWithIssue("4512", "Latest source date is unknown", current, patientIssue);
        undated.setUuid(prior.getUuid());
        undated.setObservation_date(null);
        CaseManagementNote shiftedPrior = createNoteWithIssue("4512", "Earlier visible revision", current, patientIssue);
        CaseManagementNote shiftedLatest = createNoteWithIssue("4512", "Latest corrected date predates filter",
                Date.from(java.time.Instant.parse("1999-01-01T10:00:00Z")), patientIssue);
        shiftedLatest.setUuid(shiftedPrior.getUuid());
        entityManager.flush();
        entityManager.clear();

        assertThat(caseManagementNoteDAO.getCPPNotes("4512", issue.getId(), "2020-01-01"))
                .extracting(CaseManagementNote::getId).containsExactly(undated.getId());
        assertThat(caseManagementNoteDAO.getNotesByDemographic("4512", new String[]{issue.getId().toString()}, "2020-01-01"))
                .extracting(CaseManagementNote::getId).containsExactly(undated.getId());
    }

    @Test
    @DisplayName("should load legacy notes with a NULL appointment number and preserve the primitive API")
    void shouldLoadNote_whenAppointmentNumberIsNull() {
        CaseManagementNote note = createNote("3946", "FAKE export note without an appointment");
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE casemgmt_note SET appointmentNo=NULL WHERE note_id=?1")
                .setParameter(1, note.getId()).executeUpdate();
        entityManager.clear();

        CaseManagementNote loaded = caseManagementNoteDAO.getNote(note.getId());
        assertThat(loaded.getAppointmentNo()).isZero();
        assertThat(loaded.getNote()).isEqualTo("FAKE export note without an appointment");
        loaded.setAppointmentNo(12345);
        entityManager.flush();
        entityManager.clear();
        assertThat(caseManagementNoteDAO.getNote(note.getId()).getAppointmentNo()).isEqualTo(12345);
    }

    @Test
    @DisplayName("should include the entire final print day and exclude the following midnight")
    void shouldSelectWholePrintDay_withExclusiveEndBoundary() {
        java.time.Instant midnight = java.time.Instant.parse("2026-10-03T00:00:00Z");
        CaseManagementNote first = createNote("4171", "FAKE midnight note", Date.from(midnight));
        CaseManagementNote late = createNote("4171", "FAKE late note", Date.from(midnight.plusSeconds(86399)));
        createNote("4171", "FAKE previous day", Date.from(midnight.minusSeconds(1)));
        createNote("4171", "FAKE next day", Date.from(midnight.plusSeconds(86400)));
        createNote("4172", "FAKE different patient", Date.from(midnight.plusSeconds(3600)));
        entityManager.flush();
        entityManager.clear();

        assertThat(caseManagementNoteDAO.getNotesByDemographicDateRange("4171",
                Date.from(midnight), Date.from(midnight.plusSeconds(86400))))
                .extracting(CaseManagementNote::getId).containsExactly(first.getId(), late.getId());
    }

    /** Tests for CRUD operations on CaseManagementNote entities. */
    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @Tag("read")
        @DisplayName("should retrieve note by valid ID")
        void shouldRetrieveNote_whenValidIdProvided() {
            // Given
            CaseManagementNote note = createNote("111", "Test note content");
            // Flush Hibernate session to sync HibernateDaoSupport writes to the database
            hibernateTemplate.flush();

            // When
            CaseManagementNote found = caseManagementNoteDAO.getNote(note.getId());

            // Then
            assertThat(found).isNotNull();
            assertThat(found.getId()).isEqualTo(note.getId());
            assertThat(found.getNote()).isEqualTo("Test note content");
        }

        @Test
        @Tag("create")
        @DisplayName("should persist valid note data")
        void shouldPersistNote_whenValidDataProvided() {
            // Given
            CaseManagementNote note = new CaseManagementNote();
            note.setDemographic_no("500");
            note.setNote("Persisted note");
            note.setProviderNo("999998");
            note.setUuid(UUID.randomUUID().toString());
            note.setUpdate_date(new Date());
            note.setObservation_date(new Date());
            note.setSigned(false);
            note.setArchived(false);
            note.setLocked(false);

            // When
            caseManagementNoteDAO.saveNote(note);
            hibernateTemplate.flush();

            // Then
            assertThat(note.getId()).isPositive();
            CaseManagementNote found = caseManagementNoteDAO.getNote(note.getId());
            assertThat(found).isNotNull();
            assertThat(found.getNote()).isEqualTo("Persisted note");
        }

        @Test
        @Tag("create")
        @DisplayName("should verify UUID is preserved on save")
        void shouldPreserveUuid_whenNoteSaved() {
            // Given
            String assignedUuid = UUID.randomUUID().toString();
            CaseManagementNote note = new CaseManagementNote();
            note.setDemographic_no("501");
            note.setNote("UUID test");
            note.setProviderNo("999998");
            note.setUuid(assignedUuid);
            note.setUpdate_date(new Date());
            note.setObservation_date(new Date());
            note.setSigned(false);
            note.setArchived(false);
            note.setLocked(false);

            // When
            caseManagementNoteDAO.saveNote(note);
            hibernateTemplate.flush();

            // Then
            CaseManagementNote found = caseManagementNoteDAO.getNote(note.getId());
            assertThat(found.getUuid()).isEqualTo(assignedUuid);
        }

        @Test
        @Tag("update")
        @DisplayName("should update note with changes")
        void shouldUpdateNote_whenChangesProvided() {
            // Given
            CaseManagementNote note = createNote("502", "Original content");
            hibernateTemplate.flush();

            // When
            note.setNote("Updated content");
            caseManagementNoteDAO.updateNote(note);
            hibernateTemplate.flush();

            // Then
            CaseManagementNote found = caseManagementNoteDAO.getNote(note.getId());
            assertThat(found.getNote()).isEqualTo("Updated content");
        }

        @Test
        @Tag("create")
        @DisplayName("should return ID when saving and returning")
        void shouldReturnId_whenSavingAndReturning() {
            // Given
            CaseManagementNote note = new CaseManagementNote();
            note.setDemographic_no("503");
            note.setNote("Save and return test");
            note.setProviderNo("999998");
            note.setUuid(UUID.randomUUID().toString());
            note.setUpdate_date(new Date());
            note.setObservation_date(new Date());
            note.setSigned(false);
            note.setArchived(false);
            note.setLocked(false);

            // When - saveAndReturn persists and returns the note entity
            Object result = caseManagementNoteDAO.saveAndReturn(note);
            hibernateTemplate.flush();

            // Then - result should be the persisted note with a generated ID
            assertThat(result).isInstanceOf(CaseManagementNote.class);
            CaseManagementNote returned = (CaseManagementNote) result;
            assertThat(returned.getId()).isNotNull();
            assertThat(returned.getId()).isEqualTo(note.getId());
            assertThat(returned.getId()).isPositive();
        }

        @Test
        @Tag("read")
        @DisplayName("should return null when note ID does not exist")
        void shouldReturnNull_whenNoteIdDoesNotExist() {
            // When -- Long.MAX_VALUE is guaranteed not to exist in the test database
            CaseManagementNote result = caseManagementNoteDAO.getNote(Long.MAX_VALUE);

            // Then -- HibernateTemplate.get() returns null for unknown IDs; no NPE should be thrown
            assertThat(result).isNull();
        }
    }

    /** Tests for getCaseManagementNoteByProgramIdAndObservationDate (3 params). */
    @Nested
    @DisplayName("getCaseManagementNoteByProgramIdAndObservationDate (3 params)")
    class GetByProgramIdAndDateRange {

        @Test
        @Tag("query")
        @DisplayName("should filter by all three parameters - programId, minDate, maxDate")
        void shouldFilterByAllThreeParams_whenSearchingByProgramAndDateRange() {
            // Given
            Date jan15 = createDate(2024, 1, 15);
            Date jan1 = createDate(2024, 1, 1);
            Date jan31 = createDate(2024, 1, 31);
            Date feb15 = createDate(2024, 2, 15);

            CaseManagementNote matchNote = createNoteWithProgram(100, jan15);
            CaseManagementNote wrongProgram = createNoteWithProgram(200, jan15);
            CaseManagementNote beforeRange = createNoteWithProgram(100, createDate(2023, 12, 15));
            CaseManagementNote afterRange = createNoteWithProgram(100, feb15);
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getCaseManagementNoteByProgramIdAndObservationDate(100, jan1, jan31);

            // Then
            assertThat(results)
                .isNotNull()
                .extracting(CaseManagementNote::getId)
                .contains(matchNote.getId())
                .doesNotContain(wrongProgram.getId(), beforeRange.getId(), afterRange.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when no notes match all criteria")
        void shouldReturnEmptyList_whenNoNotesMatchAllCriteria() {
            // Given
            createNoteWithProgram(100, createDate(2024, 1, 15));
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getCaseManagementNoteByProgramIdAndObservationDate(
                    999, createDate(2024, 1, 1), createDate(2024, 1, 31));

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should include notes exactly on boundary dates")
        void shouldIncludeNotesOnBoundaryDates_whenSearchingByDateRange() {
            // Given
            Date jan1 = createDate(2024, 1, 1);
            Date jan31 = createDate(2024, 1, 31);

            CaseManagementNote onMinDate = createNoteWithProgram(100, jan1);
            CaseManagementNote onMaxDate = createNoteWithProgram(100, jan31);
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getCaseManagementNoteByProgramIdAndObservationDate(100, jan1, jan31);

            // Then
            assertThat(results)
                .extracting(CaseManagementNote::getId)
                .contains(onMinDate.getId(), onMaxDate.getId());
        }
    }

    /** Tests for searchDemographicNotes (2 method params; HQL binds demographic_no to ?1 and ?2, searchString to ?3). */
    @Nested
    @DisplayName("searchDemographicNotes (demographic_no → ?1+?2, searchString → ?3)")
    class SearchDemographicNotes {

        @Test
        @Tag("search")
        @DisplayName("should find notes matching search string in correct demographic")
        void shouldFindNotesMatchingSearchString_whenSearchingInSpecificDemographic() {
            // Given
            CaseManagementNote match = createNote("111", "Patient has diabetes mellitus");
            CaseManagementNote wrongDemo = createNote("222", "Patient has diabetes mellitus");
            CaseManagementNote wrongContent = createNote("111", "Patient is healthy");
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> results = caseManagementNoteDAO
                .searchDemographicNotes("111", "%diabetes%");

            // Then
            assertThat(results)
                .isNotNull()
                .extracting(CaseManagementNote::getId)
                .contains(match.getId())
                .doesNotContain(wrongDemo.getId(), wrongContent.getId());
        }

        @Test
        @Tag("search")
        @DisplayName("should return empty list when search string not found")
        void shouldReturnEmptyList_whenSearchStringNotFoundInDemographic() {
            // Given
            createNote("111", "Patient has hypertension");
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> results = caseManagementNoteDAO
                .searchDemographicNotes("111", "nonexistent-term-xyz");

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @Tag("search")
        @DisplayName("should be case-insensitive in search")
        void shouldBeCaseInsensitive_whenSearching() {
            // Given
            CaseManagementNote note = createNote("111", "Patient has DIABETES");
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> results = caseManagementNoteDAO
                .searchDemographicNotes("111", "%diabetes%");

            // Then
            assertThat(results)
                .extracting(CaseManagementNote::getId)
                .contains(note.getId());
        }
    }

    /** Tests for getNotesByDemographicSince (2 params). */
    @Nested
    @DisplayName("getNotesByDemographicSince (2 params)")
    class GetNotesByDemographicSince {

        @Test
        @Tag("query")
        @DisplayName("should filter by both demographic and date")
        void shouldFilterByBothDemographicAndDate_whenGettingNotesSince() {
            // Given
            Date cutoffDate = daysFromNow(-5);
            CaseManagementNote afterCutoff = createNote("111", "Recent note", daysFromNow(-2));
            CaseManagementNote beforeCutoff = createNote("111", "Old note", daysFromNow(-10));
            CaseManagementNote wrongDemoAfter = createNote("222", "Wrong demo recent", daysFromNow(-2));
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getNotesByDemographicSince("111", cutoffDate);

            // Then
            assertThat(results)
                .extracting(CaseManagementNote::getId)
                .contains(afterCutoff.getId())
                .doesNotContain(beforeCutoff.getId(), wrongDemoAfter.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when no recent notes")
        void shouldReturnEmptyList_whenDemographicHasNoRecentNotes() {
            // Given
            createNote("111", "Old note", daysFromNow(-30));
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getNotesByDemographicSince("111", daysFromNow(-1));

            // Then
            assertThat(results).isEmpty();
        }
    }

    /** Tests for getUnsignedRawNoteInfoMapByDemographic (2 params). */
    @Nested
    @DisplayName("getUnsignedRawNoteInfoMapByDemographic (2 params)")
    class GetUnsignedRawNoteInfoMap {

        @Test
        @Tag("query")
        @DisplayName("should filter by demographic and signed status")
        void shouldFilter_byDemographicAndSignedStatus() {
            // Given
            CaseManagementNote unsigned1 = createNoteWithSignedStatus("111", false);
            CaseManagementNote signed1 = createNoteWithSignedStatus("111", true);
            CaseManagementNote unsigned2 = createNoteWithSignedStatus("222", false);
            hibernateTemplate.flush();

            // When
            List<Map<String, Object>> results = caseManagementNoteDAO
                .getUnsignedRawNoteInfoMapByDemographic("111");

            // Then
            assertThat(results).isNotNull();
            List<Long> resultIds = results.stream()
                .map(m -> (Long) m.get("id"))
                .toList();
            assertThat(resultIds)
                .contains(unsigned1.getId())
                .doesNotContain(signed1.getId(), unsigned2.getId());
        }
    }

    /** Tests for note retrieval query methods. */
    @Nested
    @DisplayName("Note retrieval queries")
    class NoteRetrievalQueries {

        @Test
        @Tag("read")
        @DisplayName("should count notes by demographic")
        void shouldCountNotes_byDemographic() {
            // Given
            createNote("333", "Note 1");
            createNote("333", "Note 2");
            createNote("333", "Note 3");
            createNote("444", "Different demo");
            hibernateTemplate.flush();

            // When
            long count = caseManagementNoteDAO.getNotesCountByDemographicId("333");

            // Then
            assertThat(count).isEqualTo(3);
        }

        @Test
        @Tag("read")
        @DisplayName("should get notes by demographic number")
        void shouldGetNotes_byDemographic() {
            // Given
            createNote("555", "First note");
            createNote("555", "Second note");
            createNote("666", "Other demo");
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> results = caseManagementNoteDAO.getNotesByDemographic("555");

            // Then
            assertThat(results)
                .isNotEmpty()
                .extracting(CaseManagementNote::getDemographic_no)
                .allMatch(d -> d.equals("555"));
        }

        @Test
        @Tag("read")
        @DisplayName("should apply note count limits when limit specified")
        void shouldApplyNoteCountLimits_whenLimitSpecified() {
            // Given
            for (int i = 0; i < 5; i++) {
                createNote("777", "Note " + i);
            }
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getNotesByDemographic("777", 2);

            // Then
            assertThat(results).hasSize(2);
        }

        @Test
        @Tag("read")
        @DisplayName("should fetch most recent note by UUID")
        void shouldFetchMostRecentNote_byUuid() {
            // Given
            String sharedUuid = UUID.randomUUID().toString();
            CaseManagementNote older = createNote("888", "Older version");
            older.setUuid(sharedUuid);
            older.setUpdate_date(daysFromNow(-5));
            caseManagementNoteDAO.updateNote(older);

            CaseManagementNote newer = createNote("888", "Newer version");
            newer.setUuid(sharedUuid);
            newer.setUpdate_date(daysFromNow(-1));
            caseManagementNoteDAO.updateNote(newer);
            hibernateTemplate.flush();

            // When
            CaseManagementNote mostRecent = caseManagementNoteDAO.getMostRecentNote(sharedUuid);

            // Then
            assertThat(mostRecent).isNotNull();
            assertThat(mostRecent.getUuid()).isEqualTo(sharedUuid);
        }

        @Test
        @Tag("read")
        @DisplayName("should access complete note history by UUID")
        void shouldAccessNoteHistory_byUuid() {
            // Given
            String sharedUuid = UUID.randomUUID().toString();
            CaseManagementNote v1 = createNote("999", "Version 1");
            v1.setUuid(sharedUuid);
            caseManagementNoteDAO.updateNote(v1);

            CaseManagementNote v2 = createNote("999", "Version 2");
            v2.setUuid(sharedUuid);
            caseManagementNoteDAO.updateNote(v2);
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> history = caseManagementNoteDAO.getNotesByUUID(sharedUuid);

            // Then
            assertThat(history).hasSize(2);
            assertThat(history)
                .extracting(CaseManagementNote::getUuid)
                .allMatch(u -> u.equals(sharedUuid));
        }

        @Test
        @Tag("read")
        @DisplayName("should get most recent notes by appointment number")
        void shouldGetMostRecentNotes_byAppointmentNo() {
            // Given
            CaseManagementNote note1 = createNote("111", "Appointment note");
            note1.setAppointmentNo(12345);
            caseManagementNoteDAO.updateNote(note1);
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getMostRecentNotesByAppointmentNo(12345);

            // Then - should contain the note we linked to appointment 12345
            assertThat(results).hasSize(1);
            assertThat(results.get(0).getId()).isEqualTo(note1.getId());
            assertThat(results.get(0).getNote()).isEqualTo("Appointment note");
        }

        @Test
        @Tag("query")
        @DisplayName("should query notes created after specific date")
        void shouldQueryNotes_afterSpecificDate() {
            // Given
            CaseManagementNote recent = createNote("1010", "Recent", daysFromNow(-1));
            CaseManagementNote old = createNote("1010", "Old", daysFromNow(-30));
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getNotesByDemographicSince("1010", daysFromNow(-5));

            // Then
            assertThat(results)
                .extracting(CaseManagementNote::getId)
                .contains(recent.getId())
                .doesNotContain(old.getId());
        }
    }

    /** Tests for editor theta-join queries (Provider join CaseManagementNote via implicit inner join). */
    @Nested
    @DisplayName("Editor queries (Provider theta-join)")
    class EditorQueries {

        /**
         * Creates and persists a Provider entity for theta-join editor queries.
         *
         * @param providerNo String the unique provider number (max 6 chars per HBM mapping)
         * @param firstName String the provider's first name
         * @param lastName String the provider's last name
         * @return Provider the persisted provider entity
         */
        private Provider ensureProvider(String providerNo, String firstName, String lastName) {
            Provider p = new Provider();
            p.setProviderNo(providerNo);
            p.setFirstName(firstName);
            p.setLastName(lastName);
            p.setSex("M");
            p.setProviderType("doctor");
            // Satisfy NOT NULL constraint from Provider.hbm.xml (dual mapping with SecProvider)
            p.setSpecialty("");
            hibernateTemplate.save(p);
            return p;
        }

        @Test
        @Tag("query")
        @DisplayName("should return editors by note UUID")
        void shouldReturnEditors_byNoteUuid() {
            // Given
            Provider drSmith = ensureProvider("ED0001", "Ed", "Smith");
            Provider drJones = ensureProvider("ED0002", "Ed", "Jones");
            String sharedUuid = UUID.randomUUID().toString();

            CaseManagementNote note1 = createNoteWithProvider("2001", "ED0001");
            note1.setUuid(sharedUuid);
            caseManagementNoteDAO.updateNote(note1);

            CaseManagementNote note2 = createNoteWithProvider("2001", "ED0002");
            note2.setUuid(sharedUuid);
            caseManagementNoteDAO.updateNote(note2);
            hibernateTemplate.flush();

            // When
            CaseManagementNote lookupNote = new CaseManagementNote();
            lookupNote.setUuid(sharedUuid);
            List<Provider> editors = caseManagementNoteDAO.getEditors(lookupNote);

            // Then
            assertThat(editors)
                .isNotEmpty()
                .extracting(Provider::getProviderNo)
                .contains("ED0001", "ED0002");
        }

        @Test
        @Tag("query")
        @DisplayName("should return all editors by demographic number")
        void shouldReturnAllEditors_byDemographicNo() {
            // Given
            Provider drA = ensureProvider("AE0001", "Alice", "Editor");
            Provider drB = ensureProvider("AE0002", "Bob", "Editor");
            createNoteWithProvider("3001", "AE0001");
            createNoteWithProvider("3001", "AE0002");
            createNoteWithProvider("3002", "AE0001");  // different demographic
            hibernateTemplate.flush();

            // When
            List<Provider> editors = caseManagementNoteDAO.getAllEditors("3001");

            // Then
            assertThat(editors)
                .isNotEmpty()
                .extracting(Provider::getProviderNo)
                .contains("AE0001", "AE0002");
        }
    }

    /** Tests for note history and raw projection queries. */
    @Nested
    @DisplayName("History and projection queries")
    class HistoryAndProjectionQueries {

        @Test
        @Tag("query")
        @DisplayName("should return note history ordered by update date")
        void shouldReturnHistory_byNoteUuid() {
            // Given
            String sharedUuid = UUID.randomUUID().toString();
            CaseManagementNote v1 = createNote("4001", "Version 1", daysFromNow(-10));
            v1.setUuid(sharedUuid);
            caseManagementNoteDAO.updateNote(v1);

            CaseManagementNote v2 = createNote("4001", "Version 2", daysFromNow(-5));
            v2.setUuid(sharedUuid);
            caseManagementNoteDAO.updateNote(v2);

            CaseManagementNote v3 = createNote("4001", "Version 3", daysFromNow(-1));
            v3.setUuid(sharedUuid);
            caseManagementNoteDAO.updateNote(v3);
            hibernateTemplate.flush();

            // When
            CaseManagementNote lookupNote = new CaseManagementNote();
            lookupNote.setUuid(sharedUuid);
            List<CaseManagementNote> history = caseManagementNoteDAO.getHistory(lookupNote);

            // Then
            assertThat(history)
                .hasSize(3)
                .extracting(CaseManagementNote::getUuid)
                .allMatch(u -> u.equals(sharedUuid));
        }

        @Test
        void shouldOrderHistoryById_whenUpdatesShareOneSecond() {
            String uuid = UUID.randomUUID().toString();
            Date timestamp = Date.from(java.time.Instant.parse("2026-10-05T12:00:00Z"));
            CaseManagementNote first = createNote("4001", "First same-second revision", timestamp);
            CaseManagementNote second = createNote("4001", "Newest same-second revision", timestamp);
            CaseManagementNote earlier = createNote("4001", "Earlier timestamp but larger ID",
                    new Date(timestamp.getTime() - 1000));
            for (CaseManagementNote note : List.of(first, second, earlier)) {
                note.setUuid(uuid);
                caseManagementNoteDAO.saveNote(note);
            }
            hibernateTemplate.flush();
            entityManager.clear();
            assertThat(caseManagementNoteDAO.getHistory(first))
                    .extracting(CaseManagementNote::getId)
                    .containsExactly(earlier.getId(), first.getId(), second.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return raw note info as Object array by demographic")
        void shouldReturnRawNoteInfo_byDemographic() {
            // Given
            createNote("5001", "Raw info test note 1");
            createNote("5001", "Raw info test note 2");
            createNote("5002", "Different demo");
            hibernateTemplate.flush();

            // When
            List<Object[]> results = caseManagementNoteDAO.getRawNoteInfoByDemographic("5001");

            // Then
            assertThat(results)
                .isNotEmpty()
                .hasSize(2);
            // Each Object[] should contain: id, observation_date, providerNo, program_no, reporter_caisi_role, uuid
            Object[] first = results.get(0);
            assertThat(first).hasSize(6);
        }

        @Test
        @Tag("query")
        @DisplayName("should return raw note info as Map by demographic")
        void shouldReturnRawNoteInfoMap_byDemographic() {
            // Given
            createNote("6001", "Map projection test 1");
            createNote("6001", "Map projection test 2");
            createNote("6002", "Different demo");
            hibernateTemplate.flush();

            // When
            List<Map<String, Object>> results = caseManagementNoteDAO.getRawNoteInfoMapByDemographic("6001");

            // Then
            assertThat(results)
                .isNotEmpty()
                .hasSize(2);
            // Verify map keys from the HQL projection
            Map<String, Object> first = results.get(0);
            assertThat(first).containsKeys("id", "observation_date", "providerNo", "uuid");
        }

        @Test
        @Tag("query")
        @DisplayName("should return most recent notes by demographic number")
        void shouldReturnMostRecentNotes_byDemographicNo() {
            // Given — two notes with different UUIDs for same demographic
            CaseManagementNote note1 = createNote("7001", "First note");
            CaseManagementNote note2 = createNote("7001", "Second note");
            createNote("7002", "Different demo");
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> results = caseManagementNoteDAO.getMostRecentNotes(7001);

            // Then
            assertThat(results)
                .isNotEmpty()
                .extracting(CaseManagementNote::getDemographic_no)
                .allMatch(d -> d.equals("7001"));
        }
    }

    /**
     * Tests for getCPPNotes(String demoNo, long issueId, String staleDate).
     *
     * <p>This method joins CaseManagementNote with its issues collection and filters
     * by issue_id, demographic_no, and observation_date. The current HQL has a known bug:
     * the subquery uses {@code from cmn} instead of {@code from CaseManagementNote cmn2},
     * which causes a QuerySyntaxException. Tests document this pre-change behavior.</p>
     */
    @Nested
    @DisplayName("getCPPNotes (3 params: demoNo, issueId, staleDate)")
    class GetCPPNotes {

        private Issue cppIssue;
        private CaseManagementIssue cmi;
        private static final String DEMO_NO = "10100";

        @BeforeEach
        void setUp() {
            cppIssue = createIssue("CPP001", "Ongoing Concerns");
            cmi = createCaseManagementIssue(DEMO_NO, cppIssue);
            hibernateTemplate.flush();
        }

        @Test
        @Tag("query")
        @DisplayName("should return CPP notes when issue linked to note with valid staleDate")
        void shouldReturnCPPNotes_whenIssueLinkedToNote() {
            // Given — note linked to the CPP issue, after the stale date
            CaseManagementNote note = createNoteWithIssue(DEMO_NO, "CPP concern note",
                createDate(2024, 6, 15), cmi);

            // When — the HQL subquery uses "from cmn" which Hibernate 5 treats as a
            // correlated subquery reference to the outer alias. This works but is
            // semantically incorrect (PR #89 rewrites to "from CaseManagementNote cmn2").
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getCPPNotes(DEMO_NO, cppIssue.getId(), "2024-01-01");

            // Then — note should be found (observation_date 2024-06-15 >= stale 2024-01-01)
            assertThat(results)
                .extracting(CaseManagementNote::getId)
                .contains(note.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should fall back to epoch date when staleDate is null")
        void shouldUseEpochDate_whenStaleDateIsNull() {
            // Given — note with recent observation date
            CaseManagementNote note = createNoteWithIssue(DEMO_NO, "CPP note for null staleDate",
                createDate(2024, 3, 1), cmi);

            // When — null staleDate falls back to epoch (1970-02-01),
            // so all notes after epoch should be returned
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getCPPNotes(DEMO_NO, cppIssue.getId(), null);

            // Then — the epoch date is far in the past, so the note qualifies
            assertThat(results)
                .extracting(CaseManagementNote::getId)
                .contains(note.getId());
        }
    }

    /**
     * Tests for getActiveNotesByDemographic(String demographic_no, String[] issues).
     *
     * <p>This method has two branches: single-issue (uses positional params) and
     * multi-issue (concatenates issue IDs into IN clause). Both filter for non-archived
     * notes and select the most recent version per UUID.</p>
     */
    @Nested
    @DisplayName("getActiveNotesByDemographic (2 params: demoNo, issues[])")
    class GetActiveNotesByDemographic {

        private Issue issue1;
        private Issue issue2;
        private CaseManagementIssue cmi1;
        private CaseManagementIssue cmi2;
        private static final String DEMO_NO = "10200";

        @BeforeEach
        void setUp() {
            issue1 = createIssue("ACT001", "Active Issue 1");
            issue2 = createIssue("ACT002", "Active Issue 2");
            cmi1 = createCaseManagementIssue(DEMO_NO, issue1);
            cmi2 = createCaseManagementIssue(DEMO_NO, issue2);
            hibernateTemplate.flush();
        }

        @Test
        @Tag("query")
        @DisplayName("should return active notes for single issue")
        void shouldReturnActiveNotes_forSingleIssue() {
            // Given — one active note linked to issue1, one archived, one for wrong demo
            CaseManagementNote activeNote = createNoteWithIssue(DEMO_NO, "Active note",
                createDate(2024, 5, 1), cmi1);

            CaseManagementNote archivedNote = createNote(DEMO_NO, "Archived note", createDate(2024, 5, 2));
            archivedNote.setArchived(true);
            archivedNote.getIssues().add(cmi1);
            caseManagementNoteDAO.updateNote(archivedNote);

            CaseManagementNote wrongDemo = createNoteWithIssue("10299", "Wrong demo",
                createDate(2024, 5, 1),
                createCaseManagementIssue("10299", issue1));
            hibernateTemplate.flush();

            // When — the issues[] array contains Issue entity IDs (i.issue_id FK values)
            String[] issueIds = new String[]{String.valueOf(issue1.getId())};
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getActiveNotesByDemographic(DEMO_NO, issueIds);

            // Then — only the active, correct-demo note should be returned
            assertThat(results)
                .extracting(CaseManagementNote::getId)
                .contains(activeNote.getId())
                .doesNotContain(archivedNote.getId(), wrongDemo.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return active notes for multiple issues via IN clause")
        void shouldReturnActiveNotes_forMultipleIssues() {
            // Given — notes linked to different issues
            CaseManagementNote note1 = createNoteWithIssue(DEMO_NO, "Issue 1 note",
                createDate(2024, 5, 1), cmi1);
            CaseManagementNote note2 = createNoteWithIssue(DEMO_NO, "Issue 2 note",
                createDate(2024, 5, 2), cmi2);
            hibernateTemplate.flush();

            // When — multi-element array triggers the IN clause branch;
            // uses Issue entity IDs (i.issue_id FK values), not CMI primary keys
            String[] issueIds = new String[]{
                String.valueOf(issue1.getId()),
                String.valueOf(issue2.getId())
            };
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getActiveNotesByDemographic(DEMO_NO, issueIds);

            // Then — notes from both issues should be returned
            assertThat(results)
                .extracting(CaseManagementNote::getId)
                .contains(note1.getId(), note2.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when issues array is null")
        void shouldReturnEmptyList_whenIssuesArrayIsNull() {
            // When
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getActiveNotesByDemographic(DEMO_NO, null);

            // Then
            assertThat(results).isEmpty();
        }
    }

    /**
     * Tests for getNotesByDemographic(String demographic_no, String[] issueIds, Integer maxNotes).
     *
     * <p>This method adds pagination via maxNotes parameter. Uses single-issue (positional params)
     * and multi-issue (concatenated IN clause) branches. maxNotes=-1 means no limit.</p>
     */
    @Nested
    @DisplayName("getNotesByDemographic (3 params: demoNo, issueIds[], maxNotes)")
    class GetNotesByDemographicWithIssuesAndLimit {

        private Issue issue1;
        private Issue issue2;
        private CaseManagementIssue cmi1;
        private CaseManagementIssue cmi2;
        private static final String DEMO_NO = "10300";

        @BeforeEach
        void setUp() {
            issue1 = createIssue("LIM001", "Limit Issue 1");
            issue2 = createIssue("LIM002", "Limit Issue 2");
            cmi1 = createCaseManagementIssue(DEMO_NO, issue1);
            cmi2 = createCaseManagementIssue(DEMO_NO, issue2);
            hibernateTemplate.flush();
        }

        @Test
        @Tag("query")
        @DisplayName("should return limited notes for single issue")
        void shouldReturnLimitedNotes_forSingleIssue() {
            // Given — create 3 notes with distinct UUIDs linked to same issue
            for (int i = 0; i < 3; i++) {
                createNoteWithIssue(DEMO_NO, "Limit note " + i,
                    createDate(2024, 6, 1 + i), cmi1);
            }

            // When — limit to 2; uses Issue entity ID (i.issue_id FK)
            String[] issueIds = new String[]{String.valueOf(issue1.getId())};
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getNotesByDemographic(DEMO_NO, issueIds, 2);

            // Then — at most 2 notes returned
            assertThat(results).hasSizeLessThanOrEqualTo(2);
        }

        @Test
        @Tag("query")
        @DisplayName("should return all notes when maxNotes is negative one")
        void shouldReturnAllNotes_whenMaxNotesIsNegativeOne() {
            // Given — create 3 notes
            for (int i = 0; i < 3; i++) {
                createNoteWithIssue(DEMO_NO, "Unlimited note " + i,
                    createDate(2024, 7, 1 + i), cmi1);
            }

            // When — maxNotes=-1 means no limit; uses Issue entity ID
            String[] issueIds = new String[]{String.valueOf(issue1.getId())};
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getNotesByDemographic(DEMO_NO, issueIds, -1);

            // Then — all 3 notes should be returned
            assertThat(results).hasSize(3);
        }

        @Test
        @Tag("query")
        @DisplayName("should filter by multiple issue IDs with IN clause")
        void shouldFilterByMultipleIssueIds_withInClause() {
            // Given — notes linked to different issues
            CaseManagementNote note1 = createNoteWithIssue(DEMO_NO, "Multi-issue note 1",
                createDate(2024, 8, 1), cmi1);
            CaseManagementNote note2 = createNoteWithIssue(DEMO_NO, "Multi-issue note 2",
                createDate(2024, 8, 2), cmi2);
            hibernateTemplate.flush();

            // When — multi-element array triggers IN clause branch;
            // uses Issue entity IDs (i.issue_id FK values)
            String[] issueIds = new String[]{
                String.valueOf(issue1.getId()),
                String.valueOf(issue2.getId())
            };
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getNotesByDemographic(DEMO_NO, issueIds, -1);

            // Then — notes from both issues should be present
            assertThat(results)
                .extracting(CaseManagementNote::getId)
                .contains(note1.getId(), note2.getId());
        }
    }

    /**
     * Tests for getNotesByDemographic(String demographic_no, String[] issueIds).
     *
     * <p>Two-arg overload with issue ID array. Uses single-issue (positional params) and
     * multi-issue (concatenated IN clause) branches. Returns empty list for null input.</p>
     */
    @Nested
    @DisplayName("getNotesByDemographic (2 params: demoNo, issueIds[])")
    class GetNotesByDemographicWithIssues {

        private Issue issue1;
        private Issue issue2;
        private CaseManagementIssue cmi1;
        private CaseManagementIssue cmi2;
        private static final String DEMO_NO = "10400";

        @BeforeEach
        void setUp() {
            issue1 = createIssue("NBI001", "Note-By-Issue 1");
            issue2 = createIssue("NBI002", "Note-By-Issue 2");
            cmi1 = createCaseManagementIssue(DEMO_NO, issue1);
            cmi2 = createCaseManagementIssue(DEMO_NO, issue2);
            hibernateTemplate.flush();
        }

        @Test
        @Tag("query")
        @DisplayName("should return notes for single issue ID")
        void shouldReturnNotes_forSingleIssueId() {
            // Given
            CaseManagementNote note = createNoteWithIssue(DEMO_NO, "Single issue note",
                createDate(2024, 9, 1), cmi1);

            CaseManagementNote wrongDemo = createNoteWithIssue("10499", "Wrong demo note",
                createDate(2024, 9, 1),
                createCaseManagementIssue("10499", issue1));
            hibernateTemplate.flush();

            // When — uses Issue entity IDs (i.issue_id FK values)
            String[] issueIds = new String[]{String.valueOf(issue1.getId())};
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getNotesByDemographic(DEMO_NO, issueIds);

            // Then
            assertThat(results)
                .extracting(CaseManagementNote::getId)
                .contains(note.getId())
                .doesNotContain(wrongDemo.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return notes for multiple issue IDs")
        void shouldReturnNotes_forMultipleIssueIds() {
            // Given
            CaseManagementNote note1 = createNoteWithIssue(DEMO_NO, "Multi note 1",
                createDate(2024, 9, 10), cmi1);
            CaseManagementNote note2 = createNoteWithIssue(DEMO_NO, "Multi note 2",
                createDate(2024, 9, 11), cmi2);
            hibernateTemplate.flush();

            // When — uses Issue entity IDs (i.issue_id FK values)
            String[] issueIds = new String[]{
                String.valueOf(issue1.getId()),
                String.valueOf(issue2.getId())
            };
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getNotesByDemographic(DEMO_NO, issueIds);

            // Then
            assertThat(results)
                .extracting(CaseManagementNote::getId)
                .contains(note1.getId(), note2.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when issue IDs is null")
        void shouldReturnEmptyList_whenIssueIdsIsNull() {
            // When
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getNotesByDemographic(DEMO_NO, (String[]) null);

            // Then
            assertThat(results).isEmpty();
        }
    }

    /**
     * Tests for getNotesByDemographic(String demographic_no, String[] issues, String staleDate).
     *
     * <p>This overload adds a staleDate filter (parsed as yyyy-MM-dd). The current HQL subquery
     * uses {@code from cmn} instead of {@code from CaseManagementNote cmn2}, which Hibernate 5
     * treats as a correlated subquery reference to the outer alias. This works but is
     * semantically incorrect — PR #89 rewrites to use a distinct alias for correctness.</p>
     */
    @Nested
    @DisplayName("getNotesByDemographic (3 params: demoNo, issues[], staleDate)")
    class GetNotesByDemographicWithIssuesAndStaleDate {

        private Issue issue1;
        private CaseManagementIssue cmi1;
        private static final String DEMO_NO = "10500";

        @BeforeEach
        void setUp() {
            issue1 = createIssue("STL001", "Stale Date Issue");
            cmi1 = createCaseManagementIssue(DEMO_NO, issue1);
            hibernateTemplate.flush();
        }

        @Test
        @Tag("query")
        @DisplayName("should filter notes by issues, demographic, and stale date")
        void shouldFilterNotes_byIssuesDemoAndStaleDate() {
            // Given — note linked to issue, after the stale date
            CaseManagementNote note = createNoteWithIssue(DEMO_NO, "Stale date note",
                createDate(2024, 6, 15), cmi1);

            // When — uses Issue entity IDs; the HQL subquery uses "from cmn" which
            // Hibernate 5 treats as a correlated subquery reference to the outer alias.
            // PR #89 rewrites to use "from CaseManagementNote cmn2" for correctness.
            String[] issues = new String[]{String.valueOf(issue1.getId())};
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getNotesByDemographic(DEMO_NO, issues, "2024-01-01");

            // Then — note should be found (observation_date 2024-06-15 >= stale 2024-01-01)
            assertThat(results)
                .extracting(CaseManagementNote::getId)
                .contains(note.getId());
        }
    }

    /**
     * Tests for haveIssue(Long issid, String demoNo).
     *
     * <p>This method uses native SQL with string concatenation to check if a
     * casemgmt_issue_notes record exists for the given CaseManagementIssue ID.
     * Note: the demoNo parameter is accepted but not used in the query.</p>
     */
    @Nested
    @DisplayName("haveIssue (Long issid, String demoNo) - native SQL")
    class HaveIssueLongOverload {

        @Test
        @Tag("query")
        @DisplayName("should return true when issue notes record exists for issue ID")
        void shouldReturnTrue_whenIssueNotesRecordExists() {
            // Given - create issue, CMI, note, and link them via join table
            Issue issue = createIssue("HAVEISS001", "HaveIssue Test");
            CaseManagementIssue cmi = createCaseManagementIssue("20100", issue);
            CaseManagementNote note = createNoteWithIssue("20100", "Linked note",
                createDate(2024, 5, 1), cmi);
            hibernateTemplate.flush();

            // When - query by the CaseManagementIssue's primary key (id column)
            boolean result = caseManagementNoteDAO.haveIssue(cmi.getId(), "20100");

            // Then
            assertThat(result).isTrue();
        }

        @Test
        @Tag("query")
        @DisplayName("should return false when no issue notes record exists")
        void shouldReturnFalse_whenNoIssueNotesRecordExists() {
            // When - query with a non-existent CMI ID
            boolean result = caseManagementNoteDAO.haveIssue(999999L, "20100");

            // Then
            assertThat(result).isFalse();
        }
    }

    /**
     * Tests for haveIssue(String issueCode, Integer demographicId).
     *
     * <p>This method uses parameterized native SQL joining casemgmt_issue_notes,
     * casemgmt_issue, and issue tables to check if any notes exist for a given
     * issue code and demographic.</p>
     */
    @Nested
    @DisplayName("haveIssue (String issueCode, Integer demographicId) - native SQL")
    class HaveIssueStringOverload {

        @Test
        @Tag("query")
        @DisplayName("should return true when notes exist for issue code and demographic")
        void shouldReturnTrue_whenNotesExistForIssueCodeAndDemographic() {
            // Given - create issue with specific code, link to demographic via CMI and note
            Issue issue = createIssue("HICODE01", "Code-based HaveIssue");
            CaseManagementIssue cmi = createCaseManagementIssue("20200", issue);
            CaseManagementNote note = createNoteWithIssue("20200", "Code check note",
                createDate(2024, 6, 1), cmi);
            hibernateTemplate.flush();

            // When - search by the issue's code and demographic
            boolean result = caseManagementNoteDAO.haveIssue("HICODE01", 20200);

            // Then
            assertThat(result).isTrue();
        }

        @Test
        @Tag("query")
        @DisplayName("should return false when issue code does not match")
        void shouldReturnFalse_whenIssueCodeDoesNotMatch() {
            // Given - create data for a different issue code
            Issue issue = createIssue("HICODE02", "Wrong Code Issue");
            CaseManagementIssue cmi = createCaseManagementIssue("20201", issue);
            createNoteWithIssue("20201", "Wrong code note",
                createDate(2024, 6, 1), cmi);
            hibernateTemplate.flush();

            // When - search with a non-matching code
            boolean result = caseManagementNoteDAO.haveIssue("NONEXISTENT", 20201);

            // Then
            assertThat(result).isFalse();
        }

        @Test
        @Tag("query")
        @DisplayName("should return false when demographic does not match")
        void shouldReturnFalse_whenDemographicDoesNotMatch() {
            // Given - create data for a specific demographic
            Issue issue = createIssue("HICODE03", "Demo Mismatch Issue");
            CaseManagementIssue cmi = createCaseManagementIssue("20202", issue);
            createNoteWithIssue("20202", "Demo mismatch note",
                createDate(2024, 6, 1), cmi);
            hibernateTemplate.flush();

            // When - search with a different demographic
            boolean result = caseManagementNoteDAO.haveIssue("HICODE03", 99999);

            // Then
            assertThat(result).isFalse();
        }
    }

    /** Usage is determined by patient and code, but reported by displayed case issue ID. */
    @Nested
    @Tag("query")
    @DisplayName("findUsedIssueIds")
    class FindUsedIssueIds {

        @Test
        void shouldReturnOnlyRequestedPatientIssues_whenLinksAreRepeatedOrBelongToAnotherPatient() {
            Issue shared = createIssue("USE01", "Linked only for the other patient");
            CaseManagementIssue unused = createCaseManagementIssue("20210", shared);
            CaseManagementIssue other = createCaseManagementIssue("20211", shared);
            CaseManagementIssue used = createCaseManagementIssue("20210", createIssue("USE02", "Multiple notes"));
            CaseManagementIssue blank = createCaseManagementIssue("20210", createIssue("", "Blank code"));
            createNoteWithIssue("20211", "Other patient", new Date(), other);
            createNoteWithIssue("20210", "First link", new Date(), used);
            createNoteWithIssue("20210", "Second link", new Date(), used);
            createNoteWithIssue("20210", "Blank code link", new Date(), blank);

            List<Long> ids = List.of(unused.getId(), other.getId(), used.getId(), used.getId(), blank.getId());
            assertThat(caseManagementNoteDAO.findUsedIssueIds(20210, ids))
                    .containsExactlyInAnyOrder(used.getId(), blank.getId());
            assertThat(caseManagementNoteDAO.findUsedIssueIds(20211, ids)).containsExactly(other.getId());
            assertThat(caseManagementNoteDAO.haveIssue("", 20210)).isTrue();
        }

        @Test
        void shouldMatchDatabaseCodeEquality_whenOnlyAHiddenResolvedIssueHasAnArchivedNote() {
            CaseManagementIssue visible = createCaseManagementIssue("20212", createIssue("USE03", "Displayed"));
            CaseManagementIssue variant = createCaseManagementIssue("20212", createIssue("use03", "Case variant"));
            CaseManagementIssue hidden = createCaseManagementIssue("20212", createIssue("USE03", "Resolved"));
            visible.setProgram_id(1);
            hidden.setProgram_id(2);
            hidden.setResolved(true);
            hibernateTemplate.flush();
            createNoteWithIssue("20212", "Archived link", new Date(), hidden).setArchived(true);
            entityManager.flush();

            Set<Long> used = caseManagementNoteDAO.findUsedIssueIds(20212, List.of(visible.getId(), variant.getId()));
            assertThat(used).contains(visible.getId()).doesNotContain(hidden.getId());
            // The generated H2 schema and production MariaDB collation differ on case.
            assertThat(used.contains(variant.getId())).isEqualTo(caseManagementNoteDAO.haveIssue("use03", 20212));
        }

        @Test
        @DisabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_SCHEMA", matches = "flyway",
                disabledReason = "The published schema requires issue.code to be NOT NULL")
        void shouldLeaveNullCodesUnused_evenWhenDirectlyLinked() {
            CaseManagementIssue missing = createCaseManagementIssue("20213", createIssue(null, "Missing code"));
            createNoteWithIssue("20213", "Null code link", new Date(), missing);

            assertThat(caseManagementNoteDAO.haveIssue(null, 20213)).isFalse();
            assertThat(caseManagementNoteDAO.findUsedIssueIds(20213, List.of(missing.getId()))).isEmpty();
        }

        @Test
        void shouldUseOneStatementPerBatch_forEmptySmallAndLargeIssueLists() {
            List<Long> ids = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                Issue issue = createIssue("BATCH" + i, "Synthetic issue " + i);
                CaseManagementIssue patientIssue = createCaseManagementIssue("20214", issue);
                ids.add(patientIssue.getId());
                if (i == 8 || i == 39) {
                    createNoteWithIssue("20214", "Linked issue " + i, new Date(), patientIssue);
                }
            }
            var stats = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
            boolean enabled = stats.isStatisticsEnabled();
            stats.setStatisticsEnabled(true);
            try {
                long before = stats.getPrepareStatementCount();
                assertThat(caseManagementNoteDAO.findUsedIssueIds(20214, List.of())).isEmpty();
                assertThat(stats.getPrepareStatementCount()).isEqualTo(before);
                assertThat(caseManagementNoteDAO.findUsedIssueIds(20214, ids.subList(0, 9))).containsExactly(ids.get(8));
                assertThat(stats.getPrepareStatementCount() - before).isEqualTo(1);
                assertThat(caseManagementNoteDAO.findUsedIssueIds(20214, ids))
                        .containsExactlyInAnyOrder(ids.get(8), ids.get(39));
                assertThat(stats.getPrepareStatementCount() - before).isEqualTo(2);

                // Put one real match on each side of the 500-ID batch boundary.
                List<Long> many = new ArrayList<>(ids.subList(0, 39));
                while (many.size() < 500) {
                    many.add(-(long) many.size());
                }
                many.add(ids.get(39));
                assertThat(caseManagementNoteDAO.findUsedIssueIds(20214, many))
                        .containsExactlyInAnyOrder(ids.get(8), ids.get(39));
                assertThat(stats.getPrepareStatementCount() - before).isEqualTo(4);
            } finally {
                stats.setStatisticsEnabled(enabled);
            }
        }
    }

    /**
     * Tests for findNotesByDemographicAndIssueCode(Integer, String[]).
     *
     * <p>This method uses a 4-table native SQL JOIN across issue, casemgmt_issue,
     * casemgmt_issue_notes, and casemgmt_note tables. It also de-duplicates by UUID
     * (keeping the most recently updated version) and sorts by observation_date.</p>
     */
    @Nested
    @DisplayName("findNotesByDemographicAndIssueCode - 4-table native SQL JOIN")
    class FindNotesByDemographicAndIssueCode {

        private Issue issue1;
        private CaseManagementIssue cmi1;
        private static final int DEMO_NO = 20300;

        @BeforeEach
        void setUp() {
            issue1 = createIssue("FNDIC001", "FindByCode Issue 1");
            cmi1 = createCaseManagementIssue(String.valueOf(DEMO_NO), issue1);
            hibernateTemplate.flush();
        }

        @Test
        @Tag("query")
        @DisplayName("should find notes by demographic and issue code")
        void shouldFindNotes_byDemographicAndIssueCode() {
            // Given - note linked to issue with known code
            CaseManagementNote note = createNoteWithIssue(String.valueOf(DEMO_NO), "Found by code",
                createDate(2024, 7, 1), cmi1);
            hibernateTemplate.flush();

            // When
            Collection<CaseManagementNote> results = caseManagementNoteDAO
                .findNotesByDemographicAndIssueCode(DEMO_NO,
                    new String[]{"FNDIC001"});

            // Then
            assertThat(results)
                .isNotEmpty()
                .extracting(CaseManagementNote::getId)
                .contains(note.getId());
        }

        @Test
        @Tag("query")
        void shouldSortKnownAndUnknownObservationDates_withoutDroppingNotes() {
            var first = createNoteWithIssue(String.valueOf(DEMO_NO), "Native first", createDate(2024, 7, 1), cmi1);
            var last = createNoteWithIssue(String.valueOf(DEMO_NO), "Native last", createDate(2024, 7, 2), cmi1);
            var unknown = createNoteWithIssue(String.valueOf(DEMO_NO), "Unknown observation", createDate(2024, 7, 3), cmi1);
            unknown.setObservation_date(null);
            caseManagementNoteDAO.updateNote(unknown);
            hibernateTemplate.flush();
            entityManager.clear();
            assertThat(caseManagementNoteDAO.getNote(unknown.getId()).getObservation_date()).isNull();
            assertThat(caseManagementNoteDAO.findNotesByDemographicAndIssueCode(DEMO_NO, new String[]{"FNDIC001"}))
                    .extracting(CaseManagementNote::getId).containsExactly(first.getId(), last.getId(), unknown.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty when demographic does not match")
        void shouldReturnEmpty_whenDemographicDoesNotMatch() {
            // Given - note for different demographic
            CaseManagementNote note = createNoteWithIssue(String.valueOf(DEMO_NO), "Wrong demo note",
                createDate(2024, 7, 1), cmi1);
            hibernateTemplate.flush();

            // When - query with a different demographic
            Collection<CaseManagementNote> results = caseManagementNoteDAO
                .findNotesByDemographicAndIssueCode(99999,
                    new String[]{"FNDIC001"});

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should expand IN clause for multiple issue codes")
        void shouldExpandInClause_forMultipleIssueCodes() {
            // Regression guard for Hibernate's native-query Collection expansion on IN clauses.
            // Pre-migration used setParameterList(); JPA migration relies on
            // NativeQueryImplementor auto-expanding a List via setParameter (not guaranteed by
            // the JPA spec). If that behavior breaks, this test fails rather than surfacing
            // as a runtime SQL error.
            Issue issue2 = createIssue("FNDIC002", "FindByCode Issue 2");
            Issue issue3 = createIssue("FNDIC003", "FindByCode Issue 3");
            CaseManagementIssue cmi2 = createCaseManagementIssue(String.valueOf(DEMO_NO), issue2);
            CaseManagementIssue cmi3 = createCaseManagementIssue(String.valueOf(DEMO_NO), issue3);

            CaseManagementNote n1 = createNoteWithIssue(String.valueOf(DEMO_NO), "Multi-code note 1",
                createDate(2024, 10, 1), cmi1);
            CaseManagementNote n2 = createNoteWithIssue(String.valueOf(DEMO_NO), "Multi-code note 2",
                createDate(2024, 10, 2), cmi2);
            CaseManagementNote excluded = createNoteWithIssue(String.valueOf(DEMO_NO), "Excluded note",
                createDate(2024, 10, 3), cmi3);
            hibernateTemplate.flush();

            // When - filter on two of three codes
            Collection<CaseManagementNote> results = caseManagementNoteDAO
                .findNotesByDemographicAndIssueCode(DEMO_NO,
                    new String[]{"FNDIC001", "FNDIC002"});

            // Then - exactly the two requested notes, third excluded. Size check
            // guards against the IN clause being dropped entirely (which would
            // return every note for the demographic).
            assertThat(results)
                .hasSize(2)
                .extracting(CaseManagementNote::getId)
                .containsExactlyInAnyOrder(n1.getId(), n2.getId())
                .doesNotContain(excluded.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should de-duplicate notes with same UUID keeping most recent")
        void shouldDeduplicateByUuid_keepingMostRecent() {
            // Given - two revisions of the same note (same UUID)
            CaseManagementNote olderVersion = createNoteWithIssue(String.valueOf(DEMO_NO), "Old version",
                createDate(2024, 7, 1), cmi1);
            String sharedUuid = olderVersion.getUuid();

            CaseManagementNote newerVersion = createNote(String.valueOf(DEMO_NO), "New version",
                createDate(2024, 7, 10));
            newerVersion.setUuid(sharedUuid);
            newerVersion.getIssues().add(cmi1);
            caseManagementNoteDAO.updateNote(newerVersion);
            hibernateTemplate.flush();

            // When
            Collection<CaseManagementNote> results = caseManagementNoteDAO
                .findNotesByDemographicAndIssueCode(DEMO_NO,
                    new String[]{"FNDIC001"});

            // Then - only one note per UUID, and it should be the newer one
            assertThat(results).hasSize(1);
            CaseManagementNote resultNote = results.iterator().next();
            assertThat(resultNote.getId()).isEqualTo(newerVersion.getId());
        }
    }

    /**
     * Tests for getNoteCountForProviderForDateRange(String, Date, Date).
     *
     * <p>This method uses native SQL to count distinct UUIDs in casemgmt_note
     * for a given provider within a date range. It exercises parameterized
     * native query with Timestamp parameters.</p>
     */
    @Nested
    @DisplayName("getNoteCountForProviderForDateRange - native SQL count")
    class GetNoteCountForProviderForDateRange {

        @Test
        @Tag("query")
        @DisplayName("should include late end-date notes and exclude next-day notes in usage reports")
        void shouldIncludeEntireEndDate_whenUsageReportSuppliesInclusiveBoundary() {
            Date start = createDate(2026, 5, 1);
            Date selectedEnd = createDate(2026, 5, 31);
            Date inclusiveEnd = io.github.carlos_emr.carlos.report.UsageReportSupport.inclusiveEnd(selectedEnd);
            Date exclusiveEnd = io.github.carlos_emr.carlos.report.UsageReportSupport.exclusiveEnd(selectedEnd);
            createNote("30001", "Last second on selected date", new Date(exclusiveEnd.getTime() - 1000));
            createNote("30002", "First millisecond on following date", exclusiveEnd);
            hibernateTemplate.flush();

            assertThat(caseManagementNoteDAO.getNoteCountForProviderForDateRange("999998", start, inclusiveEnd))
                    .isEqualTo(1);
        }


        @Test
        @Tag("query")
        @DisplayName("should count distinct notes for provider within date range")
        void shouldCountDistinctNotes_forProviderInDateRange() {
            // Given - create notes for target provider within date range
            String providerNo = "999998";
            Date jan1 = createDate(2024, 1, 1);
            Date jan15 = createDate(2024, 1, 15);
            Date jan31 = createDate(2024, 1, 31);

            createNote("30001", "Provider note 1", jan15);
            createNote("30002", "Provider note 2", jan15);
            hibernateTemplate.flush();

            // When
            int count = caseManagementNoteDAO
                .getNoteCountForProviderForDateRange(providerNo, jan1, jan31);

            // Then - 2 notes with distinct UUIDs
            assertThat(count).isEqualTo(2);
        }

        @Test
        @Tag("query")
        @DisplayName("should return zero when no notes in date range")
        void shouldReturnZero_whenNoNotesInDateRange() {
            // Given - create notes outside the query range
            createNote("30003", "Out of range note", createDate(2023, 6, 1));
            hibernateTemplate.flush();

            // When - query a date range with no matching notes
            int count = caseManagementNoteDAO
                .getNoteCountForProviderForDateRange("999998",
                    createDate(2024, 1, 1), createDate(2024, 1, 31));

            // Then
            assertThat(count).isEqualTo(0);
        }

        @Test
        @Tag("query")
        @DisplayName("should not count notes from other providers")
        void shouldNotCountNotes_fromOtherProviders() {
            // Given - create a note with a different provider
            CaseManagementNote note = new CaseManagementNote();
            note.setDemographic_no("30004");
            note.setNote("Other provider note");
            note.setProviderNo("OTHRPV");
            note.setUuid(UUID.randomUUID().toString());
            Date jan15 = createDate(2024, 1, 15);
            note.setUpdate_date(jan15);
            note.setObservation_date(jan15);
            note.setSigned(false);
            note.setArchived(false);
            note.setLocked(false);
            caseManagementNoteDAO.saveNote(note);
            hibernateTemplate.flush();

            // When - query for the default provider
            int count = caseManagementNoteDAO
                .getNoteCountForProviderForDateRange("999998",
                    createDate(2024, 1, 1), createDate(2024, 1, 31));

            // Then
            assertThat(count).isEqualTo(0);
        }
    }

    /**
     * Tests for search(CaseManagementSearchBean).
     *
     * <p>This method uses the deprecated Hibernate 5.x {@code session.createCriteria()} and
     * {@code Expression.*} Criteria API. Both are removed in Hibernate 6 (compile-time break).
     * These tests document the existing behavior and surface the H6 migration requirement.</p>
     */
    @Nested
    @DisplayName("search(CaseManagementSearchBean) - Criteria API")
    class Search {

        @Test
        @Tag("search")
        @DisplayName("should return notes matching demographic and update date range")
        void shouldReturnNotes_matchingDemographicAndUpdateDateRange() {
            // Given - note within range, one outside range, one wrong demographic
            CaseManagementNote match = createNote("80001", "In range note", createDate(2024, 6, 15));
            CaseManagementNote wrongDemo = createNote("80002", "Wrong demo note", createDate(2024, 6, 15));
            CaseManagementNote outsideRange = createNote("80001", "Old note", createDate(2023, 1, 1));
            hibernateTemplate.flush();

            // When
            CaseManagementSearchBean searchBean = new CaseManagementSearchBean("80001");
            searchBean.setSearchStartDate("2024-01-01");
            searchBean.setSearchEndDate("2024-12-31");
            List<CaseManagementNote> results = caseManagementNoteDAO.search(searchBean);

            // Then
            assertThat(results)
                .isNotNull()
                .extracting(CaseManagementNote::getId)
                .contains(match.getId())
                .doesNotContain(wrongDemo.getId(), outsideRange.getId());
        }

        @Test
        @Tag("search")
        @DisplayName("should return empty list when no notes match date range for demographic")
        void shouldReturnEmptyList_whenNoNotesMatchDateRange() {
            // Given - note outside the search range
            createNote("80003", "Out of range note", createDate(2023, 1, 1));
            hibernateTemplate.flush();

            // When
            CaseManagementSearchBean searchBean = new CaseManagementSearchBean("80003");
            searchBean.setSearchStartDate("2024-01-01");
            searchBean.setSearchEndDate("2024-12-31");
            List<CaseManagementNote> results = caseManagementNoteDAO.search(searchBean);

            // Then
            assertThat(results).isEmpty();
        }
    }

    /**
     * Tests for getNotesByFacilitySince(Date, List&lt;Program&gt;).
     *
     * <p>Returns distinct demographic IDs for notes in the given programs updated after
     * the cutoff date, locked=false, at their most recent revision per UUID.</p>
     */
    @Nested
    @DisplayName("getNotesByFacilitySince (2 params: date, programs)")
    class GetNotesByFacilitySince {

        /** Builds a note with all required fields set (program_no included) without persisting. */
        private CaseManagementNote buildNote(String demoNo, String content, Date updateDate, String programNo) {
            CaseManagementNote note = new CaseManagementNote();
            note.setDemographic_no(demoNo);
            note.setNote(content);
            note.setProviderNo("999998");
            note.setUuid(UUID.randomUUID().toString());
            note.setUpdate_date(updateDate);
            note.setObservation_date(updateDate);
            note.setSigned(false);
            note.setArchived(false);
            note.setLocked(false);
            note.setProgram_no(programNo);
            return note;
        }

        @Test
        @Tag("query")
        @DisplayName("should return demographics with recent unlocked notes in given programs")
        void shouldReturnDemographics_withRecentUnlockedNotesInPrograms() {
            // Given — create notes with program_no set before save so update_date is preserved
            // (updateNote() overrides update_date with new Date(), so we set program_no before saving)
            CaseManagementNote recentNote = buildNote("90001", "Recent facility note", daysFromNow(-2), "88001");
            caseManagementNoteDAO.saveNote(recentNote);

            CaseManagementNote oldNote = buildNote("90002", "Old facility note", daysFromNow(-30), "88001");
            caseManagementNoteDAO.saveNote(oldNote);

            CaseManagementNote otherProgramNote = buildNote("90003", "Other program note", daysFromNow(-2), "99999");
            caseManagementNoteDAO.saveNote(otherProgramNote);
            hibernateTemplate.flush();

            // A Program stub with ID 88001 (method only calls getId() to build the IN clause)
            Program program = new Program();
            program.setId(88001);

            // When
            List<Integer> results = caseManagementNoteDAO
                .getNotesByFacilitySince(daysFromNow(-5), List.of(program));

            // Then - only the recent note's demographic should be returned
            assertThat(results)
                .contains(90001)
                .doesNotContain(90002, 90003);
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when programs list is empty")
        void shouldReturnEmptyList_whenProgramsIsEmpty() {
            // When
            List<Integer> results = caseManagementNoteDAO
                .getNotesByFacilitySince(daysFromNow(-1), List.of());

            // Then
            assertThat(results).isEmpty();
        }
    }

    /**
     * Tests for getNotesByDemographicDateRange(String, Date, Date).
     */
    @Nested
    @DisplayName("getNotesByDemographicDateRange (3 params: demographic_no, startDate, endDate)")
    class GetNotesByDemographicDateRange {

        @Test
        @Tag("query")
        @DisplayName("should return notes within date range for demographic")
        void shouldReturnNotes_withinDateRangeForDemographic() {
            // Given
            CaseManagementNote match = createNote("91001", "In range note", createDate(2024, 6, 15));
            CaseManagementNote beforeRange = createNote("91001", "Before range", createDate(2023, 12, 31));
            hibernateTemplate.flush();

            // When
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getNotesByDemographicDateRange("91001",
                    createDate(2024, 1, 1), createDate(2024, 12, 31));

            // Then
            assertThat(results)
                .extracting(CaseManagementNote::getId)
                .contains(match.getId())
                .doesNotContain(beforeRange.getId());
        }
    }

    /**
     * Tests for getNotesByDemographicLimit(String, Integer, Integer).
     */
    @Nested
    @DisplayName("getNotesByDemographicLimit (3 params: demographic_no, offset, numToReturn)")
    class GetNotesByDemographicLimit {

        @Test
        @Tag("query")
        @DisplayName("should return paginated notes for demographic")
        void shouldReturnPaginatedNotes_forDemographic() {
            // Given - create 5 notes for same demographic
            for (int i = 0; i < 5; i++) {
                createNote("92001", "Note " + i);
            }
            hibernateTemplate.flush();

            // When - offset=0, return 3
            List<CaseManagementNote> results = caseManagementNoteDAO
                .getNotesByDemographicLimit("92001", 0, 3);

            // Then
            assertThat(results).hasSize(3);
        }
    }
}
