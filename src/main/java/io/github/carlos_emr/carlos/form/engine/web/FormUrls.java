/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Addresses of the engine's own routes. */
final class FormUrls {
    static final String FORM = "/form/native";
    static final String HISTORY = "/form/nativeHistory";
    static final String PATIENT_FORMS = "/encounter/ViewFormlist";

    /** Spellings of the original addresses. Everything in CARLOS is without an extension now. */
    static final List<String> EXTENSIONS = List.of(".do", ".jsp", ".html");

    private FormUrls() { }

    static String withoutExtension(String path) {
        return EXTENSIONS.stream().filter(path::endsWith).findFirst().map(end -> path.substring(0, path.length() - end.length())).orElse(path);
    }

    static String withoutQuery(String address) {
        int query = address.indexOf('?');
        return query < 0 ? address : address.substring(0, query);
    }

    /** Menus and old bookmarks encode the registered name twice. A name with a plain percent sign stays as it is. */
    static String decoded(String text) {
        if (text == null) return null;
        try {
            return URLDecoder.decode(text, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException notEncoded) {
            return text;
        }
    }

    /** {@code path?form=…&source=…&demographic_no=…&formId=…}; a part that is null or 0 is left out. */
    static String address(String path, String form, String source, int patient, String record) {
        var url = new StringBuilder(path);
        add(url, "form", form);
        add(url, "source", source);
        if (patient > 0) add(url, "demographic_no", Integer.toString(patient));
        add(url, "formId", record);
        return url.toString();
    }

    static String add(String url, String name, String value) {
        var extended = new StringBuilder(url);
        add(extended, name, value);
        return extended.toString();
    }

    private static void add(StringBuilder url, String name, String value) {
        if (value == null) return;
        url.append(url.indexOf("?") < 0 ? '?' : '&').append(encoded(name)).append('=').append(encoded(value));
    }

    private static String encoded(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** Source key of a record that is not numbered by the form itself. Two sources can use the same number. */
    static String foreignSource(FormPlan plan, RecordRef record) {
        if (record == null || record.source().equals(plan.id()) || record.source().equals(plan.storage().source())) return null;
        return record.source();
    }
}
