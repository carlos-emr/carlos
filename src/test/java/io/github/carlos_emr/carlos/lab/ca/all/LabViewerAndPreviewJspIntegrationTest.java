/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import java.nio.file.Path;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static java.util.stream.Collectors.joining;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Renders stored lab reports in the full viewer and in the preview of the classic inbox: what one shows
 * of a report, the other must show too.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("lab")
class LabViewerAndPreviewJspIntegrationTest {
    @TempDir
    static Path directory;
    private static LabReportPages pages;

    @BeforeAll
    static void startPages() throws Exception {
        pages = LabReportPages.start(directory);
    }

    @AfterAll
    static void stopPages() throws Exception {
        if (pages != null) {
            pages.close();
        }
    }

    private static final String PLAIN = "MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|20260310080000||ORU^R01|FAKE1|P|2.3\r"
            + "PID|1||9999999999||FAKE^PATIENT||19800102|F\r"
            + "OBR|1||FAKE1|CHEM^Synthetic panel|||20260310080000\r"
            + "OBX|1|NM|K^Potassium||6.9|mmol/L|3.5-5.0|HH|||F\r";

    @Test
    void shouldFindTheOwnComment_whenPractitionerNumberDiffersFromProviderNumber() throws Exception {
        int lab = pages.store("HL7", PLAIN);
        pages.route(lab, LabReportPages.PROVIDER, "54321", "FAKE call patient");
        pages.route(lab, "101", null, "FAKE colleague's comment");

        Document preview = pages.preview(lab);
        assertThat(preview.select("#V0commentLabel" + lab + LabReportPages.PROVIDER).eachText()).containsExactly("comment:");
        assertThat(preview.select("#V0commentText" + lab + LabReportPages.PROVIDER).eachText())
                .containsExactly("FAKE call patient");
        assertThat(preview.select("#V0commentText" + lab + "101").eachText()).containsExactly("FAKE colleague's comment");
    }

    /** The server saves a comment under the signed-in provider, whichever provider's list was opened. */
    @Test
    void shouldLookForTheSignedInProvidersComment_whenAnotherProvidersListIsOpen() throws Exception {
        int lab = pages.store("HL7", PLAIN);

        String script = pages.preview(lab, "101").select("script").stream()
                .flatMap(element -> element.dataNodes().stream()).map(DataNode::getWholeData).collect(joining());
        assertThat(script.contains("labCommentProviderNo = '" + LabReportPages.PROVIDER + "';")).isTrue();
    }

    @Test
    void shouldShowTheSameResult_inViewerAndPreview() throws Exception {
        int lab = pages.store("HL7", PLAIN);

        assertThat(pages.viewer(lab).text()).contains("Potassium", "6.9");
        assertThat(pages.preview(lab).text()).contains("Potassium", "6.9");
    }
}
