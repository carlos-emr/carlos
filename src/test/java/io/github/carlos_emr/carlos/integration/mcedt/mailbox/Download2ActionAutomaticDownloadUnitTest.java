/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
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
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtConstants;
import io.github.carlos_emr.carlos.integration.mcedt.McedtSecurity;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

/**
 * Drives the automatic MCEDT download the way its page does: open it, then post the file the page
 * names until it names none. The ministry service is a stand-in; the inbox is a real folder.
 */
@DisplayName("MCEDT automatic download")
@Tag("unit")
@Tag("mcedt")
class Download2ActionAutomaticDownloadUnitTest extends CarlosUnitTestBase {
    private static final String FIRST_NUMBER = "111111";
    private static final String SECOND_NUMBER = "222222";
    private static final String CHECKPOINT = ".LastDownloadedID";

    @TempDir
    Path inbox;
    private final Map<String, Object> savedSettings = new HashMap<>();
    private final Map<String, Mailbox> mailboxes = new HashMap<>();
    private final Properties texts = new Properties();
    private MockHttpSession session;

    @BeforeEach
    void configureTwoBillingNumbers() throws Exception {
        createAndRegisterMock(UserPropertyDAO.class);
        configure("ONEDT_INBOX", inbox.toString());
        configure("mcedt.last.downloadedID.file", CHECKPOINT);
        configure("mcedt.service.id", FIRST_NUMBER);
        configure("mcedt.service.designated.ids", SECOND_NUMBER);
        try (var bundle = getClass().getResourceAsStream("/MessageResources_mcedt.properties")) {
            texts.load(bundle);
        }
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
    void shouldCountOnlyThisRun_whenDownloadingNewFilesInTheSameSession() throws Exception {
        assertThat(openAndDownloadAll().saved()).isNull();
        mailboxes.get(FIRST_NUMBER).holds(1);
        assertThat(openAndDownloadAll().saved()).isEqualTo(1L);

        mailboxes.get(FIRST_NUMBER).holds(3, 2);
        Page first = post(open().next());
        assertThat(first.next()).isEqualTo("3");
        assertThat(first.saved()).isNull();
        Page last = post(first.next());
        assertThat(last.saved()).isEqualTo(2L);
        assertThat(last.remaining()).isZero();
        assertThat(last.next()).isNull();
        assertThat(inboxFiles()).containsExactly("FAKE1.txt", "FAKE2.txt", "FAKE3.txt");
        assertThat(openAndDownloadAll().saved()).isNull();
    }

    @Test
    void shouldReportSavedAndOutstandingFiles_whenTheSecondDownloadFailsThenIsRetried() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(2, 1).withoutContent(2);

        Page failed = openAndDownloadAll();

        assertThat(failed.errors()).isNotEmpty();
        assertThat(failed.saved()).isEqualTo(1L);
        assertThat(failed.remaining()).isEqualTo(1L);
        assertThat(inboxFiles()).containsExactly("FAKE1.txt");
        assertThat(Files.readAllLines(inbox.resolve(CHECKPOINT))).containsExactly(FIRST_NUMBER + "=1");

        mailboxes.get(FIRST_NUMBER).withoutContent(0);
        Page retry = open();
        assertThat(retry.next()).isEqualTo("2");
        Page last = post(retry.next());
        assertThat(last.errors()).isEmpty();
        assertThat(last.saved()).isEqualTo(1L);
        assertThat(last.remaining()).isZero();
        assertThat(inboxFiles()).containsExactly("FAKE1.txt", "FAKE2.txt");
        assertThat(Files.readAllLines(inbox.resolve(CHECKPOINT))).containsExactly(FIRST_NUMBER + "=2");
    }

    @Test
    void shouldCountTheFileButKeepTheError_whenItsCheckpointCannotBeWritten() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(2, 1);
        Page first = open();
        Files.createDirectory(inbox.resolve(CHECKPOINT));

        Page failed = post(first.next());

