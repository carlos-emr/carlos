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
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import java.util.Date;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.FlowsheetDao;
import io.github.carlos_emr.carlos.commn.model.Flowsheet;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;

/**
 * Persists flowsheet configuration changes (enable/disable settings and uploaded definitions)
 * within short database transactions so callers can rebuild snapshots and compile Drools rules
 * after commit.
 *
 * @since 2027-01-01
 */
@Service
@Transactional
public class FlowsheetConfigPersistenceService {

    private final FlowsheetDao flowsheetDao;
    private final MeasurementTypeImportService measurementTypeImportService;

    /**
     * Creates a persistence service for flowsheet settings and uploaded XML definitions.
     *
     * @param flowsheetDao FlowsheetDao used to read, persist, and merge {@link Flowsheet} records
     * @param measurementTypeImportService MeasurementTypeImportService used to import types
     *        bundled with an uploaded flowsheet inside the same transaction
     */
    public FlowsheetConfigPersistenceService(FlowsheetDao flowsheetDao,
            MeasurementTypeImportService measurementTypeImportService) {
        this.flowsheetDao = flowsheetDao;
        this.measurementTypeImportService = measurementTypeImportService;
    }

    /**
     * Enables or disables a named flowsheet, creating an external tracking record when none exists.
     *
     * @param name String the internal flowsheet name
     * @param enabled boolean {@code true} to enable the flowsheet, {@code false} to disable it
     * @return Flowsheet the persisted or updated setting record
     */
    public Flowsheet setEnabled(String name, boolean enabled) {
        Flowsheet setting = flowsheetDao.findByName(name);
        if (setting == null) {
            setting = new Flowsheet();
            setting.setCreatedDate(new Date());
            setting.setEnabled(enabled);
            setting.setExternal(true);
            setting.setName(name);
            flowsheetDao.persist(setting);
        } else {
            setting.setEnabled(enabled);
            flowsheetDao.merge(setting);
        }
        return setting;
    }

    /**
     * Atomically imports any measurement types declared by an uploaded flowsheet XML root and
     * persists the uploaded {@link Flowsheet} record.
     *
     * @param name String the validated internal flowsheet name
     * @param xml String the validated flowsheet XML content
     * @param measurementRoot XmlElement parsed root containing {@code <measurement>} children,
     *        or {@code null} when the upload declares no measurement types
     * @return Flowsheet the persisted upload record
     */
    public Flowsheet persistUpload(String name, String xml, XmlElement measurementRoot) {
        if (measurementRoot != null) {
            measurementTypeImportService.importMeasurements(measurementRoot);
        }
        Flowsheet upload = new Flowsheet();
        upload.setName(name);
        upload.setContent(xml);
        upload.setCreatedDate(new Date());
        upload.setEnabled(true);
        upload.setExternal(false);
        flowsheetDao.persist(upload);
        return upload;
    }
}
