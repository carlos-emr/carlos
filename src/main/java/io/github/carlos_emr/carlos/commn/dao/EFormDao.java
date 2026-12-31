/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.EForm;

public interface EFormDao extends AbstractDao<EForm> {

    List<EFormListingRow> findLibraryInGroup(Boolean current, String group, String sort);

    public enum EFormSortOrder {
        DATE, NAME, SUBJECT, FILE_NAME;
    }

    public EForm findByName(String name);

    public List<EForm> findByNameSimilar(String name);

    int DEFAULT_MAX_SYNC_IMAGE_SCAN_ROWS = 10_000;

    enum ImageReferenceStatus {
        UNUSED,
        REFERENCED,
        SCAN_LIMIT_EXCEEDED
    }

    public EForm findById(Integer formId);

    /** The form, locked until the transaction of the caller ends; null if there is none. */
    EForm findForUpdate(Integer id);

    /**
     * Persists a new active template when its name is unused, or returns the existing active
     * template on an exact idempotent retry of a PDF-page create. Returns null if another active
     * template already holds the name.
     */
    EForm createActiveTemplate(EForm candidate, boolean allowIdempotentRetry);

    /** Updates only the name and HTML of an active, unchanged visual template under a row lock. */
    boolean updateActiveTemplate(Integer id, String baseName, String baseFingerprint, String name, String html);

    /** Checks all templates, including retired versions, without scanning filed patient forms. */
    boolean referencesTemplateImage(String filename);

    /** Checks all templates and saved eForm snapshots, including retired versions. */
    boolean referencesImage(String filename);

    /**
     * Checks templates and filed snapshots (bounded by createdDate minus clock-skew buffer when
     * known, plus null-dated legacy rows), refusing synchronous full scans above maxSyncScanRows.
     */
    ImageReferenceStatus checkImageReferences(String filename, java.time.LocalDate createdDate, int maxSyncScanRows);

    public List<EForm> findAll(Boolean current);

    /**
     * @param current Boolean status to select, or null for current and retired templates
     * @param sortOrder EFormSortOrder for the listing, or null for the database order
     * @return matching templates in the requested order
     */
    List<EForm> findAll(Boolean current, EFormSortOrder sortOrder);

    public List<EForm> findByStatus(boolean status);

    public List<EForm> findByStatus(boolean status, EFormSortOrder sortOrder);

    public Integer findMaxIdForActiveForm(String formName);

    public Long countFormsOtherThanSpecified(String formName, Integer id);

    public List<EForm> getEfromInGroupByGroupName(String groupName);
}
