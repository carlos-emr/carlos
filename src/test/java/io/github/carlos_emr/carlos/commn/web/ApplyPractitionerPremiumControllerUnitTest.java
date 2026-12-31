/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.service.PractitionerPremiumService;
import io.github.carlos_emr.carlos.commn.service.PractitionerPremiumService.Choice;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** What is stored is in {@code PractitionerPremiumServiceIntegrationTest}. */
@DisplayName("ApplyPractitionerPremiumController")
@Tag("unit")
@Tag("billing")
class ApplyPractitionerPremiumControllerUnitTest {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final PractitionerPremiumService premiums = mock(PractitionerPremiumService.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, ApplyPractitionerPremiumController.class,
            () -> new ApplyPractitionerPremiumController(premiums));

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        when(premiums.apply(anyInt(), anyMap())).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @Test
    void shouldStoreWhatStandsBesideEachPremium_andShowTheRemittanceAgain() throws Exception {
        MockHttpServletResponse response = send("POST", "rano", "71", "providerNo101", "999998", "providerNo102", "999997",
                "choosePremium102", "Y", "providerNo103", "");

        verify(premiums).apply(71, Map.of("101", new Choice("999998", false), "102", new Choice("999997", true)));
        assertThat(response.getForwardedUrl()).isEqualTo("/billing/CA/ON/ViewGenRADesc");
    }

    @Test
    void shouldSaySo_whenAProviderIsUnknown() throws Exception {
        when(premiums.apply(anyInt(), anyMap())).thenReturn(false);

        assertThat(send("POST", "rano", "71", "providerNo101", "654321").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/error/failure.jsp");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "abc", "12x", "99999999999"})
    void shouldStoreNothing_whenTheRemittanceIsNotNamed(String remittance) throws Exception {
        MockHttpServletResponse response = remittance == null ? send("POST") : send("POST", "rano", remittance);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(premiums);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldStoreNothing_whenTheRequestIsNoPost(String method) throws Exception {
        MockHttpServletResponse response = send(method, "rano", "71", "providerNo101", "999998");

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(premiums);
    }

    @Test
    void shouldRefuse_whenTheRightIsMissing() throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);

        assertThat(send("POST", "rano", "71").getStatus()).isEqualTo(403);
        verifyNoInteractions(premiums);
    }

    private MockHttpServletResponse send(String method, String... parameters) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, "/billing/CA/ON/ApplyPractitionerPremium");
        for (int i = 0; i < parameters.length; i += 2) {
            request.addParameter(parameters[i], parameters[i + 1]);
        }
        return pages.send(request);
    }
}
