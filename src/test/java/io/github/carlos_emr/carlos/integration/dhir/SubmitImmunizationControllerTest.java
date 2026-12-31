/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhir;

import java.util.HashMap;
import java.util.Map;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.integration.fhir.api.DHIR;
import io.github.carlos_emr.carlos.managers.DHIRSubmissionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.PersistenceException;
import org.hl7.fhir.dstu3.model.Bundle;
import org.hl7.fhir.dstu3.model.Immunization;
import org.hl7.fhir.dstu3.model.Patient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("SubmitImmunizationController")
@Tag("unit")
@Tag("prevention")
class SubmitImmunizationControllerTest extends CarlosUnitTestBase {

    private static final String REVIEW = "unit-id";
    private static final Map<String, String> SETTINGS = Map.of("backendEconsultUrl", "https://example.invalid",
            "dhir.url", "https://registry.invalid", "dhir.timeout", "10");

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DHIRSubmissionManager audit = mock(DHIRSubmissionManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final MockHttpSession session = new MockHttpSession();
    private final Map<String, Bundle> reviews = new HashMap<>();
    private final Map<String, String> formerSettings = new HashMap<>();
    private DhirSubmissionService transport = mock(DhirSubmissionService.class);
    private IntegrationPages pages;

    @BeforeEach
    void stageAReviewOfOneImmunization() {
        SETTINGS.forEach((name, value) -> {
            formerSettings.put(name, CarlosProperties.getInstance().getProperty(name));
            CarlosProperties.getInstance().setProperty(name, value);
        });
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(eq(user), eq("_prevention"), eq("w"), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 91)).thenReturn(true);
        when(audit.claim(anyList())).thenReturn(true);
        var bundle = new Bundle();
        bundle.setId(REVIEW);
        bundle.addEntry().setResource(new Patient().setId("91"));
        bundle.addEntry().setResource(new Immunization().setId("37"));
        reviews.put(REVIEW, bundle);
        LoggedInInfo.setLoggedInInfoIntoSession(session, user);
        session.setAttribute("bundles", reviews);
        session.setAttribute("oneIdEmail", "actor@example.invalid");
        session.setAttribute("delegateOneIdEmail", "delegate@example.invalid");
        session.setAttribute("oneid_token", "synthetic");
    }

    @AfterEach
    void restoreSettings() {
        formerSettings.forEach((name, value) -> {
            if (value == null) {
                CarlosProperties.getInstance().remove(name);
            } else {
                CarlosProperties.getInstance().setProperty(name, value);
            }
        });
    }

    private void submit(String uuid) throws Exception {
        pages = IntegrationPages.around(new SubmitImmunizationController(security, transport, audit), security);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/dhir/submit");
        request.setSession(session);
        if (uuid != null) {
            request.setParameter("uuid", uuid);
        }
        pages.send("/dhir/submit", request);
    }

    private void assertSubmitted(boolean submitted) {
        assertThat(pages.page()).isEqualTo("prevention/dhirSubmission");
        assertThat(pages.attribute("dhirSubmitted")).isEqualTo(submitted);
    }

    private void assertNotPending() {
        assertThat(pages.attribute("dhirPending")).isEqualTo(false);
    }

    private static DhirSubmissionService.Receipt accepted() {
        return new DhirSubmissionService.Receipt("tx", "response");
    }

