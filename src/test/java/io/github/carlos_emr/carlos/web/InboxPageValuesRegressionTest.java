/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Source checks for the shared inbox popup helpers ({@code oscarMDSIndex.js} and
 * {@code documentsInQueues.js}).
 *
 * @since 2026-10-14
 */
@DisplayName("Inbox result list values")
@Tag("unit")
@Tag("lab")
class InboxPageValuesRegressionTest {

    private static final Path INDEX_JS = Path.of("src", "main", "webapp", "share", "javascript", "oscarMDSIndex.js");
    private static final Path QUEUES_JS = Path.of("src", "main", "webapp", "js", "mds", "documentsInQueues.js");

    @Test
    @DisplayName("should open a report URL without encoding its escapes a second time")
    void shouldOpenReportUrl_withoutReEncoding() throws IOException {
        String js = Files.readString(INDEX_JS, StandardCharsets.UTF_8);

        // this.href already holds %27 and %25; encodeURI turned them into %2527 and %2525.
        assertThat(js)
                .doesNotContain("window.open(encodeURI(page)")
                .contains("window.open(normalizeReportUrl(page), \"labreport\", windowprops)")
                .contains("new URL(page, document.baseURI).href");
    }

    @Test
    @DisplayName("should open the consultation popup with a defined window name")
    void shouldOpenConsultationPopup_withDefinedWindowName() throws IOException {
        // The consult link now has a real href: if popupConsultation throws, the browser follows the link
        // in place. msgConsReq was never defined, so it always threw.
        for (Path file : new Path[] {INDEX_JS, QUEUES_JS}) {
            assertThat(Files.readString(file, StandardCharsets.UTF_8)).as(file.toString())
                    .doesNotContain("window.open(page, msgConsReq")
                    .contains("window.open(page, 'consultationRequest', windowprops)");
        }
    }
}
