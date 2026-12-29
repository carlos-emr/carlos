/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service encapsulating clinician label updates on HL7 laboratory results.
 *
 * @since 2026-12-19
 */
@Service
public class Hl7LabLabelService {

    private final Hl7TextInfoDao hl7TextInfoDao;

    /**
     * Constructs the service with its HL7 metadata repository.
     *
     * @param hl7TextInfoDao Hl7TextInfoDao HL7 metadata repository
     */
    @Autowired
    public Hl7LabLabelService(Hl7TextInfoDao hl7TextInfoDao) {
        this.hl7TextInfoDao = hl7TextInfoDao;
    }

    /**
     * Persists the given clinician-entered label on the specified HL7 lab report without logging
     * the label text.
     *
     * @param labNo int validated positive HL7 lab identifier
     * @param label String non-blank label text
     */
    @Transactional
    public void updateLabLabel(int labNo, String label) {
        hl7TextInfoDao.createUpdateLabelByLabNumber(label, labNo);
    }

    /**
     * Takes the label off the specified HL7 lab report.
     *
     * @param labNo int validated positive HL7 lab identifier
     */
    @Transactional
    public void removeLabLabel(int labNo) {
        hl7TextInfoDao.createUpdateLabelByLabNumber("", labNo);
    }
}
