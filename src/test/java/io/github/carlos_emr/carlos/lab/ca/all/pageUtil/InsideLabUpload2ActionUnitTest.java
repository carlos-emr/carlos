/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.all.upload.HandlerClassFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.logging.log4j.CloseableThreadContext;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.ThreadContext;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.ConfigurationSource;
import org.apache.logging.log4j.core.config.xml.XmlConfiguration;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.message.SimpleMessage;
import org.apache.logging.log4j.util.SortedArrayStringMap;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

/** Exercises the inside-lab batch action through its file and handler boundaries.
 * @since 2026-09-20
 */
@Tag("unit")
@Tag("lab")
class InsideLabUpload2ActionUnitTest extends CarlosUnitTestBase {
    @TempDir Path root;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo info;
    private SecurityInfoManager security;
    private RecordingTransactionManager transactions;

    @BeforeEach
    void setUpAction() {
        request = new MockHttpServletRequest();
        request.getSession().setAttribute("user", "999998");
        request.setParameter("type", "HL7");
        request.setRemoteAddr("192.0.2.10");
        response = new MockHttpServletResponse();
        info = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        security = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(eq(info), eq("_lab"), eq("w"), isNull())).thenReturn(true);
        transactions = new RecordingTransactionManager();
        registerMock(PlatformTransactionManager.class, transactions);
    }

    @Test
    void shouldRejectBatch_whenLabWritePrivilegeMissing() {
        when(security.hasPrivilege(eq(info), eq("_lab"), eq("w"), isNull())).thenReturn(false);
        assertThatThrownBy(() -> execute(null)).isInstanceOf(SecurityException.class)
                .hasMessageContaining("_lab");
    }

    @Test
    void shouldReturnInput_whenNoFilesUploaded() {
        assertThat(execute(null)).isEqualTo(ActionSupport.INPUT);
    }

    @Test
    void shouldPrintTheUploadReferenceOnlyForScopedEventsInTheShippedConsoleLayout() throws Exception {
        Path config = Path.of("src/main/resources/log4j2.xml");
        try (var stream = Files.newInputStream(config); var logger = new LoggerContext("lab-upload-layout-test")) {
            logger.start(new XmlConfiguration(logger, new ConfigurationSource(stream)));
            var layout = logger.getConfiguration().getAppender("Console").getLayout();
            var event = Log4jLogEvent.newBuilder().setLevel(Level.ERROR).setMessage(new SimpleMessage("synthetic"))
                    .setSource(new StackTraceElement("lab.Example", "handle", "Example.java", 7));
            assertThat(layout.toSerializable(event.setContextData(new SortedArrayStringMap()).build()).toString().stripTrailing())
                    .endsWith("(Example.java:7) - synthetic");
            String reference = UUID.randomUUID().toString();
            var data = new SortedArrayStringMap();
            data.putValue(InsideLabUpload2Action.UPLOAD_LOG_CONTEXT, reference);
            assertThat(layout.toSerializable(event.setContextData(data).build()).toString().stripTrailing())
                    .endsWith("(Example.java:7) - [lab-upload " + reference + "] synthetic");
        }
    }

    @Test
    void shouldScopeEachUploadReferenceToItsOwnResponseAndLogEvents() throws Exception {
        Path source = Files.writeString(root.resolve("unreadable.hl7"), "synthetic");
        String header = InsideLabUpload2Action.UPLOAD_REFERENCE_HEADER;
        String key = InsideLabUpload2Action.UPLOAD_LOG_CONTEXT;
        String clientValue = UUID.randomUUID().toString();
        List<String> observed = new ArrayList<>();
        request.addHeader(header, clientValue);
        try (var _ = CloseableThreadContext.put(key, "outer");
             var paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS)) {
            paths.when(() -> PathValidationUtils.openValidatedUploadInputStream(source.toFile())).thenAnswer(invocation -> {
                String reference = ThreadContext.get(key);
                assertThat(UUID.fromString(reference).version()).isEqualTo(4);
                assertThat(reference).isEqualTo(response.getHeader(header));
                observed.add(reference);
                throw new IOException("Synthetic upload read failure");
            });
            assertThat(execute(source)).isEqualTo(ActionSupport.SUCCESS);
            assertThat(ThreadContext.get(key)).isEqualTo("outer");
            assertThat(execute(source)).isEqualTo(ActionSupport.SUCCESS);
            assertThat(ThreadContext.get(key)).isEqualTo("outer");
        }
        assertThat(observed).hasSize(2).doesNotHaveDuplicates().doesNotContain(clientValue);
        assertThat(ThreadContext.get(key)).isNull();
    }

    @Test
    void shouldMarkCompleted_whenSavedLabParses(@TempDir Path documentDir) throws Exception {
        Path source = Files.writeString(root.resolve("source.hl7"), "MSH|inside-lab fixture");
        MessageHandler handler = mock(MessageHandler.class);
        when(handler.parse(eq(info), eq("InsideLabUpload2Action"), anyString(), eq(1), eq("192.0.2.10")))
                .thenAnswer(invocation -> {
                    // The handler stores the lab in the transaction holding its checksum row (id 1).
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                    return "success";
                });
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedStatic<HandlerClassFactory> handlers = mockStatic(HandlerClassFactory.class)) {
            paths.when(() -> PathValidationUtils.openValidatedUploadInputStream(source.toFile()))
                    .thenAnswer(invocation -> Files.newInputStream(source));
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class))).thenReturn(false);
            duplicateCheck.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998")))
                    .thenReturn(1);
            handlers.when(() -> HandlerClassFactory.getHandler("HL7")).thenReturn(handler);

            assertThat(execute(source)).isEqualTo(ActionSupport.SUCCESS);

            Map<?, ?> statuses = (Map<?, ?>) request.getAttribute("filesStatusMap");
            assertThat(statuses.get("source.hl7").toString()).isEqualTo("COMPLETED");
            assertThat(transactions.commits).isEqualTo(1);
            try (var children = Files.list(documentDir)) {
                var archived = children.toList();
                assertThat(archived).hasSize(1);
                assertThat(Files.readString(archived.get(0))).isEqualTo("MSH|inside-lab fixture");
            }
        }
    }

    @Test
    void shouldMarkExists_whenDuplicateCheckRejectsSavedLab(@TempDir Path documentDir) throws Exception {
        Path source = Files.writeString(root.resolve("duplicate.hl7"), "MSH|duplicate fixture");
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedStatic<HandlerClassFactory> handlers = mockStatic(HandlerClassFactory.class)) {
            paths.when(() -> PathValidationUtils.openValidatedUploadInputStream(source.toFile()))
                    .thenAnswer(invocation -> Files.newInputStream(source));
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class))).thenReturn(true);

            assertThat(execute(source)).isEqualTo(ActionSupport.SUCCESS);

            Map<?, ?> statuses = (Map<?, ?>) request.getAttribute("filesStatusMap");
            assertThat(statuses.get("duplicate.hl7").toString()).isEqualTo("EXISTS");
            handlers.verifyNoInteractions();
            assertThat(transactions.begun).isEqualTo(1);
            // #4086: the duplicate's saved copy is not left behind in DOCUMENT_DIR.
            assertNoSavedCopy(documentDir);
        }
    }

    @Test
    void shouldRollBackChecksumAndMarkInvalid_whenHandlerRejectsLab(@TempDir Path documentDir) throws Exception {
        Path source = Files.writeString(root.resolve("rejected.hl7"), "MSH|rejected fixture");
        MessageHandler handler = mock(MessageHandler.class);
        when(handler.parse(eq(info), eq("InsideLabUpload2Action"), anyString(), eq(1), eq("192.0.2.10"))).thenReturn(null);
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedStatic<HandlerClassFactory> handlers = mockStatic(HandlerClassFactory.class)) {
            stubSavedUpload(paths, configuration, source, documentDir);
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class))).thenReturn(false);
            duplicateCheck.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998")))
                    .thenReturn(1);
            handlers.when(() -> HandlerClassFactory.getHandler("HL7")).thenReturn(handler);

            assertThat(execute(source)).isEqualTo(ActionSupport.SUCCESS);

            // A handler that gives up leaves no checksum behind (it rolled back with any partial
            // rows), so the file is not reported "Already uploaded" when it is sent again.
            Map<?, ?> statuses = (Map<?, ?>) request.getAttribute("filesStatusMap");
            assertThat(statuses.get("rejected.hl7").toString()).isEqualTo("INVALID");
            assertThat(transactions.rollbacks).isEqualTo(1);
            assertThat(transactions.commits).isZero();
            assertNoSavedCopy(documentDir);
        }
    }

    @Test
    void shouldRollBackChecksumAndMarkFailed_whenHandlerThrows(@TempDir Path documentDir) throws Exception {
        Path source = Files.writeString(root.resolve("broken.hl7"), "MSH|broken fixture");
        MessageHandler handler = mock(MessageHandler.class);
        when(handler.parse(eq(info), eq("InsideLabUpload2Action"), anyString(), eq(1), eq("192.0.2.10")))
                .thenThrow(new IllegalStateException("routing failed"));
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedStatic<HandlerClassFactory> handlers = mockStatic(HandlerClassFactory.class)) {
            stubSavedUpload(paths, configuration, source, documentDir);
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class))).thenReturn(false);
            duplicateCheck.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998")))
                    .thenReturn(1);
            handlers.when(() -> HandlerClassFactory.getHandler("HL7")).thenReturn(handler);

            assertThat(execute(source)).isEqualTo(ActionSupport.SUCCESS);

            Map<?, ?> statuses = (Map<?, ?>) request.getAttribute("filesStatusMap");
            assertThat(statuses.get("broken.hl7").toString()).isEqualTo("FAILED");
            assertThat(transactions.rollbacks).isEqualTo(1);
            assertThat(transactions.commits).isZero();
            assertNoSavedCopy(documentDir);
        }
    }

    private static void assertNoSavedCopy(Path documentDir) throws java.io.IOException {
        try (var children = Files.list(documentDir)) {
            assertThat(children.toList()).isEmpty();
        }
    }

    private void stubSavedUpload(MockedStatic<PathValidationUtils> paths, MockedStatic<CarlosProperties> configuration,
                                 Path source, Path documentDir) {
        paths.when(() -> PathValidationUtils.openValidatedUploadInputStream(source.toFile()))
                .thenAnswer(invocation -> Files.newInputStream(source));
        CarlosProperties properties = mock(CarlosProperties.class);
        configuration.when(CarlosProperties::getInstance).thenReturn(properties);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
    }

    private String execute(Path source) {
        try (MockedStatic<ServletActionContext> context = mockStatic(ServletActionContext.class)) {
            context.when(ServletActionContext::getRequest).thenReturn(request);
            context.when(ServletActionContext::getResponse).thenReturn(response);
            InsideLabUpload2Action action = new InsideLabUpload2Action();
            if (source != null) {
                action.setImportFiles(List.of(source.toFile()));
                action.setImportFilesFileName(List.of(source.getFileName().toString()));
                action.setImportFilesContentType(List.of("text/plain"));
            }
            return action.execute();
        }
    }
}
