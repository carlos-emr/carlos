/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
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
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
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
    private Hl7TextMessageDao firstReports;
    private String result;
    private List<String> errors;

    @BeforeEach
    void setUpAction() {
        request = new MockHttpServletRequest();
        request.getSession().setAttribute("user", "999998");
        request.addPreferredLocale(Locale.ENGLISH);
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

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "en | CML                    | First uploaded as CML on 2026-03-10 08:05.",
            "fr | CML                    | Premier téléchargement sous le type CML le 2026-03-10 08:05.",
            "es | CML                    | Cargado por primera vez como CML el 2026-03-10 08:05.",
            "pl | CML                    | Po raz pierwszy przesłano jako CML dnia 2026-03-10 08:05.",
            "pt-BR | CML                 | Enviado pela primeira vez como CML em 2026-03-10 08:05.",
            // Stored for "Other" and for every listed type without a reader of its own: the choice is not known.
            "en | InsideLabUpload2Action | First uploaded on 2026-03-10 08:05.",
            "en |                        | First uploaded on 2026-03-10 08:05."})
    void shouldNameTypeAndDateOfTheFirstUpload_whenTheFileIsADuplicate(String language, String storedType, String note,
            @TempDir Path documentDir) throws Exception {
        registerFirstUpload(storedType);
        request.addPreferredLocale(Locale.forLanguageTag(language));

        assertThat(notesAfterDuplicateUpload(documentDir)).isEqualTo(Map.of("duplicate.hl7", note));
    }

    @Test
    void shouldStillReportTheDuplicate_whenItsFirstUploadCannotBeRead(@TempDir Path documentDir) throws Exception {
        registerFirstUpload("CML");
        when(firstReports.findByFileUploadCheckId(anyInt())).thenThrow(new IllegalStateException("synthetic failure"));

        assertThat(notesAfterDuplicateUpload(documentDir)).isEqualTo(Map.of());
    }

    @Test
    void shouldShowTheNoteAsPlainText_onTheUploadPage() throws Exception {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/lab/CA/ALL/testUploader.jsp"));
        assertThat(page).contains("\"${carlos:forJavaScript(firstUploadNotes[file.key])}\"")
                .contains("noteText.textContent = note;");
    }

    @Test
    void shouldExplainAFileThatWasNotApplied_onTheUploadPage() throws Exception {
        String page = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/lab/CA/ALL/testUploader.jsp"));
        assertThat(page.substring(page.indexOf("case \"NOT_APPLIED\":")).lines().limit(5))
                .anyMatch(line -> line.contains("uploadText.textContent = \"${carlos:forJavaScript(notAppliedText)}\";"))
                .anyMatch(line -> line.contains("note = \"${carlos:forJavaScript(notAppliedNote)}\";"));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"PHS", "phs", " Pdfdoc ", "FHIR_COMMUNICATION_REQUEST"})
    void shouldKeepAutomatedReadersOutOfInteractiveUploads_whenOtherIsChosen(String typed, @TempDir Path documentDir) throws Exception {
        request.setParameter("type", "OTHER");
        request.setParameter("otherType", typed);
        assertThat(uploadAndCollectReaders(documentDir)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"iha,IHA",
            // Listed types may be typed too, also those the general reader reads.
            "spire,Spire", "excellerison,ExcellerisON", "Excelleris,EXCELLERIS"})
    void shouldReadTheFileAsTheTypedType_whenOtherIsChosen(String typed, String expected, @TempDir Path documentDir)
            throws Exception {
        request.setParameter("type", "OTHER");
        request.setParameter("otherType", typed);

        assertThat(uploadAndCollectReaders(documentDir)).containsExactly(expected);
        assertThat(((Map<?, ?>) request.getAttribute("filesStatusMap")).get("source.hl7")).hasToString("COMPLETED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"NOSUCHLAB", "CML2", " ", "<b>CML</b>"})
    void shouldRefuseTheUploadBeforeSaving_whenTheTypedTypeIsUnknown(String typed, @TempDir Path documentDir)
            throws Exception {
        request.setParameter("type", "OTHER");
        request.setParameter("otherType", typed);

        assertThat(uploadAndCollectReaders(documentDir)).as("no reader is asked").isEmpty();
        assertThat(result).isEqualTo(ActionSupport.INPUT);
        assertThat(errors).containsExactly("CARLOS does not know the lab type you typed, so no file was uploaded. "
                + "Select the type from the list, or check its spelling.");
        assertThat(request.getAttribute("filesStatusMap")).isNull();
        assertThat(transactions.begun).isZero();
        assertNoSavedCopy(documentDir);
    }

    @ParameterizedTest
    @CsvSource({"EXCELLERIS,", "SIOUX,NOSUCHLAB", "CML,''"})
    void shouldNotCheckTheOtherBox_whenAListedTypeIsChosen(String listed, String leftInTheBox, @TempDir Path documentDir)
            throws Exception {
        request.setParameter("type", listed);
        if (leftInTheBox != null) {
            request.setParameter("otherType", leftInTheBox);
        }

        assertThat(uploadAndCollectReaders(documentDir)).containsExactly(listed);
        assertThat(errors).isEmpty();
    }

    /** Uploads one file and returns the types a reader was asked for. */
    private List<String> uploadAndCollectReaders(Path documentDir) throws Exception {
        Path source = Files.writeString(root.resolve("source.hl7"), "MSH|inside-lab fixture");
        MessageHandler handler = mock(MessageHandler.class);
        when(handler.parse(any(), anyString(), anyString(), anyInt(), anyString())).thenReturn("success");
        List<String> readers = new ArrayList<>();
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedStatic<HandlerClassFactory> handlers = mockStatic(HandlerClassFactory.class, CALLS_REAL_METHODS)) {
            stubSavedUpload(paths, configuration, source, documentDir);
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class))).thenReturn(false);
            duplicateCheck.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998")))
                    .thenReturn(1);
            handlers.when(() -> HandlerClassFactory.getHandler(any())).thenAnswer(invocation -> {
                readers.add(invocation.getArgument(0));
                return handler;
            });
            result = execute(source);
        }
        return readers;
    }

    /** The file was uploaded twice before; the older upload is the one that keeps later copies out. */
    private void registerFirstUpload(String storedType) throws Exception {
        FileUploadCheckDao uploads = mock(FileUploadCheckDao.class);
        when(uploads.findByMd5Sum(anyString())).thenReturn(List.of(
                recordedUpload(12, "2026-04-01 09:00"), recordedUpload(11, "2026-03-10 08:05")));
        registerMock(FileUploadCheckDao.class, uploads);
        firstReports = mock(Hl7TextMessageDao.class);
        if (storedType != null) {
            Hl7TextMessage report = new Hl7TextMessage();
            report.setType(storedType);
            when(firstReports.findByFileUploadCheckId(11)).thenReturn(List.of(report, new Hl7TextMessage()));
        }
        registerMock(Hl7TextMessageDao.class, firstReports);
    }

    private static io.github.carlos_emr.carlos.commn.model.FileUploadCheck recordedUpload(int id, String date)
            throws Exception {
        var recorded = new io.github.carlos_emr.carlos.commn.model.FileUploadCheck();
        recorded.setId(id);
        recorded.setDateTime(new SimpleDateFormat("yyyy-MM-dd HH:mm").parse(date));
        return recorded;
    }

    private Object notesAfterDuplicateUpload(Path documentDir) throws Exception {
        Path source = Files.writeString(root.resolve("duplicate.hl7"), "MSH|duplicate fixture");
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class)) {
            stubSavedUpload(paths, configuration, source, documentDir);
            assertThat(execute(source)).isEqualTo(ActionSupport.SUCCESS);
        }
        assertThat(((Map<?, ?>) request.getAttribute("filesStatusMap")).get("duplicate.hl7")).hasToString("EXISTS");
        return request.getAttribute("firstUploadNotes");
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
            String outcome = action.execute();
            errors = List.copyOf(action.getActionErrors());
            return outcome;
        }
    }
}
