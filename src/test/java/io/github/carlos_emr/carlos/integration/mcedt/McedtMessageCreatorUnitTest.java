/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt;

import ca.ontario.health.edt.DownloadData;
import ca.ontario.health.edt.DownloadResult;
import ca.ontario.health.edt.ResourceResult;
import ca.ontario.health.edt.ResponseResult;
import java.math.BigInteger;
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
}
