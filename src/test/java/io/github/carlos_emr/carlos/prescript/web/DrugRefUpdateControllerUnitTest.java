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
package io.github.carlos_emr.carlos.prescript.web;

import java.util.HashMap;
import java.util.Map;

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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.service.DrugRefUpdateService;
import io.github.carlos_emr.carlos.prescript.service.DrugRefUpdateService.Version;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("The update of the drug database")
@Tag("unit")
@Tag("rx")
class DrugRefUpdateControllerUnitTest extends CarlosUnitTestBase {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final DrugRefUpdateService drugRef = mock(DrugRefUpdateService.class);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        when(drugRef.version(anyBoolean())).thenReturn(new Version(Map.of("lastUpdate", "2026-12-25"), false));
        when(drugRef.updateStatus()).thenReturn(Map.of("state", "IDLE"));
        pages = PageServletFixture.with(rights, DrugRefUpdateController.class,
                () -> new DrugRefUpdateController(rights, drugRef));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    /** Prescribers see the version, readers of the administration also the status, and only its writers start an update. */
    @ParameterizedTest
    @CsvSource({
            "GET,/rx/drugrefVersion,_rx,r,200",
            "GET,/carlosrx/drugrefVersion,_rx,r,200",
            "GET,/rx/drugrefUpdateStatus,_rx,w,403",
            "POST,/rx/startDrugrefUpdate,_rx,w,403",
            "GET,/rx/drugrefVersion,_admin.misc,r,200",
            "GET,/rx/drugrefUpdateStatus,_admin.misc,r,200",
            "POST,/rx/startDrugrefUpdate,_admin.misc,r,403",
            "POST,/rx/startDrugrefUpdate,_admin.misc,w,200",
            "POST,/rx/startDrugrefUpdate,_admin,w,200"})
    void shouldAnswer_forTheRightOfTheUser(String method, String address, String object, String level, int status) throws Exception {
        grant(object, level);

        assertThat(pages.send(pages.signedIn(method, address)).getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldStartNoUpdate_whenALinkIsFollowed(String method) throws Exception {
        grant("_admin", "w");

        MockHttpServletResponse response = pages.send(pages.signedIn(method, "/rx/startDrugrefUpdate"));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verify(drugRef, never()).startUpdate();
    }

    @ParameterizedTest
    @CsvSource({"r,false", "w,true"})
    void shouldOfferTheUpdate_onlyWithTheRightToWrite(String level, boolean offered) throws Exception {
        grant("_admin.misc", level);
        MockHttpServletRequest request = pages.signedIn("GET", "/admin/ViewUpdateDrugref");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/updateDrugref.jsp");
        assertThat(request.getAttribute("page")).isEqualTo(new DrugRefUpdateViewModel(offered));
    }

    @Test
    void shouldAnswerNoResult_whenTheStartIsNotConfirmed() throws Exception {
        grant("_admin", "w");
        when(drugRef.startUpdate()).thenReturn(null);

        assertThat(pages.send(pages.signedIn("POST", "/rx/startDrugrefUpdate")).getContentAsString()).isEqualTo("{\"result\":null}");
    }

    @Test
    void shouldTellThePage_whetherTheVersionIsCached() throws Exception {
        grant("_rx", "r");
        when(drugRef.version(false)).thenReturn(new Version(neverUpdated(), true));
        when(drugRef.version(true)).thenReturn(new Version(neverUpdated(), false));
        MockHttpServletRequest fresh = pages.signedIn("GET", "/rx/drugrefVersion");
        fresh.setParameter("fresh", "true");

        MockHttpServletResponse cached = pages.send(pages.signedIn("GET", "/rx/drugrefVersion"));

        assertThat(cached.getHeader("X-DrugRef-Verify-Cache")).isEqualTo("HIT");
        assertThat(cached.getContentAsString()).contains("\"lastUpdate\":null", "\"drugDatabase\":\"DPD\"");
        assertThat(pages.send(fresh).getHeader("X-DrugRef-Verify-Cache")).isNull();
    }

    /** Every question for a right reads the roles of the user from the database, and every prescribing page asks for the version. */
    @Test
    void shouldAskForOneRight_whenAPrescriberAsksForTheVersion() throws Exception {
        grant("_rx", "r");

        pages.send(pages.signedIn("GET", "/rx/drugrefVersion"));

        verify(rights, never()).hasPrivilege(any(), eq("_admin"), any(), any());
        verify(rights, never()).hasPrivilege(any(), eq("_admin.misc"), any(), any());
    }

    private void grant(String object, String level) {
        when(rights.hasPrivilege(any(), eq(object), eq("r"), any())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq(object), eq("w"), any())).thenReturn("w".equals(level));
    }

    private static Map<String, String> neverUpdated() {
        Map<String, String> values = new HashMap<>(Map.of("drugDatabase", "DPD", "version", "2026.1"));
        values.put("lastUpdate", null);
        return values;
    }
}
