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
 

package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpServletRequest;

public class EctDisplayHRM2Action extends EctDisplayAction {

     
    public EctDisplayHRM2Action() { this(SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(OscarLogDao.class)); }

     
    public EctDisplayHRM2Action(SecurityInfoManager securityInfoManager,
            OscarLogDao oscarLogDao) { super(securityInfoManager); }

    public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO Dao) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

     
    public static String earlierVersionsParameter(Object earlierVersions) { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

    @Override
    public String getCmd() { throw new UnsupportedOperationException("Clean-Room v2 ABI stub"); }

}
