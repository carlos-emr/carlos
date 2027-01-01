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
package io.github.carlos_emr.carlos.prevention;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@Tag("fast")
@DisplayName("prevention/index.jsp patient lookups")
class PreventionIndexJspLookupsUnitTest {

    private static final Path INDEX_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prevention/web/PreventionIndexViewModelAssembler.java");

    @Test
    @DisplayName("should read every prevention type through the page's one per-request patient lookup")
    void shouldUsePageData_forEveryPreventionType() throws Exception {
        String source = Files.readString(INDEX_ASSEMBLER);

        assertThat(source)
                .contains("new PreventionPageData(loggedInInfo, demographicNo)")
                .contains("Demographic demo = pageData.getDemographic();")
                .contains("pageData.getPreventionData(prevName)")
                .contains("pageData.getPreventionData(prevType)")
                .contains("pdc.display(h, demo, alist.size(), hiddenTypes::contains)")
                .containsOnlyOnce("preventionManager.getHiddenItems()")
                .doesNotContain("preventionManager.getCustomPreventionItems(")
                .doesNotContain("preventionManager.hideItem(", "PreventionData.getPreventionKeyValues(",
                        "submissionManager.findByPreventionId(", "cvcMappingDao.findMultipleByOscarName(")
                .contains("pdc.getDisplay(setHash, demo)")
                .doesNotContain("PreventionData.getPreventionData(")
                .doesNotContain("PreventionData.getDemographicDateOfBirth(")
                .doesNotContain("pdc.display(loggedInInfo")
                .doesNotContain("demoData.getDemographic(");
    }
}
