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
package io.github.carlos_emr.carlos.billings.ca.on.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Keeps the service-code rows the Ontario bill entry page renders and fills in step with
 * {@link BillingOnConstants#FIELD_SERVICE_NUM}, the rows the server reads.
 *
 * <p>The page rendered twelve rows while the constant said ten, so the validator, the review
 * step and the form echo never read the last two, and codes typed or single-clicked into them
 * were dropped from the bill without a message (#7168).</p>
 */
@DisplayName("Ontario bill entry service-code rows")
@Tag("unit")
@Tag("billing")
class BillingOnServiceRowCountUnitTest {

    private static final Path BILL_ENTRY_PAGE =
            Path.of("src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingON.jsp");
    private static final Path BILL_ENTRY_JS =
            Path.of("src/main/webapp/js/billing/CA/ON/billingON.js");
    private static final Pattern SERVICE_ROW_LOOP = Pattern.compile(
            "<c:forEach var=\"i\" begin=\"(\\d+)\" end=\"(\\d+)\"(?:\\s+varStatus=\"sc\")?>\\s*"
                    + "(?:<c:set[^>]*>\\s*)*"
                    + "<input type=\"text\" name=\"serviceCode\\$\\{(?:i|sc\\.index)\\}\"");
    private static final Pattern SCRIPT_ROW_LOOP = Pattern.compile(
            "for \\(var (?:i|index) = 0; (?:i|index) < (\\d+); (?:\\+\\+i|index\\+\\+)\\)");

    @Test
    void shouldReadEveryRenderedRow_forTheBillEntryPage() throws IOException {
        TreeSet<Integer> rendered = renderedRows(Files.readString(BILL_ENTRY_PAGE));

        // Guards the parse itself: an empty set would make the comparison below vacuous.
        assertThat(rendered).contains(0);
        assertThat(rendered).containsExactlyElementsOf(
                IntStream.range(0, BillingOnConstants.FIELD_SERVICE_NUM).boxed().toList());
    }

    @Test
    void shouldFillOnlyRowsTheServerReads_forPageScripts() throws IOException {
        List<Integer> scriptBounds = new ArrayList<>();
        Matcher loop = SCRIPT_ROW_LOOP.matcher(Files.readString(BILL_ENTRY_JS));
        while (loop.find()) {
            scriptBounds.add(Integer.parseInt(loop.group(1)));
        }

        // addGridServiceCode (single-click codes) and changeCut (favourites) fill the grid.
        assertThat(scriptBounds).hasSizeGreaterThanOrEqualTo(2);
        assertThat(scriptBounds).containsOnly(BillingOnConstants.FIELD_SERVICE_NUM);
    }

    @Test
    void shouldFitTheReviewedClaimLimit_forTheEntryRows() {
        assertThat(BillingOnConstants.FIELD_SERVICE_NUM)
                .isLessThanOrEqualTo(BillingOnConstants.FIELD_MAX_SERVICE_NUM);
    }

    private static TreeSet<Integer> renderedRows(String page) {
        TreeSet<Integer> rows = new TreeSet<>();
        Matcher loop = SERVICE_ROW_LOOP.matcher(page);
        while (loop.find()) {
            int begin = Integer.parseInt(loop.group(1));
            int end = Integer.parseInt(loop.group(2));
            for (int i = begin; i <= end; i++) {
                rows.add(i);
            }
        }
        return rows;
    }
}
