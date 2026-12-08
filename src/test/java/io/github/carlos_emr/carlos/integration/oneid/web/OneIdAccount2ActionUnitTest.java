/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdStepUpService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Which ONE ID grant the account page shows ({@link OneIdAccount2Action}).
 *
 * <p>The page names the grant's flow and organisation. It must name the grant gateway calls use:
 * the step-up grant whenever the session holds one, the Direct ONE ID grant otherwise.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID account page grant")
class OneIdAccount2ActionUnitTest extends CarlosUnitTestBase {

    private static final String DIRECT_HANDLE = "direct-grant-handle";
    private static final String STEP_UP_HANDLE = "step-up-grant-handle";

    private OneIdProfileRuntimeLoader profileLoader;
    private OneIdAccountLinkDao accountLinkDao;
    private OneIdBrowserGrantDao browserGrantDao;
    private OneIdBrowserGrant directGrant;
    private OneIdBrowserGrant stepUpGrant;

    @BeforeEach
    void setUp() {
        profileLoader = mock(OneIdProfileRuntimeLoader.class);
        OneIdDeploymentTrustRoots trustRoots = mock(OneIdDeploymentTrustRoots.class);
        when(trustRoots.getDeploymentId()).thenReturn("carlos-on-clinic-1");
        when(profileLoader.getTrustRoots()).thenReturn(trustRoots);
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.empty());

        accountLinkDao = mock(OneIdAccountLinkDao.class);
        when(accountLinkDao.findByDeploymentAndSecurityNo(any(), any())).thenReturn(Optional.empty());

        browserGrantDao = mock(OneIdBrowserGrantDao.class);
        directGrant = new OneIdBrowserGrant();
        directGrant.setId(55L);
        directGrant.setSelectedUaoUpi("2.16.840.1.113883.3.239.9:100000000001");
        stepUpGrant = new OneIdBrowserGrant();
        stepUpGrant.setId(77L);
        stepUpGrant.setSelectedUaoUpi("2.16.840.1.113883.3.239.9:100000000002");
        when(browserGrantDao.findByGrantHandleSha256(sha(DIRECT_HANDLE))).thenReturn(Optional.of(directGrant));
        when(browserGrantDao.findByGrantHandleSha256(sha(STEP_UP_HANDLE))).thenReturn(Optional.of(stepUpGrant));
    }

    @Test
    @DisplayName("should show the step-up grant when the session holds a direct and a step-up grant")
    void shouldShowStepUpGrant_whenSessionHoldsBothGrants() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            scenario.request.getSession(true).setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, DIRECT_HANDLE);
            scenario.request.getSession(false)
                    .setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, STEP_UP_HANDLE);

            String result = action(scenario).execute();

            assertThat(result).isEqualTo(ActionSupport.SUCCESS);
            assertThat(scenario.request.getAttribute("oneIdActiveGrant")).isSameAs(stepUpGrant);
            // The session is still a Direct ONE ID session for the page's other decisions.
            assertThat(scenario.request.getAttribute("oneIdIsDirectPrimary")).isEqualTo(Boolean.TRUE);
        }
    }

    @Test
    @DisplayName("should show the direct grant when the session holds no step-up grant")
    void shouldShowDirectGrant_whenSessionHoldsNoStepUpGrant() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            scenario.request.getSession(true).setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, DIRECT_HANDLE);

            action(scenario).execute();

            assertThat(scenario.request.getAttribute("oneIdActiveGrant")).isSameAs(directGrant);
        }
    }

    @Test
    @DisplayName("should show no grant when the session holds neither handle")
    void shouldShowNoGrant_whenSessionHoldsNoHandle() throws Exception {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantOnly(OneIdPrivileges.USE, "r");
            scenario.request.getSession(true);

            action(scenario).execute();

            assertThat(scenario.request.getAttribute("oneIdActiveGrant")).isNull();
            verifyNoInteractions(browserGrantDao);
        }
    }

    @Test
    @DisplayName("should refuse naming the ONE ID use object and read no grant when the read right is missing")
    void shouldRefuseNamingTheObject_whenTheReadRightIsMissing() {
        try (OneIdActionScenario scenario = new OneIdActionScenario("GET")) {
            scenario.grantEverythingBut(OneIdPrivileges.USE, "r");
            scenario.request.getSession(true)
                    .setAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE, STEP_UP_HANDLE);

            assertThatThrownBy(() -> action(scenario).execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (" + OneIdPrivileges.USE + ")");
            verifyNoInteractions(browserGrantDao);
        }
    }

    private OneIdAccount2Action action(OneIdActionScenario scenario) {
        return new OneIdAccount2Action(
                OneIdActionScenario.ontario(), scenario.securityInfoManager, profileLoader,
                accountLinkDao, browserGrantDao);
    }

    private static String sha(String rawHandle) {
        return OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(rawHandle));
    }
}
