/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.messenger;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the "11 gated JSPs return 404 when hit directly" promise of the
 * messenger JSP-gating PR. The only way a relocated JSP could become publicly
 * reachable again is if a page address showed a {@code /messenger/*.jsp} file
 * outside {@code /WEB-INF/jsp/}. This test reads the table of the page addresses
 * and asserts that none does.
 *
 * @since 2026-04-13
 */
@DisplayName("Messenger routes")
@Tag("unit")
@Tag("fast")
@Tag("messenger")
class MessengerRoutesTest {

    /** The files that all page addresses show; {@code msgSearchDemo.jsp} belongs to a demographic address. */
    private static final List<String> SHOWN = PageRoutes.all().stream().flatMap(route -> route.pages().stream()).toList();

    @Test
    @DisplayName("should show no messenger JSP outside /WEB-INF/jsp/")
    void shouldForbidPublicMessengerJsp_forEveryAddress() throws IOException {
        assertThat(SHOWN)
                .as("a messenger page outside /WEB-INF/jsp/ could be opened without the check of its address")
                .noneMatch(page -> page.startsWith("/messenger/"));
        try (Stream<Path> published = Files.walk(Path.of("src/main/webapp/messenger"))) {
            assertThat(published.map(Path::toString)).isNotEmpty().noneMatch(file -> file.endsWith(".jsp"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"CreateMessage.jsp", "DisplayMessages.jsp", "ViewMessage.jsp", "SentMessage.jsp",
            "ViewAttachment.jsp", "generatePreviewPDF.jsp", "DisplayDemographicMessages.jsp", "msgSearchDemo.jsp",
            "MessengerAdmin.jsp", "SelectItems.jsp"})
    @DisplayName("should keep every gated messenger JSP under /WEB-INF/jsp/")
    void shouldKeepMessengerJsp_behindWebInf(String jsp) {
        assertThat(SHOWN.stream().filter(page -> page.endsWith("/" + jsp)))
                .as("the addresses that show %s", jsp)
                .isNotEmpty()
                .allMatch(page -> page.startsWith("/WEB-INF/jsp/"))
                .allSatisfy(page -> assertThat(Path.of("src/main/webapp", page)).isRegularFile());
    }
}
