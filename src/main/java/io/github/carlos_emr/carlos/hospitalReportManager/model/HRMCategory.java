/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * Clean-Room v2 ABI placeholder/stub (zero legacy implementation).
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
 

package io.github.carlos_emr.carlos.hospitalReportManager.model;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;

@Entity
public class HRMCategory extends AbstractModel<Integer> {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;
    private String categoryName;
    private String subClassNameMnemonic;
    private String sendingFacilityId;

    public HRMCategory() {}

    @Override
    public Integer getId() { return null; }

    public String getCategoryName() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setCategoryName(String categoryName) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public String getSubClassNameMnemonic() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setSubClassNameMnemonic(String subClassNameMnemonic) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public String getSendingFacilityId() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public void setSendingFacilityId(String sendingFacilityId) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

}
