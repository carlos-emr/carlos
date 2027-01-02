/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementHistoryPersister;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The history of a patient's readings: what the pages get, whose readings they are, and the deletion.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("measurement")
@DisplayName("MeasurementHistoryController")
class MeasurementHistoryControllerUnitTest extends CarlosUnitTestBase {

    private static final String HISTORY = "/encounter/oscarMeasurements/SetupDisplayHistory";
    private static final String INDEX = "/encounter/oscarMeasurements/SetupHistoryIndex";
    private static final String DELETE = "/encounter/oscarMeasurements/DeleteData";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final MeasurementTypeDao types = mock(MeasurementTypeDao.class);
    private final MeasurementDao measurements = mock(MeasurementDao.class);
    private final MeasurementsDeletedDao copies = mock(MeasurementsDeletedDao.class);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        pages = PageServletFixture.with(rights, MeasurementHistoryController.class,
                () -> new MeasurementHistoryController(rights, types,
                        new MeasurementHistoryPersister(measurements, copies),
                        new CarlosMeasurementHistoryViewModelAssembler(rights)));
        when(rights.hasPrivilege(any(), eq("_measurement"), eq("d"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_measurement"), eq("r"), eq("42"))).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_measurement"), eq("d"), eq("42"))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        when(types.findByType("BP")).thenReturn(List.of(new MeasurementType()));
        createAndRegisterMock(DemographicCustDao.class);
        createAndRegisterMock(DemographicManager.class);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @ParameterizedTest
    @CsvSource({",0,0", "2,2,100"})
    void shouldShowOnePageOfTheReadings_forAKindOfReading(String asked, int page, int firstReading) throws Exception {
        MockHttpServletRequest request = request("GET", HISTORY, "demographicNo", "0042", "type", "BP");
        if (asked != null) {
            request.setParameter("historyPage", asked);
        }
        List<List<?>> loaded = new ArrayList<>();
        try (var readings = mockConstruction(EctMeasurementsDataBeanHandler.class,
                (handler, context) -> loaded.add(context.arguments()))) {

            assertThat(pages.send(request).getForwardedUrl())
                    .isEqualTo("/WEB-INF/jsp/encounter/oscarMeasurements/DisplayHistory.jsp");

            assertThat(loaded).containsExactly(List.of(42, "BP", firstReading, false));
            CarlosMeasurementHistoryViewModel.HistoryPage model =
                    (CarlosMeasurementHistoryViewModel.HistoryPage) request.getAttribute("page");
            assertThat(model).isNotNull();
            assertThat(model.demographicNo()).isEqualTo(42);
            assertThat(model.type()).isEqualTo("BP");
            assertThat(model.historyPage()).isEqualTo(page);
            assertThat(model.pageNumber()).isEqualTo(page + 1);
            assertThat(readings.constructed()).hasSize(1);
        }
    }

    @ParameterizedTest
    @CsvSource({",0", "'',0", "'\"><script>alert(1)</script>',0", "BP,-1", "BP,bad", "BP,2147483647"})
    void shouldAnswer400_forAHistoryThatCannotBe(String type, String page) throws Exception {
        MockHttpServletRequest request = request("GET", HISTORY, "demographicNo", "42", "historyPage", page);
        if (type != null) {
            request.setParameter("type", type);
        }

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("page")).isNull();
    }

    @Test
    void shouldListTheKindsOfReadings_ofThePatient() throws Exception {
        MockHttpServletRequest request = request("GET", INDEX, "demographic_no", "42");
        List<List<?>> loaded = new ArrayList<>();
        try (var readings = mockConstruction(EctMeasurementsDataBeanHandler.class,
                (handler, context) -> loaded.add(context.arguments()))) {

            assertThat(pages.send(request).getForwardedUrl())
                    .isEqualTo("/WEB-INF/jsp/encounter/oscarMeasurements/HistoryIndex.jsp");

            assertThat(loaded).containsExactly(List.of(42));
            CarlosMeasurementHistoryViewModel.IndexPage model =
                    (CarlosMeasurementHistoryViewModel.IndexPage) request.getAttribute("page");
            assertThat(model).isNotNull();
            assertThat(model.demographicNo()).isEqualTo(42);
            assertThat(model.demo()).isEqualTo("42");
            assertThat(readings.constructed()).hasSize(1);
        }
    }

