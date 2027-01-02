/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.upload.PostedForm;
import io.github.carlos_emr.carlos.app.tracing.RequestNumber;
import io.github.carlos_emr.carlos.lab.FileUploadCheck.FirstUpload;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.TestUploaderViewModel.UploadedFileRow;
import io.github.carlos_emr.carlos.lab.service.LabFileImportService;
import io.github.carlos_emr.carlos.lab.service.LabFileImportService.Outcome;
import io.github.carlos_emr.carlos.lab.service.LabFileImportService.Result;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("lab")
@Tag("upload")
@DisplayName("Uploading laboratory files")
class InsideLabUploadControllerUnitTest {

    private static final String REFERENCE_HEADER = InsideLabUploadController.UPLOAD_REFERENCE_HEADER;
    private static final String REFERENCE_KEY = InsideLabUploadController.UPLOAD_LOG_CONTEXT;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final LabFileImportService labFiles = mock(LabFileImportService.class);
    private PageServletFixture pages;

    @BeforeEach
    void open() {
        when(rights.hasPrivilege(any(), eq("_lab"), eq(SecurityInfoManager.WRITE), isNull())).thenReturn(true);
        pages = PageServletFixture.with(rights, InsideLabUploadController.class,
                () -> new InsideLabUploadController(labFiles));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private MockHttpServletRequest upload(byte[]... parts) {
        MockHttpServletRequest request = pages.signedIn("POST", "/lab/CA/ALL/insideLabUpload");
        request.addPreferredLocale(Locale.ENGLISH);
        request.setContentType(PostedForm.TYPE);
        request.setContent(PostedForm.body(parts));
        return request;
    }

    private static byte[] file(String name) {
        return PostedForm.file("importFiles", name, "text/plain", "MSH|FAKE");
    }

    /** What the page tells about the files. */
    private List<UploadedFileRow> send(MockHttpServletRequest request) throws Exception {
        var answer = pages.send(request);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/lab/CA/ALL/testUploader.jsp");
        var model = (TestUploaderViewModel) request.getAttribute("page");
        assertThat(model).isNotNull();
        return model.uploadedFiles();
    }

    private void answerImport(Result result) {
        when(labFiles.importFile(any(), any(), any(), any(), any())).thenReturn(result);
    }

    @Test
    void shouldTellTheOutcomeOfEveryFile_alsoOfTwoWithTheSameName() throws Exception {
        when(labFiles.importFile(any(), eq("same.hl7"), eq("CML"), any(), eq("127.0.0.1")))
                .thenReturn(new Result(Outcome.COMPLETED, null, null),
                new Result(Outcome.INVALID, "FAKE reason", null));

        assertThat(send(upload(PostedForm.text("type", "CML"), PostedForm.text("otherType", ""), file("same.hl7"),
                file("same.hl7"))))
                .containsExactly(new UploadedFileRow("same.hl7", "COMPLETED", ""),
                        new UploadedFileRow("same.hl7", "INVALID", "FAKE reason"));
    }

    @Test
    void shouldAskForAFile_whenNoneWasChosen() throws Exception {
        MockHttpServletRequest request = upload(PostedForm.text("type", "CML"));

        assertThat(send(request)).isEmpty();
        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("No files were uploaded"));
    }

    @ParameterizedTest
    @CsvSource({".hidden.hl7, FAKE", "good.hl7, ''"})
    void shouldReadInNoFile_whenOneIsRefused(String name, String content) throws Exception {
        MockHttpServletRequest request = upload(PostedForm.text("type", "CML"), file("first.hl7"),
                PostedForm.file("importFiles", name, "text/plain", content));

        assertThat(send(request)).isEmpty();
        assertThat(request.getAttribute("actionErrors")).asList().hasSize(1);
        verifyNoInteractions(labFiles);
    }

    @Test
    void shouldReadTheFileAsTheTypedType_whenOtherIsChosen() throws Exception {
        when(labFiles.findType("phs")).thenReturn(Optional.of("PHS"));
        answerImport(new Result(Outcome.COMPLETED, null, null));

        send(upload(PostedForm.text("type", "OTHER"), PostedForm.text("otherType", "phs"), file("fake.hl7")));

        verify(labFiles).importFile(any(), eq("fake.hl7"), eq("PHS"), any(), any());
    }

    @Test
    void shouldReadInNoFile_whenTheTypedTypeIsUnknown() throws Exception {
        when(labFiles.findType("NOSUCHLAB")).thenReturn(Optional.empty());
        MockHttpServletRequest request = upload(PostedForm.text("type", "OTHER"),
                PostedForm.text("otherType", "NOSUCHLAB"),
                file("fake.hl7"));

        assertThat(send(request)).isEmpty();
        assertThat(request.getAttribute("actionErrors"))
                .isEqualTo(List.of("CARLOS does not know the lab type you typed, "
                + "so no file was uploaded. Select the type from the list, or check its spelling."));
    }

