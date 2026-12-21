/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.ui.servlet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;


import io.github.carlos_emr.carlos.casemgmt.dao.ClientImageDAO;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import static org.mockito.Mockito.when;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockServletContext;

@DisplayName("ImageRenderingServlet")
@Tag("unit")
class ImageRenderingServletUnitTest extends CarlosUnitTestBase {

    private static final byte[] PNG_BYTES = new byte[]{
            (byte) 0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a, 1, 2, 3
    };

    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final SecurityInfoManager permissions = mock(SecurityInfoManager.class);

    @BeforeEach
    void setUp() {
        registerMock(ClientImageDAO.class, mock(ClientImageDAO.class));
        registerMock(SecurityInfoManager.class, permissions);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        when(permissions.hasPrivilege(actor, "_con", "w", (String) null)).thenReturn(true);
        when(permissions.hasPrivilege(actor, "_con", "w", "42")).thenReturn(true);
        when(permissions.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
    }

    @Test
    @DisplayName("returns exact uploaded PNG bytes for a temp signature preview")
    void shouldReturnExactPngBytes_forTempSignaturePreview() throws Exception {
        ImageRenderingServlet servlet = new ImageRenderingServlet();
        servlet.init(new MockServletConfig(new MockServletContext()));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/imageRenderingServlet");
        request.addParameter("source", ImageRenderingServlet.Source.signature_preview.name());
        String signatureRequestId = DigitalSignatureUtils.issue(request.getSession(), "999998", ModuleType.CONSULTATION, 42);
        DigitalSignatureUtils.find(request.getSession(), "999998", signatureRequestId).write(PNG_BYTES);
        request.addParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, signatureRequestId);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        MockHttpServletResponse response = new MockHttpServletResponse();

        servlet.doGet(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("image/png");
        assertThat(response.getContentAsByteArray()).containsExactly(PNG_BYTES);
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        request.getSession().invalidate();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        var denied = new MockHttpServletResponse();
        servlet.doGet(request, denied);
        assertThat(denied.getStatus()).isEqualTo(404);
    }

    @Test
    void shouldRejectPrivateSignatureTraversal_withoutLoggingItsValue() throws Exception {
        ImageRenderingServlet servlet = new ImageRenderingServlet();
        servlet.init(new MockServletConfig(new MockServletContext()));
        var request = new MockHttpServletRequest("GET", "/imageRenderingServlet");
        request.addParameter("source", ImageRenderingServlet.Source.signature_preview.name());
        request.addParameter(DigitalSignatureUtils.SIGNATURE_REQUEST_ID_KEY, "../FAKE-PRIVATE-PATIENT");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        var response = new MockHttpServletResponse();
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(ImageRenderingServlet.class)) {
            servlet.doGet(request, response);
            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(logs.events()).isNotEmpty();
            assertThat(String.join("\n", logs.messages())).doesNotContain("FAKE-PRIVATE-PATIENT");
            assertThat(logs.events()).allSatisfy(event -> assertThat(event.getThrown()).isNull());
        }
    }

    @Test
    @DisplayName("detects common signature image formats by magic bytes")
    void shouldDetectCommonSignatureImageTypes() {
        assertThat(ImageRenderingServlet.detectImageType(PNG_BYTES)).isEqualTo("png");
        assertThat(ImageRenderingServlet.detectImageType(new byte[]{(byte) 0xff, (byte) 0xd8, (byte) 0xff}))
                .isEqualTo("jpeg");
        assertThat(ImageRenderingServlet.detectImageType(new byte[]{'G', 'I', 'F', '8', '9', 'a'}))
                .isEqualTo("gif");
        assertThat(ImageRenderingServlet.detectImageType(new byte[]{1, 2, 3})).isEqualTo("jpeg");
    }
}
