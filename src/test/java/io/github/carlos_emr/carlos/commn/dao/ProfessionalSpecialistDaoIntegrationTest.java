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

import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link ProfessionalSpecialistDao} covering
 * findAll, findByFullName, findByLastName,
 * findBySpecialty, findByReferralNo, and getByReferralNo.
 *
 * <p>Migrated from legacy {@code ProfessionalSpecialistDaoTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see ProfessionalSpecialistDao
 */
@DisplayName("ProfessionalSpecialistDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("consultation")
@Transactional
public class ProfessionalSpecialistDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private ProfessionalSpecialistDao dao;

    private ProfessionalSpecialist createSpecialist(String firstName, String lastName) throws Exception {
        ProfessionalSpecialist ps = new ProfessionalSpecialist();
        EntityDataGenerator.generateTestDataForModelClass(ps);
        ps.setDeleted(false);
        ps.setFirstName(firstName);
        ps.setLastName(lastName);
        dao.persist(ps);
        return ps;
    }

    @Test
    @DisplayName("Active referral lookup matches exact spellings and reports ambiguity without a third result")
    void activeReferralCandidatesIgnoreDeletedAndDoNotInterpretWildcards() throws Exception {
        var first = createSpecialist("Ada", "Example");
        first.setReferralNo("5801");
        var second = createSpecialist("Ben", "Example");
        second.setReferralNo("005801");
        var removed = createSpecialist("Cara", "Removed");
        removed.setReferralNo("5801");
        removed.setDeleted(true);
        dao.flush();

        assertThat(dao.findActiveReferralCandidates(List.of())).isEmpty();
        assertThat(dao.findActiveReferralCandidates(List.of("58%"))).isEmpty();
        assertThat(dao.findActiveReferralCandidates(List.of("5801"))).containsExactly(first);
        var aliases = List.of("5801", "005801");
        assertThat(dao.findActiveReferralCandidates(aliases)).containsExactlyInAnyOrder(first, second);

        var third = createSpecialist("Dana", "Example");
        third.setReferralNo("005801");
        dao.flush();
        assertThat(dao.findActiveReferralCandidates(aliases))
                .hasSize(2).doesNotHaveDuplicates().isSubsetOf(first, second, third);
    }

    private ProfessionalSpecialist entry(String last, String first, String specialty, String number, boolean isHidden) throws Exception {
        var entry = createSpecialist(first, last);
        entry.setSpecialtyType(specialty);
        entry.setReferralNo(number);
        entry.setHideFromView(isHidden);
        return entry;
    }

    @Test
    void shouldFindEveryEntry_byReferralNumber() throws Exception {
        var town = entry("FAKE-Li", "Lea", "Cardiology", "005801", false);
        var hidden = entry("FAKE-Li", "Ada", "Cardiology", "5801", true);
        var other = entry("FAKE-Ang", "Zoe", "Cardiology", "5801", false);
        entry("FAKE-Li", "Gone", "Cardiology", "5801", false).setDeleted(true);
        entry("FAKE-Li", "Else", "Cardiology", "58010", false);
        dao.flush();

        assertThat(dao.findByReferralNumbers(List.of("5801", "005801"), 10)).containsExactly(other, hidden, town);
        assertThat(dao.findByReferralNumbers(List.of("5801", "005801"), 2)).containsExactly(other, hidden);
        assertThat(dao.findByReferralNumbers(List.of("58%"), 10)).isEmpty();
        assertThat(dao.findByReferralNumbers(List.of(), 10)).isEmpty();
    }

    @Test
    void shouldSearchVisibleEntries_byNameOrAnyWord() throws Exception {
        var heart = entry("FAKE-Li", "Wei", "Cardiology", "7001", false);
        var skin = entry("FAKE-Li", "Ada", "Dermatology", "7002", false);
        var alone = entry("FAKE-100%", "Una", null, null, false);
        entry("FAKE-Li", "Hal", "Cardiology", "7003", true);
        entry("FAKE-Li", "Gus", "Cardiology", "7004", false).setDeleted(true);
        dao.flush();

        assertThat(dao.searchDirectory("", "", "", List.of("FAKE-", "Cardio"), 10)).containsExactly(heart);
        assertThat(dao.searchDirectory("", "", "", List.of("7002"), 10)).containsExactly(skin);
        assertThat(dao.searchDirectory("", "", "", List.of("FAKE-L"), 10)).containsExactly(skin, heart);
        assertThat(dao.searchDirectory("", "", "", List.of("FAKE-"), 2)).containsExactly(alone, skin);
        assertThat(dao.searchDirectory("KE-Li", "We", "", List.of(), 10)).containsExactly(heart);
        assertThat(dao.searchDirectory("FAKE-Li", "", "Derma", List.of(), 10)).containsExactly(skin);
        assertThat(dao.searchDirectory("FAKE-", "", "", List.of("0%"), 10)).as("no wildcard").containsExactly(alone);
        assertThat(dao.searchDirectory("", "", "", List.of("FAKE_L"), 10)).as("no wildcard").isEmpty();
        assertThat(dao.searchDirectory("", "", "", List.of(), 500)).contains(alone, skin, heart).allMatch(one -> !one.getHideFromView());
    }

    @Nested
    @DisplayName("Read operations")
    class ReadOperations {

        @Test
        @Tag("read")
        @DisplayName("should return all non-deleted specialists ordered by last name")
        void shouldReturnAllSpecialists_whenFindAllCalled() throws Exception {
            ProfessionalSpecialist ps1 = createSpecialist("FirstName2", "LastName2");
            ProfessionalSpecialist ps2 = createSpecialist("FirstName3", "LastName3");
            ProfessionalSpecialist ps3 = createSpecialist("FirstName1", "LastName1");

            List<ProfessionalSpecialist> result = dao.findAll();

            assertThat(result).hasSize(3);
            assertThat(result.get(0)).isEqualTo(ps3);
            assertThat(result.get(1)).isEqualTo(ps1);
            assertThat(result.get(2)).isEqualTo(ps2);
        }

    }

    @Nested
    @DisplayName("Query operations")
    class QueryOperations {

        @Test
        @Tag("query")
        @DisplayName("should find specialists by full name (last name and first name)")
        void shouldFindSpecialists_byFullName() throws Exception {
            ProfessionalSpecialist ps1 = createSpecialist("FirstName1", "LastName1");
            createSpecialist("FirstName3", "LastName3");
            ProfessionalSpecialist ps3 = createSpecialist("FirstName1", "LastName1");

            List<ProfessionalSpecialist> result = dao.findByFullName("LastName1", "FirstName1");

            assertThat(result).hasSize(2);
            assertThat(result.get(0)).isEqualTo(ps1);
            assertThat(result.get(1)).isEqualTo(ps3);
        }

        @Test
        @Tag("query")
        @DisplayName("should find specialists by last name")
        void shouldFindSpecialists_byLastName() throws Exception {
            ProfessionalSpecialist ps1 = createSpecialist("FirstName1", "LastName1");
            createSpecialist("FirstName3", "LastName3");
            ProfessionalSpecialist ps3 = createSpecialist("FirstName1", "LastName1");

            List<ProfessionalSpecialist> result = dao.findByLastName("LastName1");

            assertThat(result).hasSize(2);
            assertThat(result.get(0)).isEqualTo(ps1);
            assertThat(result.get(1)).isEqualTo(ps3);
        }

        @Test
        @Tag("query")
        @DisplayName("should find specialists by specialty type ordered by last name")
        void shouldFindSpecialists_bySpecialty() throws Exception {
            ProfessionalSpecialist ps1 = new ProfessionalSpecialist();
            EntityDataGenerator.generateTestDataForModelClass(ps1);
            ps1.setDeleted(false);
            ps1.setSpecialtyType("alpha");
            ps1.setLastName("LastName2");
            dao.persist(ps1);

            ProfessionalSpecialist ps2 = new ProfessionalSpecialist();
            EntityDataGenerator.generateTestDataForModelClass(ps2);
            ps2.setDeleted(false);
            ps2.setSpecialtyType("bravo");
            ps2.setLastName("LastName3");
            dao.persist(ps2);

            ProfessionalSpecialist ps3 = new ProfessionalSpecialist();
            EntityDataGenerator.generateTestDataForModelClass(ps3);
            ps3.setDeleted(false);
            ps3.setSpecialtyType("alpha");
            ps3.setLastName("LastName1");
            dao.persist(ps3);

            List<ProfessionalSpecialist> result = dao.findBySpecialty("alpha");

            assertThat(result).hasSize(2);
            assertThat(result.get(0)).isEqualTo(ps3);
            assertThat(result.get(1)).isEqualTo(ps1);
        }

        @Test
        @Tag("query")
        @DisplayName("should find specialists by referral number ordered by last name")
        void shouldFindSpecialists_byReferralNo() throws Exception {
            ProfessionalSpecialist ps1 = new ProfessionalSpecialist();
            EntityDataGenerator.generateTestDataForModelClass(ps1);
            ps1.setDeleted(false);
            ps1.setReferralNo("alpha");
            ps1.setLastName("LastName2");
            dao.persist(ps1);

            ProfessionalSpecialist ps2 = new ProfessionalSpecialist();
            EntityDataGenerator.generateTestDataForModelClass(ps2);
            ps2.setDeleted(false);
            ps2.setReferralNo("bravo");
            ps2.setLastName("LastName3");
            dao.persist(ps2);

            ProfessionalSpecialist ps3 = new ProfessionalSpecialist();
            EntityDataGenerator.generateTestDataForModelClass(ps3);
            ps3.setDeleted(false);
            ps3.setReferralNo("alpha");
            ps3.setLastName("LastName1");
            dao.persist(ps3);

            List<ProfessionalSpecialist> result = dao.findByReferralNo("alpha");

            assertThat(result).hasSize(2);
            assertThat(result.get(0)).isEqualTo(ps3);
            assertThat(result.get(1)).isEqualTo(ps1);
        }

        @Test
        @Tag("query")
        @DisplayName("should get single specialist by referral number")
        void shouldGetSpecialist_byReferralNo() throws Exception {
            ProfessionalSpecialist ps1 = new ProfessionalSpecialist();
            EntityDataGenerator.generateTestDataForModelClass(ps1);
            ps1.setDeleted(false);
            ps1.setReferralNo("alpha");
            ps1.setLastName("LastName2");
            dao.persist(ps1);

            ProfessionalSpecialist ps2 = new ProfessionalSpecialist();
            EntityDataGenerator.generateTestDataForModelClass(ps2);
            ps2.setDeleted(false);
            ps2.setSpecialtyType("bravo");
            ps2.setLastName("LastName3");
            dao.persist(ps2);

            ProfessionalSpecialist ps3 = new ProfessionalSpecialist();
            EntityDataGenerator.generateTestDataForModelClass(ps3);
            ps3.setDeleted(false);
            ps3.setSpecialtyType("charlie");
            ps3.setLastName("LastName1");
            dao.persist(ps3);

            ProfessionalSpecialist result = dao.getByReferralNo("alpha");

            assertThat(result).isEqualTo(ps1);
        }
    }

    @Test
    void shouldFindCanonicalSpecialist_byTheDisplayedPhone() throws Exception {
        var specialist = createSpecialist("Synthetic", "Phone");
        specialist.setPhoneNumber("416-555-0100");
        specialist.setFaxNumber("416-555-0101");
        specialist.setPrivatePhoneNumber("416-555-0102");
        specialist.setCellPhoneNumber("416-555-0103");
        dao.merge(specialist);
        dao.flush();
        assertThat(dao.findByPhoneContains("416-555-0100", 10)).contains(specialist);
        assertThat(dao.findByContactNumber("workPhone", "(416) 555")).contains(specialist);
        assertThat(dao.findByContactNumber("fax", "1 416 555 0101")).contains(specialist);
        assertThat(dao.findByContactNumber("residencePhone", "416-555-0102")).contains(specialist);
        assertThat(dao.findByContactNumber("cellPhone", "(416) 555-0103")).contains(specialist);
        assertThat(dao.findByContactNumber("cellPhone", "416-555-0102")).doesNotContain(specialist);
        assertThat(dao.findByContactNumber("fax", "%")).isEmpty();
        assertThat(dao.findByPhoneContains("   ", 10)).isEmpty();
        assertThatThrownBy(() -> dao.findByContactNumber("unknown", "416"))
                .hasMessageContaining("Unknown contact field");
        assertThat(dao.findListRows()).filteredOn(row -> row.id().equals(specialist.getId()))
                .singleElement().satisfies(row -> {
                    assertThat(row.phoneNumber()).isEqualTo("416-555-0100");
                    assertThat(row.faxNumber()).isEqualTo("416-555-0101");
                });
    }

    @Test
    void shouldRejectNonPhoneTextWithDigits_whenSearchingSpecialistPhones() throws Exception {
        var specialist = createSpecialist("Synthetic", "RoomPhone");
        specialist.setPhoneNumber("416-555-0123");
        dao.merge(specialist);
        dao.flush();

        assertThat(dao.findByContactNumber("workPhone", "416-555-0123")).contains(specialist);
        assertThat(dao.findByPhoneContains("555-0123", 10)).contains(specialist);
        assertThat(dao.findByContactNumber("workPhone", "Room 555-0123")).isEmpty();
        assertThat(dao.findByPhoneContains("Room 555-0123", 10)).isEmpty();
    }

    @Test
    @DisplayName("should preserve NULL firstName rows, escape LIKE wildcards, and separate exact vs prefix referral search (#6912 MED1-D02-03)")
    void shouldHandleNullNamesWildcardsAndReferralModes_inSpecialistSearches() throws Exception {
        ProfessionalSpecialist nullFirst = createSpecialist(null, "NullFirstSpec");
        nullFirst.setReferralNo("00123");
        dao.merge(nullFirst);

        ProfessionalSpecialist longerRef = createSpecialist("Jane", "OtherSpec");
        longerRef.setReferralNo("0012345");
        dao.merge(longerRef);
        dao.flush();

        // Empty firstName filter must not drop rows with NULL first_name
        assertThat(dao.findByFullName("NullFirstSpec", "")).contains(nullFirst);

        // Literal wildcard should not match unrelated specialists
        assertThat(dao.findByFullName("%", "")).isNullOrEmpty();

        // findByReferralNo is exact equality while findByReferralNoPrefix matches by prefix
        assertThat(dao.findByReferralNo("00123")).containsExactly(nullFirst);
        assertThat(dao.findByReferralNoPrefix("00123")).containsExactlyInAnyOrder(nullFirst, longerRef);
    }
}
