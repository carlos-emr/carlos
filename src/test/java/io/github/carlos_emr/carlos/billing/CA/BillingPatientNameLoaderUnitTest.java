/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billing.CA;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.ErrorResponse;
import static org.assertj.core.api.Assertions.*;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.Mockito.*;

/** Patient labels must follow authorized identity, including within one request. @since 2026-11-09 */
@Tag("unit")
class BillingPatientNameLoaderUnitTest {
    private DemographicManager manager;
    private BillingPatientNameLoader names;
    private MockHttpServletRequest request;
    private LoggedInInfo login;

    @BeforeEach
    void prepare() {
        manager = mock(DemographicManager.class);
        names = new BillingPatientNameLoader(manager);
        request = new MockHttpServletRequest();
        login = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
    }

    private Demographic patient(String last, String first) {
        Demographic patient = new Demographic();
        patient.setLastName(last); patient.setFirstName(first);
        return patient;
    }

    @Test
    void shouldOmitPatientNames_fromScheduleAndHistoryDestinations() throws Exception {
        String schedule = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/java/io/github/carlos_emr/carlos/schedule/web/ScheduleFlipViewViewModelAssembler.java"));
        assertThat(schedule).contains("\"/appointment/addappointment\"").contains("withOptional(\"demographic_no\"")
                .doesNotContain("\"name\"");
        String history = java.nio.file.Files.readString(java.nio.file.Path.of(
                "src/main/webapp/js/billing/CA/ON/billingON.js"));
        assertThat(history).contains("ViewBillingONHistorySpec?demographic_no=").doesNotContain("&demo_name=");
    }

    @Test
    void shouldIgnoreCallerNames_andUseTheAuthorizedPatient() {
        request.setParameter("demographic_no", "17");
        request.setParameter("demographic_name", "Forged patient");
        request.setParameter("lastName", "Forged");
        when(manager.getDemographic(login, 17)).thenReturn(patient("FAKE-Authorized", "Alice"));
        assertThat(names.requiredName(request)).isEqualTo("FAKE-Authorized, Alice");
        assertThat(names.name(request)).isEqualTo("FAKE-Authorized, Alice");
        verify(manager, times(1)).getDemographic(login, 17);
    }

    @Test
    void shouldReloadAndAuthorize_whenThePatientIdChangesWithinARequest() {
        when(manager.getDemographic(login, 17)).thenReturn(patient("FAKE-One", "Alice"));
        when(manager.getDemographic(login, 18)).thenReturn(patient("FAKE-Two", "Bob"));
        assertThat(names.names(request, "17").last()).isEqualTo("FAKE-One");
        assertThat(names.names(request, "18").last()).isEqualTo("FAKE-Two");
        verify(manager).getDemographic(login, 18);
    }

    @Test
    void shouldRefuseInvalidIdentifiers_beforeReadingPatientData() {
        for (String id : new String[] {null, "", "-1", "0", "bad", "2147483648"}) {
            assertThatThrownBy(() -> names.names(request, id)).isInstanceOf(IllegalArgumentException.class)
                    .asInstanceOf(type(ErrorResponse.class)).returns(HttpStatus.BAD_REQUEST, ErrorResponse::getStatusCode);
        }
        verifyNoInteractions(manager);
    }

    @Test
    void shouldRefuseMissingRequiredPatients_withoutUsingCallerNames() {
        request.setParameter("demographic_no", "17");
        request.setParameter("demographic_name", "Forged patient");
        assertThatThrownBy(() -> names.requiredName(request)).isInstanceOf(IllegalArgumentException.class);
        assertThat(names.name(request)).isEmpty();
    }

    @Test
    void shouldPropagateFailures_whenAuthorizationOrPatientReadsFail() {
        when(manager.getDemographic(login, 17)).thenThrow(new SecurityException("synthetic denial"));
        assertThatThrownBy(() -> names.names(request, "17")).isInstanceOf(SecurityException.class);
        when(manager.getDemographic(login, 18)).thenThrow(new jakarta.persistence.PersistenceException("synthetic read failure"));
        assertThatThrownBy(() -> names.names(request, "18")).isInstanceOf(jakarta.persistence.PersistenceException.class);
    }

    @Test
    void shouldAskTheLoader_fromThePageOfBritishColumbia() {
        request.setParameter("demographic_no", "17");
        when(manager.getDemographic(login, 17)).thenReturn(patient("FAKE-Authorized", "Alice"));
        try (var beans = mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(BillingPatientNameLoader.class)).thenReturn(names);
            assertThat(BillingPatientContext.name(request)).isEqualTo("FAKE-Authorized, Alice");
            assertThat(BillingPatientContext.names(request, "17").first()).isEqualTo("Alice");
        }
        verify(manager, times(1)).getDemographic(login, 17);
    }
}
