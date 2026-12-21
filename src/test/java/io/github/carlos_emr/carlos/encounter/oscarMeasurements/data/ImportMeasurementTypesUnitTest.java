/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.EctFindMeasurementTypeUtil;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.lang.reflect.Field;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.MockedStatic;

/**
 * Reads a measurement export document (the shape {@code ExportMeasurementType} writes) through
 * {@link ImportMeasurementTypes#importMeasurements(java.io.InputStream)}.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@Isolated("Static mocks of the measurement type helper and catalog")
class ImportMeasurementTypesUnitTest extends CarlosUnitTestBase {

    private MeasurementTypeDao measurementTypeDao;

    /**
     * {@link EctFindMeasurementTypeUtil} reads its DAO into a static field when the class is
     * initialised, and Mockito's {@code mockStatic} initialises it. The DAO is therefore
     * registered with the base's {@code SpringUtils} mock before any static mock of the helper,
     * so the field never holds {@code null}.
     */
    @BeforeEach
    void registerMeasurementTypeDao() {
        measurementTypeDao = mock(MeasurementTypeDao.class);
        registerMock(MeasurementTypeDao.class, measurementTypeDao);
    }

    /**
     * Drops this test's DAO from the helper's static field if this test is what initialised the
     * class, so a later test in the same JVM never sees a stale mock. A field that holds anything
     * else (the real DAO from an earlier initialisation) is left alone.
     */
    @AfterEach
    void releaseMeasurementTypeDao() throws ReflectiveOperationException {
        Field dao = EctFindMeasurementTypeUtil.class.getDeclaredField("dao");
        dao.setAccessible(true);
        if (dao.get(null) == measurementTypeDao) {
            dao.set(null, null);
        }
    }

    private static final String EXPORT =
            "<measurements>"
                    + "<measurement type='FAKEKNOWN' typeDesc='FAKE known' typeDisplayName='FAKE Known'"
                    + " measuringInstrc='FAKE instrument one'>"
                    + "<validationRule name='FAKE rule one' maxValue='10' minValue='1' isDate='0'"
                    + " isNumeric='1' regularExp='' maxLength='5' minLength='1'/></measurement>"
                    + "<measurement type='FAKENEW' typeDesc='FAKE new' typeDisplayName='FAKE New'"
                    + " measuringInstrc='FAKE instrument two'>"
                    + "<validationRule name='FAKE rule two' isDate='1'/></measurement>"
                    + "</measurements>";

    private static ByteArrayInputStream stream(String xml) {
        return new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void shouldAddOnlyUnknownMeasurementTypes_whenImportingAnExportDocument() throws Exception {
        List<String[]> added = new ArrayList<>();
        try (MockedStatic<EctFindMeasurementTypeUtil> util =
                        mockStatic(EctFindMeasurementTypeUtil.class);
                MockedStatic<MeasurementTypes> catalog = mockStatic(MeasurementTypes.class)) {
            MeasurementTypes shared = mock(MeasurementTypes.class);
            catalog.when(MeasurementTypes::getInstance).thenReturn(shared);
            util.when(() -> EctFindMeasurementTypeUtil.measurementTypeKeyIsFound(any()))
                    .thenAnswer(
                            call ->
                                    "FAKEKNOWN"
                                            .equals(
                                                    ((EctMeasurementTypesBean) call.getArgument(0))
                                                            .getType()));
            util.when(() -> EctFindMeasurementTypeUtil.addMeasurementType(any(), anyString()))
                    .thenAnswer(
                            call -> {
                                EctMeasurementTypesBean mtb = call.getArgument(0);
                                var rule = mtb.getValidationRules().get(0);
                                added.add(
                                        new String[] {
                                            mtb.getType(),
                                            mtb.getTypeDesc(),
                                            mtb.getTypeDisplayName(),
                                            mtb.getMeasuringInstrc(),
                                            rule.getName(),
                                            rule.getMaxValue(),
                                            call.getArgument(1)
                                        });
                                return null;
                            });

            new ImportMeasurementTypes().importMeasurements(stream(EXPORT));

            assertThat(added)
                    .hasSize(1)
                    .first()
                    .satisfies(
                            row ->
                                    assertThat(row)
                                            .containsExactly(
                                                    "FAKENEW",
                                                    "FAKE new",
                                                    "FAKE New",
                                                    "FAKE instrument two",
                                                    "FAKE rule two",
                                                    null,
                                                    ""));
            org.mockito.Mockito.verify(shared, times(1)).reInit();
        }
    }

    @Test
    void shouldNotReloadCatalog_whenEveryMeasurementTypeIsAlreadyKnown() throws Exception {
        try (MockedStatic<EctFindMeasurementTypeUtil> util =
                        mockStatic(EctFindMeasurementTypeUtil.class);
                MockedStatic<MeasurementTypes> catalog = mockStatic(MeasurementTypes.class)) {
            util.when(() -> EctFindMeasurementTypeUtil.measurementTypeKeyIsFound(any()))
                    .thenReturn(true);

            new ImportMeasurementTypes().importMeasurements(stream(EXPORT));

            util.verify(() -> EctFindMeasurementTypeUtil.addMeasurementType(any(), anyString()), never());
            catalog.verify(MeasurementTypes::getInstance, never());
        }
    }

    @Test
    void shouldRefuseDocument_whenItDeclaresADoctype() {
        assertThatThrownBy(
                        () ->
                                new ImportMeasurementTypes()
                                        .importMeasurements(
                                                stream(
                                                        "<!DOCTYPE measurements [<!ENTITY fake 'FAKE'>]>"
                                                                + "<measurements/>")))
                .isInstanceOf(Exception.class);
    }
}
