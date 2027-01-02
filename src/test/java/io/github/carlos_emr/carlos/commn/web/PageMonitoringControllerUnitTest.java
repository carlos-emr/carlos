/* Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.appointment.service.AppointmentSlotLockService;
import io.github.carlos_emr.carlos.appointment.service.AppointmentSlotLockService.Viewer;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * What Add Appointment gets when it keeps its time slot locked.
 *
 * @since 2026-10-19
 */
@DisplayName("Requests that keep a time slot locked")
@Tag("unit")
@Tag("appointment")
class PageMonitoringControllerUnitTest {

    private static final String SLOT = "999998|2026-10-19|10:00|10:15";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final AppointmentSlotLockService locks = mock(AppointmentSlotLockService.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, PageMonitoringController.class,
            () -> new PageMonitoringController(locks));

    @AfterEach
    void close() {
        pages.close();
    }

    @Test
    @DisplayName("should tell a user without the admin right who has the slot open")
    void shouldNameViewers_forUserWhoMayBook() throws Exception {
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("w"), isNull())).thenReturn(true);
        when(locks.refresh(any(), eq(SLOT), eq(60))).thenReturn(List.of(new Viewer(true, false, "Holder, FAKE")));

        MockHttpServletResponse answer = send("POST", "/PageMonitoringUpdate");

        assertThat(answer.getContentType()).startsWith("application/json");
        assertThat(answer.getContentAsString()).isEqualTo("[{\"locked\":true,\"self\":false,\"providerName\":\"Holder, FAKE\"}]");
    }

    @Test
    @DisplayName("should free the slot when the page closes")
    void shouldFreeSlot_whenPageCloses() throws Exception {
        when(rights.hasPrivilege(any(), eq("_appointment"), eq("w"), isNull())).thenReturn(true);

        assertThat(send("POST", "/PageMonitoringCancel").getStatus()).isEqualTo(204);

        verify(locks).release(any(), eq(SLOT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/PageMonitoringUpdate", "/PageMonitoringCancel"})
    @DisplayName("should refuse a user who may not book, and any GET")
    void shouldRefuse_withoutRightOrByGet(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin"), any(), isNull())).thenReturn(true);

        assertThat(send("POST", address).getStatus()).isEqualTo(403);
        assertThat(send("GET", address).getStatus()).isEqualTo(405);

        verifyNoInteractions(locks);
    }

    private MockHttpServletResponse send(String method, String address) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.setParameter("pageId", SLOT);
        request.setParameter("timeout", "60");
        return pages.send(request);
    }
}
