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
package io.github.carlos_emr.carlos.waitinglist;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.waitinglist.pageUtil.WaitingListViewModel;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The link from a row of the waiting list to the Master Record stands in a script in an attribute. It carries nothing but
 * the number of the patient, and that is a number by its type, so nothing of it needs encoding. The page was the last one
 * that used the JSP taglib of the OWASP encoder (#5477).
 *
 * @since 2026-11-19
 */
@DisplayName("Waiting-list Master Record link encoding (#5477)")
@Tag("unit")
@Tag("waitinglist")
@Tag("security")
class WaitingListMasterRecordLinkEncodingUnitTest {

    private static final Path DISPLAY_WAITING_LIST_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/waitinglist/DisplayWaitingList.jsp");
    private static final Path DEPENDENCY_LOCK = Path.of("dependencies-lock.json");

    /** The EL that fills {@code demographic_no=} in the patient-name button's data attribute. */
    private static final Pattern LINK_EXPRESSION = Pattern.compile(
            "data-demographic-url=\"\\$\\{pageContext\\.request\\.contextPath\\}/demographic/DemographicEdit"
                    + "\\?demographic_no=\\$\\{carlos:forUriComponent\\(([^)]*)\\)\\}\"");

    @Test
    void shouldCarryTheNumberOfThePatient_whichIsANumberByItsType() throws Exception {
        String jsp = Files.readString(DISPLAY_WAITING_LIST_JSP, StandardCharsets.UTF_8);
        Matcher link = LINK_EXPRESSION.matcher(jsp);

        assertThat(link.results().map(found -> found.group(1))).containsExactly("waitingListBean.patient");
        assertThat(jsp).contains("var=\"waitingListBean\" items=\"${page.rows}\"")
                .doesNotContainPattern("(?i)\\bonclick\\s*=");
        assertThat(WaitingListViewModel.Row.class.getMethod("patient").getReturnType()).isEqualTo(int.class);
    }

    @Test
    @DisplayName("should not declare or call the OWASP encoder taglib on the waiting-list page")
    void shouldNotUseOwaspTaglib_onDisplayWaitingList() throws IOException {
        String jsp = Files.readString(DISPLAY_WAITING_LIST_JSP, StandardCharsets.UTF_8);

        assertThat(jsp).doesNotContain("owasp.encoder.jakarta")
                .doesNotContainPattern("\\be:for[A-Za-z]+\\s*\\(")
                .contains("<%@ taglib uri=\"carlos\" prefix=\"carlos\" %>");
    }

    @Test
    @DisplayName("should lock the OWASP encoder core without its JSP taglib jar")
    void shouldLockEncoderWithoutJspTaglib_inDependencyLock() throws IOException {
        String lock = Files.readString(DEPENDENCY_LOCK, StandardCharsets.UTF_8);

        assertThat(lock).as("the OWASP core encoder must remain locked and its JSP taglib must stay removed (#5477)")
                .contains("\"artifactId\" : \"encoder\",")
                .doesNotContain("encoder-jakarta-jsp");
    }
}
