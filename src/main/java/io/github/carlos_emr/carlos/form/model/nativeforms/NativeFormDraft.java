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
package io.github.carlos_emr.carlos.form.model.nativeforms;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Stored draft data. The database owns the audit timestamps. */
@Entity
@Table(name = "native_form_draft")
@IdClass(NativeFormDraft.Key.class)
public class NativeFormDraft {
    @Id
    @Column(name = "security_no", nullable = false)
    private int securityNo;

    @Id
    @Column(name = "demographic_no", nullable = false)
    private int demographicNo;

    @Id
    @Column(name = "form_key", nullable = false, length = 128)
    private String formKey;

    @Id
    @Column(name = "base_source", nullable = false, length = 128)
    private String baseSource;

    @Id
    @Column(name = "base_id", nullable = false)
    private int baseId;

    @Column(name = "provider_no", nullable = false, length = 32)
    private String providerNo;

    @Column(name = "base_fingerprint", length = 64)
    private String baseFingerprint;

    @Column(name = "manifest_sha256", nullable = false, length = 32)
    private byte[] manifestSha256;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE)
    @Column(name = "opening_day", nullable = false)
    private LocalDate openingDay;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "kept_at", nullable = false)
    private LocalDateTime keptAt;

    @Column(name = "patch", nullable = false, columnDefinition = "LONGTEXT")
    private String patch;

    @Column(name = "lastUpdateUser", nullable = false, length = 100)
    private String lastUpdateUser;

    public record Key(int securityNo, int demographicNo, String formKey, String baseSource, int baseId) { }

    protected NativeFormDraft() { }
}
