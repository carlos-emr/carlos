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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Settings of the site and of the signed-in user, for packages. A package lists in its manifest which settings it reads, and
 * the site approves that list together with the package. A name that looks like a credential is refused all the same.
 */
@Component
public class SiteSettings {
    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_.-]{0,63}");
    private static final Pattern CREDENTIAL = Pattern.compile("pass|pwd|secret|token|cred|private|key|salt|cert|login|user_?name", Pattern.CASE_INSENSITIVE);
    private static final Set<String> SCHEMES = Set.of("http", "https");
    private static final Pattern PATH = Pattern.compile("[a-zA-Z0-9/._~-]*");
    private static final Pattern TOPIC = Pattern.compile("[a-zA-Z0-9_-]++(?:/[a-zA-Z0-9_-]++)*+");
    private static final Pattern SEPARATOR = Pattern.compile("[\\r\\n,;]");

    /** Name and number of the one clinician in whose name the site orders. */
    record Practitioner(String name, String number) { }

    private final UnaryOperator<String> file;
    private final PropertyDao table;
    private final UserPropertyDAO users;

    @Autowired
    public SiteSettings(PropertyDao table, UserPropertyDAO users) {
        this(key -> CarlosProperties.getInstance().getProperty(key), table, users);
    }

    SiteSettings(UnaryOperator<String> file, PropertyDao table, UserPropertyDAO users) {
        this.file = file;
        this.table = table;
        this.users = users;
    }

    static boolean isReadable(String key) {
        return NAME.matcher(key).matches() && !CREDENTIAL.matcher(key).find();
    }

    /** Value of {@code carlos.properties}, otherwise the only one of the property table. */
    String site(String key) {
        require(key);
        var value = Row.blankToNull(file.apply(key));
        return value == null ? single(key) : value;
    }

    /** Entries of a setting that holds a list, separated by commas, semicolons or lines, or by being several rows of the table. */
    List<String> list(String key) {
        require(key);
        var value = Row.blankToNull(file.apply(key));
        var values = value == null ? table.findByName(key).stream().map(row -> row.getValue()).filter(Objects::nonNull).toList() : List.of(value);
        return values.stream().flatMap(SEPARATOR::splitAsStream).map(String::strip).filter(entry -> !entry.isEmpty()).distinct().toList();
    }

    /** A setting that cannot be read is a failure and not a missing setting. UserPropertyDAO.getStringValue makes no difference between the two. */
    String user(String providerNo, String key) {
        require(key);
        var setting = users.getProp(providerNo, key);
        return setting == null ? null : Row.blankToNull(setting.getValue());
    }

    Practitioner orderingPractitioner() {
        return new Practitioner(Row.blankToNull(file.apply("lab_req_provider")), Row.blankToNull(file.apply("lab_req_billing_no")));
    }

    /**
     * Address of a document that the site keeps in its property table, for example a guideline.
     *
     * @return nothing unless the setting is a plain web address, so another setting cannot be read this way. Older sites keep http addresses.
     *         Only the topic is sent there
     */
    Optional<String> reference(String key, String topic) {
        var base = isReadable(key) ? single(key) : null;
        if (base == null || topic != null && !TOPIC.matcher(topic).matches()) return Optional.empty();
        try {
            var address = new URI(base);
            if (address.getScheme() == null || !SCHEMES.contains(address.getScheme().toLowerCase(Locale.ROOT)) || address.getHost() == null || address.getRawUserInfo() != null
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

    private static void require(String key) {
        if (!isReadable(key)) throw new IllegalArgumentException("Setting is not readable");
    }
}
