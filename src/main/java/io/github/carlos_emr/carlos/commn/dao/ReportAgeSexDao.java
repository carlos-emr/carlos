/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.time.LocalDate;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.ReportAgeSex;

public interface ReportAgeSexDao extends AbstractDao<ReportAgeSex> {
    List<ReportAgeSex> findBeforeReportDate(Date reportDate);

    void deleteAllByDate(Date reportDate);

    /**
     * Replaces the whole working table of the Age-Sex report with one row for each patient born in
     * 1800 or later, in one transaction. The rows are removed whatever their date, because the count
     * queries do not look at it: a row that stays is counted again.
     *
     * @param clinicDate LocalDate the clinic's date, for the report date and for the age in completed
     *                   years (age increments on the birthday). The database's own date can be another
     *                   day when the server runs in another time zone.
     */
    void rebuild(LocalDate clinicDate);

    /**
     * Counts a provider's active patients whose roster status is not the given one. A patient without
     * a roster status is one of them.
     *
     * @param dateStarted Date only patients who joined on or after this day, or {@code null} for no limit
     * @param dateEnded Date only patients who joined on or before this day, or {@code null} for no limit.
     *                  A patient without a date joined is in no limited range.
     */
    Long count_reportagesex_noroster(String roster, String sex, String providerNo, int minAge, int maxAge, Date dateStarted, Date dateEnded);

    /**
     * Counts a provider's active patients by roster status ({@code "%"} for all, with or without one).
     *
     * @param startDate Date only patients who joined on or after this day, or {@code null} for no limit
     * @param endDate Date only patients who joined on or before this day, or {@code null} for no limit.
     *                A patient without a date joined is in no limited range.
     */
    Long count_reportagesex(String roster, String sex, String providerNo, int minAge, int maxAge, Date startDate, Date endDate);

    /**
     * Counts the patients of {@link #count_reportagesex} that a date range leaves out because they
     * have no date joined.
     */
    Long countWithoutDateJoined(String roster, String providerNo);

    /**
     * Counts the patients of {@link #count_reportagesex_noroster} that a date range leaves out because
     * they have no date joined.
     */
    Long countNotRosteredWithoutDateJoined(String roster, String providerNo);
}
