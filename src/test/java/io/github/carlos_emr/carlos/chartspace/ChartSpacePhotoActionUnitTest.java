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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.chartspace.ChartSpacePhotoPersister.SavedPhotoDto;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Unit tests for {@link ChartSpacePhotoAction}: POST only, the patient checks plus {@code _edoc w},
 * the answers for a missing or unusable upload, and that the upload's temporary file is deleted.
 */
@Tag("unit")
@DisplayName("ChartSpacePhotoAction")
class ChartSpacePhotoActionUnitTest {

    private static final String SESSION_KEY = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path temp;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo info;
    private SecurityInfoManager security;
    private ChartSpacePhotoPersister persister;
    private ChartSpacePhotoAction action;
    private File upload;

    @BeforeEach
    void setUp() throws Exception {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        MockHttpSession session = new MockHttpSession();
        request.setSession(session);
        request.setMethod("POST");
        request.setParameter("demographicNo", "2");
        info = mock(LoggedInInfo.class);
        session.setAttribute(SESSION_KEY, info);
        ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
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
        action = new ChartSpacePhotoAction(new ChartSpaceRequestValidator(security, caseManagement), security, persister);
        upload = temp.resolve("upload_FAKE.tmp").toFile();
        Files.write(upload.toPath(), ChartSpacePhotoPersisterUnitTest.JPEG);
        action.setPhoto(upload);
    }

    @AfterEach
    void tearDown() {
        ActionContext.clear();
    }

    @Test
    @DisplayName("should file the photo and answer its document id as JSON, deleting the upload")
    void shouldFilePhoto_whenAuthorized() throws Exception {
        var document = new SavedPhotoDto(77, "Photo 2026-12-07 10:00");
        when(persister.save(info, 2, ChartSpacePhotoPersisterUnitTest.JPEG)).thenReturn(Optional.of(document));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(200);
        JsonNode body = JSON.readTree(response.getContentAsString());
        // The widget counts a photo as filed only on a positive JSON integer id (chartspace-photo.js).
        assertThat(body.get("id").isInt()).isTrue();
        assertThat(body.get("id").intValue()).isEqualTo(77);
        assertThat(body.get("description").asText()).isEqualTo("Photo 2026-12-07 10:00");
        assertThat(upload).doesNotExist();
    }

    private void submit(String uploadId) throws Exception {
        request.removeHeader("X-ChartSpace-Upload");
        request.addHeader("X-ChartSpace-Upload", uploadId);
        response = new MockHttpServletResponse();
        ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
        Files.write(upload.toPath(), ChartSpacePhotoPersisterUnitTest.JPEG);
        action.setPhoto(upload);
        action.execute();
        assertThat(upload).doesNotExist();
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

        assertThatThrownBy(() -> submit(id)).isInstanceOf(IOException.class);
        assertThat(upload).doesNotExist();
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
    @DisplayName("should refuse anything but POST before any other work, and still delete the upload")
    void shouldRefuseMethod_whenNotPost(String method) throws Exception {
        request.setMethod(method);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(persister);
        assertThat(upload).doesNotExist();
    }

    @Test
    @DisplayName("should refuse a provider who may not write documents for the patient")
    void shouldRefuse_whenDocumentWriteMissing() throws Exception {
        when(security.hasPrivilege(any(), eq("_edoc"), eq("w"), eq("2"))).thenReturn(false);

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_edoc)");
        verifyNoInteractions(persister);
        assertThat(upload).doesNotExist();
    }

    @Test
    @DisplayName("should refuse a provider without access to the patient's chart")
    void shouldRefuse_whenChartAccessMissing() {
        when(security.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("2"))).thenReturn(false);

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("should answer 400 when no photo was uploaded")
    void shouldAnswerBadRequest_whenNoPhoto() throws Exception {
        action.setPhoto(null);

        action.execute();

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(persister);
    }

    @Test
    @DisplayName("should answer 415 when the bytes are not an accepted image, storing nothing")
    void shouldAnswerUnsupported_whenNotAnImage() throws Exception {
        when(persister.save(any(), anyInt(), any())).thenReturn(Optional.empty());

        action.execute();

        assertThat(response.getStatus()).isEqualTo(415);
        assertThat(response.getContentAsString()).isEmpty();
        assertThat(upload).doesNotExist();
    }

    @Test
    @DisplayName("should answer 422 when the photo's metadata cannot be removed, filing nothing")
    void shouldAnswerUnprocessable_whenMetadataCannotBeRemoved() throws Exception {
        when(persister.save(any(), anyInt(), any())).thenThrow(new ChartSpacePhotoPersister.MetadataNotRemovedException(
                ChartSpacePhotoPersister.ImageKind.JPEG, new IllegalStateException("FAKE")));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(422);
        assertThat(response.getContentAsString()).isEmpty();
        assertThat(upload).doesNotExist();
    }

    @Test
    @DisplayName("should refuse an unauthorized caller the same way whether or not the patient exists")
    void shouldRefuseUnauthorized_beforeCheckingThePatientExists() {
        when(security.isAllowedAccessToPatientRecord(any(), eq(2))).thenReturn(false);
        when(persister.patientExists(any(), anyInt())).thenReturn(false);

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);
        verifyNoInteractions(persister);
        assertThat(upload).doesNotExist();
    }

    @Test
    @DisplayName("should answer 404 for a patient number no chart has, filing nothing")
    void shouldAnswerNotFound_whenThePatientDoesNotExist() throws Exception {
        when(persister.patientExists(info, 2)).thenReturn(false);

        action.execute();

        assertThat(response.getStatus()).isEqualTo(404);
        verify(persister, never()).save(any(), anyInt(), any());
        assertThat(upload).doesNotExist();
    }

    @Test
    @DisplayName("should answer 413 for a photo over the size limit, filing nothing")
    void shouldAnswerTooLarge_whenThePhotoIsOverTheLimit() throws Exception {
        Files.write(upload.toPath(), new byte[ChartSpacePhotoPersister.MAX_BYTES + 1]);

        action.execute();

        assertThat(response.getStatus()).isEqualTo(413);
        verifyNoInteractions(persister);
        assertThat(upload).doesNotExist();
    }
}
