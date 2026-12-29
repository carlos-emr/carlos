/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * This software was written for CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.casemgmt.model.ClientImage;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.persistence.PersistenceException;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("ClientImageController Unit Tests")
@Tag("unit")
@Tag("casemgmt")
class ClientImageControllerTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @Mock
    private ClientImageManager clientImageManager;

    @Mock
    private SecurityInfoManager securityInfoManager;

    @Mock
    private LoggedInInfo loggedInInfo;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    private ClientImageController action;
    private File tempUploadFile;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);

        request = new MockHttpServletRequest();
        request.setMethod("POST");
        response = new MockHttpServletResponse();
        request.setParameter("method", "saveImage");
        // Issue #4546: the Client Image Manager posts the patient it was opened for
        request.setParameter("demographicNo", "123");

        registerMock(ClientImageManager.class, clientImageManager);
        registerMock(SecurityInfoManager.class, securityInfoManager);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_demographic"), eq("w"), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", "123")).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 123)).thenReturn(true);

        action = newController(ClientImageController.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (tempUploadFile != null) {
            Files.deleteIfExists(tempUploadFile.toPath());
        }
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/jpeg", "Image/JPEG; charset=binary"})
    @DisplayName("should save client image when a JPEG is uploaded, however its type is written")
    void shouldSaveClientImage_whenJpegUploaded(String contentType) throws Exception {
        tempUploadFile = File.createTempFile("client-image", ".jpeg");
        byte[] expectedBytes = new byte[]{1, 2, 3, 4};
        Files.write(tempUploadFile.toPath(), expectedBytes);

        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getAbsolutePath()).thenReturn(tempUploadFile.getAbsolutePath());
        when(uploadedFile.getOriginalName()).thenReturn("patient-photo.jpeg");
        when(uploadedFile.getContentType()).thenReturn(contentType);

        action.withUploadedFiles(List.of(uploadedFile));

        String result = action.execute(request, response);

        ArgumentCaptor<ClientImage> imageCaptor = ArgumentCaptor.forClass(ClientImage.class);
        verify(clientImageManager).saveClientImage(imageCaptor.capture());

        ClientImage savedImage = imageCaptor.getValue();
        assertThat(result).isEqualTo("success");
        assertThat(savedImage.getDemographic_no()).isEqualTo(123);
        assertThat(savedImage.getImage_type()).isEqualTo("jpeg");
        assertThat(savedImage.getImage_data()).isEqualTo(expectedBytes);
        assertThat(request.getAttribute("success")).isEqualTo(true);
    }

    @Test
    @DisplayName("should save client image when GIF is uploaded")
    void shouldSaveClientImage_whenGifUploaded() throws Exception {
        tempUploadFile = File.createTempFile("client-image", ".gif");
        byte[] expectedBytes = new byte[]{9, 8, 7, 6};
        Files.write(tempUploadFile.toPath(), expectedBytes);

        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getAbsolutePath()).thenReturn(tempUploadFile.getAbsolutePath());
        when(uploadedFile.getOriginalName()).thenReturn("patient-photo.gif");
        when(uploadedFile.getContentType()).thenReturn("image/gif");

        action.withUploadedFiles(List.of(uploadedFile));

        String result = action.execute(request, response);

        ArgumentCaptor<ClientImage> imageCaptor = ArgumentCaptor.forClass(ClientImage.class);
        verify(clientImageManager).saveClientImage(imageCaptor.capture());

        ClientImage savedImage = imageCaptor.getValue();
        assertThat(result).isEqualTo("success");
        assertThat(savedImage.getImage_type()).isEqualTo("gif");
        assertThat(savedImage.getImage_data()).isEqualTo(expectedBytes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveImage", "deleteImage"})
    @DisplayName("should return error when the request names no patient, even with a session clientId")
    void shouldReturnError_whenDemographicNoMissing(String method) {
        request.removeParameter("demographicNo");
        request.setParameter("method", method);
        // A clientId left in the session by another photo manager must not stand in for the patient.
        request.getSession().setAttribute("clientId", "123");

        String result = action.execute(request, response);

        assertThat(result).isEqualTo("photoError");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("success")).isNull();
        assertThat(action.getActionErrors()).contains("No client selected.");
        verifyNoInteractions(clientImageManager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "abc", "12a", "-1", "0", "007x", "1.5", "2147483648", "99999999999"})
    @DisplayName("should return error when the posted patient number is not a positive integer")
    void shouldReturnError_whenDemographicNoInvalid(String value) {
        request.setParameter("demographicNo", value);
        request.setParameter("method", "deleteImage");

        String result = action.execute(request, response);

        assertThat(result).isEqualTo("photoError");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("success")).isNull();
        assertThat(action.getActionErrors()).contains("No client selected.");
        verifyNoInteractions(clientImageManager);
    }

    @Test
    @DisplayName("should return error when the request names more than one patient")
    void shouldReturnError_whenDemographicNoAmbiguous() {
        request.setParameter("demographicNo", "123", "456");
        request.setParameter("method", "deleteImage");

        String result = action.execute(request, response);

        assertThat(result).isEqualTo("photoError");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("success")).isNull();
        assertThat(action.getActionErrors()).contains("No client selected.");
        verifyNoInteractions(clientImageManager);
    }

    @Test
    @DisplayName("should return error when uploaded file extension is not supported")
    void shouldReturnError_whenUploadedFileExtensionNotSupported() throws Exception {
        tempUploadFile = File.createTempFile("client-image", ".bmp");
        Files.write(tempUploadFile.toPath(), new byte[]{5, 4, 3, 2});

        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getAbsolutePath()).thenReturn(tempUploadFile.getAbsolutePath());
        when(uploadedFile.getOriginalName()).thenReturn("patient-photo.bmp");
        when(uploadedFile.getContentType()).thenReturn("image/jpeg");

        action.withUploadedFiles(List.of(uploadedFile));

        String result = action.execute(request, response);

        assertThat(result).isEqualTo("photoError");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("success")).isNull();
        assertThat(action.getActionErrors()).contains("Only GIF and JPG image types are allowed for the client photo.");
        verifyNoInteractions(clientImageManager);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"text/html", "image/png", "image/svg+xml"})
    @DisplayName("should refuse a file that is not sent as a GIF or JPEG image")
    void shouldRefuseUploadedFile_whenItsContentTypeIsNotAPhoto(String contentType) throws Exception {
        tempUploadFile = File.createTempFile("client-image", ".jpg");
        Files.write(tempUploadFile.toPath(), new byte[]{1, 2, 3});
        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getAbsolutePath()).thenReturn(tempUploadFile.getAbsolutePath());
        when(uploadedFile.getOriginalName()).thenReturn("patient-photo.jpg");
        when(uploadedFile.getContentType()).thenReturn(contentType);

        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.getActionErrors()).containsExactly("Only GIF and JPG image types are allowed for the client photo.");
        // Even a controller that is asked in spite of the refusal does not have the file.
        assertThat(action.execute(request, response)).isEqualTo("photoError");
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(clientImageManager);
    }

    @Test
    @DisplayName("should return error when no image is uploaded")
    void shouldReturnError_whenNoImageUploaded() {
        String result = action.execute(request, response);

        assertThat(result).isEqualTo("photoError");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("success")).isNull();
        assertThat(action.getActionErrors()).contains("Please select an image to upload.");
        verifyNoInteractions(clientImageManager);
    }
    @ParameterizedTest
    @ValueSource(strings = {"execute-save", "execute-delete", "saveImage", "deleteImage"})
    @DisplayName("should refuse GET at every photo mutation entry point")
    void shouldRefuseGet_atEveryMutationEntryPoint(String entry) throws Exception {
        request.setMethod("GET");
        request.setParameter("method", entry.equals("execute-delete") ? "deleteImage" : "saveImage");
        String result = switch (entry) {
            case "saveImage" -> action.saveImage(request, response);
            case "deleteImage" -> action.deleteImage(request, response);
            default -> PageRequests.answer(action, "execute", securityInfoManager, request, response);
        };
        assertThat(result).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(request.getAttribute("success")).isNull();
        verifyNoInteractions(clientImageManager);
    }

    @Test
    @DisplayName("should clear the selected patient photo on authorized POST")
    void shouldDeleteSelectedPhoto_whenPosted() {
        request.setParameter("method", "deleteImage");
        assertThat(action.execute(request, response)).isEqualTo("success");
        verify(clientImageManager).deleteClientImage(123);
        assertThat(request.getAttribute("success")).isEqualTo(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveImage", "deleteImage"})
    @DisplayName("should return bad request from direct entry points without a patient")
    void shouldReturnBadRequest_whenDirectEntryPointHasNoPatient(String method) {
        request.removeParameter("demographicNo");

        String result = "deleteImage".equals(method) ? action.deleteImage(request, response) : action.saveImage(request, response);

        assertThat(result).isEqualTo("photoError");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(action.getActionErrors()).containsExactly("No client selected.");
        assertThat(request.getAttribute("success")).isNull();
        verifyNoInteractions(clientImageManager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"execute", "deleteImage"})
    @DisplayName("should retain server error status when photo deletion fails")
    void shouldReturnServerError_whenImageDeletionFails(String entry) {
        request.setParameter("method", "deleteImage");
        doThrow(new DataAccessResourceFailureException("storage unavailable")).when(clientImageManager).deleteClientImage(123);

        String result = "execute".equals(entry) ? action.execute(request, response) : action.deleteImage(request, response);

        assertThat(result).isEqualTo("photoError");
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(action.getActionErrors()).containsExactly("Error deleting image.");
        assertThat(request.getAttribute("success")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"spring", "jpa"})
    @DisplayName("should retain server error status when photo storage fails")
    void shouldReturnServerError_whenImageStorageFails(String failure) throws Exception {
        tempUploadFile = File.createTempFile("client-image", ".jpg");
        Files.write(tempUploadFile.toPath(), new byte[]{1, 2, 3});
        action.setClientImage(tempUploadFile);
        action.setClientImageFileName("photo.jpg");
        RuntimeException exception = "jpa".equals(failure)
                ? new PersistenceException("storage unavailable") : new DataAccessResourceFailureException("storage unavailable");
        doThrow(exception).when(clientImageManager).saveClientImage(any(ClientImage.class));

        assertThat(action.execute(request, response)).isEqualTo("photoError");
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(action.getActionErrors()).containsExactly("Error saving image.");
        assertThat(request.getAttribute("success")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"outside", "missing"})
    @DisplayName("should return bad request when the upload path is invalid")
    void shouldReturnBadRequest_whenUploadPathInvalid(String path) throws Exception {
        if ("missing".equals(path)) {
            tempUploadFile = File.createTempFile("client-image", ".jpg");
            Files.delete(tempUploadFile.toPath());
            action.setClientImage(tempUploadFile);
        } else {
            action.setClientImage(new File("photo.jpg").getAbsoluteFile());
        }
        action.setClientImageFileName("photo.jpg");

        assertThat(action.execute(request, response)).isEqualTo("photoError");
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(action.getActionErrors()).containsExactly("Invalid image upload.");
        assertThat(request.getAttribute("success")).isNull();
        verifyNoInteractions(clientImageManager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"framework", "request", "overridden"})
    @DisplayName("should distinguish a framework temp-file failure from a request-bound path")
    void shouldClassifyUploadFailure_byFileProvenance(String source) {
        File outside = new File("photo.jpg").getAbsoluteFile();
        if (!"request".equals(source)) {
            UploadedFile uploaded = mock(UploadedFile.class);
            when(uploaded.getAbsolutePath()).thenReturn(outside.getAbsolutePath());
            when(uploaded.getOriginalName()).thenReturn("photo.jpg");
            when(uploaded.getContentType()).thenReturn("image/jpeg");
            action.withUploadedFiles(List.of(uploaded));
        }
        if (!"framework".equals(source)) {
            action.setClientImage(outside);
            action.setClientImageFileName("photo.jpg");
        }

        assertThat(action.execute(request, response)).isEqualTo("photoError");
        assertThat(response.getStatus()).isEqualTo("framework".equals(source) ? 500 : 400);
        assertThat(action.getActionErrors()).containsExactly("framework".equals(source)
                ? "Error saving image." : "Invalid image upload.");
        assertThat(request.getAttribute("success")).isNull();
        verifyNoInteractions(clientImageManager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveImage", "deleteImage"})
    @DisplayName("should propagate unexpected failures to the standard incident interceptor")
    void shouldPropagateUnexpectedFailure_toIncidentHandling(String method) throws Exception {
        request.setParameter("method", method);
        NullPointerException failure = new NullPointerException("unexpected failure");
        if ("saveImage".equals(method)) {
            tempUploadFile = File.createTempFile("client-image", ".jpg");
            Files.write(tempUploadFile.toPath(), new byte[]{1, 2, 3});
            action.setClientImage(tempUploadFile);
            action.setClientImageFileName("photo.jpg");
            doThrow(failure).when(clientImageManager).saveClientImage(any(ClientImage.class));
        } else {
            doThrow(failure).when(clientImageManager).deleteClientImage(123);
        }

        assertThatThrownBy(() -> action.execute(request, response)).isSameAs(failure);
        assertThat(action.getActionErrors()).isEmpty();
        assertThat(request.getAttribute("success")).isNull();
    }

    @Test
    @DisplayName("should propagate audit failures after a successful photo deletion")
    void shouldPropagateAuditFailure_afterPhotoDeletion() {
        request.setParameter("method", "deleteImage");
        DataAccessResourceFailureException failure = new DataAccessResourceFailureException("audit unavailable");
        logActionMock.when(() -> LogAction.addLogSynchronous(loggedInInfo,
                "ClientImage2Action.deleteImage", "clientId=123")).thenThrow(failure);

        assertThatThrownBy(() -> action.execute(request, response)).isSameAs(failure);
        verify(clientImageManager).deleteClientImage(123);
        assertThat(action.getActionErrors()).isEmpty();
        assertThat(request.getAttribute("success")).isNull();
    }

    /**
     * Issue #4546: with two patients' photo managers open, the one opened last used to own the
     * session-wide {@code clientId}, so Clear Photo in the first manager cleared the second
     * patient's photo. The posted patient number is the only target.
     */
    @Test
    @DisplayName("should clear the posted patient photo when the session clientId names another patient")
    void shouldDeletePostedPatientPhoto_whenSessionClientIdNamesAnotherPatient() {
        request.getSession().setAttribute("clientId", "456");
        request.setParameter("method", "deleteImage");

        assertThat(action.deleteImage(request, response)).isEqualTo("success");

        verify(clientImageManager).deleteClientImage(123);
        verify(clientImageManager, never()).deleteClientImage(456);
    }

    @Test
    @DisplayName("should save the upload for the posted patient when the session clientId names another patient")
    void shouldSaveImageForPostedPatient_whenSessionClientIdNamesAnotherPatient() throws Exception {
        request.getSession().setAttribute("clientId", "456");
        tempUploadFile = File.createTempFile("client-image", ".jpg");
        Files.write(tempUploadFile.toPath(), new byte[]{1, 2, 3});
        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getAbsolutePath()).thenReturn(tempUploadFile.getAbsolutePath());
        when(uploadedFile.getOriginalName()).thenReturn("patient-photo.jpg");
        when(uploadedFile.getContentType()).thenReturn("image/jpeg");
        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.saveImage(request, response)).isEqualTo("success");

        ArgumentCaptor<ClientImage> imageCaptor = ArgumentCaptor.forClass(ClientImage.class);
        verify(clientImageManager).saveClientImage(imageCaptor.capture());
        assertThat(imageCaptor.getValue().getDemographic_no()).isEqualTo(123);
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveImage", "deleteImage"})
    @DisplayName("should refuse a photo change when the role lacks write access to the posted patient")
    void shouldRefusePhotoChange_whenPatientWriteDenied(String method) {
        request.setParameter("method", method);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", "123")).thenReturn(false);

        assertThatThrownBy(() -> action.execute(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verifyNoInteractions(clientImageManager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveImage", "deleteImage"})
    @DisplayName("should refuse a photo change when the posted patient record is outside the user's access")
    void shouldRefusePhotoChange_whenPatientRecordAccessDenied(String method) {
        request.setParameter("method", method);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 123)).thenReturn(false);

        assertThatThrownBy(() -> action.execute(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Unauthorized access to patient record");
        verifyNoInteractions(clientImageManager);
    }

    @Test
    @DisplayName("should refuse a photo change without demographic write before reading the patient")
    void shouldRefusePhotoChange_whenDemographicWriteDenied() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_demographic"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", securityInfoManager, request))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");
        verify(securityInfoManager, never()).isAllowedAccessToPatientRecord(any(), anyInt());
        verifyNoInteractions(clientImageManager);
    }

}
