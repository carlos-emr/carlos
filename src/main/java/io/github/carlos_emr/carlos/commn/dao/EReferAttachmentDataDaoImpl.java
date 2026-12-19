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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import java.util.Date;
import org.springframework.stereotype.Repository;

@Repository
public class EReferAttachmentDataDaoImpl extends AbstractDaoImpl<EReferAttachmentData> implements EReferAttachmentDataDao {
    public EReferAttachmentDataDaoImpl() {
        super(EReferAttachmentData.class);
    }

    @Override
    public EReferAttachmentData getRecentByDocumentId(Integer docId, String type, Integer demographicNo, Date expiry) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public void removeFromPendingQueue(EReferAttachmentData data) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }

    @Override
    public int removeRecentByDocumentId(int docId, String type, int demographicNo, Date expiry) {
        throw new UnsupportedOperationException("Clean-Room v2 ABI stub");
    }
}
