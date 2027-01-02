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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.prescript.data.AllergyAtcClass;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link AllergyDao} covering CRUD, demographic-based
 * queries, active/archived filtering, and date-based lookups.
 *
 * <p>Migrated from legacy {@code AllergyDaoTest} (JUnit 4 / DaoTestFixtures)
 * with expanded coverage and BDD-style naming.</p>
 *
 * @since 2026-03-07
 * @see AllergyDao
 */
@DisplayName("AllergyDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("allergy")
@Transactional
public class AllergyDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private AllergyDao allergyDao;

    @Autowired
    private DemographicDao demographicDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private static final int DEMO_1 = 10001;
    private static final int DEMO_2 = 10002;
    private static final int DEMO_3 = 10003;

    private Allergy createAllergy(int demographicNo, boolean archived) {
        Allergy allergy = new Allergy();
        allergy.setDemographicNo(demographicNo);
        allergy.setDescription("Test Allergy " + System.nanoTime());
        allergy.setArchived(archived);
        allergy.setEntryDate(new Date());
        allergy.setTypeCode(0);
        allergy.setSeverityOfReaction("1");
        allergy.setOnsetOfReaction("1");
        allergy.setReaction("Test Reaction");
        allergy.setStartDate(new Date());
        allergy.setLastUpdateDate(new Date());
        allergyDao.persist(allergy);
        return allergy;
    }

    @Test
    void shouldListSevereFirstAndArchivedLast_whenSeverityCodesAreMixed() {
        Allergy inactive = createAllergy(DEMO_1, true);
        inactive.setSeverityOfReaction("3");
        for (String code : List.of("5", "4", "1", "2", "3")) {
            createAllergy(DEMO_1, false).setSeverityOfReaction(code);
        }
        entityManager.flush();
        assertThat(allergyDao.findActiveAllergies(DEMO_1)).extracting(Allergy::getSeverityOfReaction)
                .containsExactly("3", "2", "1", "4", "5");
        List<Allergy> all = allergyDao.findAllergies(DEMO_1);
        assertThat(all).extracting(Allergy::getSeverityOfReaction).containsExactly("3", "2", "1", "4", "5", "3");
        assertThat(all.getLast()).isEqualTo(inactive);
    }

    @Test
    void shouldShowSevereAllergiesFirst_whenRecordsWereMerged() {
        var archived = createAllergy(DEMO_1, true);
        var mild = createAllergy(DEMO_1, false);
        var severe = createAllergy(DEMO_2, false);
        severe.setSeverityOfReaction("3");
        MergedClinicHistoryFixture.link(entityManager, DEMO_1, DEMO_2);
        entityManager.flush();
        var merged = new AllergyMergedDemographicDaoImpl();
        merged.entityManager = entityManager;
        merged.setDemographicDao(demographicDao);
        assertThat(merged.findAllergies(DEMO_1)).containsExactly(severe, mild, archived);
        assertThat(merged.findActiveAllergies(DEMO_1)).containsExactly(severe, mild);
    }

    @Test
    void mergedAllergyChangesReadEachLinkedPatientsOwnRowsAfterTheCutoff() {
        var first = createAllergy(DEMO_1, false);
        var second = createAllergy(DEMO_2, false);
        createAllergy(DEMO_3, false);
        MergedClinicHistoryFixture.link(entityManager, DEMO_1, DEMO_2);
        entityManager.flush();
        var merged = new AllergyMergedDemographicDaoImpl();
        merged.entityManager = entityManager;
        merged.setDemographicDao(demographicDao);
        assertThat(merged.findByDemographicIdUpdatedAfterDate(DEMO_1, new Date(0)))
                .containsExactlyInAnyOrder(first, second);
    }

    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @Tag("create")
        @DisplayName("should persist allergy with generated ID")
        void shouldPersistAllergy_whenValidDataProvided() {
            Allergy allergy = createAllergy(DEMO_1, false);
            assertThat(allergy.getId()).isPositive();
        }

        @Test
        @Tag("read")
        @DisplayName("should find allergy by ID")
        void shouldFindAllergy_whenValidIdProvided() {
            Allergy saved = createAllergy(DEMO_1, false);
            Allergy found = allergyDao.find(saved.getId());
            assertThat(found).isNotNull();
            assertThat(found.getId()).isEqualTo(saved.getId());
            assertThat(found.getDemographicNo()).isEqualTo(DEMO_1);
        }

        @Test
        @Tag("delete")
        @DisplayName("should remove allergy by ID")
        void shouldRemoveAllergy_whenValidIdProvided() {
            Allergy saved = createAllergy(DEMO_1, false);
            Integer id = saved.getId();
            allergyDao.remove(id);
            hibernateTemplate.flush();
            Allergy found = allergyDao.find(id);
            assertThat(found).isNull();
        }

        @Test
        @Tag("read")
        @DisplayName("should count all allergies")
        void shouldCountAllAllergies_afterPersist() {
            createAllergy(DEMO_1, false);
            createAllergy(DEMO_2, false);
            long count = allergyDao.getCountAll();
            assertThat(count).isGreaterThanOrEqualTo(2);
        }
    }

    @Nested
    @DisplayName("findAllergies (by demographic)")
    class FindAllergiesByDemographic {

        @BeforeEach
        void setUp() {
            createAllergy(DEMO_1, false);
            createAllergy(DEMO_1, false);
            createAllergy(DEMO_2, false);
        }

        @Test
        @Tag("query")
        @DisplayName("should return allergies for specific demographic")
        void shouldReturnAllergies_forSpecificDemographic() {
            List<Allergy> results = allergyDao.findAllergies(DEMO_1);
            assertThat(results).hasSize(2);
            assertThat(results).allMatch(a -> a.getDemographicNo() == DEMO_1);
        }

        @Test
        @Tag("query")
        @DisplayName("should return single allergy for demographic with one record")
        void shouldReturnSingleAllergy_forDemographicWithOneRecord() {
            List<Allergy> results = allergyDao.findAllergies(DEMO_2);
            assertThat(results).hasSize(1);
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list for demographic with no allergies")
        void shouldReturnEmptyList_forDemographicWithNoAllergies() {
            List<Allergy> results = allergyDao.findAllergies(99999);
            assertThat(results).isEmpty();
        }
    }

    @Nested
    @DisplayName("findActiveAllergies (non-archived)")
    class FindActiveAllergies {

        @BeforeEach
        void setUp() {
            createAllergy(DEMO_3, false);
            createAllergy(DEMO_3, false);
            createAllergy(DEMO_3, true);
        }

        @Test
        @Tag("filter")
        @DisplayName("should return only non-archived allergies")
        void shouldReturnOnlyNonArchivedAllergies_forDemographic() {
            List<Allergy> results = allergyDao.findActiveAllergies(DEMO_3);
            assertThat(results).hasSize(2);
            assertThat(results).allMatch(a -> !a.getArchived());
        }

        @Test
        @Tag("filter")
        @DisplayName("should return empty when all allergies are archived")
        void shouldReturnEmpty_whenAllAllergiesAreArchived() {
            int demoArchived = 10099;
            createAllergy(demoArchived, true);
            createAllergy(demoArchived, true);
            List<Allergy> results = allergyDao.findActiveAllergies(demoArchived);
            assertThat(results).isEmpty();
        }
    }

    @Nested
    @DisplayName("findByUpdateDate (date-range queries)")
    class FindByUpdateDate {

        @Test
        @Tag("query")
        @DisplayName("should find allergies updated after yesterday")
        void shouldFindAllergies_updatedAfterYesterday() {
            createAllergy(DEMO_1, false);
            Calendar cal = new GregorianCalendar();
            cal.add(Calendar.DAY_OF_YEAR, -1);
            List<Allergy> results = allergyDao.findByUpdateDate(cal.getTime(), 99);
            assertThat(results).hasSizeGreaterThanOrEqualTo(1);
            assertThat(results).allMatch(a -> a.getDemographicNo() == DEMO_1);
            assertThat(allergyDao.findByUpdateDateAndId(cal.getTime(), 0, 99))
                    .containsExactlyInAnyOrderElementsOf(results);
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty when searching for future updates")
        void shouldReturnEmpty_whenSearchingForFutureUpdates() {
            createAllergy(DEMO_1, false);
            Calendar cal = new GregorianCalendar();
            cal.add(Calendar.DAY_OF_YEAR, 1);
            List<Allergy> results = allergyDao.findByUpdateDate(cal.getTime(), 99);
            assertThat(results).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should respect items-to-return limit")
        void shouldRespectLimit_whenMultipleResultsExist() {
            for (int i = 0; i < 5; i++) {
                createAllergy(DEMO_1, false);
            }
            Calendar cal = new GregorianCalendar();
            cal.add(Calendar.DAY_OF_YEAR, -1);
            List<Allergy> results = allergyDao.findByUpdateDate(cal.getTime(), 2);
            assertThat(results).hasSize(2);
        }
    }

    @Nested
    @DisplayName("archiveIfActive (conditional archive for amendments, issue #4410)")
    class ArchiveIfActive {

        /** Re-reads the row from the database, past anything the persistence context cached. */
        private Allergy reload(Integer id) {
            entityManager.flush();
            entityManager.clear();
            return allergyDao.find(id);
        }

        @Test
        @Tag("update")
        @DisplayName("should archive an active allergy of the patient and stamp its last update")
        void shouldArchiveAndReturnOne_whenAllergyIsActive() {
            Allergy allergy = createAllergy(DEMO_1, false);
            Date before = new GregorianCalendar(2020, Calendar.JANUARY, 1).getTime();
            allergy.setLastUpdateDate(before);
            entityManager.flush();
            entityManager.createQuery("update Allergy x set x.lastUpdateDate = ?1 where x.id = ?2")
                    .setParameter(1, before).setParameter(2, allergy.getId()).executeUpdate();

            int archived = allergyDao.archiveIfActive(allergy.getId(), DEMO_1);

            assertThat(archived).isEqualTo(1);
            Allergy reloaded = reload(allergy.getId());
            assertThat(reloaded.getArchived()).isTrue();
            assertThat(reloaded.getLastUpdateDate()).isAfter(before);
        }

        @Test
        @Tag("update")
        @DisplayName("should archive nothing when the allergy is already archived")
        void shouldReturnZero_whenAllergyIsAlreadyArchived() {
            Allergy allergy = createAllergy(DEMO_1, true);

            assertThat(allergyDao.archiveIfActive(allergy.getId(), DEMO_1)).isZero();
            assertThat(reload(allergy.getId()).getArchived()).isTrue();
        }

        @Test
        @Tag("update")
        @DisplayName("should archive the allergy once when two amendments race on it")
        void shouldArchiveOnce_whenCalledTwice() {
            Allergy allergy = createAllergy(DEMO_1, false);

            assertThat(allergyDao.archiveIfActive(allergy.getId(), DEMO_1)).isEqualTo(1);
            assertThat(allergyDao.archiveIfActive(allergy.getId(), DEMO_1)).isZero();
        }

        @Test
        @Tag("update")
        @DisplayName("should not archive another patient's allergy")
        void shouldReturnZero_whenAllergyBelongsToAnotherPatient() {
            Allergy allergy = createAllergy(DEMO_2, false);

            assertThat(allergyDao.archiveIfActive(allergy.getId(), DEMO_1)).isZero();
            assertThat(reload(allergy.getId()).getArchived()).isFalse();
        }

        @Test
        @Tag("update")
        @DisplayName("should archive nothing for an id that does not exist")
        void shouldReturnZero_whenAllergyDoesNotExist() {
            assertThat(allergyDao.archiveIfActive(Integer.MAX_VALUE, DEMO_1)).isZero();
        }

        @Test
        @Tag("update")
        @DisplayName("should put an archived allergy of the patient back once and leave its text alone")
        void shouldActivateOnce_whenTheAllergyIsArchived() {
            Allergy allergy = createAllergy(DEMO_1, true);
            String description = allergy.getDescription();

            assertThat(allergyDao.activateIfArchived(allergy.getId(), DEMO_2)).isZero();
            assertThat(allergyDao.activateIfArchived(allergy.getId(), DEMO_1)).isEqualTo(1);
            assertThat(allergyDao.activateIfArchived(allergy.getId(), DEMO_1)).isZero();

            Allergy reloaded = reload(allergy.getId());
            assertThat(reloaded.getArchived()).isFalse();
            assertThat(reloaded.getDescription()).isEqualTo(description);
        }
    }

    /**
     * ATC class allergens (issue #4576): what the Penicillin and Sulfa shortcuts store is what the
     * drug-allergy check reads back, for a new allergy and for one an old shortcut recorded.
     */
    @Nested
    @DisplayName("ATC class allergens")
    class AtcClassAllergens {

        @Test
        @Tag("read")
        @DisplayName("should read back the ATC class of a class allergen stored with no DrugRef id")
        void shouldReadBackAtcClass_forClassAllergenWithNoDrugrefId() {
            Allergy allergy = createAllergy(DEMO_3, false);
            allergy.setDescription("PENICILLINS");
            allergy.setTypeCode(AllergyAtcClass.TYPE_CODE);
            allergy.setAtc("J01C");
            allergy.setDrugrefId("");
            allergyDao.merge(allergy);
            entityManager.flush();
            entityManager.clear();

            List<Allergy> active = allergyDao.findActiveAllergies(DEMO_3);

            assertThat(active).singleElement().satisfies(stored -> {
                assertThat(stored.getDrugrefId()).isNull();
                assertThat(stored.getTypeCode()).isEqualTo(8);
                assertThat(AllergyAtcClass.classCodeOf(stored)).isEqualTo("J01C");
            });
        }

        @Test
        @Tag("read")
        @DisplayName("should read an allergy an old Sulfa shortcut recorded as the ATC class J01E")
        void shouldReadShortcutClass_forAllergyAnOldShortcutRecorded() {
            Allergy allergy = createAllergy(DEMO_3, false);
            allergy.setDescription("SULFONAMIDES");
            allergy.setTypeCode(10);
            allergy.setDrugrefId("44159");
            allergyDao.merge(allergy);
            entityManager.flush();
            entityManager.clear();

            List<Allergy> active = allergyDao.findActiveAllergies(DEMO_3);

            assertThat(active).singleElement()
                    .satisfies(stored -> assertThat(AllergyAtcClass.classCodeOf(stored)).isEqualTo("J01E"));
        }
    }
}
