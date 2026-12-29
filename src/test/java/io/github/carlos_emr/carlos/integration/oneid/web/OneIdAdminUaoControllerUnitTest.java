/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Pins the OneId administrator UAO action ({@code OneIdAdminUaoController}): the privilege it asks
 * for by method (read for a GET, write for a POST), which methods it answers and what a GET may
 * carry, and what each POST operation does to the stored UAO authorities and what it revokes.
 *
 * <p>One behaviour a reader may not expect is pinned and named in its test: an operation that is
 * neither {@code save} nor {@code deactivate} is handled as a save. What the audit keeps of a change
 * is pinned on the real tables in {@link OneIdAdminUaoIntegrationTest}.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("OneId administrator UAO action: privilege by method, method rules, save and deactivate")
class OneIdAdminUaoControllerUnitTest {

    private static final String CONFIG = "_admin.oneid.config";
    private static final String DEPLOYMENT = "fake-deployment";

    private final OneIdProfileRuntimeLoader runtimeLoader = mock(OneIdProfileRuntimeLoader.class);
    private final OneIdUaoAuthorityDao dao = mock(OneIdUaoAuthorityDao.class);
    private final OneIdSecurityAuditService audit = mock(OneIdSecurityAuditService.class);
    private final OneIdBrowserGrantDao grantDao = mock(OneIdBrowserGrantDao.class);
    private final OneIdTokenCleanupQueueDao queueDao = mock(OneIdTokenCleanupQueueDao.class);
    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final SecurityDao securityDao = mock(SecurityDao.class);
    /** Lets the work run; {@link OneIdAdminUaoIntegrationTest} has real transactions. */
    private final PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
    private final List<OneIdUaoAuthority> listed = List.of(new OneIdUaoAuthority());

    @BeforeEach
    void setUp() {
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn(DEPLOYMENT);
        when(runtimeLoader.getTrustRoots()).thenReturn(roots);
        when(dao.findAllOrdered()).thenReturn(listed);
        when(audit.recordInTransaction(
                anyString(), anyString(), anyString(), any(), any(), any(), any(), any(), any(), anyString()))
                .thenReturn("REF-3");
        when(providerDao.getProvider("999997")).thenReturn(new Provider());
    }

    private OneIdAdminUaoController action(OneIdActionScenario scenario) {
        return newController(OneIdAdminUaoController.class, OneIdActionScenario.ontario(), scenario.securityInfoManager,
                runtimeLoader, dao, audit, grantDao, queueDao, providerDao, securityDao, transactionManager);
    }

    private static OneIdUaoAuthority existing(String providerNo, String upi, String name, boolean defaultAuthority,
                                              boolean active) {
        OneIdUaoAuthority row = new OneIdUaoAuthority();
        row.setProviderNo(providerNo);
        row.setUaoUpiExact(upi.getBytes(StandardCharsets.UTF_8));
        row.setFriendlyName(name);
        row.setDefaultAuthority(defaultAuthority);
        row.setActive(active);
        return row;
    }

    private void post(OneIdActionScenario scenario, String operation, String providerNo, String upi, String name) {
        if (operation != null) {
            scenario.request.setParameter("operation", operation);
        }
        if (providerNo != null) {
            scenario.request.setParameter("providerNo", providerNo);
        }
        if (upi != null) {
            scenario.request.setParameter("uaoUpi", upi);
        }
        if (name != null) {
            scenario.request.setParameter("friendlyName", name);
        }
    }

    private void verifyNothingWritten() {
        verify(dao, never()).persist(any(OneIdUaoAuthority.class));
        verify(dao, never()).merge(any(OneIdUaoAuthority.class));
        verifyNoInteractions(audit, grantDao, queueDao);
    }

    // ---- privilege by method ----

