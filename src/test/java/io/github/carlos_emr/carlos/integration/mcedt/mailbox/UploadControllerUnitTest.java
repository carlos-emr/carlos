/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResponseResult;
import ca.ontario.health.edt.UploadData;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ExtendedModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The Upload tab with a stand-in for the Ministry's service; the outbox is a real folder. */
@Tag("unit")
@Tag("mcedt")
class UploadControllerUnitTest extends CarlosUnitTestBase {

    private static final String CLAIM = "FAKE.CLAIM";
    private static final String ACCEPTED = "IEDTS0001";
    private static final String REFUSED = "EEDTS0056";
    private static final BigInteger ID = BigInteger.valueOf(73);
    private static final FileTime LAST_YEAR = FileTime.from(Instant.parse("2025-06-15T16:00:00Z"));

    @TempDir
    Path outbox;

    private final CarlosProperties settings = mock(CarlosProperties.class);
    private final EDTDelegate service = mock(EDTDelegate.class);
    private final UploadController controller = new UploadController();
    private final PageMessages messages = PageRequests.messages();
    private MockedStatic<CarlosProperties> properties;
    private MockedStatic<DelegateFactory> factory;
    private Path sent;

    @BeforeEach
    void configure() {
        createAndRegisterMock(UserPropertyDAO.class);
        sent = outbox.resolve("sent");
        when(settings.getProperty("ONEDT_OUTBOX", "")).thenReturn(outbox.toString());
        when(settings.getProperty("ONEDT_SENT", "")).thenReturn(sent.toString());
        when(settings.getProperty("mcedt.service.id")).thenReturn("000123");
        properties = mockStatic(CarlosProperties.class);
        properties.when(CarlosProperties::getInstance).thenReturn(settings);
        factory = mockStatic(DelegateFactory.class);
        factory.when(() -> DelegateFactory.getEDTDelegateInstance("000123")).thenReturn(service);
    }

    @AfterEach
    void restore() {
        factory.close();
        properties.close();
    }

    @Test
    void shouldSendEveryByteOfEveryFile_andMoveItToTheSentFiles() throws Exception {
        // Larger than what one read of a file stream returns.
        byte[] claim = content(512 * 1024 + 7, 3);
        byte[] obec = content(17, 11);
        Files.write(outbox.resolve(CLAIM), claim);
        Files.write(outbox.resolve("FAKE-OBEC.txt"), obec);
        when(service.upload(anyList())).thenReturn(receipt(73, ACCEPTED), receipt(74, ACCEPTED));
        when(service.submit(List.of(ID))).thenReturn(receipt(73, ACCEPTED));
        when(service.submit(List.of(BigInteger.valueOf(74)))).thenReturn(receipt(74, ACCEPTED));

        send(CLAIM + ",FAKE-OBEC.txt", "CL,OB");

        assertThat(messages.errors()).isEmpty();
        assertThat(messages.notes()).hasSize(2);
        ArgumentCaptor<List<UploadData>> uploads = ArgumentCaptor.captor();
        verify(service, times(2)).upload(uploads.capture());
        assertThat(uploads.getAllValues()).extracting(List::getFirst).satisfiesExactly(
                first -> {
                    assertThat(first.getContent()).isEqualTo(claim);
                    assertThat(first.getDescription()).isEqualTo(CLAIM);
                    assertThat(first.getResourceType()).isEqualTo("CL");
                },
                second -> {
                    assertThat(second.getContent()).isEqualTo(obec);
                    assertThat(second.getDescription()).isEqualTo("FAKE-OBEC.txt");
                    assertThat(second.getResourceType()).isEqualTo("OB");
                });
        assertThat(sent.resolve(CLAIM)).hasBinaryContent(claim);
        assertThat(sent.resolve("FAKE-OBEC.txt")).hasBinaryContent(obec);
        assertThat(outbox.resolve(CLAIM)).doesNotExist();
    }

    @ParameterizedTest
    @CsvSource({"none", "empty", "two", "nullEntry", "otherResource", "noResult", "refused"})
    void shouldKeepTheFileInTheOutbox_whenItsSubmissionIsNotConfirmed(String answer) throws Exception {
        Files.writeString(outbox.resolve(CLAIM), "FAKE claim");
        when(service.upload(anyList())).thenReturn(receipt(73, ACCEPTED));
        ResourceResult reply = receipt(73, ACCEPTED);
        switch (answer) {
            case "none" -> reply = null;
            case "empty" -> reply.getResponse().clear();
            case "two" -> reply.getResponse().addAll(receipt(73, ACCEPTED).getResponse());
            case "nullEntry" -> reply.getResponse().set(0, null);
            case "otherResource" -> reply = receipt(74, ACCEPTED);
            case "noResult" -> reply.getResponse().getFirst().setResult(null);
            default -> reply = receipt(73, REFUSED);
        }
        when(service.submit(List.of(ID))).thenReturn(reply);

        send(CLAIM, "CL");

        assertThat(messages.errors()).hasSize(1);
        assertThat(messages.notes()).isEmpty();
        assertThat(outbox.resolve(CLAIM)).hasContent("FAKE claim");
        assertThat(sent.resolve(CLAIM)).doesNotExist();
    }