    @Test
    void shouldDeleteTheTickedReadings_andKeepACopyOfEach() throws Exception {
        store(5, 42);
        store(6, 42);
        MockHttpServletRequest request = request("POST", DELETE, "demographicNo", "0042", "type", "BP & HR");
        request.setParameter("deleteCheckbox", "5", "6");
        request.setRemoteAddr("192.0.2.7");

        assertThat(pages.send(request).getRedirectedUrl()).isEqualTo(
                "/carlos/encounter/oscarMeasurements/SetupDisplayHistory?type=BP+%26+HR&demographicNo=42");

        ArgumentCaptor<MeasurementsDeleted> kept = ArgumentCaptor.forClass(MeasurementsDeleted.class);
        verify(copies, times(2)).persist(kept.capture());
        assertThat(kept.getAllValues()).extracting(MeasurementsDeleted::getOriginalId).containsExactly(5, 6);
        verify(measurements).remove((Object) 5);
        verify(measurements).remove((Object) 6);
        // The log names a reading by its number: neither the value nor the comment.
        for (String id : List.of("5", "6")) {
            logActionMock.verify(() -> LogAction.addLog("999998", LogConst.DELETE, LogConst.CON_MEASUREMENT, id,
                    "192.0.2.7", "42"));
        }
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldCloseThePage_whenTheReadingWasNotTickedInAHistory() throws Exception {
        store(5, 42);

        MockHttpServletResponse response = pages.send(request("POST", DELETE, "demographicNo", "42", "deleteCheckbox", "5"));

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/encounter/oscarMeasurements/close.jsp");
        verify(measurements).remove((Object) 5);
    }

    @ParameterizedTest
    @CsvSource({"5,7", "7,5"})
    void shouldDeleteNothing_whenOneOfTheReadingsIsAnotherPatients(String first, String second) throws Exception {
        store(5, 42);
        store(7, 43);
        MockHttpServletRequest request = request("POST", DELETE, "demographicNo", "42", "type", "BP");
        request.setParameter("deleteCheckbox", first, second);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNothingDeleted();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "9"})
    void shouldGoBackToTheHistory_whenNothingIsLeftToDelete(String ticked) throws Exception {
        MockHttpServletRequest request = request("POST", DELETE, "demographicNo", "42", "type", "BP");
        if (ticked != null) {
            request.setParameter("deleteCheckbox", ticked);
        }

        assertThat(pages.send(request).getRedirectedUrl())
                .isEqualTo("/carlos/encounter/oscarMeasurements/SetupDisplayHistory?type=BP&demographicNo=42");
        verifyNothingDeleted();
    }

    @ParameterizedTest
    @CsvSource({"GET," + HISTORY, "GET," + INDEX, "POST," + DELETE})
    void shouldAnswer400_whenTheRequestDoesNotNameOnePatient(String method, String address) throws Exception {
        for (List<String> patient : List.of(List.<String>of(), List.of("demographicNo", ""),
                List.of("demographicNo", "2147483648"), List.of("demographicNo", "42", "demographic_no", "43"))) {
            MockHttpServletRequest request = request(method, address, patient.toArray(String[]::new));
            request.setParameter("type", "BP");

            assertThat(pages.send(request).getStatus()).as("patient %s", patient).isEqualTo(400);
        }
        verifyNoInteractions(types, measurements, copies);
    }

    @ParameterizedTest
    @CsvSource({"GET," + HISTORY + ",r", "GET," + INDEX + ",r", "POST," + DELETE + ",d"})
    void shouldAnswer403_withoutTheRightForThisPatient(String method, String address, String right) throws Exception {
        when(rights.hasPrivilege(any(), eq("_measurement"), eq(right), eq("42"))).thenReturn(false);

        assertRefused(request(method, address, "demographicNo", "42", "type", "BP", "deleteCheckbox", "5"));
    }

    @ParameterizedTest
    @CsvSource({"GET," + HISTORY, "GET," + INDEX, "POST," + DELETE})
    void shouldAnswer403_whenTheRecordIsLockedForTheUser(String method, String address) throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(false);

        assertRefused(request(method, address, "demographicNo", "42", "type", "BP", "deleteCheckbox", "5"));
    }

    private void assertRefused(MockHttpServletRequest request) throws Exception {
        assertThat(pages.send(request).getStatus()).isEqualTo(403);
        verifyNoInteractions(types, measurements, copies);
    }

    private MockHttpServletRequest request(String method, String address, String... fields) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        for (int i = 0; i < fields.length; i += 2) {
            request.setParameter(fields[i], fields[i + 1]);
        }
        return request;
    }

    private void store(int id, int patient) {
        Measurement reading = new Measurement();
        ReflectionTestUtils.setField(reading, "id", id);
        reading.setDemographicId(patient);
        when(measurements.find((Object) id)).thenReturn(reading);
    }

    private void verifyNothingDeleted() {
        verify(measurements, never()).remove(any(Object.class));
        verify(measurements, never()).remove(anyInt());
        verifyNoInteractions(copies);
        logActionMock.verifyNoInteractions();
    }
}