    @ParameterizedTest(name = "a {0} is served with only {1} read granted")
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should list the authorities with only the read right when the request is a GET or HEAD")
    void shouldListWithOnlyTheReadRight_whenTheRequestIsAGetOrHead(String method) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario(method)) {
            scenario.grantOnly(CONFIG, "r");

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, CONFIG, "r", null);
            assertThat(scenario.request.getAttribute("oneIdUaoList")).isSameAs(listed);
            verifyNothingWritten();
        }
    }

    @Test
    @DisplayName("should refuse naming the config object when a POST holds only the read right")
    void shouldRefuseNamingTheObject_whenAPostHoldsOnlyTheReadRight() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantEverythingBut(CONFIG, "w");
            post(scenario, "save", "999997", "fake-upi", "FAKE Clinic");

            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.oneid.config)");
            verifyNoInteractions(dao);
            verifyNothingWritten();
        }
    }

    @Test
    @DisplayName("should ask for the write right, and not the read right, when the request is a POST")
    void shouldAskForWrite_whenTheRequestIsAPost() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");

            action(scenario).execute(scenario.request, scenario.response);

            verify(scenario.securityInfoManager).hasPrivilege(scenario.loggedInInfo, CONFIG, "w", null);
            verify(scenario.securityInfoManager, never())
                    .hasPrivilege(any(LoggedInInfo.class), anyString(), eq("r"), isNull());
        }
    }

    @Test
    @DisplayName("should refuse naming the config object when a GET holds another object only")
    void shouldRefuseNamingTheObject_whenAGetHoldsAnotherObjectOnly() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantEverythingBut(CONFIG, "r");

            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.oneid.config)");
        }
    }

    @Test
    @DisplayName("should refuse naming the config object when the session holds no signed-in user")
    void shouldRefuseNamingTheObject_whenThereIsNoSignedInUser() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.withNoSignedInUser();
            scenario.grantOnly(CONFIG, "r");

            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.oneid.config)");
        }
    }

    // ---- method rules ----

    @ParameterizedTest(name = "a {0} is answered 405 with Allow GET, HEAD, POST")
    @ValueSource(strings = {"PUT", "DELETE", "PATCH"})
    @DisplayName("should answer 405 with Allow GET, HEAD, POST when the method is not GET, HEAD or POST")
    void shouldAnswer405_whenTheMethodIsNotGetHeadOrPost(String method) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario(method)) {
            scenario.grantOnly(CONFIG, "r");

            DeclaredMethods.refuse(action(scenario), "execute", scenario.request, scenario.response);

            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("GET, HEAD, POST");
            verifyNoInteractions(dao);
        }
    }

    @Test
    @DisplayName("should refuse a PUT from a user without the read right before it answers 405")
    void shouldRefuseBeforeAnswering405_whenAPutComesFromAUserWithoutThePrivilege() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("PUT")) {
            assertThatThrownBy(() -> action(scenario).execute(scenario.request, scenario.response))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.oneid.config)");
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        }
    }

    @ParameterizedTest(name = "a {0} carrying {1}={2} is answered 405 with Allow POST")
    @CsvSource({"GET,operation,save", "HEAD,operation,deactivate", "GET,uaoUpi,fake-upi", "HEAD,uaoUpi,fake-upi"})
    @DisplayName("should answer 405 with Allow POST when a GET or HEAD carries an operation or a UAO")
    void shouldAnswer405WithAllowPost_whenAGetCarriesAnOperationOrAUao(String method, String name, String value)
            throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario(method)) {
            scenario.grantOnly(CONFIG, "r");
            scenario.request.setParameter(name, value);
            scenario.request.setParameter("providerNo", "999997");
            scenario.request.setParameter("friendlyName", "FAKE Clinic");

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(scenario.response.getHeader("Allow")).isEqualTo("POST");
            verifyNoInteractions(dao);
            verifyNothingWritten();
        }
    }

    @Test
    @DisplayName("should answer 404 and touch nothing when the deployment is not in the Ontario billing region")
    void shouldAnswerNotFound_whenTheDeploymentIsNotOntario() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            post(scenario, "save", "999997", "fake-upi", "FAKE Clinic");

            String result = newController(OneIdAdminUaoController.class, OneIdActionScenario.notOntario(), scenario.securityInfoManager,
                    runtimeLoader, dao, audit, grantDao, queueDao, providerDao, securityDao).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(scenario.response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            verifyNoInteractions(runtimeLoader, dao);
            verifyNothingWritten();
        }
    }

    // ---- validation ----

    @ParameterizedTest(name = "providerNo=\"{0}\" uaoUpi=\"{1}\" is refused with the required-fields message")
    @CsvSource(value = {"NULL,fake-upi", "'',fake-upi", "'  ',fake-upi", "999997,NULL", "999997,''", "999997,'  '"},
            nullValues = "NULL")
    @DisplayName("should refuse with the required-fields message when the provider or the UAO is missing or blank")
    void shouldRefuseWithTheRequiredMessage_whenTheProviderOrUaoIsMissingOrBlank(String providerNo, String upi)
            throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            post(scenario, "save", providerNo, upi, "FAKE Clinic");

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("oneIdUaoError"))
                    .isEqualTo("Provider number, UAO UPI, and friendly name are required.");
            assertThat(scenario.request.getAttribute("oneIdUaoSuccess")).isNull();
            assertThat(scenario.request.getAttribute("oneIdUaoList")).isSameAs(listed);
            verifyNothingWritten();
        }
    }

    @ParameterizedTest(name = "a save with friendlyName=\"{0}\" is refused")
    @ValueSource(strings = {"", "   "})
    @DisplayName("should refuse a save with the required-fields message when the friendly name is blank")
    void shouldRefuseASave_whenTheFriendlyNameIsBlank(String name) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            post(scenario, "save", "999997", "fake-upi", name);

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdUaoError"))
                    .isEqualTo("Provider number, UAO UPI, and friendly name are required.");
            verifyNothingWritten();
        }
    }

    // ---- save ----

    @ParameterizedTest(name = "a save of {0} is refused when the clinician already has {1}")
    @CsvSource({
            "100000000001, 2.16.840.1.113883.3.239.9:100000000001",
            "2.16.840.1.113883.3.239.9:100000000001, 100000000001"})
    @DisplayName("should refuse a second row and name the existing entry when the clinician has the organisation in the other notation")
    void shouldRefuseSecondRow_whenClinicianHasOrganisationInOtherNotation(String submitted, String stored)
            throws Exception {
        // An inactive entry counts too: reactivating it is the way to give the organisation back.
        List<OneIdUaoAuthority> rows = List.of(existing("999997", stored, "FAKE Clinic", false, false));
        when(dao.findAllOrdered()).thenReturn(rows);
        when(dao.findByProviderNoAndUaoUpi(any(), any())).thenReturn(Optional.empty());
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            post(scenario, "save", "999997", submitted, "FAKE Clinic again");

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("oneIdUaoError")).isEqualTo(
                    "This provider already has this organization, entered as " + stored
                            + ". Update or deactivate that entry instead.");
            assertThat(scenario.request.getAttribute("oneIdUaoSuccess")).isNull();
            assertThat(scenario.request.getAttribute("oneIdUaoList")).isSameAs(rows);
            verifyNothingWritten();
        }
    }

    @Test
    @DisplayName("should save a new row when only another clinician, or another organisation, matches")
    void shouldSaveNewRow_whenOtherNotationBelongsToAnotherClinicianOrOrganisation() throws Exception {
        when(dao.findAllOrdered()).thenReturn(List.of(
                existing("999996", "2.16.840.1.113883.3.239.9:100000000001", "Another clinician", false, true),
                existing("999997", "2.16.840.1.113883.3.239.9:100000000002", "Another organisation", false, true)));
        when(dao.findByProviderNoAndUaoUpi(any(), any())).thenReturn(Optional.empty());
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            post(scenario, "save", "999997", "100000000001", "FAKE Clinic");

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdUaoError")).isNull();
            assertThat(scenario.request.getAttribute("oneIdUaoSuccess")).isEqualTo(Boolean.TRUE);
            verify(dao).persist(any(OneIdUaoAuthority.class));
        }
    }

    @Test
    @DisplayName("should save a new authority with the trimmed fields, the actor and the time, and audit it")
    void shouldSaveANewAuthority_whenNoRowExistsForThePair() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            post(scenario, "save", " 999997 ", " fake-upi ", " FAKE Clinic ");
            scenario.request.setParameter("defaultAuthority", "TRUE");
            Instant before = Instant.now();

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            ArgumentCaptor<OneIdUaoAuthority> saved = ArgumentCaptor.forClass(OneIdUaoAuthority.class);
            verify(dao).persist(saved.capture());
            verify(dao, never()).merge(any(OneIdUaoAuthority.class));
            OneIdUaoAuthority row = saved.getValue();
            assertThat(row.getProviderNo()).isEqualTo("999997");
            assertThat(new String(row.getUaoUpiExact(), StandardCharsets.UTF_8)).isEqualTo("fake-upi");
            assertThat(row.getFriendlyName()).isEqualTo("FAKE Clinic");
            assertThat(row.isDefaultAuthority()).isTrue();
            assertThat(row.isActive()).isTrue();
            assertThat(row.getUpdatedBySecurityNo()).isEqualTo(OneIdActionScenario.SECURITY_NO);
            assertThat(row.getUpdatedAt()).isBetween(before, Instant.now());
            verify(dao).findByProviderNoAndUaoUpi(eq("999997"), aryEq("fake-upi".getBytes(StandardCharsets.UTF_8)));
            verifyNoInteractions(grantDao, queueDao);
        }
    }

    @Test
    @DisplayName("should audit a save with the deployment, the operation, the clinician, the actor, the address and both states")
    void shouldAuditTheSave_whenAnAuthorityIsSaved() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            post(scenario, "save", "999997", "fake-upi", "FAKE Clinic");
            Security clinician = mock(Security.class);
            when(clinician.getSecurityNo()).thenReturn(4711);
            when(securityDao.findByProviderNo("999997")).thenReturn(List.of(clinician));

            action(scenario).execute(scenario.request, scenario.response);

            verify(audit).recordInTransaction(DEPLOYMENT, "ONEID_UAO_UPDATED", "SUCCESS", "save", 4711,
                    OneIdActionScenario.SECURITY_NO, null, OneIdActionScenario.REMOTE_ADDR, null,
                    "provider=999997;org=fake-upi;before=(none);"
                            + "after=(active=true,default=false,name=\"FAKE Clinic\")");
            assertThat(scenario.request.getAttribute("oneIdUaoSuccess")).isEqualTo(Boolean.TRUE);
            assertThat(scenario.request.getAttribute("oneIdSupportRef")).isEqualTo("REF-3");
        }
    }

    @ParameterizedTest(name = "defaultAuthority=\"{0}\" gives {1}")
    @CsvSource({"true,true", "TRUE,true", "false,false", "yes,false", "1,false"})
    @DisplayName("should make a new authority the default only when defaultAuthority is true in any case")
    void shouldSetTheDefaultFlag_whenDefaultAuthorityIsTrueInAnyCase(String raw, boolean expected) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            post(scenario, "save", "999997", "fake-upi", "FAKE Clinic");
            scenario.request.setParameter("defaultAuthority", raw);

            action(scenario).execute(scenario.request, scenario.response);

            ArgumentCaptor<OneIdUaoAuthority> saved = ArgumentCaptor.forClass(OneIdUaoAuthority.class);
            verify(dao).persist(saved.capture());
            assertThat(saved.getValue().isDefaultAuthority()).isEqualTo(expected);
        }
    }

    @ParameterizedTest(name = "active=\"{0}\" gives {1}")
    @CsvSource(value = {"NULL,true", "true,true", "yes,true", "'',true", "false,false", "FALSE,false"},
            nullValues = "NULL")
    @DisplayName("should make a new authority active unless active is false in any case")
    void shouldSetTheActiveFlag_whenActiveIsNotFalse(String raw, boolean expected) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            post(scenario, "save", "999997", "fake-upi", "FAKE Clinic");
            if (raw != null) {
                scenario.request.setParameter("active", raw);
            }

            action(scenario).execute(scenario.request, scenario.response);

            ArgumentCaptor<OneIdUaoAuthority> saved = ArgumentCaptor.forClass(OneIdUaoAuthority.class);
            verify(dao).persist(saved.capture());
            assertThat(saved.getValue().isActive()).isEqualTo(expected);
        }
    }

    @Test
    @DisplayName("should record a save without an operation under the reason code save")
    void shouldAuditAsSave_whenNoOperationIsSent() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            post(scenario, null, "999997", "fake-upi", "FAKE Clinic");

            action(scenario).execute(scenario.request, scenario.response);

            verify(audit).recordInTransaction(eq(DEPLOYMENT), eq("ONEID_UAO_UPDATED"), eq("SUCCESS"), eq("save"), any(), any(),
                    any(), any(), any(), anyString());
        }
    }

    @Test
    @DisplayName("should update an existing authority in place and persist no new row")
    void shouldUpdateInPlace_whenARowExistsForThePair() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            OneIdUaoAuthority row = existing("999997", "fake-upi", "Old name", false, true);
            when(dao.findByProviderNoAndUaoUpi(eq("999997"), any(byte[].class))).thenReturn(Optional.of(row));
            post(scenario, "save", "999997", "fake-upi", "New name");
            scenario.request.setParameter("defaultAuthority", "true");

            action(scenario).execute(scenario.request, scenario.response);

            verify(dao).merge(row);
            verify(dao, never()).persist(any(OneIdUaoAuthority.class));
            assertThat(row.getFriendlyName()).isEqualTo("New name");
            assertThat(row.isDefaultAuthority()).isTrue();
            assertThat(row.isActive()).isTrue();
            assertThat(row.getUpdatedBySecurityNo()).isEqualTo(OneIdActionScenario.SECURITY_NO);
            assertThat(row.getUpdatedAt()).isNotNull();
            verifyNoInteractions(grantDao, queueDao);
        }
    }

    @Test
    @DisplayName("should revoke that provider's browser grants for the UAO and release held cleanups when a save turns an active authority off")
    void shouldRevokeTheGrants_whenASaveTurnsAnActiveAuthorityOff() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            OneIdUaoAuthority row = existing("999997", "fake-upi", "Name", true, true);
            when(dao.findByProviderNoAndUaoUpi(eq("999997"), any(byte[].class))).thenReturn(Optional.of(row));
            post(scenario, "save", "999997", "fake-upi", "Name");
            scenario.request.setParameter("active", "false");

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(row.isActive()).isFalse();
            byte[] deployment = DEPLOYMENT.getBytes(StandardCharsets.UTF_8);
            verify(grantDao).revokeByDeploymentProviderAndUao(
                    aryEq(deployment), eq("999997"), eq("fake-upi"), any(Instant.class));
            // Only the revoked grants' tokens are sent for revocation at ONE ID; queueing the
            // deployment's would end every other user's connection.
            verify(queueDao).transitionHeldToPendingByRevokedProviderAndUao(
                    aryEq(deployment), eq("999997"), eq("fake-upi"), any(Instant.class));
            verify(queueDao, never()).transitionHeldToPendingByDeployment(any(), any());
        }
    }

    @Test
    @DisplayName("should revoke nothing when a save leaves an authority that was already off off")
    void shouldRevokeNothing_whenASaveKeepsAnInactiveAuthorityOff() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            OneIdUaoAuthority row = existing("999997", "fake-upi", "Name", false, false);
            when(dao.findByProviderNoAndUaoUpi(eq("999997"), any(byte[].class))).thenReturn(Optional.of(row));
            post(scenario, "save", "999997", "fake-upi", "Name");
            scenario.request.setParameter("active", "false");

            action(scenario).execute(scenario.request, scenario.response);

            verify(dao).merge(row);
            verifyNoInteractions(grantDao, queueDao);
        }
    }

    @Test
    @DisplayName("should revoke nothing when a save keeps an active authority on")
    void shouldRevokeNothing_whenASaveKeepsAnActiveAuthorityOn() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            OneIdUaoAuthority row = existing("999997", "fake-upi", "Name", false, true);
            when(dao.findByProviderNoAndUaoUpi(eq("999997"), any(byte[].class))).thenReturn(Optional.of(row));
            post(scenario, "save", "999997", "fake-upi", "Name");

            action(scenario).execute(scenario.request, scenario.response);

            verifyNoInteractions(grantDao, queueDao);
        }
    }

    // ---- deactivate ----

    @Test
    @DisplayName("should deactivate an existing authority, keep its name and default flag, and revoke its grants")
    void shouldDeactivateInPlace_whenARowExistsForThePair() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            OneIdUaoAuthority row = existing("999997", "fake-upi", "Kept name", true, true);
            when(dao.findByProviderNoAndUaoUpi(eq("999997"), any(byte[].class))).thenReturn(Optional.of(row));
            post(scenario, "deactivate", "999997", "fake-upi", null);

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(row.isActive()).isFalse();
            assertThat(row.getFriendlyName()).isEqualTo("Kept name");
            assertThat(row.isDefaultAuthority()).isTrue();
            assertThat(row.getUpdatedBySecurityNo()).isEqualTo(OneIdActionScenario.SECURITY_NO);
            verify(dao).merge(row);
            verify(dao, never()).persist(any(OneIdUaoAuthority.class));
            byte[] deployment = DEPLOYMENT.getBytes(StandardCharsets.UTF_8);
            verify(grantDao).revokeByDeploymentProviderAndUao(
                    aryEq(deployment), eq("999997"), eq("fake-upi"), any(Instant.class));
            // Only the revoked grants' tokens are sent for revocation at ONE ID; queueing the
            // deployment's would end every other user's connection.
            verify(queueDao).transitionHeldToPendingByRevokedProviderAndUao(
                    aryEq(deployment), eq("999997"), eq("fake-upi"), any(Instant.class));
            verify(queueDao, never()).transitionHeldToPendingByDeployment(any(), any());
            verify(audit).recordInTransaction(eq(DEPLOYMENT), eq("ONEID_UAO_UPDATED"), eq("SUCCESS"), eq("deactivate"), any(),
                    any(), any(), any(), any(), anyString());
        }
    }

    @Test
    @DisplayName("should save nothing and say so when a deactivate names a pair that does not exist")
    void shouldSaveNothing_whenADeactivateNamesAPairThatDoesNotExist() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            post(scenario, "deactivate", "999997", "fake-upi", null);

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdUaoErrorKey"))
                    .isEqualTo("oneid.admin.uao.error.assignmentNotFound");
            assertThat(scenario.request.getAttribute("oneIdUaoList")).isSameAs(listed);
            verifyNothingWritten();
        }
    }

    @ParameterizedTest(name = "operation=\"{0}\" is handled as a save")
    @ValueSource(strings = {"delete", "Save", "DEACTIVATE", "deactivate "})
    @DisplayName("should handle an operation that is not exactly save or deactivate as a save, which needs a friendly name")
    void shouldHandleAsASave_whenTheOperationIsNotExactlySaveOrDeactivate(String operation) throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            post(scenario, operation, "999997", "fake-upi", null);

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(scenario.request.getAttribute("oneIdUaoError"))
                    .isEqualTo("Provider number, UAO UPI, and friendly name are required.");
            verifyNothingWritten();
        }
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            post(scenario, operation, "999997", "fake-upi", "FAKE Clinic");

            action(scenario).execute(scenario.request, scenario.response);

            verify(dao).persist(any(OneIdUaoAuthority.class));
            assertThat(scenario.request.getAttribute("oneIdUaoError")).isNull();
        }
    }

    @Test
    @DisplayName("should keep an existing authority's friendly name when a request with no operation sends none")
    void shouldKeepTheFriendlyName_whenAnExistingRowIsUpdatedWithNoOperationAndNoName() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            OneIdUaoAuthority row = existing("999997", "fake-upi", "Old name", false, true);
            when(dao.findByProviderNoAndUaoUpi(eq("999997"), any(byte[].class))).thenReturn(Optional.of(row));
            post(scenario, null, "999997", "fake-upi", null);

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(row.getFriendlyName()).isEqualTo("Old name");
            verifyNothingWritten();
        }
    }

    @Test
    @DisplayName("should treat a lower-case post as a POST because the method is compared ignoring case")
    void shouldTreatALowerCasePostAsAPost_whenTheMethodIsCompared() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("post")) {
            scenario.grantOnly(CONFIG, "w");
            post(scenario, "save", "999997", "fake-upi", "FAKE Clinic");

            String result = action(scenario).execute(scenario.request, scenario.response);

            assertThat(result).isEqualTo(PageSupport.SUCCESS);
            assertThat(scenario.response.getStatus()).isNotEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            verify(dao).persist(any(OneIdUaoAuthority.class));
        }
    }

    @Test
    @DisplayName("should record the actor and the time when an authority is deactivated")
    void shouldRecordTheTime_whenAnAuthorityIsDeactivated() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            OneIdUaoAuthority row = existing("999997", "fake-upi", "Kept name", true, true);
            when(dao.findByProviderNoAndUaoUpi(eq("999997"), any(byte[].class))).thenReturn(Optional.of(row));
            post(scenario, "deactivate", "999997", "fake-upi", null);
            Instant before = Instant.now();

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(row.getUpdatedAt()).isBetween(before, Instant.now());
            assertThat(row.getUpdatedBySecurityNo()).isEqualTo(OneIdActionScenario.SECURITY_NO);
        }
    }

    @Test
    @DisplayName("should clear the default flag of an existing authority when an update does not send defaultAuthority")
    void shouldClearTheDefaultFlag_whenAnUpdateSendsNoDefaultAuthority() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            OneIdUaoAuthority row = existing("999997", "fake-upi", "Name", true, true);
            when(dao.findByProviderNoAndUaoUpi(eq("999997"), any(byte[].class))).thenReturn(Optional.of(row));
            post(scenario, "save", "999997", "fake-upi", "Name");

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(row.isDefaultAuthority()).isFalse();
            assertThat(row.isActive()).isTrue();
        }
    }

    @Test
    @DisplayName("should treat DEACTIVATE in capitals as an ordinary update that keeps an active authority active")
    void shouldKeepTheAuthorityActive_whenTheOperationIsDeactivateInCapitals() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("POST")) {
            scenario.grantOnly(CONFIG, "w");
            OneIdUaoAuthority row = existing("999997", "fake-upi", "Name", false, true);
            when(dao.findByProviderNoAndUaoUpi(eq("999997"), any(byte[].class))).thenReturn(Optional.of(row));
            post(scenario, "DEACTIVATE", "999997", "fake-upi", "Name");

            action(scenario).execute(scenario.request, scenario.response);

            assertThat(row.isActive()).isTrue();
            verify(dao).merge(row);
            verifyNoInteractions(grantDao, queueDao);
        }
    }
}
