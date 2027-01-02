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

import java.io.OutputStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.eform.util.BrowserChartRenderer;
import io.github.carlos_emr.carlos.eform.util.ChartRenderFailure;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The pictures of a patient's values: who gets which, and what the browser gets when one cannot be drawn.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("measurement")
@DisplayName("MeasurementGraphController")
class MeasurementGraphControllerUnitTest extends CarlosUnitTestBase {

    private static final String READINGS = "/encounter/GraphMeasurements?type=WT";
    private static final String MEDICATIONS = "/encounter/GraphMeasurementsMedications?drug=FAKE1";
    private static final String LAB =
            "/encounter/GraphMeasurementsLabResults?labType=HL7&identifier=NULL&testName=FAKE";
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G'};

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final MeasurementChartLoader charts = mock(MeasurementChartLoader.class);
    private PageServletFixture pages;
    private MockedStatic<BrowserChartRenderer> renderer;

    @BeforeEach
    void setUp() {
        pages = PageServletFixture.with(rights, MeasurementGraphController.class,
                () -> new MeasurementGraphController(rights, charts));
        when(rights.hasPrivilege(any(), anyString(), eq("r"), eq("101"))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(101))).thenReturn(true);
        renderer = mockStatic(BrowserChartRenderer.class);
        renderer.when(() -> BrowserChartRenderer.write(any(), any(), any(), anyInt(), anyInt(), anyString()))
                .thenAnswer(call -> {
                    call.<OutputStream>getArgument(1).write(PNG);
                    return null;
                });
    }

    @AfterEach
    void tearDown() {
        renderer.close();
        pages.close();
    }

    @Test
    void shouldSendThePicture_ofEachKindOfChart() throws Exception {
        assertPicture(send(READINGS));
        verify(charts).measurements(any(), eq(101), eq("WT"), isNull());

        assertPicture(send(READINGS + "&type2=HT"));
        verify(charts).measurements(any(), eq(101), eq("WT"), eq("HT"));

        assertPicture(send(MEDICATIONS + "&drug=FAKE2&timeline=v1"));
        verify(charts).medications(any(), eq(101), eq(new String[]{"FAKE1", "FAKE2"}), eq("v1"));

        assertPicture(send(LAB));
        verify(charts).labResults(any(), eq(101), eq("HL7"), eq("NULL"), eq("FAKE"));

        assertPicture(send(LAB + "&drug=FAKE1"));
        verify(charts).labResultsWithMedications(any(), eq(101), eq("HL7"), eq("NULL"), eq("FAKE"),
                eq(new String[]{"FAKE1"}));
    }

    private static void assertPicture(MockHttpServletResponse response) {
        // The page servlet names UTF-8 for every answer.
        assertThat(response.getContentType()).isEqualTo("image/png;charset=UTF-8");
        assertThat(response.getContentLength()).isEqualTo(PNG.length);
        assertThat(response.getContentAsByteArray()).isEqualTo(PNG);
    }

    @ParameterizedTest
    @CsvSource({READINGS + ", _measurement", MEDICATIONS + ", _measurement", MEDICATIONS + ", _rx",
            LAB + ", _measurement", LAB + ", _lab", LAB + "&drug=FAKE1, _rx"})
    void shouldRefuseAChart_withoutTheRightToWhatItShows(String address, String missing) throws Exception {
        when(rights.hasPrivilege(any(), eq(missing), any(), any())).thenReturn(false);

        assertThat(send(address).getStatus()).isEqualTo(403);
        verifyNoInteractions(charts);
    }

    @ParameterizedTest
    @ValueSource(strings = {READINGS, LAB})
    void shouldNotAskForPrescriptions_whenAChartShowsNone(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), any(), any())).thenReturn(false);

        assertPicture(send(address));
    }

    @ParameterizedTest
    @ValueSource(strings = {READINGS, MEDICATIONS, LAB})
    void shouldReadNothing_fromALockedRecord(String address) throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(101))).thenReturn(false);

        assertThat(send(address).getStatus()).isEqualTo(403);
        verifyNoInteractions(charts);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "&demographicNo=101&demographic_no=202", "&demographicNo=abc"})
    void shouldAnswer400_withoutOneValidPatient(String patient) throws Exception {
        assertThat(pages.send(request(READINGS + patient)).getStatus()).isEqualTo(400);

        verify(rights, never()).hasPrivilege(any(), any(), any(), any());
        verifyNoInteractions(charts);
    }

    @ParameterizedTest(name = "{0} drugs: {1} pixels")
    @CsvSource({"0, 600", "20, 600", "21, 630", "25, 750"})
    void shouldMakeThePictureHigher_whenTheMedicationsNeedTheRoom(int drugs, int height) throws Exception {
        assertPicture(send("/encounter/GraphMeasurementsMedications?timeline=v1" + "&drug=FAKE".repeat(drugs)));

        renderer.verify(() -> BrowserChartRenderer.write(any(), any(), any(), eq(1000), eq(height), eq("png")));
    }

    @Test
    void shouldAnswerOnlyAStatus_whenAnImageOfAPageCannotBeDrawn() throws Exception {
        rendererFails(new ChartRenderFailure(ChartRenderFailure.Reason.UNAVAILABLE, "FAKE"));

        MockHttpServletResponse response = send(READINGS);

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentType()).isNotEqualTo("image/png");
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldSayWhatIsWrong_whenAGraphInItsOwnWindowCannotBeDrawn() throws Exception {
        when(charts.measurements(any(), anyInt(), any(), any())).thenThrow(
                new GraphDataException(GraphDataException.Problem.NO_DATE, "Weight", "FAKE"));
        MockHttpServletRequest request = request(READINGS + "&demographicNo=101");
        request.addHeader("Sec-Fetch-Dest", "document");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getContentType()).startsWith("text/html");
        assertThat(response.getContentAsString()).contains("a stored Weight value has no date").doesNotContain("101");
    }

    @Test
    void shouldLogTheKindOfFailure_withoutItsText() throws Exception {
        rendererFails(new IllegalStateException("FAKE clinical value"));

        try (LogCapture logs = LogCapture.forLogger(MeasurementGraphController.class)) {
            assertThat(send(READINGS).getStatus()).isEqualTo(500);
            assertThat(logs.messages()).singleElement().asString()
                    .contains("INTERNAL_ERROR", "IllegalStateException").doesNotContain("FAKE clinical value");
            assertThat(logs.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
        }
    }

    private void rendererFails(Exception failure) {
        renderer.when(() -> BrowserChartRenderer.write(any(), any(), any(), anyInt(), anyInt(), anyString()))
                .thenThrow(failure);
    }

    private MockHttpServletResponse send(String address) throws Exception {
        return pages.send(request(address + "&demographicNo=101"));
    }

    private MockHttpServletRequest request(String address) {
        UriComponents parts = UriComponentsBuilder.fromUriString(address).build();
        MockHttpServletRequest request = pages.signedIn("GET", parts.getPath());
        parts.getQueryParams().forEach((name, values) -> request.addParameter(name, values.toArray(String[]::new)));
        return request;
    }
}