    @ParameterizedTest
    @CsvSource({"refused", "twoAccepted", "acceptedWithoutId"})
    void shouldNotSubmit_whenTheUploadGaveNoSingleId(String answer) throws Exception {
        Files.writeString(outbox.resolve(CLAIM), "FAKE claim");
        ResourceResult reply = receipt(73, "refused".equals(answer) ? REFUSED : ACCEPTED);
        if ("twoAccepted".equals(answer)) {
            reply.getResponse().addAll(receipt(74, ACCEPTED).getResponse());
        } else if ("acceptedWithoutId".equals(answer)) {
            reply.getResponse().getFirst().setResourceID(null);
        }
        when(service.upload(anyList())).thenReturn(reply);

        send(CLAIM, "CL");

        verify(service, never()).submit(anyList());
        assertThat(messages.errors()).hasSize(1);
        assertThat(outbox.resolve(CLAIM)).hasContent("FAKE claim");
    }

    @Test
    void shouldTellWhichFileWasSent_whenTheNextOneIsMissing() throws Exception {
        Files.writeString(outbox.resolve(CLAIM), "FAKE claim");
        when(service.upload(anyList())).thenReturn(receipt(73, ACCEPTED));
        when(service.submit(List.of(ID))).thenReturn(receipt(73, ACCEPTED));

        send(CLAIM + ",FAKE-GONE.txt,FAKE-LATER.txt", "CL,CL,CL");

        assertThat(messages.notes()).singleElement().asString().contains(CLAIM);
        assertThat(messages.errors()).singleElement().asString()
                .contains("FAKE-GONE.txt is not in the outbox any more").doesNotContain("FAKE-LATER.txt");
    }

    @Test
    void shouldStopAndSayThatTheFileWasSent_whenItCannotBeMovedToTheSentFiles() throws Exception {
        Files.writeString(outbox.resolve(CLAIM), "FAKE claim");
        Files.writeString(outbox.resolve("FAKE-LATER.txt"), "FAKE later");
        when(service.upload(anyList())).thenReturn(receipt(73, ACCEPTED));
        when(service.submit(List.of(ID))).thenAnswer(_ -> {
            Files.delete(outbox.resolve(CLAIM));
            return receipt(73, ACCEPTED);
        });

        send(CLAIM + ",FAKE-LATER.txt", "CL,CL");

        assertThat(messages.errors()).singleElement().asString().startsWith(CLAIM + " was sent,")
                .endsWith("Do not send it again.");
        verify(service).upload(anyList());
    }

    @Test
    void shouldKeepTheSentFilesOfEarlierYears_whenAFileHasTheirName() throws Exception {
        Files.createDirectories(sent);
        when(service.upload(anyList())).thenReturn(receipt(73, ACCEPTED));
        when(service.submit(List.of(ID))).thenReturn(receipt(73, ACCEPTED));
        for (String earlier : List.of("FAKE first claim of last year", "FAKE second claim of last year")) {
            Files.writeString(sent.resolve(CLAIM), earlier);
            Files.setLastModifiedTime(sent.resolve(CLAIM), LAST_YEAR);
            Files.writeString(outbox.resolve(CLAIM), "FAKE claim of this year");

            send(CLAIM, "CL");

            assertThat(messages.errors()).isEmpty();
            assertThat(outbox.resolve(CLAIM)).doesNotExist();
            assertThat(sent.resolve(CLAIM)).hasContent("FAKE claim of this year");
        }
        assertThat(sent.resolve("FAKE-2025-06-15.CLAIM")).hasContent("FAKE first claim of last year");
        assertThat(sent.resolve("FAKE-2025-06-15-2.CLAIM")).hasContent("FAKE second claim of last year");
    }

    @ParameterizedTest
    @CsvSource({"FAKE.CLAIM, ''", "FAKE.CLAIM, 'CL,CL'", "'FAKE.CLAIM,FAKE-B.txt', 'CL,'", "'', CL", "' ', CL",
            "'../FAKE.CLAIM', CL"})
    void shouldSendNothing_whenAFileHasNoNameOrNoType(String names, String types) throws Exception {
        Files.writeString(outbox.resolve(CLAIM), "FAKE claim");

        send(names, types);

        assertThat(messages.errors()).hasSize(1);
        verifyNoInteractions(service);
    }

