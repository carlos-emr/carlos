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

import jakarta.persistence.Query;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Repository;

/** {@code native_form_draft}: at most one row for each user, patient, form and base record. */
@Repository
class DraftDao implements DraftStore {
    private static final DateTimeFormatter MICROSECOND = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSSSS", Locale.ROOT);
    private final FormPersistence persistence;

    DraftDao(FormPersistence persistence) {
        this.persistence = persistence;
    }

    // Scalar projection sees replacements made by the atomic upsert even within a single persistence context.
    private record Stored(RecordRef base, String fingerprint, String manifest, LocalDate openingDay, LocalDateTime keptAt, String patch) {
        private Stored(int baseId, String baseSource, String fingerprint, byte[] manifest, LocalDate openingDay, LocalDateTime keptAt, String patch) {
            this(baseId == 0 ? null : new RecordRef(baseSource, baseId), fingerprint, HexFormat.of().formatHex(manifest), openingDay, keptAt, patch);
        }
    }

    @Override
    public List<Draft> find(int securityNo, int demographicNo, String formId) {
        return persistence.read(() -> persistence.em.createQuery("""
                select d.baseId, d.baseSource, d.baseFingerprint, d.manifestSha256, d.openingDay, d.keptAt, d.patch from NativeFormDraft d
                 where d.securityNo = :user and d.demographicNo = :patient and d.formKey = :form
                 order by d.keptAt desc, d.baseId desc
                """, Stored.class)
                .setParameter("user", securityNo).setParameter("patient", demographicNo).setParameter("form", formId)
                .getResultList().stream().map(row -> new Draft(row.base(), row.fingerprint(), row.manifest(), row.openingDay(), row.keptAt(),
                        AnswerJson.readPatch(row.patch()))).toList());
    }

    @Override
    public void keep(int securityNo, String providerNo, int demographicNo, String formId, Draft draft) {
        persistence.write(() -> persistence.update("""
                INSERT INTO native_form_draft (provider_no, base_fingerprint, manifest_sha256, opening_day, kept_at, patch, lastUpdateUser, security_no, demographic_no, form_key, base_source, base_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE provider_no = VALUES(provider_no), base_fingerprint = VALUES(base_fingerprint), manifest_sha256 = VALUES(manifest_sha256),
                    opening_day = VALUES(opening_day), kept_at = VALUES(kept_at), patch = VALUES(patch), lastUpdateUser = VALUES(lastUpdateUser)""",
                Arrays.asList(providerNo, draft.fingerprint(), HexFormat.of().parseHex(draft.manifest()), draft.openingDay().toString(), draft.kept().format(MICROSECOND),
                        AnswerJson.write(draft.patch()).toString(), providerNo, securityNo, demographicNo, formId, draft.base() == null ? "" : draft.base().source(),
                        draft.base() == null ? 0 : draft.base().id())));
    }

    /** One statement, so that two windows that save at the same moment cannot both find the place free. {@code kept_at} is compared before it changes, therefore it is the last one. */
    @Override
    public boolean keep(int securityNo, String providerNo, int demographicNo, String formId, Draft draft, LocalDateTime replaces) {
        String kept = draft.kept().format(MICROSECOND);
        String before = replaces == null ? null : replaces.format(MICROSECOND);
        String source = draft.base() == null ? "" : draft.base().source();
        int id = draft.base() == null ? 0 : draft.base().id();
        String patch = AnswerJson.write(draft.patch()).toString();
        return persistence.write(() -> {
            persistence.update("""
                    INSERT INTO native_form_draft (provider_no, base_fingerprint, manifest_sha256, opening_day, kept_at, patch, lastUpdateUser, security_no, demographic_no, form_key, base_source, base_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE provider_no = IF(kept_at <=> ?, VALUES(provider_no), provider_no), base_fingerprint = IF(kept_at <=> ?, VALUES(base_fingerprint), base_fingerprint),
                        manifest_sha256 = IF(kept_at <=> ?, VALUES(manifest_sha256), manifest_sha256), opening_day = IF(kept_at <=> ?, VALUES(opening_day), opening_day),
                        patch = IF(kept_at <=> ?, VALUES(patch), patch), lastUpdateUser = IF(kept_at <=> ?, VALUES(lastUpdateUser), lastUpdateUser),
                        kept_at = IF(kept_at <=> ?, VALUES(kept_at), kept_at)""",
                    Arrays.asList(providerNo, draft.fingerprint(), HexFormat.of().parseHex(draft.manifest()), draft.openingDay().toString(), kept, patch, providerNo,
                            securityNo, demographicNo, formId, source, id, before, before, before, before, before, before, before));
            // A no-op upsert can still report one affected row, depending on the connection settings.
            return persistence.em.createQuery("""
                    select count(d) from NativeFormDraft d where d.securityNo = :user and d.demographicNo = :patient
                    and d.formKey = :form and d.baseSource = :source and d.baseId = :id and d.keptAt = :kept
                    and d.patch = :patch and d.providerNo = :provider and d.openingDay = :day and d.manifestSha256 = :manifest
                    and d.baseFingerprint is not distinct from :fingerprint
                    """, Long.class).setParameter("user", securityNo).setParameter("patient", demographicNo).setParameter("form", formId)
                    .setParameter("source", source).setParameter("id", id).setParameter("kept", draft.kept().truncatedTo(ChronoUnit.MICROS))
                    .setParameter("patch", patch).setParameter("provider", providerNo).setParameter("day", draft.openingDay())
                    .setParameter("manifest", HexFormat.of().parseHex(draft.manifest())).setParameter("fingerprint", draft.fingerprint())
                    .getSingleResult() == 1;
        });
    }

    private Query delete(int securityNo, int demographicNo, String formId, RecordRef base, boolean conditional) {
        return persistence.em.createQuery("""
                delete from NativeFormDraft d where d.securityNo = :user and d.demographicNo = :patient
                and d.formKey = :form and d.baseSource = :source and d.baseId = :id
                """ + (conditional ? " and d.keptAt = :kept" : ""))
                .setParameter("user", securityNo).setParameter("patient", demographicNo).setParameter("form", formId)
                .setParameter("source", base == null ? "" : base.source()).setParameter("id", base == null ? 0 : base.id());
    }

    @Override
    public boolean discard(int securityNo, int demographicNo, String formId, RecordRef base, LocalDateTime kept) {
        return persistence.write(() -> delete(securityNo, demographicNo, formId, base, true)
                .setParameter("kept", kept.truncatedTo(ChronoUnit.MICROS)).executeUpdate()) == 1;
    }

    @Override
    public void discard(int securityNo, int demographicNo, String formId, RecordRef base) {
        persistence.write(() -> delete(securityNo, demographicNo, formId, base, false).executeUpdate());
    }
}
