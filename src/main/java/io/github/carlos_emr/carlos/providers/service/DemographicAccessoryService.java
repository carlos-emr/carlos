/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 * The steps of the save come from providersavedemographicaccessory.jsp.
 */
package io.github.carlos_emr.carlos.providers.service;

import io.github.carlos_emr.carlos.commn.dao.DemographicAccessoryDao;
import io.github.carlos_emr.carlos.commn.model.DemographicAccessory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Stores a complete encounter accessory document for one patient. */
@Service
public class DemographicAccessoryService {
    private final DemographicAccessoryDao accessories;

    public DemographicAccessoryService(DemographicAccessoryDao accessories) {
        this.accessories = accessories;
    }

    /** The patient number is also the primary key. Keep lookup and replacement in the same transaction. */
    @Transactional
    public void save(int demographicNo, String content) {
        DemographicAccessory record = accessories.find(demographicNo);
        if (record == null) {
            record = new DemographicAccessory();
            record.setDemographicNo(demographicNo);
            record.setContent(content);
            accessories.persist(record);
        } else {
            record.setContent(content);
        }
    }
}
