/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("measurement")
class FollowupMeasurementControllerUnitTest extends CarlosUnitTestBase {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final MeasurementPersister measurements = mock(MeasurementPersister.class);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        pages = PageServletFixture.with(rights, FollowupMeasurementController.class,
                () -> new FollowupMeasurementController(rights, measurements));
        when(rights.hasPrivilege(any(), eq("_measurement"), eq("w"), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldStoreTheFollowup_forEachPatient() throws Exception {
        MockHttpServletResponse response = pages.send(request("101", "102"));

        assertThat(response.getContentType()).startsWith("text/plain");
        assertThat(response.getContentAsString()).startsWith("id=row+7&followupValue=L1&Date=");
        ArgumentCaptor<List<Measurement>> stored = ArgumentCaptor.captor();
        verify(measurements).add(any(), stored.capture());
        assertThat(stored.getValue()).extracting(Measurement::getDemographicId).containsExactly(101, 102);
        assertThat(stored.getValue()).allSatisfy(followup -> {
            assertThat(followup.getProviderNo()).isEqualTo("999998");
            assertThat(followup.getType()).isEqualTo("FLUF");
            assertThat(followup.getDataField()).isEqualTo("L1");
            assertThat(followup.getMeasuringInstruction()).isEmpty();
            assertThat(followup.getComments()).isEqualTo("FAKE letter");
            assertThat(followup.getDateObserved()).isToday().hasMillisecond(0);
        });
    }

    @Test
    void shouldStoreNothing_whenOneOfTheRecordsIsLockedForTheUser() throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(102))).thenReturn(false);

        assertThat(pages.send(request("101", "102")).getStatus()).isEqualTo(403);
        verifyNoInteractions(measurements);
    }

    @ParameterizedTest
    @ValueSource(strings = {"followupType", "followupValue", "demos"})
    void shouldAnswer400_withoutARequiredField(String missing) throws Exception {
        MockHttpServletRequest request = request("101");
        request.removeParameter(missing);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(measurements);
    }

    @Test
    void shouldAnswer400_whenTheListOfPatientsIsBlank() throws Exception {
        assertThat(pages.send(request("")).getStatus()).isEqualTo(400);
        verifyNoInteractions(measurements);
    }

    private MockHttpServletRequest request(String... patients) {
        MockHttpServletRequest request = pages.signedIn("POST", "/oscarMeasurement/AddShortMeasurement");
        request.setParameter("followupType", "FLUF");
        request.setParameter("followupValue", "L1");
        request.setParameter("demos", patients);
        request.setParameter("message", "FAKE letter");
        request.setParameter("id", "row 7");
        return request;
    }
}
