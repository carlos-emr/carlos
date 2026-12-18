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
package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.util.Date;

@Entity
public class ProviderLabRoutingModel extends AbstractModel<Integer> {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    public ProviderLabRoutingModel() {
    }

    public ProviderLabRoutingModel(String providerNo, Integer labNo, String status, String comment, Date timestamp, String labType) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getComment() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public Integer getId() {
        return id;
    }

    public Integer getLabNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getLabType() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Integer getMrpDemographicNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getProviderNo() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public String getStatus() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public Date getTimestamp() {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setComment(String comment) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setLabNo(Integer labNo) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setLabType(String labType) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setMrpDemographicNo(Integer mrpDemographicNo) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setProviderNo(String providerNo) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setStatus(String status) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    public void setTimestamp(Date timestamp) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
