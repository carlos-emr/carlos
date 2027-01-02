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

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean;

import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementInfo;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.Date;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;

/**
 * A reading with a NULL comment or observation date must still load for the add/edit measurement
 * page, eForm measurement prefill and renal dosing. {@code measurements.comments} and
 * {@code dateObserved} are nullable, and the legacy {@code Hashtable} result rejects null values,
 * so such a reading used to fail the whole page with a 500.
 *
 * @since 2026-09-24
 */
@Tag("unit")
@Tag("fast")
@Tag("measurement")
class EctMeasurementsDataBeanHandlerUnitTest extends CarlosUnitTestBase {

    private MeasurementDao measurementDao;
    private MeasurementsExtDao extensions;

    @BeforeEach
    void setUp() {
        measurementDao = mock(MeasurementDao.class);
        registerMock(MeasurementDao.class, measurementDao);
        extensions = mock(MeasurementsExtDao.class);
        registerMock(MeasurementsExtDao.class, extensions);
        // Consulted when a type is missing from the cached catalog; empty unless a test adds one.
        measurementTypeDao = mock(MeasurementTypeDao.class);
        registerMock(MeasurementTypeDao.class, measurementTypeDao);
    }

    private MeasurementTypeDao measurementTypeDao;

    /** A clinic text type, e.g. OCR'd ECG reports, with the given rule id ("" for none). */
    private static MeasurementType textType(int id, String validation) {
        MeasurementType type = new MeasurementType();
        ReflectionTestUtils.setField(type, "id", id);
        type.setType("ECGT");
        type.setTypeDisplayName("ECG Report");
        type.setTypeDescription("ECG report text");
        type.setValidation(validation);
        return type;
    }

    private static Measurement ecgReading(int id, Date observed, Date entered) {
        Measurement m = new Measurement();
        ReflectionTestUtils.setField(m, "id", id);
        m.setDemographicId(3);
        m.setType("ECGT");
        m.setDataField("FAKE sinus rhythm, rate " + id + " bpm");
        m.setDateObserved(observed);
        m.setCreateDate(entered);
        return m;
    }

    @Test
    void shouldBatchProvidersAndLimitResults_whenPreviewingAndPagingHistory() {
        MeasurementTypes catalog = mock(MeasurementTypes.class);
        EctMeasurementTypesBean type = mock(EctMeasurementTypesBean.class);
        when(catalog.getByType("ECGT")).thenReturn(type);
        when(type.getValidation()).thenReturn("");
        ProviderDao providers = mock(ProviderDao.class);
        registerMock(ProviderDao.class, providers);
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("FAKE");
        when(providers.getProvidersByIds(List.of("999998"))).thenReturn(List.of(provider));
        var rows = java.util.stream.IntStream.rangeClosed(1, 51).mapToObj(id -> {
            Measurement row = ecgReading(id, new Date(1_000), new Date(1_000));
            row.setProviderNo("999998");
            return row;
        }).toList();
        when(measurementDao.findHistoryPage(3, "ECGT", 0, 51)).thenReturn(rows);
        when(measurementDao.findHistoryPage(3, "ECGT", 0, 1)).thenReturn(rows.subList(0, 1));
        try (var catalogAccess = mockStatic(MeasurementTypes.class)) {
            catalogAccess.when(MeasurementTypes::getInstance).thenReturn(catalog);
            var preview = new EctMeasurementsDataBeanHandler(3, "ECGT", 0, true);
            assertThat(preview.getMeasurementsDataVector()).hasSize(1);
            verifyNoInteractions(extensions, providers);
            var history = new EctMeasurementsDataBeanHandler(3, "ECGT", 0, false);
            assertThat(history.isMoreReadings()).isTrue();
            assertThat(history.getMeasurementsDataVector()).hasSize(50)
                    .extracting(EctMeasurementsDataBean::getProviderFirstName).containsOnly("FAKE");
            verify(providers).getProvidersByIds(List.of("999998"));
        }
    }

