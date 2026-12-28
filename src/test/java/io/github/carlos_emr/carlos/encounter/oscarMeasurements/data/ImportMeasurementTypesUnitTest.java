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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.EctFindMeasurementTypeUtil;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.MockedStatic;
import org.xml.sax.SAXParseException;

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
     * Replaces this test's DAO in the helper's static field, if this test is what put it there,
     * with a proxy that looks the DAO up through {@code SpringUtils} on every call. The helper
     * reads its field only once and never reloads it, so a {@code null} would break every later
     * real lookup in the JVM and a bare mock would answer for this test. The proxy makes a later
     * test behave as if the helper had been initialised under whatever {@code SpringUtils}
     * context is active when it runs. A field holding anything else (the real DAO from an
     * earlier initialisation) is left alone.
     */
    @AfterEach
    void releaseMeasurementTypeDao() throws ReflectiveOperationException {
        Field dao = EctFindMeasurementTypeUtil.class.getDeclaredField("dao");
        dao.setAccessible(true);
        if (dao.get(null) == measurementTypeDao) {
            dao.set(
                    null,
                    Proxy.newProxyInstance(
                            MeasurementTypeDao.class.getClassLoader(),
                            new Class<?>[] {MeasurementTypeDao.class},
                            (proxy, method, args) -> {
                                try {
                                    return method.invoke(
                                            SpringUtils.getBean(MeasurementTypeDao.class), args);
                                } catch (InvocationTargetException e) {
                                    throw e.getCause();
                                }
                            }));
        }
    }

    @Test
    void shouldLookUpThroughCurrentDao_afterCleanupReleasedTheHelper() throws Exception {
        Field dao = EctFindMeasurementTypeUtil.class.getDeclaredField("dao");
        dao.setAccessible(true);
        // Keep whatever an earlier initialisation cached, so this test cannot cost a later one
        // a usable DAO; a null or this test's own mock is not worth restoring.
        Object previous = dao.get(null);
        try {
            // Make this test the one that "initialised" the helper, whatever ran before it.
            try (var _ = mockStatic(EctFindMeasurementTypeUtil.class)) {
                dao.set(null, measurementTypeDao);
            }
            releaseMeasurementTypeDao();

            MeasurementTypeDao later = mock(MeasurementTypeDao.class);
            registerMock(MeasurementTypeDao.class, later);
            EctMeasurementTypesBean bean = new EctMeasurementTypesBean();
            bean.setType("FAKELATER");

            assertThat(EctFindMeasurementTypeUtil.measurementTypeKeyIsFound(bean)).isFalse();
            verify(later).findByType("FAKELATER");
            verifyNoInteractions(measurementTypeDao);
        } finally {
            if (previous != null && previous != measurementTypeDao) {
                dao.set(null, previous);
            }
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
    void shouldRefreshAlreadySavedTypes_whenALaterLookupTimesOut() {
        try (var util = mockStatic(EctFindMeasurementTypeUtil.class);
                var catalog = mockStatic(MeasurementTypes.class)) {
            MeasurementTypes shared = mock(MeasurementTypes.class);
            catalog.when(MeasurementTypes::getInstance).thenReturn(shared);
            var timeout = new org.springframework.dao.QueryTimeoutException("FAKE timeout");
            util.when(() -> EctFindMeasurementTypeUtil.measurementTypeKeyIsFound(any()))
                    .thenReturn(false)
                    .thenThrow(timeout);

            assertThatThrownBy(() -> new ImportMeasurementTypes().importMeasurements(stream(EXPORT)))
                    .isSameAs(timeout);
            util.verify(() -> EctFindMeasurementTypeUtil.addMeasurementType(any(), anyString()));
            verify(shared).reInit();
        }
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
            verify(shared, times(1)).reInit();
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
                .isInstanceOf(SAXParseException.class)
                .hasMessageContaining("DOCTYPE");
        verifyNoInteractions(measurementTypeDao);
    }
}
