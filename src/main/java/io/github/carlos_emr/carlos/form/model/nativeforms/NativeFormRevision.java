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
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Stored revision data. The database owns the audit timestamps. */
@Entity
@Table(name = "native_form_revision")
public class NativeFormRevision {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "revision_id", nullable = false)
    private Integer revisionId;

    @Column(name = "instance_id", nullable = false)
    private int instanceId;

    @Column(name = "demographic_no", nullable = false)
    private int demographicNo;

    @Column(name = "revision_no", nullable = false)
    private int revisionNo;

    @Column(name = "previous_no")
    private Integer previousNo;

    @Column(name = "source_key", length = 128)
    private String sourceKey;

    @Column(name = "source_record_id")
    private Integer sourceRecordId;

    @Column(name = "release_id", nullable = false)
    private int releaseId;

    @Column(name = "provider_no", nullable = false, length = 32)
    private String providerNo;

    @Column(name = "security_no", nullable = false)
    private int securityNo;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt;

    @Column(name = "submission", nullable = false, length = 128)
    private String submission;

    @Column(name = "is_complete", nullable = false)
    private boolean isComplete;

    @Column(name = "language_tag", nullable = false, length = 35)
    private String languageTag;

    @Column(name = "snapshot", nullable = false, columnDefinition = "LONGTEXT")
    private String snapshot;

    @Column(name = "snapshot_sha256", nullable = false, length = 32)
    private byte[] snapshotSha256;

    @Column(name = "lastUpdateUser", nullable = false, length = 100)
    private String lastUpdateUser;

    protected NativeFormRevision() { }

    public NativeFormRevision(int instanceId, int demographicNo, int revisionNo, Integer previousNo, String sourceKey,
            Integer sourceRecordId, int releaseId, String providerNo, int securityNo, LocalDateTime recordedAt, String submission,
            boolean isComplete, String languageTag, String snapshot, byte[] snapshotSha256) {
        this.instanceId = instanceId;
        this.demographicNo = demographicNo;
        this.revisionNo = revisionNo;
        this.previousNo = previousNo;
        this.sourceKey = sourceKey;
        this.sourceRecordId = sourceRecordId;
        this.releaseId = releaseId;
        this.providerNo = providerNo;
        this.securityNo = securityNo;
        this.recordedAt = recordedAt;
        this.submission = submission;
        this.isComplete = isComplete;
        this.languageTag = languageTag;
        this.snapshot = snapshot;
        this.snapshotSha256 = snapshotSha256;
        this.lastUpdateUser = providerNo;
    }

    public Integer revisionId() {
        return revisionId;
    }
}
