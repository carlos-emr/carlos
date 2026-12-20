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
import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link DemographicContactDao} covering persist,
 * findByDemographicNo, findByDemographicNoAndCategory, and find(demographicNo, contactId).
 *
 * <p>Migrated from legacy {@code DemographicContactDaoTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see DemographicContactDao
 */
@DisplayName("DemographicContactDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("demographic")
@Transactional
public class DemographicContactDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private DemographicContactDao dao;

    private DemographicContact createContact(int demoNo, boolean deleted, String category, String contactId) throws Exception {
        DemographicContact contact = new DemographicContact();
        EntityDataGenerator.generateTestDataForModelClass(contact);
        contact.setDemographicNo(demoNo);
        contact.setDeleted(deleted);
        contact.setCategory(category);
        contact.setContactId(contactId);
        dao.persist(contact);
        hibernateTemplate.flush();
        return contact;
    }

    @Test
    void shouldRejectChangedTeamMember_whenTheDirectoryIdentityChanged() throws Exception {
        var link = createContact(10, false, DemographicContact.CATEGORY_PROFESSIONAL, "101");
        int id = link.getId();
        assertThatThrownBy(() -> dao.updateTeamRole(id, 10, "102", DemographicContact.TYPE_CONTACT, "FAKE role"))
                .isInstanceOf(org.springframework.dao.OptimisticLockingFailureException.class);
    }

    @Test
    void shouldOnlyChangeTeamRole_whenUpdatingAnExistingProfessional() throws Exception {
        var link = createContact(10, false, DemographicContact.CATEGORY_PROFESSIONAL, "101");
        link.setType(DemographicContact.TYPE_CONTACT);
        link.setActive(false);
        link.setConsentToContact(false);
        link.setNote("FAKE note");
        link.setSdm("true");
        link.setEc("true");
        dao.flush();
        dao.detach(link);
        dao.updateTeamRole(link.getId(), 10, "101", DemographicContact.TYPE_CONTACT, "FAKE role");
        dao.flush();
        var stored = dao.find(link.getId());
        dao.refresh(stored);
        assertThat(stored.getRole()).isEqualTo("FAKE role");
        assertThat(stored.isActive()).isFalse();
        assertThat(stored.getConsentToContact()).isFalse();
        assertThat(stored.getNote()).isEqualTo("FAKE note");
        assertThat(stored.getSdm()).isEqualTo("true");
        assertThat(stored.getEc()).isEqualTo("true");
    }

    @Test
    @Tag("create")
    @DisplayName("should persist contact with generated ID")
    void shouldPersistContact_whenValidDataProvided() throws Exception {
        DemographicContact entity = new DemographicContact();
        EntityDataGenerator.generateTestDataForModelClass(entity);
        dao.persist(entity);
        hibernateTemplate.flush();

        assertThat(entity.getId()).isNotNull();
    }

    @Test
    void shouldReturnLockedAssociationWithItsStoredPatientEndpoints() throws Exception {
        var stored = createContact(10, false, DemographicContact.CATEGORY_PERSONAL, "101");
        var locked = dao.findForUpdate(stored.getId());
        assertThat(locked.getDemographicNo()).isEqualTo(10);
        assertThat(locked.getContactId()).isEqualTo("101");
        assertThat(dao.findForUpdate(Integer.MAX_VALUE)).isNull();
    }

    @Nested
    @DisplayName("findByDemographicNo")
    class FindByDemographicNo {

        @Test
        @Tag("query")
        @DisplayName("should return non-deleted contacts for demographic number")
        void shouldReturnNonDeletedContacts_forDemographicNo() throws Exception {
            int demoNo = 10;

            DemographicContact contact1 = createContact(demoNo, false, "CAT1", "100");
            // deleted - should not be returned
            createContact(demoNo, true, "CAT1", "100");
            DemographicContact contact3 = createContact(demoNo, false, "CAT2", "101");
            // different demographic - should not be returned
            createContact(5, false, "CAT1", "100");

            List<DemographicContact> result = dao.findByDemographicNo(demoNo);

            assertThat(result).hasSize(2);
            assertThat(result).extracting(DemographicContact::getId)
                    .containsExactlyInAnyOrder(contact1.getId(), contact3.getId());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty list when all contacts are deleted")
        void shouldReturnEmptyList_whenAllContactsAreDeleted() throws Exception {
            createContact(20, true, "CAT1", "100");

            List<DemographicContact> result = dao.findByDemographicNo(20);

            assertThat(result).isEmpty();
        }
    }

    @Nested
    @DisplayName("findByDemographicNoAndCategory")
    class FindByDemographicNoAndCategory {

        @Test
        @Tag("query")
        @DisplayName("should return contacts matching demographic and category")
        void shouldReturnContacts_forMatchingDemographicAndCategory() throws Exception {
            int demoNo = 10;
            String category = "CAT1";

            DemographicContact contact1 = createContact(demoNo, false, category, "100");
            // deleted - should not be returned
            createContact(demoNo, true, category, "101");
            // different category - should not be returned
            createContact(demoNo, false, "CAT2", "102");
            // different demographic - should not be returned
            createContact(5, false, category, "103");
            DemographicContact contact5 = createContact(demoNo, false, category, "104");

            List<DemographicContact> result = dao.findByDemographicNoAndCategory(demoNo, category);

            assertThat(result).hasSize(2);
            assertThat(result).extracting(DemographicContact::getId)
                    .containsExactlyInAnyOrder(contact1.getId(), contact5.getId());
        }
    }

    @Nested
    @DisplayName("find(demographicNo, contactId)")
    class FindByDemographicNoAndContactId {

        @Test
        @Tag("query")
        @DisplayName("should return non-deleted contacts matching demographic and contact ID")
        void shouldReturnContacts_forMatchingDemographicAndContactId() throws Exception {
            int demoNo = 10;
            String contactId = "101";

            DemographicContact contact1 = createContact(demoNo, false, "CAT1", contactId);
            // deleted - should not be returned
            createContact(demoNo, true, "CAT1", contactId);
            // different category but same contactId - should still be returned (find filters by demoNo+contactId)
            DemographicContact contact3 = createContact(demoNo, false, "CAT2", contactId);
            // different demographic - should not be returned
            createContact(5, false, "CAT1", contactId);
            // different contactId - should not be returned
            createContact(demoNo, false, "CAT1", "102");
            DemographicContact contact6 = createContact(demoNo, false, "CAT1", contactId);

            List<DemographicContact> result = dao.find(demoNo, 101);

            assertThat(result).hasSize(3);
            assertThat(result).extracting(DemographicContact::getId)
                    .containsExactlyInAnyOrder(contact1.getId(), contact3.getId(), contact6.getId());
        }
    }
    @Test
    void shouldExcludeCollidingDirectoryAndProviderIds_forPersonalPatientLookup() throws Exception {
        DemographicContact expected = createContact(10, false, DemographicContact.CATEGORY_PERSONAL, "101");
        expected.setType(DemographicContact.TYPE_DEMOGRAPHIC);
        DemographicContact directory = createContact(10, false, DemographicContact.CATEGORY_PERSONAL, "101");
        directory.setType(DemographicContact.TYPE_CONTACT);
        DemographicContact provider = createContact(10, false, DemographicContact.CATEGORY_PROFESSIONAL, "101");
        provider.setType(DemographicContact.TYPE_PROVIDER);
        DemographicContact wrongCategory = createContact(10, false, DemographicContact.CATEGORY_PROFESSIONAL, "101");
        wrongCategory.setType(DemographicContact.TYPE_DEMOGRAPHIC);
        DemographicContact deleted = createContact(10, true, DemographicContact.CATEGORY_PERSONAL, "101");
        deleted.setType(DemographicContact.TYPE_DEMOGRAPHIC);
        hibernateTemplate.flush();
        assertThat(dao.findPersonalPatientLinks(10, 101)).extracting(DemographicContact::getId)
                .containsExactly(expected.getId());
        assertThat(dao.findPersonalPatientLinks(11, 101)).isEmpty();
    }

    @Test
    void shouldRetainInactivePatientLink_whenCheckingReciprocalIdentity() throws Exception {
        DemographicContact inactive = createContact(10, false, DemographicContact.CATEGORY_PERSONAL, "101");
        inactive.setType(DemographicContact.TYPE_DEMOGRAPHIC);
        inactive.setActive(false);
        hibernateTemplate.flush();
        assertThat(dao.findPersonalPatientLinks(10, 101)).extracting(DemographicContact::getId)
                .containsExactly(inactive.getId());
        assertThat(inactive.isActive()).isFalse();
    }

}
