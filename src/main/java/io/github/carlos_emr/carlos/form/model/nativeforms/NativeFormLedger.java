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

/** Stored ledger data. The database owns the audit timestamps. */
@Entity
@Table(name = "native_form_ledger")
@IdClass(NativeFormLedger.Key.class)
public class NativeFormLedger {
    @Id
    @Column(name = "native_table", nullable = false, length = 64)
    private String nativeTable;

    @Id
    @Column(name = "demographic_no", nullable = false)
    private int demographicNo;

    @Id
    @Column(name = "record_id", nullable = false)
    private int recordId;

    @Column(name = "form_key", nullable = false, length = 128)
    private String formKey;

    @Column(name = "edition", nullable = false, length = 128)
    private String edition;

    @Column(name = "manifest_sha256", nullable = false, length = 32)
    private byte[] manifestSha256;

    @Column(name = "origin", nullable = false, length = 12)
    private String origin;

    @Column(name = "security_no", nullable = false)
    private int securityNo;

    @Column(name = "provider_no", nullable = false, length = 32)
    private String providerNo;

    @Column(name = "editor_id", length = 36)
    private String editorId;

    @Column(name = "source_id")
    private Integer sourceId;

    @Column(name = "command_sha256", length = 32)
    private byte[] commandSha256;

    @Column(name = "lastUpdateUser", nullable = false, length = 100)
    private String lastUpdateUser;

    public record Key(String nativeTable, int demographicNo, int recordId) { }

    protected NativeFormLedger() { }

    public NativeFormLedger(String nativeTable, int demographicNo, int recordId, String formKey, String edition, byte[] manifestSha256,
            String origin, int securityNo, String providerNo, String editorId, Integer sourceId, byte[] commandSha256) {
        this.nativeTable = nativeTable;
        this.demographicNo = demographicNo;
        this.recordId = recordId;
        this.formKey = formKey;
        this.edition = edition;
        this.manifestSha256 = manifestSha256;
        this.origin = origin;
        this.securityNo = securityNo;
        this.providerNo = providerNo;
        this.editorId = editorId;
        this.sourceId = sourceId;
        this.commandSha256 = commandSha256;
        this.lastUpdateUser = providerNo;
    }

    public String nativeTable() {
        return nativeTable;
    }

    public int demographicNo() {
        return demographicNo;
    }

    public int recordId() {
        return recordId;
    }

    public String formKey() {
        return formKey;
    }

    public String edition() {
        return edition;
    }

    public byte[] manifestSha256() {
        return manifestSha256;
    }

    public String origin() {
        return origin;
    }

    public int securityNo() {
        return securityNo;
    }

    public String providerNo() {
        return providerNo;
    }

    public String editorId() {
        return editorId;
    }

    public Integer sourceId() {
        return sourceId;
    }

    public byte[] commandSha256() {
        return commandSha256;
    }
}
