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
 

package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import org.springframework.stereotype.Repository;

@Repository
public class HRMCategoryDao extends AbstractDaoImpl<HRMCategory> {

    public HRMCategoryDao() { super(HRMCategory.class); }

    public List<HRMCategory> findById(int id) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public List<HRMCategory> findAll() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public HRMCategory findBySubClassNameMnemonic(String sendingFacilityId, String subClassNameMnemonic) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public HRMCategory findBySubClassNameMnemonic(String subClassNameMnemonic) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    public List<HRMCategory> search(String q) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }
}
