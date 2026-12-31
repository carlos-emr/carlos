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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.util.ExtPrint;
import io.github.carlos_emr.carlos.casemgmt.util.ExtPrintLoader;
import io.github.carlos_emr.carlos.casemgmt.util.ExtPrintRegistry;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** HTTP error and privilege contracts for chart print registration. */
@Tag("unit")
class ExtPrintRegistryControllerUnitTest {
    private static final String BEAN = "extPrintIssue4171Test";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture pages;
    private MockedStatic<ExtPrintRegistry> registry;

    @BeforeEach
    void open() {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("w"), isNull())).thenReturn(true);
        // One configured section.
        pages = PageServletFixture.with(rights, ExtPrintRegistryController.class,
                () -> new ExtPrintRegistryController(new ExtPrintLoader(Map.of(BEAN, mock(ExtPrint.class)))));
        registry = mockStatic(ExtPrintRegistry.class);
    }

    @AfterEach
    void close() {
        registry.close();
        pages.close();
    }

    private MockHttpServletResponse send(String method, String name, String bean) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, "/casemgmt/ExtPrintRegistry");
        if (name != null) {
            request.setParameter("name", name);
        }
        if (bean != null) {
            request.setParameter("bean", bean);
        }
        return pages.send(request);
    }

    @ParameterizedTest(name = "name={0}, bean={1}")
    @CsvSource({"arbitraryAlias," + BEAN, "Issue4171Missing,extPrintIssue4171Missing", "," + BEAN, "Issue4171Test,",
        "' ','extPrint '"})
    void shouldRefuseTheSection_beforeItTakesAPlaceOfTheRegistry(String name, String bean) throws Exception {
        assertThat(send("POST", name, bean).getStatus()).isEqualTo(400);
        registry.verifyNoInteractions();
    }

    @Test
    void shouldRejectGet_beforeRegistration() throws Exception {
        MockHttpServletResponse response = send("GET", "Issue4171Test", BEAN);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).contains("POST").doesNotContain("GET");
        registry.verifyNoInteractions();
    }

    @Test
    void shouldRejectRegistration_withoutPrivilege() throws Exception {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("w"), isNull())).thenReturn(false);
        assertThat(send("POST", "Issue4171Test", BEAN).getStatus()).isEqualTo(403);
        registry.verifyNoInteractions();
    }

    @Test
    void shouldReturnConflict_whenRegistryIsFull() throws Exception {
        registry.when(() -> ExtPrintRegistry.addEntry("Issue4171Test", BEAN)).thenThrow(new IllegalStateException("full"));
        assertThat(send("POST", "Issue4171Test", BEAN).getStatus()).isEqualTo(409);
    }

    @Test
    void shouldRegisterExtension_withAuthorizedPost() throws Exception {
        MockHttpServletResponse response = send("POST", "Issue4171Test", BEAN);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(response.getContentAsString()).isEmpty();
        registry.verify(() -> ExtPrintRegistry.addEntry("Issue4171Test", BEAN));
    }
}
