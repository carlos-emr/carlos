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
import io.github.carlos_emr.carlos.commn.model.EFormGroup;
import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link EFormGroupDao}.
 *
 * <p>Tests cover persist, find, getByGroupName, getGroupNames,
 * deleteByNameAndFormId, and deleteByName operations.</p>
 *
 * @since 2026-03-07
 * @see EFormGroupDao
 */
@DisplayName("EFormGroup Dao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("eform")
@Transactional
public class EFormGroupDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private EFormGroupDao eFormGroupDao;

    @Autowired private EFormDao forms;
    @Autowired private EFormDataDao patientForms;

    @Test
    void shouldKeepOneEmptyGroup_whenItsCreationIsSubmittedAgain() {
        String name = "FAKE_" + java.util.UUID.randomUUID().toString().substring(0, 8);
        eFormGroupDao.addActiveFormIfMissing(name, 0);
        eFormGroupDao.addActiveFormIfMissing(name, 0);

        assertThat(eFormGroupDao.getByGroupName(name)).extracting(EFormGroup::getFormId).containsExactly(0);
        assertThat(eFormGroupDao.containsActiveForm(name, 0)).isFalse();
        assertGroupSize(name, null, 0L);
        assertGroupSize(name, 731042, 0L);
    }

    @Test
    void shouldCountOnlyRealForms_whenOlderGroupHasDuplicateMarkers() throws Exception {
        String name = "FAKE_" + java.util.UUID.randomUUID().toString().substring(0, 8);
        createEFormGroup(name, 0);
        createEFormGroup(name, 0);
        var active = new io.github.carlos_emr.carlos.commn.model.EForm();
        EntityDataGenerator.generateTestDataForModelClass(active);
        active.setCurrent(true);
        forms.persist(active);
        eFormGroupDao.addActiveFormIfMissing(name, active.getId());
        eFormGroupDao.addActiveFormIfMissing(name, active.getId());

        assertGroupSize(name, null, 1L);
        assertGroupSize(name, 731042, 0L);
        assertThat(eFormGroupDao.getByGroupName(name)).extracting(EFormGroup::getFormId)
                .containsExactlyInAnyOrder(0, 0, active.getId());
    }

    private void assertGroupSize(String name, Integer patient, long expected) {
        assertThat(eFormGroupDao.findActiveGroupCounts(patient)).filteredOn(row -> name.equals(row.name()))
                .extracting(EFormGroupDao.GroupCount::count).containsExactly(expected);
    }

    @Test
    void shouldPreserveGroupSentinelsAndPatientIsolation_whenTypedListingsFilterDeletedForms() throws Exception {
        String group = "issue5547_" + java.util.UUID.randomUUID().toString().substring(0, 8);
        var active = new io.github.carlos_emr.carlos.commn.model.EForm();
        EntityDataGenerator.generateTestDataForModelClass(active);
        active.setCurrent(true);
        active.setFormName("  FAKE active  ");
        forms.persist(active);
        var deleted = new io.github.carlos_emr.carlos.commn.model.EForm();
        EntityDataGenerator.generateTestDataForModelClass(deleted);
        deleted.setCurrent(false);
        forms.persist(deleted);
        createEFormGroup(group, 0);
        createEFormGroup(group, active.getId());
        createEFormGroup(group, deleted.getId());
        for (int patient : new int[]{5547101, 5547102}) {
            var data = new io.github.carlos_emr.carlos.commn.model.EFormData();
            EntityDataGenerator.generateTestDataForModelClass(data);
            data.setFormId(active.getId());
            data.setDemographicId(patient);
            data.setCurrent(true);
            data.setPatientIndependent(false);
            patientForms.persist(data);
        }
        assertThat(eFormGroupDao.findActiveGroupCounts(null)).filteredOn(row -> group.equals(row.name()))
                .extracting(EFormGroupDao.GroupCount::count).containsExactly(1L);
        assertThat(eFormGroupDao.findActiveGroupCounts(5547101)).filteredOn(row -> group.equals(row.name()))
                .extracting(EFormGroupDao.GroupCount::count).containsExactly(1L);
        assertThat(forms.findLibraryInGroup(true, group, "form_name"))
                .extracting(EFormListingRow::name).containsExactly("FAKE active");
        assertThat(forms.findLibraryInGroup(null, group, "form_name")).hasSize(2);
        assertThat(patientForms.findLegacyPatientFormsInGroup(true, 5547101, group, "form_name")).hasSize(1);
        String hostileGroup = "' OR 1=1 --";
        assertThat(forms.findLibraryInGroup(null, hostileGroup, "form_name")).isEmpty();
        assertThat(patientForms.findLegacyPatientFormsInGroup(null, 5547101, hostileGroup, "form_name")).isEmpty();
        for (String invalidSort : List.of("form_name; DELETE FROM eform", "form_name --", "form_name DESC")) {
            assertThatThrownBy(() -> forms.findLibraryInGroup(true, group, invalidSort))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> patientForms.findLegacyPatientFormsInGroup(true, 5547101, group, invalidSort))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(forms.findLibraryInGroup(true, group, "form_name")).hasSize(1);
        eFormGroupDao.addActiveFormIfMissing(group, active.getId());
        assertThat(eFormGroupDao.getByGroupName(group)).hasSize(3);
        assertThat(eFormGroupDao.containsActiveForm(group, deleted.getId())).isFalse();
    }

    /**
     * Helper to create and persist an EFormGroup with specific group name and form ID.
     */
    private EFormGroup createEFormGroup(String groupName, int formId) throws Exception {
        EFormGroup entity = new EFormGroup();
        EntityDataGenerator.generateTestDataForModelClass(entity);
        entity.setGroupName(groupName);
        entity.setFormId(formId);
        eFormGroupDao.persist(entity);
        return entity;
    }

    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @Tag("create")
        @DisplayName("should persist eformgroup with generated ID")
        void shouldPersistEFormGroup_whenValidDataProvided() throws Exception {
            EFormGroup entity = new EFormGroup();
            EntityDataGenerator.generateTestDataForModelClass(entity);
            eFormGroupDao.persist(entity);

            assertThat(entity.getId()).isPositive();
        }

        @Test
        @Tag("read")
        @DisplayName("should find eformgroup by ID with correct fields")
        void shouldFindEFormGroup_whenValidIdProvided() throws Exception {
            EFormGroup saved = createEFormGroup("TestGroup", 42);
            hibernateTemplate.flush();

            EFormGroup found = eFormGroupDao.find(saved.getId());

            assertThat(found).isNotNull();
            assertThat(found.getId()).isEqualTo(saved.getId());
            assertThat(found.getGroupName()).isEqualTo("TestGroup");
            assertThat(found.getFormId()).isEqualTo(42);
        }
    }

    @Nested
    @DisplayName("Query operations")
    class QueryOperations {

        @Test
        @Tag("query")
        @DisplayName("should count all records accurately")
        void shouldCountAllRecords() throws Exception {
            int initialCount = eFormGroupDao.getCountAll();

            createEFormGroup("CountGroup", 1);
            createEFormGroup("CountGroup", 2);
            hibernateTemplate.flush();

            int newCount = eFormGroupDao.getCountAll();

            assertThat(newCount).isEqualTo(initialCount + 2);
        }

        @Test
        @Tag("query")
        @DisplayName("should return groups filtered by group name")
        void shouldReturnGroups_byGroupName() throws Exception {
            createEFormGroup("AlphaGroup", 10);
            createEFormGroup("AlphaGroup", 20);
            createEFormGroup("BetaGroup", 30);
            hibernateTemplate.flush();

            List<EFormGroup> result = eFormGroupDao.getByGroupName("AlphaGroup");

            assertThat(result).hasSize(2);
            assertThat(result).allMatch(g -> g.getGroupName().equals("AlphaGroup"));
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when group name does not exist")
        void shouldReturnEmptyList_whenGroupNameNotFound() throws Exception {
            List<EFormGroup> result = eFormGroupDao.getByGroupName("NonExistentGroup");

            assertThat(result).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should return distinct group names")
        void shouldReturnDistinctGroupNames() throws Exception {
            createEFormGroup("UniqueGroupA", 1);
            createEFormGroup("UniqueGroupA", 2);
            createEFormGroup("UniqueGroupB", 3);
            hibernateTemplate.flush();

            List<String> groupNames = eFormGroupDao.getGroupNames();

            assertThat(groupNames).contains("UniqueGroupA", "UniqueGroupB");
            // UniqueGroupA should appear only once (distinct)
            assertThat(groupNames.stream().filter("UniqueGroupA"::equals).count()).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Delete operations")
    class DeleteOperations {

        @Test
        @Tag("delete")
        @DisplayName("should delete by group name and form ID")
        void shouldDeleteByNameAndFormId() throws Exception {
            createEFormGroup("DeleteGroup", 100);
            createEFormGroup("DeleteGroup", 200);
            hibernateTemplate.flush();

            int deleted = eFormGroupDao.deleteByNameAndFormId("DeleteGroup", 100);

            assertThat(deleted).isEqualTo(1);

            List<EFormGroup> remaining = eFormGroupDao.getByGroupName("DeleteGroup");
            assertThat(remaining).hasSize(1);
            assertThat(remaining.get(0).getFormId()).isEqualTo(200);
        }

        @Test
        @Tag("delete")
        @DisplayName("should delete all entries by group name")
        void shouldDeleteAllEntries_byGroupName() throws Exception {
            createEFormGroup("DeleteAllGroup", 10);
            createEFormGroup("DeleteAllGroup", 20);
            createEFormGroup("KeepGroup", 30);
            hibernateTemplate.flush();

            int deleted = eFormGroupDao.deleteByName("DeleteAllGroup");

            assertThat(deleted).isEqualTo(2);

            List<EFormGroup> remaining = eFormGroupDao.getByGroupName("DeleteAllGroup");
            assertThat(remaining).isEmpty();

            List<EFormGroup> kept = eFormGroupDao.getByGroupName("KeepGroup");
            assertThat(kept).hasSize(1);
        }
    }
}
