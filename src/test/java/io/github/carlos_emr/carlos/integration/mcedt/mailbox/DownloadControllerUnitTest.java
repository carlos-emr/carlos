/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.DownloadData;
import ca.ontario.health.edt.DownloadResult;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListData;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import javax.xml.datatype.DatatypeFactory;
import org.apache.commons.lang3.SerializationUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The Download tab with a stand-in for the Ministry's service; the inbox is a real folder. */
@Tag("unit")
@Tag("mcedt")
class DownloadControllerUnitTest extends CarlosUnitTestBase {

    private static final String BILLING_NUMBER = "000123";
    private static final BigInteger FILE_ID = BigInteger.valueOf(4294967306L);

    @TempDir
    Path inbox;

    private final EDTDelegate service = mock(EDTDelegate.class);
    private final DelegateFactory factory = mock(DelegateFactory.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final ExtendedModelMap model = new ExtendedModelMap();
    private final PageMessages messages = PageRequests.messages();
    private MockedStatic<CarlosProperties> settings;

    @BeforeEach
    void connect() throws Exception {
        createAndRegisterMock(UserPropertyDAO.class);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("ONEDT_INBOX")).thenReturn(inbox.toString());
        settings = mockStatic(CarlosProperties.class);
        settings.when(CarlosProperties::getInstance).thenReturn(properties);
        when(factory.getEDTDelegateInstance(BILLING_NUMBER)).thenReturn(service);
        when(service.getTypeList()).thenReturn(types());
    }

    @AfterEach
    void disconnect() {
        settings.close();
    }

    @Test
    void shouldKeepTheListForTheNextRequest_whenTheSessionIsPassivated() throws Exception {
        when(service.list(null, ResourceStatus.DOWNLOADABLE, BigInteger.ONE)).thenReturn(reply(3, file(), new DetailData()));

        MailboxViewModel.DownloadSection listed = open(1);

        assertThat(listed.pages()).isEqualTo(3);
        assertThat(listed.files()).hasSize(2).first().satisfies(file -> {
            assertThat(file.id()).isEqualTo(FILE_ID);
            assertThat(file.serviceId()).isEqualTo(BILLING_NUMBER);
            assertThat(file.name()).isEqualTo("FAKE-remittance.txt");
            assertThat(file.type()).isEqualTo("Remittance Advice");
            assertThat(file.status()).isEqualTo(ResourceStatus.DOWNLOADABLE);
            assertThat(file.created()).isEqualTo(Instant.parse("2026-08-07T16:34:56.123Z"));
        });
        var restored = new MockHttpSession();
        restored.deserializeState(SerializationUtils.roundtrip(((MockHttpSession) request.getSession()).serializeState()));
        request.setSession(restored);
        new DownloadController(factory).download(request, BILLING_NUMBER, model, messages);
        assertThat(((MailboxViewModel) model.get("page")).download()).isEqualTo(listed);
    }

    @ParameterizedTest
    @CsvSource({"missing, ''", "refused, Synthetic refusal", "failed, An unexpected error occurred."})
    void shouldShowNoFilesOfAnEarlierList_whenTheMinistrySendsNone(String answer, String reason) throws Exception {
        when(service.list(null, ResourceStatus.DOWNLOADABLE, BigInteger.ONE)).thenReturn(reply(1, file()));
        open(1);
        var listing = when(service.list(null, ResourceStatus.DOWNLOADABLE, BigInteger.ONE));
        switch (answer) {
            case "refused" -> {
                var refusal = new CommonResult();
                refusal.setMsg(reason);
                var row = new DetailData();
                row.setResult(refusal);
                var refused = new Detail();
                refused.getData().add(row);
                listing.thenReturn(refused);
            }
            case "failed" -> listing.thenThrow(new IllegalStateException("Synthetic transport failure"));
            default -> listing.thenReturn(null);
        }

        MailboxViewModel.DownloadSection listed = open(1);

        assertThat(listed.files()).isEmpty();
        assertThat(listed.pages()).isZero();
        assertThat(messages.errors()).hasSize(reason.isEmpty() ? 0 : 1).allSatisfy(error -> assertThat(error)
                .startsWith("Unable to load resource list: " + reason).doesNotContain("Synthetic transport failure"));
    }

    @Test
    void shouldKnowTheFileTypes_evenWhenTheFirstListIsRefused() throws Exception {
        when(service.list(null, ResourceStatus.DOWNLOADABLE, BigInteger.ONE)).thenReturn(new Detail());

        open(1);

        assertThat(request.getSession().getAttribute("mcedtTypeList")).as("the filter of the Sent tab offers them")
                .isInstanceOf(TypeListResult.class);
    }

