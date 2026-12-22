/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.olis.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Operator-loaded Ontario Health OLIS Test Request ({@code TR*}) nomenclature row mapped to
 * {@code olis_request_nomenclature}.
 *
 * @since 2026-12-20
 */
@Entity
@Table(name = "olis_request_nomenclature")
public class OlisRequestNomenclature extends AbstractModel<String> {

    private static final long serialVersionUID = 1L;

    @Id
    @Column(name = "code", nullable = false, length = 32)
    private String code;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "category", length = 128)
    private String category;

    @Column(name = "sort_key", length = 64)
    private String sortKey;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "nomenclature_version", length = 64)
    private String nomenclatureVersion;

    @Column(name = "lastUpdateUser", length = 16)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    /** Default JPA constructor. */
    public OlisRequestNomenclature() {
        // Required by JPA
    }

    @Override
    public String getId() {
        return code;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getSortKey() {
        return sortKey;
    }

    public void setSortKey(String sortKey) {
        this.sortKey = sortKey;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public String getNomenclatureVersion() {
        return nomenclatureVersion;
    }

    public void setNomenclatureVersion(String nomenclatureVersion) {
        this.nomenclatureVersion = nomenclatureVersion;
    }

    public String getLastUpdateUser() {
        return lastUpdateUser;
    }

    public void setLastUpdateUser(String lastUpdateUser) {
        this.lastUpdateUser = lastUpdateUser;
    }

    public Instant getLastUpdateDate() {
        return lastUpdateDate;
    }

    public void setLastUpdateDate(Instant lastUpdateDate) {
        this.lastUpdateDate = lastUpdateDate;
    }
}
