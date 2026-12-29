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
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Stored release data. The database owns the audit timestamps. */
@Entity
@Table(name = "native_form_release")
public class NativeFormRelease {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "release_id", nullable = false)
    private Integer releaseId;

    @Column(name = "form_key", nullable = false, length = 128)
    private String formKey;

    @Column(name = "edition", nullable = false, length = 128)
    private String edition;

    @Column(name = "form_release", nullable = false, length = 64)
    private String formRelease;

    @Column(name = "specification", nullable = false, length = 32)
    private String specification;

    @Column(name = "language_tag", nullable = false, length = 35)
    private String languageTag;

    @Column(name = "label", nullable = false, length = 255)
    private String label;

    @Column(name = "access_policy", nullable = false, columnDefinition = "TEXT")
    private String accessPolicy;

    @Column(name = "manifest_sha256", nullable = false, length = 32)
    private byte[] manifestSha256;

    @Column(name = "lastUpdateUser", nullable = false, length = 100)
    private String lastUpdateUser;

    protected NativeFormRelease() { }

    public Integer releaseId() {
        return releaseId;
    }

    public String formKey() {
        return formKey;
    }

    public String edition() {
        return edition;
    }

    public String formRelease() {
        return formRelease;
    }

    public String specification() {
        return specification;
    }

    public String languageTag() {
        return languageTag;
    }

    public String label() {
        return label;
    }

    public String accessPolicy() {
        return accessPolicy;
    }

    public byte[] manifestSha256() {
        return manifestSha256;
    }
}
