/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 * Maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.library.eforms;

import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("security")
@DisplayName("Script for signatures on eForms")
class SignatureControlControllerUnitTest {

    private static final String SCRIPT = "/library/eforms/signatureControl";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture servlet;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_eform"), eq("w"), isNull())).thenReturn(true);
        servlet = PageServletFixture.with(rights, SignatureControlController.class, SignatureControlController::new);
    }

    @AfterEach
    void tearDown() {
        servlet.close();
    }

    /** Installed eForms name the address that ends in .jsp. */
    @ParameterizedTest
    @ValueSource(strings = {SCRIPT, SCRIPT + ".jsp"})
    void shouldSendTheScript_atBothAddresses(String address) throws Exception {
        MockHttpServletRequest request = servlet.signedIn("GET", address);
        request.addPreferredLocale(Locale.CANADA_FRENCH);

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/library/eforms/signatureControl.jsp");

        SignatureControlViewModel page = (SignatureControlViewModel) request.getAttribute("page");
        assertThat(page.enabled()).isEqualTo(CarlosProperties.getInstance().isEFormSignatureEnabled());
        assertThat(page.locale().getLanguage()).isEqualTo("fr");
    }

    @Test
    void shouldRefuse_whenEFormsMayOnlyBeRead() throws Exception {
        when(rights.hasPrivilege(any(), eq("_eform"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_eform"), eq("r"), isNull())).thenReturn(true);

        assertThat(servlet.send(servlet.signedIn("GET", SCRIPT)).getStatus()).isEqualTo(403);
        assertThat(servlet.send(servlet.request("GET", SCRIPT)).getStatus()).isEqualTo(403);
    }

    @Test
    void shouldAnswerOnlyToReading_atItsAddress() throws Exception {
        MockHttpServletResponse response = servlet.send(servlet.signedIn("POST", SCRIPT));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
    }
}
