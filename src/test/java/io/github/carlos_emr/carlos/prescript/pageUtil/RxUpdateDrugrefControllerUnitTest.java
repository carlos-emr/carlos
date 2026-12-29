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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.util.RxDrugRef;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;

/**
 * Unit tests pinning the per-method privilege split on {@link RxUpdateDrugrefController}.
 *
 * <p>This action used to demand {@code _rx} write for every method, before dispatching. That
 * gated the read-only {@code verify} status probe -- which TopLinks2.jspf fires on every Rx page
 * load -- on write, so a read-only prescriber got a SecurityException, an HTML 500 in place of
 * JSON, and a permanent "Drugref database is unavailable" banner with DrugRef perfectly healthy.
 *
 * <p>The fix follows the privilege from the method, which makes the split itself
 * security-relevant: the risk of getting it wrong is a mutation reachable at read privilege.
 * These tests assert both directions -- that {@code updateDB} still requires write, and that the
 * read-only methods no longer do -- and that an absent or unrecognised {@code method} falls to a
 * read, still behind a privilege check rather than through it.
 *
 * @since 2026-08-30
 */
@DisplayName("RxUpdateDrugrefController privilege split")
@Tag("unit")
@Tag("rx")
class RxUpdateDrugrefControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private RxUpdateDrugrefController action;

    @BeforeEach
    void setUp() {
        RxUpdateDrugrefController.resetVerifyCacheForTesting();
        mocks = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockRequest.setMethod("POST");
        mockResponse = new MockHttpServletResponse();

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        action = newController(RxUpdateDrugrefController.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        RxUpdateDrugrefController.resetVerifyCacheForTesting();
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
    }

    /**
     * Denies every privilege, so execute() always stops at the gate and never touches DrugRef.
     *
     * <p>Explicit rather than relying on Mockito's false default: it documents the precondition
     * these tests depend on, and it fails loudly if the stubbed overload ever stops matching
     * (SecurityInfoManager has two hasPrivilege overloads).
     */
    private void denyAllPrivileges() {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), any(), isNull()))
                .thenReturn(false);
    }

    @Test
    @DisplayName("should demand administration rights when method is updateDB")
    void shouldDemandAdministrationRights_whenMethodIsUpdateDb() {
        // A rebuild is an administrative act, so it is gated like the page that offers it and
        // NOT on _rx. Requiring both locked out an administrator who is not a prescriber.
        denyAllPrivileges();
        mockRequest.setParameter("method", "updateDB");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin or _admin.misc)");

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_admin", "w", null);
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(), eq("_rx"), any(), isNull());
    }

    @Test
    @DisplayName("should demand only read privilege when method is verify")
    void shouldDemandOnlyRead_whenMethodIsVerify() {
        denyAllPrivileges();
        mockRequest.setParameter("method", "verify");

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_rx", "r", null);
    }

    @Test
    @DisplayName("should demand only read privilege when method is absent")
    void shouldDemandOnlyRead_whenMethodIsAbsent() {
        denyAllPrivileges();

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_rx", "r", null);
    }

    @Test
    @DisplayName("should reject GET when method is updateDB, before any privilege check")
    void shouldRejectGet_whenMethodIsUpdateDb() throws Exception {
        // updateDB rebuilds the DrugRef database. Reachable by GET it is a CSRF target — a link
        // or an <img src> triggers a full rebuild, and CSRFGuard's token check does not cover
        // GET. The rejection must come before the privilege check so that no side effect, and
        // no privilege probe, hangs off the wrong method.
        mockRequest.setMethod("GET");
        mockRequest.setParameter("method", "updateDB");

        action.execute();

        assertThat(mockResponse.getStatus())
                .isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(mockSecurityInfoManager);
    }

    @Test
    @DisplayName("should reject HEAD with Allow POST when method is updateDB, before any privilege check")
    void shouldRejectHead_whenMethodIsUpdateDb() throws Exception {
        mockRequest.setMethod("HEAD");
        mockRequest.setParameter("method", "updateDB");

        action.execute();

        assertThat(mockResponse.getStatus())
                .isEqualTo(jakarta.servlet.http.HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(mockSecurityInfoManager);
    }

    @Test
    @DisplayName("should still allow GET for the read-only status methods")
    void shouldAllowGet_forReadOnlyMethods() {
        // The status probe posts today (TopLinks2.jspf), but the read-only methods are
        // deliberately left reachable by GET: they mutate nothing, and narrowing them would
        // break any caller that reads status with a plain GET.
        denyAllPrivileges();
        mockRequest.setMethod("GET");
        mockRequest.setParameter("method", "verify");

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_rx", "r", null);
    }

    @Test
    @DisplayName("should demand administration rights when method is status")
    void shouldDemandAdministrationRights_whenMethodIsStatus() {
        denyAllPrivileges();
        mockRequest.setParameter("method", "status");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin or _admin.misc)");

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_admin", "r", null);
    }

    @Test
    @DisplayName("should refuse status to a prescriber without administration rights")
    void shouldRefuseStatus_whenTheCallerHasNoAdminRights() throws Exception {
        // `status` relays DrugRef's root-cause failure text -- a JDBC URL, a database host and
        // user, a filesystem path. `_rx` read is every prescriber in the clinic; the page that
        // consumes this is gated on _admin / _admin.misc read by ViewUpdateDrugrefController.
        // Reporting is not automatically public just because it does not write.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("r"), isNull()))
                .thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin.misc"), eq("r"), isNull()))
                .thenReturn(false);
        mockRequest.setParameter("method", "status");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin or _admin.misc");
        assertThat(mockResponse.getContentAsString()).isEmpty();
    }

    @Test
    @DisplayName("should allow status on the misc administration right alone")
    void shouldAllowStatus_whenTheCallerHasOnlyAdminMisc() throws Exception {
        // ViewUpdateDrugrefController accepts either right, so this must too -- gating on _admin
        // alone would lock the relay away from operators who can open the page.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("r"), isNull()))
                .thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin.misc"), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("method", "status");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentAsString()).contains("\"state\":\"UNAVAILABLE\"");
    }

    @Test
    @DisplayName("should still allow verify at prescriber read rights")
    void shouldStillAllowVerify_atPrescriberReadRights() throws Exception {
        // The counterpart to the two above: TopLinks2.jspf fires verify on every Rx page load,
        // and it carries only a date, a version and a database name. Tightening status must not
        // drag verify along with it, or every prescriber gets the "unavailable" banner again.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("method", "verify");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentType()).startsWith("application/json");
        // No administration rights needed: prescriber read alone is enough.
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_rx", "r", null);
    }

    @Test
    @DisplayName("should refuse updateDB to a view-only administrator")
    void shouldRefuseUpdateDb_forAViewOnlyAdministrator() throws Exception {
        // Read on an administration object opens the page and answers status; it must not start
        // a rebuild. That runs for half an hour, degrades drug lookups clinic-wide while it does,
        // and can end with the dataset replaced -- a mutation, and CARLOS gates mutating
        // administration on write (ManageFlowsheetsController, LookupListManagerController, the admin
        // gate actions). Accepting read here let a view-only administrator trigger it.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin.misc"), eq("w"), isNull()))
                .thenReturn(false);
        mockRequest.setParameter("method", "updateDB");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin or _admin.misc)");

        // Refused before anything was written to the response, so no partial JSON escapes.
        assertThat(mockResponse.getContentAsString()).isEmpty();
    }

    @Test
    @DisplayName("should still answer status to a view-only administrator")
    void shouldStillAnswerStatus_forAViewOnlyAdministrator() throws Exception {
        // The counterpart: tightening the trigger must not take the read-only view with it, or
        // an administrator who can open the page cannot see what the update is doing.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(false);
        mockRequest.setParameter("method", "status");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentType()).startsWith("application/json");
    }

    @Test
    @DisplayName("should not query administration rights when prescriber rights already allow verify")
    void shouldNotQueryAdministrationRights_whenRxRightsAlreadyAllowVerify() throws Exception {
        // Ordering, not just outcome. Every hasPrivilege call re-runs
        // secUserRoleDao.findActiveByProviderNo -- there is no role cache -- and TopLinks2.jspf
        // fires verify on every Rx page load. Evaluating the administration rights first cost
        // ordinary prescribers two extra role queries per page load to answer a question `_rx`
        // alone settles, so the short-circuit is the point and this pins it.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("method", "verify");

        action.execute();

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_rx", "r", null);
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(), eq("_admin"), any(), isNull());
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(), eq("_admin.misc"), any(), isNull());
    }

    @Test
    @DisplayName("should allow verify to an administrator who is not a prescriber")
    void shouldAllowVerify_forAnAdministratorWithoutRxRights() throws Exception {
        // The admin page fires verify too. Gating it on _rx alone would leave an administrator
        // who does not prescribe able to open the page and see nothing but an outage banner.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), any(), isNull()))
                .thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("method", "verify");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentType()).startsWith("application/json");
    }

    @Test
    @DisplayName("should let an administrator without Rx rights start a rebuild")
    void shouldAllowUpdateDb_forAnAdministratorWithoutRxRights() throws Exception {
        // The defect this replaces: _rx was required on top of _admin, so a non-prescribing
        // administrator could open the page and every call from it failed with an HTML 500.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), any(), isNull()))
                .thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod("POST");
        mockRequest.setParameter("method", "updateDB");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentAsString()).contains("result");
    }

    @Test
    @DisplayName("should answer status JSON with state UNAVAILABLE when DrugRef cannot be reached")
    void shouldAnswerUnavailableState_whenDrugRefUnreachable() throws Exception {
        // No DrugRef is listening in a unit test, so the relay must degrade to a well-formed
        // JSON payload the page can act on, not an HTTP 500. UNAVAILABLE is also what a DrugRef
        // build without getUpdateStatus produces (an XML-RPC fault), and the page falls back to
        // the verify probe on it.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull()))
                .thenReturn(true);
        // status also demands administration rights: it relays DrugRef's root-cause text.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("method", "status");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentType()).startsWith("application/json");
        String body = mockResponse.getContentAsString();
        assertThat(body).contains("\"state\":\"UNAVAILABLE\"");
        // The outage payload must carry the SAME keys as a successful answer. A client meeting
        // the documented set on the success path and a bare state here would have to cope with a
        // shape change on exactly the path where it knows least.
        assertThat(body).contains("\"step\":\"\"")
                .contains("\"message\":\"\"")
                .contains("\"startedAt\":\"\"")
                .contains("\"finishedAt\":\"\"")
                .contains("\"lastUpdate\":\"\"");
        // status is gated on administration rights alone; _rx is not consulted for it.
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_admin", "r", null);
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(), eq("_rx"), any(), isNull());
        verifyNoMoreInteractions(mockSecurityInfoManager);
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should retain DrugRef fallback without logging endpoint or cause details")
    void shouldKeepFallbackDiagnosticsPrivate_whenCallFails() {
        java.util.concurrent.Callable<String> failed = () -> {
            throw new IllegalStateException("PRIVATE_DRUGREF_ENDPOINT", new IllegalArgumentException("PRIVATE_DRUGREF_SECRET"));
        };
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(RxUpdateDrugrefController.class)) {
            String result = org.springframework.test.util.ReflectionTestUtils.invokeMethod(action,
                    "runOrFallback", "status", failed, "fallback");
            assertThat(result).isEqualTo("fallback");
            assertThat(logs.messages()).anyMatch(message -> message.contains("IllegalStateException"));
            assertThat(logs.messages().toString()).doesNotContain("PRIVATE_DRUGREF");
            assertThat(logs.events()).allMatch(event -> event.getThrown() == null);
        }
    }

    @Test
    @DisplayName("should answer a null result as JSON when updateDB cannot reach DrugRef")
    void shouldAnswerNullResultAsJson_whenUpdateDbUnreachable() throws Exception {
        // The page renders {"result":null} as "could not be started"; it used to render nothing.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("w"), isNull()))
                .thenReturn(true);
        // A rebuild is an administrative act: it also needs the page's right.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("method", "updateDB");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentAsString()).isEqualTo("{\"result\":null}");
    }

    @Test
    @DisplayName("should refuse to start a rebuild for a prescriber without administration rights")
    void shouldRefuseUpdateDb_whenTheCallerHasOnlyRxWrite() throws Exception {
        // `_rx` write is every prescriber in the clinic. A rebuild degrades prescribing for
        // half an hour and is an administrative act; the page that offers it is gated on
        // _admin / _admin.misc, and the direct POST must be gated the same way or the page's
        // gate is decorative.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("r"), isNull()))
                .thenReturn(false);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin.misc"), eq("r"), isNull()))
                .thenReturn(false);
        mockRequest.setMethod("POST");
        mockRequest.setParameter("method", "updateDB");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin or _admin.misc");
        assertThat(mockResponse.getContentAsString()).as("nothing reached the response").isEmpty();
    }

    @Test
    @DisplayName("should gate a case variant of updateDB at read, not write")
    void shouldGateCaseVariant_atReadPrivilege() {
        denyAllPrivileges();
        // Scope note: this pins the GATE only. Denying every privilege makes execute() throw at
        // the gate, before the dispatch below it, so this test cannot observe which branch
        // "UPDATEDB" routes to -- shouldRouteCaseVariant_toAReadOnlyBranch covers that half.
        mockRequest.setParameter("method", "UPDATEDB");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_rx)");

        // The read branch consults administration rights first (they also satisfy it), then _rx.
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_admin", "r", null);
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_admin.misc", "r", null);
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_rx", "r", null);
        verifyNoMoreInteractions(mockSecurityInfoManager);
    }

    @Test
    @DisplayName("should route a case variant of updateDB to a read-only branch, not the rebuild")
    void shouldRouteCaseVariant_toAReadOnlyBranch() throws Exception {
        // The other half, and the one that matters: GRANT read, DENY write, then let execute()
        // run past the gate and actually dispatch. The gate and the dispatch both derive from
        // the same `mutating` expression today, but nothing structural forces that -- a refactor
        // that loosened only the dispatch (equalsIgnoreCase, or an alias) would let a read-only
        // prescriber trigger a full DrugRef rebuild while every gate assertion stayed green.
        // Assert on the response body: getLastUpdate answers {"lastUpdate":...}, updateDB
        // answers {"result":...}.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("w"), isNull()))
                .thenReturn(false);
        mockRequest.setParameter("method", "UPDATEDB");
        var client = mock(RxDrugRef.class);
        when(client.getLastUpdateTime()).thenReturn("2026-12-25");

        actionWithClient(client).execute();

        assertThat(mockResponse.getContentAsString())
                .contains("2026-12-25")
                .as("a case variant must reach a read-only status branch, never the rebuild")
                .doesNotContain("\"result\"");
    }

    private static RxUpdateDrugrefController actionWithClient(RxDrugRef mockDrugRef) {
        return new RxUpdateDrugrefController(registered(SecurityInfoManager.class)) {
            @Override
            RxDrugRef createDrugRefClient() {
                return mockDrugRef;
            }
        };
    }

    @ParameterizedTest
    @ValueSource(strings = {"updateDB", "status", "verify"})
    @DisplayName("should discard a late verify result when an admin request invalidates the cache")
    void shouldDiscardLateVerifyResult_whenAdminRequestInvalidatesCache(String method) throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), any(), any(), isNull())).thenReturn(true);
        RxDrugRef prescriberClient = mock(RxDrugRef.class);
        RxDrugRef adminClient = mock(RxDrugRef.class);
        RxUpdateDrugrefController prescriber = actionWithClient(prescriberClient);
        RxUpdateDrugrefController admin = actionWithClient(adminClient);
        MockHttpServletRequest adminRequest = new MockHttpServletRequest("POST", "/rx/updateDrugrefDB");
        adminRequest.setParameter("method", method);
        adminRequest.setParameter("fresh", "1");
        admin.request = adminRequest;
        admin.response = new MockHttpServletResponse();
        when(adminClient.getUpdateStatus()).thenReturn(RxDrugRef.unavailableStatus());
        when(adminClient.updateDB()).thenReturn("running");
        when(adminClient.verify()).thenReturn(Map.of("lastUpdate", "updating"));

        // Interleave the requests deterministically while the initial verify RPC is outstanding.
        when(prescriberClient.verify()).thenAnswer(invocation -> {
            admin.execute();
            return Map.of("lastUpdate", "2026-12-25 00:00:00");
        }).thenReturn(Map.of("lastUpdate", "updating"));
        mockRequest.setParameter("method", "verify");
        prescriber.execute();
        assertThat(mockResponse.getContentAsString()).contains("2026-12-25");
        mockResponse = new MockHttpServletResponse();
        prescriber.response = mockResponse;
        prescriber.execute();
        assertThat(mockResponse.getContentAsString()).contains("updating");
        verify(prescriberClient, times(2)).verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"updateDB", "status", "verify"})
    @DisplayName("should prevent a prescriber from caching an old timestamp during an admin probe")
    void shouldDiscardOverlappingVerify_whenAdminProbeFinishesLast(String method) throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), any(), any(), isNull())).thenReturn(true);
        RxDrugRef prescriberClient = mock(RxDrugRef.class);
        RxDrugRef adminClient = mock(RxDrugRef.class);
        var prescriber = actionWithClient(prescriberClient);
        var admin = actionWithClient(adminClient);
        mockRequest.setParameter("method", "verify");
        var adminRequest = new MockHttpServletRequest("POST", "/rx/updateDrugrefDB");
        adminRequest.setParameter("method", method);
        adminRequest.setParameter("fresh", "1");
        admin.request = adminRequest;
        admin.response = new MockHttpServletResponse();
        when(prescriberClient.verify()).thenReturn(Map.of("lastUpdate", "old"))
                .thenReturn(Map.of("lastUpdate", "updating"));
        // A regular request finishes while the admin is still waiting for DrugRef.
        when(adminClient.verify()).thenAnswer(invocation -> {
            prescriber.execute();
            return Map.of("lastUpdate", "updating");
        });
        when(adminClient.getUpdateStatus()).thenAnswer(invocation -> {
            prescriber.execute();
            return Map.of("state", "RUNNING");
        });
        when(adminClient.updateDB()).thenAnswer(invocation -> {
            prescriber.execute();
            return "running";
        });
        admin.execute();
        assertThat(mockResponse.getContentAsString()).contains("old");
        mockResponse = new MockHttpServletResponse();
        prescriber.response = mockResponse;
        prescriber.execute();
        assertThat(mockResponse.getContentAsString()).contains("updating");
        verify(prescriberClient, times(2)).verify();
    }

    @Test
    void shouldKeepCacheEmpty_whenASecondStatusCallFinishesBeforeTheFirst() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), any(), any(), isNull())).thenReturn(true);
        RxDrugRef prescriberClient = mock(RxDrugRef.class);
        var prescriber = actionWithClient(prescriberClient);
        mockRequest.setParameter("method", "verify");
        when(prescriberClient.verify()).thenReturn(Map.of("lastUpdate", "old"))
                .thenReturn(Map.of("lastUpdate", "updating"))
                .thenReturn(Map.of("lastUpdate", "ready"));
        var statusRequest = new MockHttpServletRequest("POST", "/rx/updateDrugrefDB");
        statusRequest.setParameter("method", "status");
        RxDrugRef firstClient = mock(RxDrugRef.class);
        RxDrugRef secondClient = mock(RxDrugRef.class);
        var first = actionWithClient(firstClient);
        var second = actionWithClient(secondClient);
        first.request = statusRequest;
        second.request = statusRequest;
        first.response = new MockHttpServletResponse();
        second.response = new MockHttpServletResponse();
        when(secondClient.getUpdateStatus()).thenReturn(Map.of("state", "IDLE"));
        when(firstClient.getUpdateStatus()).thenAnswer(invocation -> {
            second.execute();
            prescriber.execute();
            return Map.of("state", "RUNNING");
        });
        first.execute();
        assertThat(mockResponse.getContentAsString()).contains("old");
        mockResponse = new MockHttpServletResponse();
        prescriber.response = mockResponse;
        prescriber.execute();
        assertThat(mockResponse.getContentAsString()).contains("updating");
        // Once both admin calls finish, healthy results should be cacheable again.
        for (int i = 0; i < 2; i++) {
            mockResponse = new MockHttpServletResponse();
            prescriber.response = mockResponse;
            prescriber.execute();
            assertThat(mockResponse.getContentAsString()).contains("ready");
        }
        verify(prescriberClient, times(3)).verify();
    }

    @Test
    @DisplayName("should refresh a cached verify result exactly at expiry and retry an unavailable probe")
    void shouldRefreshAtExpiryAndRetryUnavailableProbe() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        RxDrugRef client = mock(RxDrugRef.class);
        when(client.verify()).thenReturn(Map.of("lastUpdate", "old")).thenReturn(null)
                .thenReturn(Map.of("lastUpdate", "new"));
        var now = new java.util.concurrent.atomic.AtomicLong();
        var probe = new RxUpdateDrugrefController(registered(SecurityInfoManager.class)) {
            @Override
            RxDrugRef createDrugRefClient() {
                return client;
            }

            @Override
            long verifyTimeNanos() {
                return now.get();
            }
        };
        mockRequest.setParameter("method", "verify");
        probe.execute();
        assertThat(mockResponse.getHeader("X-DrugRef-Verify-Cache")).isNull();
        now.set(java.util.concurrent.TimeUnit.SECONDS.toNanos(60) - 1);
        probe.response = mockResponse = new MockHttpServletResponse();
        probe.execute();
        assertThat(mockResponse.getHeader("X-DrugRef-Verify-Cache")).isEqualTo("HIT");
        verify(client).verify();
        now.incrementAndGet();
        probe.response = mockResponse = new MockHttpServletResponse();
        probe.execute();
        assertThat(mockResponse.getHeader("X-DrugRef-Verify-Cache")).isNull();
        assertThat(mockResponse.getContentAsString()).contains("\"lastUpdate\":null");
        probe.response = mockResponse = new MockHttpServletResponse();
        probe.execute();
        assertThat(mockResponse.getContentAsString()).contains("\"lastUpdate\":\"new\"");
        verify(client, times(3)).verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "true", "TRUE"})
    @DisplayName("should bypass a healthy never-updated cache entry for each supported fresh flag")
    void shouldCacheHealthyVerifyPayloadAndBypass_whenFreshRequested(String fresh) throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        RxDrugRef mockDrugRef = mock(RxDrugRef.class);
        Map<String, String> neverUpdated = new HashMap<>();
        neverUpdated.put("lastUpdate", null);
        neverUpdated.put("drugDatabase", "DPD");
        neverUpdated.put("version", "2026.1");
        when(mockDrugRef.verify()).thenReturn(neverUpdated);
        RxUpdateDrugrefController cachedAction = actionWithClient(mockDrugRef);

        mockRequest.setParameter("method", "verify");
        cachedAction.execute();
        assertThat(mockResponse.getContentAsString()).contains("\"drugDatabase\":\"DPD\"").contains("\"lastUpdate\":null");

        // Second verify without fresh=1 serves from cache without calling DrugRef again.
        mockResponse = new MockHttpServletResponse();
        cachedAction.response = mockResponse;
        cachedAction.execute();
        assertThat(mockResponse.getContentAsString()).contains("\"drugDatabase\":\"DPD\"");
        verify(mockDrugRef).verify();

        mockRequest.setParameter("fresh", fresh);
        mockResponse = new MockHttpServletResponse();
        cachedAction.response = mockResponse;
        cachedAction.execute();
        verify(mockDrugRef, times(2)).verify();
    }

    @Test
    @DisplayName("should not cache updating or unavailable verify responses and should evict on status and updateDB")
    void shouldNotCacheUpdatingOrErrorsAndEvict_onStatusAndUpdateDb() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("r"), isNull())).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);
        RxDrugRef mockDrugRef = mock(RxDrugRef.class);

        Map<String, String> updatingPayload = new HashMap<>();
        updatingPayload.put("lastUpdate", "updating");
        updatingPayload.put("drugDatabase", "DPD");
        updatingPayload.put("version", "2026.1");
        Map<String, String> readyPayload = new HashMap<>();
        readyPayload.put("lastUpdate", "2026-12-25 00:00:00");
        readyPayload.put("drugDatabase", "DPD");
        readyPayload.put("version", "2026.1");
        when(mockDrugRef.verify())
                .thenReturn(updatingPayload)
                .thenThrow(new java.io.IOException("DrugRef down"))
                .thenReturn(readyPayload)
                .thenReturn(readyPayload)
                .thenReturn(readyPayload);
        when(mockDrugRef.getUpdateStatus()).thenReturn(RxDrugRef.unavailableStatus());
        when(mockDrugRef.updateDB()).thenReturn("running");

        RxUpdateDrugrefController stubbedAction = actionWithClient(mockDrugRef);

        mockRequest.setParameter("method", "verify");
        stubbedAction.execute(); // updating -> not cached
        mockResponse = new MockHttpServletResponse();
        stubbedAction.response = mockResponse;
        stubbedAction.execute(); // error -> not cached
        mockResponse = new MockHttpServletResponse();
        stubbedAction.response = mockResponse;
        stubbedAction.execute(); // ready -> cached
        mockResponse = new MockHttpServletResponse();
        stubbedAction.response = mockResponse;
        stubbedAction.execute(); // cache hit
        verify(mockDrugRef, times(3)).verify();

        // status() evicts verify cache
        mockRequest.setParameter("method", "status");
        mockResponse = new MockHttpServletResponse();
        stubbedAction.response = mockResponse;
        stubbedAction.execute();

        mockRequest.setParameter("method", "verify");
        mockResponse = new MockHttpServletResponse();
        stubbedAction.response = mockResponse;
        stubbedAction.execute();
        verify(mockDrugRef, times(4)).verify();

        // updateDB() evicts verify cache
        mockRequest.setParameter("method", "updateDB");
        mockResponse = new MockHttpServletResponse();
        stubbedAction.response = mockResponse;
        stubbedAction.execute();

        mockRequest.setParameter("method", "verify");
        mockResponse = new MockHttpServletResponse();
        stubbedAction.response = mockResponse;
        stubbedAction.execute();
        verify(mockDrugRef, times(5)).verify();
    }

    @Test
    void shouldKeepFreshSuccess_whenAnOlderOrdinaryProbeFailsLate() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), any(), any(), isNull())).thenReturn(true);
        mockRequest.setParameter("method", "verify");
        var freshClient = mock(RxDrugRef.class);
        when(freshClient.verify()).thenReturn(Map.of("lastUpdate", "new"));
        var fresh = actionWithClient(freshClient);
        var request = new MockHttpServletRequest("GET", "/rx/updateDrugrefDB");
        request.setParameter("method", "verify");
        request.setParameter("fresh", "1");
        fresh.request = request;
        fresh.response = new MockHttpServletResponse();
        var slowClient = mock(RxDrugRef.class);
        when(slowClient.verify()).thenAnswer(call -> {
            fresh.execute();
            return Map.of("lastUpdate", "updating");
        });
        var ordinary = actionWithClient(slowClient);
        ordinary.execute();
        assertThat(mockResponse.getContentAsString()).contains("updating");
        ordinary.response = mockResponse = new MockHttpServletResponse();
        ordinary.execute();
        assertThat(mockResponse.getContentAsString()).contains("\"lastUpdate\":\"new\"");
        verify(slowClient).verify();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRetryDrugRef_whenALaterOrdinaryProbeReportsAnOutage(boolean firstIsFresh) throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), any(), any(), isNull())).thenReturn(true);
        mockRequest.setParameter("method", "verify");
        if (firstIsFresh) {
            mockRequest.setParameter("fresh", "1");
        }
        var started = new CountDownLatch(1);
        var overlapping = new CountDownLatch(1);
        var published = new CountDownLatch(1);
        var seconds = TimeUnit.SECONDS;
        var healthy = mock(RxDrugRef.class);
        var down = mock(RxDrugRef.class);
        when(healthy.verify()).thenAnswer(call -> {
            started.countDown();
            assertThat(overlapping.await(5, seconds)).isTrue();
            return Map.of("lastUpdate", "2026-12-25", "drugDatabase", "TEST", "version", "1");
        });
        when(down.verify()).thenAnswer(call -> {
            overlapping.countDown();
            assertThat(published.await(5, seconds)).isTrue();
            throw new java.io.IOException("Synthetic DrugRef outage");
        });
        var first = actionWithClient(healthy);
        var second = actionWithClient(down);
        var request = new MockHttpServletRequest("GET", "/rx/updateDrugrefDB");
        request.setParameter("method", "verify");
        second.request = request;
        var failure = new MockHttpServletResponse();
        second.response = failure;

        try (var pool = Executors.newFixedThreadPool(2)) {
            var success = pool.submit(() -> {
                String result = first.execute();
                published.countDown();
                return result;
            });
            assertThat(started.await(5, seconds)).isTrue();
            var outage = pool.submit(() -> second.execute());
            success.get(10, seconds);
            outage.get(10, seconds);
        }
        assertThat(mockResponse.getContentAsString()).contains("2026-12-25");
        assertThat(failure.getContentAsString()).contains("\"lastUpdate\":null");

        var next = actionWithClient(down);
        next.request = request;
        var nextResponse = new MockHttpServletResponse();
        next.response = nextResponse;
        next.execute();
        assertThat(nextResponse.getContentAsString()).contains("\"lastUpdate\":null");
        verify(down, times(2)).verify();
    }
}
