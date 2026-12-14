/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * <p>
 * Migrated from legacy JUnit 4 IHAPOIHandlerTest (upload) to JUnit 5
 * for the CARLOS EMR project (2026).
 */
package io.github.carlos_emr.carlos.oscarLab.ca.all.upload.handlers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.apache.commons.io.IOUtils;
import org.mockito.MockedStatic;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.IHAPOIHandler;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Unit tests for {@link IHAPOIHandler} upload parse functionality.
 *
 * <p>Parameterized tests verifying that each IHAPOI HL7 message from the
 * test archive can be successfully parsed by the upload handler.
 * Migrated from legacy JUnit 4 IHAPOIHandlerTest (upload).
 *
 * <p>Also covers {@code validateAndGetFile}: temp-upload sources stay accepted,
 * a missing DOCUMENT_DIR fails closed, and file-state errors never echo the
 * caller-supplied path.
 *
 * <p>And covers the batch contract (#7113): a file is imported whole or not at all, so the upload
 * transaction never commits some of its messages with the checksum that refuses a corrected re-send.
 *
 * @since 2026-03-07
 */
@Tag("unit")
@Tag("lab")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@DisplayName("IHAPOI upload handler unit tests")
class IHAPOIUploadHandlerUnitTest {

    static Stream<String> hl7MessageProvider() {
        URL url = Thread.currentThread().getContextClassLoader().getResource("IHAPOI_test_data.zip");
        if (url == null) {
            return Stream.empty();
        }

        List<String> messages = new ArrayList<>();
        try (ZipFile zipFile = new ZipFile(url.getPath())) {
            Enumeration<? extends ZipEntry> entries = zipFile.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.getName().endsWith(".txt")) {
                    try (InputStream is = zipFile.getInputStream(entry)) {
                        StringWriter writer = new StringWriter();
                        IOUtils.copy(is, writer, StandardCharsets.UTF_8);
                        messages.add(writer.toString());
                    }
                }
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to load IHAPOI test data", e);
        }
        return messages.stream();
    }

    @ParameterizedTest
    @MethodSource("hl7MessageProvider")
    @DisplayName("should successfully parse IHAPOI HL7 message for upload")
    void shouldSuccessfullyParse_ihapoiHl7Message(String hl7Body) throws Exception {
        IHAPOIHandler handler = new IHAPOIHandler();
        java.util.Map<String, String> result = handler.parse(new ByteArrayInputStream(hl7Body.getBytes(StandardCharsets.UTF_8)));
        assertThat(result).isNotNull();
    }

    @Test
    @DisplayName("should accept temp upload file outside document directory")
    void shouldAcceptTempUploadFile_whenOutsideDocumentDirectory() throws Exception {
        Path documentDir = Files.createTempDirectory("ihapoi-document-dir");
        Path uploadFile = Files.createTempFile("ihapoi-upload", ".txt");
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");

        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

            IHAPOIHandler handler = new IHAPOIHandler();
            Method method = IHAPOIHandler.class.getDeclaredMethod("validateAndGetFile", String.class);
            method.setAccessible(true);

            File result = (File) method.invoke(handler, uploadFile.toString());

            assertThat(result.getCanonicalFile()).isEqualTo(uploadFile.toFile().getCanonicalFile());
        } finally {
            restoreDocumentDir(previousDocumentDir);
            Files.deleteIfExists(uploadFile);
            Files.deleteIfExists(documentDir);
        }
    }

    @Test
    @DisplayName("should fail closed when document directory is missing")
    void shouldFailClosed_whenDocumentDirectoryIsMissing() throws Exception {
        Path uploadFile = Files.createTempFile("ihapoi-upload", ".txt");
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");

        try {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");

            IHAPOIHandler handler = new IHAPOIHandler();
            Method method = IHAPOIHandler.class.getDeclaredMethod("validateAndGetFile", String.class);
            method.setAccessible(true);

            assertThatThrownBy(() -> method.invoke(handler, uploadFile.toString()))
                    .isInstanceOf(InvocationTargetException.class)
                    .hasCauseInstanceOf(IOException.class);
        } finally {
            restoreDocumentDir(previousDocumentDir);
            Files.deleteIfExists(uploadFile);
        }
    }

    @Test
    @DisplayName("should not expose upload file path in file state errors")
    void shouldNotExposeUploadFilePath_inFileStateErrors() throws Exception {
        Path documentDir = Files.createTempDirectory("ihapoi-document-dir");
        Path uploadFile = documentDir.resolve("missing-ihapoi-upload.txt");
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");

        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

            IHAPOIHandler handler = new IHAPOIHandler();
            Method method = IHAPOIHandler.class.getDeclaredMethod("validateAndGetFile", String.class);
            method.setAccessible(true);

            assertThatThrownBy(() -> method.invoke(handler, uploadFile.toString()))
                    .isInstanceOf(InvocationTargetException.class)
                    .extracting(Throwable::getCause)
                    .extracting(Throwable::getMessage)
                    .asString()
                    .doesNotContain(uploadFile.toString());
        } finally {
            restoreDocumentDir(previousDocumentDir);
            Files.deleteIfExists(documentDir);
        }
    }

    private static final String FILE_WITH_THREE_MESSAGES = "<messageSpec><messages>"
            + "<message msgId=\"FAKE-A\">MSH|first</message>"
            + "<message msgId=\"FAKE-B\">MSH|second</message>"
            + "<message msgId=\"FAKE-C\">MSH|third</message>"
            + "</messages></messageSpec>";

    /** Runs the upload parse of {@code content} with routing mocked; restores DOCUMENT_DIR. */
    private String upload(IHAPOIHandler handler, String content, MockedStatic<MessageUploader> route) throws Exception {
        Path documentDir = Files.createTempDirectory("ihapoi-document-dir");
        Path uploadFile = Files.writeString(documentDir.resolve("ihapoi-batch.xml"), content);
        String previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());
            return handler.parse(null, "qa", uploadFile.toString(), 7, "127.0.0.1");
        } finally {
            restoreDocumentDir(previousDocumentDir);
            Files.deleteIfExists(uploadFile);
            Files.deleteIfExists(documentDir);
        }
    }

    @Test
    @DisplayName("should reject the whole file when a later message is not stored")
    void shouldRejectTheWholeFile_whenALaterMessageIsNotStored() throws Exception {
        IHAPOIHandler handler = new IHAPOIHandler();
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
                MockedStatic<MessageUploader> route = mockStatic(MessageUploader.class)) {
            route.when(() -> MessageUploader.routeReport(isNull(), eq("qa"), eq("IHAPOI"), anyString(), eq(7)))
                    .thenAnswer(inv -> "MSH|second".equals(inv.getArgument(3)) ? "" : "success");

            // null makes FileUploadCheck roll back the first message and the checksum together.
            assertThat(upload(handler, FILE_WITH_THREE_MESSAGES, route)).isNull();
            assertThat(handler.getRejectionReason()).isEqualTo("IHAPOI message 2 could not be imported.");
            route.verify(() -> MessageUploader.routeReport(isNull(), anyString(), anyString(), eq("MSH|third"), anyInt()), never());
            // The rollback removes the stored rows; the handler no longer cleans and commits.
            route.verify(() -> MessageUploader.clean(anyInt()), never());
        }
    }

    @Test
    @DisplayName("should reject the file when the first message throws")
    void shouldRejectTheFile_whenTheFirstMessageThrows() throws Exception {
        IHAPOIHandler handler = new IHAPOIHandler();
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
                MockedStatic<MessageUploader> route = mockStatic(MessageUploader.class)) {
            route.when(() -> MessageUploader.routeReport(isNull(), eq("qa"), eq("IHAPOI"), anyString(), eq(7)))
                    .thenThrow(new IllegalStateException("synthetic routing failure"));

            assertThat(upload(handler, FILE_WITH_THREE_MESSAGES, route)).isNull();
            assertThat(handler.getRejectionReason()).isEqualTo("IHAPOI message 1 could not be imported.");
            route.verify(() -> MessageUploader.routeReport(isNull(), anyString(), anyString(), anyString(), anyInt()), times(1));
            route.verify(() -> MessageUploader.clean(anyInt()), never());
        }
    }

    @Test
    @DisplayName("should reject a file that cannot be read as an IHAPOI batch, storing nothing")
    void shouldRejectTheFile_whenItIsNotAnIhapoiBatch() throws Exception {
        IHAPOIHandler handler = new IHAPOIHandler();
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
                MockedStatic<MessageUploader> route = mockStatic(MessageUploader.class)) {
            assertThat(upload(handler, "<messageSpec><messages><message msgId=", route)).isNull();
            assertThat(handler.getRejectionReason()).isEqualTo("Invalid IHAPOI file.");
            route.verify(() -> MessageUploader.routeReport(any(), anyString(), anyString(), anyString(), anyInt()), never());
        }
    }

    static Stream<Arguments> filesRepeatingAMessageId() {
        return Stream.of(
                Arguments.of(FILE_WITH_THREE_MESSAGES.replace("FAKE-C", "FAKE-A"),
                        "IHAPOI message 3 repeats the message id of an earlier message in the file."),
                Arguments.of("<messageSpec><messages>"
                        + "<message>MSH|first</message>"
                        + "<message>MSH|second</message>"
                        + "</messages></messageSpec>",
                        "IHAPOI message 2 has no msgId, and an earlier message in the file also has none."),
                Arguments.of("<messageSpec><messages>"
                        + "<message msgId=''>MSH|first</message>"
                        + "<message msgId='FAKE-B'>MSH|second</message>"
                        + "<message>MSH|third</message>"
                        + "</messages></messageSpec>",
                        "IHAPOI message 3 has no msgId, and an earlier message in the file also has none."));
    }

    @ParameterizedTest
    @MethodSource("filesRepeatingAMessageId")
    @DisplayName("should distinguish repeated and missing IDs without storing a partial file")
    void shouldRejectTheFile_whenAMessageRepeatsAnEarlierMessageId(String content, String reason) throws Exception {
        IHAPOIHandler handler = new IHAPOIHandler();
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
                MockedStatic<MessageUploader> route = mockStatic(MessageUploader.class)) {
            assertThat(upload(handler, content, route)).isNull();
            assertThat(handler.getRejectionReason()).isEqualTo(reason);
            route.verifyNoInteractions();
        }
    }

    @Test
    void shouldResetTheRejectionReason_whenAFileCannotBeOpenedAfterADuplicate() throws Exception {
        IHAPOIHandler handler = new IHAPOIHandler();
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
                MockedStatic<MessageUploader> route = mockStatic(MessageUploader.class)) {
            assertThat(upload(handler, FILE_WITH_THREE_MESSAGES.replace("FAKE-C", "FAKE-A"), route)).isNull();
            assertThat(handler.getRejectionReason()).contains("repeats the message id");
            try (var paths = mockStatic(PathValidationUtils.class)) {
                paths.when(() -> PathValidationUtils.validateExistingDocumentPath(anyString()))
                        .thenThrow(new SecurityException());
                paths.when(() -> PathValidationUtils.validateUpload(any(File.class)))
                        .thenThrow(new SecurityException());
                assertThat(upload(handler, FILE_WITH_THREE_MESSAGES, route)).isNull();
                assertThat(handler.getRejectionReason()).isEqualTo("Invalid IHAPOI file.");
            }
            route.verifyNoInteractions();
        }
    }

    @Test
    void shouldAcceptTheFile_whenOnlyOneMessageHasNoId() throws Exception {
        IHAPOIHandler handler = new IHAPOIHandler();
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
                MockedStatic<MessageUploader> route = mockStatic(MessageUploader.class)) {
            route.when(() -> MessageUploader.routeReport(isNull(), eq("qa"), eq("IHAPOI"), anyString(), eq(7)))
                    .thenReturn("success");
            String single = "<messageSpec><messages><message>MSH|first</message></messages></messageSpec>";
            assertThat(upload(handler, single, route)).isEqualTo("success:");
            assertThat(upload(handler, FILE_WITH_THREE_MESSAGES.replace(" msgId=\"FAKE-B\"", ""), route))
                    .isEqualTo("success:FAKE-A,success:,success:FAKE-C");
            assertThat(handler.getRejectionReason()).isNull();
        }
    }

    @Test
    @DisplayName("should report every message in file order when all are stored")
    void shouldReportEveryMessageInFileOrder_whenAllAreStored() throws Exception {
        IHAPOIHandler handler = new IHAPOIHandler();
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
                MockedStatic<MessageUploader> route = mockStatic(MessageUploader.class)) {
            route.when(() -> MessageUploader.routeReport(isNull(), eq("qa"), eq("IHAPOI"), anyString(), eq(7)))
                    .thenReturn("success");

            assertThat(upload(handler, FILE_WITH_THREE_MESSAGES, route))
                    .isEqualTo("success:FAKE-A,success:FAKE-B,success:FAKE-C");
            assertThat(handler.getRejectionReason()).isNull();
        }
    }

    @Test
    @DisplayName("should refuse a file that holds no messages")
    void shouldRefuseTheFile_whenItHoldsNoMessages() throws Exception {
        IHAPOIHandler handler = new IHAPOIHandler();
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
                MockedStatic<MessageUploader> route = mockStatic(MessageUploader.class)) {
            assertThat(upload(handler, "   ", route)).isNull();
            assertThat(handler.getRejectionReason()).isEqualTo("Invalid IHAPOI file.");
            route.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should refuse a batch whose messages element holds no message")
    void shouldRefuseTheFile_whenItsBatchHoldsNoMessageElements() throws Exception {
        IHAPOIHandler handler = new IHAPOIHandler();
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
                MockedStatic<MessageUploader> route = mockStatic(MessageUploader.class)) {
            assertThat(upload(handler, "<messageSpec><messages>none</messages></messageSpec>", route)).isNull();
            assertThat(handler.getRejectionReason()).isEqualTo("Invalid IHAPOI file.");
            route.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should reject the file when the router returns no audit for a message")
    void shouldRejectTheFile_whenTheRouterReturnsNoAudit() throws Exception {
        IHAPOIHandler handler = new IHAPOIHandler();
        try (MockedStatic<SpringUtils> spring = mockStatic(SpringUtils.class);
                MockedStatic<MessageUploader> route = mockStatic(MessageUploader.class)) {
            route.when(() -> MessageUploader.routeReport(isNull(), eq("qa"), eq("IHAPOI"), anyString(), eq(7)))
                    .thenReturn(null);

            assertThat(upload(handler, FILE_WITH_THREE_MESSAGES, route)).isNull();
            assertThat(handler.getRejectionReason()).isEqualTo("IHAPOI message 1 could not be imported.");
            route.verify(() -> MessageUploader.routeReport(isNull(), anyString(), anyString(), anyString(), anyInt()), times(1));
        }
    }

    private static void restoreDocumentDir(String previousDocumentDir) {
        if (previousDocumentDir == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
        }
    }

}
