/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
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
 * This software was written for CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.dao;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for CaseManagementIssueDAO multi-parameter query methods.
 *
 * <p>These tests validate that HQL queries with multiple positional parameters
 * bind parameters correctly. Tests are designed to catch parameter index errors
 * during Hibernate migration.</p>
 *
 * @since 2026-02-03
 * @see CaseManagementIssueDAO
 */
@DisplayName("CaseManagementIssueDAO Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("casemgmt")
@Transactional
public class CaseManagementIssueDAOIntegrationTest extends CarlosTestBase {

    @Autowired
    @Qualifier("CaseManagementIssueDAO")
    private CaseManagementIssueDAO caseManagementIssueDAO;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    @Qualifier("IssueDAO")
    private IssueDAO issueDAO;

    @Autowired
    @Qualifier("CaseManagementNoteDAO")
    private CaseManagementNoteDAO caseManagementNoteDAO;

    private Issue testIssue1;
    private Issue testIssue2;

    @BeforeEach
    void setUp() {
        testIssue1 = new Issue();
        testIssue1.setCode("TEST001");
        testIssue1.setDescription("Test Issue 1");
        testIssue1.setRole("doctor");
        testIssue1.setType("system");
        hibernateTemplate.save(testIssue1);

        testIssue2 = new Issue();
        testIssue2.setCode("TEST002");
        testIssue2.setDescription("Test Issue 2");
        testIssue2.setRole("doctor");
        testIssue2.setType("system");
        hibernateTemplate.save(testIssue2);

        hibernateTemplate.flush();
    }

    @Test
    void shouldLockTheCurrentPatientRow_whenAnEarlierReadCachedTheOldDiagnosis() {
        Long id = createCaseManagementIssue("20500", testIssue1).getId();
        CaseManagementIssue other = createCaseManagementIssue("20501", testIssue1);
        entityManager.clear();
        CaseManagementIssue cached = entityManager.find(CaseManagementIssue.class, id);
        // A bulk write changes the row without refreshing this persistence context.
        entityManager.createQuery("update CaseManagementIssue i set i.issue_id=:replacement, i.major=true where i.id=:id")
                .setParameter("replacement", testIssue2.getId()).setParameter("id", cached.getId()).executeUpdate();
        assertThat(entityManager.contains(cached)).isTrue();
        assertThat(cached.getIssue_id()).isEqualTo(testIssue1.getId());

        assertThat(caseManagementIssueDAO.lockForNoteSave(20500, List.of(other.getId(), cached.getId()), List.of()))
                .singleElement().satisfies(current -> {
                    assertThat(current.getId()).isEqualTo(cached.getId());
                    assertThat(current.getIssue_id()).isEqualTo(testIssue2.getId());
                    assertThat(current.getIssue().getCode()).isEqualTo(testIssue2.getCode());
                    assertThat(current.isMajor()).isTrue();
                });
    }

    @Test
    void shouldLockOnlyThisPatientsMatchingRows_whenANewSelectionHasNoRowId() {
        CaseManagementIssue match = createCaseManagementIssue("20500", testIssue1);
        createCaseManagementIssue("20501", testIssue1);
        createCaseManagementIssue("20500", testIssue2);

        assertThat(caseManagementIssueDAO.lockForNoteSave(20500, List.of(), List.of(testIssue1.getId())))
                .extracting(CaseManagementIssue::getId).containsExactly(match.getId());
    }

    private CaseManagementIssue createCaseManagementIssue(String demographicNo, Issue issue) {
        CaseManagementIssue cmi = new CaseManagementIssue();
        cmi.setType("");
        cmi.setDemographic_no(Integer.valueOf(demographicNo));
        cmi.setIssue_id(issue.getId());
        cmi.setAcute(false);
        cmi.setCertain(true);
        cmi.setMajor(false);
        cmi.setResolved(false);
        cmi.setUpdate_date(new Date());
        hibernateTemplate.save(cmi);
        hibernateTemplate.flush();
        return cmi;
    }

    /**
     * Creates a CaseManagementIssue with a specific update date.
     * Uses hibernateTemplate.save() (persist) to properly populate the ID,
     * then sets the desired update_date and flushes.
     */
    private CaseManagementIssue createCaseManagementIssue(String demographicNo, Issue issue, Date updateDate) {
        CaseManagementIssue cmi = new CaseManagementIssue();
        cmi.setType("");
        cmi.setDemographic_no(Integer.valueOf(demographicNo));
        cmi.setIssue_id(issue.getId());
        cmi.setAcute(false);
        cmi.setCertain(true);
        cmi.setMajor(false);
        cmi.setResolved(false);
        cmi.setUpdate_date(updateDate);
        hibernateTemplate.save(cmi);
        hibernateTemplate.flush();
        return cmi;
    }

    private CaseManagementIssue createResolvedIssue(String demographicNo, Issue issue) {
        CaseManagementIssue cmi = new CaseManagementIssue();
        cmi.setType("");
        cmi.setDemographic_no(Integer.valueOf(demographicNo));
        cmi.setIssue_id(issue.getId());
        cmi.setAcute(false);
        cmi.setCertain(true);
        cmi.setMajor(false);
        cmi.setResolved(true);
        cmi.setUpdate_date(new Date());
        hibernateTemplate.save(cmi);
        hibernateTemplate.flush();
        return cmi;
    }

    private Date daysFromNow(int days) {
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_MONTH, days);
        return cal.getTime();
    }

    /** Tests for CRUD operations. */
    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @Tag("create")
        @DisplayName("should persist case management issue with valid data")
        void shouldPersistIssue_whenValidDataProvided() {
            // Given
            CaseManagementIssue cmi = new CaseManagementIssue();
            cmi.setType("");
            cmi.setDemographic_no(600);
            cmi.setIssue_id(testIssue1.getId());
            cmi.setAcute(true);
            cmi.setCertain(false);
            cmi.setMajor(true);
            cmi.setResolved(false);
            cmi.setUpdate_date(new Date());

            // When
            hibernateTemplate.save(cmi);
            hibernateTemplate.flush();

            // Then
            assertThat(cmi.getId()).isPositive();
        }

        @Test
        @Tag("delete")
        @DisplayName("should delete issue by entity reference")
        void shouldDeleteIssue_whenValidIssueProvided() {
            // Given
            CaseManagementIssue cmi = createCaseManagementIssue("601", testIssue1);
            hibernateTemplate.flush();
            Long savedId = cmi.getId();

            // When — deleteIssueById writes through the JPA EntityManager; flush and query
            // via that same context so the DELETE is observable in the verification step
            // (hibernateTemplate.flush/find read from the Hibernate Session, which doesn't
            // see EntityManager-scheduled removes in the dual-context test harness).
            caseManagementIssueDAO.deleteIssueById(cmi);
            entityManager.flush();

            // Then
            List<CaseManagementIssue> results = entityManager
                .createQuery("from CaseManagementIssue where id = :id", CaseManagementIssue.class)
                .setParameter("id", savedId)
                .getResultList();
            assertThat(results).isEmpty();
        }

        @Test
        @Tag("create")
        @DisplayName("should batch save issue list")
        void shouldBatchSave_whenIssueListProvided() {
            // Given
            List<CaseManagementIssue> issues = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                CaseManagementIssue cmi = new CaseManagementIssue();
                cmi.setType("");
                cmi.setDemographic_no(700 + i);
                cmi.setIssue_id(testIssue1.getId());
                cmi.setAcute(false);
                cmi.setCertain(true);
                cmi.setMajor(false);
                cmi.setResolved(false);
                cmi.setUpdate_date(new Date());
                issues.add(cmi);
            }

            // When
            caseManagementIssueDAO.saveAndUpdateCaseIssues(issues);
            hibernateTemplate.flush();

            // Then - each demographic should have exactly 1 issue persisted
            assertThat(caseManagementIssueDAO.getIssuesByDemographic("700")).hasSize(1);
            assertThat(caseManagementIssueDAO.getIssuesByDemographic("701")).hasSize(1);
            assertThat(caseManagementIssueDAO.getIssuesByDemographic("702")).hasSize(1);
            // Verify all 3 issues received generated IDs
            assertThat(issues).allSatisfy(i -> assertThat(i.getId()).isPositive());
        }
    }

    /** Tests for getIssuebyId (2 params: demo, id). */
    @Nested
    @DisplayName("getIssuebyId (2 params: demo, id)")
    class GetIssueById {

        @Test
        @Tag("query")
        @DisplayName("should find issue when both demographic and issue ID match")
        void shouldFindIssue_whenBothDemoAndIdMatch() {
            // Given
            createCaseManagementIssue("111", testIssue1);
            createCaseManagementIssue("222", testIssue1);
            createCaseManagementIssue("111", testIssue2);
            hibernateTemplate.flush();

            // When
            CaseManagementIssue found = caseManagementIssueDAO.getIssuebyId(
                "111", String.valueOf(testIssue1.getId()));

            // Then
            assertThat(found).isNotNull();
            assertThat(found.getDemographic_no()).isEqualTo(111);
            assertThat(found.getIssue_id()).isEqualTo(testIssue1.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return null when demographic doesn't match")
        void shouldReturnNull_whenDemoDoesntMatch() {
            // Given
            createCaseManagementIssue("111", testIssue1);
            hibernateTemplate.flush();

            // When
            CaseManagementIssue found = caseManagementIssueDAO.getIssuebyId(
                "999", String.valueOf(testIssue1.getId()));

            // Then
            assertThat(found).isNull();
        }
    }

    /** Tests for getIssuebyIssueCode (2 params: demo, issueCode). */
    @Nested
    @DisplayName("getIssuebyIssueCode (2 params: demo, issueCode)")
    class GetIssueByIssueCode {

        @Test
        @Tag("query")
        @DisplayName("should find issue when both demographic and issue code match")
        void shouldFindIssue_whenBothDemoAndCodeMatch() {
            // Given
            CaseManagementIssue cmi = createCaseManagementIssue("111", testIssue1);
            createCaseManagementIssue("222", testIssue1);
            createCaseManagementIssue("111", testIssue2);
            hibernateTemplate.flush();

            // When
            CaseManagementIssue found = caseManagementIssueDAO.getIssuebyIssueCode("111", "TEST001");

            // Then
            assertThat(found).isNotNull();
            assertThat(found.getDemographic_no()).isEqualTo(111);
            assertThat(found.getId()).isEqualTo(cmi.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return null when issue code doesn't match")
        void shouldReturnNull_whenCodeDoesntMatch() {
            // Given
            createCaseManagementIssue("111", testIssue1);
            hibernateTemplate.flush();

            // When
            CaseManagementIssue found = caseManagementIssueDAO.getIssuebyIssueCode("111", "NONEXISTENT");

            // Then
            assertThat(found).isNull();
        }
    }

    /** Tests for getIssuesByDemographicSince (2 params). */
    @Nested
    @DisplayName("getIssuesByDemographicSince (2 params)")
    class GetIssuesByDemographicSince {

        @Test
        @Tag("query")
        @DisplayName("should filter by both demographic and date")
        void shouldFilter_byBothDemoAndDate() {
            // Given
            Date cutoff = daysFromNow(-5);
            CaseManagementIssue recent = createCaseManagementIssue("50111", testIssue1, daysFromNow(-2));
            CaseManagementIssue old = createCaseManagementIssue("50111", testIssue2, daysFromNow(-10));
            CaseManagementIssue wrongDemo = createCaseManagementIssue("50222", testIssue1, daysFromNow(-2));
            hibernateTemplate.flush();

            // When
            List<CaseManagementIssue> results = caseManagementIssueDAO
                .getIssuesByDemographicSince("50111", cutoff);

            // Then
            assertThat(results)
                .extracting(CaseManagementIssue::getId)
                .contains(recent.getId())
                .doesNotContain(old.getId(), wrongDemo.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when no issues match")
        void shouldReturnEmptyList_whenNoIssuesMatch() {
            // Given
            createCaseManagementIssue("50333", testIssue1, daysFromNow(-30));
            hibernateTemplate.flush();

            // When
            List<CaseManagementIssue> results = caseManagementIssueDAO
                .getIssuesByDemographicSince("50333", daysFromNow(-1));

            // Then
            assertThat(results).isEmpty();
        }
    }

    /** Tests for query operations including resolved/unresolved filtering. */
    @Nested
    @DisplayName("Query operations")
    class QueryOperations {

        @Test
        @Tag("read")
        @DisplayName("should get issues by demographic")
        void shouldGetIssues_byDemographic() {
            // Given
            createCaseManagementIssue("333", testIssue1);
            createCaseManagementIssue("333", testIssue2);
            createCaseManagementIssue("444", testIssue1);
            hibernateTemplate.flush();

            // When
            List<CaseManagementIssue> results = caseManagementIssueDAO.getIssuesByDemographic("333");

            // Then
            assertThat(results).hasSize(2);
            assertThat(results).allMatch(i -> i.getDemographic_no().equals(333));
        }

        @Test
        @Tag("filter")
        @DisplayName("should filter unresolved issues by boolean parameter")
        void shouldFilterUnresolvedIssues_byBooleanParameter() {
            // Given
            createCaseManagementIssue("800", testIssue1);
            createResolvedIssue("800", testIssue2);
            hibernateTemplate.flush();

            // When
            List<CaseManagementIssue> unresolvedResults = caseManagementIssueDAO
                .getIssuesByDemographicOrderActive(800, false);

            // Then
            assertThat(unresolvedResults)
                .isNotEmpty()
                .allMatch(i -> !i.isResolved());
        }

        @Test
        @Tag("filter")
        @DisplayName("should filter resolved issues by boolean parameter")
        void shouldFilterResolvedIssues_byBooleanParameter() {
            // Given
            createCaseManagementIssue("801", testIssue1);
            createResolvedIssue("801", testIssue2);
            hibernateTemplate.flush();

            // When
            List<CaseManagementIssue> resolvedResults = caseManagementIssueDAO
                .getIssuesByDemographicOrderActive(801, true);

            // Then
            assertThat(resolvedResults)
                .isNotEmpty()
                .allMatch(CaseManagementIssue::isResolved);
        }

        @Test
        @Tag("read")
        @DisplayName("should return all certain issues when queried")
        void shouldReturnAllCertainIssues_whenQueried() {
            // Given
            CaseManagementIssue cmi = createCaseManagementIssue("900", testIssue1);
            hibernateTemplate.flush();

            // When
            List<CaseManagementIssue> results = caseManagementIssueDAO.getAllCertainIssues();

            // Then
            assertThat(results)
                .isNotEmpty()
                .extracting(CaseManagementIssue::getId)
                .contains(cmi.getId());
        }

    }

    /**
     * Tests for getIssueByCmnId(Integer cmnIssueId).
     *
     * <p>This method selects the {@code issue} property (many-to-one to Issue entity)
     * from a CaseManagementIssue by its primary key. PR #89 converts the positional
     * parameter from ?0 to ?1.</p>
     */
    @Nested
    @DisplayName("getIssueByCmnId (1 param: cmnIssueId)")
    class GetIssueByCmnId {

        @Test
        @Tag("query")
        @DisplayName("should return Issue when CMI ID exists")
        void shouldReturnIssue_whenCmnIdExists() {
            // Given
            CaseManagementIssue cmi = createCaseManagementIssue("20100", testIssue1);
            hibernateTemplate.flush();

            // When
            Issue found = caseManagementIssueDAO.getIssueByCmnId(cmi.getId().intValue());

            // Then
            assertThat(found).isNotNull();
            assertThat(found.getId()).isEqualTo(testIssue1.getId());
            assertThat(found.getCode()).isEqualTo("TEST001");
        }

        @Test
        @Tag("query")
        @DisplayName("should return null when CMI ID does not exist")
        void shouldReturnNull_whenCmnIdDoesNotExist() {
            // When
            Issue found = caseManagementIssueDAO.getIssueByCmnId(999999);

            // Then
            assertThat(found).isNull();
        }
    }

    /** Real Hibernate queries through both sides of the note/issue many-to-many mapping. */
    @Nested
    @DisplayName("getIssuesByNote (noteId, resolved)")
    class GetIssuesByNote {

        private CaseManagementNote createAndLinkNote(String demoNo, CaseManagementIssue... cmis) {
            CaseManagementNote note = new CaseManagementNote();
            note.setDemographic_no(demoNo);
            note.setNote("Synthetic note for issue lookup");
            note.setProviderNo("999998");
            note.setSigning_provider_no("");
            note.setProgram_no("");
            note.setReporter_caisi_role("");
            note.setReporter_program_team("");
            note.setHistory("");
            note.setUuid(UUID.randomUUID().toString());
            note.setUpdate_date(new Date());
            note.setObservation_date(new Date());
            note.setSigned(false);
            note.setArchived(false);
            note.setLocked(false);
            note.getIssues().addAll(List.of(cmis));
            caseManagementNoteDAO.saveNote(note);
            entityManager.flush();
            hibernateTemplate.flush();
            return note;
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(booleans = {false, true})
        void shouldReturnExactIssuesOnce_whenNoteHasMultipleAssociations(Boolean resolved) {
            CaseManagementIssue active = createCaseManagementIssue("20200", testIssue1);
            CaseManagementIssue secondActive = createCaseManagementIssue("20200", testIssue2);
            CaseManagementIssue inactive = createResolvedIssue("20200", testIssue2);
            CaseManagementNote target = createAndLinkNote("20200", active, secondActive, inactive);
            // One issue belongs to multiple notes; other issues belong only to another
            // note on the same patient, another patient, or no note at all.
            CaseManagementIssue otherNoteIssue = createCaseManagementIssue("20200", testIssue1);
            createAndLinkNote("20200", active, otherNoteIssue);
            createAndLinkNote("20300", createCaseManagementIssue("20300", testIssue1),
                    createResolvedIssue("20300", testIssue2));
            createCaseManagementIssue("20200", testIssue1);
            entityManager.flush();
            hibernateTemplate.flush();
            entityManager.clear();

            List<Long> expected = resolved == null
                    ? List.of(active.getId(), secondActive.getId(), inactive.getId())
                    : resolved ? List.of(inactive.getId()) : List.of(active.getId(), secondActive.getId());
            List<CaseManagementIssue> found = caseManagementIssueDAO.getIssuesByNote(
                    Math.toIntExact(target.getId()), resolved);
            assertThat(found).extracting(CaseManagementIssue::getId)
                    .containsExactlyInAnyOrderElementsOf(expected);
            assertThat(found).extracting(CaseManagementIssue::isResolved).isSorted();
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(booleans = {false, true})
        void shouldReturnEmpty_whenNoteHasNoIssues(Boolean resolved) {
            createAndLinkNote("20200", createCaseManagementIssue("20200", testIssue1),
                    createResolvedIssue("20200", testIssue2));
            CaseManagementNote empty = createAndLinkNote("20200");
            entityManager.clear();

            assertThat(caseManagementIssueDAO.getIssuesByNote(Math.toIntExact(empty.getId()), resolved)).isEmpty();
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(booleans = {false, true})
        void shouldReturnEmpty_whenNoteDoesNotExist(Boolean resolved) {
            CaseManagementNote existing = createAndLinkNote("20200",
                    createCaseManagementIssue("20200", testIssue1), createResolvedIssue("20200", testIssue2));
            int missingId = Math.toIntExact(existing.getId()) + 1;
            assertThat(entityManager.find(CaseManagementNote.class, (long) missingId)).isNull();
            entityManager.clear();

            assertThat(caseManagementIssueDAO.getIssuesByNote(missingId, resolved)).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        void shouldReturnEmpty_whenNoIssueMatchesResolvedFilter(boolean resolved) {
            CaseManagementIssue issue = resolved
                    ? createCaseManagementIssue("20200", testIssue1)
                    : createResolvedIssue("20200", testIssue1);
            CaseManagementNote note = createAndLinkNote("20200", issue);
            entityManager.clear();

            assertThat(caseManagementIssueDAO.getIssuesByNote(Math.toIntExact(note.getId()), resolved)).isEmpty();
        }

        @Test
        @Tag("flyway-schema")
        @EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_SCHEMA", matches = "flyway")
        @DisplayName("should deduplicate legacy join rows on the migrated production schema")
        void shouldReturnEachIssueOnce_whenLinkRowsAreDuplicated() {
            // Hibernate's generated schema adds a composite primary key here;
            // the production Flyway baseline permits duplicate link rows.
            CaseManagementIssue unresolved = createCaseManagementIssue("20500", testIssue1);
            CaseManagementIssue resolved = createResolvedIssue("20500", testIssue2);
            CaseManagementNote note = createAndLinkNote("20500", unresolved, resolved);
            entityManager.createNativeQuery("insert into casemgmt_issue_notes (id, note_id) "
                            + "select id, note_id from casemgmt_issue_notes where note_id = :noteId")
                    .setParameter("noteId", note.getId()).executeUpdate();
            assertThat(((Number) entityManager.createNativeQuery(
                            "select count(*) from casemgmt_issue_notes where note_id = :noteId")
                    .setParameter("noteId", note.getId()).getSingleResult()).intValue()).isEqualTo(4);
            entityManager.clear();

            assertThat(caseManagementIssueDAO.getIssuesByNote(note.getId().intValue(), null))
                    .extracting(CaseManagementIssue::getId).containsExactly(unresolved.getId(), resolved.getId());
            assertThat(caseManagementIssueDAO.getIssuesByNote(note.getId().intValue(), false))
                    .extracting(CaseManagementIssue::getId).containsExactly(unresolved.getId());
            assertThat(caseManagementIssueDAO.getIssuesByNote(note.getId().intValue(), true))
                    .extracting(CaseManagementIssue::getId).containsExactly(resolved.getId());
        }
    }

    /**
     * Tests for {@link CaseManagementIssueDAO#findIssueDTOsByDemographicNo(String)}
     * including the NumberFormatException guard that returns an empty list on
     * non-numeric input (rather than propagating the NFE or silently blowing up
     * during JPQL parameter binding).
     */
    @Nested
    @DisplayName("findIssueDTOsByDemographicNo — DTO projection + NFE guard")
    @Tag("read")
    class FindIssueDTOsByDemographicNo {

        @Test
        @DisplayName("should return empty list when demographicNo is not a valid integer")
        void shouldReturnEmptyList_whenDemographicNoIsNonNumeric() {
            // Locks in the NFE-guard contract at CaseManagementIssueDAOImpl:214-218.
            // Regression target: removing the try/catch would cause a
            // NumberFormatException to propagate here, breaking callers that
            // expect a benign empty result for bad URL/form input.
            assertThat(caseManagementIssueDAO.findIssueDTOsByDemographicNo("not-a-number"))
                    .isEmpty();
            assertThat(caseManagementIssueDAO.findIssueDTOsByDemographicNo(""))
                    .isEmpty();
        }

        @Test
        @DisplayName("should return empty list when demographic has no issues")
        void shouldReturnEmptyList_whenDemographicHasNoIssues() {
            assertThat(caseManagementIssueDAO.findIssueDTOsByDemographicNo("99999"))
                    .isEmpty();
        }

        @Test
        @DisplayName("should return DTOs ordered by update_date descending when demographic has issues")
        void shouldReturnDTOsOrderedByUpdateDateDesc_whenDemographicHasIssues() {
            // Given two issues for the same demographic with distinct update_dates
            CaseManagementIssue older = createCaseManagementIssue("21000", testIssue1);
            Calendar cal = Calendar.getInstance();
            cal.add(Calendar.DAY_OF_MONTH, -7);
            older.setUpdate_date(cal.getTime());
            hibernateTemplate.update(older);

            CaseManagementIssue newer = createCaseManagementIssue("21000", testIssue2);
            newer.setUpdate_date(new Date());
            hibernateTemplate.update(newer);
            hibernateTemplate.flush();

            // When
            var dtos = caseManagementIssueDAO.findIssueDTOsByDemographicNo("21000");

            // Then — both returned, newer first, with joined Issue code/description
            assertThat(dtos).hasSize(2);
            assertThat(dtos.get(0).getUpdateDate()).isAfterOrEqualTo(dtos.get(1).getUpdateDate());
            assertThat(dtos).extracting("issueCode").contains("TEST001", "TEST002");
        }
    }
}
