/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.AutomaticUpload.State;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.apache.commons.lang3.SerializationUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Drives the automatic upload the way its page does: open it, then ask for one step after the other until the page
 * asks for none. The Ministry's service is a stand-in, the folders are real.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@Tag("mcedt")
class AutomaticUploadControllerUnitTest extends CarlosUnitTestBase {

    private static final String ACCEPTED = "IEDTS0001";
    private static final String REFUSED = "EEDTS0056";
    private static final BigInteger FIRST_ID = BigInteger.valueOf(71);
    private static final BigInteger SECOND_ID = BigInteger.valueOf(72);

    @TempDir
    Path folder;

    private final CarlosProperties settings = mock(CarlosProperties.class);
    private final EDTDelegate service = mock(EDTDelegate.class);
    private final DelegateFactory factory = mock(DelegateFactory.class);
    private final AutomaticUploadController controller = new AutomaticUploadController(factory);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    /** What the uploads said the type of each file is, in the order in which they came. */
    private final List<String> types = new ArrayList<>();
    private MockedStatic<CarlosProperties> properties;
    private PageMessages messages;
    private Path outbox;
    private Path sent;

    @BeforeEach
    void configure() throws Exception {
        createAndRegisterMock(UserPropertyDAO.class);
        outbox = Files.createDirectory(folder.resolve("outbox"));
        sent = Files.createDirectory(folder.resolve("sent"));
        when(settings.getProperty("ONEDT_OUTBOX", "")).thenReturn(outbox.toString());
        when(settings.getProperty("ONEDT_SENT", "")).thenReturn(sent.toString());
        when(settings.getProperty("HOME_DIR", "")).thenReturn(Files.createDirectory(folder.resolve("home")).toString());
        properties = mockStatic(CarlosProperties.class);
        properties.when(CarlosProperties::getInstance).thenReturn(settings);
        when(factory.getEDTDelegateInstance(any())).thenReturn(service);
        file("HA123456.001", 1);
        file("OBECE123.TXT", 2);
        when(service.upload(anyList())).thenAnswer(call -> {
            UploadData upload = call.<List<UploadData>>getArgument(0).getFirst();
            types.add(upload.getResourceType());
            return answer(types.size() == 1 ? FIRST_ID : SECOND_ID, ACCEPTED);
        });
        when(service.submit(anyList()))
                .thenAnswer(call -> answer(call.<List<BigInteger>>getArgument(0).getFirst(), ACCEPTED));
    }

    @AfterEach
    void restore() {
        properties.close();
    }

    @Test
    void shouldMoveEachFileToTheSentFiles_whenTheMinistryHasIt() throws Exception {
        start();
        upload();

        assertThat(submit()).containsExactly(State.SUBMITTED, State.WAITING);
        // Whoever leaves the page here must not send the first file again the next time.
        assertThat(names(outbox)).containsExactly("OBECE123.TXT");

        upload();
        assertThat(submit()).containsExactly(State.SUBMITTED, State.SUBMITTED);

        assertThat(run().isFinished()).isTrue();
        assertThat(names(outbox)).isEmpty();
        assertThat(names(sent)).containsExactly("HA123456.001", "OBECE123.TXT");
        assertThat(types).containsExactly("CL", "OB");
        assertThat(messages.errors()).isEmpty();
    }

    @Test
    void shouldKeepTheSentFileOfLastYear_whenAClaimFileHasItsName() throws Exception {
        Files.writeString(sent.resolve("HA123456.001"), "FAKE claim of last year");
        Files.setLastModifiedTime(sent.resolve("HA123456.001"), FileTime.from(Instant.parse("2025-06-15T16:00:00Z")));
        start();
        upload();
        submit();

        assertThat(sent.resolve("HA123456.001")).hasContent("FAKE HA123456.001");
        assertThat(sent.resolve("HA123456-2025-06-15.001")).hasContent("FAKE claim of last year");
    }

    @Test
    void shouldGoOnWithTheNextFile_whenTheMinistryRefusesOne() throws Exception {
        doReturn(answer(null, REFUSED)).when(service).upload(anyList());
        start();

        assertThat(upload()).containsExactly(State.NOT_UPLOADED, State.WAITING);
        assertThat(upload()).containsExactly(State.NOT_UPLOADED, State.NOT_UPLOADED);

        assertThat(run().getCurrent()).isNull();
        assertThat(run().getFiles().getFirst().getAnswer()).isEqualTo("Synthetic answer");
        assertThat(names(outbox)).hasSize(2);
        verify(service, never()).submit(anyList());
    }

    @Test
    void shouldCallAFileSent_onlyWhenTheMinistryAcceptsItsSubmission() throws Exception {
        doReturn(answer(FIRST_ID, REFUSED)).doReturn(answer(SECOND_ID, ACCEPTED)).when(service).submit(anyList());
        start();
        upload();

        assertThat(submit()).containsExactly(State.NOT_SUBMITTED, State.WAITING);
        assertThat(run().getFiles().getFirst().getAnswer()).isEqualTo("Synthetic answer");

        assertThat(upload()).containsExactly(State.NOT_SUBMITTED, State.UPLOADED);
        assertThat(names(sent)).as("an upload alone hands nothing in").isEmpty();
        assertThat(submit()).containsExactly(State.NOT_SUBMITTED, State.SUBMITTED);

        assertThat(names(outbox)).containsExactly("HA123456.001");
        assertThat(names(sent)).containsExactly("OBECE123.TXT");
    }

