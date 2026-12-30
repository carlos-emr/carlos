/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchResult;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeSearch;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.demographic.data.DemographicListSearch;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.dao.DemographicDaoImpl.DemographicCriterion;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.util.Calendar;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link DemographicDao} multi-parameter query methods.
 *
 * <p>These tests validate HQL queries with positional parameters (?1, ?2, ...)
 * bind correctly, ensuring safe migration to Hibernate 6 named parameter syntax.
 * Tests cover CRUD operations, multi-parameter searches, and edge cases.</p>
 *
 * <p>The {@link DemographicDaoImpl#findByCriterion(DemographicCriterion)} method
 * is a particular focus, as it uses 7-8 positional HQL parameters depending on
 * whether a Health Insurance Number (HIN) is provided.</p>
 *
 * @since 2026-02-03
 * @see DemographicDao
 * @see DemographicDaoImpl
 */
@DisplayName("DemographicDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("demographic")
@Transactional
public class DemographicDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private DemographicDao demographicDao;

    @Autowired
    private DemographicDaoImpl demographicDaoImpl;

    @Autowired
    private DemographicExtDao demographicExtDao;

    @Autowired
    private DemographicMergedDao demographicMergedDao;

    @jakarta.persistence.PersistenceContext(unitName = "entityManagerFactory")
    private jakarta.persistence.EntityManager patientEntityManager;

    private Demographic demo1, demo2, demo3, demo4;
    private String uniquePrefix;

    @BeforeEach
    void setUp() {
        // Generate a 10-character nano-time prefix to ensure HIN uniqueness across parallel test runs
        String nanoStr = String.valueOf(System.nanoTime());
        uniquePrefix = nanoStr.substring(nanoStr.length() - 10);

        // Create a mix of demographics: 3 active (different provinces/names) and 1 inactive
        demo1 = createDemographic("John", "Smith", "ON", uniquePrefix + "0", "AC");
        demo2 = createDemographic("John", "Doe", "ON", uniquePrefix + "1", "AC");
        demo3 = createDemographic("Jane", "Smith", "BC", uniquePrefix + "2", "AC");
        demo4 = createDemographic("Bob", "Johnson", "ON", uniquePrefix + "3", "IN");  // Inactive
    }


    @Test
    @Tag("query")
    void shouldKeepRosterInFirstPatientOrderAndPatientStatusesSorted_whenCustomStatusesRepeat() {
        demo1.setRosterStatus("ZZ");
        demo2.setRosterStatus("AA");
        demo3.setRosterStatus("ZZ");
        demo4.setRosterStatus("RO");
        demo1.setPatientStatus("ZZ");
        demo2.setPatientStatus("AA");
        demo3.setPatientStatus("ZZ");
        patientEntityManager.flush();

        assertThat(demographicDao.getRosterStatuses()).containsExactly("ZZ", "AA");
        assertThat(demographicDao.search_ptstatus()).containsExactly("AA", "ZZ");
    }

    @Test
    @Tag("query")
    void shouldLoadFullDemographicsInOneStatement_whenChartsHaveMergesOrMissingProviders() {
        Provider provider = new Provider("754501", "Clinician", "doctor", "F", "00", "Synthetic");
        patientEntityManager.persist(provider);
        demo1.setProviderNo(provider.getProviderNo());
        demo4.setProviderNo("754502"); // Legacy chart with no corresponding provider.
        int parent = demo1.getDemographicNo();
        int inactive = demo4.getDemographicNo();
        for (Demographic child : List.of(demo2, demo3, demo4)) {
            patientEntityManager.createNativeQuery(INSERT_DEMOGRAPHIC_MERGED)
                    .setParameter("child", child.getDemographicNo())
                    .setParameter("parent", parent)
                    .setParameter("deleted", child == demo4 ? 1 : 0)
                    .executeUpdate();
        }
        patientEntityManager.flush();
        patientEntityManager.clear();

        Demographic basic = patientEntityManager.find(Demographic.class, parent);
        assertThat(org.hibernate.Hibernate.isInitialized(basic.getSubRecord())).isFalse();
        assertThat(basic.getProvider()).isNull();
        patientEntityManager.clear();
        Demographic detail = demographicDao.getDemographicById(parent);
        patientEntityManager.clear();
        assertThat(detail.getProvider().getLastName()).isEqualTo("Clinician");
        assertThat(detail.getSubRecord()).containsExactlyInAnyOrder(demo2.getDemographicNo(), demo3.getDemographicNo());

        var stats = patientEntityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean enabled = stats.isStatisticsEnabled();
        stats.setStatisticsEnabled(true);
        try {
            long before = stats.getPrepareStatementCount();
            List<Demographic> charts = demographicDao.getDemographics(List.of(parent, parent, inactive, Integer.MAX_VALUE));
            patientEntityManager.clear();
            assertThat(charts).extracting(Demographic::getDemographicNo).containsExactlyInAnyOrder(parent, inactive);
            assertThat(charts).filteredOn(d -> d.getDemographicNo() == parent).singleElement().satisfies(chart -> {
                assertThat(chart.getProvider().getLastName()).isEqualTo("Clinician");
                assertThat(chart.getSubRecord()).containsExactlyInAnyOrder(demo2.getDemographicNo(), demo3.getDemographicNo());
                assertThat(chart.getHin()).isEqualTo(demo1.getHin());
            });
            assertThat(charts).filteredOn(d -> d.getDemographicNo() == inactive).singleElement().satisfies(chart -> {
                assertThat(chart.getProvider()).isNull();
                assertThat(chart.getProviderNo()).isEqualTo("754502");
                assertThat(chart.getSubRecord()).isEmpty();
            });
            assertThat(stats.getPrepareStatementCount() - before).isEqualTo(1);
        } finally {
            stats.setStatisticsEnabled(enabled);
        }
    }

    @Test
    @Tag("read")
    @DisplayName("should compare one patient's last name start in the database, as the name search does")
    void shouldMatchLastNameStart_onlyForNumberedPatient() {
        hibernateTemplate.flush();
        Integer smith = demo1.getDemographicNo();

        assertThat(demographicDao.isLastNameStartingWith(smith, "Smi")).isTrue();
        assertThat(demographicDao.isLastNameStartingWith(smith, " Smith ")).isTrue();
        assertThat(demographicDao.isLastNameStartingWith(smith, "mith")).isFalse();
        assertThat(demographicDao.isLastNameStartingWith(demo2.getDemographicNo(), "Smi")).isFalse();
        assertThat(demographicDao.isLastNameStartingWith(Integer.MAX_VALUE, "Smi")).isFalse();
        assertThat(demographicDao.isLastNameStartingWith(null, "Smi")).isFalse();
        assertThat(demographicDao.isLastNameStartingWith(smith, null)).isFalse();
        // The name search finds the same patient with the same text.
        assertThat(demographicDao.searchDemographicByName("Smi", 100, 0, null, true))
                .extracting(Demographic::getDemographicNo).contains(smith);
    }

    @Test
    void shouldOrderSearchTiesByPatientId_forSoapNamesAttributesAndRestPages() {
        String lastName = uniquePrefix + "tie";
        for (Demographic patient : java.util.List.of(demo1, demo2, demo3)) {
            patient.setFirstName("Synthetic"); patient.setLastName(lastName); demographicDao.save(patient);
        }
        hibernateTemplate.flush();
        var expected = java.util.stream.Stream.of(demo1, demo2, demo3).map(Demographic::getDemographicNo).sorted().toList();
        assertThat(demographicDao.searchDemographicByNameString(lastName, 1, 1))
                .extracting(Demographic::getDemographicNo).containsExactly(expected.get(1));
        for (boolean byName : java.util.List.of(false, true)) {
            assertThat(demographicDao.findByAttributes(null, null, lastName, null, null, null, null, null, null, null, 1, 1, byName))
                    .extracting(Demographic::getDemographicNo).containsExactly(expected.get(1));
        }
        var request = new io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest();
        request.setMode(io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest.SEARCHMODE.Name);
        request.setKeyword(lastName); request.setActive(true); request.setOutOfDomain(true);
        request.setSortMode(io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest.SORTMODE.Name);
        assertThat(demographicDao.searchPatients(null, request, 1, 1))
                .extracting(io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchResult::getDemographicNo)
                .containsExactly(expected.get(1));
        assertThat(demographicDao.searchPatientCount(null, request)).isEqualTo(3);
    }

    @Test
    void shouldBindSoapNameSearchValues_forEveryFixedQueryVariant() {
        String family = uniquePrefix + "Family' OR 1=1 --";
        String given = uniquePrefix + "Given' OR 1=1 --";
        demo1.setLastName(family);
        demo1.setFirstName(given);
        demo2.setLastName(family);
        demo2.setAlias(given);
        demographicDao.save(demo1);
        demographicDao.save(demo2);
        hibernateTemplate.flush();
        var ids = java.util.stream.Stream.of(demo1, demo2).map(Demographic::getDemographicNo).sorted().toList();
        for (String search : List.of(family, family + ",", "," + given, family + "," + given)) {
            assertThat(demographicDao.searchDemographicByNameString(search, 0, 100))
                    .extracting(Demographic::getDemographicNo).containsExactlyElementsOf(ids);
            assertThat(demographicDao.searchDemographicByNameString(search, 1, 1))
                    .extracting(Demographic::getDemographicNo).containsExactly(ids.get(1));
        }
        // Empty filters preserve the established unfiltered, ID-ordered pagination contract.
        for (String search : java.util.Arrays.asList(null, "", " ", ",", ",,")) {
            assertThat(demographicDao.searchDemographicByNameString(search, 0, 1)).hasSize(1);
        }
    }

    @Test
    void shouldBindLabSearchTextAndBoundPages_whenSortContainsQuerySyntax() {
        String quotedName = uniquePrefix + "Alpha' OR 1=1 --";
        demo1.setLastName(quotedName);
        demo2.setLastName(uniquePrefix + "Zulu");
        demographicDao.save(demo1);
        demographicDao.save(demo2);
        hibernateTemplate.flush();

        String invalidSort = "last_name; DELETE FROM demographic";
        assertThat(demographicDao.findLabPatientChoices("search_name", uniquePrefix, invalidSort, 0, 1))
                .extracting(DemographicDao.LabPatientChoice::id).containsExactly(demo1.getDemographicNo().toString());
        assertThat(demographicDao.findLabPatientChoices("search_name", uniquePrefix, invalidSort, 1, 1))
                .extracting(DemographicDao.LabPatientChoice::id).containsExactly(demo2.getDemographicNo().toString());
        assertThat(demographicDao.findLabPatientChoices("search_name", quotedName, "last_name DESC", 0, 10))
                .extracting(DemographicDao.LabPatientChoice::id).containsExactly(demo1.getDemographicNo().toString());
        assertThat(demographicDao.findLabPatientChoices("search_name", "' OR 1=1 --", "last_name", 0, 10)).isEmpty();
        assertThatThrownBy(() -> demographicDao.findLabPatientChoices("search_name", uniquePrefix, "last_name", -1, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> demographicDao.findLabPatientChoices("search_name", uniquePrefix, "last_name", 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> demographicDao.findLabPatientChoices("search_name", uniquePrefix, "last_name", 0,
                DemographicDao.MAX_SEARCH_RESULT_SIZE + 1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRetainFirstNameFilter_whenLabSearchHasLeadingWhitespace() {
        demo1.setLastName(uniquePrefix);
        demo2.setLastName(uniquePrefix);
        demo2.setFirstName("Jane");
        demographicDao.save(demo1);
        demographicDao.save(demo2);
        hibernateTemplate.flush();

        assertThat(demographicDao.findLabPatientChoices("search_name", "    " + uniquePrefix + ",Jo", "last_name", 0, 10))
                .extracting(DemographicDao.LabPatientChoice::id).containsExactly(demo1.getDemographicNo().toString());
        assertThat(demographicDao.findLabPatientChoices("search_name", "    " + uniquePrefix + ",  ", "last_name", 0, 10))
                .extracting(DemographicDao.LabPatientChoice::id)
                .containsExactly(demo1.getDemographicNo().toString(), demo2.getDemographicNo().toString());
    }

    @Test
    void shouldKeepDisjointLabSearchPages_whenSelectedSortValuesTie() {
        for (Demographic demographic : List.of(demo1, demo2, demo3)) {
            demographic.setLastName(uniquePrefix);
            demographic.setFirstName("Same");
            demographicDao.save(demographic);
        }
        hibernateTemplate.flush();

        List<String> expected = java.util.stream.Stream.of(demo1, demo2, demo3)
                .map(Demographic::getDemographicNo).sorted().map(Object::toString).toList();
        for (String sort : List.of("last_name", "first_name DESC", "invalid sort")) {
            for (int offset = 0; offset < expected.size(); offset++) {
                assertThat(demographicDao.findLabPatientChoices("search_name", uniquePrefix, sort, offset, 1))
                        .extracting(DemographicDao.LabPatientChoice::id).containsExactly(expected.get(offset));
            }
        }
        assertThat(demographicDao.findLabPatientChoices("search_name", uniquePrefix, "demographic_no DESC", 0, 3))
                .extracting(DemographicDao.LabPatientChoice::id).containsExactlyElementsOf(expected.reversed());
    }

    /**
     * Creates and persists a {@link Demographic} with the given attributes and no roster status.
     *
     * <p>Delegates to {@link #createDemographicWithRoster(String, String, String, String, String, String)}
     * with a {@code null} roster status. All demographics are created with a fixed provider
     * number ("999998"), birth date (1980-01-15), and sex ("M").</p>
     *
     * @param firstName String the patient's first name
     * @param lastName String the patient's last name
     * @param hcType String the health card type / province code (e.g. "ON", "BC")
     * @param hin String the Health Insurance Number (must be unique per test run)
     * @param patientStatus String the patient status code ("AC" for active, "IN" for inactive)
     * @return Demographic the persisted demographic entity with a generated ID
     */
    private Demographic createDemographic(String firstName, String lastName,
                                          String hcType, String hin, String patientStatus) {
        return createDemographicWithRoster(firstName, lastName, hcType, hin, patientStatus, null);
    }

    /**
     * Creates and persists a {@link Demographic} with the given attributes including roster status.
     *
     * <p>Sets fixed defaults for fields not under test: provider number ("999998"),
     * birth date (1980-01-15), and sex ("M"). The roster status is only set if non-null,
     * allowing tests to distinguish between "no roster" and a specific roster value.</p>
     *
     * @param firstName String the patient's first name
     * @param lastName String the patient's last name
     * @param hcType String the health card type / province code (e.g. "ON", "BC")
     * @param hin String the Health Insurance Number (must be unique per test run)
     * @param patientStatus String the patient status code ("AC" for active, "IN" for inactive)
     * @param rosterStatus String the roster status code (e.g. "RO", "NR"), or {@code null} to leave unset
     * @return Demographic the persisted demographic entity with a generated ID
     */
    private Demographic createDemographicWithRoster(String firstName, String lastName,
                                                      String hcType, String hin, String patientStatus,
                                                      String rosterStatus) {
        Demographic demo = new Demographic();
        demo.setFirstName(firstName);
        demo.setLastName(lastName);
        demo.setPrefName(""); // The published MariaDB schema requires a non-null preferred name.
        demo.setHcType(hcType);
        demo.setHin(hin);
        demo.setPatientStatus(patientStatus);
        demo.setProviderNo("999998");
        demo.setYearOfBirth("1980");
        demo.setMonthOfBirth("01");
        demo.setDateOfBirth("15");
        demo.setSex("M");
        if (rosterStatus != null) {
            demo.setRosterStatus(rosterStatus);
        }
        demographicDao.save(demo);
        hibernateTemplate.flush();
        return demo;
    }

    /**
     * Persists a demographic extension row for the provided patient and flushes it for native-query visibility.
     *
     * @param demographicNo Integer the demographic number
     * @param key String the demographic extension key
     * @param value String the demographic extension value
     */
    private void createDemographicExt(Integer demographicNo, String key, String value) {
        demographicExtDao.saveDemographicExt(demographicNo, key, value);
        demographicExtDao.flush();
    }

    /**
     * Tests for basic CRUD operations on {@link Demographic} entities.
     *
     * <p>Validates create, read, and update operations through {@link DemographicDao},
     * including persistence of new records, retrieval by ID, update propagation,
     * and null handling for invalid IDs.</p>
     */
    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @Tag("read")
        @DisplayName("should retrieve demographic by valid ID")
        void shouldRetrieveDemographic_whenValidIdProvided() {
            // When
            Demographic found = demographicDao.getDemographicById(demo1.getDemographicNo());

            // Then
            assertThat(found).isNotNull();
            assertThat(found.getFirstName()).isEqualTo("John");
            assertThat(found.getLastName()).isEqualTo("Smith");
        }

        @Test
        @Tag("create")
        @DisplayName("should persist demographic with valid data")
        void shouldPersistDemographic_whenValidDataProvided() {
            // Given
            Demographic newDemo = new Demographic();
            newDemo.setFirstName("New");
            newDemo.setLastName("Patient");
            newDemo.setHcType("ON");
            newDemo.setHin(uniquePrefix + "9");
            newDemo.setPatientStatus("AC");
            newDemo.setProviderNo("999998");
            newDemo.setYearOfBirth("1990");
            newDemo.setMonthOfBirth("06");
            newDemo.setDateOfBirth("20");
            newDemo.setSex("F");

            // When
            demographicDao.save(newDemo);
            hibernateTemplate.flush();

            // Then
            assertThat(newDemo.getDemographicNo()).isNotNull();
            Demographic found = demographicDao.getDemographicById(newDemo.getDemographicNo());
            assertThat(found).isNotNull();
            assertThat(found.getFirstName()).isEqualTo("New");
        }

        @Test
        @Tag("update")
        @DisplayName("should update demographic with changes")
        void shouldUpdateDemographic_whenChangesProvided() {
            // Given
            Demographic existing = demographicDao.getDemographicById(demo1.getDemographicNo());
            assertThat(existing).isNotNull();

            // When
            existing.setPhone("555-1234");
            demographicDao.save(existing);

            // Then
            Demographic updated = demographicDao.getDemographicById(demo1.getDemographicNo());
            assertThat(updated.getPhone()).isEqualTo("555-1234");
        }

        @Test
        @Tag("read")
        @DisplayName("should return null for invalid ID")
        void shouldReturnNull_whenInvalidIdProvided() {
            // When
            Demographic found = demographicDao.getDemographicById(-999);

            // Then
            assertThat(found).isNull();
        }

        @Test
        @Tag("read")
        @DisplayName("should load and lock the patient row for a read-compare-write (issue #4225)")
        void shouldLoadThePatientRow_whenLockedForUpdate() {
            // When
            Demographic locked = demographicDao.findForUpdate(demo1.getDemographicNo());

            // Then
            assertThat(locked).isNotNull();
            assertThat(locked.getDemographicNo()).isEqualTo(demo1.getDemographicNo());
            assertThat(locked.getLastName()).isEqualTo("Smith");
            assertThat(demographicDao.findForUpdate(-999)).isNull();
            assertThat(demographicDao.findForUpdate(null)).isNull();
        }
    }

    /**
     * Tests for {@link DemographicDao#getClientsByHealthCard(String, String)}.
     *
     * <p>This method uses 2 positional HQL parameters (HIN and health card type)
     * to look up demographics by their provincial health insurance number.</p>
     */
    @Nested
    @DisplayName("getClientsByHealthCard (2 params: hin, hcType)")
    class GetClientsByHealthCard {

        @Test
        @Tag("query")
        @DisplayName("should find demographic when both HIN and HC type match")
        void shouldFind_whenBothHinAndTypeMatch() {
            // When
            List<Demographic> results = demographicDao.getClientsByHealthCard(uniquePrefix + "0", "ON");

            // Then
            assertThat(results)
                .hasSize(1)
                .extracting(Demographic::getDemographicNo)
                .containsExactly(demo1.getDemographicNo());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty when HIN doesn't match")
        void shouldReturnEmpty_whenHinDoesntMatch() {
            // When
            List<Demographic> results = demographicDao.getClientsByHealthCard("NONEXISTENT99999", "ON");

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty when HC type doesn't match")
        void shouldReturnEmpty_whenTypeDoesntMatch() {
            // When
            List<Demographic> results = demographicDao.getClientsByHealthCard(uniquePrefix + "0", "BC");

            // Then
            assertThat(results).isEmpty();
        }
    }

    /**
     * Tests for {@link DemographicDao#getDemographicWithLastFirstDOB(String, String, String, String, String)}.
     *
     * <p>This method accepts 2 or more parameters (last name, first name, and optional
     * date-of-birth components) to search for demographics using LIKE-based matching.</p>
     */
    @Nested
    @DisplayName("getDemographicWithLastFirstDOB (2+ params)")
    class GetDemographicWithLastFirstDOB {

        @Test
        @Tag("query")
        @DisplayName("should find demographics matching last name and first name")
        void shouldFind_whenLastAndFirstNameMatch() {
            // When
            List<Demographic> results = demographicDao.getDemographicWithLastFirstDOB(
                "Smith", "John", null, null, null);

            // Then
            assertThat(results)
                .extracting(Demographic::getDemographicNo)
                .contains(demo1.getDemographicNo());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty when names don't match")
        void shouldReturnEmpty_whenNamesDoNotMatch() {
            // When
            List<Demographic> results = demographicDao.getDemographicWithLastFirstDOB(
                "Nonexistent", "Nobody", null, null, null);

            // Then
            assertThat(results).isEmpty();
        }
    }

    /**
     * Tests for {@link DemographicDao#getDemographicByRosterStatus(String, String)}.
     *
     * <p>This method uses 2 positional HQL parameters (roster status and patient status)
     * to filter demographics by their enrollment/rostering state.</p>
     */
    @Nested
    @DisplayName("getDemographicByRosterStatus (2 params)")
    class GetDemographicByRosterStatus {

        @Test
        @Tag("query")
        @DisplayName("should filter by roster status and patient status")
        void shouldFilterByRosterAndPatientStatus() {
            // Given
            Demographic rostered = createDemographicWithRoster("Test", "Rostered", "ON", uniquePrefix + "R", "AC", "RO");
            Demographic notRostered = createDemographicWithRoster("Test", "NotRostered", "ON", uniquePrefix + "N", "AC", "NR");

            // When
            List<Demographic> results = demographicDao.getDemographicByRosterStatus("RO", "AC");

            // Then
            assertThat(results)
                .extracting(Demographic::getDemographicNo)
                .contains(rostered.getDemographicNo())
                .doesNotContain(notRostered.getDemographicNo());
        }
    }

    /**
     * Tests for general query operations on {@link DemographicDao}.
     *
     * <p>Covers aggregation ({@code getActiveDemographicCount}), pagination
     * ({@code getActiveDemographics}), provider-based filtering, HIN search,
     * name pattern search, and ID projection methods.</p>
     */
    @Nested
    @DisplayName("Query operations")
    class QueryOperations {

        @Test
        @Tag("aggregate")
        @DisplayName("should count active demographics")
        void shouldCountDemographics_byActiveStatus() {
            // When
            Long count = demographicDao.getActiveDemographicCount();

            // Then - At least 3 active (demo1, demo2, demo3)
            assertThat(count).isGreaterThanOrEqualTo(3L);
        }

        @Test
        @Tag("query")
        @DisplayName("should retrieve paginated results with offset and limit")
        void shouldRetrievePaginatedResults_withOffsetAndLimit() {
            // When
            List<Demographic> results = demographicDao.getActiveDemographics(0, 2);

            // Then
            assertThat(results).hasSize(2);
        }

        @Test
        @Tag("query")
        void shouldTraverseActivePatients_inUniqueIdentifierOrder() {
            List<Demographic> first = demographicDao.getActiveDemographics(0, 2);
            List<Demographic> next = demographicDao.getActiveDemographics(2, 2);
            java.util.List<Integer> identifiers = new java.util.ArrayList<>();
            first.forEach(d -> identifiers.add(d.getDemographicNo()));
            next.forEach(d -> identifiers.add(d.getDemographicNo()));
            assertThat(identifiers).doesNotHaveDuplicates().isSorted();
            assertThat(demographicDao.getActiveDemographicIds(0, 2))
                    .containsExactlyElementsOf(first.stream().map(Demographic::getDemographicNo).toList());
            assertThat(demographicDao.getActiveDemographicIds(2, 2))
                    .containsExactlyElementsOf(next.stream().map(Demographic::getDemographicNo).toList());
            assertThat(demographicDao.getActiveDemographics(0, 2)).extracting(Demographic::getDemographicNo)
                    .containsExactlyElementsOf(first.stream().map(Demographic::getDemographicNo).toList());
        }

        @Test
        @Tag("filter")
        @DisplayName("should filter demographic IDs by active status")
        void shouldFilterDemographicIds_byActiveStatus() {
            // When
            List<Integer> activeIds = demographicDao.getActiveDemographicIds();

            // Then
            assertThat(activeIds)
                .contains(demo1.getDemographicNo(), demo2.getDemographicNo(), demo3.getDemographicNo())
                .doesNotContain(demo4.getDemographicNo());
        }

        @Test
        @Tag("read")
        @DisplayName("should get demographics by provider")
        void shouldGetDemographics_byProvider() {
            // When
            List<Demographic> results = demographicDao.getDemographicByProvider("999998", true);

            // Then
            assertThat(results)
                .isNotEmpty()
                .allMatch(d -> d.getPatientStatus().equals("AC"));
        }

        @Test
        @Tag("query")
        @DisplayName("should handle provider queries with no matches")
        void shouldHandleProviderQueries_withNoMatches() {
            // When
            List<Demographic> results = demographicDao.getDemographicByProvider("NONEXISTENT_PROVIDER", true);

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @Tag("search")
        @DisplayName("should search demographics by HIN")
        void shouldSearchDemographics_byHin() {
            // When
            List<Demographic> results = demographicDao.searchByHealthCard(uniquePrefix + "0");

            // Then
            assertThat(results)
                .hasSize(1)
                .extracting(Demographic::getHin)
                .containsExactly(uniquePrefix + "0");
        }

        @Test
        @Tag("search")
        @DisplayName("should find both formatted and plain health cards without changing exact lookup")
        void shouldFindFormattedHealthCards_whenSearchingByNormalizedHin() {
            String hin = "AB" + uniquePrefix;
            demo1.setHin("AB-" + uniquePrefix.substring(0, 4) + " " + uniquePrefix.substring(4));
            demo2.setHin(hin);
            demo3.setHin(hin + "9");
            demographicDao.save(demo1);
            demographicDao.save(demo2);
            demographicDao.save(demo3);
            hibernateTemplate.flush();

            assertThat(demographicDao.searchByNormalizedHealthCard(hin))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactlyInAnyOrder(demo1.getDemographicNo(), demo2.getDemographicNo());
            assertThat(demographicDao.searchByHealthCard(hin))
                    .extracting(Demographic::getDemographicNo).containsExactly(demo2.getDemographicNo());
            demo1.setHin("Q/\u212A.z" + uniquePrefix);
            demographicDao.save(demo1);
            hibernateTemplate.flush();
            assertThat(demographicDao.searchByNormalizedHealthCard(hin))
                    .extracting(Demographic::getDemographicNo).containsExactly(demo2.getDemographicNo());
            for (String prefix : java.util.List.of("Qz", "QZ", "qz")) {
                assertThat(demographicDao.searchByNormalizedHealthCard(prefix + uniquePrefix))
                        .extracting(Demographic::getDemographicNo).containsExactly(demo1.getDemographicNo());
            }
            assertThat(demographicDao.searchByNormalizedHealthCard(null)).isEmpty();
            assertThat(demographicDao.searchByNormalizedHealthCard(" ")).isEmpty();
        }

        @Test
        @Tag("search")
        void shouldFindAllOntarioCandidates_whenStoredCardsIncludeSeparatorsOrVersionCodes() {
            demo1.setHin(uniquePrefix);
            demo1.setHcType(" Ontario ");
            demo2.setHin(uniquePrefix.substring(0, 4) + "-" + uniquePrefix.substring(4) + " AB");
            demo2.setHcType("on");
            demo3.setHin(uniquePrefix);
            demo3.setHcType("CA-BC");
            demo4.setHin(uniquePrefix);
            demo4.setHcType(" ca-on ");
            for (Demographic patient : List.of(demo1, demo2, demo3, demo4)) {
                demographicDao.save(patient);
            }
            hibernateTemplate.flush();

            assertThat(demographicDao.findOntarioHealthCardCandidates(uniquePrefix))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactlyInAnyOrder(demo1.getDemographicNo(), demo2.getDemographicNo(), demo4.getDemographicNo());
            assertThat(demographicDao.findOntarioHealthCardCandidates(null)).isEmpty();
            assertThat(demographicDao.findOntarioHealthCardCandidates("invalid")).isEmpty();
        }

        @Test
        @Tag("search")
        @DisplayName("should search demographics by name pattern")
        void shouldSearchDemographics_byNamePattern() {
            // When
            List<Demographic> results = demographicDao.getDemographicWithLastFirstDOB(
                "Smith", "", null, null, null);

            // Then
            assertThat(results)
                .isNotEmpty()
                .extracting(Demographic::getLastName)
                .allMatch(ln -> ln.trim().equals("Smith"));
        }

        @Test
        @Tag("read")
        @DisplayName("should project demographic IDs from database")
        void shouldProjectDemographicIds_fromDatabase() {
            // When
            List<Integer> ids = demographicDao.getDemographicIds();

            // Then
            assertThat(ids)
                .isNotEmpty()
                .contains(demo1.getDemographicNo(), demo2.getDemographicNo());
        }
    }

    /**
     * Tests for additional single-parameter (?1) query methods in {@link DemographicDao}.
     *
     * <p>These methods each use a single positional HQL parameter for filtering:
     * chart number lookup, year-of-birth filtering, health number search, exact name
     * matching, date-based additions, and active-after-date filtering.</p>
     */
    @Nested
    @DisplayName("Additional ?1 parameter queries")
    class AdditionalParameterQueries {

        @Test
        @Tag("query")
        @DisplayName("should find demographic by chart number")
        void shouldFindDemographic_byChartNo() {
            // Given -- assign a chart number post-creation to isolate this field
            demo1.setChartNo("CHT001");
            demographicDao.save(demo1);
            // Flush through Hibernate session since DemographicDao extends HibernateDaoSupport
            hibernateTemplate.flush();

            // When
            List<Demographic> results = demographicDao.getClientsByChartNo("CHT001");

            // Then
            assertThat(results)
                .hasSize(1)
                .extracting(Demographic::getDemographicNo)
                .containsExactly(demo1.getDemographicNo());
        }

        @Test
        @Tag("query")
        @DisplayName("should filter demographics by year of birth greater than threshold")
        void shouldFilterDemographics_byYearOfBirthGreaterThan() {
            // Given -- all setUp demographics have yearOfBirth "1980"; create one born in 2000
            // to verify the greater-than threshold filter excludes 1980 and includes 2000
            Demographic youngDemo = createDemographic("Young", "Person", "ON", uniquePrefix + "Y", "AC");
            youngDemo.setYearOfBirth("2000");
            demographicDao.save(youngDemo);
            hibernateTemplate.flush();

            // When
            List<Demographic> results = demographicDao.getDemographicWithGreaterThanYearOfBirth(1990);

            // Then
            assertThat(results)
                .extracting(Demographic::getDemographicNo)
                .contains(youngDemo.getDemographicNo())
                .doesNotContain(demo1.getDemographicNo());
        }

        @Test
        @Tag("query")
        @DisplayName("should find demographics by health number")
        void shouldFindDemographics_byHealthNum() {
            // When
            List<Demographic> results = demographicDao.getDemographicsByHealthNum(uniquePrefix + "0");

            // Then
            assertThat(results)
                .hasSize(1)
                .extracting(Demographic::getDemographicNo)
                .containsExactly(demo1.getDemographicNo());
        }

        @Test
        @Tag("query")
        @DisplayName("should find demographic by exact name match")
        void shouldFindDemographic_byExactNameMatch() {
            // When
            List<Demographic> results = demographicDao.getDemographicWithLastFirstDOBExact(
                "Smith", "John", null, null, null);

            // Then
            assertThat(results)
                .extracting(Demographic::getDemographicNo)
                .contains(demo1.getDemographicNo())
                .doesNotContain(demo2.getDemographicNo());  // John Doe should not match
        }

        @Test
        @Tag("query")
        @DisplayName("should return demographic IDs added since date")
        void shouldReturnDemographicIds_addedSinceDate() {
            // Given — demos were just created, so lastUpdateDate is recent
            Date pastDate = daysAgo(1);

            // When
            List<Integer> results = demographicDao.getDemographicIdsAddedSince(pastDate);

            // Then
            assertThat(results)
                .contains(demo1.getDemographicNo(), demo2.getDemographicNo());
        }

        @Test
        @Tag("query")
        @DisplayName("should return active demographics after date")
        void shouldReturnActiveDemographics_afterDate() {
            // Given — demos were just created with lastUpdateDate = now
            Date pastDate = daysAgo(1);

            // When
            List<Demographic> results = demographicDao.getActiveDemographicAfter(pastDate);

            // Then — demo4 is inactive (IN), should be excluded
            assertThat(results)
                .extracting(Demographic::getDemographicNo)
                .contains(demo1.getDemographicNo(), demo2.getDemographicNo(), demo3.getDemographicNo())
                .doesNotContain(demo4.getDemographicNo());
        }

        /**
         * Returns a {@link Date} representing the specified number of days before now.
         *
         * @param days int the number of days to subtract from the current date
         * @return Date the calculated past date
         */
        private Date daysAgo(int days) {
            Calendar cal = Calendar.getInstance();
            cal.add(Calendar.DAY_OF_MONTH, -days);
            return cal.getTime();
        }
    }

    /**
     * Regression tests for {@link DemographicDaoImpl#getOrderField(String, boolean)} native query allowlisting.
     *
     * <p>These tests pin the native-query branch to the same approved sort fields as the HQL branch so
     * future callers cannot inject arbitrary SQL into {@code ORDER BY} clauses.</p>
     */
    @Nested
    @DisplayName("Native order-by allowlist")
    @Tag("regression")
    class NativeOrderByAllowlist {

        @Test
        @Tag("query")
        @DisplayName("should return safe native default when order-by is unknown")
        void shouldReturnSafeNativeDefault_whenOrderByIsUnknown() {
            assertThat(demographicDaoImpl.getOrderField("last_name desc", true))
                .isEqualTo("de.last_name, de.first_name");
        }

        @Test
        @Tag("query")
        @DisplayName("should return composite native date-of-birth ordering")
        void shouldReturnCompositeNativeDateOfBirthOrdering_whenOrderByIsDob() {
            assertThat(demographicDaoImpl.getOrderField("dob", true))
                .isEqualTo("de.year_of_birth, de.month_of_birth, de.date_of_birth");
        }

        @Test
        @Tag("query")
        @DisplayName("should use safe default when native ext search receives non-whitelisted order-by")
        void shouldUseSafeDefault_whenNativeExtSearchReceivesNonWhitelistedOrderBy() {
            createDemographicExt(demo1.getDemographicNo(), DemographicExt.DemographicProperty.demo_cell.name(), "555-1111");
            createDemographicExt(demo2.getDemographicNo(), DemographicExt.DemographicProperty.demo_cell.name(), "555-2222");

            List<Demographic> results = demographicDao.searchDemographicByExtKeyAndValueLikeAndStatus(
                DemographicExt.DemographicProperty.demo_cell, "555", null, 10, 0, "last_name desc, de.hin",
                null, true);

            assertThat(results)
                .extracting(Demographic::getDemographicNo)
                .containsExactly(demo2.getDemographicNo(), demo1.getDemographicNo());
        }
    }

    /**
     * Tests for {@code findByCriterion(DemographicCriterion)} - multi-parameter search
     * with 7-8 positional HQL parameters depending on whether HIN is provided.
     *
     * <p>This is a critical method for Hibernate 6 migration because it uses
     * 7 parameters (?1-?7) without HIN and 8 parameters (?1-?8) with HIN.</p>
     */
    @Nested
    @DisplayName("findByCriterion (7-8 params: HQL positional)")
    class FindByCriterion {

        @Test
        @Tag("query")
        @DisplayName("should find demographic by criterion without HIN (7 params)")
        void shouldFindDemographic_byCriterionWithoutHin() {
            // Given - demo1: John Smith, ON, 1980-01-15, M, AC
            // Flush to ensure @BeforeEach data is written before the criterion query executes
            hibernateTemplate.flush();

            DemographicCriterion criterion = new DemographicCriterion(
                "", "Smith", "John", "1980", "01", "15", "M", "AC");

            // When
            List<Demographic> results = demographicDaoImpl.findByCriterion(criterion);

            // Then
            assertThat(results)
                .isNotEmpty()
                .extracting(Demographic::getDemographicNo)
                .contains(demo1.getDemographicNo());
        }

        @Test
        @Tag("query")
        @DisplayName("should find demographic by criterion with HIN (8 params)")
        void shouldFindDemographic_byCriterionWithHin() {
            // Given - demo1: John Smith, HIN=uniquePrefix+"0", 1980-01-15, M, AC
            // When HIN is non-empty, findByCriterion uses 8 positional params (?1-?8) instead of 7
            hibernateTemplate.flush();

            DemographicCriterion criterion = new DemographicCriterion(
                uniquePrefix + "0", "Smith", "John", "1980", "01", "15", "M", "AC");

            // When
            List<Demographic> results = demographicDaoImpl.findByCriterion(criterion);

            // Then
            assertThat(results)
                .hasSize(1)
                .extracting(Demographic::getDemographicNo)
                .containsExactly(demo1.getDemographicNo());
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty when criterion matches no demographic")
        void shouldReturnEmpty_whenCriterionMatchesNone() {
            // Given - no demographic with these exact details
            hibernateTemplate.flush();

            DemographicCriterion criterion = new DemographicCriterion(
                "", "Nonexistent", "Nobody", "2099", "12", "31", "F", "AC");

            // When
            List<Demographic> results = demographicDaoImpl.findByCriterion(criterion);

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty when HIN criterion does not match")
        void shouldReturnEmpty_whenHinCriterionDoesNotMatch() {
            // Given - valid name/DOB but wrong HIN
            hibernateTemplate.flush();

            DemographicCriterion criterion = new DemographicCriterion(
                "NONEXISTENT_HIN", "Smith", "John", "1980", "01", "15", "M", "AC");

            // When
            List<Demographic> results = demographicDaoImpl.findByCriterion(criterion);

            // Then
            assertThat(results).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should distinguish inactive from active demographics by status param")
        void shouldDistinguishDemographics_byStatusParam() {
            // Given - demo4 is inactive (IN)
            hibernateTemplate.flush();

            // Same demographic data but different patient status to verify the status parameter
            // correctly filters active vs inactive records
            DemographicCriterion activeCriterion = new DemographicCriterion(
                "", "Johnson", "Bob", "1980", "01", "15", "M", "AC");
            DemographicCriterion inactiveCriterion = new DemographicCriterion(
                "", "Johnson", "Bob", "1980", "01", "15", "M", "IN");

            // When
            List<Demographic> activeResults = demographicDaoImpl.findByCriterion(activeCriterion);
            List<Demographic> inactiveResults = demographicDaoImpl.findByCriterion(inactiveCriterion);

            // Then - only inactive criterion should match demo4
            assertThat(activeResults)
                .extracting(Demographic::getDemographicNo)
                .doesNotContain(demo4.getDemographicNo());
            assertThat(inactiveResults)
                .extracting(Demographic::getDemographicNo)
                .contains(demo4.getDemographicNo());
        }
    }

    /** Parameterised native INSERT for the demographic_merged fixture. */
    private static final String INSERT_DEMOGRAPHIC_MERGED = """
            INSERT INTO demographic_merged (demographic_no, merged_to, deleted)
            VALUES (:child, :parent, :deleted)""";

    /** Parameterised native INSERT for the program fixture. */
    private static final String INSERT_PROGRAM = """
            INSERT INTO program (id, name, type, facilityId)
            VALUES (:id, :name, :type, :fac)""";

    /**
     * Parameterised native INSERT for the admission fixture. Populates the
     * NOT NULL columns required by the Admission @Entity (admission_from_transfer,
     * discharge_from_transfer, program_id, provider_no) plus client_id and
     * admission_date that findByReportCriteria's SQL filters on.
     */
    private static final String INSERT_ADMISSION = """
            INSERT INTO admission
                (client_id, program_id, admission_date, provider_no,
                 admission_from_transfer, discharge_from_transfer)
            VALUES (:cid, :pid, :ad, :prv, FALSE, FALSE)""";

    /**
     * Regression tests for native-query result coercion on numeric columns.
     *
     * <p>The #1559 migration switched several native queries from the Hibernate
     * Session / {@code rs.getInt(...)} path (which performs implicit type conversion)
     * to {@code entityManager().createNativeQuery(...).getResultList()}, which returns
     * driver-dependent numeric boxed types (typically {@code Integer} on H2 but
     * {@code Long} or {@code BigInteger} on some MariaDB driver configurations).
     * Returning that raw list as a {@code List<Integer>} would cause
     * {@link ClassCastException} at caller unboxing time.</p>
     *
     * <p>{@code DemographicDaoImpl.getMergedDemographics} and {@code findByReportCriteria}
     * now iterate and coerce via {@code Number.intValue()} or
     * {@code Integer.parseInt((String) ...)} respectively. These tests pin that
     * coercion so future regressions surface even when the backing driver returns
     * a happy-path type.</p>
     */
    @Nested
    @DisplayName("Native-query numeric coercion")
    @Tag("regression")
    class NativeQueryNumericCoercion {

        @Test
        @Tag("query")
        @Tag("merge")
        @DisplayName("should return List<Integer> from getMergedDemographics with no CCE")
        void shouldReturnIntegerList_fromGetMergedDemographics() {
            // Given - mark demo2 and demo3 as merged into demo1, and demo4 as a
            // deleted merge. The INSERTs use named parameters (constant SQL).
            final int parentNo = demo1.getDemographicNo();
            hibernateTemplate.execute(session -> {
                session.createNativeQuery(INSERT_DEMOGRAPHIC_MERGED)
                    .setParameter("child", demo2.getDemographicNo())
                    .setParameter("parent", parentNo)
                    .setParameter("deleted", 0)
                    .executeUpdate();
                session.createNativeQuery(INSERT_DEMOGRAPHIC_MERGED)
                    .setParameter("child", demo3.getDemographicNo())
                    .setParameter("parent", parentNo)
                    .setParameter("deleted", 0)
                    .executeUpdate();
                session.createNativeQuery(INSERT_DEMOGRAPHIC_MERGED)
                    .setParameter("child", demo4.getDemographicNo())
                    .setParameter("parent", parentNo)
                    .setParameter("deleted", 1)
                    .executeUpdate();
                return null;
            });
            hibernateTemplate.flush();

            // When
            List<Integer> mergedIds = demographicDao.getMergedDemographics(parentNo);

            // Then - coercion must produce Integers (so the generic bound holds at
            // call sites) and the deleted=1 row must be filtered out.
            assertThat(mergedIds)
                .isNotEmpty()
                .allSatisfy(id -> assertThat(id).isInstanceOf(Integer.class))
                .containsExactlyInAnyOrder(demo2.getDemographicNo(), demo3.getDemographicNo())
                .doesNotContain(demo4.getDemographicNo());
        }
    }

    /**
     * Tests for the date-of-birth search grammar shared by the {@code searchDemographicByDOB*} overloads
     * (issue #3956): {@code YYYY}, {@code YYYY-MM}, {@code YYYY-MM-DD} and whole-segment {@code %}
     * wildcards.
     *
     * <p>Patients are born in 1874 so no other fixture row can land in a year-only search, and
     * results are narrowed to this run's HIN prefix before asserting.</p>
     */
    @Nested
    @DisplayName("searchDemographicByDOB partial and wildcard keywords")
    class SearchDemographicByDob {

        private Demographic march5;
        private Demographic march20;
        private Demographic november5;

        @BeforeEach
        void createPatients() {
            march5 = createBornOn("5", "1874", "03", "05");
            march20 = createBornOn("6", "1874", "03", "20");
            november5 = createBornOn("7", "1874", "11", "05");
        }

        private Demographic createBornOn(String hinSuffix, String year, String month, String day) {
            Demographic demo = createDemographic("Dob", "Search", "ON", uniquePrefix + hinSuffix, "AC");
            demo.setYearOfBirth(year);
            demo.setMonthOfBirth(month);
            demo.setDateOfBirth(day);
            demographicDao.save(demo);
            hibernateTemplate.flush();
            return demo;
        }

        private List<Integer> search(String keyword) {
            List<Demographic> results = demographicDao.searchDemographicByDOB(keyword, 100, 0, null, true);
            assertThat(results).as("DOB search never returns null").isNotNull();
            return results.stream()
                .filter(d -> d.getHin() != null && d.getHin().startsWith(uniquePrefix))
                .map(Demographic::getDemographicNo)
                .toList();
        }

        @Test
        @Tag("search")
        @DisplayName("should match an exact full date")
        void shouldReturnOnePatient_forFullDate() {
            assertThat(search("1874-03-05")).containsExactly(march5.getDemographicNo());
        }

        @Test
        @Tag("search")
        @DisplayName("should match a year-only search")
        void shouldReturnWholeYear_forYearOnly() {
            assertThat(search("1874")).containsExactlyInAnyOrder(
                march5.getDemographicNo(), march20.getDemographicNo(), november5.getDemographicNo());
        }

        @Test
        @Tag("search")
        @DisplayName("should match a year-month search")
        void shouldReturnMonth_forYearMonth() {
            assertThat(search("1874-03")).containsExactlyInAnyOrder(
                march5.getDemographicNo(), march20.getDemographicNo());
        }

        @Test
        @Tag("search")
        @DisplayName("should treat % as a whole-segment wildcard")
        void shouldMatchAnyMonth_withWildcardMonth() {
            assertThat(search("1874-%-05")).containsExactlyInAnyOrder(
                march5.getDemographicNo(), november5.getDemographicNo());
            assertThat(search("%-03-05")).containsExactly(march5.getDemographicNo());
        }

        @Test
        @Tag("search")
        @DisplayName("should zero-pad one-digit month and day")
        void shouldMatchStoredPadding_withOneDigitParts() {
            assertThat(search("1874-3-5")).containsExactly(march5.getDemographicNo());
        }

        @Test
        @Tag("search")
        @DisplayName("should return an empty list for a keyword outside the grammar")
        void shouldReturnEmptyList_forInvalidKeyword() {
            assertThat(search("187")).isEmpty();
            assertThat(search("%")).isEmpty();
            assertThat(search("1874_03_05")).isEmpty();
            assertThat(demographicDao.searchMergedDemographicByDOB("187", 100, 0, null, true)).isEmpty();
        }

        @Test
        @Tag("search")
        @DisplayName("should find merged patients by partial and wildcard DOB")
        void shouldMatchMergedPatient_forPartialDate() {
            // headRecord is a read-only formula derived from the merge relation.
            DemographicMerged merge = new DemographicMerged();
            merge.setDemographicNo(march5.getDemographicNo());
            merge.setMergedTo(march20.getDemographicNo());
            merge.setDeleted(0);
            demographicMergedDao.persist(merge);
            hibernateTemplate.flush();
            for (String keyword : List.of("1874", "1874-03", "1874-%-05")) {
                assertThat(demographicDao.searchMergedDemographicByDOB(keyword, 100, 0, null, true))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactly(march5.getDemographicNo());
            }
        }

        private DemographicSearchRequest restRequest(String keyword) {
            DemographicSearchRequest request = new DemographicSearchRequest();
            request.setMode(DemographicSearchRequest.SEARCHMODE.DOB);
            request.setKeyword(keyword);
            request.setActive(true);
            request.setOutOfDomain(true);
            return request;
        }

        private void assertRestSearch(String keyword, Demographic... expected) {
            DemographicSearchRequest request = restRequest(keyword);
            assertThat(demographicDao.searchPatientCount(null, request)).isEqualTo(expected.length);
            assertThat(demographicDao.searchPatients(null, request, 0, 100))
                .extracting(DemographicSearchResult::getDemographicNo)
                .containsExactlyInAnyOrder(java.util.Arrays.stream(expected)
                    .map(Demographic::getDemographicNo).toArray(Integer[]::new));
        }

        @Test
        @Tag("search")
        @DisplayName("should apply partial and wildcard DOB grammar to REST count and results")
        void shouldMatchRestCountAndRows_forDobKeywords() {
            assertRestSearch("1874", march5, march20, november5);
            assertRestSearch("1874-03", march5, march20);
            assertRestSearch("1874-03-05", march5);
            assertRestSearch("1874-3-5", march5);
            assertRestSearch("1874-%-05", march5, november5);
            assertRestSearch("%-03-05", march5);
            assertRestSearch("1874-", march5, march20, november5);
        }

        @Test
        @Tag("search")
        @DisplayName("should return no REST DOB matches for invalid or missing keywords")
        void shouldReturnNoRestMatches_forInvalidDobKeywords() {
            for (String keyword : new String[] {null, "", "187", "%", "1874-13", "1874-03-32", "1874_03_05", "1874-03-05' OR '1'='1"}) {
                assertRestSearch(keyword);
            }
        }

        @Test
        @Tag("search")
        @DisplayName("should redact patient search terms and DOB components in debug logs")
        void shouldRedactSearchParameters_inDebugLogs() {
            try (LogCapture capture = LogCapture.forLogger(DemographicDaoImpl.class)) {
                demographicDao.searchPatientCount(null, restRequest("1874-03-05"));
                DemographicSearchRequest names = restRequest("SyntheticSurname,SyntheticGivenName");
                names.setMode(DemographicSearchRequest.SEARCHMODE.Name);
                demographicDao.searchPatientCount(null, names);
                assertThat(capture.messages()).contains(
                    "query param: year=[REDACTED]", "query param: month=[REDACTED]",
                    "query param: keyword=[REDACTED]", "query param: extraKeyword=[REDACTED]");
                assertThat(String.join("\n", capture.messages()))
                    .doesNotContain("1874", "SyntheticSurname", "SyntheticGivenName");
            }
        }

        @Test
        @Tag("search")
        @DisplayName("should preserve active status and pagination in REST DOB searches")
        void shouldPreserveRestFilters_forDobKeywords() {
            november5.setPatientStatus("IN");
            demographicDao.save(november5);
            hibernateTemplate.flush();
            assertRestSearch("1874", march5, march20);
            DemographicSearchRequest request = restRequest("1874");
            request.setActive(false);
            assertThat(demographicDao.searchPatientCount(null, request)).isEqualTo(1);
            assertThat(demographicDao.searchPatients(null, request, 0, 100))
                .extracting(DemographicSearchResult::getDemographicNo)
                .containsExactly(november5.getDemographicNo());
            request.setActive(true);
            request.setSortMode(DemographicSearchRequest.SORTMODE.DOB);
            assertThat(demographicDao.searchPatients(null, request, 1, 1))
                .extracting(DemographicSearchResult::getDemographicNo)
                .containsExactly(march20.getDemographicNo());
        }

        @Test
        @Tag("search")
        @DisplayName("should apply the grammar to the status-filtered overloads")
        void shouldHonourStatusFilter_forPartialDate() {
            List<Demographic> active = demographicDao.searchDemographicByDOBAndStatus(
                "1874-03", List.of("AC"), 100, 0, null, true);
            assertThat(active)
                .extracting(Demographic::getDemographicNo)
                .contains(march5.getDemographicNo(), march20.getDemographicNo())
                .doesNotContain(november5.getDemographicNo());
        }
    }
    @Nested
    @DisplayName("Merge search privacy boundaries and pagination")
    class MergeSearchBoundaries {
        private Demographic first;
        private Demographic second;

        @BeforeEach
        void prepareMergeCandidates() {
            first = createDemographic("Zulu", uniquePrefix, "ON", uniquePrefix + "A", "AC");
            second = createDemographic("Alpha", uniquePrefix, "ON", uniquePrefix + "B", "AC");
            first.setYearOfBirth("1882");
            first.setMonthOfBirth("01");
            first.setDateOfBirth("01");
            second.setYearOfBirth("1881");
            second.setMonthOfBirth("12");
            second.setDateOfBirth("31");
            for (Demographic demo : List.of(first, second)) {
                demo.setPhone(uniquePrefix);
                demo.setAddress(uniquePrefix + " Test Street");
                demographicDao.save(demo);
                DemographicMerged merge = new DemographicMerged();
                merge.setDemographicNo(demo.getDemographicNo());
                merge.setMergedTo(demo1.getDemographicNo());
                merge.setDeleted(0);
                demographicMergedDao.persist(merge);
            }
            hibernateTemplate.flush();
            hibernateTemplate.execute(session -> {
                if (session.find(io.github.carlos_emr.carlos.commn.model.Provider.class, "999998") == null) {
                    var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
                    provider.setProviderNo("999998");
                    provider.setFirstName("Test");
                    provider.setLastName("MergeSearch");
                    provider.setProviderType("doctor");
                    provider.setSex("M");
                    provider.setSpecialty("");
                    provider.setSignedConfidentiality(new Date());
                    provider.setStatus("1");
                    session.persist(provider);
                    session.flush();
                }

                session.createNativeQuery(INSERT_PROGRAM).setParameter("id", 99002)
                        .setParameter("name", "MergeSearchTest").setParameter("type", "Service")
                        .setParameter("fac", 1).executeUpdate();
                session.createNativeQuery("INSERT INTO program_provider (program_id,provider_no) VALUES (99002,'999998')")
                        .executeUpdate();
                session.createNativeQuery(INSERT_ADMISSION).setParameter("cid", first.getDemographicNo())
                        .setParameter("pid", 99002).setParameter("ad", new java.sql.Timestamp(System.currentTimeMillis()))
                        .setParameter("prv", "999998").executeUpdate();
                return null;
            });
        }

        @Test
        void shouldDistinguishFormattedPhoneFragmentsFromUnrelatedText() {
            String prefix = uniquePrefix.substring(0, 3);
            String term = "(" + prefix + ") " + uniquePrefix.substring(3, 6) + "-" + uniquePrefix.substring(6);
            var formatted = new DemographicMergeSearch("search_phone", term, "last_name", 0, 10, false);
            assertThat(demographicDao.searchForMerge(formatted, "999998", false))
                    .extracting(Demographic::getDemographicNo).containsExactly(first.getDemographicNo());
            var note = new DemographicMergeSearch("search_phone", "room " + prefix, "last_name", 0, 10, false);
            assertThat(demographicDao.searchForMerge(note, "999998", false)).isEmpty();
        }

        @Test
        @DisplayName("should enforce the provider domain for every legacy merged search")
        void shouldRestrictMergedPatients_whenOutsideDomainIsDisabled() {
            List<java.util.function.BiFunction<String, Boolean, List<Demographic>>> searches = List.of(
                    (provider, outside) -> demographicDao.searchMergedDemographicByName(uniquePrefix, 100, 0, provider, outside),
                    (provider, outside) -> demographicDao.searchMergedDemographicByDOB("%-01-01", 100, 0, provider, outside),
                    (provider, outside) -> demographicDao.searchMergedDemographicByPhone(uniquePrefix, 100, 0, provider, outside),
                    (provider, outside) -> demographicDao.searchMergedDemographicByHIN(uniquePrefix, 100, 0, provider, outside),
                    (provider, outside) -> demographicDao.searchMergedDemographicByAddress(uniquePrefix, 100, 0, provider, outside));
            for (var search : searches) {
                assertThat(search.apply("999998", false)).extracting(Demographic::getDemographicNo)
                        .containsExactly(first.getDemographicNo());
                assertThat(search.apply("999997", false)).isEmpty();
                assertThat(search.apply("999997", true)).extracting(Demographic::getDemographicNo)
                        .contains(first.getDemographicNo());
            }
        }

        @Test
        @DisplayName("should bind every merge search mode and filter the provider domain")
        void shouldFindOnlyMatchingPatients_whenSearchingEachMode() {
            var terms = java.util.Map.of("search_name", uniquePrefix + ",Zulu",
                    "search_dob", "1882-1-1", "search_phone", uniquePrefix,
                    "search_hin", first.getHin(), "search_address", uniquePrefix);
            for (boolean merged : List.of(false, true)) {
                terms.forEach((mode, term) -> {
                    var page = new DemographicMergeSearch(mode, term, "last_name", 0, 10, merged);
                    assertThat(demographicDao.searchForMerge(page, "999998", false))
                            .extracting(Demographic::getDemographicNo).containsExactly(first.getDemographicNo());
                    assertThat(demographicDao.searchForMerge(page, "999997", false)).isEmpty();
                    assertThat(demographicDao.searchForMerge(page, "999997", true))
                            .extracting(Demographic::getDemographicNo).contains(first.getDemographicNo());
                });
            }
            assertThat(demographicDao.searchForMerge(new DemographicMergeSearch(
                    "search_dob", "invalid", "last_name", 0, 10, true), "999998", true)).isEmpty();
        }

        @Test
        @DisplayName("should bind injection-shaped keywords and provider identifiers as data")
        void shouldTreatQuerySyntaxAsData_whenSearchingForMerge() {
            String hostile = "' OR 1=1 --";
            for (String mode : List.of("search_name", "search_dob", "search_phone", "search_hin", "search_address")) {
                for (boolean merged : List.of(false, true)) {
                    var search = new DemographicMergeSearch(mode, hostile, "last_name", 0, 10, merged);
                    assertThat(demographicDao.searchForMerge(search, "999998", true)).as(mode).isEmpty();
                    assertThat(demographicDao.searchForMerge(search, "999998", false)).as(mode).isEmpty();
                }
            }
            var search = new DemographicMergeSearch("search_name", uniquePrefix, "last_name", 0, 10, false);
            assertThat(demographicDao.searchForMerge(search, hostile, false)).isEmpty();
            first.setLastName(hostile);
            demographicDao.save(first);
            hibernateTemplate.flush();
            var literal = new DemographicMergeSearch("search_name", hostile, "last_name", 0, 10, false);
            assertThat(demographicDao.searchForMerge(literal, "999998", false))
                    .extracting(Demographic::getDemographicNo).containsExactly(first.getDemographicNo());
        }

        @Test
        @DisplayName("should sort the full merged result before limiting the page")
        void shouldSortBeforePagination_whenSearchingMergedRecords() {
            var page = new DemographicMergeSearch("search_name", uniquePrefix, "first_name", 0, 1, true);
            assertThat(demographicDao.searchForMerge(page, "999998", true))
                    .extracting(Demographic::getDemographicNo).containsExactly(second.getDemographicNo());
            var next = new DemographicMergeSearch("search_name", uniquePrefix, "first_name", 1, 1, true);
            assertThat(demographicDao.searchForMerge(next, "999998", true))
                    .extracting(Demographic::getDemographicNo).containsExactly(first.getDemographicNo());
            assertThat(demographicDao.searchForMerge(page, "999998", false))
                    .extracting(Demographic::getDemographicNo).containsExactly(first.getDemographicNo());
            assertThat(demographicDao.searchForMerge(next, "999998", false)).isEmpty();
            assertThat(demographicDao.searchForMerge(page, null, false)).isEmpty();
        }

        @Test
        @DisplayName("should sort date of birth by year month and day before limiting results")
        void shouldUseCompleteBirthDate_whenSortingSearchResults() {
            var page = new DemographicMergeSearch("search_name", uniquePrefix, "date_of_birth", 0, 1, true);
            assertThat(demographicDao.searchForMerge(page, "999998", true))
                    .extracting(Demographic::getDemographicNo).containsExactly(second.getDemographicNo());
            // first and second are merged records; ignoreMerged=true excludes them (#6912 BUG-D03-05)
            assertThat(demographicDao.searchDemographicByName(uniquePrefix, 1, 0, "dob", null, true)).isEmpty();
            assertThat(demographicDao.searchDemographicByNameAndStatus(
                    uniquePrefix, null, 1, 0, "dob", null, true, false, false))
                    .extracting(Demographic::getDemographicNo).containsExactly(second.getDemographicNo());
        }

        @Test
        @DisplayName("should deduplicate phone and cell matches before pagination and apply the domain")
        void shouldReturnDistinctPhoneMatches_whenPhoneAndCellBothMatch() {
            createDemographicExt(first.getDemographicNo(), "demo_cell", uniquePrefix);
            var page = new DemographicMergeSearch("search_phone", uniquePrefix, "demographic_no", 0, 1, false);
            assertThat(demographicDao.searchForMerge(page, "999998", false))
                    .extracting(Demographic::getDemographicNo).containsExactly(first.getDemographicNo());
            assertThat(demographicDao.searchForMerge(new DemographicMergeSearch(
                    "search_phone", uniquePrefix, "demographic_no", 1, 1, false), "999998", false)).isEmpty();
            // first is a merged record; ignoreMerged=true excludes it while ignoreMerged=false respects domain
            assertThat(demographicDao.searchDemographicByExtKeyAndValueLike(
                    DemographicExt.DemographicProperty.demo_cell, uniquePrefix, 10, 0, null, "999998", false))
                    .isEmpty();
            assertThat(demographicDao.searchDemographicByExtKeyAndValueLikeAndStatus(
                    DemographicExt.DemographicProperty.demo_cell, uniquePrefix, null, 10, 0, null, "999998",
                    false, false, false))
                    .extracting(Demographic::getDemographicNo).containsExactly(first.getDemographicNo());
        }
    }

    @Nested
    @Tag("search")
    @DisplayName("Current patient search ordering and pagination")
    class PatientListPages {
        private Demographic first;
        private Demographic second;
        private Demographic inactive;

        @BeforeEach
        void preparePatients() {
            first = createDemographic("Same", uniquePrefix, "ON", uniquePrefix + "P1", "AC");
            second = createDemographic("Same", uniquePrefix, "ON", uniquePrefix + "P2", "AC");
            inactive = createDemographic("Zulu", uniquePrefix, "ON", uniquePrefix + "P3", "IN");
            for (Demographic row : List.of(first, second, inactive)) {
                row.setAddress(uniquePrefix);
                row.setPhone(uniquePrefix);
                row.setPhone2(uniquePrefix);
                row.setChartNo(uniquePrefix);
                demographicDao.save(row);
            }
            createDemographicExt(first.getDemographicNo(), "demo_cell", uniquePrefix);
            hibernateTemplate.flush();
        }

        private List<Demographic> search(String mode, String keyword, List<String> statuses,
                                        boolean exclude, int offset, int limit) {
            return demographicDao.searchForPatientList(new DemographicListSearch(mode, keyword,
                    "last_name", statuses, exclude, offset, limit), null, true);
        }

        @Test
        void shouldFetchLookaheadWithStableTies_whenPagingExactMultiples() {
            var page = search("search_name", uniquePrefix, List.of("AC"), false, 0, 1);
            assertThat(page).extracting(Demographic::getDemographicNo)
                    .containsExactly(first.getDemographicNo(), second.getDemographicNo());
            assertThat(search("search_name", uniquePrefix, List.of("AC"), false, 1, 1))
                    .extracting(Demographic::getDemographicNo).containsExactly(second.getDemographicNo());
            assertThat(search("search_name", uniquePrefix, List.of("AC"), false, 2, 1)).isEmpty();
        }

        @Test
        void shouldExcludeMergedRowsBeforePaging_whenFirstMatchWasMergedAway() {
            DemographicMerged merge = new DemographicMerged();
            merge.setDemographicNo(first.getDemographicNo());
            merge.setMergedTo(second.getDemographicNo());
            merge.setDeleted(0);
            demographicMergedDao.persist(merge);
            demographicMergedDao.flush();
            assertThat(search("search_address", uniquePrefix, null, false, 0, 1))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactly(second.getDemographicNo(), inactive.getDemographicNo());
            merge.setDeleted(1);
            demographicMergedDao.merge(merge);
            demographicMergedDao.flush();
            assertThat(search("search_address", uniquePrefix, null, false, 0, 1))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactly(first.getDemographicNo(), second.getDemographicNo());
        }

        @Test
        void shouldReturnEachPatientOnce_whenPhoneMatchesSeveralFields() {
            assertThat(search("search_phone", uniquePrefix, null, false, 0, 10))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactly(first.getDemographicNo(), second.getDemographicNo(), inactive.getDemographicNo());
        }

        @Test
        void shouldIgnoreIncidentalDigits_whenPatientListPhoneQueryIsFreeText() {
            first.setPhone("416-555-0176");
            demographicDao.save(first);
            hibernateTemplate.flush();

            assertThat(search("search_phone", "555-0176", null, false, 0, 10))
                    .extracting(Demographic::getDemographicNo).contains(first.getDemographicNo());
            assertThat(search("search_phone", "room 555-0176", null, false, 0, 10)).isEmpty();
        }

        @Test
        void shouldMatchLegacyAndCanonicalNumbers_whenSearchingByDisplayedPhone() {
            first.setPhone("416-555-0100");
            second.setPhone("416-555-0100");
            demographicDao.save(first);
            demographicDao.save(second);
            patientEntityManager.flush();
            patientEntityManager.createNativeQuery("UPDATE demographic SET phone=:phone WHERE demographic_no=:id")
                    .setParameter("phone", "(416) 555-0100")
                    .setParameter("id", first.getDemographicNo()).executeUpdate();
            patientEntityManager.clear();
            assertThat(search("search_phone", "416-555-0100", null, false, 0, 10))
                    .extracting(Demographic::getDemographicNo)
                    .contains(first.getDemographicNo(), second.getDemographicNo());
            assertThat(search("search_phone", "unknown", null, false, 0, 10)).isEmpty();
            assertThat(demographicDao.searchDemographicByPhoneAndStatus("416-555-0100", null, 10, 0,
                    null, null, true, false, false)).extracting(Demographic::getDemographicNo)
                    .contains(first.getDemographicNo(), second.getDemographicNo());
            assertThat(demographicDao.findLabPatientChoices("search_phone", "416-555", "last_name", 0, 10))
                    .extracting(DemographicDao.LabPatientChoice::id)
                    .contains(first.getDemographicNo().toString(), second.getDemographicNo().toString());
            assertThat(demographicDao.findLabPatientChoices("search_phone", "555-0100", "last_name", 0, 10))
                    .extracting(DemographicDao.LabPatientChoice::id)
                    .doesNotContain(first.getDemographicNo().toString(), second.getDemographicNo().toString());
        }

        @Test
        void shouldFindCellOnlyMatch_throughThePublicAutocompleteLookup() {
            var extra = new DemographicExt("999998", second.getDemographicNo(), "demo_cell", "+14165550101");
            patientEntityManager.persist(extra);
            patientEntityManager.flush();
            assertThat(demographicDao.searchDemographicByPhone("416-555-0101", 10, 0, null, true))
                    .extracting(Demographic::getDemographicNo).contains(second.getDemographicNo());
        }

        @Test
        void shouldFindMatchingLegacyAndCanonicalNumbers_inCombinedAndExactLookups() {
            first.setPhone("416-555-0176");
            demographicDao.save(first);
            patientEntityManager.flush();
            patientEntityManager.createNativeQuery("UPDATE demographic SET phone=:phone WHERE demographic_no=:id")
                    .setParameter("phone", "(416) 555-0177")
                    .setParameter("id", second.getDemographicNo()).executeUpdate();
            patientEntityManager.clear();

            assertThat(demographicDao.findByPhone("416-555-017", "0", 20))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactlyInAnyOrder(first.getDemographicNo(), second.getDemographicNo());
            assertThat(demographicDao.getDemographicByNamePhoneEmail("", "", "416-555-0176", "", "")
                    .getDemographicNo()).isEqualTo(first.getDemographicNo());
            assertThat(demographicDao.getDemographicByNamePhoneEmail("", "", "+14165550177", "", "")
                    .getDemographicNo()).isEqualTo(second.getDemographicNo());
            assertThat(demographicDao.getDemographicByNamePhoneEmail("", "", "416-555-017", "", "")).isNull();
        }

        @Test
        void shouldRequireTheRequestedExtension_whenSeveralChartsShareABase() {
            first.setPhone("+14165550176;ext=022");
            second.setPhone("+14165550176");
            first.setPhone2("+14165550177");
            second.setPhone2("+14165550177;ext=12");
            demographicDao.save(first);
            demographicDao.save(second);
            createDemographicExt(first.getDemographicNo(), "wPhoneExt", "32");
            createDemographicExt(second.getDemographicNo(), "hPhoneExt", "22");
            patientEntityManager.flush();
            patientEntityManager.clear();
            for (String input : List.of("+14165550176;ext=022", "(416) 555-0176 ext.    022")) {
                assertThat(demographicDao.getDemographicByNamePhoneEmail(null, null, input, null, null)
                        .getDemographicNo()).isEqualTo(first.getDemographicNo());
            }
            assertThat(demographicDao.getDemographicByNamePhoneEmail("", "", "4165550176x22", "", null)
                    .getDemographicNo()).isEqualTo(second.getDemographicNo());
            assertThat(demographicDao.getDemographicByNamePhoneEmail("", "", "", "4165550177 x32", "")
                    .getDemographicNo()).isEqualTo(first.getDemographicNo());
            assertThat(demographicDao.getDemographicByNamePhoneEmail("", "", "4165550176 x2", "", "")).isNull();
            assertThat(demographicDao.getDemographicByNamePhoneEmail("", "", "41655501760", "", "")).isNull();
            assertThat(demographicDao.getDemographicByNamePhoneEmail(null, null, "4165550176", null, null)).isNotNull();
            assertThat(demographicDao.findByPhone("%", "0", 20)).isEmpty();
        }

        @Test
        void shouldFindACompleteCanadianServiceNumber_withOrWithoutCountryPrefix() {
            first.setPhone("310-0123");
            demographicDao.save(first);
            patientEntityManager.flush();
            for (String input : List.of("3100123", "13100123", "+13100123")) {
                assertThat(demographicDao.getDemographicByNamePhoneEmail(null, null, input, null, null)
                        .getDemographicNo()).isEqualTo(first.getDemographicNo());
            }
            assertThat(demographicDao.getDemographicByNamePhoneEmail(null, null, "100123", null, null)).isNull();
        }

        @Test
        void shouldMatchRestPhoneCountsAndPages_forDisplayedAndCanonicalTerms() {
            first.setPhone("416-555-0176");
            demographicDao.save(first);
            patientEntityManager.flush();
            var request = new io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest();
            request.setMode(io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest.SEARCHMODE.Phone);
            request.setOutOfDomain(true);
            request.setActive(true);
            for (String input : List.of("416-555-0176", "+14165550176")) {
                request.setKeyword(input);
                int found = demographicDao.searchPatientCount(null, request);
                assertThat(found).isEqualTo(1);
                assertThat(demographicDao.searchPatients(null, request, 0, 100)).hasSize(found);
                assertThat(demographicDao.searchPatients(null, request, 0, 100).get(0).getPhone())
                        .isEqualTo("416-555-0176");
            }
        }

        @Test
        void shouldRejectNonPhoneTextWithDigits_whenSearchingByPhone() {
            first.setPhone("416-555-0123");
            second.setPhone("416-555-0124");
            demographicDao.save(first);
            demographicDao.save(second);
            DemographicMerged merge = new DemographicMerged();
            merge.setDemographicNo(second.getDemographicNo());
            merge.setMergedTo(first.getDemographicNo());
            merge.setDeleted(0);
            demographicMergedDao.persist(merge);
            createDemographicExt(first.getDemographicNo(), "demo_cell", "+14165550123");
            demographicMergedDao.flush();
            patientEntityManager.flush();

            var restRequest = new io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest();
            restRequest.setMode(io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest.SEARCHMODE.Phone);
            restRequest.setOutOfDomain(true);
            restRequest.setActive(true);
            restRequest.setKeyword("416-555-0123");
            assertThat(demographicDao.searchPatientCount(null, restRequest)).isEqualTo(1);
            assertThat(demographicDao.searchPatients(null, restRequest, 0, 100)).hasSize(1);

            restRequest.setKeyword("Room 555-0123");
            assertThat(demographicDao.searchPatientCount(null, restRequest)).isZero();
            assertThat(demographicDao.searchPatients(null, restRequest, 0, 100)).isEmpty();

            assertThat(demographicDao.findLabPatientChoices("search_phone", "416-555-0123", "last_name", 0, 10))
                    .extracting(DemographicDao.LabPatientChoice::id).contains(first.getDemographicNo().toString());
            assertThat(demographicDao.findLabPatientChoices("search_phone", "Room 555-0123", "last_name", 0, 10))
                    .isEmpty();

            assertThat(demographicDao.searchDemographicByPhoneAndStatus("416-555-0123", null, 10, 0,
                    null, null, true, false, false))
                    .extracting(Demographic::getDemographicNo).contains(first.getDemographicNo());
            assertThat(demographicDao.searchDemographicByPhoneAndStatus("Room 555-0123", null, 10, 0,
                    null, null, true, false, false)).isEmpty();

            assertThat(demographicDao.searchMergedDemographicByPhone("416-555-0124", 10, 0, null, true))
                    .extracting(Demographic::getDemographicNo).contains(second.getDemographicNo());
            assertThat(demographicDao.searchMergedDemographicByPhone("Room 555-0124", 10, 0, null, true)).isEmpty();

            assertThat(demographicDao.findByPhone("416-555-0123", "0", 10))
                    .extracting(Demographic::getDemographicNo).contains(first.getDemographicNo());
            assertThat(demographicDao.findByPhone("Room 555-0123", "0", 10)).isEmpty();

            assertThat(demographicDao.searchDemographicByExtKeyAndValueLikeAndStatus(
                    DemographicExt.DemographicProperty.demo_cell, "416-555-0123", null, 10, 0,
                    null, null, true, false, false))
                    .extracting(Demographic::getDemographicNo).contains(first.getDemographicNo());
            assertThat(demographicDao.searchDemographicByExtKeyAndValueLikeAndStatus(
                    DemographicExt.DemographicProperty.demo_cell, "Room 555-0123", null, 10, 0,
                    null, null, true, false, false)).isEmpty();
        }

        @Test
        void shouldFindStoredInternationalNumbers_whenTheSearchSpellingHasATrunkMarker() {
            first.setPhone("+442079460100");
            demographicDao.save(first);
            patientEntityManager.flush();
            for (String typed : List.of("+44 (0) 20 7946 0100", "011 44 (0) 20 7946 0100",
                    "0044 20 7946 0100 ext. 22")) {
                assertThat(search("search_phone", typed, null, false, 0, 10))
                        .extracting(Demographic::getDemographicNo).contains(first.getDemographicNo());
                assertThat(demographicDao.findLabPatientChoices("search_phone", typed, "last_name", 0, 10))
                        .extracting(DemographicDao.LabPatientChoice::id).contains(first.getDemographicNo().toString());
            }
        }

        @Test
        void shouldIncludeUnknownStatus_whenAllStatusSearchMatchesOnlyMobile() {
            first.setPhone("different");
            first.setPhone2("different");
            demographicDao.save(first);
            patientEntityManager.flush();
            // The mapped getter normalizes null to an empty string, so reproduce a legacy SQL NULL directly.
            patientEntityManager.createNativeQuery("UPDATE demographic SET patient_status=NULL WHERE demographic_no=:id")
                    .setParameter("id", first.getDemographicNo()).executeUpdate();
            patientEntityManager.clear();
            // Check status scopes before loading the NULL row into the legacy property-mapped entity.
            // Excluding IN must retain NULL patient_status (SQL 3VL fix, #6912 MED1-D02-04),
            // whereas explicit inclusion of AC excludes NULL.
            assertThat(search("search_phone", uniquePrefix, List.of("IN"), true, 0, 10))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactly(first.getDemographicNo(), second.getDemographicNo());
            assertThat(search("search_phone", uniquePrefix, List.of("AC"), false, 0, 10))
                    .extracting(Demographic::getDemographicNo).containsExactly(second.getDemographicNo());
            assertThat(search("search_phone", uniquePrefix, null, false, 0, 10))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactly(first.getDemographicNo(), second.getDemographicNo(), inactive.getDemographicNo());
        }

        @Test
        void shouldPreserveMobileOnlyStatusRule_whenLegacyPatientIsMarkedMerged() {
            first.setPatientStatus("MERGED");
            first.setPhone("different");
            first.setPhone2("different");
            demographicDao.save(first);
            hibernateTemplate.flush();
            assertThat(search("search_phone", uniquePrefix, null, false, 0, 10))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactly(second.getDemographicNo(), inactive.getDemographicNo());
            first.setPhone(uniquePrefix);
            demographicDao.save(first);
            hibernateTemplate.flush();
            assertThat(search("search_phone", uniquePrefix, null, false, 0, 10))
                    .extracting(Demographic::getDemographicNo).contains(first.getDemographicNo());
        }

        @Test
        void shouldKeepCurrentPatient_whenMergePointerReferencesItself() {
            DemographicMerged merge = new DemographicMerged();
            merge.setDemographicNo(first.getDemographicNo());
            merge.setMergedTo(first.getDemographicNo());
            merge.setDeleted(0);
            demographicMergedDao.persist(merge);
            demographicMergedDao.flush();
            assertThat(search("search_name", uniquePrefix, null, false, 0, 1))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactly(first.getDemographicNo(), second.getDemographicNo());
        }

        @Test
        void shouldApplyStatusFilters_whenSelectingActiveOrInactivePatients() {
            assertThat(search("search_chart_no", uniquePrefix, List.of("IN"), true, 0, 10)).hasSize(2);
            assertThat(search("search_hin", uniquePrefix + "P", List.of("IN"), false, 0, 10))
                    .extracting(Demographic::getDemographicNo).containsExactly(inactive.getDemographicNo());
            assertThat(search("search_name", uniquePrefix, List.of(), false, 0, 10)).isEmpty();
            assertThat(search("search_name", uniquePrefix, List.of(), true, 0, 10)).hasSize(3);
        }

        @ParameterizedTest
        @ValueSource(strings = {"O'Brien", "René", "山田", "A\"B", "A&B", "<b>literal</b>", "' OR 1=1 --"})
        @DisplayName("should match literal name and address characters through bound search parameters")
        void shouldFindLiteralPatientText_whenNamesAndAddressesContainSpecialCharacters(String text) {
            first.setLastName(uniquePrefix + text);
            first.setFirstName(text);
            first.setAddress(uniquePrefix + " " + text);
            demographicDao.save(first);
            hibernateTemplate.flush();

            assertThat(search("search_name", uniquePrefix + text, List.of("AC"), false, 0, 10))
                    .extracting(Demographic::getDemographicNo).containsExactly(first.getDemographicNo());
            assertThat(search("search_name", uniquePrefix + "," + text, List.of("AC"), false, 0, 10))
                    .extracting(Demographic::getDemographicNo).containsExactly(first.getDemographicNo());
            assertThat(search("search_address", uniquePrefix + " " + text, List.of("AC"), false, 0, 10))
                    .extracting(Demographic::getDemographicNo).containsExactly(first.getDemographicNo());
        }

        @Test
        @DisplayName("should retain Unicode and apostrophes across patient-search pages")
        void shouldPreserveLiteralKeyword_whenPagingMatchingPatients() {
            String keyword = uniquePrefix + "O'Brien-René-山田";
            for (Demographic row : List.of(first, second)) {
                row.setLastName(keyword);
                demographicDao.save(row);
            }
            hibernateTemplate.flush();

            assertThat(search("search_name", keyword, List.of("AC"), false, 0, 1))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactly(first.getDemographicNo(), second.getDemographicNo());
            assertThat(search("search_name", keyword, List.of("AC"), false, 1, 1))
                    .extracting(Demographic::getDemographicNo).containsExactly(second.getDemographicNo());
        }

        @Test
        void shouldMatchTheStoredNumber_whenAPatientPhoneHasOnePreferenceMark() {
            first.setPhone("416-555-0111");
            demographicDao.save(first);
            patientEntityManager.flush();
            var request = new io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest();
            request.setMode(io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest.SEARCHMODE.Phone);
            request.setOutOfDomain(true);
            request.setActive(true);
            for (String term : List.of("*416-555-0111", "416-555-0111*")) {
                assertThat(search("search_phone", term, null, false, 0, 10))
                        .extracting(Demographic::getDemographicNo).contains(first.getDemographicNo());
                assertThat(demographicDao.findLabPatientChoices("search_phone", term, "last_name", 0, 10))
                        .extracting(row -> row.id()).contains(first.getDemographicNo().toString());
                assertThat(demographicDao.searchDemographicByPhone(term, 10, 0, null, true))
                        .extracting(Demographic::getDemographicNo).contains(first.getDemographicNo());
                request.setKeyword(term);
                assertThat(demographicDao.searchPatientCount(null, request)).isPositive();
            }
            for (String term : List.of("416*555-0111", "*416-555-0111*", "*room 416", "*")) {
                assertThat(search("search_phone", term, null, false, 0, 10)).as(term).isEmpty();
            }
        }

        @Test
        void shouldMatchCompleteLabeledPhoneNumbers_andRejectIncidentalLabels() {
            first.setPhone("+16045550123");
            demographicDao.save(first);
            patientEntityManager.flush();
            var request = new io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest();
            request.setMode(io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest.SEARCHMODE.Phone);
            request.setOutOfDomain(true);
            request.setActive(true);
            for (String term : List.of("Phone: 604-555-0123", "Tel: 604-555-0123", "Ph: 604-555-0123",
                    "T: 604-555-0123", "*Phone: 604-555-0123", "Phone: 604-555-0123*")) {
                assertThat(search("search_phone", term, null, false, 0, 10)).as(term)
                        .extracting(Demographic::getDemographicNo).contains(first.getDemographicNo());
                assertThat(demographicDao.findLabPatientChoices("search_phone", term, "last_name", 0, 10)).as(term)
                        .extracting(row -> row.id()).contains(first.getDemographicNo().toString());
                assertThat(demographicDao.searchDemographicByPhone(term, 10, 0, null, true)).as(term)
                        .extracting(Demographic::getDemographicNo).contains(first.getDemographicNo());
                request.setKeyword(term);
                assertThat(demographicDao.searchPatientCount(null, request)).as(term).isPositive();
            }
            for (String term : List.of("room 604", "room 604-555-0123", "Phone: 604",
                    "Fax: 604-555-0123", "*Phone: 604-555-0123*", "604=555-0123")) {
                assertThat(search("search_phone", term, null, false, 0, 10)).as(term).isEmpty();
                assertThat(demographicDao.findLabPatientChoices("search_phone", term, "last_name", 0, 10)).as(term).isEmpty();
                request.setKeyword(term);
                assertThat(demographicDao.searchPatientCount(null, request)).as(term).isZero();
            }
        }

        @Test
        void shouldRejectIncidentalDigits_whenSearchingForPatientsByPhone() {
            first.setPhone("416-555-0111");
            demographicDao.save(first);
            patientEntityManager.flush();

            assertThat(search("search_phone", "555-0111", null, false, 0, 10))
                    .extracting(Demographic::getDemographicNo).contains(first.getDemographicNo());
            assertThat(search("search_phone", "416-555-0111 ext. 23", null, false, 0, 10))
                    .extracting(Demographic::getDemographicNo).contains(first.getDemographicNo());
            String note = "room 416";
            assertThat(search("search_phone", note, null, false, 0, 10)).isEmpty();
            assertThat(demographicDao.findLabPatientChoices("search_phone", note, "last_name", 0, 10)).isEmpty();
            assertThat(demographicDao.searchDemographicByPhoneAndStatus(note, null, 10, 0,
                    null, null, true, false, false)).isEmpty();
            var request = new io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest();
            request.setMode(io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest.SEARCHMODE.Phone);
            request.setKeyword(note);
            request.setOutOfDomain(true);
            request.setActive(true);
            assertThat(demographicDao.searchPatientCount(null, request)).isZero();
            assertThat(demographicDao.searchPatients(null, request, 0, 10)).isEmpty();
        }

        @Test
        void shouldBindAllSearchValues_whenInputLooksLikeSql() {
            // The incidental digits must match a stored phone regardless of the generated prefix.
            first.setPhone("416-555-0111");
            demographicDao.save(first);
            patientEntityManager.flush();
            for (String mode : List.of("search_name", "search_phone", "search_hin", "search_chart_no", "search_address",
                    "search_dob", "search_demographic_no", "search_band_number", "unknown")) {
                assertThat(search(mode, "' OR 1=1 --", null, false, 0, 10)).as(mode).isEmpty();
            }
        }

        @Test
        void shouldFailClosed_whenDomainProviderIsMissing() {
            var request = new DemographicListSearch("search_name", uniquePrefix, null, null, false, 0, 10);
            assertThat(demographicDao.searchForPatientList(request, null, false)).isEmpty();
            assertThat(demographicDao.searchForPatientList(request, " ", false)).isEmpty();
            assertThat(demographicDao.searchForPatientList(request, "no-such-provider", false)).isEmpty();
        }

        @Test
        void shouldMatchDateAndIdentifier_whenSearchingSpecificPatient() {
            first.setYearOfBirth("1883");
            demographicDao.save(first);
            hibernateTemplate.flush();
            assertThat(search("search_dob", "1883-01-15", null, false, 0, 10))
                    .extracting(Demographic::getDemographicNo).containsExactly(first.getDemographicNo());
            assertThat(search("search_demographic_no", first.getDemographicNo().toString(), null, false, 0, 10))
                    .extracting(Demographic::getDemographicNo).containsExactly(first.getDemographicNo());
        }

        /**
         * Issue #4878: the Band Number mode used to search only the newest record that carried the number. A
         * patient registered twice carries it on both records, and both must be listed.
         */
        @Test
        @DisplayName("should list every record that carries the band number, with the status filter and paging")
        void shouldListEveryRecord_whenBandNumberShared() {
            String number = "9" + uniquePrefix.substring(1);
            for (Demographic row : List.of(first, second, inactive)) {
                createDemographicExt(row.getDemographicNo(), "statusNum", number);
            }

            assertThat(search("search_band_number", number, null, false, 0, 10))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactly(first.getDemographicNo(), second.getDemographicNo(), inactive.getDemographicNo());
            assertThat(search("search_band_number", " " + number + " ", List.of("AC"), false, 0, 10))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactly(first.getDemographicNo(), second.getDemographicNo());
            assertThat(search("search_band_number", number, List.of("AC"), false, 1, 1))
                    .extracting(Demographic::getDemographicNo).containsExactly(second.getDemographicNo());
        }

        @Test
        @DisplayName("should list no one for an unknown or blank band number, or a number held in another field")
        void shouldListNoOne_whenBandNumberNotCarried() {
            String number = "9" + uniquePrefix.substring(1);
            createDemographicExt(first.getDemographicNo(), "statusNum", number);
            createDemographicExt(second.getDemographicNo(), "cytolNum", number);

            assertThat(search("search_band_number", number, null, false, 0, 10))
                    .extracting(Demographic::getDemographicNo).containsExactly(first.getDemographicNo());
            assertThat(search("search_band_number", "8" + number.substring(1), null, false, 0, 10)).isEmpty();
            assertThat(search("search_band_number", "  ", null, false, 0, 10)).isEmpty();
        }
    }

    @Nested
    @DisplayName("Issue #6912 search, merge, and catchment regressions")
    class Issue6912Regressions {

        @Test
        @DisplayName("all five searchDemographicBy*AndStatus methods should honor ignoreMerged")
        void shouldHonorIgnoreMerged_acrossAllFiveStatusSearchMethods() {
            Demographic active = createDemographic("Alex", "MergedTest" + uniquePrefix, "ON", "H" + uniquePrefix, "AC");
            active.setYearOfBirth("1985");
            active.setMonthOfBirth("04");
            active.setDateOfBirth("12");
            active.setPhone("416555" + uniquePrefix.substring(0, 4));
            active.setAddress("99 " + uniquePrefix + " Ave");
            demographicDao.save(active);

            Demographic retired = createDemographic("Alex", "MergedTest" + uniquePrefix, "ON", "H" + uniquePrefix, "AC");
            retired.setYearOfBirth("1985");
            retired.setMonthOfBirth("04");
            retired.setDateOfBirth("12");
            retired.setPhone("416555" + uniquePrefix.substring(0, 4));
            retired.setAddress("99 " + uniquePrefix + " Ave");
            demographicDao.save(retired);

            DemographicMerged merge = new DemographicMerged();
            merge.setDemographicNo(retired.getDemographicNo());
            merge.setMergedTo(active.getDemographicNo());
            merge.setDeleted(0);
            demographicMergedDao.persist(merge);
            hibernateTemplate.flush();

            assertThat(demographicDao.searchDemographicByNameAndStatus(
                    "MergedTest" + uniquePrefix, null, 10, 0, null, null, true, false, true))
                    .extracting(Demographic::getDemographicNo).containsExactly(active.getDemographicNo());
            assertThat(demographicDao.searchDemographicByDOBAndStatus(
                    "1985-04-12", null, 10, 0, null, null, true, false))
                    .extracting(Demographic::getDemographicNo)
                    .contains(active.getDemographicNo()).doesNotContain(retired.getDemographicNo());
            assertThat(demographicDao.searchDemographicByPhoneAndStatus(
                    "416555" + uniquePrefix.substring(0, 4), null, 10, 0, null, null, true, false, true))
                    .extracting(Demographic::getDemographicNo).containsExactly(active.getDemographicNo());
            assertThat(demographicDao.searchDemographicByHINAndStatus(
                    "H" + uniquePrefix, null, 10, 0, null, null, true, false, true))
                    .extracting(Demographic::getDemographicNo).containsExactly(active.getDemographicNo());
            assertThat(demographicDao.searchDemographicByAddressAndStatus(
                    uniquePrefix + " Ave", null, 10, 0, null, null, true, false, true))
                    .extracting(Demographic::getDemographicNo).containsExactly(active.getDemographicNo());
            // ignoreMerged=false returns both
            assertThat(demographicDao.searchDemographicByHINAndStatus(
                    "H" + uniquePrefix, null, 10, 0, null, null, true, false, false))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactlyInAnyOrder(active.getDemographicNo(), retired.getDemographicNo());
        }

        @Test
        @DisplayName("patient list search should escape LIKE wildcards and preserve multi-comma names")
        void shouldEscapeLikeWildcardsAndHandleMultiCommaNames_inPatientListSearch() {
            Demographic literal = createDemographic("Jr, Lee", "Esc" + uniquePrefix, "ON", "L" + uniquePrefix, "AC");
            Demographic other = createDemographic("Other", "Esc" + uniquePrefix, "ON", "L" + uniquePrefix + "X", "AC");
            demographicDao.save(literal);
            demographicDao.save(other);
            hibernateTemplate.flush();

            // Literal % should not match arbitrary names
            assertThat(demographicDao.searchForPatientList(
                    new DemographicListSearch("search_name", "%", "last_name", null, false, 0, 10), null, true))
                    .extracting(Demographic::getDemographicNo)
                    .doesNotContain(literal.getDemographicNo(), other.getDemographicNo());

            // Multi-comma name preserves everything after first comma
            assertThat(demographicDao.searchForPatientList(
                    new DemographicListSearch("search_name", "Esc" + uniquePrefix + ",Jr, Lee",
                            "last_name", null, false, 0, 10), null, true))
                    .extracting(Demographic::getDemographicNo).containsExactly(literal.getDemographicNo());

            // Trailing comma with blank first name still matches by last name
            assertThat(demographicDao.searchForPatientList(
                    new DemographicListSearch("search_name", "Esc" + uniquePrefix + ",",
                            "last_name", null, false, 0, 10), null, true))
                    .extracting(Demographic::getDemographicNo)
                    .containsExactlyInAnyOrder(literal.getDemographicNo(), other.getDemographicNo());
        }

        @Test
        @DisplayName("search_catchment should include NULL postal rows and return deterministic order")
        void shouldIncludeNullPostalAndSortDeterministically_whenSearchingCatchment() {
            String roster = "R" + uniquePrefix.substring(0, 3);
            Demographic zulu = createDemographic("Anna", "Zulu" + uniquePrefix, "ON", "C1" + uniquePrefix, "AC");
            zulu.setRosterStatus(roster);
            zulu.setPostal("M5V 1A1");
            demographicDao.save(zulu);

            Demographic alphaNullPostal = createDemographic("Ben", "Alpha" + uniquePrefix, "ON", "C2" + uniquePrefix, "AC");
            alphaNullPostal.setRosterStatus(roster);
            alphaNullPostal.setPostal(null);
            demographicDao.save(alphaNullPostal);

            Demographic excluded = createDemographic("Carl", "Mid" + uniquePrefix, "ON", "C3" + uniquePrefix, "AC");
            excluded.setRosterStatus(roster);
            excluded.setPostal("L8P 1A1");
            demographicDao.save(excluded);
            hibernateTemplate.flush();

            List<Demographic> results = demographicDao.search_catchment(roster, 0, 10);
            assertThat(results).extracting(Demographic::getDemographicNo)
                    .containsExactly(alphaNullPostal.getDemographicNo(), zulu.getDemographicNo());
        }

        @Test
        @DisplayName("searchPatients should preserve accent-sensitive regex matching for both name prefixes")
        void shouldDistinguishAccents_whenFilteringAndCountingNamePrefixes() {
            String family = "Emery" + uniquePrefix;
            String given = "Emile" + uniquePrefix;
            Demographic plain = createDemographic(given, family, "ON", uniquePrefix + "4", "AC");
            Demographic accented = createDemographic("É" + given.substring(1), "É" + family.substring(1),
                    "ON", uniquePrefix + "5", "AC");

            var request = new DemographicSearchRequest();
            request.setMode(DemographicSearchRequest.SEARCHMODE.Name);
            request.setActive(true);
            request.setOutOfDomain(true);
            for (String keyword : List.of("^" + family, ",^" + given, "^" + family + ",.+", "^" + family + ",^" + given)) {
                request.setKeyword(keyword);
                assertThat(demographicDao.searchPatientCount(null, request)).as(keyword).isEqualTo(1);
                assertThat(demographicDao.searchPatients(null, request, 0, 10))
                        .as(keyword).extracting(DemographicSearchResult::getDemographicNo)
                        .containsExactly(plain.getDemographicNo());
            }
            request.setKeyword("^" + accented.getLastName() + ",^" + accented.getFirstName());
            assertThat(demographicDao.searchPatients(null, request, 0, 10))
                    .extracting(DemographicSearchResult::getDemographicNo)
                    .containsExactly(accented.getDemographicNo());
        }

        @Test
        @DisplayName("searchPatients should filter anchored literal prefixes with LIKE while keeping regex fallbacks")
        void shouldRewriteAnchoredLiteralPrefixesAndKeepRegexFallback_whenSearchingPatients() {
            String family = "Sarg" + uniquePrefix;
            String given = "Given" + uniquePrefix;
            String chartNo = "CH" + uniquePrefix;
            Demographic target = createDemographic(given, family, "ON", "H" + uniquePrefix, "AC");
            target.setChartNo(chartNo);
            demographicDao.save(target);
            hibernateTemplate.flush();

            for (String keyword : List.of(
                    "^" + family,
                    "^" + family + ",",
                    ",^" + given,
                    "^" + family + ",^" + given,
                    "^" + family + "," + given,
                    "^" + family.substring(0, 3) + "." + family.substring(4) + ",^" + given,
                    family + "%," + given + "%")) {
                var request = new io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest();
                request.setMode(io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest.SEARCHMODE.Name);
                request.setKeyword(keyword);
                request.setActive(true);
                request.setOutOfDomain(true);
                assertThat(demographicDao.searchPatients(null, request, 0, 10))
                        .as("keyword=%s", keyword)
                        .extracting(io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchResult::getDemographicNo)
                        .containsExactly(target.getDemographicNo());
            }

            var chartReq = new io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest();
            chartReq.setMode(io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest.SEARCHMODE.ChartNo);
            chartReq.setKeyword("^" + chartNo);
            chartReq.setActive(true);
            chartReq.setOutOfDomain(true);
            assertThat(demographicDao.searchPatients(null, chartReq, 0, 10))
                    .extracting(io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchResult::getDemographicNo)
                    .containsExactly(target.getDemographicNo());
        }
    }

}