    @Test
    void shouldSendNothing_whenThereIsNoFolderForSentFiles() throws Exception {
        Files.writeString(outbox.resolve(CLAIM), "FAKE claim");
        when(settings.getProperty("ONEDT_SENT", "")).thenReturn(" ");

        send(CLAIM, "CL");

        assertThat(messages.errors()).singleElement().asString().contains("ONEDT_SENT is not configured");
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OBECE123.TXT", "HA1234.001"})
    void shouldPutTheFileIntoTheOutbox_whenItHasTheNameOfAClaimOrObecFile(String name) throws Exception {
        assertThat(add(name)).isEqualTo("mcedt/mailbox/index");

        assertThat(messages.errors()).isEmpty();
        assertThat(messages.notes()).singleElement().asString().contains(name);
        assertThat(outbox.resolve(name)).hasContent("FAKE content");
    }

    @ParameterizedTest
    @ValueSource(strings = {"notes.txt", "x", "HM123456.998", "../HA1234.001", "sub/HA1234.001", ".HA1234.001", "   ", ""})
    void shouldAddNothing_whenTheNameIsNotThatOfAClaimOrObecFile(String name) throws Exception {
        assertThat(add(name)).isEqualTo("mcedt/mailbox/addUpload");

        assertThat(messages.errors()).hasSize(1);
        assertThat(messages.notes()).isEmpty();
        try (var files = Files.list(outbox)) {
            assertThat(files).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource({"HA1234.001, ''", "HA1234.001, FAKE content"})
    void shouldRefuseTheUploadBeforeItIsRead_whenTheUserMayOnlyRead(String name, String content) throws Exception {
        authorizeEndpoint("r", "_admin.billing");
        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(UploadController.class)) {
            MockHttpServletResponse refused = pages.send(form(pages, name, content));

            assertThat(refused.getStatus()).isEqualTo(403);
            assertThat(refused.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
        }
        assertThat(outbox.resolve(name)).doesNotExist();
    }

    @Test
    void shouldGiveTheReasonOnTheAddPage_whenNoFileIsSent() {
        assertThat(controller.add(null, new ExtendedModelMap(), messages)).isEqualTo("mcedt/mailbox/addUpload");

        assertThat(messages.errors()).containsExactly(PathValidationUtils.INVALID_FILENAME_MESSAGE);
        assertThat(messages.notes()).isEmpty();
        assertThat(outbox).isEmptyDirectory();
    }

    @Test
    void shouldGiveTheReasonOnTheAddPage_whenTheFileIsEmpty() throws Exception {
        grantEndpointPrivileges(authorizeEndpoint("r", "_admin.billing"), "w", "_admin.billing");
        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(UploadController.class)) {
            MockHttpServletRequest form = form(pages, "HA1234.001", "");

            assertThat(pages.send(form).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/mcedt/mailbox/addUpload.jsp");

            assertThat(form.getAttribute("actionErrors")).asInstanceOf(LIST).singleElement().asString()
                    .contains("HA1234.001");
        }
    }

    @Test
    void shouldNameTheFileAndDeleteTheOthers_whenOneCannotBeDeleted() throws Exception {
        // A folder with something in it stands for a file that the server may not delete.
        Files.createDirectories(outbox.resolve("FAKE-KEPT.txt").resolve("FAKE-INNER"));
        Path other = Files.writeString(outbox.resolve("FAKE-DEL.txt"), "sample");

        delete("FAKE-KEPT.txt,FAKE-GONE.txt,FAKE-DEL.txt");

        assertThat(other).doesNotExist();
        assertThat(messages.errors()).singleElement().asString().endsWith(": FAKE-KEPT.txt");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "FAKE-DEL.txt,../FAKE-BESIDE.txt", "FAKE-DEL.txt,sub/FAKE-DEL.txt"})
    void shouldDeleteNothing_whenANameIsNotThatOfAFile(String names) throws Exception {
        Path file = Files.writeString(outbox.resolve("FAKE-DEL.txt"), "sample");

        delete(names);

        assertThat(messages.errors()).hasSize(1);
        assertThat(file).exists();
    }

    private void send(String fileName, String resourceType) {
        assertThat(controller.send(fileName, resourceType, new ExtendedModelMap(), messages))
                .isEqualTo("mcedt/mailbox/index");
    }

    private void delete(String fileName) {
        assertThat(controller.delete(fileName, new ExtendedModelMap(), messages)).isEqualTo("mcedt/mailbox/index");
    }

    private String add(String name) {
        return controller.add(new MockMultipartFile("addUploadFile", name, null,
                "FAKE content".getBytes(StandardCharsets.UTF_8)), new ExtendedModelMap(), messages);
    }

    private static MockHttpServletRequest form(PageServletFixture pages, String name, String content) {
        MockHttpServletRequest form = pages.signedIn("POST", "/mcedt/addUploadFile");
        form.setContentType("multipart/form-data; boundary=FAKE");
        form.setContent(String.join("\r\n", "--FAKE",
                "Content-Disposition: form-data; name=\"addUploadFile\"; filename=\"" + name + "\"",
                "Content-Type: text/plain", "", content, "--FAKE--", "").getBytes(StandardCharsets.UTF_8));
        return form;
    }

    private static ResourceResult receipt(long resource, String code) {
        CommonResult result = new CommonResult();
        result.setCode(code);
        result.setMsg("Synthetic answer");
        ResponseResult response = new ResponseResult();
        response.setResourceID(BigInteger.valueOf(resource));
        response.setResult(result);
        ResourceResult receipt = new ResourceResult();
        receipt.getResponse().add(response);
        return receipt;
    }

    /** Non-zero bytes, so a zero-filled tail cannot pass for the real content. */
    private static byte[] content(int length, int seed) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) {
            bytes[i] = (byte) (1 + (i * seed) % 251);
        }
        return bytes;
    }
}
