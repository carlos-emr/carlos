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

import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link MeasurementDao} query methods.
 *
 * <p>Validates JPQL queries for clinical measurement data against an H2 in-memory
 * database. Covers find-by-demographic, find-by-type, date range queries, and
 * aggregate/Object[] returning methods critical for Hibernate 6 migration.</p>
 *
 * <p>Note: Measurement entities are immutable after creation (@PreUpdate throws
 * UnsupportedOperationException). Tests create new records rather than updating.</p>
 *
 * @since 2026-03-05
 * @see MeasurementDao
 * @see MeasurementDaoImpl
 */
@DisplayName("MeasurementDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("measurement")
@Transactional
public class MeasurementDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private MeasurementDao measurementDao;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private static final String PROVIDER_NO = "999001";
    private static final int DEMO_NO = 100;
    private static final int DEMO_NO_2 = 101;

    private Date today;
    private Date yesterday;
    private Date tomorrow;
    private Date lastWeek;
    private Date nextWeek;

    @BeforeEach
    void setUp() {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.MARCH, 4, 10, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        today = cal.getTime();

        cal.add(Calendar.DAY_OF_MONTH, -1);
        yesterday = cal.getTime();

        cal.setTime(today);
        cal.add(Calendar.DAY_OF_MONTH, 1);
        tomorrow = cal.getTime();

        cal.setTime(today);
        cal.add(Calendar.DAY_OF_MONTH, -7);
        lastWeek = cal.getTime();

        cal.setTime(today);
        cal.add(Calendar.DAY_OF_MONTH, 7);
        nextWeek = cal.getTime();
    }

    @Test
    void shouldPageNewestFirstWithinPatientAndType_whenTimestampsTie() {
        createAndPersistWithCreateDate(DEMO_NO, "ECGT", "older", yesterday, today);
        createAndPersistWithCreateDate(DEMO_NO, "ECGT", "first", today, today);
        createAndPersistWithCreateDate(DEMO_NO, "ECGT", "second", today, today);
        createAndPersistWithCreateDate(DEMO_NO_2, "ECGT", "other patient", today, today);
        createAndPersistWithCreateDate(DEMO_NO, "A1C", "7", today, today);
        assertThat(measurementDao.findHistoryPage(DEMO_NO, "ECGT", 0, 1))
                .extracting(Measurement::getDataField).containsExactly("second");
        assertThat(measurementDao.findHistoryPage(DEMO_NO, "ECGT", 1, 2))
                .extracting(Measurement::getDataField).containsExactly("first", "older");
    }

    @Test
    void shouldCompareNumericBounds_whenReadingHasTwoDigitsAndAfternoonTimestamp() {
        Date entered = java.sql.Timestamp.valueOf("2026-03-04 14:30:12");
        createAndPersistWithCreateDate(DEMO_NO, "A1C", "10", today, entered);

        assertThat(measurementDao.findByDemoNoDateTypeMeasuringInstrAndDataField(
                DEMO_NO, entered, "A1C", "", "11", "9")).hasSize(1);
        assertThat(measurementDao.findByDemoNoDateTypeAndDataField(
                DEMO_NO, entered, "A1C", "11", "9")).hasSize(1);
        assertThat(measurementDao.findByDemoNoDateTypeAndDataField(
                DEMO_NO, entered, "A1C", "9", "1")).isEmpty();
    }

    @Test
    void shouldPreserveClinicalValuesAndExtensions_whenCorrectingLabPatient() {
        Measurement measurement = createMeasurement(DEMO_NO, "GLU", "5.4", today);
        measurement.setComments("retain annotation");
        entityManager.persist(measurement);
        MeasurementsExt source = new MeasurementsExt();
        source.setMeasurementId(measurement.getId());
        source.setKeyVal("lab_no");
        source.setVal("9834000");
        entityManager.persist(source);
        entityManager.flush();

        measurementDao.reassignLabPatient(measurement, "9834000", DEMO_NO_2);
        entityManager.flush();
        entityManager.clear();
        Measurement corrected = entityManager.find(Measurement.class, measurement.getId());
        assertThat(corrected.getDemographicId()).isEqualTo(DEMO_NO_2);
        assertThat(corrected.getDataField()).isEqualTo("5.4");
        assertThat(corrected.getComments()).isEqualTo("retain annotation");
        assertThat(corrected.getDateObserved().getTime()).isEqualTo(today.getTime());
        assertThat(corrected.getProviderNo()).isEqualTo(PROVIDER_NO);
        assertThat(measurementDao.findByValue("lab_no", "9834000"))
                .extracting(Measurement::getId).containsExactly(measurement.getId());
    }

    @Test
    void shouldRejectWrongSource_whenCorrectingLabPatient() {
        Measurement measurement = createAndPersist(DEMO_NO, "GLU", "5.4", today);
        assertThatThrownBy(() -> measurementDao.reassignLabPatient(measurement, "9834000", DEMO_NO_2))
                .isInstanceOf(IllegalStateException.class);
        assertThat(measurement.getDemographicId()).isEqualTo(DEMO_NO);
    }

    @Test
    void shouldRejectInvalidPatientAndDetachedRecord_whenCorrectingLabPatient() {
        Measurement measurement = createAndPersist(DEMO_NO, "GLU", "5.4", today);
        assertThatThrownBy(() -> measurementDao.reassignLabPatient(measurement, "9834000", 0))
                .isInstanceOf(IllegalArgumentException.class);
        entityManager.detach(measurement);
        assertThatThrownBy(() -> measurementDao.reassignLabPatient(measurement, "9834000", DEMO_NO_2))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldContinueRejectingClinicalValueEdits_whenMeasurementExists() {
        Measurement measurement = createAndPersist(DEMO_NO, "GLU", "5.4", today);
        measurement.setDataField("999");
        assertThatThrownBy(() -> entityManager.flush()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void shouldRestoreOriginalPatient_whenLaterMatchingWorkRollsBack() {
        var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        Integer id = tx.execute(status -> {
            Measurement measurement = createAndPersist(DEMO_NO, "GLU", "5.4", today);
            MeasurementsExt source = new MeasurementsExt();
            source.setMeasurementId(measurement.getId());
            source.setKeyVal("lab_no");
            source.setVal("9834001");
            entityManager.persist(source);
            return measurement.getId();
        });
        try {
            assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
                Measurement measurement = entityManager.find(Measurement.class, id);
                measurementDao.reassignLabPatient(measurement, "9834001", DEMO_NO_2);
                entityManager.flush();
                assertThat(measurement.getDemographicId()).isEqualTo(DEMO_NO_2);
                throw new IllegalStateException("injected failure after patient correction");
            })).isInstanceOf(IllegalStateException.class)
                    .hasMessage("injected failure after patient correction");
            tx.executeWithoutResult(status -> {
                Measurement original = entityManager.find(Measurement.class, id);
                assertThat(original.getDemographicId()).isEqualTo(DEMO_NO);
                assertThat(original.getDataField()).isEqualTo("5.4");
            });
        } finally {
            tx.executeWithoutResult(status -> {
                entityManager.createQuery("delete from MeasurementsExt where measurementId=:id")
                        .setParameter("id", id).executeUpdate();
                entityManager.createQuery("delete from Measurement where id=:id")
                        .setParameter("id", id).executeUpdate();
            });
        }
    }

    private Measurement createMeasurement(int demoNo, String type, String dataField, Date dateObserved) {
        Measurement m = new Measurement();
        m.setDemographicId(demoNo);
        m.setType(type);
        m.setDataField(dataField);
        m.setDateObserved(dateObserved);
        m.setProviderNo(PROVIDER_NO);
        m.setMeasuringInstruction("");
        m.setComments("");
        return m;
    }

    private Measurement createAndPersist(int demoNo, String type, String dataField, Date dateObserved) {
        Measurement m = createMeasurement(demoNo, type, dataField, dateObserved);
        entityManager.persist(m);
        entityManager.flush();
        return m;
    }

    private Measurement createAndPersistWithCreateDate(int demoNo, String type, String dataField,
                                                        Date dateObserved, Date createDate) {
        Measurement m = createMeasurement(demoNo, type, dataField, dateObserved);
        m.setCreateDate(createDate);
        entityManager.persist(m);
        entityManager.flush();
        return m;
    }

    private Measurement createAndPersistWithInstruction(int demoNo, String type, String dataField,
                                                         Date dateObserved, String instruction) {
        Measurement m = createMeasurement(demoNo, type, dataField, dateObserved);
        m.setMeasuringInstruction(instruction);
        entityManager.persist(m);
        entityManager.flush();
        return m;
    }

    private Measurement createAndPersistWithApptNo(int demoNo, String type, String dataField,
                                                    Date dateObserved, int appointmentNo) {
        Measurement m = createMeasurement(demoNo, type, dataField, dateObserved);
        m.setAppointmentNo(appointmentNo);
        entityManager.persist(m);
        entityManager.flush();
        return m;
    }

    // ========================================================================
    // findByDemographicNo
    // ========================================================================

    @Nested
    @DisplayName("findByDemographicNo")
    @Tag("read")
    class FindByDemographicNo {

        @Test
        @DisplayName("should return all measurements for demographic")
        void shouldReturnAllMeasurements_whenDemographicHasMeasurements() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);
            createAndPersist(DEMO_NO, "WT", "75", today);

            // When
            List<Measurement> result = measurementDao.findByDemographicNo(DEMO_NO);

            // Then
            assertThat(result).hasSize(2);
        }

        @Test
        @DisplayName("should return empty list for demographic with no measurements")
        void shouldReturnEmptyList_whenNoMeasurementsExist() {
            // When
            List<Measurement> result = measurementDao.findByDemographicNo(99999);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findByDemographicNoAndType
    // ========================================================================

    @Nested
    @DisplayName("findByDemographicNoAndType")
    @Tag("read")
    class FindByDemographicNoAndType {

        @Test
        @DisplayName("should return measurements filtered by type")
        void shouldReturnMeasurements_whenFilteredByType() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);
            createAndPersist(DEMO_NO, "WT", "75", today);

            // When
            List<Measurement> result = measurementDao.findByDemographicNoAndType(DEMO_NO, "BP");

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getType()).isEqualTo("BP");
        }

        @Test
        @DisplayName("should return empty list for non-existent type")
        void shouldReturnEmptyList_whenTypeDoesNotExist() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);

            // When
            List<Measurement> result = measurementDao.findByDemographicNoAndType(DEMO_NO, "NONEXIST");

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findLatestByDemographicNoAndType
    // ========================================================================

    @Nested
    @DisplayName("findLatestByDemographicNoAndType")
    @Tag("read")
    class FindLatestByDemographicNoAndType {

        @Test
        @DisplayName("should return most recent measurement of type")
        void shouldReturnLatest_whenMultipleMeasurementsExist() {
            // Given
            createAndPersist(DEMO_NO, "BP", "110/70", yesterday);
            createAndPersist(DEMO_NO, "BP", "120/80", today);

            // When
            Measurement result = measurementDao.findLatestByDemographicNoAndType(DEMO_NO, "BP");

            // Then
            assertThat(result).isNotNull();
            assertThat(result.getDataField()).isEqualTo("120/80");
        }

        @Test
        @DisplayName("should return null when no measurement of type exists")
        void shouldReturnNull_whenNoMeasurementOfType() {
            // When
            Measurement result = measurementDao.findLatestByDemographicNoAndType(DEMO_NO, "NONEXIST");

            // Then
            assertThat(result).isNull();
        }
    }

    // ========================================================================
    // findByAppointmentNo
    // ========================================================================

    @Nested
    @DisplayName("findByAppointmentNo")
    @Tag("read")
    class FindByAppointmentNo {

        @Test
        @DisplayName("should return measurements linked to appointment")
        void shouldReturnMeasurements_whenLinkedToAppointment() {
            // Given
            createAndPersistWithApptNo(DEMO_NO, "BP", "120/80", today, 5001);
            createAndPersistWithApptNo(DEMO_NO, "WT", "75", today, 5001);

            // When
            List<Measurement> result = measurementDao.findByAppointmentNo(5001);

            // Then
            assertThat(result).hasSize(2);
        }

        @Test
        @DisplayName("should return empty list for appointment with no measurements")
        void shouldReturnEmptyList_whenNoMeasurementsForAppointment() {
            // When
            List<Measurement> result = measurementDao.findByAppointmentNo(99999);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findByDemographicIdObservedDate
    // ========================================================================

    @Nested
    @DisplayName("findByDemographicIdObservedDate")
    @Tag("read")
    class FindByDemographicIdObservedDate {

        @Test
        @DisplayName("should return measurements in date range")
        void shouldReturnMeasurements_whenInDateRange() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);
            createAndPersist(DEMO_NO, "BP", "110/70", lastWeek);

            // When
            List<Measurement> result = measurementDao.findByDemographicIdObservedDate(
                    DEMO_NO, yesterday, tomorrow);

            // Then
            assertThat(result).hasSize(1);
        }

        @Test
        @DisplayName("should return empty list when no measurements in range")
        void shouldReturnEmptyList_whenNoMeasurementsInRange() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", lastWeek);

            // When
            List<Measurement> result = measurementDao.findByDemographicIdObservedDate(
                    DEMO_NO, yesterday, tomorrow);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // getMeasurements (HashMap return - critical for migration)
    // ========================================================================

    @Nested
    @DisplayName("getMeasurements")
    @Tag("read")
    class GetMeasurements {

        @Test
        @DisplayName("should return map keyed by measurement type")
        void shouldReturnMap_keyedByType() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);
            createAndPersist(DEMO_NO, "WT", "75", today);

            // When
            HashMap<String, Measurement> result = measurementDao.getMeasurements(
                    DEMO_NO, new String[]{"BP", "WT"});

            // Then
            assertThat(result).containsKeys("BP", "WT");
            assertThat(result.get("BP").getDataField()).isEqualTo("120/80");
        }

        @Test
        @DisplayName("should return empty map when no matching types")
        void shouldReturnEmptyMap_whenNoMatchingTypes() {
            // When
            HashMap<String, Measurement> result = measurementDao.getMeasurements(
                    DEMO_NO, new String[]{"NONEXIST"});

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should return latest measurement per type when multiple exist")
        void shouldReturnLatest_whenMultipleMeasurementsPerType() {
            // Given
            createAndPersist(DEMO_NO, "BP", "110/70", yesterday);
            createAndPersist(DEMO_NO, "BP", "120/80", today);

            // When
            HashMap<String, Measurement> result = measurementDao.getMeasurements(
                    DEMO_NO, new String[]{"BP"});

            // Then
            assertThat(result).containsKey("BP");
            assertThat(result.get("BP").getDataField()).isEqualTo("120/80");
        }
    }

    // ========================================================================
    // findByCreateDate (date range - migration sensitive)
    // ========================================================================

    @Nested
    @DisplayName("findByCreateDate")
    @Tag("read")
    class FindByCreateDate {

        @Test
        @DisplayName("should return measurements created after date with limit")
        void shouldReturnMeasurements_whenCreatedAfterDate() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);

            // When
            List<Measurement> result = measurementDao.findByCreateDate(lastWeek, 10);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getType()).isEqualTo("BP");
            assertThat(result.get(0).getDataField()).isEqualTo("120/80");
        }

        @Test
        @DisplayName("should return empty list when none created after date")
        void shouldReturnEmptyList_whenNoneCreatedAfterDate() {
            // When
            List<Measurement> result = measurementDao.findByCreateDate(nextWeek, 10);

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        void shouldContinueById_whenMeasurementsShareACreationTimestamp() {
            Date timestamp = java.sql.Timestamp.valueOf("2026-03-04 14:30:12");
            Measurement first = createAndPersistWithCreateDate(DEMO_NO, "BP", "120/80", today, timestamp);
            Measurement second = createAndPersistWithCreateDate(DEMO_NO_2, "BP", "118/76", today, timestamp);

            assertThat(measurementDao.findByCreateDateAndId(timestamp, first.getId(), 1))
                    .extracting(Measurement::getId).containsExactly(second.getId());
        }
    }

    @Nested
    @DisplayName("findByCreateDate(from, toExclusive)")
    @Tag("read")
    class FindDistinctDemographicsByCreateDateWindow {

        @Test
        void shouldIncludeMeasurementEnteredDuringEndDay_whenUpperBoundIsDayAfter() {
            createAndPersistWithCreateDate(DEMO_NO, "BP", "120/80", today,
                    java.sql.Timestamp.valueOf("2026-03-04 14:30:12"));

            List<Integer> ids = measurementDao.findByCreateDate(
                    java.sql.Timestamp.valueOf("2026-03-01 00:00:00"),
                    java.sql.Timestamp.valueOf("2026-03-05 00:00:00"));

            assertThat(ids).containsExactly(DEMO_NO);
        }

        @Test
        void shouldExcludeMeasurementCreatedAtTheExclusiveBound_andIncludeTheLowerBound() {
            createAndPersistWithCreateDate(DEMO_NO, "BP", "120/80", today,
                    java.sql.Timestamp.valueOf("2026-03-05 00:00:00"));
            createAndPersistWithCreateDate(DEMO_NO_2, "BP", "118/76", today,
                    java.sql.Timestamp.valueOf("2026-03-01 00:00:00"));

            List<Integer> ids = measurementDao.findByCreateDate(
                    java.sql.Timestamp.valueOf("2026-03-01 00:00:00"),
                    java.sql.Timestamp.valueOf("2026-03-05 00:00:00"));

            assertThat(ids).containsExactly(DEMO_NO_2);
        }
    }

    // ========================================================================
    // findByIdTypeAndInstruction
    // ========================================================================

    @Nested
    @DisplayName("findByIdTypeAndInstruction")
    @Tag("read")
    class FindByIdTypeAndInstruction {

        @Test
        @DisplayName("should return measurements matching type and instruction")
        void shouldReturnMeasurements_whenMatchingTypeAndInstruction() {
            // Given
            createAndPersistWithInstruction(DEMO_NO, "BP", "120/80", today, "Sitting");
            createAndPersistWithInstruction(DEMO_NO, "BP", "130/85", today, "Standing");

            // When
            List<Measurement> result = measurementDao.findByIdTypeAndInstruction(DEMO_NO, "BP", "Sitting");

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getDataField()).isEqualTo("120/80");
        }
    }

    // ========================================================================
    // findByValue
    // ========================================================================

    @Nested
    @DisplayName("findByValue")
    @Tag("read")
    class FindByValue {

        @Test
        @DisplayName("should return measurements matching key-value pair")
        void shouldReturnMeasurements_whenKeyValueMatches() {
            // Given — findByValue joins Measurement with MeasurementsExt on m.id = e.measurementId
            Measurement m = createAndPersist(DEMO_NO, "BP", "120/80", today);
            MeasurementsExt ext = new MeasurementsExt();
            ext.setMeasurementId(m.getId());
            ext.setKeyVal("BP");
            ext.setVal("120/80");
            entityManager.persist(ext);
            entityManager.flush();

            // When
            List<Measurement> result = measurementDao.findByValue("BP", "120/80");

            // Then
            assertThat(result).isNotEmpty();
            assertThat(result.get(0).getDataField()).isEqualTo("120/80");
        }
    }

    // ========================================================================
    // findLastEntered
    // ========================================================================

    @Nested
    @DisplayName("findLastEntered")
    @Tag("read")
    class FindLastEntered {

        @Test
        @DisplayName("should return most recently entered measurement for demo and type")
        void shouldReturnLastEntered_forDemoAndType() {
            // Given
            createAndPersistWithCreateDate(DEMO_NO, "BP", "110/70", today, yesterday);
            createAndPersistWithCreateDate(DEMO_NO, "BP", "120/80", yesterday, today);

            // When
            Measurement result = measurementDao.findLastEntered(DEMO_NO, "BP");

            // Then
            assertThat(result).isNotNull();
            assertThat(result.getDataField()).isEqualTo("120/80");
            assertThat(result.getType()).isEqualTo("BP");
        }

        @Test
        @DisplayName("should return null when no measurements for type")
        void shouldReturnNull_whenNoMeasurementsForType() {
            // When
            Measurement result = measurementDao.findLastEntered(DEMO_NO, "NONEXIST");

            // Then
            assertThat(result).isNull();
        }
    }

    // ========================================================================
    // findByType (multiple overloads)
    // ========================================================================

    @Nested
    @DisplayName("findByType")
    @Tag("read")
    class FindByType {

        @Test
        @DisplayName("should return measurements by demographic and type")
        void shouldReturnMeasurements_byDemographicAndType() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);
            createAndPersist(DEMO_NO, "WT", "75", today);

            // When
            List<Measurement> result = measurementDao.findByType(DEMO_NO, "BP");

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getType()).isEqualTo("BP");
        }

        @Test
        @DisplayName("should return measurements by demographic and type after date")
        void shouldReturnMeasurements_byDemographicTypeAndDate() {
            // Given
            createAndPersist(DEMO_NO, "BP", "110/70", lastWeek);
            createAndPersist(DEMO_NO, "BP", "120/80", today);

            // When
            List<Measurement> result = measurementDao.findByType(DEMO_NO, "BP", yesterday);

            // Then
            assertThat(result).hasSize(1);
        }

        @Test
        @DisplayName("should return measurements by type only (all demographics)")
        void shouldReturnMeasurements_byTypeOnly() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);
            createAndPersist(DEMO_NO_2, "BP", "130/85", today);

            // When
            List<Measurement> result = measurementDao.findByType("BP");

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
        }
    }

    // ========================================================================
    // findByTypeBefore
    // ========================================================================

    @Nested
    @DisplayName("findByTypeBefore")
    @Tag("read")
    class FindByTypeBefore {

        @Test
        @DisplayName("should return measurements before date")
        void shouldReturnMeasurements_beforeDate() {
            // Given
            createAndPersist(DEMO_NO, "BP", "110/70", lastWeek);
            createAndPersist(DEMO_NO, "BP", "120/80", today);

            // When
            List<Measurement> result = measurementDao.findByTypeBefore(DEMO_NO, "BP", yesterday);

            // Then
            assertThat(result).hasSize(1);
        }
    }

    // ========================================================================
    // findMeasurementByTypeAndDate
    // ========================================================================

    @Nested
    @DisplayName("findMeasurementByTypeAndDate")
    @Tag("read")
    class FindMeasurementByTypeAndDate {

        @Test
        @DisplayName("should return measurements by type within date range")
        void shouldReturnMeasurements_byTypeAndDateRange() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);
            createAndPersist(DEMO_NO, "BP", "110/70", lastWeek);

            // When
            List<Measurement> result = measurementDao.findMeasurementByTypeAndDate(
                    DEMO_NO, "BP", yesterday, tomorrow);

            // Then
            assertThat(result).hasSize(1);
        }
    }

    // ========================================================================
    // findMeasurementsAndProviders (Object[] return - migration critical)
    // ========================================================================

    @Nested
    @DisplayName("findMeasurementsAndProviders")
    @Tag("read")
    class FindMeasurementsAndProviders {

        @Test
        @DisplayName("should return measurement-provider pairs by ID")
        void shouldReturnPairs_byMeasurementId() {
            // Given — query joins Measurement, MeasurementType, and Provider
            Provider provider = new Provider();
            provider.setProviderNo(PROVIDER_NO);
            provider.setFirstName("John");
            provider.setLastName("Smith");
            provider.setProviderType("doctor");
            provider.setSex("M");
            provider.setSpecialty("");
            provider.setStatus("1");
            hibernateTemplate.save(provider);
            hibernateTemplate.flush();

            // Flyway already seeds BP; keep this join fixture independent of reference data.
            String fixtureType = "F539";
            MeasurementType mt = new MeasurementType();
            mt.setType(fixtureType);
            mt.setTypeDisplayName("Blood Pressure");
            mt.setTypeDescription("FAKE blood pressure");
            mt.setMeasuringInstruction("FAKE seated");
            mt.setValidation("1");
            entityManager.persist(mt);
            entityManager.flush();

            Measurement m = createAndPersist(DEMO_NO, fixtureType, "120/80", today);

            // When
            List<Object[]> result = measurementDao.findMeasurementsAndProviders(m.getId());

            // Then
            assertThat(result).hasSize(1);
            Object[] row = result.get(0);
            assertThat(row).hasSize(3);
            assertThat(row[0]).isInstanceOf(Measurement.class);
            assertThat(((Measurement) row[0]).getId()).isEqualTo(m.getId());
        }

        @Test
        @DisplayName("should return empty list for non-existent measurement ID")
        void shouldReturnEmptyList_forNonExistentId() {
            // When
            List<Object[]> result = measurementDao.findMeasurementsAndProviders(99999);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // getAppointmentNosByDemographicNoAndType (Set return)
    // ========================================================================

    @Nested
    @DisplayName("getAppointmentNosByDemographicNoAndType")
    @Tag("read")
    class GetAppointmentNosByDemographicNoAndType {

        @Test
        @DisplayName("should return appointment numbers for measurements of type in date range")
        void shouldReturnApptNos_forTypeInDateRange() {
            // Given
            createAndPersistWithApptNo(DEMO_NO, "BP", "120/80", today, 5001);
            createAndPersistWithApptNo(DEMO_NO, "BP", "130/85", today, 5002);

            // When
            Set<Integer> result = measurementDao.getAppointmentNosByDemographicNoAndType(
                    DEMO_NO, "BP", yesterday, tomorrow);

            // Then
            assertThat(result).contains(5001, 5002);
        }
    }

    // ========================================================================
    // findByDemographicIdUpdatedAfterDate (integration sync)
    // ========================================================================

    @Nested
    @DisplayName("findByDemographicIdUpdatedAfterDate")
    @Tag("read")
    class FindByDemographicIdUpdatedAfterDate {

        @Test
        @DisplayName("should return measurements updated after date")
        void shouldReturnMeasurements_updatedAfterDate() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);

            // When
            List<Measurement> result = measurementDao.findByDemographicIdUpdatedAfterDate(DEMO_NO, lastWeek);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getType()).isEqualTo("BP");
            assertThat(result.get(0).getDemographicId()).isEqualTo(DEMO_NO);
        }

        @Test
        @DisplayName("should return empty list when none updated after date")
        void shouldReturnEmptyList_whenNoneUpdatedAfterDate() {
            // When
            List<Measurement> result = measurementDao.findByDemographicIdUpdatedAfterDate(DEMO_NO, nextWeek);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findByDemographicNoTypeAndDate
    // ========================================================================

    @Nested
    @DisplayName("findByDemographicNoTypeAndDate")
    @Tag("read")
    class FindByDemographicNoTypeAndDate {

        @Test
        @DisplayName("should return measurement matching demo, type, and observation date")
        void shouldReturnMeasurement_whenExactMatch() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);

            // When
            Measurement result = measurementDao.findByDemographicNoTypeAndDate(DEMO_NO, "BP", today);

            // Then
            assertThat(result).isNotNull();
            assertThat(result.getDataField()).isEqualTo("120/80");
        }
    }

    // ========================================================================
    // getDatesForMeasurements
    // ========================================================================

    @Nested
    @DisplayName("getDatesForMeasurements")
    @Tag("read")
    class GetDatesForMeasurements {

        @Test
        @DisplayName("should return distinct dates for measurement types")
        void shouldReturnDistinctDates_forMeasurementTypes() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);
            createAndPersist(DEMO_NO, "BP", "110/70", yesterday);

            // When
            List<Date> result = measurementDao.getDatesForMeasurements(
                    DEMO_NO, new String[]{"BP"});

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
        }
    }

    // ========================================================================
    // findDemographicIdsUpdatedAfterDate (integrator support)
    // ========================================================================

    @Nested
    @DisplayName("findDemographicIdsUpdatedAfterDate")
    @Tag("read")
    class FindDemographicIdsUpdatedAfterDate {

        @Test
        @DisplayName("should return demographic IDs with measurements updated after date")
        void shouldReturnDemoIds_whenUpdatedAfterDate() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);
            createAndPersist(DEMO_NO_2, "WT", "75", today);

            // When
            List<Integer> result = measurementDao.findDemographicIdsUpdatedAfterDate(lastWeek);

            // Then
            assertThat(result).contains(DEMO_NO, DEMO_NO_2);
        }
    }

    // ========================================================================
    // findDemographicIdsByType
    // ========================================================================

    @Nested
    @DisplayName("findDemographicIdsByType")
    @Tag("read")
    class FindDemographicIdsByType {

        @Test
        @DisplayName("should return demographic IDs having measurements of given types")
        void shouldReturnDemoIds_forGivenTypes() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);
            createAndPersist(DEMO_NO_2, "WT", "75", today);

            // When
            List<Integer> result = measurementDao.findDemographicIdsByType(
                    java.util.Arrays.asList("BP"));

            // Then
            assertThat(result).contains(DEMO_NO);
            assertThat(result).doesNotContain(DEMO_NO_2);
        }
    }

    // ========================================================================
    // findByProviderDemographicLastUpdateDate
    // ========================================================================

    @Nested
    @DisplayName("findByProviderDemographicLastUpdateDate")
    @Tag("read")
    class FindByProviderDemographicLastUpdateDate {

        @Test
        @DisplayName("should return measurements for provider and demographic updated after date")
        void shouldReturnMeasurements_forProviderDemoAndDate() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);

            // When
            List<Measurement> result = measurementDao.findByProviderDemographicLastUpdateDate(
                    PROVIDER_NO, DEMO_NO, lastWeek, 10);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getProviderNo()).isEqualTo(PROVIDER_NO);
            assertThat(result.get(0).getDemographicId()).isEqualTo(DEMO_NO);
        }
    }

    // ========================================================================
    // findByDemoNoTypeDateAndMeasuringInstruction
    // ========================================================================

    @Nested
    @DisplayName("findByDemoNoTypeDateAndMeasuringInstruction")
    @Tag("read")
    class FindByDemoNoTypeDateAndMeasuringInstruction {

        @Test
        @DisplayName("should return measurements matching all criteria")
        void shouldReturnMeasurements_whenAllCriteriaMatch() {
            // Given
            createAndPersistWithInstruction(DEMO_NO, "BP", "120/80", today, "Sitting");

            // When
            List<Measurement> result = measurementDao.findByDemoNoTypeDateAndMeasuringInstruction(
                    DEMO_NO, yesterday, tomorrow, "BP", "Sitting");

            // Then
            assertThat(result).hasSize(1);
        }
    }

    // ========================================================================
    // findByAppointmentNoAndType
    // ========================================================================

    @Nested
    @DisplayName("findByAppointmentNoAndType")
    @Tag("read")
    class FindByAppointmentNoAndType {

        @Test
        @DisplayName("should return measurements for appointment and type")
        void shouldReturnMeasurements_forAppointmentAndType() {
            // Given
            createAndPersistWithApptNo(DEMO_NO, "BP", "120/80", today, 5001);
            createAndPersistWithApptNo(DEMO_NO, "WT", "75", today, 5001);

            // When
            List<Measurement> result = measurementDao.findByAppointmentNoAndType(5001, "BP");

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getType()).isEqualTo("BP");
        }
    }

    // ========================================================================
    // findLatestByAppointmentNoAndType
    // ========================================================================

    @Nested
    @DisplayName("findLatestByAppointmentNoAndType")
    @Tag("read")
    class FindLatestByAppointmentNoAndType {

        @Test
        @DisplayName("should return latest measurement for appointment and type")
        void shouldReturnLatest_forAppointmentAndType() {
            // Given
            createAndPersistWithApptNo(DEMO_NO, "BP", "120/80", today, 5001);

            // When
            Measurement result = measurementDao.findLatestByAppointmentNoAndType(5001, "BP");

            // Then
            assertThat(result).isNotNull();
            assertThat(result.getDataField()).isEqualTo("120/80");
        }

        @Test
        @DisplayName("should return null when no matching measurement")
        void shouldReturnNull_whenNoMatch() {
            // When
            Measurement result = measurementDao.findLatestByAppointmentNoAndType(99999, "BP");

            // Then
            assertThat(result).isNull();
        }
    }

    // ========================================================================
    // findByDemographicId (AbstractDao inherited)
    // ========================================================================

    @Nested
    @DisplayName("findByDemographicId")
    @Tag("read")
    class FindByDemographicId {

        @Test
        @DisplayName("should return measurements for demographic")
        void shouldReturnMeasurements_forDemographic() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", today);

            // When
            List<Measurement> result = measurementDao.findByDemographicId(DEMO_NO);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getType()).isEqualTo("BP");
            assertThat(result.get(0).getDemographicId()).isEqualTo(DEMO_NO);
        }
    }

    // ========================================================================
    // getMeasurementsPriorToDate
    // ========================================================================

    @Nested
    @DisplayName("getMeasurementsPriorToDate")
    @Tag("read")
    class GetMeasurementsPriorToDate {

        @Test
        @DisplayName("should return latest measurements before date keyed by type")
        void shouldReturnLatestBeforeDate_keyedByType() {
            // Given
            createAndPersist(DEMO_NO, "BP", "120/80", yesterday);
            createAndPersist(DEMO_NO, "WT", "75", yesterday);

            // When
            HashMap<String, Measurement> result = measurementDao.getMeasurementsPriorToDate(DEMO_NO, today);

            // Then
            assertThat(result).containsKeys("BP", "WT");
        }
    }

    // ========================================================================
    // findDistinctMeasuringInstructionsByTypes
    // ========================================================================

    @Nested
    @DisplayName("findDistinctMeasuringInstructionsByTypes")
    @Tag("read")
    class FindDistinctMeasuringInstructionsByTypes {

        @Test
        @DisplayName("should return each stored instruction of the type once, including legacy ones")
        void shouldReturnDistinctInstructions_forType() {
            // Given: AACP readings saved before and after its instruction changed, plus another type
            Measurement legacy = createMeasurement(DEMO_NO, "AACP", "Yes", lastWeek);
            legacy.setMeasuringInstruction("Yes/No");
            entityManager.persist(legacy);
            Measurement legacyAgain = createMeasurement(DEMO_NO_2, "AACP", "No", lastWeek);
            legacyAgain.setMeasuringInstruction("Yes/No");
            entityManager.persist(legacyAgain);
            Measurement current = createMeasurement(DEMO_NO, "AACP", "Provided", today);
            current.setMeasuringInstruction("Provided/Revised/Reviewed");
            entityManager.persist(current);
            Measurement other = createMeasurement(DEMO_NO, "SKST", "Yes", today);
            other.setMeasuringInstruction("Smoking status");
            entityManager.persist(other);
            entityManager.flush();

            // When
            Map<String, List<String>> result = measurementDao.findDistinctMeasuringInstructionsByTypes(
                    List.of("AACP", "SKST", "NOPE"));

            // Then: one query answers every type; a type without readings has no entry
            assertThat(result).containsOnlyKeys("AACP", "SKST");
            assertThat(result.get("AACP")).containsExactlyInAnyOrder("Yes/No", "Provided/Revised/Reviewed");
            assertThat(result.get("SKST")).containsExactly("Smoking status");
        }

        @Test
        @DisplayName("should return an empty map for no types or types without readings")
        void shouldReturnEmpty_whenTypesHaveNoReadings() {
            assertThat(measurementDao.findDistinctMeasuringInstructionsByTypes(List.of())).isEmpty();
            assertThat(measurementDao.findDistinctMeasuringInstructionsByTypes(List.of("NOPE"))).isEmpty();
        }
    }

    // ========================================================================
    // LOINC lookups and text results (#6122)
    // ========================================================================

    @Nested
    @DisplayName("LOINC lookups and text results")
    class TextResults {

        private Measurement labResult(String value, String labNo, boolean filedAsText) {
            return labResult(DEMO_NO, value, labNo, "0-0", filedAsText);
        }

        private Measurement labResult(int demographic, String value, String labNo, String position, boolean filedAsText) {
            Measurement m = createAndPersist(demographic, "FAKE-GLUC", value, new Date());
            persistExtension(m.getId(), "lab_no", labNo);
            persistExtension(m.getId(), "identifier", "FAKE-3007");
            persistExtension(m.getId(), "abnormal", "N");
            persistExtension(m.getId(), "other_id", position);
            if (filedAsText) {
                persistExtension(m.getId(), MeasurementsExt.VALUE_TYPE_KEY, MeasurementsExt.TEXT_VALUE_TYPE);
            }
            return m;
        }

        private void persistExtension(int measurementId, String key, String value) {
            MeasurementsExt extension = new MeasurementsExt(measurementId);
            extension.setKeyVal(key);
            extension.setVal(value);
            entityManager.persist(extension);
        }

        @BeforeEach
        void mapTheIdentifier() {
            io.github.carlos_emr.carlos.commn.model.MeasurementMap map = new io.github.carlos_emr.carlos.commn.model.MeasurementMap();
            map.setIdentCode("FAKE-3007");
            map.setLoincCode("FAKE-14771-0");
            map.setName("FAKE GLUCOSE");
            map.setLabType("FAKE");
            entityManager.persist(map);
            labResult("Pending", "9001", true);
            labResult("5.7", "9002", false);
            entityManager.flush();
        }

        @Test
        @DisplayName("should return the text marker only for the result filed as text, one row each")
        void shouldReturnTheTextMarker_forTheResultFiledAsText() {
            List<Object[]> rows = measurementDao.findMeasurementsByDemographicIdAndLocationCode(DEMO_NO, "FAKE-14771-0");

            assertThat(rows).hasSize(2);
            Object[] text = rows.stream().filter(row -> "Pending".equals(row[0])).findFirst().orElseThrow();
            Object[] number = rows.stream().filter(row -> "5.7".equals(row[0])).findFirst().orElseThrow();
            assertThat(text).hasSize(5);
            assertThat(text[2]).isEqualTo("9001");
            assertThat(text[4]).isEqualTo(MeasurementsExt.TEXT_VALUE_TYPE);
            assertThat(number[4]).isNull();
        }

        @Test
        @DisplayName("should return the text marker after the identifier for the lab graphs")
        void shouldReturnTheTextMarker_withTheIdentifierColumn() {
            List<Object[]> rows = measurementDao.findMeasurementsWithIdentifiersByDemographicIdAndLocationCode(DEMO_NO, "FAKE-14771-0");

            assertThat(rows).hasSize(2);
            Object[] text = rows.stream().filter(row -> "Pending".equals(row[0])).findFirst().orElseThrow();
            assertThat(text).hasSize(6);
            assertThat(text[4]).isEqualTo("FAKE-3007");
            assertThat(text[5]).isEqualTo(MeasurementsExt.TEXT_VALUE_TYPE);
            assertThat(rows.stream().filter(row -> "5.7".equals(row[0])).findFirst().orElseThrow()[5]).isNull();
        }

        @Test
        @DisplayName("should list where each result filed as text sits, for this patient only")
        void shouldListTextResultPositions_forThePatientOnly() {
            assertThat(measurementDao.findLabNumbers(DEMO_NO, "FAKE-3007")).containsExactlyInAnyOrder("9001", "9002");
            assertThat(measurementDao.findTextResultPositions(DEMO_NO, "FAKE-3007"))
                    .containsExactly(new Object[]{"9001", "0-0"});
            assertThat(measurementDao.findTextResultPositions(DEMO_NO_2, "FAKE-3007")).isEmpty();
            assertThat(measurementDao.findTextResultPositions(DEMO_NO, "FAKE-OTHER")).isEmpty();
        }

        @Test
        @DisplayName("should name the text result's own position when its report also holds a number for the code")
        void shouldNameOnlyTheTextResultsPosition_whenItsReportAlsoHoldsANumber() {
            labResult(DEMO_NO, "5.9", "9003", "0-0", false);
            labResult(DEMO_NO, "Not detected", "9003", "0-1", true);
            labResult(DEMO_NO_2, "Pending", "9004", "1-0", true);
            entityManager.flush();

            assertThat(measurementDao.findTextResultPositions(DEMO_NO, "FAKE-3007"))
                    .containsExactlyInAnyOrder(new Object[]{"9001", "0-0"}, new Object[]{"9003", "0-1"});
            assertThat(measurementDao.findTextResultPositions(DEMO_NO_2, "FAKE-3007"))
                    .containsExactly(new Object[]{"9004", "1-0"});
        }
    }
}
