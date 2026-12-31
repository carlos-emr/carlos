/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt;

import ca.ontario.health.ebs.EbsFault;
import ca.ontario.health.edt.DownloadData;
import ca.ontario.health.edt.DownloadResult;
import ca.ontario.health.edt.Faultexception;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResponseResult;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("mcedt")
class McedtMessageCreatorUnitTest {

    /** {@code messages.jsp} encodes a message and keeps its line breaks. */
    @Test
    void shouldGiveEachFileALineOfItsOwn_inTheAnswerOfTheMinistry() {
        var submitted = new ResourceResult();
        var downloaded = new DownloadResult();
        for (long id : new long[]{41, 42}) {
            var answer = new ResponseResult();
            answer.setResourceID(BigInteger.valueOf(id));
            submitted.getResponse().add(answer);
            var file = new DownloadData();
            file.setResourceID(BigInteger.valueOf(id));
            downloaded.getData().add(file);
        }

        assertThat(McedtMessageCreator.resourceResultToString(submitted)).hasLineCount(2).contains("41\n42");
        assertThat(McedtMessageCreator.downloadResultToString(downloaded)).hasLineCount(2).contains("41\n42");
    }

    /** The reasons of the failure on a page. The log lines go into {@code log}. */
    private static String shown(Exception failure, List<String> log) {
        PageMessages messages = PageRequests.messages();
        try (LogCapture capture = LogCapture.forLogger(McedtMessageCreator.class)) {
            McedtMessageCreator.addFailure(messages, "resourceAction.getResourceList.fault", failure);
            log.addAll(capture.messages());
        }
        return messages.errors().getFirst();
    }

    @Test
    void shouldShowOnlyAReference_whenTheFailureIsUnexpected() {
        var log = new ArrayList<String>();

        String shown = shown(new IllegalStateException("FAKE-host.internal:8443 refused the FAKE user"), log);

        assertThat(shown).startsWith("Unable to load resource list: An unexpected error occurred.")
                .doesNotContain("FAKE");
        assertThat(log).singleElement().asString().doesNotContain("FAKE")
                .contains("incident " + shown.substring(shown.lastIndexOf(' ') + 1));
    }

    @Test
    void shouldShowTheAnswerOfTheMinistry_whenItRefusesTheRequest() {
        var refusal = new EbsFault();
        refusal.setCode("EHCAU0023");
        refusal.setMessage("FAKE refusal");
        var log = new ArrayList<String>();

        assertThat(shown(new Faultexception("FAKE envelope", refusal), log))
                .isEqualTo("Unable to load resource list: EHCAU0023 FAKE refusal");
        assertThat(log).singleElement().asString().contains("EHCAU0023").doesNotContain("FAKE");
    }

    @Test
    void shouldShowOnlyAReference_whenTheRefusalSaysNothing() {
        var log = new ArrayList<String>();

        assertThat(shown(new Faultexception("FAKE envelope", (EbsFault) null), log)).contains("An unexpected error occurred.")
                .doesNotContain("FAKE", "null");
        assertThat(log).hasSize(1);
    }

    @Test
    void shouldShowTheNoticeAndLogNothing_whenItsTextSaysItAll() {
        var log = new ArrayList<String>();

        assertThat(shown(new McedtNoticeException("FAKE.001 is not in the outbox any more"), log))
                .isEqualTo("Unable to load resource list: FAKE.001 is not in the outbox any more");
        assertThat(log).isEmpty();
    }
}
