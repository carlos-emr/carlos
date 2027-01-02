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
package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.service.ReportProviderListService;
import io.github.carlos_emr.carlos.report.service.ReportProviderListService.Member;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** @since 2026-12-09 */
@Tag("unit")
@Tag("report")
@DisplayName("Saving the providers of a report")
class DbManageProviderControllerUnitTest {

    private static final String ADDRESS = "/oscarReport/DbManageProvider";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ReportProviderListService lists = mock(ReportProviderListService.class);
    private PageServletFixture pages;

    @BeforeEach
    void startPages() {
        pages = PageServletFixture.with(rights, DbManageProviderController.class, () -> new DbManageProviderController(lists));
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    /** The role doctor has "o" on _admin.reporting, so an administrator who is also a doctor comes in through _admin. */
    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.reporting"})
    @DisplayName("should store the ticked providers for each kind of administrator")
    void shouldStoreTickedProviders_forAdministrator(String object) throws Exception {
        grant(object);
        MockHttpServletRequest request = request("POST", "visitreport");
        request.addParameter("provider", "999998|FAKE team, north", "999997|B", "");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/oscarReport/dbManageProvider.jsp");

        assertThat(request.getAttribute("action")).isEqualTo("visitreport");
        verify(lists).replace("visitreport", List.of(new Member("999998", "FAKE team, north"), new Member("999997", "B")));
    }

    @Test
    @DisplayName("should not divide the name of a team at a comma")
    void shouldKeepTeamWhole_withOneTickedBox() throws Exception {
        grant("_admin");
        MockHttpServletRequest request = request("POST", "visitreport");
        request.addParameter("provider", "999998|FAKE team, north");

        pages.send(request);

        verify(lists).replace("visitreport", List.of(new Member("999998", "FAKE team, north")));
    }

    @Test
    @DisplayName("should store an empty list when the form says that no box is ticked")
    void shouldStoreEmptyList_withoutTickedBox() throws Exception {
        grant("_admin");
        MockHttpServletRequest request = request("POST", "visitreport");
        request.addParameter("provider", "");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/oscarReport/dbManageProvider.jsp");

        verify(lists).replace("visitreport", List.of());
    }

    @ParameterizedTest
    @ValueSource(strings = {"remark", "provider0", "count"})
    @DisplayName("should answer 400 and keep the list when the field with the providers is missing")
    void shouldKeepList_withoutProvidersInTheForm(String name) throws Exception {
        grant("_admin");
        MockHttpServletRequest request = request("POST", "visitreport");
        request.addParameter(name, "999998|A");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(lists);
    }

    @ParameterizedTest
    @ValueSource(strings = {"|A", "999997"})
    @DisplayName("should answer 400 and keep the list when an entry lacks the provider or the team")
    void shouldKeepList_withUnreadableEntry(String entry) throws Exception {
        grant("_admin");
        MockHttpServletRequest request = request("POST", "visitreport");
        request.addParameter("provider", "999998|A", entry, "");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(lists);
    }

    @Test
    @DisplayName("should refuse a user with neither right")
    void shouldRefuseUser_withoutRight() throws Exception {
        grant("_report");

        assertThat(pages.send(request("POST", "visitreport")).getStatus()).isEqualTo(403);

        verifyNoInteractions(lists);
    }

    @Test
    @DisplayName("should answer 400 without the name of the report")
    void shouldAnswerBadRequest_withoutReport() throws Exception {
        grant("_admin");

        assertThat(pages.send(request("POST", " ")).getStatus()).isEqualTo(400);
        MockHttpServletResponse missing = pages.send(pages.signedIn("POST", ADDRESS));

        assertThat(missing.getStatus()).isEqualTo(400);
        verifyNoInteractions(lists);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    @DisplayName("should store nothing for any other method than POST")
    void shouldRefuseMethod_otherThanPost(String method) throws Exception {
        grant("_admin");

        assertThat(pages.send(request(method, "visitreport")).getStatus()).isEqualTo(405);

        verifyNoInteractions(lists);
    }

    private void grant(String object) {
        when(rights.hasPrivilege(any(), eq(object), eq("w"), any())).thenReturn(true);
    }

    private MockHttpServletRequest request(String method, String report) {
        MockHttpServletRequest request = pages.signedIn(method, ADDRESS);
        request.addParameter("action", report);
        return request;
    }
}
