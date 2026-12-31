/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.service.ProviderNotificationPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

@Tag("unit")
@DisplayName("The note that a provider has seen a message")
class ProviderNotificationControllerUnitTest {

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ProviderNotificationPersister notifications = mock(ProviderNotificationPersister.class);
    private PageServletFixture pages;

    @BeforeEach
    void prepare() {
        pages = PageServletFixture.with(rights, ProviderNotificationController.class,
                () -> new ProviderNotificationController(notifications));
        when(rights.hasPrivilege(any(), eq("_pref"), eq("w"), any())).thenReturn(true);
    }

    @AfterEach
    void release() {
        pages.close();
    }

    private MockHttpServletResponse send(String verb, Map<String, String> values) throws Exception {
        MockHttpServletRequest request = pages.signedIn(verb, "/notification/create");
        values.forEach(request::setParameter);
        return pages.send(request);
    }

    @Test
    void shouldStoreTheNote_ofTheSignedInProvider() throws Exception {
        when(notifications.replace("999998", "drug", "D-7")).thenReturn(31);

        MockHttpServletResponse answer = send("POST", Map.of("type", "drug", "id", "D-7"));

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(new ObjectMapper().readTree(answer.getContentAsString()))
                .isEqualTo(new ObjectMapper().readTree("{\"id\": 31, \"status\": \"success\"}"));
    }

    @Test
    void shouldStoreNothing_forAnUnusableRequest() throws Exception {
        Map<String, String> usable = Map.of("type", "drug", "id", "D-7");
        assertThat(send("POST", Map.of("type", "drug")).getStatus()).isEqualTo(400);
        assertThat(send("POST", Map.of("type", "drug", "id", "x".repeat(256))).getStatus()).isEqualTo(400);
        assertThat(send("GET", usable).getStatus()).isEqualTo(405);
        when(rights.hasPrivilege(any(), eq("_pref"), eq("w"), any())).thenReturn(false);
        assertThat(send("POST", usable).getStatus()).isEqualTo(403);

        verifyNoInteractions(notifications);
    }
}
