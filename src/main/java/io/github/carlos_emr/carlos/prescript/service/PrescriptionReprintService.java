/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.prescript.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.PrescriptionDao;
import io.github.carlos_emr.carlos.commn.model.Prescription;

/**
 * Records that a prescription was printed again. The list of these prints stands with the prescription; the footer of
 * the printed page and the window with the earlier prints show it.
 *
 * @since 2026-12-31
 */
@Service
public class PrescriptionReprintService {

    /** The window with the earlier prints reads the list back in this form. */
    private static final DateTimeFormatter PRINTED_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final PrescriptionDao prescriptions;

    public PrescriptionReprintService(PrescriptionDao prescriptions) {
        this.prescriptions = prescriptions;
    }

    /** The caller has checked the right to the patient of the prescription. */
    @Transactional
    public void recordReprint(int scriptNo, String providerNo) {
        // Two windows can print at the same moment. The second one waits here and adds to what the first has stored.
        Prescription prescription = prescriptions.findForUpdate(scriptNo);
        if (prescription == null) {
            throw new IllegalStateException("The prescription is gone, so its reprint was not recorded");
        }
        String reprint = LocalDateTime.now().format(PRINTED_AT) + ";" + providerNo;
        prescription.setDatesReprinted(
                prescription.isReprinted() ? prescription.getDatesReprinted() + "," + reprint : reprint);
    }
}
