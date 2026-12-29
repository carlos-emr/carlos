/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResponseResult;
import ca.ontario.health.edt.UploadData;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtConstants;
import java.math.BigInteger;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.form.FormBinder;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * An MCEDT upload sends the outbox file as it is on disk. Both builders sized the buffer from
 * {@code available()} and kept whatever one {@code read} returned, so a file the stream did not
 * hand over in one call reached the ministry truncated or zero-filled (#3027). They now read to
 * end of file.
 */
@Tag("unit")
@Tag("mcedt")
@DisplayName("MCEDT outbox upload reads")
class UploadControllerOutboxReadUnitTest extends CarlosUnitTestBase {

    /** Larger than any single-read buffer a file stream is likely to fill in one call. */
    private static final int LARGE = 512 * 1024 + 7;

    @TempDir
    Path outbox;

    private MockedStatic<CarlosProperties> properties;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        createAndRegisterMock(UserPropertyDAO.class);
        request = new MockHttpServletRequest();
        CarlosProperties config = mock(CarlosProperties.class);
        when(config.getProperty("ONEDT_OUTBOX", "")).thenReturn(outbox.toString());
        when(config.getProperty("ONEDT_SENT", "")).thenReturn(outbox.resolve("sent").toString());
        when(config.getProperty("mcedt.service.id")).thenReturn("000123");
        properties = mockStatic(CarlosProperties.class);
        properties.when(CarlosProperties::getInstance).thenReturn(config);
    }

    @AfterEach
    void tearDown() {
        if (properties != null) {
            properties.close();
        }
    }

    @Test
    void shouldListEachConfiguredMailboxOnceAndOrderResourceIdsNumerically() {
        CarlosProperties config = CarlosProperties.getInstance();
        when(config.getProperty("mcedt.service.id")).thenReturn("000123");
        when(config.getProperty("mcedt.service.designated.ids")).thenReturn(null, "", " 000456,000123,000456 ");
        assertThat(ActionUtils.getServiceIds()).containsExactly("000123");
        assertThat(ActionUtils.getServiceIds()).containsExactly("000123");
        assertThat(ActionUtils.getServiceIds()).containsExactly("000123", "000456");
        var small = new DetailDataCustom();
        small.setResourceID(BigInteger.valueOf(99));
        var large = new DetailDataCustom();
        large.setResourceID(new BigInteger("10000000000"));
        assertThat(DetailDataCustom.ResourceIdComparator.compare(small, large)).isNegative();
    }

    @ParameterizedTest
    @CsvSource({"73,IEDTS0001,true", "73,REFUSED,false", "74,IEDTS0001,false"})
    void shouldMoveTheClaimOnlyOnItsMatchingSubmissionReceipt(long replyId, String code, boolean sent)
            throws Exception {
        String filename = "FAKE.CLAIM";
        byte[] claim = pattern(90, 4);
        Files.write(outbox.resolve(filename), claim);
        Files.createDirectories(outbox.resolve("sent"));
        EDTDelegate delegate = mock(EDTDelegate.class);
        when(delegate.upload(anyList())).thenReturn(receipt(73, "IEDTS0001", filename));
        when(delegate.submit(List.of(BigInteger.valueOf(73)))).thenReturn(receipt(replyId, code, filename));
        try (var factory = mockStatic(DelegateFactory.class)) {
            factory.when(() -> DelegateFactory.getEDTDelegateInstance("000123")).thenReturn(delegate);
            UploadController action = spy(new UploadController());
            action.setFileName(filename);
            action.setResourceType("CL");
            doReturn("Synthetic disposition").when(action).getText(anyString(), any(String[].class));

            action.uploadSubmitToMcedt(request);

            verify(delegate).submit(List.of(BigInteger.valueOf(73)));
            assertThat(Files.exists(outbox.resolve(filename))).isEqualTo(!sent);
            assertThat(Files.exists(outbox.resolve("sent").resolve(filename))).isEqualTo(sent);
            assertThat(Files.readAllBytes((sent ? outbox.resolve("sent") : outbox).resolve(filename))).isEqualTo(claim);
        }
    }

    @ParameterizedTest
    @CsvSource({"IEDTS0001,true", "REFUSED,false"})
    @DisplayName("should record a submitted claim as sent only when the Ministry accepts its resource")
    void shouldRecordSubmittedClaimAsSent_onlyWhenTheMinistryAcceptsIt(String code, boolean sent) throws Exception {
        String filename = "FAKE.CLAIM";
        Files.write(outbox.resolve(filename), pattern(90, 4));
        MockHttpServletRequest request = new MockHttpServletRequest();
        EDTDelegate delegate = mock(EDTDelegate.class);
        ResourceResult receipt = receipt(73, code, null);
        when(delegate.submit(List.of(BigInteger.valueOf(73)))).thenReturn(receipt);
        try (var factory = mockStatic(DelegateFactory.class)) {
            factory.when(() -> DelegateFactory.getEDTDelegateInstance("000123")).thenReturn(delegate);
            UploadController action = new UploadController();
            action.setFileName(filename);
            action.setResourceId(BigInteger.valueOf(73));

            assertThat(action.submitToMcedt(request)).isEqualTo("success");

            assertThat(request.getSession().getAttribute(McedtConstants.SESSION_KEY_UPLOAD_RESOURCE_ID)).isEqualTo(BigInteger.valueOf(-1));
            assertThat(ActionUtils.getSubmitResponseResults(request)).containsExactly(receipt.getResponse().get(0));
            if (sent) {
                assertThat(ActionUtils.getSuccessfulUploads(request))
                        .containsExactly(outbox.resolve(filename).toFile().getCanonicalFile());
            } else {
                assertThat(ActionUtils.getSuccessfulUploads(request)).isNull();
                assertThat(receipt.getResponse().get(0).getDescription()).isEqualTo(filename);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"none", "empty", "two", "nullEntry", "otherResource", "noResult"})
    @DisplayName("should refuse a submission receipt that does not confirm exactly the submitted resource")
    void shouldRefuseSubmissionReceipt_whenItDoesNotConfirmTheSubmittedResource(String shape) throws Exception {
        String filename = "FAKE.CLAIM";
        Files.write(outbox.resolve(filename), pattern(90, 4));
        MockHttpServletRequest request = new MockHttpServletRequest();
        ResourceResult reply = switch (shape) {
            case "none" -> null;
            case "empty" -> new ResourceResult();
            case "two" -> {
                ResourceResult both = receipt(73, "IEDTS0001", filename);
                both.getResponse().add(receipt(73, "IEDTS0001", filename).getResponse().get(0));
                yield both;
            }
            case "nullEntry" -> {
                ResourceResult empty = new ResourceResult();
                empty.getResponse().add(null);
                yield empty;
            }
            case "otherResource" -> receipt(74, "IEDTS0001", filename);
            default -> {
                ResourceResult unresolved = receipt(73, "IEDTS0001", filename);
                unresolved.getResponse().get(0).setResult(null);
                yield unresolved;
            }
        };
        EDTDelegate delegate = mock(EDTDelegate.class);
        when(delegate.submit(List.of(BigInteger.valueOf(73)))).thenReturn(reply);
        try (var factory = mockStatic(DelegateFactory.class)) {
            factory.when(() -> DelegateFactory.getEDTDelegateInstance("000123")).thenReturn(delegate);
            UploadController action = spy(new UploadController());
            action.setFileName(filename);
            action.setResourceId(BigInteger.valueOf(73));
            doReturn("Synthetic refusal").when(action).getText(anyString(), any(String[].class));

            assertThat(action.submitToMcedt(request)).isEqualTo("failure");

            assertThat(action.getActionErrors()).containsExactly("Synthetic refusal");
            assertThat(ActionUtils.getSuccessfulUploads(request)).isNull();
            assertThat(request.getSession().getAttribute(McedtConstants.SESSION_KEY_UPLOAD_RESOURCE_ID)).isNull();
            assertThat(Files.exists(outbox.resolve(filename))).isTrue();
        }
    }

    @ParameterizedTest
    @CsvSource({"refused", "twoAccepted", "acceptedWithoutId"})
    @DisplayName("should not submit or move a claim unless its upload returned exactly one accepted resource")
    void shouldNotSubmitOrMoveClaim_unlessUploadReturnedExactlyOneAcceptedResource(String shape) throws Exception {
        String filename = "FAKE.CLAIM";
        byte[] claim = pattern(90, 4);
        Files.write(outbox.resolve(filename), claim);
        Files.createDirectories(outbox.resolve("sent"));
        ResourceResult upload = switch (shape) {
            case "refused" -> receipt(73, "REFUSED", filename);
            case "twoAccepted" -> {
                ResourceResult both = receipt(73, "IEDTS0001", filename);
                both.getResponse().add(receipt(74, "IEDTS0001", filename).getResponse().get(0));
                yield both;
            }
            default -> {
                ResourceResult missingId = receipt(73, "IEDTS0001", filename);
                missingId.getResponse().get(0).setResourceID(null);
                yield missingId;
            }
        };
        EDTDelegate delegate = mock(EDTDelegate.class);
        when(delegate.upload(anyList())).thenReturn(upload);
        try (var factory = mockStatic(DelegateFactory.class)) {
            factory.when(() -> DelegateFactory.getEDTDelegateInstance("000123")).thenReturn(delegate);
            UploadController action = spy(new UploadController());
            action.setFileName(filename);
            action.setResourceType("CL");
            doReturn("Synthetic disposition").when(action).getText(anyString(), any(String[].class));

            assertThat(action.uploadSubmitToMcedt(request)).isEqualTo("success");

            verify(delegate, never()).submit(anyList());
            assertThat(action.getActionErrors()).isNotEmpty();
            assertThat(Files.readAllBytes(outbox.resolve(filename))).isEqualTo(claim);
            assertThat(Files.exists(outbox.resolve("sent").resolve(filename))).isFalse();
        }
    }

    @Test
    @DisplayName("should skip the submission when the upload already failed")
    void shouldSkipSubmission_whenTheUploadAlreadyFailed() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        try (var factory = mockStatic(DelegateFactory.class)) {
            UploadController action = new UploadController();
            action.setResourceId(BigInteger.valueOf(-2));

            assertThat(action.submitToMcedt(request)).isEqualTo("success");

            assertThat(request.getSession().getAttribute(McedtConstants.SESSION_KEY_UPLOAD_RESOURCE_ID)).isEqualTo(BigInteger.valueOf(-1));
            factory.verifyNoInteractions();
        }
    }

    private static ResourceResult receipt(long resource, String code, String filename) {
        ResponseResult response = new ResponseResult();
        response.setResourceID(BigInteger.valueOf(resource));
        response.setDescription(filename);
        CommonResult result = new CommonResult();
        result.setCode(code);
        result.setMsg("Synthetic disposition");
        response.setResult(result);
        ResourceResult receipt = new ResourceResult();
        receipt.getResponse().add(response);
        return receipt;
    }

    @Test
    @DisplayName("should send every byte of a large outbox file")
    void shouldReadWholeOutboxFile_forSingleUpload() throws Exception {
        byte[] content = pattern(LARGE, 3);
        Files.write(outbox.resolve("FAKE-CLAIM.txt"), content);
        UploadController action = new UploadController();
        action.setFileName("FAKE-CLAIM.txt");
        action.setDescription("FAKE-CLAIM.txt");
        action.setResourceType("CL");

        UploadData upload = action.toUpload(request);

        assertThat(upload.getContent()).isEqualTo(content);
        assertThat(upload.getDescription()).isEqualTo("FAKE-CLAIM.txt");
        assertThat(upload.getResourceType()).isEqualTo("CL");
    }

    @Test
    @DisplayName("should send every byte of each file in a multiple upload")
    void shouldReadWholeOutboxFiles_forMultipleUpload() throws Exception {
        byte[] first = pattern(LARGE, 5);
        byte[] second = pattern(17, 11);
        Files.write(outbox.resolve("FAKE-A.txt"), first);
        Files.write(outbox.resolve("FAKE-B.txt"), second);
        UploadController action = new UploadController();
        action.setFileName("FAKE-A.txt,FAKE-B.txt");
        action.setResourceType("CL,ER");

        List<UploadData> uploads = action.toUploadMultipe(request);

        assertThat(uploads).hasSize(2);
        assertThat(uploads.get(0).getContent()).isEqualTo(first);
        assertThat(uploads.get(0).getResourceType()).isEqualTo("CL");
        assertThat(uploads.get(1).getContent()).isEqualTo(second);
        assertThat(uploads.get(1).getResourceType()).isEqualTo("ER");
    }

    @Test
    @DisplayName("should fail instead of sending an empty upload when the outbox file is missing")
    void shouldFailUpload_whenOutboxFileIsMissing() {
        UploadController single = new UploadController();
        single.setFileName("FAKE-MISSING.txt");
        UploadController multiple = new UploadController();
        multiple.setFileName("FAKE-MISSING.txt");
        multiple.setResourceType("CL");

        assertThatThrownBy(() -> single.toUpload(request))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Unable to read upload file");
        assertThatThrownBy(() -> multiple.toUploadMultipe(request))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Unable to read upload file");
    }

    @Test
    @DisplayName("should take the name and the place of the uploaded file from the file alone, never from a posted value")
    void shouldKeepItsFile_whenARequestNamesAnother() {
        UploadController action = new UploadController();
        MockHttpServletRequest request = new MockHttpServletRequest();
        for (String name : List.of("fileName", "FileName", "addUploadFile", "addUploadFileFileName", "addUploadFileContentType")) {
            request.setParameter(name, "FAKE.CLAIM");
        }
        request.setParameter("resourceId", "73");

        assertThat(FormBinder.bind(action, request, Locale.ENGLISH)).isEmpty();

        assertThat(action.getFileName()).isNull();
        assertThat(action.getAddUploadFile()).isNull();
        assertThat(action.getAddUploadFileFileName()).isNull();
        assertThat(action.getAddUploadFileContentType()).isNull();
        assertThat(action.getResourceId()).as("a field of the form").isEqualTo(BigInteger.valueOf(73));
    }

    private static UploadController newTestableUploadAction() {
        return new UploadController() {
            @Override
            public String getText(String key, String[] args) {
                return key + ":" + (args != null && args.length > 0 ? args[0] : "");
            }
        };
    }

    @Test
    @DisplayName("should reject addUpload when no multipart file was uploaded even if fileName was set")
    void shouldRejectAddUpload_whenOnlySpoofedFileNameProvided() throws Exception {
        UploadController action = newTestableUploadAction();
        action.setFileName("<img src=x onerror=alert(1)>");

        assertThat(action.addUpload()).isEqualTo("failure");
        assertThat(action.getActionErrors()).noneMatch(err -> err.contains("<img"));

        java.nio.file.Path uploaded = outbox.resolve("tmp-upload.bin");
        Files.writeString(uploaded, "sample");
        UploadController blankName = newTestableUploadAction();
        blankName.setAddUploadFile(uploaded.toFile());
        blankName.setAddUploadFileFileName("   ");
        assertThat(blankName.addUpload()).isEqualTo("failure");

        UploadController nullName = newTestableUploadAction();
        nullName.setAddUploadFile(uploaded.toFile());
        nullName.setAddUploadFileFileName(null);
        assertThat(nullName.addUpload()).isEqualTo("failure");

        UploadController unsupported = newTestableUploadAction();
        unsupported.setAddUploadFile(uploaded.toFile());
        unsupported.setAddUploadFileFileName("notes.txt");
        assertThat(unsupported.addUpload()).isEqualTo("failure");

        UploadController validObec = newTestableUploadAction();
        validObec.setAddUploadFile(uploaded.toFile());
        validObec.setAddUploadFileFileName("OBECE123.TXT");
        assertThat(validObec.addUpload()).isEqualTo("success");
        assertThat(outbox.resolve("OBECE123.TXT")).exists();

        UploadController validOhip = newTestableUploadAction();
        validOhip.setAddUploadFile(uploaded.toFile());
        validOhip.setAddUploadFileFileName("HA1234.001");
        assertThat(validOhip.addUpload()).isEqualTo("success");
        assertThat(outbox.resolve("HA1234.001")).exists();
    }

    @Test
    @DisplayName("should still read outbox filename from request parameter when setter was not invoked")
    void shouldReadOutboxFile_fromRequestParameterWhenSetterUnused() throws Exception {
        byte[] content = pattern(64, 7);
        Files.write(outbox.resolve("FAKE-PARAM.txt"), content);
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("fileName", "FAKE-PARAM.txt");

        UploadController action = new UploadController();
        action.setDescription("FAKE-PARAM.txt");
        action.setResourceType("CL");

        UploadData upload = action.toUpload(req);
        assertThat(upload.getContent()).isEqualTo(content);
    }

    @Test
    @DisplayName("should delete validated outbox file from request parameter when setter was not invoked")
    void shouldDeleteOutboxFile_fromRequestParameterWhenSetterUnused() throws Exception {
        java.nio.file.Path victim = outbox.resolve("FAKE-DEL.txt");
        Files.writeString(victim, "sample");
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setParameter("fileName", "FAKE-DEL.txt");

        UploadController action = newTestableUploadAction();

        assertThat(action.deleteUpload(req)).isEqualTo("success");
        assertThat(victim).doesNotExist();
    }

    @Test
    @DisplayName("should name the file that cannot be deleted and still delete the others")
    void shouldNameTheFileAndDeleteTheOthers_whenOneCannotBeDeleted() throws Exception {
        // A folder with something in it stands for a file that the server may not delete.
        Files.createDirectories(outbox.resolve("FAKE-KEPT.txt").resolve("FAKE-INNER"));
        Path other = Files.writeString(outbox.resolve("FAKE-DEL.txt"), "sample");
        request.setParameter("fileName", "FAKE-KEPT.txt,FAKE-DEL.txt");
        UploadController action = newTestableUploadAction();

        assertThat(action.deleteUpload(request)).isEqualTo("success");

        assertThat(other).doesNotExist();
        assertThat(action.getActionErrors()).singleElement().asString()
                .contains("FAKE-KEPT.txt").doesNotContain("FAKE-DEL.txt").doesNotContain(outbox.toString());
    }

    @Test
    @DisplayName("should report nothing when the file is already gone, as after a second click")
    void shouldReportNothing_whenTheFileIsAlreadyGone() {
        request.setParameter("fileName", "FAKE-GONE.txt");
        UploadController action = newTestableUploadAction();

        assertThat(action.deleteUpload(request)).isEqualTo("success");
        assertThat(action.getActionErrors()).isEmpty();
    }

    @Test
    @DisplayName("should record an action error instead of throwing NPE when deleteUpload omits fileName")
    void shouldRecordActionError_whenDeleteUploadOmitsFileName() {
        UploadController action = newTestableUploadAction();

        assertThat(action.deleteUpload(request)).isEqualTo("success");
        assertThat(action.getActionErrors()).isNotEmpty();

        UploadController blankAction = newTestableUploadAction();
        blankAction.setFileName("   ");
        assertThat(blankAction.deleteUpload(request)).isEqualTo("success");
        assertThat(blankAction.getActionErrors()).isNotEmpty();
    }

    @Test
    @DisplayName("should reject toUploadMultipe with IllegalArgumentException when fileName or resourceType is missing")
    void shouldRejectMultipleUpload_whenFileNameOrResourceTypeMissing() {
        UploadController missingFile = new UploadController();
        assertThatThrownBy(() -> missingFile.toUpload(request)).isInstanceOf(SecurityException.class);
        missingFile.setResourceType("CL");
        assertThatThrownBy(() -> missingFile.toUploadMultipe(request)).isInstanceOf(IllegalArgumentException.class);

        UploadController blankFile = new UploadController();
        blankFile.setFileName("   ");
        blankFile.setResourceType("CL");
        assertThatThrownBy(() -> blankFile.toUploadMultipe(request)).isInstanceOf(IllegalArgumentException.class);

        UploadController missingType = new UploadController();
        missingType.setFileName("FAKE-A.txt");
        assertThatThrownBy(() -> missingType.toUploadMultipe(request)).isInstanceOf(IllegalArgumentException.class);

        UploadController blankType = new UploadController();
        blankType.setFileName("FAKE-A.txt");
        blankType.setResourceType("   ");
        assertThatThrownBy(() -> blankType.toUploadMultipe(request)).isInstanceOf(IllegalArgumentException.class);
    }

    /** Non-zero bytes, so a zero-filled tail cannot pass for the real content. */
    private static byte[] pattern(int length, int seed) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) {
            bytes[i] = (byte) (1 + (i * seed) % 251);
        }
        return bytes;
    }
}