    @Test
    @DisplayName("should list a type's readings newest first when its rule names no validations row")
    void shouldListReadingsNewestFirst_whenTypeRuleIsMissing() {
        MeasurementTypes catalog = mock(MeasurementTypes.class);
        EctMeasurementTypesBean type = mock(EctMeasurementTypesBean.class);
        when(catalog.getByType("ECGT")).thenReturn(type);
        when(type.getTypeDisplayName()).thenReturn("ECG Report");
        when(type.getValidation()).thenReturn("");
        ValidationsDao validationsDao = mock(ValidationsDao.class);
        registerMock(ValidationsDao.class, validationsDao);
        registerMock(ProviderDao.class, mock(ProviderDao.class));
        Measurement older = ecgReading(1, new Date(1_000), new Date(1_000));
        older.setProviderNo(" ");
        Measurement newer = ecgReading(2, new Date(5_000), new Date(5_000));
        Measurement undated = ecgReading(3, null, new Date(9_000));
        Measurement sameSecond = ecgReading(4, new Date(5_000), new Date(5_000));
        when(measurementDao.findByType(3, "ECGT")).thenReturn(List.of(older, undated, newer, sameSecond));

        try (var catalogAccess = mockStatic(MeasurementTypes.class)) {
            catalogAccess.when(MeasurementTypes::getInstance).thenReturn(catalog);
            var readings = new EctMeasurementsDataBeanHandler(3, "ECGT", false).getMeasurementsDataVector();

            assertThat(readings).extracting(EctMeasurementsDataBean::getId).containsExactly(4, 2, 1, 3);
            assertThat(readings).extracting(EctMeasurementsDataBean::getTypeDisplayName).containsOnly("ECG Report");
            verifyNoInteractions(validationsDao);
            // No rule, so nothing to plot.
            assertThat(readings).extracting(EctMeasurementsDataBean::getCanPlot).containsOnlyNulls();
        }
    }

    @Test
    void shouldShowPreviewFromStoredType_whenTheValidationCatalogIsUnavailable() {
        MeasurementTypes catalog = mock(MeasurementTypes.class);
        when(catalog.getByType("ECGT")).thenThrow(new IllegalStateException("FAKE validation lookup failed"));
        when(measurementTypeDao.findByType("ECGT")).thenReturn(List.of(textType(41, "11")));
        when(measurementDao.findHistoryPage(3, "ECGT", 0, 1))
                .thenReturn(List.of(ecgReading(5, new Date(0), new Date(0))));
        try (var access = mockStatic(MeasurementTypes.class)) {
            access.when(MeasurementTypes::getInstance).thenReturn(catalog);
            var preview = new EctMeasurementsDataBeanHandler(3, "ECGT", 0, true);
            assertThat(preview.getMeasurementsDataVector()).extracting(EctMeasurementsDataBean::getTypeDisplayName)
                    .containsExactly("ECG Report");
            verify(measurementTypeDao).findByType("ECGT");
        }
    }

    @Test
    void shouldShowFlowsheetReadingsUnderTheirCode_whenTheStoredTypeLookupTimesOut() {
        MeasurementTypes catalog = mock(MeasurementTypes.class);
        when(catalog.shouldUseDirectLookup()).thenReturn(true);
        var timeout = new org.springframework.dao.QueryTimeoutException("FAKE type lookup timeout");
        when(measurementTypeDao.findByType("ECGT")).thenThrow(timeout);
        when(measurementDao.findByType(3, "ECGT")).thenReturn(List.of(ecgReading(5, new Date(0), new Date(0))));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        try (var access = mockStatic(MeasurementTypes.class)) {
            access.when(MeasurementTypes::getInstance).thenReturn(catalog);
            var sheet = new MeasurementFlowSheet();
            sheet.addListItem(new FlowSheetItem(Map.of("measurement_type", "ECGT")));
            sheet.addListItem(new FlowSheetItem(Map.of("measurement_type", "NOPE")));
            var info = new MeasurementInfo("3");
            info.getMeasurements(sheet.getMeasurementList());

            var measurementTypes = new EctMeasurementTypeBeanHandler(measurementTypeDao, mock(ValidationsDao.class));
            assertThat(sheet.getDisplayedItems(info, measurementTypes))
                    .containsExactly(new MeasurementFlowSheet.DisplayedItem("ECGT", "ECGT"));
            var reading = (EctMeasurementsDataBean) info.getMeasurementData("ECGT").get(0);
            assertThat(reading.getId()).isEqualTo(5);
            assertThat(reading.getTypeDisplayName()).isEqualTo("ECGT");
            assertThat(reading.getCanPlot()).isNull();
            assertThat(info.getMeasurementData("NOPE")).isEmpty();
            assertThatThrownBy(() -> new EctMeasurementsDataBeanHandler(3, "ECGT", 0, true)).isSameAs(timeout);
        }
    }

