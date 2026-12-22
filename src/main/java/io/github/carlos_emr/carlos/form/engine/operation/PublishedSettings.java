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
package io.github.carlos_emr.carlos.form.engine.operation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Site and user settings that packages may read. {@code native-forms/published-settings.json} is the only list, so a package
 * that names another setting is refused instead of reading a password.
 */
@Component
public class PublishedSettings {
    private static final String LIST = "/native-forms/published-settings.json";
    private static final JsonNode PUBLISHED = list();
    private static final Pattern PATH = Pattern.compile("[a-zA-Z0-9/._~-]*");
    private static final Pattern TOPIC = Pattern.compile("[a-zA-Z0-9_-]+(?:/[a-zA-Z0-9_-]+)*");

    /** Name and number of the one clinician in whose name the site orders. */
    record Practitioner(String name, String number) { }

    private final UnaryOperator<String> file;
    private final PropertyDao table;
    private final UserPropertyDAO users;

    @Autowired
    public PublishedSettings(PropertyDao table, UserPropertyDAO users) {
        this(key -> CarlosProperties.getInstance().getProperty(key), table, users);
    }

    PublishedSettings(UnaryOperator<String> file, PropertyDao table, UserPropertyDAO users) {
        this.file = file;
        this.table = table;
        this.users = users;
    }

    private static JsonNode list() {
        try (var list = PublishedSettings.class.getResourceAsStream(LIST)) {
            return new ObjectMapper().readTree(list);
        } catch (IOException damaged) {
            throw new IllegalStateException("Unreadable " + LIST, damaged);
        }
    }

    static boolean hasSite(String key) {
        return PUBLISHED.path("site").has(key);
    }

    static boolean hasUser(String key) {
        return PUBLISHED.path("user").has(key);
    }

    static boolean hasReference(String name) {
        return PUBLISHED.path("references").has(name);
    }

    /** Stored text of a published site setting, or null. */
    String site(String key) {
        if (!hasSite(key)) throw new IllegalArgumentException("Setting is not published");
        return "table".equals(PUBLISHED.at("/site/" + key + "/from").textValue()) ? single(key) : Row.blankToNull(file.apply(key));
    }

    /** Entries of a published setting that holds a list: one per property row, or separated by line breaks, commas or semicolons. */
    List<String> choices(String key) {
        if (!hasSite(key)) throw new IllegalArgumentException("Setting is not published");
        var values = "table".equals(PUBLISHED.at("/site/" + key + "/from").textValue())
                ? table.findByName(key).stream().map(row -> row.getValue()).toList() : java.util.Collections.singletonList(file.apply(key));
        return values.stream().filter(java.util.Objects::nonNull).flatMap(value -> Pattern.compile("[\\r\\n,;]").splitAsStream(value))
                .map(String::strip).filter(value -> !value.isEmpty()).distinct().toList();
    }

    String user(String providerNo, String key) {
        if (!hasUser(key)) throw new IllegalArgumentException("Setting is not published");
        return Row.blankToNull(users.getStringValue(providerNo, key));
    }

    /** Each part is null when the site left it blank. They are only ever read together, because they name one person. */
    Practitioner orderingPractitioner() {
        var pair = PUBLISHED.path("orderingPractitioner");
        return new Practitioner(Row.blankToNull(file.apply(pair.path("name").textValue())),
                Row.blankToNull(file.apply(pair.path("number").textValue())));
    }

    /**
     * Published https address, with the topic appended when the reference has topics. Empty when the site has no address, more
     * than one, or one that could carry patient data or lead elsewhere.
     */
    Optional<String> reference(String name, String topic) {
        var reference = PUBLISHED.path("references").path(name);
        var base = reference.isMissingNode() ? null : single(reference.path("setting").textValue());
        if (base == null || topic != null && (!reference.path("topics").booleanValue() || !TOPIC.matcher(topic).matches())) {
            return Optional.empty();
        }
        try {
            var address = new URI(base);
            if (!"https".equalsIgnoreCase(address.getScheme()) || address.getHost() == null || address.getRawUserInfo() != null
                    || address.getRawQuery() != null || address.getRawFragment() != null || address.getPort() == 0 || address.getPort() > 65535
                    || !PATH.matcher(address.getRawPath()).matches() || !address.equals(address.normalize())) return Optional.empty();
            var text = address.toASCIIString();
            return Optional.of(topic == null ? text : text + (text.endsWith("/") ? "" : "/") + topic);
        } catch (URISyntaxException _) {
            return Optional.empty();
        }
    }

    /** Value of a table setting that has exactly one row. Two rows contradict each other. */
    private String single(String key) {
        var rows = table.findByName(key);
        return rows.size() == 1 ? Row.blankToNull(rows.getFirst().getValue()) : null;
    }
}