        assertThat(failed.errors()).isNotEmpty();
        assertThat(failed.next()).isNull();
        assertThat(failed.saved()).isEqualTo(1L);
        assertThat(failed.remaining()).isEqualTo(1L);
        assertThat(inboxFiles()).containsExactly("FAKE1.txt");
    }

    @Test
    void shouldOfferMissedFilesLater_whenOneBillingNumbersListFailed() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(100);
        mailboxes.get(SECOND_NUMBER).holds(50).failsOnPage(1);

        Page last = openAndDownloadAll();

        assertThat(inboxFiles()).containsExactly("FAKE100.txt");
        assertThat(last.saved()).isEqualTo(1L);
        // The page of each step is replaced at once by the next, so the last one still has to say it.
        assertThat(last.errors()).singleElement().asString().contains(SECOND_NUMBER, "FAKE service failure");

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
    void shouldRejectMultipleIdsBeforeSaving_whenAnAutomaticStepPostsSeveralFiles() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(3, 2, 1);
        post(open().next());

        Page failed = submit(Map.of("method", "download", "resourceId", "2"),
                action -> ((MockHttpServletRequest) action.request).addParameter("resourceId", "3"));

        assertThat(failed.errors()).containsExactly(texts.getProperty("resourceAction.download.listEnded"));
        assertThat(failed.next()).isNull();
        assertThat(failed.saved()).isEqualTo(1L);
        assertThat(failed.remaining()).isEqualTo(2L);
        assertThat(inboxFiles()).containsExactly("FAKE1.txt");
        assertThat(Files.readAllLines(inbox.resolve(CHECKPOINT))).containsExactly(FIRST_NUMBER + "=1");
        assertThat(openAndDownloadAll().saved()).isEqualTo(2L);
    }

    @Test
    void shouldSaveOnlyTheRequestedFile_whenTheReplyIncludesAnUnexpectedDocument() throws Exception {
        Mailbox mailbox = mailboxes.get(FIRST_NUMBER).holds(1);
        when(mailbox.delegate.download(List.of(BigInteger.ONE)))
                .thenReturn(mailbox.download(List.of(BigInteger.TWO, BigInteger.ONE)));

        Page last = openAndDownloadAll();

        assertThat(last.saved()).isEqualTo(1L);
        assertThat(inboxFiles()).containsExactly("FAKE1.txt");
        assertThat(Files.readAllLines(inbox.resolve(CHECKPOINT))).containsExactly(FIRST_NUMBER + "=1");
    }

    @Test
    void shouldAllowMultipleIds_whenTheUserSelectsSeveralFilesManually() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(2, 1);

        Page last = submit(Map.of("method", "userDownload", "resourceId", "1"),
                action -> ((MockHttpServletRequest) action.request).addParameter("resourceId", "2"));

        assertThat(last.errors()).isEmpty();
        assertThat(last.saved()).isNull();
        assertThat(inboxFiles()).containsExactly("FAKE1.txt", "FAKE2.txt");
    }

    @Test
    void shouldStillDownloadTheNextFile_whenAPageIsSentTwice() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(3, 2, 1);
        open();
        post("1");

        Page repeated = post("1");
        assertThat(repeated.next()).isEqualTo("2");
        Page second = post(repeated.next());
        assertThat(second.next()).isEqualTo("3");
        Page last = post(second.next());
        assertThat(last.saved()).isEqualTo(3L);

        assertThat(inboxFiles()).containsExactly("FAKE1.txt", "FAKE2.txt", "FAKE3.txt");
    }

    @Test
    void shouldOfferAFileAgain_whenTheMinistrySentNoContentForIt() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(2, 1).withoutContent(1);

        Page page = open();
        page = post(page.next());

        assertThat(page.errors()).isNotEmpty();
        assertThat(page.next()).isNull();
        assertThat(page.saved()).isZero();
        assertThat(page.remaining()).isEqualTo(2L);

        mailboxes.get(FIRST_NUMBER).withoutContent(0);
        openAndDownloadAll();
        assertThat(inboxFiles()).containsExactly("FAKE1.txt", "FAKE2.txt");
    }

    @Test
    void shouldAskTheMinistry_whenAnotherPageListedFilesEarlierInTheSession() throws Exception {
        session.setAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST, new Detail());
        mailboxes.get(FIRST_NUMBER).holds(1);

        openAndDownloadAll();

        assertThat(inboxFiles()).containsExactly("FAKE1.txt");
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

    @Test
    void shouldKeepTheInboxFile_whenAChosenFileHasItsName() throws Exception {
        Files.writeString(inbox.resolve("PL999999.001"), "FAKE report of last year");
        mailboxes.get(FIRST_NUMBER).holds(200).named("PL999999.001");
        Map<String, String> chosen = Map.of("method", "userDownload", "resourceId", "200");

        Page first = submit(chosen);
        // The same file again is no other file: it keeps the name it was given.
        submit(chosen);

        assertThat(first.errors()).isEmpty();
        assertThat(String.join("\n", first.messages())).contains("PL999999.001-2");
        assertThat(inboxFiles()).containsExactly("PL999999.001", "PL999999.001-2");
        assertThat(inbox.resolve("PL999999.001")).hasContent("FAKE report of last year");
        assertThat(inbox.resolve("PL999999.001-2")).hasContent("FAKE content of 200");
    }

    @Test
    void shouldIgnoreResourceTypeFilter_whenFetchingFilesForAutomaticDownload() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(10);

        submit(Map.of(), action -> action.setResourceType("ER"));

        org.mockito.Mockito.verify(mailboxes.get(FIRST_NUMBER).delegate)
                .list(org.mockito.ArgumentMatchers.isNull(), eq(ResourceStatus.DOWNLOADABLE), eq(BigInteger.ONE));
    }

    @Test
    void shouldSkipDownloadDataWithNullContent_duringUserDownload() throws Exception {
        mailboxes.get(FIRST_NUMBER).holds(300).withNullContent(300);

        Page page = submit(Map.of("method", "userDownload", "resourceId", "300"));

        assertThat(page.errors()).isEmpty();
        assertThat(inboxFiles()).isEmpty();
    }

    /** What one answer of the action put on the page, and the file the page will ask for next. */
    private record Page(List<String> errors, List<String> messages, String next, Long saved, Long remaining) { }

    private Page openAndDownloadAll() throws Exception {
        Page page = open();
        for (int step = 0; page.next() != null; step++) {
            assertThat(step).as("steps of one automatic download").isLessThan(20);
            page = post(page.next());
        }
        return page;
    }

    private Page open() throws Exception {
        return submit(Map.of());
    }

    private Page post(String resourceId) throws Exception {
        return submit(Map.of("method", "download", "resourceId", resourceId));
    }

    private Page submit(Map<String, String> parameters) throws Exception {
        return submit(parameters, action -> { });
    }

    private Page submit(Map<String, String> parameters, java.util.function.Consumer<Download2Action> configureAction)
            throws Exception {
        var request = new MockHttpServletRequest("POST", "/mcedt/kaiautodl");
        request.setSession(session);
        parameters.forEach(request::setParameter);
        try (var servlet = mockStatic(ServletActionContext.class);
             var factory = mockStatic(DelegateFactory.class);
             var security = mockStatic(McedtSecurity.class)) {
            servlet.when(ServletActionContext::getRequest).thenReturn(request);
            factory.when(DelegateFactory::getEDTDelegateInstance).thenReturn(mailboxes.get(FIRST_NUMBER).delegate);
            factory.when(() -> DelegateFactory.getEDTDelegateInstance(anyString()))
                    .thenAnswer(call -> mailboxes.get(call.<String>getArgument(0)).delegate);
            var action = spy(new Download2Action());
            configureAction.accept(action);
            doAnswer(call -> texts.getProperty(call.getArgument(0))).when(action).getText(anyString());
            doAnswer(call -> new MessageFormat(texts.getProperty(call.getArgument(0)))
                    .format(call.<String[]>getArgument(1))).when(action).getText(anyString(), any(String[].class));
            action.execute();
            Object next = session.getAttribute("resourceID");
            return new Page(List.copyOf(action.getActionErrors()), List.copyOf(action.getActionMessages()),
                    next == null || BigInteger.ZERO.equals(next) ? null : next.toString(),
                    (Long) request.getAttribute("mcedtSavedCount"), (Long) request.getAttribute("mcedtRemainingCount"));
        }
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
        private int fileWithNullContent;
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

        Mailbox withNullContent(int id) {
            fileWithNullContent = id;
            return this;
        }

        void named(String onlyName) {
            name = onlyName;
        }

        void refuses(String reason) {
            refusal = reason;
        }

        private Detail list(BigInteger requested) {
            int page = requested == null ? 1 : requested.intValueExact();
            if (page == failingPage) {
                throw new IllegalStateException("FAKE service failure");
            }
            var reply = new Detail();
            if (refusal != null) {
                var result = new CommonResult();
                result.setCode("EEDTS0056");
                result.setMsg(refusal);
                var row = new DetailData();
                row.setResult(result);
                reply.getData().add(row);
                return reply;
            }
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
                if (id.intValueExact() != fileWithNullContent) {
                    file.setContent(("FAKE content of " + id).getBytes(StandardCharsets.UTF_8));
                }
                reply.getData().add(file);
            }
            return reply;
        }
    }
}
