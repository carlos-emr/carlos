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
package io.github.carlos_emr.carlos.form.engine.store;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory.SavedRelease;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

/** Releases that saved a record. They outlive their packages, with what the chart needs then: a name and the access limits. */
@Repository
class ReleaseDao {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int LABEL_LENGTH = 255;
    private final StoreJdbc jdbc;

    ReleaseDao(StoreJdbc jdbc) {
        this.jdbc = jdbc;
    }

    /** Number of this release. The row is written once and never changed. */
    int register(FormPlan plan, String providerNo) {
        byte[] manifest = HexFormat.of().parseHex(plan.manifest());
        Optional<Integer> known = jdbc.sql("SELECT release_id FROM native_form_release WHERE manifest_sha256 = ?").param(manifest).query(Integer.class).optional();
        // Another save can register the same release at the same moment. Both get the first row.
        return known.orElseGet(() -> {
            jdbc.sql("""
                    INSERT INTO native_form_release (form_key, edition, form_release, specification, language_tag, label, access_policy, manifest_sha256, lastUpdateUser)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE release_id = release_id""")
                    .params(plan.id(), plan.edition(), plan.release(), plan.specification(), plan.language(), label(plan), access(plan), manifest, providerNo)
                    .update();
            return jdbc.sql("SELECT release_id FROM native_form_release WHERE manifest_sha256 = ?").param(manifest).query(Integer.class).single();
        });
    }

    private static String label(FormPlan plan) {
        String title = plan.title();
        return title.codePointCount(0, title.length()) <= LABEL_LENGTH ? title : title.substring(0, title.offsetByCodePoints(0, LABEL_LENGTH));
    }

    /** The members of an inventory source's {@code access} plus the form's opening right, so removed releases keep their exact policy. */
    private static String access(FormPlan plan) {
        var policy = JSON.createObjectNode();
        policy.put("right", plan.right());
        Registration.Access access = plan.registration().access();
        if (access == null) return policy.toString();
        var require = policy.putArray("require");
        access.require().stream().filter(Registration.Privilege::read).forEach(privilege -> require.add(privilege.object()));
        var excluded = policy.putArray("denyWhenExcluded");
        access.denyWhenExcluded().stream().sorted().forEach(excluded::add);
        return policy.put("authorOnly", access.authorOnly()).toString();
    }

    Optional<String> label(String formKey) {
        return newest(formKey, "label");
    }

    Optional<String> access(String formKey) {
        return newest(formKey, "access_policy");
    }

    Optional<String> accessByManifest(String manifest) {
        if (manifest == null || manifest.length() != 64) return Optional.empty();
        byte[] bytes;
        try {
            bytes = HexFormat.of().parseHex(manifest);
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
        return jdbc.sql("SELECT access_policy FROM native_form_release WHERE manifest_sha256 = ?").param(bytes).query(String.class).optional();
    }

    Map<String, SavedRelease> all() {
        return jdbc.sql("SELECT LOWER(HEX(manifest_sha256)), form_key, form_release, label FROM native_form_release")
                .query((row, index) -> Map.entry(row.getString(1), new SavedRelease(row.getString(2), row.getString(3), row.getString(4)))).list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private Optional<String> newest(String formKey, String column) {
        return jdbc.sql("SELECT " + column + " FROM native_form_release WHERE form_key = ? ORDER BY release_id DESC LIMIT 1").param(formKey).query(String.class).optional();
    }
}