    @Test
    void shouldLeaveTheFileToTheGeneralReader_whenAProgramSendsNoType() throws Exception {
        answerImport(new Result(Outcome.COMPLETED, null, null));

        send(upload(file("fake.hl7")));

        verify(labFiles).importFile(any(), eq("fake.hl7"), isNull(), any(), any());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "en | CML    | First uploaded as CML on 2026-03-10 08:05.",
            "fr | CML    | Premier téléchargement sous le type CML le 2026-03-10 08:05.",
            "es | CML    | Cargado por primera vez como CML el 2026-03-10 08:05.",
            "pl | CML    | Po raz pierwszy przesłano jako CML dnia 2026-03-10 08:05.",
            "pt-BR | CML | Enviado pela primeira vez como CML em 2026-03-10 08:05.",
            "en |        | First uploaded on 2026-03-10 08:05."})
    void shouldTellWhenAndAsWhatADuplicateCameInFirst_inTheLanguageOfTheUser(String language, String type, String note)
            throws Exception {
        Date date = new SimpleDateFormat("yyyy-MM-dd HH:mm").parse("2026-03-10 08:05");
        answerImport(new Result(Outcome.EXISTS, null, new FirstUpload(date, type)));
        MockHttpServletRequest request = upload(PostedForm.text("type", "GDML"), file("fake.hl7"));
        request.addPreferredLocale(Locale.forLanguageTag(language));

        assertThat(send(request)).containsExactly(new UploadedFileRow("fake.hl7", "EXISTS", note));
    }

    @Test
    void shouldTellWhatToDo_whenThePatientOfAnUpdateIsNotOnFile() throws Exception {
        answerImport(new Result(Outcome.NOT_APPLIED, null, null));

        assertThat(send(upload(PostedForm.text("type", "HL7"), file("fake.hl7")))).extracting(UploadedFileRow::note)
                .containsExactly("The patient of this message is not on file, so nothing was changed. "
                        + "Add the patient, then upload the same file again.");
    }

    @Test
    void shouldGiveAnUploadOneReference_inItsAnswerAndItsLogLines() throws Exception {
        List<String> logged = new ArrayList<>();
        when(labFiles.importFile(any(), any(), any(), any(), any())).thenAnswer(call -> {
            logged.add(ThreadContext.get(REFERENCE_KEY));
            return new Result(Outcome.FAILED, null, null);
        });
        MockHttpServletRequest request = upload(PostedForm.text("type", "HL7"), file("one.hl7"), file("two.hl7"));
        request.addHeader(REFERENCE_HEADER, "FAKE-reference-of-the-sender");

        try (var _ = CloseableThreadContext.put(REFERENCE_KEY, "outer")) {
            String reference = pages.send(request).getHeader(REFERENCE_HEADER);

            assertThat(UUID.fromString(reference).version()).isEqualTo(4);
            assertThat(logged).containsExactly(reference, reference);
            assertThat(ThreadContext.get(REFERENCE_KEY)).isEqualTo("outer");
        }
    }

    @Test
    void shouldUseCurrentRequestNumber_whenRequestHasOne() throws Exception {
        String requestNumber = "00000000-0000-4000-8000-000000000042";
        List<String> logged = new ArrayList<>();
        when(labFiles.importFile(any(), any(), any(), any(), any())).thenAnswer(call -> {
            logged.add(ThreadContext.get(REFERENCE_KEY));
            return new Result(Outcome.FAILED, null, null);
        });
        MockHttpServletRequest request = upload(PostedForm.text("type", "HL7"), file("one.hl7"), file("two.hl7"));
        request.addHeader(REFERENCE_HEADER, "FAKE-reference-of-the-sender");

        try (var _ = CloseableThreadContext.put(RequestNumber.KEY, requestNumber);
                var _ = CloseableThreadContext.put(REFERENCE_KEY, "outer")) {
            String reference = pages.send(request).getHeader(REFERENCE_HEADER);

            assertThat(reference).isEqualTo(requestNumber);
            assertThat(logged).containsExactly(requestNumber, requestNumber);
            assertThat(ThreadContext.get(REFERENCE_KEY)).isEqualTo("outer");
            assertThat(ThreadContext.get(RequestNumber.KEY)).isEqualTo(requestNumber);
        }
    }

    @Test
    void shouldPrintTheReference_onlyInLogLinesOfAnUpload() throws Exception {
        Path config = Path.of("src/main/resources/log4j2.xml");
        try (var stream = Files.newInputStream(config); var logger = new LoggerContext("lab-upload-layout-test")) {
            logger.start(new XmlConfiguration(logger, new ConfigurationSource(stream)));
            var layout = logger.getConfiguration().getAppender("Console").getLayout();
            var event = Log4jLogEvent.newBuilder().setLevel(Level.ERROR).setMessage(new SimpleMessage("synthetic"))
                    .setSource(new StackTraceElement("lab.Example", "handle", "Example.java", 7));
            var data = new SortedArrayStringMap();
            data.putValue(REFERENCE_KEY, "FAKE-reference");

            assertThat(layout.toSerializable(event.setContextData(new SortedArrayStringMap()).build()).toString()
                    .stripTrailing())
                    .endsWith("(Example.java:7) - synthetic");
            assertThat(layout.toSerializable(event.setContextData(data).build()).toString().stripTrailing())
                    .endsWith("(Example.java:7) - [lab-upload FAKE-reference] synthetic");
        }
    }
}
