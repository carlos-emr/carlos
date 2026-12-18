/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * Clean-Room v2 minimal Tier B ABI stub (zero legacy implementation).
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.util.Date;

@Entity
public class HRMDocumentSubClass extends AbstractModel<Integer> {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public HRMDocumentSubClass() {
    }

    public Integer getHrmDocumentId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public Integer getId() {
        return id;
    }

    public String getSendingFacilityId() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSubClass() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Date getSubClassDateTime() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSubClassDescription() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getSubClassMnemonic() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public boolean isActive() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setActive(boolean active) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setHrmDocumentId(Integer hrmDocumentId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setSendingFacilityId(String sendingFacilityId) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