    @Test
    void shouldKeepTheLabelAndNewestReadingsFirst_whenTheValidationJoinTimesOut() {
        MeasurementTypes catalog = mock(MeasurementTypes.class);
        when(measurementTypeDao.findByType("ECGT")).thenReturn(List.of(textType(41, "11")));
        ValidationsDao validations = mock(ValidationsDao.class);
        registerMock(ValidationsDao.class, validations);
        var timeout = new jakarta.persistence.QueryTimeoutException("FAKE validation lookup timeout");
        when(validations.findValidationsBy(3, "ECGT", 11)).thenThrow(timeout);
        when(measurementDao.findByType(3, "ECGT")).thenReturn(List.of(
                ecgReading(1, new Date(0), new Date(0)), ecgReading(2, new Date(1000), new Date(1000))));
        try (var access = mockStatic(MeasurementTypes.class)) {
            access.when(MeasurementTypes::getInstance).thenReturn(catalog);
            var readings = new EctMeasurementsDataBeanHandler(3, "ECGT", false).getMeasurementsDataVector();
            assertThat(readings).extracting(EctMeasurementsDataBean::getId).containsExactly(2, 1);
            assertThat(readings).extracting(EctMeasurementsDataBean::getTypeDisplayName).containsOnly("ECG Report");
            assertThat(readings).extracting(EctMeasurementsDataBean::getCanPlot).containsOnlyNulls();
            verifyNoInteractions(extensions);
            assertThatThrownBy(() -> new EctMeasurementsDataBeanHandler(3, "ECGT")).isSameAs(timeout);
        }
    }

    @Test
    void shouldPropagateReadingFailures_afterAMetadataTimeout() {
        MeasurementTypes catalog = mock(MeasurementTypes.class);
        when(measurementTypeDao.findByType("ECGT")).thenThrow(new jakarta.persistence.QueryTimeoutException());
        var failure = new org.springframework.dao.QueryTimeoutException("FAKE reading timeout");
        when(measurementDao.findByType(3, "ECGT")).thenThrow(failure);
        try (var access = mockStatic(MeasurementTypes.class)) {
            access.when(MeasurementTypes::getInstance).thenReturn(catalog);
            assertThatThrownBy(() -> new EctMeasurementsDataBeanHandler(3, "ECGT", false)).isSameAs(failure);
        }
    }

    @Test
    void shouldPropagateRollbacks_whenLoadingFlowsheetMetadata() {
        MeasurementTypes catalog = mock(MeasurementTypes.class);
        var springRollback = new org.springframework.transaction.UnexpectedRollbackException("FAKE rollback");
        var jpaRollback = new jakarta.persistence.RollbackException("FAKE rollback");
        when(catalog.getByType("ECGT")).thenThrow(springRollback).thenThrow(jpaRollback);
        try (var access = mockStatic(MeasurementTypes.class)) {
            access.when(MeasurementTypes::getInstance).thenReturn(catalog);
            assertThatThrownBy(() -> new EctMeasurementsDataBeanHandler(3, "ECGT", false)).isSameAs(springRollback);
            assertThatThrownBy(() -> new EctMeasurementsDataBeanHandler(3, "ECGT", false)).isSameAs(jpaRollback);
            verifyNoInteractions(measurementTypeDao, measurementDao);
        }
    }

