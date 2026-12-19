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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for {@link DxresearchDAO}.
 *
 * <p>Migrated from legacy {@code DxresearchDAOTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see DxresearchDAO
 */
@DisplayName("Dxresearch Dao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("clinical")
@Transactional
public class DxresearchDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private DxresearchDAO dao;

    /**
     * Helper to create and persist a Dxresearch entity with specific fields.
     */
    private Dxresearch createDxresearch(Integer demographicNo, String code, String codingSystem, Character status) throws Exception {
        Dxresearch dr = new Dxresearch();
        EntityDataGenerator.generateTestDataForModelClass(dr);
        dr.setDemographicNo(demographicNo);
        dr.setDxresearchCode(code);
        dr.setCodingSystem(codingSystem);
        dr.setStatus(status);
        dr.setStartDate(new Date());
        dao.persist(dr);
        return dr;
    }

    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @Tag("create")
        @DisplayName("should persist dxresearch with generated ID")
        void shouldPersistDxresearch_whenValidDataProvided() throws Exception {
            Dxresearch dr = new Dxresearch();
            EntityDataGenerator.generateTestDataForModelClass(dr);
            dao.persist(dr);

            assertThat(dr.getId()).isPositive();
        }

        @Test
        @Tag("read")
        @DisplayName("should find dxresearch by ID after persist")
        void shouldFindDxresearch_whenValidIdProvided() throws Exception {
            Dxresearch dr = new Dxresearch();
            EntityDataGenerator.generateTestDataForModelClass(dr);
            dao.persist(dr);
            hibernateTemplate.flush();

            Dxresearch found = dao.find(dr.getId());

            assertThat(found).isNotNull();
            assertThat(found.getId()).isEqualTo(dr.getId());
        }
    }

    @Nested
    @DisplayName("Query operations")
    class QueryOperations {

        @Test
        @Tag("query")
        @DisplayName("should find by demographic no, research code and coding system with active status")
        void shouldFindDxresearch_byDemographicNoResearchCodeAndCodingSystem() throws Exception {
            // The query filters for status 'A' or 'C' only
            Dxresearch active = createDxresearch(500, "CODE1", "ICD9", 'A');
            Dxresearch deleted = createDxresearch(500, "CODE1", "ICD9", 'D');
            Dxresearch differentCode = createDxresearch(500, "CODE2", "ICD9", 'A');
            hibernateTemplate.flush();

            List<Dxresearch> list = dao.findByDemographicNoResearchCodeAndCodingSystem(500, "CODE1", "ICD9");

            assertThat(list).hasSize(1);
            assertThat(list.get(0).getId()).isEqualTo(active.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when no matching entries exist")
        void shouldReturnEmptyList_whenNoMatchingEntriesExist() throws Exception {
            createDxresearch(600, "ABC", "ICD9", 'A');
            hibernateTemplate.flush();

            List<Dxresearch> list = dao.findByDemographicNoResearchCodeAndCodingSystem(600, "NONEXISTENT", "ICD9");

            assertThat(list).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list for INR report when no matching data exists")
        void shouldReturnEmptyList_whenNoInrReportDataExists() throws Exception {
            Date now = new Date();
            List<Object[]> list = dao.getDataForInrReport(now, now);

            assertThat(list).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should count zero researches when no matching code exists")
        void shouldCountZeroResearches_whenNoMatchingCodeExists() throws Exception {
            Date pastDate = new Date(0);
            Date futureDate = new Date(System.currentTimeMillis() + 86400000L);

            Integer count = dao.countResearches("NONEXISTENT", pastDate, futureDate);

            assertThat(count).isEqualTo(0);
        }

        @Test
        @Tag("query")
        @DisplayName("should count zero billing researches when no matching data exists")
        void shouldCountZeroBillingResearches_whenNoMatchingDataExists() throws Exception {
            Date pastDate = new Date(0);
            Date futureDate = new Date(System.currentTimeMillis() + 86400000L);

            Integer count = dao.countBillingResearches("NONEXIST", "DIAG", "CREATOR", pastDate, futureDate);

            assertThat(count).isEqualTo(0);
        }

        @Test
        @Tag("query")
        @DisplayName("should find entries by demographic number")
        void shouldFindEntries_byDemographicNo() throws Exception {
            createDxresearch(700, "DX1", "ICD9", 'A');
            createDxresearch(700, "DX2", "ICD9", 'A');
            createDxresearch(701, "DX3", "ICD9", 'A');
            hibernateTemplate.flush();

            List<Dxresearch> result = dao.getByDemographicNo(700);

            assertThat(result).hasSize(2);
            assertThat(result).allMatch(dx -> dx.getDemographicNo().equals(700));
        }

        @Test
        @Tag("query")
        @DisplayName("should check entry existence correctly")
        void shouldCheckEntryExistence_whenEntryExistsOrNot() throws Exception {
            createDxresearch(800, "EXISTS", "ICD9", 'A');
            hibernateTemplate.flush();

            boolean exists = dao.entryExists(800, "ICD9", "EXISTS");
            boolean notExists = dao.entryExists(800, "ICD9", "MISSING");

            assertThat(exists).isTrue();
            assertThat(notExists).isFalse();
        }

        @Test
        @Tag("query")
        @DisplayName("should find non-deleted entries by demographic number")
        void shouldFindNonDeletedEntries_byDemographicNo() throws Exception {
            createDxresearch(900, "ND1", "ICD9", 'A');
            createDxresearch(900, "ND2", "ICD9", 'C');
            createDxresearch(900, "ND3", "ICD9", 'D');
            hibernateTemplate.flush();

            List<Dxresearch> result = dao.findNonDeletedByDemographicNo(900);

            assertThat(result).hasSize(2);
            assertThat(result).noneMatch(dx -> dx.getStatus().equals('D'));
        }
    }

    @Nested
    @DisplayName("Association reload")
    class AssociationReload {

        @Test
        @Tag("delete")
        @DisplayName("should remove only the rows added by association before an auto-populate reload")
        void shouldRemoveOnlyAssociationRows_whenAssociationsAreReloaded() throws Exception {
            Dxresearch added = createDxresearch(950, "AS1", "ICD9", 'A');
            added.setAssociation((byte) 1);
            Dxresearch charted = createDxresearch(950, "AS2", "ICD9", 'A');
            charted.setAssociation((byte) 0);
            // A second patient's generated entry: the delete is by key, one statement for every id read.
            Dxresearch addedForAnother = createDxresearch(951, "AS3", "ICD9", 'A');
            addedForAnother.setAssociation((byte) 1);
            dao.merge(added);
            dao.merge(charted);
            dao.merge(addedForAnother);

            dao.removeAllAssociationEntries();

            List<Dxresearch> remaining = dao.findNonDeletedByDemographicNo(950);
            assertThat(remaining).extracting(Dxresearch::getDxresearchCode).containsExactly("AS2");
            assertThat(dao.findNonDeletedByDemographicNo(951)).isEmpty();
        }

        @Test
        @Tag("delete")
        @DisplayName("should remove only the listed generated rows, keeping one added after the list was read")
        void shouldRemoveOnlyTheListedAssociationRows_whenOneIsAddedAfterTheRead() throws Exception {
            Dxresearch listed = createDxresearch(952, "AS4", "ICD9", 'A');
            listed.setAssociation((byte) 1);
            Dxresearch charted = createDxresearch(952, "AS5", "ICD9", 'A');
            charted.setAssociation((byte) 0);
            dao.merge(listed);
            dao.merge(charted);
            hibernateTemplate.flush();
            List<Integer> read = dao.findAssociationEntryIds();
            assertThat(read).contains(listed.getId()).doesNotContain(charted.getId());
            // Generated by a chart save after the rebuild read the list.
            Dxresearch addedLater = createDxresearch(952, "AS6", "ICD9", 'A');
            addedLater.setAssociation((byte) 1);
            dao.merge(addedLater);
            hibernateTemplate.flush();

            // A listed id that is no longer a generated entry is left alone.
            List<Integer> toRemove = new java.util.ArrayList<>(read);
            toRemove.add(charted.getId());
            dao.removeAssociationEntries(toRemove);
            dao.removeAssociationEntries(List.of());

            assertThat(dao.findNonDeletedByDemographicNo(952)).extracting(Dxresearch::getDxresearchCode)
                    .containsExactlyInAnyOrder("AS5", "AS6");
        }

        @Test
        @Tag("read")
        @DisplayName("should list each generated row with its patient and diagnosis, and no charted row")
        void shouldListEachGeneratedRowWithItsPatientAndDiagnosis_forTheAssociationRebuild() throws Exception {
            Dxresearch generated = createDxresearch(953, "AS7", "ICD9", 'A');
            generated.setAssociation((byte) 1);
            Dxresearch charted = createDxresearch(953, "AS8", "ICD9", 'A');
            charted.setAssociation((byte) 0);
            dao.merge(generated);
            dao.merge(charted);
            hibernateTemplate.flush();

            List<DxresearchDAO.AssociationEntry> entries = dao.findAssociationEntries();

            assertThat(entries).filteredOn(entry -> Integer.valueOf(953).equals(entry.demographicNo()))
                    .extracting(DxresearchDAO.AssociationEntry::code, DxresearchDAO.AssociationEntry::codingSystem)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("AS7", "ICD9"));
            assertThat(entries).extracting(DxresearchDAO.AssociationEntry::id)
                    .containsExactlyInAnyOrderElementsOf(dao.findAssociationEntryIds());
        }
    }
}
