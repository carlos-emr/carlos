/*
 * SPDX-License-Identifier: GPL-2.0-or-later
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
import static org.mockito.Mockito.when;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResponseResult;
import ca.ontario.health.edt.UploadData;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import java.math.BigInteger;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * An MCEDT upload sends the outbox file as it is on disk. Both builders sized the buffer from
 * {@code available()} and kept whatever one {@code read} returned, so a file the stream did not
 * hand over in one call reached the ministry truncated or zero-filled (#3027). They now read to
 * end of file.
 */
@Tag("unit")
@Tag("mcedt")
@DisplayName("MCEDT outbox upload reads")
class Upload2ActionOutboxReadUnitTest extends CarlosUnitTestBase {

    /** Larger than any single-read buffer a file stream is likely to fill in one call. */
    private static final int LARGE = 512 * 1024 + 7;

    @TempDir
    Path outbox;

    private MockedStatic<ServletActionContext> servlet;
    private MockedStatic<CarlosProperties> properties;

    @BeforeEach
    void setUp() {
        createAndRegisterMock(UserPropertyDAO.class);
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(new MockHttpServletRequest());
        servlet.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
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
        if (servlet != null) {
            servlet.close();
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
            Upload2Action action = spy(new Upload2Action());
            action.setFileName(filename);
            action.setResourceType("CL");
            doReturn("Synthetic disposition").when(action).getText(anyString(), any(String[].class));

            action.uploadSubmitToMcedt();

            verify(delegate).submit(List.of(BigInteger.valueOf(73)));
            assertThat(Files.exists(outbox.resolve(filename))).isEqualTo(!sent);
            assertThat(Files.exists(outbox.resolve("sent").resolve(filename))).isEqualTo(sent);
            assertThat(Files.readAllBytes((sent ? outbox.resolve("sent") : outbox).resolve(filename))).isEqualTo(claim);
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
        Upload2Action action = new Upload2Action();
        action.setFileName("FAKE-CLAIM.txt");
        action.setDescription("FAKE-CLAIM.txt");
        action.setResourceType("CL");

        UploadData upload = action.toUpload();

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
        Upload2Action action = new Upload2Action();
        action.setFileName("FAKE-A.txt,FAKE-B.txt");
        action.setResourceType("CL,ER");

        List<UploadData> uploads = action.toUploadMultipe();

        assertThat(uploads).hasSize(2);
        assertThat(uploads.get(0).getContent()).isEqualTo(first);
        assertThat(uploads.get(0).getResourceType()).isEqualTo("CL");
        assertThat(uploads.get(1).getContent()).isEqualTo(second);
        assertThat(uploads.get(1).getResourceType()).isEqualTo("ER");
    }

    @Test
    @DisplayName("should fail instead of sending an empty upload when the outbox file is missing")
    void shouldFailUpload_whenOutboxFileIsMissing() {
        Upload2Action single = new Upload2Action();
        single.setFileName("FAKE-MISSING.txt");
        Upload2Action multiple = new Upload2Action();
        multiple.setFileName("FAKE-MISSING.txt");
        multiple.setResourceType("CL");

        assertThatThrownBy(single::toUpload)
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Unable to read upload file");
        assertThatThrownBy(multiple::toUploadMultipe)
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Unable to read upload file");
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
