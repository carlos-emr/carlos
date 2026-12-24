/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.assembler;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAuditPage;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator.FilterError;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrPageLink;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrPager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.ListResourceBundle;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

/**
 * What the two DHDR audit pages share: the pagination bar, the filters shown again, the filter
 * messages, the query string a link carries and a person's name. The wording comes from a small
 * bundle of this test's own, so that each value can be traced to its key.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DhdrAuditPages")
class DhdrAuditPagesUnitTest {

    /** The keys these helpers read, each with wording that shows its placeholders. */
    static final class Words extends ListResourceBundle {
        @Override
        protected Object[][] getContents() {
            return new Object[][] {
                {"dhdr.audit.pager.summary", "Rows {0} to {1} of {2}"},
                {"dhdr.audit.pager.empty", "No rows"},
                {"dhdr.audit.filter.error.INVALID", "{0} is not valid"},
                {"dhdr.audit.filter.error.FROM_AFTER_TO", "{0} is after the last day"},
                {"dhdr.audit.filter.from", "First day"},
                {"dhdr.audit.filter.to", "Last day"},
                {"dhdr.audit.filter.lastName", "Last name"},
            };
        }
    }

    private static final ResourceBundle BUNDLE = new Words();

    private static DhdrAuditPage<String> page(long total, int page, int rows) {
        return new DhdrAuditPage<>(Collections.nCopies(rows, "FAKE-row"), total, page, 50);
    }

    private static String kinds(DhdrPager pager) {
        StringBuilder kinds = new StringBuilder();
        for (DhdrPageLink link : pager.links()) {
            if (kinds.length() > 0) {
                kinds.append(' ');
            }
            kinds.append(switch (link.kind()) {
                case DhdrPageLink.PREVIOUS -> "<";
                case DhdrPageLink.NEXT -> ">";
                case DhdrPageLink.GAP -> "...";
                default -> link.active() ? "[" + link.label() + "]" : link.label();
            });
        }
        return kinds.toString();
    }

    @Nested
    @DisplayName("pager")
    class Pager {

        @Test
        @DisplayName("should show no links, and the words for an empty list, when nothing matches")
        void shouldShowNoLinks_whenEmpty() {
            DhdrPager pager = DhdrAuditPages.pager(DhdrAuditPage.empty(50), BUNDLE, page -> "?page=" + page);

            assertThat(pager.links()).isEmpty();
            assertThat(pager.summary()).isEqualTo("No rows");
            assertThat(pager.total()).isZero();
            assertThat(pager.page()).isZero();
            assertThat(pager.pageCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("should show no links, and which rows are shown, when everything fits on one page")
        void shouldShowNoLinks_forOnePage() {
            DhdrPager pager = DhdrAuditPages.pager(page(12, 0, 12), BUNDLE, page -> "?page=" + page);

            assertThat(pager.links()).isEmpty();
            assertThat(pager.summary()).isEqualTo("Rows 1 to 12 of 12");
            assertThat(pager.pageCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("should number the rows shown on a later page")
        void shouldSummarizeRows_forLaterPage() {
            assertThat(DhdrAuditPages.pager(page(500, 5, 50), BUNDLE, null).summary())
                    .isEqualTo("Rows 251 to 300 of 500");
            assertThat(DhdrAuditPages.pager(page(120, 2, 20), BUNDLE, null).summary())
                    .isEqualTo("Rows 101 to 120 of 120");
        }

        @Test
        @DisplayName("should show the first and last pages, two on each side of the current one and gaps between")
        void shouldShowWindowAndGaps_forMiddlePage() {
            DhdrPager pager = DhdrAuditPages.pager(page(500, 5, 50), BUNDLE, null);

            assertThat(pager.pageCount()).isEqualTo(10);
            assertThat(pager.page()).isEqualTo(5);
            assertThat(kinds(pager)).isEqualTo("< 1 ... 4 5 [6] 7 8 ... 10 >");
            List<DhdrPageLink> links = pager.links();
            assertThat(links.get(0)).isEqualTo(new DhdrPageLink(DhdrPageLink.PREVIOUS, 4, "", false, false, ""));
            assertThat(links.get(2)).isEqualTo(new DhdrPageLink(DhdrPageLink.GAP, 0, "", false, true, ""));
            assertThat(links.get(5)).isEqualTo(new DhdrPageLink(DhdrPageLink.NUMBER, 5, "6", true, true, ""));
            assertThat(links).hasSize(11);
            assertThat(links.get(8)).isEqualTo(new DhdrPageLink(DhdrPageLink.GAP, 7, "", false, true, ""));
            assertThat(links.get(9)).isEqualTo(new DhdrPageLink(DhdrPageLink.NUMBER, 9, "10", false, false, ""));
            assertThat(links.get(10)).isEqualTo(new DhdrPageLink(DhdrPageLink.NEXT, 6, "", false, false, ""));
        }

        @Test
        @DisplayName("should disable previous on the first page")
        void shouldDisablePrevious_onFirstPage() {
            DhdrPager pager = DhdrAuditPages.pager(page(500, 0, 50), BUNDLE, null);

            assertThat(kinds(pager)).isEqualTo("< [1] 2 3 ... 10 >");
            DhdrPageLink previous = pager.links().get(0);
            assertThat(previous.disabled()).isTrue();
            assertThat(previous.page()).isZero();
            DhdrPageLink next = pager.links().get(pager.links().size() - 1);
            assertThat(next.disabled()).isFalse();
            assertThat(next.page()).isEqualTo(1);
        }

        @Test
        @DisplayName("should disable next on the last page")
        void shouldDisableNext_onLastPage() {
            DhdrPager pager = DhdrAuditPages.pager(page(500, 9, 50), BUNDLE, null);

            assertThat(kinds(pager)).isEqualTo("< 1 ... 8 9 [10] >");
            DhdrPageLink previous = pager.links().get(0);
            assertThat(previous.disabled()).isFalse();
            assertThat(previous.page()).isEqualTo(8);
            DhdrPageLink next = pager.links().get(pager.links().size() - 1);
            assertThat(next.disabled()).isTrue();
            assertThat(next.page()).isEqualTo(9);
        }

        @Test
        @DisplayName("should put a gap only where pages are left out")
        void shouldShowNoGap_whenPagesAdjacent() {
            assertThat(kinds(DhdrAuditPages.pager(page(200, 1, 50), BUNDLE, null))).isEqualTo("< 1 [2] 3 4 >");
            assertThat(kinds(DhdrAuditPages.pager(page(300, 3, 50), BUNDLE, null))).isEqualTo("< 1 2 3 [4] 5 6 >");
            assertThat(kinds(DhdrAuditPages.pager(page(250, 0, 50), BUNDLE, null))).isEqualTo("< [1] 2 3 ... 5 >");
        }

        @Test
        @DisplayName("should give exactly one active link, the page shown")
        void shouldMarkOneActive_forCurrentPage() {
            DhdrPager pager = DhdrAuditPages.pager(page(500, 3, 50), BUNDLE, null);

            assertThat(pager.links()).filteredOn(DhdrPageLink::active)
                    .singleElement()
                    .satisfies(link -> {
                        assertThat(link.kind()).isEqualTo(DhdrPageLink.NUMBER);
                        assertThat(link.page()).isEqualTo(3);
                        assertThat(link.label()).isEqualTo("4");
                        assertThat(link.disabled()).isTrue();
                    });
        }

        @Test
        @DisplayName("should give a query only to links that can be followed")
        void shouldApplyQuery_onlyToEnabledLinks() {
            List<Integer> asked = new ArrayList<>();
            IntFunction<String> query = target -> {
                asked.add(target);
                return "?page=" + target;
            };

            DhdrPager pager = DhdrAuditPages.pager(page(500, 0, 50), BUNDLE, query);

            assertThat(asked).containsExactly(1, 2, 9, 1);
            for (DhdrPageLink link : pager.links()) {
                if (link.disabled()) {
                    assertThat(link.query()).as("disabled %s %d", link.kind(), link.page()).isEmpty();
                } else {
                    assertThat(link.query()).isEqualTo("?page=" + link.page());
                }
            }
        }

        @Test
        @DisplayName("should give no link a query when the filters are posted")
        void shouldLeaveQueriesEmpty_whenQueryMissing() {
            DhdrPager pager = DhdrAuditPages.pager(page(500, 4, 50), BUNDLE, null);

            assertThat(pager.links()).isNotEmpty().allSatisfy(link -> assertThat(link.query()).isEmpty());
        }
    }

    @Nested
    @DisplayName("echo")
    class Echo {

        @Test
        @DisplayName("should show each filter again, trimmed, in the page's order, with empty text for the rest")
        void shouldEchoFilters_inPageOrder() {
            Map<String, String> posted = new HashMap<>();
            posted.put("lastName", "  FAKE-Patient ");
            posted.put("from", null);
            posted.put("page", "3");

            Map<String, String> echoed = DhdrAuditPages.echo(DhdrAuditFilterValidator.REPORT_FILTERS, posted);

            assertThat(echoed.keySet()).containsExactlyElementsOf(DhdrAuditFilterValidator.REPORT_FILTERS);
            assertThat(echoed).containsEntry("lastName", "FAKE-Patient")
                    .containsEntry("demographicNo", "")
                    .containsEntry("from", "")
                    .containsEntry("to", "")
                    .doesNotContainKey("page");
        }

        @Test
        @DisplayName("should cut a long value to the most characters shown")
        void shouldBoundValue_atMaxEcho() {
            String longValue = "F".repeat(DhdrAuditPages.MAX_ECHO + 40);

            Map<String, String> echoed = DhdrAuditPages.echo(List.of("reference"), Map.of("reference", longValue));

            assertThat(echoed.get("reference")).hasSize(DhdrAuditPages.MAX_ECHO);
        }

        @Test
        @DisplayName("should show every filter as empty text when nothing was posted")
        void shouldEchoEmpty_whenPostedMissing() {
            assertThat(DhdrAuditPages.echo(List.of("from", "to"), null))
                    .containsExactly(entry("from", ""), entry("to", ""));
        }
    }

    @Nested
    @DisplayName("messages")
    class Messages {

        @Test
        @DisplayName("should word the first problem of each filter with the filter's name")
        void shouldWordFirstError_perField() {
            Map<String, String> messages = DhdrAuditPages.messages(List.of(
                    new FilterError("from", DhdrAuditFilterValidator.INVALID),
                    new FilterError("from", DhdrAuditFilterValidator.FROM_AFTER_TO),
                    new FilterError("lastName", DhdrAuditFilterValidator.INVALID)), BUNDLE);

            assertThat(messages).containsExactly(entry("from", "First day is not valid"),
                    entry("lastName", "Last name is not valid"));
        }

        @Test
        @DisplayName("should word a first day after the last")
        void shouldWordFromAfterTo_forFromField() {
            assertThat(DhdrAuditPages.messages(List.of(new FilterError("from", DhdrAuditFilterValidator.FROM_AFTER_TO)),
                    BUNDLE)).containsExactly(entry("from", "First day is after the last day"));
        }

        @Test
        @DisplayName("should give no messages when no filter is at fault")
        void shouldGiveNoMessages_whenNoErrors() {
            assertThat(DhdrAuditPages.messages(List.of(), BUNDLE)).isEmpty();
        }
    }

    @Nested
    @DisplayName("query")
    class Query {

        @Test
        @DisplayName("should start with a question mark, keep the order and encode each name and value")
        void shouldEncodeValues_inOrder() {
            Map<String, String> values = new LinkedHashMap<>();
            values.put("from", "2026-12-01");
            values.put("reference", "FAKE REF&x=1/\u00e9");
            values.put("odd name", "1");

            assertThat(DhdrAuditPages.query(values))
                    .isEqualTo("?from=2026-12-01&reference=FAKE+REF%26x%3D1%2F%C3%A9&odd+name=1");
        }

        @Test
        @DisplayName("should leave out empty and missing values")
        void shouldSkipEmptyValues_forQuery() {
            Map<String, String> values = new LinkedHashMap<>();
            values.put("from", "");
            values.put("to", null);
            values.put("dhdrPage", "2");
            values.put("cmsPage", null);

            assertThat(DhdrAuditPages.query(values)).isEqualTo("?dhdrPage=2");
        }

        @Test
        @DisplayName("should give empty text when there is nothing to carry")
        void shouldGiveEmptyText_whenNoValues() {
            Map<String, String> values = new LinkedHashMap<>();
            values.put("from", "");

            assertThat(DhdrAuditPages.query(values)).isEmpty();
            assertThat(DhdrAuditPages.query(Map.of())).isEmpty();
        }
    }

    @Nested
    @DisplayName("name")
    class Name {

        @Test
        @DisplayName("should join the first and last name, trimmed, leaving out a missing part")
        void shouldJoinNames_withSingleSpace() {
            assertThat(DhdrAuditPages.name("  Ann ", " FAKE-Patient ")).isEqualTo("Ann FAKE-Patient");
            assertThat(DhdrAuditPages.name(null, "FAKE-Patient")).isEqualTo("FAKE-Patient");
            assertThat(DhdrAuditPages.name("Ann", null)).isEqualTo("Ann");
            assertThat(DhdrAuditPages.name(" ", "")).isEmpty();
            assertThat(DhdrAuditPages.name(null, null)).isEmpty();
        }
    }
}