    @Test
    @DisplayName("should find a type added since the catalog was cached")
    void shouldFindType_whenMissingFromCachedCatalog() {
        MeasurementTypes catalog = mock(MeasurementTypes.class);
        ValidationsDao validationsDao = mock(ValidationsDao.class);
        registerMock(ValidationsDao.class, validationsDao);
        registerMock(ProviderDao.class, mock(ProviderDao.class));
        Validations noValidations = new Validations();
        noValidations.setName("No Validations");
        // An older definition first: the newest one (highest id) names the type, as the chart's list does.
        when(measurementTypeDao.findByType("ECGT")).thenReturn(List.of(textType(40, "7"), textType(41, "11")));
        Measurement reading = ecgReading(5, new Date(0), new Date(0));
        when(validationsDao.findValidationsBy(3, "ECGT", 11))
                .thenReturn(Collections.singletonList(new Object[] {noValidations, reading}));

        try (var catalogAccess = mockStatic(MeasurementTypes.class)) {
            catalogAccess.when(MeasurementTypes::getInstance).thenReturn(catalog);
            var readings = new EctMeasurementsDataBeanHandler(3, "ECGT", false).getMeasurementsDataVector();

            assertThat(readings).extracting(EctMeasurementsDataBean::getId).containsExactly(5);
            assertThat(readings).extracting(EctMeasurementsDataBean::getTypeDisplayName).containsExactly("ECG Report");
        }
    }

    @Test
    @DisplayName("should list nothing when the type does not exist")
    void shouldListNothing_whenTypeDoesNotExist() {
        MeasurementTypes catalog = mock(MeasurementTypes.class);
        try (var catalogAccess = mockStatic(MeasurementTypes.class)) {
            catalogAccess.when(MeasurementTypes::getInstance).thenReturn(catalog);
            assertThat(new EctMeasurementsDataBeanHandler(3, "NOPE", false).getMeasurementsDataVector()).isEmpty();
            verifyNoInteractions(measurementDao);
        }
    }

    private static Object[] row(String comments, Date observed) {
        Measurement m = new Measurement();
        m.setDataField("Yes");
        m.setComments(comments);
        m.setDateObserved(observed);
        m.setCreateDate(new Date());
        MeasurementType mt = new MeasurementType();
        mt.setTypeDisplayName("Asthma Action Plan");
        mt.setTypeDescription("Asthma Action Plan");
        Provider p = new Provider();
        p.setFirstName("Pat");
        p.setLastName("Tester");
        return new Object[] {m, mt, p};
    }

    @Test
    void shouldReturnSavedReadingOnlyForTheRequestedPatientAndType_whenEntryMetadataIsUnavailable() {
        Measurement reading = new Measurement();
        reading.setDemographicId(123);
        reading.setType("AACP");
        reading.setProviderNo("0");
        when(measurementDao.find(Integer.valueOf(7))).thenReturn(reading);

        assertThat(EctMeasurementsDataBeanHandler.getSavedReading("7", 123, "AACP")).isSameAs(reading);
        assertThat(EctMeasurementsDataBeanHandler.getSavedReading("7", 124, "AACP")).isNull();
        assertThat(EctMeasurementsDataBeanHandler.getSavedReading("7", 123, "WT")).isNull();
        assertThat(EctMeasurementsDataBeanHandler.getSavedReading("7", 123, null)).isNull();
        assertThat(EctMeasurementsDataBeanHandler.getSavedReading("8", 123, "AACP")).isNull();
    }

    @Test
    @DisplayName("should load a reading by id when its comment and observation date are null")
    void shouldLoadReadingById_whenCommentAndObservedDateAreNull() {
        when(measurementDao.findMeasurementsAndProviders(7))
                .thenReturn(Collections.singletonList(row(null, null)));

        Hashtable<String, Object> data = EctMeasurementsDataBeanHandler.getMeasurementDataById("7");

        assertThat(data).containsEntry("value", "Yes");
        assertThat(data.get("comments")).isNull();
        assertThat(data.get("dateObserved_date")).isNull();
        assertThat(data).containsEntry("provider_last", "Tester");
    }

    @Test
    @DisplayName("should keep every present field of the latest reading")
    void shouldKeepPresentFields_forLatestReading() {
        Date observed = new Date(0);
        Object[] r = row("reviewed", observed);
        // getLast's query returns (measurement, provider, type).
        when(measurementDao.findMeasurementsAndProvidersByDemoAndType(3, "AACP"))
                .thenReturn(new Object[] {r[0], r[2], r[1]});

        Hashtable<String, Object> data = EctMeasurementsDataBeanHandler.getLast("3", "AACP");

        assertThat(data).containsEntry("comments", "reviewed");
        assertThat(data).containsEntry("dateObserved_date", observed);
        assertThat(data).containsEntry("typeDisplayName", "Asthma Action Plan");
    }

