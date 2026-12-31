/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.reports.FollowupManagement;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("measurement")
class FollowupMeasurementControllerUnitTest extends CarlosUnitTestBase {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        pages = PageServletFixture.with(rights, FollowupMeasurementController.class,
                () -> new FollowupMeasurementController(rights, transactions));
        when(rights.hasPrivilege(any(), eq("_measurement"), eq("w"), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldStoreTheFollowup_forEachPatient() throws Exception {
        try (var followups = mockConstruction(FollowupManagement.class)) {
            MockHttpServletResponse response = pages.send(request("101", "102"));

            assertThat(response.getContentType()).startsWith("text/plain");
            assertThat(response.getContentAsString()).startsWith("id=row+7&followupValue=L1&Date=");
            verify(followups.constructed().getFirst()).markFollowupProcedure(eq("FLUF"), eq("L1"),
                    eq(new String[]{"101", "102"}), eq("999998"), any(), eq("FAKE letter"));
            assertThat(transactions.commits).isOne();
        }
    }

    @Test
    void shouldStoreNothing_whenOneOfTheRecordsIsLockedForTheUser() throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(102))).thenReturn(false);

        try (var followups = mockConstruction(FollowupManagement.class)) {
            assertThat(pages.send(request("101", "102")).getStatus()).isEqualTo(403);
            assertThat(followups.constructed()).isEmpty();
        }
    }

    @Test
    void shouldRollBack_whenAWriteFails() throws Exception {
        try (var followups = mockConstruction(FollowupManagement.class, (followup, context) ->
                doThrow(new IllegalStateException()).when(followup)
                        .markFollowupProcedure(any(), any(), any(String[].class), any(), any(), any()))) {
            assertThat(pages.send(request("101")).getStatus()).isEqualTo(500);
        }
        assertThat(transactions.rollbacks).isOne();
        assertThat(transactions.commits).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"followupType", "followupValue", "demos"})
    void shouldAnswer400_withoutARequiredField(String missing) throws Exception {
        MockHttpServletRequest request = request("101");
        request.removeParameter(missing);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        assertThat(transactions.begun).isZero();
    }

    @Test
    void shouldAnswer400_whenTheListOfPatientsIsBlank() throws Exception {
        try (var followups = mockConstruction(FollowupManagement.class)) {
            assertThat(pages.send(request("")).getStatus()).isEqualTo(400);
            assertThat(followups.constructed()).isEmpty();
        }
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
