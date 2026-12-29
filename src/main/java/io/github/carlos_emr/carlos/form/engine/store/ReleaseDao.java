/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
import io.github.carlos_emr.carlos.form.model.nativeforms.NativeFormRelease;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

/** Releases that saved a record. They outlive their packages, with what the chart needs then: a name and the access limits. */
@Repository
class ReleaseDao {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int LABEL_LENGTH = 255;
    private final FormPersistence persistence;

    ReleaseDao(FormPersistence persistence) {
        this.persistence = persistence;
    }

    /** Number of this release. The row is written once and never changed. */
    int register(FormPlan plan, String providerNo) {
        byte[] manifest = HexFormat.of().parseHex(plan.manifest());
        var known = persistence.em.createQuery("select r.releaseId from NativeFormRelease r where r.manifestSha256 = :manifest", Integer.class)
                .setParameter("manifest", manifest);
        Integer id = known.getSingleResultOrNull();
        if (id != null) return id;
        // A unique-key race must not abort either transaction. Read the winner by digest.
        persistence.update("""
                INSERT INTO native_form_release (form_key, edition, form_release, specification, language_tag, label, access_policy, manifest_sha256, lastUpdateUser)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE release_id = release_id""",
                List.of(plan.id(), plan.edition(), plan.release(), plan.specification(), plan.language(), label(plan), access(plan), manifest, providerNo));
        return persistence.em.createQuery("select r.releaseId from NativeFormRelease r where r.manifestSha256 = :manifest", Integer.class)
                .setParameter("manifest", manifest).getSingleResult();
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
        return newest(formKey).map(NativeFormRelease::label);
    }

    Optional<String> access(String formKey) {
        return newest(formKey).map(NativeFormRelease::accessPolicy);
    }

    Optional<String> accessByManifest(String manifest) {
        if (manifest == null || manifest.length() != 64) return Optional.empty();
        byte[] bytes;
        try {
            bytes = HexFormat.of().parseHex(manifest);
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
        return Optional.ofNullable(persistence.em.createQuery("""
                select r.accessPolicy from NativeFormRelease r where r.manifestSha256 = :manifest
                """, String.class).setParameter("manifest", bytes).getSingleResultOrNull());
    }

    Map<String, SavedRelease> all() {
        return persistence.em.createQuery("select r from NativeFormRelease r", NativeFormRelease.class).getResultList().stream()
                .collect(Collectors.toMap(row -> HexFormat.of().formatHex(row.manifestSha256()),
                        row -> new SavedRelease(row.formKey(), row.formRelease(), row.label())));
    }

    private Optional<NativeFormRelease> newest(String formKey) {
        return Optional.ofNullable(persistence.em.createQuery("""
                select r from NativeFormRelease r where r.formKey = :form order by r.releaseId desc
                """, NativeFormRelease.class).setParameter("form", formKey).setMaxResults(1).getSingleResultOrNull());
    }
}
