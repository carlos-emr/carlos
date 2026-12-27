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

/** Stored delivery data. The database owns the audit timestamps. */
@Entity
@Table(name = "native_form_delivery")
public class NativeFormDelivery {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "delivery_id", nullable = false)
    private Integer deliveryId;

    @Column(name = "receipt_id", nullable = false, length = 36)
    private String receiptId;

    @Column(name = "effect_key", nullable = false, length = 128)
    private String effectKey;

    @Column(name = "operation", nullable = false, length = 128)
    private String operation;

    @Column(name = "demographic_no", nullable = false)
    private int demographicNo;

    @Column(name = "security_no", nullable = false)
    private int securityNo;

    @Column(name = "provider_no", nullable = false, length = 32)
    private String providerNo;

    @Column(name = "record_source", length = 128)
    private String recordSource;

    @Column(name = "record_id")
    private Integer recordId;

    @Column(name = "delivery_state", nullable = false, length = 16)
    private String deliveryState;

    @Column(name = "command_sha256", nullable = false, length = 32)
    private byte[] commandSha256;

    @Column(name = "payload", columnDefinition = "LONGTEXT")
    private String payload;

    @Column(name = "result", columnDefinition = "LONGTEXT")
    private String result;

    @Column(name = "lastUpdateUser", nullable = false, length = 100)
    private String lastUpdateUser;

    protected NativeFormDelivery() { }

    public NativeFormDelivery(String receiptId, String effectKey, String operation, int demographicNo, int securityNo,
            String providerNo, String recordSource, Integer recordId, String deliveryState, byte[] commandSha256, String payload,
            String result) {
        this.receiptId = receiptId;
        this.effectKey = effectKey;
        this.operation = operation;
        this.demographicNo = demographicNo;
        this.securityNo = securityNo;
        this.providerNo = providerNo;
        this.recordSource = recordSource;
        this.recordId = recordId;
        this.deliveryState = deliveryState;
        this.commandSha256 = commandSha256;
        this.payload = payload;
        this.result = result;
        this.lastUpdateUser = providerNo;
    }

    public Integer deliveryId() {
        return deliveryId;
    }

    public String receiptId() {
        return receiptId;
    }

    public String effectKey() {
        return effectKey;
    }

    public String operation() {
        return operation;
    }

    public int demographicNo() {
        return demographicNo;
    }

    public int securityNo() {
        return securityNo;
    }

    public String providerNo() {
        return providerNo;
    }

    public String recordSource() {
        return recordSource;
    }

    public Integer recordId() {
        return recordId;
    }

    public String deliveryState() {
        return deliveryState;
    }

    public byte[] commandSha256() {
        return commandSha256;
    }

    public String payload() {
        return payload;
    }

    public String result() {
        return result;
    }
}
