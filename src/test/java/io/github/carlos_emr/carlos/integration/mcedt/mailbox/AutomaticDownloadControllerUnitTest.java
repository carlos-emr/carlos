/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ca.ontario.health.edt.CommonResult;
import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.DetailData;
import ca.ontario.health.edt.DownloadData;
import ca.ontario.health.edt.DownloadResult;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResourceStatus;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

/**
 * Drives the automatic MCEDT download the way its page does: open it, then ask for one file after the other until
 * the page names none. The ministry service is a stand-in; the inbox is a real folder.
 */
@DisplayName("MCEDT automatic download")
@Tag("unit")
@Tag("mcedt")
class AutomaticDownloadControllerUnitTest extends CarlosUnitTestBase {
    private static final String FIRST_NUMBER = "111111";
    private static final String SECOND_NUMBER = "222222";
    private static final String CHECKPOINT = ".LastDownloadedID";

    @TempDir
    Path inbox;
    private final Map<String, Object> savedSettings = new HashMap<>();
    private final Map<String, Mailbox> mailboxes = new HashMap<>();
    private MockHttpSession session;

    @BeforeEach
    void configureTwoBillingNumbers() throws Exception {
        createAndRegisterMock(UserPropertyDAO.class);
        configure("ONEDT_INBOX", inbox.toString());
        configure("mcedt.last.downloadedID.file", CHECKPOINT);
        configure("mcedt.service.id", FIRST_NUMBER);
        configure("mcedt.service.designated.ids", SECOND_NUMBER);
        for (String number : List.of(FIRST_NUMBER, SECOND_NUMBER)) {
            mailboxes.put(number, new Mailbox());
        }
        session = new MockHttpSession();
    }

    @AfterEach
    void restoreSettings() {
        savedSettings.forEach((key, value) -> {
            if (value == null) {
                CarlosProperties.getInstance().remove(key);
            } else {
                CarlosProperties.getInstance().put(key, value);
            }
        });
    }

    @Test
    void shouldCountOnlyThisRun_whenNewFilesArriveInTheSameSession() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(1);
        assertThat(openAndDownloadAll()).extracting(Page::saved, Page::listed).containsExactly(1, 1);

        mailboxes.get(FIRST_NUMBER).holds(3, 2);
        assertThat(openAndDownloadAll()).extracting(Page::saved, Page::listed).containsExactly(2, 2);

