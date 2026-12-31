/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** The rules for locked charts are in {@code PatientLockReadRoutesUnitTest}. */
@DisplayName("BillingPatientLookupController")
@Tag("unit")
@Tag("billing")
class BillingPatientLookupControllerUnitTest {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, BillingPatientLookupController.class,
            () -> new BillingPatientLookupController(patients, rights));

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), nullable(String.class))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        Demographic patient = new Demographic();
        patient.setDemographicNo(7);
        patient.setLastName("FAKE-Last");
        when(patients.getDemographic("7")).thenReturn(patient);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldGiveThePatient_asJson() throws Exception {
        MockHttpServletResponse response = send("demographicNo", "7");

        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).contains("\"lastName\":\"FAKE-Last\"");
    }

    @Test
    void shouldReadNothing_whenTheRequestCannotBeAnswered() throws Exception {
        assertThat(send("demographicNo", "FAKE").getStatus()).isEqualTo(400);
        assertThat(send("method", "getClinic").getStatus()).isEqualTo(400);

        verifyNoInteractions(patients);
    }

    @Test
    void shouldRefuse_whenTheRightIsMissing() throws Exception {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), nullable(String.class))).thenReturn(false);

        assertThat(send("demographicNo", "7").getStatus()).isEqualTo(403);

        verifyNoInteractions(patients);
    }

    private MockHttpServletResponse send(String name, String value) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/BillingONReview");
        request.addParameter(name, value);
        return pages.send(request);
    }
}
