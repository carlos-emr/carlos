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
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.chartspace.ChartSpacePhotoPersister.SavedPhotoDto;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;


/**
 * Unit tests for {@link ChartSpacePhotoController}: POST only, the patient checks plus {@code _edoc w},
 * and the answers for a missing or unusable upload.
 */
@Tag("unit")
@DisplayName("ChartSpacePhotoController")
class ChartSpacePhotoControllerUnitTest {

    private static final String SESSION_KEY = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String ADDRESS = "/encounter/chartspace/photo";

    private PageServletFixture pages;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo info;
    private SecurityInfoManager security;
    private ChartSpacePhotoPersister persister;
    private ChartSpacePhotoController action;

    @BeforeEach
    void setUp() throws Exception {
        info = mock(LoggedInInfo.class);
        security = mock(SecurityInfoManager.class);
        CaseManagementManager caseManagement = mock(CaseManagementManager.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        for (String object : new String[] {"_eChart", "_demographic"}) {
            when(security.hasPrivilege(any(), eq(object), eq("r"), eq("2"))).thenReturn(true);
        }
        when(security.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("2"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(2))).thenReturn(true);
        when(caseManagement.isClientInProgramDomain("999998", "2")).thenReturn(true);
        persister = mock(ChartSpacePhotoPersister.class);
        when(persister.patientExists(any(), anyInt())).thenReturn(true);
        action = new ChartSpacePhotoController(new ChartSpaceRequestValidator(security, caseManagement), security, persister);
        pages = PageServletFixture.with(security, ChartSpacePhotoController.class, () -> action);
        request = pages.signedIn("POST", ADDRESS);
        request.getSession().setAttribute(SESSION_KEY, info);
        choose(ChartSpacePhotoPersisterUnitTest.JPEG);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    /** The form of the widget, as a browser sends it: the patient and the photo. */
    private void choose(byte[] photo) throws IOException {
        var body = new ByteArrayOutputStream();
        body.write(part("demographicNo\"", "2\r\n"));
        body.write(part("photo\"; filename=\"FAKE.jpg\"\r\nContent-Type: image/jpeg", ""));
        body.write(photo);
        body.write("\r\n--FAKE--\r\n".getBytes(StandardCharsets.US_ASCII));
        fill(body.toByteArray());
    }

    private static byte[] part(String name, String value) {
        return ("--FAKE\r\nContent-Disposition: form-data; name=\"" + name + "\r\n\r\n" + value)
                .getBytes(StandardCharsets.US_ASCII);
    }

    private void fill(byte[] body) {
        request.setContentType("multipart/form-data; boundary=FAKE");
        request.setContent(body);
    }

    private void send() throws Exception {
        response = pages.send(request);
    }

    @Test
    @DisplayName("should file the photo and answer its document id as JSON")
    void shouldFilePhoto_whenAuthorized() throws Exception {
        var document = new SavedPhotoDto(77, "Photo 2026-12-07 10:00");
        when(persister.save(info, 2, ChartSpacePhotoPersisterUnitTest.JPEG)).thenReturn(Optional.of(document));

        send();

        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode body = JSON.readTree(response.getContentAsString());
        // The widget counts a photo as filed only on a positive JSON integer id (chartspace-photo.js).
        assertThat(body.get("id").isInt()).isTrue();
        assertThat(body.get("id").intValue()).isEqualTo(77);
        assertThat(body.get("description").asText()).isEqualTo("Photo 2026-12-07 10:00");
    }

    /** Sends the photo in a new request of the same browser: the content of a request can be read only once. */
    private void submit(String uploadId) throws Exception {
        HttpSession session = request.getSession();
        request = pages.request("POST", ADDRESS);
        request.setSession(session);
        choose(ChartSpacePhotoPersisterUnitTest.JPEG);
        request.addHeader("X-ChartSpace-Upload", uploadId);
        send();
    }

    @Test
    @DisplayName("should file a replayed POST only once and accept a separate choice of the same file")
    void shouldRejectReplay_whileAcceptingNewUploadId() throws Exception {
        var document = new SavedPhotoDto(77, null);
        when(persister.save(any(), anyInt(), any())).thenReturn(Optional.of(document));
        String first = "a".repeat(32);

        submit(first);
        assertThat(response.getStatus()).isEqualTo(200);
        submit(first);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).isEmpty();
        verify(persister).save(any(), anyInt(), any());

        submit("b".repeat(32));
        assertThat(response.getStatus()).isEqualTo(200);
        verify(persister, times(2)).save(any(), anyInt(), any());
    }

    @Test
    @DisplayName("should keep a claim when the first save has an unknown outcome")
    void shouldRejectReplay_afterStorageError() throws Exception {
        when(persister.save(any(), anyInt(), any())).thenThrow(new IOException("FAKE"));
        String id = "c".repeat(32);

        submit(id);
        assertThat(response.getStatus()).isEqualTo(500);
        submit(id);

        assertThat(response.getStatus()).isEqualTo(409);
        verify(persister).save(any(), anyInt(), any());
    }

    @Test
    @DisplayName("should decline a malformed upload ID before writing")
    void shouldRejectUpload_withMalformedId() throws Exception {
        submit("invalid");

        assertThat(response.getStatus()).isEqualTo(409);
        verify(persister, never()).save(any(), anyInt(), any());
    }

    @Test
    @DisplayName("should retain only the most recent upload IDs in this session")
    void shouldForgetOldestUploadId_whenHistoryIsFull() throws Exception {
        when(persister.save(any(), anyInt(), any())).thenReturn(Optional.empty());
        for (int i = 0; i <= 64; i++) {
            submit("%032x".formatted(i));
            assertThat(response.getStatus()).isEqualTo(415);
        }
        submit("%032x".formatted(1));
        assertThat(response.getStatus()).isEqualTo(409);
        submit("%032x".formatted(0));
        assertThat(response.getStatus()).isEqualTo(415);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT"})
    @DisplayName("should refuse anything but POST")
    void shouldRefuseMethod_whenNotPost(String method) throws Exception {
        request.setMethod(method);

        send();

        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("should refuse a provider who may not write documents for the patient")
    void shouldRefuse_whenDocumentWriteMissing() throws Exception {
        when(security.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("2"))).thenReturn(false);

        send();
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("should refuse a provider without access to the patient's chart")
    void shouldRefuse_whenChartAccessMissing() throws Exception {
        when(security.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(false);

        send();
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("should answer 400 when no photo was uploaded")
    void shouldAnswerBadRequest_whenNoPhoto() throws Exception {
        fill((new String(part("demographicNo\"", "2\r\n"), StandardCharsets.US_ASCII) + "--FAKE--\r\n")
                .getBytes(StandardCharsets.US_ASCII));

        send();

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("should answer 400 when the photo is an empty file")
    void shouldAnswerBadRequest_whenPhotoIsEmpty() throws Exception {
        choose(new byte[0]);

        send();

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("should answer 415 when the bytes are not an accepted image, storing nothing")
    void shouldAnswerUnsupported_whenNotAnImage() throws Exception {
        when(persister.save(any(), anyInt(), any())).thenReturn(Optional.empty());

        send();

        assertThat(response.getStatus()).isEqualTo(415);
        assertThat(response.getContentAsString()).isEmpty();
    }

    @Test
    @DisplayName("should answer 422 when the photo's metadata cannot be removed, filing nothing")
    void shouldAnswerUnprocessable_whenMetadataCannotBeRemoved() throws Exception {
        when(persister.save(any(), anyInt(), any())).thenThrow(new ChartSpacePhotoPersister.MetadataNotRemovedException(
                ChartSpacePhotoPersister.ImageKind.JPEG, new IllegalStateException("FAKE")));

        send();

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getContentAsString()).isEmpty();
    }

    @Test
    @DisplayName("should refuse an unauthorized caller the same way whether or not the patient exists")
    void shouldRefuseUnauthorized_beforeCheckingThePatientExists() throws Exception {
        when(security.isAllowedAccessToPatientRecord(any(), eq(2))).thenReturn(false);
        when(persister.patientExists(any(), anyInt())).thenReturn(false);

        send();
        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("should answer 404 for a patient number no chart has, filing nothing")
    void shouldAnswerNotFound_whenThePatientDoesNotExist() throws Exception {
        when(persister.patientExists(info, 2)).thenReturn(false);

        send();

        assertThat(response.getStatus()).isEqualTo(404);
        verify(persister, never()).save(any(), anyInt(), any());
    }

    @Test
    @DisplayName("should answer 413 for a photo over the size limit, filing nothing")
    void shouldAnswerTooLarge_whenThePhotoIsOverTheLimit() throws Exception {
        choose(new byte[ChartSpacePhotoPersister.MAX_BYTES + 1]);

        send();

        assertThat(response.getStatus()).isEqualTo(413);
        verifyNoInteractions(persister);
    }
}
