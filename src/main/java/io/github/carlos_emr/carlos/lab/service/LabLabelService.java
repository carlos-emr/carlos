/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service persisting clinician-supplied HL7 lab labels without logging PHI.
 *
 * @since 2026-12-18
 */
@Service
public class LabLabelService {

    private final Hl7TextInfoDao hl7TextInfoDao;

    public LabLabelService() {
        this(SpringUtils.getBean(Hl7TextInfoDao.class));
    }

    @Autowired
    public LabLabelService(Hl7TextInfoDao hl7TextInfoDao) {
        this.hl7TextInfoDao = hl7TextInfoDao;
    }

    /**
     * Persists a validated, non-blank label for the given positive HL7 lab number.
     *
     * @param labNo int positive HL7 lab identifier
     * @param label String non-blank clinician label text
     */
    @Transactional
    public void updateLabel(int labNo, String label) {
        hl7TextInfoDao.createUpdateLabelByLabNumber(label, labNo);
    }
}
