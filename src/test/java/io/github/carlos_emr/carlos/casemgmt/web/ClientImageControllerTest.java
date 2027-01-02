package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.service.ClientImageManager;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockMultipartHttpServletRequest;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("ClientImageController Unit Tests")
@Tag("unit")
@Tag("casemgmt")
class ClientImageControllerTest extends CarlosUnitTestBase {
    private static final String PAGE = "casemgmt/uploadimage";
    private static final byte[] PHOTO = {1, 2, 3, 4};

    private final ClientImageManager images = mock(ClientImageManager.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final ClientImageController controller = new ClientImageController(images, security);
    private final MockMultipartHttpServletRequest request = new MockMultipartHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final PageMessages messages = PageRequests.messages();

    @BeforeEach
    void setUp() {
        PageServletFixture.signIn(request.getSession());
        request.setParameter("demographicNo", "123");
        when(security.hasPrivilege(any(), eq("_demographic"), eq("w"), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_demographic"), eq("w"), eq("123"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(true);
    }

    private void choose(String name, String type) {
        request.addFile(new MockMultipartFile("clientImage", name, type, PHOTO));
    }

    private String send(String handler) throws Exception {
        return PageRequests.call(controller, handler, request, response, messages);
    }

    private void assertRefused(String handler, int status, String reason) throws Exception {
        assertThat(send(handler)).isEqualTo(PAGE);
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of(reason));
        assertThat(request.getAttribute("success")).isNull();
    }

    @ParameterizedTest
    @CsvSource({"FAKE.jpeg, image/jpeg, jpeg", "FAKE.JPG, Image/JPEG; charset=binary, jpeg", "FAKE.a.gif, image/gif, gif"})
    @DisplayName("should save the photo, however its type is written")
    void shouldSavePhoto_whenGifOrJpegIsUploaded(String name, String contentType, String stored) throws Exception {
        choose(name, contentType);

        assertThat(send("save")).isEqualTo(PAGE);

        verify(images).saveClientImage("123", PHOTO, stored);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("success")).isEqualTo(true);
    }

    @Test
    @DisplayName("should clear the photo of the posted patient and record it")
    void shouldDeletePhoto_whenPosted() throws Exception {
        assertThat(send("delete")).isEqualTo(PAGE);

        verify(images).deleteClientImage(123);
        assertThat(request.getAttribute("success")).isEqualTo(true);
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(), eq("ClientImage2Action.deleteImage"), eq("clientId=123")));
    }

    /** Issue #4546: the session names the patient whose photo manager was opened last, which can be another one. */
    @ParameterizedTest
    @ValueSource(strings = {"save", "delete"})
    void shouldUseThePostedPatient_whenTheSessionNamesAnother(String handler) throws Exception {
        request.getSession().setAttribute("clientId", "456");
        choose("FAKE.jpg", "image/jpeg");

        send(handler);

        if (handler.equals("save")) {
            verify(images).saveClientImage("123", PHOTO, "jpeg");
        } else {
            verify(images).deleteClientImage(123);
        }
        verifyNoMoreInteractions(images);
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "delete"})
    void shouldRefuse_whenNoPatientIsNamedEvenWithOneInTheSession(String handler) throws Exception {
        request.removeParameter("demographicNo");
        request.getSession().setAttribute("clientId", "123");
        choose("FAKE.jpg", "image/jpeg");

        assertRefused(handler, 400, "No client selected.");
        verifyNoInteractions(images);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "abc", "12a", "-1", "0", "007x", "0123", "1.5", "123,456", "2147483648", "99999999999"})
    void shouldRefuse_whenThePatientIsNoPositiveInteger(String value) throws Exception {
        request.setParameter("demographicNo", value);

        assertRefused("delete", 400, "No client selected.");
        verifyNoInteractions(images);
    }

    @ParameterizedTest
    @CsvSource({"123,456", "123,123"})
    void shouldRefuse_whenThePatientIsNamedTwice(String first, String second) throws Exception {
        request.setParameter("demographicNo", first, second);

        assertRefused("delete", 400, "No client selected.");
        verifyNoInteractions(images);
    }

    @ParameterizedTest
    @CsvSource(value = {"FAKE.bmp, image/jpeg", "FAKE, image/jpeg", "jpeg, image/jpeg", "FAKE.jpg, NULL", "FAKE.jpg, text/html",
            "FAKE.jpg, image/png", "FAKE.jpg, image/svg+xml"}, nullValues = "NULL")
    void shouldRefuseTheFile_whenItIsNotSentAsGifOrJpeg(String name, String contentType) throws Exception {
        choose(name, contentType);

        assertRefused("save", 400, "Only GIF and JPG image types are allowed for the client photo.");
        verifyNoInteractions(images);
    }

    @Test
    void shouldAskForAnImage_whenNoneIsUploaded() throws Exception {
        assertRefused("save", 400, "Please select an image to upload.");
        verifyNoInteractions(images);
    }

    @ParameterizedTest
    @ValueSource(strings = {"spring", "jpa"})
    void shouldAnswerServerError_whenStorageFails(String kind) throws Exception {
        RuntimeException failure = kind.equals("jpa") ? new PersistenceException("storage unavailable")
                : new DataAccessResourceFailureException("storage unavailable");
        doThrow(failure).when(images).saveClientImage(anyString(), any(), anyString());
        choose("FAKE.jpg", "image/jpeg");

        assertRefused("save", 500, "Error saving image.");
    }

    @Test
    void shouldAnswerServerError_whenDeletionFails() throws Exception {
        doThrow(new DataAccessResourceFailureException("storage unavailable")).when(images).deleteClientImage(123);

        assertRefused("delete", 500, "Error deleting image.");
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldAnswerServerError_whenTheFileCannotBeRead() throws Exception {
        request.addFile(new MockMultipartFile("clientImage", "FAKE.jpg", "image/jpeg", PHOTO) {
            @Override
            public byte[] getBytes() throws IOException {
                throw new IOException("FAKE file is gone");
            }
        });

        assertRefused("save", 500, "Error saving image.");
        verifyNoInteractions(images);
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "delete"})
    @DisplayName("should let an unexpected failure go to the page with the incident number")
    void shouldLetGo_whenAFailureIsUnexpected(String handler) {
        NullPointerException failure = new NullPointerException("unexpected failure");
        doThrow(failure).when(images).saveClientImage(anyString(), any(), anyString());
        doThrow(failure).when(images).deleteClientImage(123);
        choose("FAKE.jpg", "image/jpeg");

        assertThatThrownBy(() -> send(handler)).isSameAs(failure);
        assertThat(messages.hasErrors()).isFalse();
    }

    @Test
    @DisplayName("should let a failure of the audit go after the photo is deleted")
    void shouldLetGo_whenTheAuditFails() {
        DataAccessResourceFailureException failure = new DataAccessResourceFailureException("audit unavailable");
        logActionMock.when(() -> LogAction.addLogSynchronous(any(), eq("ClientImage2Action.deleteImage"), eq("clientId=123")))
                .thenThrow(failure);

        assertThatThrownBy(() -> send("delete")).isSameAs(failure);
        verify(images).deleteClientImage(123);
        assertThat(messages.hasErrors()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"save,right", "delete,right", "save,record", "delete,record"})
    void shouldRefuse_whenTheUserMayNotChangeThePatient(String handler, String missing) {
        if (missing.equals("right")) {
            when(security.hasPrivilege(any(), eq("_demographic"), eq("w"), eq("123"))).thenReturn(false);
        } else {
            when(security.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(false);
        }
        choose("FAKE.jpg", "image/jpeg");

        assertThatThrownBy(() -> send(handler)).isInstanceOf(SecurityException.class);
        verifyNoInteractions(images);
    }

    @ParameterizedTest
    @CsvSource({"/ClientImageSave", "/ClientImageDelete"})
    void shouldAnswerOnlyPostsWithTheRightToWrite_atBothAddresses(String address) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(security, ClientImageController.class, () -> controller)) {
            for (String method : new String[]{"GET", "HEAD"}) {
                var read = pages.signedIn(method, address);
                read.setParameter("demographicNo", "123");
                assertThat(pages.send(read).getStatus()).isEqualTo(405);
            }
            when(security.hasPrivilege(any(), eq("_demographic"), eq("w"), isNull())).thenReturn(false);
            var write = pages.signedIn("POST", address);
            write.setParameter("demographicNo", "123");
            assertThat(pages.send(write).getStatus()).isEqualTo(403);
        }
        verify(security, never()).isAllowedAccessToPatientRecord(any(), anyInt());
        verifyNoInteractions(images);
    }
}