    @Test
    void shouldRefuseUnrelatedPatients_beforeConnectingOrAuditing() throws Exception {
        when(security.isAllowedAccessToPatientRecord(user, 91)).thenReturn(false);

        submit(REVIEW);

        assertThat(pages.refusal()).isEqualTo("missing required sec object (_prevention)");
        verifyNoInteractions(transport, audit);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldClaimTheBundleOnce_andKeepASafeOutcomeOnTimeout(boolean succeeds) throws Exception {
        var submission = when(transport.submit(any(), any(), anyString(), eq("delegate@example.invalid"), eq("synthetic")));
        if (succeeds) submission.thenReturn(accepted());
        else submission.thenThrow(new java.net.SocketTimeoutException("synthetic"));

        submit(REVIEW);
        assertSubmitted(succeeds);
        assertThat(pages.attribute("dhirPending")).isEqualTo(!succeeds);
        submit(REVIEW);
        assertSubmitted(false);

        verify(audit).claim(argThat(rows -> rows.size() == 1 && rows.getFirst().getPreventionId() == 37
                && rows.getFirst().getDemographicNo() == 91));
        verify(audit, times(succeeds ? 1 : 0)).acknowledge(anyList(), eq("tx"), eq("response"));
        verify(transport).submit(any(), any(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldRecordRejectionAndRequireFreshReview_whenTheRegistryRefusesTheBundle() throws Exception {
        when(transport.submit(any(), any(), anyString(), anyString(), anyString()))
                .thenReturn(new DhirSubmissionService.Receipt(null, null, true));

        submit(REVIEW);
        assertSubmitted(false);
        assertThat(pages.attribute("dhirRejected")).isEqualTo(true);
        assertNotPending();
        verify(audit).reject(argThat(rows -> rows.size() == 1 && rows.getFirst().getPreventionId() == 37));
        submit(REVIEW);

        verify(transport).submit(any(), any(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldRetryTheSameReview_whenLocalEncodingFails() throws Exception {
        transport = spy(new DhirSubmissionService());
        doCallRealMethod().doReturn(accepted()).when(transport).submit(any(), any(), eq(REVIEW), anyString(), anyString());
        try (var encoding = mockStatic(DHIR.class)) {
            encoding.when(() -> DHIR.encodeSubmission(any(), anyString(), eq(REVIEW)))
                    .thenThrow(new IllegalStateException("encoding failed"));

            submit(REVIEW);

            assertKeptForAnotherTry();
            encoding.verify(() -> DHIR.encodeSubmission(any(), anyString(), eq(REVIEW)));
            verify(transport, never()).client(any());
        }
        assertAcceptedWithTheSecondTry();
    }

    @Test
    void shouldReleaseTheClaimAndKeepTheReview_whenNothingReachedTheRegistry() throws Exception {
        when(transport.submit(any(), any(), eq(REVIEW), anyString(), anyString()))
                .thenReturn(DhirSubmissionService.Receipt.notDelivered()).thenReturn(accepted());

        submit(REVIEW);

        assertKeptForAnotherTry();
        assertAcceptedWithTheSecondTry();
    }

    private void assertKeptForAnotherTry() {
        assertSubmitted(false);
        assertThat(pages.attribute("dhirNotSent")).isEqualTo(true);
        assertNotPending();
        verify(audit).release(argThat(rows -> rows.size() == 1 && rows.getFirst().getPreventionId() == 37));
        assertThat(reviews).containsKey(REVIEW);
    }

    private void assertAcceptedWithTheSecondTry() throws Exception {
        submit(REVIEW);

        assertSubmitted(true);
        verify(audit, times(2)).claim(anyList());
        verify(audit).acknowledge(anyList(), eq("tx"), eq("response"));
        verify(transport, times(2)).submit(any(), any(), eq(REVIEW), anyString(), anyString());
    }

    @Test
    void shouldKeepThePendingClaim_whenReleaseCannotBeRecorded() throws Exception {
        doThrow(new PersistenceException("synthetic")).when(audit).release(anyList());
        when(transport.submit(any(), any(), anyString(), anyString(), anyString()))
                .thenReturn(DhirSubmissionService.Receipt.notDelivered());

        submit(REVIEW);

        assertSubmitted(false);
        assertThat(pages.attribute("dhirPending")).isEqualTo(true);
        assertThat(pages.attribute("dhirNotSent")).isNull();
        assertThat(reviews).isEmpty();
        submit(REVIEW);
        verify(transport).submit(any(), any(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldRetainReviewAfterFailedClaim_andNeverRepeatAfterAcceptance() throws Exception {
        var failure = new PersistenceException("synthetic");
        when(audit.claim(anyList())).thenThrow(failure).thenReturn(true);
        when(transport.submit(any(), any(), anyString(), anyString(), anyString())).thenReturn(accepted());
        doThrow(failure).when(audit).acknowledge(anyList(), eq("tx"), eq("response"));

        submit(REVIEW);
        assertThat(pages.attribute("dhirRetry")).isEqualTo(true);
        verifyNoInteractions(transport);
        submit(REVIEW);
        assertSubmitted(true);
        assertThat(pages.attribute("dhirPending")).isEqualTo(true);
        submit(REVIEW);

        verify(transport).submit(any(), any(), anyString(), anyString(), anyString());
    }

    @Test
    void shouldSayThatNothingWasSubmitted_withoutAReview() throws Exception {
        for (String uuid : new String[] {null, "", "another-id"}) {
            submit(uuid);
            assertSubmitted(false);
        }
        session.removeAttribute("bundles");
        submit(REVIEW);
        assertSubmitted(false);

        verifyNoInteractions(transport, audit);
    }

    @Test
    @DisplayName("should refuse without write access to preventions")
    void shouldRefuse_whenWritePrivilegeDenied() throws Exception {
        when(security.hasPrivilege(eq(user), eq("_prevention"), eq("w"), any())).thenReturn(false);

        submit(REVIEW);

        assertThat(pages.refusal()).isEqualTo("missing required sec object (_prevention)");
        verifyNoInteractions(transport, audit);
    }

    @Test
    void shouldRefuseAGet_beforeAnyWork() throws Exception {
        pages = IntegrationPages.around(new SubmitImmunizationController(security, transport, audit), security);

        assertThat(pages.get("/dhir/submit", "uuid", REVIEW).getStatus()).isEqualTo(405);
        verifyNoInteractions(security, transport, audit);
    }
}