    @Test
    void shouldStartAtTheFirstPage_whenAnotherBillingNumberIsChosen() throws Exception {
        when(service.list(null, ResourceStatus.DOWNLOADABLE, BigInteger.ONE)).thenReturn(reply(4));
        when(service.list(null, ResourceStatus.DOWNLOADABLE, BigInteger.valueOf(4))).thenReturn(reply(4, file()));
        open(1);
        assertThat(open(4).filter().pageNo()).isEqualTo(4);
        EDTDelegate other = mock(EDTDelegate.class);
        when(factory.getEDTDelegateInstance("000456")).thenReturn(other);

        new DownloadController(factory).list(request, "000456", 4, model, messages);

        verify(other).list(null, ResourceStatus.DOWNLOADABLE, BigInteger.ONE);
        verify(other, never()).list(null, ResourceStatus.DOWNLOADABLE, BigInteger.valueOf(4));
    }

    @Test
    void shouldKeepTheInboxFile_whenAChosenFileHasItsName() throws Exception {
        Files.writeString(inbox.resolve("PL999999.001"), "FAKE report of last year");
        when(service.download(List.of(FILE_ID))).thenReturn(content("PL999999.001", "FAKE content"));

        download();
        String told = String.join("\n", messages.notes());
        // The same file again is no other file: it keeps the name it was given.
        download();

        assertThat(messages.errors()).isEmpty();
        assertThat(told).contains("PL999999.001-2");
        assertThat(inboxFiles()).containsExactly("PL999999.001", "PL999999.001-2");
        assertThat(inbox.resolve("PL999999.001")).hasContent("FAKE report of last year");
        assertThat(inbox.resolve("PL999999.001-2")).hasContent("FAKE content");
    }

    @Test
    void shouldSaveEveryPickedFile_whenSeveralAreTicked() throws Exception {
        DownloadResult both = content("FAKE1.txt", "FAKE first");
        both.getData().addAll(content("FAKE2.txt", "FAKE second").getData());
        when(service.download(List.of(BigInteger.ONE, BigInteger.TWO))).thenReturn(both);
        request.setParameter("resourceId", "2", "1");

        new DownloadController(factory).download(request, BILLING_NUMBER, model, messages);

        assertThat(messages.errors()).isEmpty();
        assertThat(inboxFiles()).containsExactly("FAKE1.txt", "FAKE2.txt");
    }

    @Test
    void shouldSaveNothing_whenTheMinistrySentNoContent() throws Exception {
        when(service.download(List.of(FILE_ID))).thenReturn(content("FAKE-empty.txt", null));

        download();

        assertThat(messages.errors()).isEmpty();
        assertThat(messages.notes()).singleElement().asString().contains(FILE_ID.toString(), "FAKE-empty.txt");
        assertThat(inboxFiles()).isEmpty();
    }

    @Test
    void shouldAskForAFile_whenNoneIsPicked() throws Exception {
        new DownloadController(factory).download(request, BILLING_NUMBER, model, messages);

        assertThat(messages.errors()).singleElement().asString().endsWith("No resource selected for download.");
        verify(service, never()).download(anyList());
    }

    private MailboxViewModel.DownloadSection open(int page) {
        assertThat(new DownloadController(factory).list(request, BILLING_NUMBER, page, model, messages))
                .isEqualTo("mcedt/mailbox/index");
        var view = (MailboxViewModel) model.get("page");
        assertThat(view.tab()).isEqualTo("download");
        return view.download();
    }

    private void download() {
        request.setParameter("resourceId", FILE_ID.toString());
        new DownloadController(factory).download(request, BILLING_NUMBER, model, messages);
    }

    private List<String> inboxFiles() throws Exception {
        try (var files = Files.list(inbox)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    private static Detail reply(int pages, DetailData... files) {
        var reply = new Detail();
        reply.setResultSize(BigInteger.valueOf(pages));
        reply.getData().addAll(List.of(files));
        return reply;
    }

    private static DetailData file() {
        var file = new DetailData();
        file.setCreateTimestamp(DatatypeFactory.newDefaultInstance()
                .newXMLGregorianCalendar("2026-08-07T12:34:56.123456-04:00"));
        file.setResourceID(FILE_ID);
        file.setResourceType("ra ");
        file.setDescription("FAKE-remittance.txt");
        file.setStatus(ResourceStatus.DOWNLOADABLE);
        return file;
    }

    private static TypeListResult types() {
        var type = new TypeListData();
        type.setResourceType("RA");
        type.setDescriptionEn("Remittance Advice");
        var types = new TypeListResult();
        types.getData().add(type);
        return types;
    }

    private static DownloadResult content(String name, String content) {
        var file = new DownloadData();
        file.setResourceID(FILE_ID);
        file.setDescription(name);
        file.setContent(content == null ? null : content.getBytes(StandardCharsets.UTF_8));
        var result = new DownloadResult();
        result.getData().add(file);
        return result;
    }
}
