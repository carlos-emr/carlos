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
import io.github.carlos_emr.carlos.integration.dhdr.support.DhdrText;
import io.github.carlos_emr.carlos.integration.dhdr.validator.DhdrAuditFilterValidator.FilterError;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrPageLink;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrPager;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.function.IntFunction;

/**
 * What the two DHDR audit pages share: the pagination bar, the filter values shown again, the
 * filter messages and a query string. Pure.
 *
 * @since 2026-12-08
 */
final class DhdrAuditPages {

    /** Numbered pages shown on each side of the current one. */
    static final int WINDOW = 2;

    /** The most characters of a filter value shown again; a longer value was refused anyway. */
    static final int MAX_ECHO = 128;

    private static final String PREFIX = "dhdr.audit.";

    private DhdrAuditPages() {
    }

    /**
     * Builds the pagination bar: previous, the first page, the pages near the current one, the
     * last page and next, with a gap wherever numbers are left out.
     *
     * @param page   DhdrAuditPage&lt;?&gt; the page shown
     * @param bundle ResourceBundle the user's messages
     * @param query  IntFunction&lt;String&gt; the query string that opens a page, or {@code null}
     *               when the page's filters are posted
     * @return DhdrPager the paging
     */
    static DhdrPager pager(DhdrAuditPage<?> page, ResourceBundle bundle, IntFunction<String> query) {
        int count = page.pageCount();
        int current = page.page();
        String summary = page.total() == 0
                ? DhdrText.get(bundle, PREFIX + "pager.empty")
                : DhdrText.get(bundle, PREFIX + "pager.summary",
                        Long.toString((long) current * page.pageSize() + 1),
                        Long.toString((long) current * page.pageSize() + page.rows().size()),
                        Long.toString(page.total()));
        if (count < 2) {
            return new DhdrPager(page.total(), current, count, summary, List.of());
        }
        List<DhdrPageLink> links = new ArrayList<>();
        links.add(link(DhdrPageLink.PREVIOUS, Math.max(0, current - 1), "", false, current == 0, query));
        int previous = -1;
        for (int number = 0; number < count; number++) {
            boolean shown = number == 0 || number == count - 1 || Math.abs(number - current) <= WINDOW;
            if (!shown) {
                continue;
            }
            if (previous >= 0 && number > previous + 1) {
                links.add(new DhdrPageLink(DhdrPageLink.GAP, previous, "", false, true, ""));
            }
            links.add(link(DhdrPageLink.NUMBER, number, Integer.toString(number + 1), number == current,
                    number == current, query));
            previous = number;
        }
        links.add(link(DhdrPageLink.NEXT, Math.min(count - 1, current + 1), "", false, current == count - 1, query));
        return new DhdrPager(page.total(), current, count, summary, links);
    }

    private static DhdrPageLink link(String kind, int target, String label, boolean active, boolean disabled,
            IntFunction<String> query) {
        return new DhdrPageLink(kind, target, label, active, disabled,
                query == null || disabled ? "" : query.apply(target));
    }

    /**
     * @param names  List&lt;String&gt; the filters, in the page's order
     * @param posted Map&lt;String, String&gt; the values sent
     * @return Map&lt;String, String&gt; each filter's value, trimmed and bounded, or empty text
     */
    static Map<String, String> echo(List<String> names, Map<String, String> posted) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String name : names) {
            String value = posted == null ? null : posted.get(name);
            value = value == null ? "" : value.strip();
            values.put(name, value.length() > MAX_ECHO ? value.substring(0, MAX_ECHO) : value);
        }
        return values;
    }

    /**
     * @param errors List&lt;FilterError&gt; the filters that could not be read
     * @param bundle ResourceBundle the user's messages
     * @return Map&lt;String, String&gt; the first message for each filter
     */
    static Map<String, String> messages(List<FilterError> errors, ResourceBundle bundle) {
        Map<String, String> messages = new LinkedHashMap<>();
        for (FilterError error : errors) {
            messages.putIfAbsent(error.field(), DhdrText.get(bundle, PREFIX + "filter.error." + error.code(),
                    DhdrText.get(bundle, PREFIX + "filter." + error.field())));
        }
        return messages;
    }

    /**
     * @param values Map&lt;String, String&gt; parameter values by name, in order; empty values are left out
     * @return String the query string, starting with {@code ?}, each value encoded
     */
    static String query(Map<String, String> values) {
        StringBuilder query = new StringBuilder();
        for (Map.Entry<String, String> value : values.entrySet()) {
            if (value.getValue() == null || value.getValue().isEmpty()) {
                continue;
            }
            query.append(query.length() == 0 ? '?' : '&')
                    .append(URLEncoder.encode(value.getKey(), StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(value.getValue(), StandardCharsets.UTF_8));
        }
        return query.toString();
    }

    /**
     * @param first String a first name, or {@code null}
     * @param last  String a last name, or {@code null}
     * @return String both, separated by a space, or empty text
     */
    static String name(String first, String last) {
        return ((first == null ? "" : first.strip()) + " " + (last == null ? "" : last.strip())).strip();
    }
}