    @Test
    void shouldLoadSourceLabsInOneBatch_withManualReadingsUnlinked() {
        Object[] lab = reading(7);
        Object[] manual = reading(8);
        when(measurementDao.findMeasurementsAndProvidersByType("A1C", 3)).thenReturn(List.of(lab, manual));
        when(extensions.findByMeasurementIdsAndKey(anyList(), eq("lab_no"))).thenReturn(List.of(
                extension(7, "lab_no", "216"), extension(8, "unit", "%")));

        List<EctMeasurementsDataBean> readings = EctMeasurementsDataBeanHandler.getMeasurementObjectByType("A1C", 3);

        assertThat(readings).extracting(EctMeasurementsDataBean::getSourceLabNo).containsExactly(216, null);
        verify(extensions).findByMeasurementIdsAndKey(argThat(ids -> ids.size() == 2 && ids.containsAll(List.of(7, 8))), eq("lab_no"));
    }

    @Test
    void shouldIgnoreLabIdentities_whenInvalid() {
        when(measurementDao.findMeasurementsAndProvidersByType("A1C", 3))
                .thenReturn(Collections.singletonList(reading(7)));
        for (String value : new String[] {null, "", "0", "-1", "2147483648", "216&other=1", "<script>"}) {
            when(extensions.findByMeasurementIdsAndKey(anyList(), eq("lab_no")))
                    .thenReturn(List.of(extension(7, "lab_no", value)));
            assertThat(EctMeasurementsDataBeanHandler.getMeasurementObjectByType("A1C", 3).get(0).getSourceLabNo())
                    .as("invalid source lab %s", value).isNull();
        }
    }

    @Test
    void shouldNotQueryExtensions_whenHistoryIsEmpty() {
        assertThat(EctMeasurementsDataBeanHandler.getMeasurementObjectByType("A1C", 3)).isEmpty();
        verifyNoInteractions(extensions);
    }

    @Test
    void shouldIncludeSourceLab_inDisplayHistory() {
        MeasurementTypes catalog = mock(MeasurementTypes.class);
        EctMeasurementTypesBean type = mock(EctMeasurementTypesBean.class);
        when(catalog.getByType("A1C")).thenReturn(type);
        when(type.getValidation()).thenReturn("1");
        ValidationsDao validationsDao = mock(ValidationsDao.class);
        registerMock(ValidationsDao.class, validationsDao);
        ProviderDao providers = mock(ProviderDao.class);
        registerMock(ProviderDao.class, providers);
        Validations validation = new Validations();
        validation.setName("A1C");
        Object[] row = reading(7);
        validation.setNumeric(true);
        when(validationsDao.find(1)).thenReturn(validation);
        when(measurementDao.findHistoryPage(3, "A1C", 50, 51)).thenReturn(List.of((Measurement) row[0]));
        when(validationsDao.findValidationsBy(3, "A1C", 1))
                .thenReturn(Collections.singletonList(new Object[] {validation, row[0]}));
        when(extensions.findByMeasurementIdsAndKey(List.of(7), "lab_no"))
                .thenReturn(List.of(extension(7, "lab_no", "216")));

        try (var catalogAccess = mockStatic(MeasurementTypes.class)) {
            catalogAccess.when(MeasurementTypes::getInstance).thenReturn(catalog);
            var page = new EctMeasurementsDataBeanHandler(3, "A1C", 50, false);
            assertThat(page.isMoreReadings()).isFalse();
            assertThat(page.getMeasurementsDataVector()).extracting(EctMeasurementsDataBean::getCanPlot)
                    .containsExactly("true");
            assertThat(page.getMeasurementsDataVector()).extracting(EctMeasurementsDataBean::getSourceLabNo)
                    .containsExactly(216);
            assertThat(new EctMeasurementsDataBeanHandler(3, "A1C").getMeasurementsDataVector())
                    .extracting(EctMeasurementsDataBean::getSourceLabNo).containsExactly(216);
        }
    }

