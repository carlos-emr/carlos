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

package io.github.carlos_emr.carlos.dxresearch.service;

import io.github.carlos_emr.carlos.commn.dao.AbstractCodeSystemDao;
import io.github.carlos_emr.carlos.commn.dao.CodeSystemDaoResolver;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.apache.commons.lang3.EnumUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adds diagnoses to the disease registry of a patient and changes them. What belongs to one change, its audit entry
 * included, is stored completely or not at all.
 *
 * @since 2026-12-29
 */
@Service
@Transactional
public class DxRegistryService {

    /** What became of a change to a diagnosis. */
    public enum Result {
        SAVED,
        /** The patient has no such diagnosis. */
        NOT_FOUND,
        /** The typed beginning is no date, so nothing was changed. */
        UNREADABLE_DATE
    }

    /** Refuses a day the calendar does not have, where a lenient parser takes a day of the next month. */
    private static final DateTimeFormatter CALENDAR_DAY = DateTimeFormatter.ofPattern("uuuu-M-d", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    private final DxresearchDAO dxresearchDao;
    private final CodeSystemDaoResolver codeSystems;
    private final PartialDateDao partialDateDao;

    public DxRegistryService(DxresearchDAO dxresearchDao, CodeSystemDaoResolver codeSystems, PartialDateDao partialDateDao) {
        this.dxresearchDao = dxresearchDao;
        this.codeSystems = codeSystems;
        this.partialDateDao = partialDateDao;
    }

    /**
     * Adds a diagnosis to a patient. One that the patient has, resolved or not, becomes active again.
     *
     * @param codingSystem for example {@code icd9}
     * @return {@code false} if the coding system has no such code; nothing is stored then
     */
    public boolean add(LoggedInInfo user, int patient, String codingSystem, String code) {
        List<Dxresearch> known = dxresearchDao.findByDemographicNoResearchCodeAndCodingSystem(patient, code, codingSystem);
        for (Dxresearch entry : known) {
            Dxresearch diagnosis = dxresearchDao.findForUpdate(entry.getId());
            diagnosis.setStatus('A');
            saveChange(user, diagnosis);
        }
        if (!known.isEmpty()) {
            return true;
        }
        if (!hasCode(codingSystem, code)) {
            return false;
        }
        Dxresearch diagnosis = active(user, patient, codingSystem, code);
        dxresearchDao.persist(diagnosis);
        audit(user, LogConst.ADD, diagnosis);
        return true;
    }

    /**
     * Adds a diagnosis to a patient who does not have it as an active one. A resolved one stays as it is, beside the new one.
     *
     * @param codingSystem for example {@code icd9}
     * @return {@code false} if there is no such patient, or the patient has the diagnosis
     */
    public boolean addUnlessActive(LoggedInInfo user, int patient, String codingSystem, String code) {
        Dxresearch diagnosis = active(user, patient, codingSystem, code);
        if (dxresearchDao.persistActiveIfAbsent(diagnosis) == null) {
            return false;
        }
        audit(user, LogConst.ADD, diagnosis);
        return true;
    }

    /**
     * Changes a diagnosis of a patient.
     *
     * @param status {@code C} resolves the diagnosis and {@code D} deletes it. Any other text leaves the status
     * @param began  when an active diagnosis began: a day, or a month or year alone. Empty to leave it
     */
    public Result change(LoggedInInfo user, int patient, int diagnosisNo, String status, String began) {
        Dxresearch diagnosis = dxresearchDao.findForUpdate(diagnosisNo);
        if (diagnosis == null || !Integer.valueOf(patient).equals(diagnosis.getDemographicNo())) {
            return Result.NOT_FOUND;
        }
        if ("C".equals(status) || "D".equals(status)) {
            diagnosis.setStatus(status.charAt(0));
        } else if (diagnosis.getStatus() == 'A' && StringUtils.isNotBlank(began)) {
            String typed = began.trim().replace('/', '-');
            LocalDate firstDay = firstDay(typed);
            if (firstDay == null) {
                return Result.UNREADABLE_DATE;
            }
            diagnosis.setStartDate(java.sql.Date.valueOf(firstDay));
            partialDateDao.setPartialDate(typed, PartialDate.DXRESEARCH, diagnosis.getId(), PartialDate.DXRESEARCH_STARTDATE);
        }
        saveChange(user, diagnosis);
        return Result.SAVED;
    }

    private static Dxresearch active(LoggedInInfo user, int patient, String codingSystem, String code) {
        return new Dxresearch(patient, new Date(), new Date(), 'A', code, codingSystem, (byte) 0,
                user.getLoggedInProviderNo());
    }

    private boolean hasCode(String codingSystem, String code) {
        return EnumUtils.isValidEnum(AbstractCodeSystemDao.codingSystem.class, codingSystem)
                && codeSystems.resolve(codingSystem).findByCode(code) != null;
    }

    private void saveChange(LoggedInInfo user, Dxresearch diagnosis) {
        diagnosis.setUpdateDate(new Date());
        dxresearchDao.merge(diagnosis);
        audit(user, LogConst.UPDATE, diagnosis);
    }

    /** The patient's number makes the entry appear on the patient's own audit page. */
    private static void audit(LoggedInInfo user, String action, Dxresearch diagnosis) {
        LogAction.addLogStrict(user, action, "DX", String.valueOf(diagnosis.getId()),
                String.valueOf(diagnosis.getDemographicNo()), null);
    }

    /**
     * The day to store for a typed YYYY, YYYY-MM or YYYY-MM-DD (a one-digit month or day is read as
     * well), or {@code null} for any other text and for a date that does not exist.
     */
    private LocalDate firstDay(String typed) {
        String day = partialDateDao.getFullDate(typed);
        if (!day.matches("[1-9]\\d{3}-\\d{1,2}-\\d{1,2}")) { // NOSONAR javabugs:S2259 - getFullDate returns null only for null
            return null;
        }
        try {
            return LocalDate.parse(day, CALENDAR_DAY);
        } catch (DateTimeParseException noSuchDay) {
            return null;
        }
    }
}