        assertThat(inboxFiles()).containsExactly("FAKE1.txt", "FAKE2.txt", "FAKE3.txt");
        assertThat(openAndDownloadAll()).extracting(Page::saved, Page::listed).containsExactly(0, 0);
    }

    @Test
    void shouldCountTheFileButStop_whenItsCheckpointCannotBeWritten() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(2, 1);
        open();
        Files.createDirectory(inbox.resolve(CHECKPOINT));

        Page stopped = next();

        assertThat(stopped.errors()).isNotEmpty();
        assertThat(stopped.next()).isNull();
        assertThat(stopped).extracting(Page::saved, Page::listed).containsExactly(1, 2);
        assertThat(inboxFiles()).containsExactly("FAKE1.txt");
    }

    @Test
    void shouldSaveOnlyTheFileThatWasAskedFor_whenTheAnswerHasAnother() throws Exception {
        Mailbox mailbox = mailboxes.get(FIRST_NUMBER).holds(1);
        DownloadResult both = mailbox.download(List.of(BigInteger.TWO, BigInteger.ONE));
        when(mailbox.delegate.download(List.of(BigInteger.ONE))).thenReturn(both);

        Page last = openAndDownloadAll();

        assertThat(last).extracting(Page::saved, Page::listed).containsExactly(1, 1);
        assertThat(inboxFiles()).containsExactly("FAKE1.txt");
        assertThat(Files.readAllLines(inbox.resolve(CHECKPOINT))).containsExactly(FIRST_NUMBER + "=1");
    }

    @Test
    void shouldOfferMissedFilesLater_whenOneBillingNumbersListFailed() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(100);
        mailboxes.get(SECOND_NUMBER).holds(50).failsOnPage(1);

        Page last = openAndDownloadAll();

        assertThat(inboxFiles()).containsExactly("FAKE100.txt");
        // The page of each step is replaced at once by the next, so the last one still has to say it.
        assertThat(last.errors()).singleElement().asString()
                .contains(SECOND_NUMBER, "An unexpected error occurred.").doesNotContain("FAKE service failure");

        mailboxes.get(SECOND_NUMBER).failsOnPage(0);
        assertThat(openAndDownloadAll().errors()).isEmpty();
        assertThat(inboxFiles()).containsExactly("FAKE100.txt", "FAKE50.txt");
    }

    @Test
    void shouldDownloadEveryFile_whenTheListHasSeveralPages() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(14, 13, 12, 11, 10);

        openAndDownloadAll();

        assertThat(inboxFiles()).containsExactly("FAKE10.txt", "FAKE11.txt", "FAKE12.txt", "FAKE13.txt", "FAKE14.txt");
    }

    @Test
    void shouldDownloadNothingOfABillingNumber_untilItsWholeListIsRead() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(14, 13, 12, 11, 10).failsOnPage(2);
        mailboxes.get(SECOND_NUMBER).holds(20);

        Page last = openAndDownloadAll();

        assertThat(inboxFiles()).containsExactly("FAKE20.txt");
        assertThat(last.errors()).singleElement().asString().contains(FIRST_NUMBER);

        mailboxes.get(FIRST_NUMBER).failsOnPage(0);
        openAndDownloadAll();
        assertThat(inboxFiles()).hasSize(6).contains("FAKE10.txt", "FAKE14.txt");
    }

    @Test
    void shouldGiveTheMinistrysReason_whenItRefusesAList() throws Exception {
        mailboxes.get(FIRST_NUMBER).refuses("FAKE not authorised for this number");
        mailboxes.get(SECOND_NUMBER).holds(20);

        Page last = openAndDownloadAll();

        assertThat(inboxFiles()).containsExactly("FAKE20.txt");
        assertThat(last.errors()).singleElement().asString()
                .contains(FIRST_NUMBER, "FAKE not authorised for this number");
    }

    @Test
    void shouldStartEveryBillingNumberAtTheSharedMark_fromAnEarlierVersion() throws Exception {
        Files.writeString(inbox.resolve(CHECKPOINT), "60");
        mailboxes.get(FIRST_NUMBER).holds(70, 50);
        mailboxes.get(SECOND_NUMBER).holds(80, 55);

        openAndDownloadAll();

        assertThat(inboxFiles()).containsExactly("FAKE70.txt", "FAKE80.txt");
        assertThat(Files.readAllLines(inbox.resolve(CHECKPOINT)))
                .containsExactlyInAnyOrder(FIRST_NUMBER + "=70", SECOND_NUMBER + "=80");
    }

    @Test
    void shouldFetchNothingTwice_whenTwoWindowsAskForTheNextFileTogether() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(3, 2, 1);
        open();

        Callable<Page> window = this::next;

        try (var windows = Executors.newFixedThreadPool(2)) {
            for (Future<Page> page : windows.invokeAll(Collections.nCopies(3, window))) {
                assertThat(page.get().errors()).isEmpty();
            }
        }

        assertThat(inboxFiles()).containsExactly("FAKE1.txt", "FAKE2.txt", "FAKE3.txt");
        verify(mailboxes.get(FIRST_NUMBER).delegate, times(3)).download(any());
    }

    @Test
    void shouldSayThatTheListIsGone_whenTheSessionHasEnded() throws Exception {
        assertThat(next().errors()).singleElement().asString().startsWith("This download has ended.");
    }

    @Test
    void shouldSayThatTheBillingNumberIsMissing_whenNoneIsConfigured() throws Exception {
        CarlosProperties.getInstance().remove("mcedt.service.id");
        CarlosProperties.getInstance().remove("mcedt.service.designated.ids");

        assertThat(open().errors()).singleElement().asString().endsWith("MCEDT service ID is missing");
    }

    @Test
    void shouldOfferAFileAgain_whenTheMinistrySentNoContentForIt() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(2, 1).withoutContent(1);

        open();
        Page page = next();

        assertThat(page.errors()).singleElement().asString().contains("FAKE1.txt");
        assertThat(page.next()).isNull();
        assertThat(page).extracting(Page::saved, Page::listed).containsExactly(0, 2);
        assertThat(next().errors()).as("the file is not asked for again").hasSameSizeAs(page.errors());
        assertThat(inboxFiles()).isEmpty();

        mailboxes.get(FIRST_NUMBER).withoutContent(0);
        openAndDownloadAll();
        assertThat(inboxFiles()).containsExactly("FAKE1.txt", "FAKE2.txt");
    }

    @Test
    void shouldFetchOnlyTheSecondFileAgain_whenItFailedAfterTheFirst() throws Exception {
        Mailbox mailbox = mailboxes.get(FIRST_NUMBER).holds(2, 1).withoutContent(2);

        Page failed = openAndDownloadAll();

        assertThat(failed.errors()).singleElement().asString().contains("FAKE2.txt");
        assertThat(failed).extracting(Page::saved, Page::listed).containsExactly(1, 2);
        assertThat(inboxFiles()).containsExactly("FAKE1.txt");
        assertThat(Files.readAllLines(inbox.resolve(CHECKPOINT))).containsExactly(FIRST_NUMBER + "=1");

        mailbox.withoutContent(0);
        assertThat(open().next()).isEqualTo(BigInteger.TWO);
        Page last = next();

        assertThat(last.errors()).isEmpty();
        assertThat(last).extracting(Page::saved, Page::listed).containsExactly(1, 1);
        assertThat(inboxFiles()).containsExactly("FAKE1.txt", "FAKE2.txt");
        assertThat(Files.readAllLines(inbox.resolve(CHECKPOINT))).containsExactly(FIRST_NUMBER + "=2");
        verify(mailbox.delegate).download(List.of(BigInteger.ONE));
    }

    /** Ministry names have a month but no year, so a name can come back. */
    @Test
    void shouldKeepEveryFile_whenTheMinistryUsesANameAgain() throws Exception {
        Files.writeString(inbox.resolve("PL999999.001"), "FAKE report of last year");
        mailboxes.get(FIRST_NUMBER).holds(201, 200).named("PL999999.001");

        Page last = openAndDownloadAll();

        assertThat(inbox.resolve("PL999999.001")).hasContent("FAKE report of last year");
        assertThat(inbox.resolve("PL999999.001-2")).hasContent("FAKE content of 200");
        assertThat(inbox.resolve("PL999999.001-3")).hasContent("FAKE content of 201");
        assertThat(last.errors()).isEmpty();
        assertThat(last.messages()).hasSize(2).allSatisfy(message -> assertThat(message).contains("PL999999.001"));
        assertThat(last.messages().get(0)).contains("PL999999.001-2");
        assertThat(last.messages().get(1)).contains("PL999999.001-3");

        assertThat(openAndDownloadAll().messages()).isEmpty();
    }

    /** What one answer has on its page, the file that the page asks for next, and how many of the listed files are saved. */
    private record Page(List<String> errors, List<String> messages, BigInteger next, int saved, int listed) { }

    private Page openAndDownloadAll() throws Exception {
        Page page = open();
        for (int step = 0; page.next() != null; step++) {
            assertThat(step).as("steps of one automatic download").isLessThan(20);
            page = next();
        }
        return page;
    }

    private Page open() throws Exception {
        return ask(AutomaticDownloadController::start);
    }

    private Page next() throws Exception {
        return ask(AutomaticDownloadController::fetchNext);
    }

    private interface Handler {
        String answer(AutomaticDownloadController controller, HttpServletRequest request, Model model,
                PageMessages messages);
    }

    private Page ask(Handler handler) throws Exception {
        var request = new MockHttpServletRequest();
        request.setSession(session);
        var model = new ExtendedModelMap();
        var factory = mock(DelegateFactory.class);
        when(factory.getEDTDelegateInstance(anyString()))
                .thenAnswer(call -> mailboxes.get(call.<String>getArgument(0)).delegate);
        PageMessages messages = PageRequests.messages();
        assertThat(handler.answer(new AutomaticDownloadController(factory), request, model, messages))
                .isEqualTo("mcedt/mailbox/autoDownload");
        assertThat(model.get("page")).isInstanceOf(AutomaticDownloadViewModel.class);
        var download = (AutomaticDownload) session.getAttribute("mcedtAutomaticDownload");
        return new Page(messages.errors(), messages.notes(),
                download == null || download.getCurrent() == null ? null : download.getCurrent().id(),
                download == null ? 0 : download.getFetched(), download == null ? 0 : download.getFiles().size());
    }

    private List<String> inboxFiles() throws Exception {
        try (var files = Files.list(inbox)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> !name.equals(CHECKPOINT))
                    .sorted().toList();
        }
    }

    private void configure(String key, String value) {
        savedSettings.put(key, CarlosProperties.getInstance().put(key, value));
    }

    /** The files the ministry holds for one billing number, two to a page as the service pages its list. */
    private static final class Mailbox {
        private static final int PAGE_SIZE = 2;
        private final EDTDelegate delegate = mock(EDTDelegate.class);
        private final List<Integer> files = new ArrayList<>();
        private int failingPage;
        private int fileWithoutContent;
        private String refusal;
        private String name = "FAKE%d.txt";

        Mailbox() throws Exception {
            when(delegate.getTypeList()).thenReturn(new TypeListResult());
            when(delegate.list(any(), eq(ResourceStatus.DOWNLOADABLE), any()))
                    .thenAnswer(call -> list(call.<BigInteger>getArgument(2)));
            when(delegate.download(any())).thenAnswer(call -> download(call.<List<BigInteger>>getArgument(0)));
        }

        Mailbox holds(Integer... ids) {
            files.addAll(List.of(ids));
            return this;
        }

        Mailbox failsOnPage(int page) {
            failingPage = page;
            return this;
        }

        Mailbox withoutContent(int id) {
            fileWithoutContent = id;
            return this;
        }

        void named(String onlyName) {
            name = onlyName;
        }

        void refuses(String reason) {
            refusal = reason;
        }

        private Detail refused() {
            var result = new CommonResult();
            result.setCode("EEDTS0056");
            result.setMsg(refusal);
            var row = new DetailData();
            row.setResult(result);
            var reply = new Detail();
            reply.getData().add(row);
            return reply;
        }

        private Detail list(BigInteger requested) {
            int page = requested == null ? 1 : requested.intValueExact();
            if (page == failingPage) {
                throw new IllegalStateException("FAKE service failure");
            }
            if (refusal != null) {
                return refused();
            }
            var reply = new Detail();
            reply.setResultSize(BigInteger.valueOf((files.size() + PAGE_SIZE - 1) / PAGE_SIZE));
            files.stream().skip((page - 1L) * PAGE_SIZE).limit(PAGE_SIZE).forEach(id -> {
                var row = new DetailData();
                row.setResourceID(BigInteger.valueOf(id));
                row.setResourceType("ER");
                row.setDescription(name.formatted(id));
                row.setStatus(ResourceStatus.DOWNLOADABLE);
                reply.getData().add(row);
            });
            return reply;
        }

        private DownloadResult download(List<BigInteger> ids) {
            var reply = new DownloadResult();
            for (BigInteger id : ids) {
                if (id.intValueExact() == fileWithoutContent) {
                    continue;
                }
                var file = new DownloadData();
                file.setResourceID(id);
                file.setDescription(name.formatted(id));
                file.setContent(("FAKE content of " + id).getBytes(StandardCharsets.UTF_8));
                reply.getData().add(file);
            }
            return reply;
        }
    }
}