    @Test
    void shouldPreserveReportReading_withoutLoadingSourceProvenance() {
        MeasurementTypes catalog = mock(MeasurementTypes.class);
        EctMeasurementTypesBean type = mock(EctMeasurementTypesBean.class);
        when(catalog.getByType("A1C")).thenReturn(type);
        when(type.getValidation()).thenReturn("1");
        ValidationsDao validations = mock(ValidationsDao.class);
        registerMock(ValidationsDao.class, validations);
        registerMock(ProviderDao.class, mock(ProviderDao.class));
        Validations validation = new Validations();
        validation.setName("A1C");
        Object[] row = reading(7);
        when(validations.findValidationsBy(3, "A1C", 1))
                .thenReturn(Collections.singletonList(new Object[] {validation, row[0]}));
        try (var catalogAccess = mockStatic(MeasurementTypes.class)) {
            catalogAccess.when(MeasurementTypes::getInstance).thenReturn(catalog);
            var readings = new EctMeasurementsDataBeanHandler(3, "A1C", false).getMeasurementsDataVector();
            assertThat(readings).hasSize(1);
            assertThat(readings).extracting(EctMeasurementsDataBean::getDataField).containsExactly("Yes");
            assertThat(readings).extracting(EctMeasurementsDataBean::getSourceLabNo).containsExactly((Integer) null);
            verifyNoInteractions(extensions);
        }
    }

    private static Object[] reading(int id) {
        Object[] r = row("reviewed", new Date(0));
        Measurement measurement = (Measurement) r[0];
        ReflectionTestUtils.setField(measurement, "id", id);
        measurement.setDemographicId(3);
        measurement.setType("A1C");
        return r;
    }

    @Test
    void shouldBatchProvenance_acrossEveryFlowsheetType() {
        MeasurementTypes catalog = mock(MeasurementTypes.class);
        EctMeasurementTypesBean type = mock(EctMeasurementTypesBean.class);
        when(type.getValidation()).thenReturn("1");
        when(catalog.getByType("A1C")).thenReturn(type);
        when(catalog.getByType("SCR")).thenReturn(type);
        ValidationsDao validationsDao = mock(ValidationsDao.class);
        registerMock(ValidationsDao.class, validationsDao);
        registerMock(ProviderDao.class, mock(ProviderDao.class));
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        Validations validation = new Validations();
        validation.setName("Numeric");
        Object[] a1c = reading(7);
        Object[] scr = reading(8);
        ((Measurement) scr[0]).setType("SCR");
        when(validationsDao.findValidationsBy(3, "A1C", 1))
                .thenReturn(Collections.singletonList(new Object[] {validation, a1c[0]}));
        when(validationsDao.findValidationsBy(3, "SCR", 1))
                .thenReturn(Collections.singletonList(new Object[] {validation, scr[0]}));
        when(extensions.findByMeasurementIdsAndKey(anyList(), eq("lab_no")))
                .thenReturn(List.of(extension(7, "lab_no", "216"), extension(8, "lab_no", "217")));

        try (var catalogAccess = mockStatic(MeasurementTypes.class)) {
            catalogAccess.when(MeasurementTypes::getInstance).thenReturn(catalog);
            MeasurementInfo info = new MeasurementInfo("3");
            info.getMeasurements(List.of("A1C", "SCR", "EMPTY"));
            assertThat(((EctMeasurementsDataBean) info.getMeasurementData("A1C").get(0)).getSourceLabNo()).isEqualTo(216);
            assertThat(((EctMeasurementsDataBean) info.getMeasurementData("SCR").get(0)).getSourceLabNo()).isEqualTo(217);
            assertThat(info.getMeasurementData("EMPTY")).isEmpty();
            verify(extensions).findByMeasurementIdsAndKey(
                    argThat(ids -> ids.size() == 2 && ids.containsAll(List.of(7, 8))), eq("lab_no"));
        }
    }

    private static MeasurementsExt extension(int measurementId, String key, String value) {
        MeasurementsExt extension = new MeasurementsExt(measurementId);
        extension.setKeyVal(key);
        extension.setVal(value);
        return extension;
    }
}