    @ParameterizedTest
    @ValueSource(strings = {"none", "empty", "two", "nullEntry", "otherResource", "noResult"})
    void shouldEndWithTheFileInTheOutbox_whenItsSubmissionIsNotConfirmed(String receipt) throws Exception {
        ResourceResult reply = answer(FIRST_ID, ACCEPTED);
        switch (receipt) {
            case "none" -> reply = null;
            case "empty" -> reply.getResponse().clear();
            case "two" -> reply.getResponse().addAll(answer(FIRST_ID, ACCEPTED).getResponse());
            case "nullEntry" -> reply.getResponse().set(0, null);
            case "otherResource" -> reply = answer(SECOND_ID, ACCEPTED);
            default -> reply.getResponse().getFirst().setResult(null);
        }
        doReturn(reply).when(service).submit(anyList());
        start();
        upload();

        assertThat(submit()).containsExactly(State.UPLOADED, State.WAITING);

        verify(service).submit(List.of(FIRST_ID));
        assertThat(messages.errors()).hasSize(1);
        assertThat(run().getCurrent()).as("the page asks for no further step").isNull();
        assertThat(names(outbox)).containsExactly("HA123456.001", "OBECE123.TXT");
        assertThat(names(sent)).isEmpty();
    }

    @Test
    void shouldNotSayThatTheOutboxIsClear_whenTheLastFileCannotBeMoved() throws Exception {
        Files.delete(outbox.resolve("OBECE123.TXT"));
        doAnswer(_ -> {
            Files.delete(outbox.resolve("HA123456.001"));
            return answer(FIRST_ID, ACCEPTED);
        }).when(service).submit(anyList());
        start();
        upload();

        assertThat(submit()).containsExactly(State.SUBMITTED);

        assertThat(messages.errors()).singleElement().asString().startsWith("HA123456.001 was sent,")
                .endsWith("Do not send it again.");
        assertThat(run().getCurrent()).isNull();
        assertThat(run().isFinished()).isFalse();
    }

    @Test
    void shouldShowTheResultsAndEnd_whenTheMinistryCannotBeAsked() throws Exception {
        start();
        upload();
        submit();
        doThrow(new IllegalStateException("Synthetic failure")).when(service).upload(anyList());

        assertThat(upload()).containsExactly(State.SUBMITTED, State.WAITING);

        assertThat(messages.errors()).singleElement().asString()
                .contains("An unexpected error occurred.").doesNotContain("Synthetic failure");
        assertThat(run().getCurrent()).as("the page asks for no further step").isNull();
        assertThat(run().isFinished()).isFalse();
    }

    @Test
    void shouldSendNothingTwice_whenAStepIsAskedForAgain() throws Exception {
        start();
        upload();
        upload();
        verify(service).upload(anyList());
        submit();
        submit();
        verify(service).submit(anyList());

        controller.show(request, new ExtendedModelMap(), PageRequests.messages());

        verify(service, times(1)).upload(anyList());
        assertThat(states()).containsExactly(State.SUBMITTED, State.WAITING);
    }

    @Test
    void shouldGoOn_afterTheSessionWasPassivated() throws Exception {
        start();
        upload();
        request.getSession().setAttribute("mcedtAutomaticUpload", SerializationUtils.clone(run()));

        assertThat(submit()).containsExactly(State.SUBMITTED, State.WAITING);
    }

    @Test
    void shouldKeepSayingThatAFileMayBeMissing_whenTheOutboxIsNotComplete() throws Exception {
        ActionUtils.setOutboxTimestamp(Date.from(Instant.now().minus(1, ChronoUnit.HOURS)));
        when(settings.getProperty("HOME_DIR", "")).thenReturn("");
        start();
        assertThat(messages.errors()).hasSize(1);

        upload();

        assertThat(messages.errors()).hasSize(1);
        assertThat(states()).containsExactly(State.UPLOADED, State.WAITING);
    }

    @Test
    void shouldShowAnEmptyPage_whenNoUploadWasStarted() throws Exception {
        assertThat(controller.uploadNext(request, new ExtendedModelMap(), PageRequests.messages()))
                .isEqualTo("mcedt/mailbox/autoUpload");
        assertThat(controller.submitUploaded(request, new ExtendedModelMap(), PageRequests.messages()))
                .isEqualTo("mcedt/mailbox/autoUpload");

        verify(service, never()).upload(anyList());
        verify(service, never()).submit(anyList());
    }

    private void file(String name, long day) throws Exception {
        Path file = Files.writeString(outbox.resolve(name), "FAKE " + name);
        Files.setLastModifiedTime(file, FileTime.fromMillis(day * 86_400_000));
    }

    private void start() {
        messages = PageRequests.messages();
        var model = new ExtendedModelMap();
        assertThat(controller.start(request, model, messages)).isEqualTo("mcedt/mailbox/autoUpload");
        assertThat(model.get("page")).isInstanceOf(AutomaticUploadViewModel.class);
    }

    private List<State> upload() {
        messages = PageRequests.messages();
        controller.uploadNext(request, new ExtendedModelMap(), messages);
        return states();
    }

    private List<State> submit() {
        messages = PageRequests.messages();
        controller.submitUploaded(request, new ExtendedModelMap(), messages);
        return states();
    }

    private AutomaticUpload run() {
        return (AutomaticUpload) request.getSession().getAttribute("mcedtAutomaticUpload");
    }

    private List<State> states() {
        return run().getFiles().stream().map(AutomaticUpload.Entry::getState).toList();
    }

    private static List<String> names(Path directory) throws Exception {
        try (var files = Files.list(directory)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> !name.startsWith(".")).sorted().toList();
        }
    }

    private static ResourceResult answer(BigInteger id, String code) {
        CommonResult result = new CommonResult();
        result.setCode(code);
        result.setMsg("Synthetic answer");
        ResponseResult answer = new ResponseResult();
        answer.setResourceID(id);
        answer.setResult(result);
        ResourceResult reply = new ResourceResult();
        reply.getResponse().add(answer);
        return reply;
    }
}
