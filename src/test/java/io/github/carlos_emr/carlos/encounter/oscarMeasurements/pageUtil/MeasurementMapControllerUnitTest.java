/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.RecycleBin;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementMapService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("measurement")
class MeasurementMapControllerUnitTest extends CarlosUnitTestBase {

    private static final String WEIGHT = "WT,FLOWSHEET,FAKE Weight, adult";

    private MeasurementMapDao mappings;
    private RecycleBinDao recycleBin;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        mappings = createAndRegisterMock(MeasurementMapDao.class);
        recycleBin = createAndRegisterMock(RecycleBinDao.class);
        MeasurementsExtDao measurementsExtDao = createAndRegisterMock(MeasurementsExtDao.class);
        io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeLoader measurementTypeLoader =
                createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeLoader.class);
        registerMock(MeasurementMapService.class, new MeasurementMapService(mappings, recycleBin));
        registerMock(CarlosMeasurementMapViewModelAssembler.class,
                new CarlosMeasurementMapViewModelAssembler(mappings, measurementsExtDao, measurementTypeLoader));
        SecurityInfoManager rights = createAndRegisterMock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin.measurements"), eq("w"), isNull())).thenReturn(true);
        when(mappings.findByLoincCodeAndLabType(any(), any())).thenReturn(List.of());
        pages = PageServletFixture.withRegisteredMocks(MeasurementMapController.class);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @ParameterizedTest
    @CsvSource({"AddMeasurementMap,addMeasurementMap", "RemoveMeasurementMap,removeMeasurementMap"})
    void shouldShowThePage_withoutAnOutcome(String address, String page) throws Exception {
        assertThat(outcome(request("GET", address, "searchstring", "FAKE"), page)).isNull();
        verifyNothingChanged();
    }

    @ParameterizedTest
    @CsvSource({"AddMeasurementMap,addMeasurementMap", "NewMeasurementMap,newMeasurementMap"})
    void shouldMapTheCode_keepingCommasInItsName(String address, String page) throws Exception {
        assertThat(outcome(request("POST", address, "identifier", WEIGHT, "loinc_code", "X12345"), page))
                .isEqualTo("success");

        MeasurementMap stored = stored();
        assertThat(stored.getIdentCode()).isEqualTo("WT");
        assertThat(stored.getLabType()).isEqualTo("FLOWSHEET");
        assertThat(stored.getName()).isEqualTo("FAKE Weight, adult");
        assertThat(stored.getLoincCode()).isEqualTo("X12345");
    }

    @ParameterizedTest
    @CsvSource({"0,0", "'WT,FLOWSHEET,FAKE Weight',0", "0,X12345", "'WT,FLOWSHEET,FAKE Weight',''"})
    void shouldReportFailure_whenACodeIsNotSelected(String identifier, String loinc) throws Exception {
        assertThat(outcome(request("POST", "AddMeasurementMap", "identifier", identifier, "loinc_code", loinc),
                "addMeasurementMap")).isEqualTo("failure");
        verifyNothingChanged();
    }

    @Test
    void shouldReportTheConflict_whenTheLaboratoryHasTheLoincCodeAlready() throws Exception {
        when(mappings.findByLoincCodeAndLabType("X12345", "FLOWSHEET")).thenReturn(List.of(new MeasurementMap()));

        assertThat(outcome(request("POST", "AddMeasurementMap", "identifier", WEIGHT, "loinc_code", "X12345"),
                "addMeasurementMap")).isEqualTo("failedcheck");
        verifyNothingChanged();
    }

    @Test
    void shouldRemoveTheRow_andKeepWhoDidIt() throws Exception {
        existing(12);

        assertThat(outcome(request("POST", "RemoveMeasurementMap", "id", "12", "provider_no", "1"),
                "removeMeasurementMap")).isEqualTo("success");

        verify(mappings).remove(12);
        ArgumentCaptor<RecycleBin> kept = ArgumentCaptor.forClass(RecycleBin.class);
        verify(recycleBin).persist(kept.capture());
        assertThat(kept.getValue().getProviderNo()).isEqualTo("999998");
    }

    @Test
    void shouldReportFailure_whenNoRowIsNamed() throws Exception {
        assertThat(outcome(request("POST", "RemoveMeasurementMap", "id", ""), "removeMeasurementMap"))
                .isEqualTo("failure");
        verifyNothingChanged();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1;2", "12345678901"})
    void shouldAnswer400_forARowThatCannotBe(String id) throws Exception {
        assertThat(pages.send(request("POST", "RemoveMeasurementMap", "id", id)).getStatus()).isEqualTo(400);
        verifyNothingChanged();
    }

    @Test
    void shouldWriteTheNewRow_beforeItRemovesTheOldOne() throws Exception {
        existing(12);

        assertThat(outcome(remap(), "remapMeasurementMap")).isEqualTo("success");

        assertThat(stored().getLoincCode()).isEqualTo("X67890");
        var order = inOrder(mappings);
        order.verify(mappings).persist(any());
        order.verify(mappings).remove(12);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "", " "})
    void shouldKeepTheRow_whenNoNewCodeIsSelected(String loinc) throws Exception {
        MockHttpServletRequest request = remap();
        request.setParameter("loinc_code", loinc);

        assertThat(outcome(request, "remapMeasurementMap")).isEqualTo("failure");
        verifyNothingChanged();
    }

    @ParameterizedTest
    @ValueSource(strings = {"id", "identifier", "name", "type", "loinc_code"})
    void shouldKeepTheRow_whenAFieldOfTheNewOneIsMissing(String missing) throws Exception {
        MockHttpServletRequest request = remap();
        request.removeParameter(missing);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNothingChanged();
    }

    @Test
    void shouldDeclareTransactional_onMeasurementMapServiceWriteMethods() throws Exception {
        assertThat(MeasurementMapService.class.getMethod("map", String.class, String.class, String.class, String.class)
                .isAnnotationPresent(org.springframework.transaction.annotation.Transactional.class)).isTrue();
        assertThat(MeasurementMapService.class.getMethod("remove", int.class, String.class)
                .isAnnotationPresent(org.springframework.transaction.annotation.Transactional.class)).isTrue();
        assertThat(MeasurementMapService.class.getMethod("replace", int.class, String.class, String.class,
                String.class, String.class, String.class)
                .isAnnotationPresent(org.springframework.transaction.annotation.Transactional.class)).isTrue();
    }

    @Test
    void shouldRollBackReplaceTransaction_whenRecycleBinPersistFails() {
        existing(12);
        var transactions = new io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager();
        MeasurementMapService proxied = transactions.around(new MeasurementMapService(mappings, recycleBin));
        org.mockito.Mockito.doThrow(new IllegalStateException("recycle bin failed")).when(recycleBin).persist(any());

        org.assertj.core.api.Assertions.assertThatIllegalStateException().isThrownBy(
                () -> proxied.replace(12, "WT", "FLOWSHEET", "FAKE Weight", "X67890", "999998"));

        assertThat(transactions.begun).isEqualTo(1);
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    private MockHttpServletRequest remap() {
        return request("POST", "RemapMeasurementMap", "id", "12", "identifier", "WT", "name", "FAKE Weight",
                "type", "FLOWSHEET", "loinc_code", "X67890");
    }

    private void existing(int id) {
        MeasurementMap row = new MeasurementMap();
        row.setId(id);
        when(mappings.find(id)).thenReturn(row);
    }

    private MeasurementMap stored() {
        ArgumentCaptor<MeasurementMap> stored = ArgumentCaptor.forClass(MeasurementMap.class);
        verify(mappings).persist(stored.capture());
        return stored.getValue();
    }

    private void verifyNothingChanged() {
        verify(mappings, never()).persist(any());
        verify(mappings, never()).remove(any(Object.class));
        verifyNoInteractions(recycleBin);
    }

    /** What the page learns about the write. */
    private Object outcome(MockHttpServletRequest request, String page) throws Exception {
        assertThat(pages.send(request).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/encounter/oscarMeasurements/" + page + ".jsp");
        return request.getAttribute("outcome");
    }

    private MockHttpServletRequest request(String method, String address, String... fields) {
        MockHttpServletRequest request = pages.signedIn(method, "/encounter/oscarMeasurements/" + address);
        for (int i = 0; i < fields.length; i += 2) {
            request.setParameter(fields[i], fields[i + 1]);
        }
        return request;
    }

    /** A link could make the page report a change that nobody made. */
    @Test
    void shouldTakeNoResult_fromTheAddress() throws Exception {
        Path pages = Path.of("src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements");
        List<Path> mapping = new ArrayList<>();
        try (var found = Files.newDirectoryStream(pages, "*MeasurementMap*.jsp")) {
            found.forEach(mapping::add);
        }

        assertThat(mapping).hasSizeGreaterThan(4)
                .allSatisfy(page -> assertThat(Files.readString(page)).doesNotContain("getParameter(\"outcome\")"));
    }
}
