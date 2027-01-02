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
 * Modifications by CARLOS Contributors, 2026: derived from DxReference.jsp and DxReference.java.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Objects;

import jakarta.persistence.PersistenceException;

import org.apache.logging.log4j.Logger;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billings.ca.bc.service.BillingDiagnosisService;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles the immutable {@link DxReferenceViewModel} for {@code DxReference.jsp},
 * preserving the legacy picker's newest-first ordering (with null/invalid dates first)
 * and safe error handling without logging patient data.
 *
 * @since 2027-01-01
 */
@Service
public class DxReferenceViewModelAssembler {

    private static final Logger log = MiscUtils.getLogger();

    private static final Comparator<DatedDiagnosis> BY_DATE_ASC = (left, right) -> {
        Date a = left.date();
        Date b = right.date();
        if (b == null && a == null) {
            return 0;
        }
        if (b == null) {
            return -1;
        }
        if (a == null) {
            return 1;
        }
        return a.compareTo(b);
    };

    private final BillingDiagnosisService diagnosisService;

    /**
     * Creates the assembler backed by the managed billing diagnosis service.
     *
     * @param diagnosisService BillingDiagnosisService used to read recent diagnoses
     */
    public DxReferenceViewModelAssembler(BillingDiagnosisService diagnosisService) {
        this.diagnosisService = Objects.requireNonNull(diagnosisService);
    }

    /**
     * Loads and formats the patient's recent distinct billing diagnoses.
     *
     * @param demographicNo String patient identifier bound by the diagnosis query
     * @return DxReferenceViewModel containing ordered diagnosis entries
     */
    @Transactional(readOnly = true)
    public DxReferenceViewModel assemble(String demographicNo) {
        List<DatedDiagnosis> diagnoses = new ArrayList<>();
        try {
            for (BillingDiagnosisService.DiagnosisDto dto : diagnosisService.findRecentDiagnoses(demographicNo)) {
                Date parsed = UtilDateUtilities.StringToDate(dto.serviceDate(), "yyyyMMdd");
                diagnoses.add(new DatedDiagnosis(parsed, dto.code(), dto.description()));
            }
        } catch (DataAccessException | PersistenceException | TransactionException e) {
            Throwable cause = NestedExceptionUtils.getMostSpecificCause(e);
            log.error("Unable to read recent billing diagnoses ({}; cause={})",
                    e.getClass().getSimpleName(), cause.getClass().getSimpleName());
        }
        diagnoses.sort(Collections.reverseOrder(BY_DATE_ASC));
        Date now = Calendar.getInstance().getTime();
        List<DxReferenceViewModel.DxEntry> entries = diagnoses.stream()
                .map(entry -> new DxReferenceViewModel.DxEntry(entry.code(), entry.description(),
                        monthsBetween(entry.date(), now)))
                .toList();
        return new DxReferenceViewModel(entries);
    }

    private static int monthsBetween(Date start, Date end) {
        if (start == null || end == null) {
            return 0;
        }
        int months = 0;
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(start);
        while (calendar.getTime().before(end) || calendar.getTime().equals(end)) {
            calendar.add(Calendar.MONTH, 1);
            months++;
        }
        months--;
        return Math.max(months, 0);
    }

    private record DatedDiagnosis(Date date, String code, String description) {
    }
}
