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
package io.github.carlos_emr.carlos.signature.action;

import jakarta.servlet.http.HttpSession;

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
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DigitalSignatureUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("security")
@DisplayName("Signature pad")
class TabletSignatureControllerUnitTest {

    private static final String PAD = "/signature_pad/tabletSignature";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture servlet;
    private HttpSession session;

    @BeforeEach
    void setUp() {
        servlet = PageServletFixture.with(rights, TabletSignatureController.class, () -> new TabletSignatureController(rights));
        session = servlet.signedIn("GET", PAD).getSession();
        when(rights.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        grant("_eform");
    }

    @AfterEach
    void tearDown() {
        // Lets go of the captures that the pads have opened.
        session.invalidate();
        servlet.close();
    }

    @Test
    void shouldOpenACapture_whenAnEFormNamesThePatientOnly() throws Exception {
        MockHttpServletRequest request = open("demographicNo", "42");

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/signature_pad/tabletSignature.jsp");

        SignatureCaptureViewModel page = page(request);
        assertThat(page.module()).isEqualTo("E_FORM");
        assertThat(page.patient()).isEqualTo(42);
        assertThat(DigitalSignatureUtils.find(session, "999998", page.requestId())).isNotNull();
    }

    @Test
    void shouldShowThePad_forACaptureOfAnotherForm() throws Exception {
        grant("_con");
        String capture = DigitalSignatureUtils.issue(session, "999998", ModuleType.CONSULTATION, 42);
        MockHttpServletRequest request = open("signatureRequestId", capture, "ModuleType", "CONSULTATION", "demographicNo", "42");

        assertThat(servlet.send(request).getStatus()).isEqualTo(200);

        assertThat(page(request)).isEqualTo(new SignatureCaptureViewModel(capture, "CONSULTATION", 42));
    }

    /** The capture was made for one patient and one kind of form. */
    @ParameterizedTest
    @CsvSource({"demographicNo, 41", "demographicNo, 042", "ModuleType, PRESCRIPTION", "ModuleType, FAKE"})
    void shouldRefuse_whatDiffersFromTheCapture(String field, String value) throws Exception {
        MockHttpServletRequest first = open("demographicNo", "42");
        servlet.send(first);
        String capture = page(first).requestId();

        assertThat(servlet.send(open("signatureRequestId", capture, field, value)).getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "FAKE", "0123456789abcdef0123456789abcdef"})
    void shouldRefuse_aCaptureThatThisSessionDoesNotHave(String capture) throws Exception {
        assertThat(servlet.send(open("signatureRequestId", capture)).getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "FAKE", "0", "-1", "99999999999"})
    void shouldAnswerBadRequest_whenThereIsNoSuchPatientNumber(String patient) throws Exception {
        assertThat(servlet.send(open("demographicNo", patient)).getStatus()).isEqualTo(400);
        assertThat(servlet.send(open()).getStatus()).isEqualTo(400);
    }

    /** Only eForms open the pad without a capture. */
    @Test
    void shouldAnswerBadRequest_whenAnotherFormHasNoCapture() throws Exception {
        assertThat(servlet.send(open("demographicNo", "42", "ModuleType", "CONSULTATION")).getStatus()).isEqualTo(400);
        assertThat(servlet.send(open("demographicNo", "42", "ModuleType", "E_FORM")).getStatus()).isEqualTo(200);
    }

    @Test
    void shouldRefuse_whenEFormsMayNotBeWritten() throws Exception {
        when(rights.hasPrivilege(any(), eq("_eform"), eq("w"), isNull())).thenReturn(false);

        assertThat(servlet.send(open("demographicNo", "42")).getStatus()).isEqualTo(403);
        assertThat(servlet.send(servlet.request("GET", PAD)).getStatus()).isEqualTo(403);
    }

    @Test
    void shouldLeaveNoCaptureBehind_whenThePatientIsClosedToTheUser() throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(false);
        MockHttpServletRequest request = open("demographicNo", "42");

        assertThat(servlet.send(request).getStatus()).isEqualTo(403);

        assertThat(request.getAttribute("page")).isNull();
    }

    @Test
    void shouldAnswerOnlyToReading_atItsAddress() throws Exception {
        MockHttpServletResponse response = servlet.send(servlet.signedIn("POST", PAD));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
    }

    private void grant(String right) {
        when(rights.hasPrivilege(any(), eq(right), eq("w"), (String) isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq(right), eq("w"), eq("42"))).thenReturn(true);
    }

    private MockHttpServletRequest open(String... fields) {
        MockHttpServletRequest request = servlet.signedIn("GET", PAD);
        request.setSession(session);
        for (int i = 0; i < fields.length; i += 2) {
            request.setParameter(fields[i], fields[i + 1]);
        }
        return request;
    }

    private static SignatureCaptureViewModel page(MockHttpServletRequest request) {
        return (SignatureCaptureViewModel) request.getAttribute("page");
    }
}
