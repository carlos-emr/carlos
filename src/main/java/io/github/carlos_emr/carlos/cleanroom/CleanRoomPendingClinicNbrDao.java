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
package io.github.carlos_emr.carlos.cleanroom;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import java.util.ArrayList;
import org.springframework.stereotype.Repository;

@Repository
public class CleanRoomPendingClinicNbrDao extends AbstractDaoImpl<ClinicNbr> implements ClinicNbrDao {
    public CleanRoomPendingClinicNbrDao() {
        super(ClinicNbr.class);
    }

    @Override
    public int addEntry(String nbrValue, String nbrString) {
        throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }

    @Override
    public ArrayList<ClinicNbr> findAll() {
        throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }

    @Override
    public Integer removeEntry(Integer id) {
        throw new UnsupportedOperationException("Clean-Room v2 pending batch implementation");
    }
}
