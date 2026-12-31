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
package io.github.carlos_emr.carlos.eform.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;


import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.eform.EFormInstanceService;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Pins the redirect after the POST that deletes or restores a patient's or independent eForm
 * ({@code eform/removeEForm}, {@code eform/unRemoveEForm}). A forward would keep the POST, and
 * the list pages accept only GET: a successful delete would show "CARLOS Error: 405".
 */
@Tag("unit")
@Tag("eform")
class EFormListRedirectUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should append only the named context params, URL-encoded")
    void shouldAppendNamedParams_withUrlEncoding() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getParameter("demographic_no")).thenReturn("42");
        when(request.getParameter("group_view")).thenReturn("Intake & Forms");
        when(request.getParameter("parentAjaxId")).thenReturn("eforms");
        when(request.getParameter("fdid")).thenReturn("99");

        String target = EFormListRedirect.to("/eform/efmpatientformlist", request,
                "demographic_no", "group_view", "parentAjaxId", "appointment", "orderby");

        assertThat(target).isEqualTo(
                "/eform/efmpatientformlist?demographic_no=42&group_view=Intake+%26+Forms&parentAjaxId=eforms");
    }

    @Test
    @DisplayName("should return the bare path when no context params are present")
    void shouldReturnBarePath_whenNoParamsPresent() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getParameter("orderby")).thenReturn("");

        assertThat(EFormListRedirect.to("/eform/efmmanageindependent", request, "orderby"))
                .isEqualTo("/eform/efmmanageindependent");
    }

    @Test
    @DisplayName("should encode expression and URL metacharacters so request data cannot reshape the target")
    void shouldEncodeMetacharacters_forHostileValue() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getParameter("parentAjaxId")).thenReturn("${1+1}&x=/evil?y#z");

        String target = EFormListRedirect.to("/eform/efmpatientformlistdeleted", request, "parentAjaxId");

        assertThat(target)
                .startsWith("/eform/efmpatientformlistdeleted?parentAjaxId=")
                .doesNotContain("${", "&x=", "#", "?y");
    }

    @ParameterizedTest
    @CsvSource({
            "/eform/removeEForm, /eform/efmpatientformlist?demographic_no=42",
            "/eform/unRemoveEForm, /eform/efmpatientformlistdeleted?demographic_no=42",
    })
    @DisplayName("should redirect, not forward, after eForm delete and restore")
    void shouldRedirect_forRemoveAndUnRemoveEForm(String address, String target) throws Exception {
        assertRedirect(address, target);
    }

    /** Posts a change through the page servlet, as a provider who may make it. */
    private void assertRedirect(String address, String target) throws Exception {
        authorizeEndpoint("w", "_eform", "_admin.eform");
        createAndRegisterMock(EFormInstanceService.class);
        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(PageRoutes.of(address).controllerType());
                MockedStatic<EFormUtil> _ = mockStatic(EFormUtil.class)) {
            MockHttpServletRequest request = pages.signedIn("POST", address);
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
            request.setParameter("demographic_no", "42");
            request.setParameter("fdid", "7");
            request.setParameter("fid", "8");
            request.setParameter("groupName", "FAKE group");
            request.setParameter("group_name", "FAKE group");

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getRedirectedUrl()).isEqualTo(PageServletFixture.CONTEXT_PATH + target);
            assertThat(response.getForwardedUrl()).isNull();
            assertThat(response.getContentAsString()).isEmpty();
        }
    }
}
