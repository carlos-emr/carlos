/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.admin.web;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.lab.service.ProviderLinkingRulesService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("admin")
@Tag("security")
@DisplayName("Provider Linking Rules in the administration")
class ProviderLinkingRulesControllerUnitTest {

    private static final String PAGE = "/admin/providerLinkingRules";
    private static final String SAVE = "/admin/saveProviderLinkingRules";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ProviderLinkingRulesService rules = mock(ProviderLinkingRulesService.class);
    private PageServletFixture servlet;

    @BeforeEach
    void setUp() {
        servlet = PageServletFixture.with(rights, ProviderLinkingRulesController.class,
                () -> new ProviderLinkingRulesController(rights, rules));
    }

    @AfterEach
    void tearDown() {
        servlet.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRefuseThePage_withoutReadingTheAdministration(String method) throws Exception {
        assertThat(servlet.send(servlet.signedIn(method, PAGE)).getStatus()).isEqualTo(403);
        verifyNoInteractions(rules);
    }

    @ParameterizedTest
    @CsvSource({"true, false, true", "false, true, false"})
    void shouldShowTheSwitch_withWhatTheUserMayDo(boolean enabled, boolean mayChange, boolean saved) throws Exception {
        grant("r");
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(mayChange);
        when(rules.isEnabled()).thenReturn(enabled);
        MockHttpServletRequest request = servlet.signedIn("GET", PAGE);
        request.setParameter("saved", String.valueOf(saved));

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/providerLinkingRules.jsp");

        assertThat(request.getAttribute("page")).isEqualTo(new ProviderLinkingRulesViewModel(enabled, mayChange, saved));
    }

    @ParameterizedTest
    @CsvSource({"/admin/providerLinkingRules, POST, 'GET, HEAD'", "/admin/providerLinkingRules, PUT, 'GET, HEAD'",
            "/admin/providerLinkingRules, DELETE, 'GET, HEAD'", "/admin/saveProviderLinkingRules, GET, POST",
            "/admin/saveProviderLinkingRules, HEAD, POST", "/admin/saveProviderLinkingRules, PUT, POST"})
    void shouldRefuseAnotherMethod_beforeAnythingElse(String address, String method, String allowed) throws Exception {
        MockHttpServletRequest request = servlet.signedIn(method, address);
        request.setParameter("enabled", "true");

        MockHttpServletResponse response = servlet.send(request);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo(allowed);
        verifyNoInteractions(rights, rules);
    }

    /** The right to file laboratory results is not enough. */
    @Test
    void shouldRefuseToSave_withoutWritingTheAdministration() throws Exception {
        grant("r");
        when(rights.hasPrivilege(any(), eq("_lab"), eq("w"), isNull())).thenReturn(true);

        assertThat(save("enabled", "true").getStatus()).isEqualTo(403);
        verifyNoInteractions(rules);
    }

    /** A browser sends {@code true} for the ticked box and nothing for the empty one. */
    @ParameterizedTest
    @CsvSource({"true, true", "on, false", "'', false", ", false"})
    void shouldTurnTheSwitchAndShowThePageAgain_afterSaving(String sent, boolean enabled) throws Exception {
        grant("w");

        MockHttpServletResponse response = sent == null ? save() : save("enabled", sent);

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/admin/providerLinkingRules?saved=true");
        verify(rules).setEnabled(any(), eq(enabled));
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://evil.invalid/", "//evil.invalid/", "/../logout", "%0d%0aLocation:https://evil.invalid/"})
    void shouldStayInTheApplication_whateverTheRequestNames(String target) throws Exception {
        grant("w");

        assertThat(save("enabled", "true", "redirect", target, "returnUrl", target).getRedirectedUrl())
                .isEqualTo("/carlos/admin/providerLinkingRules?saved=true");
    }

    private void grant(String level) {
        when(rights.hasPrivilege(any(), eq("_admin"), eq(level), isNull())).thenReturn(true);
    }

    private MockHttpServletResponse save(String... fields) throws Exception {
        MockHttpServletRequest request = servlet.signedIn("POST", SAVE);
        for (int i = 0; i < fields.length; i += 2) {
            request.setParameter(fields[i], fields[i + 1]);
        }
        return servlet.send(request);
    }
}
