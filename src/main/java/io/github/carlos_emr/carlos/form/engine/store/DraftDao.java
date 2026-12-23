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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Repository;

/** {@code native_form_draft}: at most one row for each user, patient, form and base record. */
@Repository
class DraftDao implements DraftStore {
    private static final DateTimeFormatter MICROSECOND = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSSSS", Locale.ROOT);
    private final StoreJdbc jdbc;

    DraftDao(StoreJdbc jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Draft> find(int securityNo, int demographicNo, String formId) {
        return jdbc.read(() -> jdbc.sql("""
                SELECT base_source, base_id, base_fingerprint, LOWER(HEX(manifest_sha256)), CAST(opening_day AS CHAR), CAST(kept_at AS CHAR), patch
                  FROM native_form_draft WHERE security_no = ? AND demographic_no = ? AND form_key = ? ORDER BY kept_at DESC, base_id DESC""").params(securityNo, demographicNo, formId)
                .query((row, index) -> new Draft(row.getInt(2) == 0 ? null : new RecordRef(row.getString(1), row.getInt(2)), row.getString(3), row.getString(4),
                        LocalDate.parse(row.getString(5)), AnswerText.moment(row.getString(6)), AnswerJson.readPatch(row.getString(7)))).list());
    }

    @Override
    public void keep(int securityNo, String providerNo, int demographicNo, String formId, Draft draft) {
        jdbc.write(() -> jdbc.insert("""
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
        return jdbc.write(() -> {
            jdbc.insert("""
                    INSERT INTO native_form_draft (provider_no, base_fingerprint, manifest_sha256, opening_day, kept_at, patch, lastUpdateUser, security_no, demographic_no, form_key, base_source, base_id)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON DUPLICATE KEY UPDATE provider_no = IF(kept_at <=> ?, VALUES(provider_no), provider_no), base_fingerprint = IF(kept_at <=> ?, VALUES(base_fingerprint), base_fingerprint),
                        manifest_sha256 = IF(kept_at <=> ?, VALUES(manifest_sha256), manifest_sha256), opening_day = IF(kept_at <=> ?, VALUES(opening_day), opening_day),
                        patch = IF(kept_at <=> ?, VALUES(patch), patch), lastUpdateUser = IF(kept_at <=> ?, VALUES(lastUpdateUser), lastUpdateUser),
                        kept_at = IF(kept_at <=> ?, VALUES(kept_at), kept_at)""",
                    Arrays.asList(providerNo, draft.fingerprint(), HexFormat.of().parseHex(draft.manifest()), draft.openingDay().toString(), kept, patch, providerNo,
                            securityNo, demographicNo, formId, source, id, before, before, before, before, before, before, before));
            return jdbc.sql("SELECT COUNT(*) FROM native_form_draft WHERE security_no = ? AND demographic_no = ? AND form_key = ? AND base_source = ? AND base_id = ? AND kept_at = ? AND patch = ?")
                    .params(securityNo, demographicNo, formId, source, id, kept, patch).query(Integer.class).single() == 1;
        });
    }

    @Override
    public boolean discard(int securityNo, int demographicNo, String formId, RecordRef base, LocalDateTime kept) {
        return jdbc.write(() -> jdbc.sql("DELETE FROM native_form_draft WHERE security_no = ? AND demographic_no = ? AND form_key = ? AND base_source = ? AND base_id = ? AND kept_at = ?")
                .params(securityNo, demographicNo, formId, base == null ? "" : base.source(), base == null ? 0 : base.id(), kept.format(MICROSECOND)).update()) == 1;
    }

    @Override
    public void discard(int securityNo, int demographicNo, String formId, RecordRef base) {
        jdbc.write(() -> jdbc.sql("DELETE FROM native_form_draft WHERE security_no = ? AND demographic_no = ? AND form_key = ? AND base_source = ? AND base_id = ?")
                .params(securityNo, demographicNo, formId, base == null ? "" : base.source(), base == null ? 0 : base.id()).update());
    }
}
