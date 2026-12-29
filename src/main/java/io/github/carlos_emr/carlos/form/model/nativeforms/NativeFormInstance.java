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

/** Stored instance data. The database owns the audit timestamps. */
@Entity
@Table(name = "native_form_instance")
public class NativeFormInstance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "instance_id", nullable = false)
    private Integer instanceId;

    @Column(name = "demographic_no", nullable = false)
    private int demographicNo;

    @Column(name = "form_key", nullable = false, length = 128)
    private String formKey;

    @Column(name = "provider_no", nullable = false, length = 32)
    private String providerNo;

    @Column(name = "security_no", nullable = false)
    private int securityNo;

    @Column(name = "appointment_no")
    private Integer appointmentNo;

    @JdbcTypeCode(SqlTypes.LOCAL_DATE_TIME)
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "source_key", length = 128)
    private String sourceKey;

    @Column(name = "source_record_id")
    private Integer sourceRecordId;

    @Column(name = "lastUpdateUser", nullable = false, length = 100)
    private String lastUpdateUser;

    protected NativeFormInstance() { }

    public NativeFormInstance(int demographicNo, String formKey, String providerNo, int securityNo, Integer appointmentNo,
            LocalDateTime createdAt, String sourceKey, Integer sourceRecordId) {
        this.demographicNo = demographicNo;
        this.formKey = formKey;
        this.providerNo = providerNo;
        this.securityNo = securityNo;
        this.appointmentNo = appointmentNo;
        this.createdAt = createdAt;
        this.sourceKey = sourceKey;
        this.sourceRecordId = sourceRecordId;
        this.lastUpdateUser = providerNo;
    }

    public Integer instanceId() {
        return instanceId;
    }
}
