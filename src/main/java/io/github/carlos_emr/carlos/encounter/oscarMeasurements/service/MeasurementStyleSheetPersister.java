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
 * <p>
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.MeasurementCSSLocationDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementCSSLocation;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Collection;

/** Stores the style sheets for the pages of the measurement groups, each one a file and a row with its name. */
@Service
@Transactional
public class MeasurementStyleSheetPersister {

    private static final Logger LOG = MiscUtils.getLogger();

    private final MeasurementCSSLocationDao styleSheets;
    private final MeasurementGroupStyleDao groups;

    public MeasurementStyleSheetPersister(MeasurementCSSLocationDao styleSheets, MeasurementGroupStyleDao groups) {
        this.styleSheets = styleSheets;
        this.groups = groups;
    }

    /**
     * Stores the file under a name that no style sheet has yet.
     *
     * @return false if the clinic has a style sheet of this name
     * @throws IOException if the file cannot be stored, also because one of this name is in the folder; then the style
     *         sheet is not stored either
     */
    @Transactional(rollbackFor = IOException.class)
    public boolean add(String fileName, MultipartFile file) throws IOException {
        if (!styleSheets.findByLocation(fileName).isEmpty()) {
            return false;
        }
        File folder = folder();
        Files.createDirectories(folder.toPath());
        MeasurementCSSLocation styleSheet = new MeasurementCSSLocation();
        styleSheet.setLocation(fileName);
        styleSheets.persist(styleSheet);
        try (InputStream content = file.getInputStream()) {
            Files.copy(content, PathValidationUtils.validatePath(fileName, folder).toPath());
        }
        return true;
    }

    /** Lets the pages of a group use the style sheet. */
    public void assign(String groupName, int styleSheetId) {
        for (MeasurementGroupStyle group : groups.findByGroupName(groupName)) {
            group.setCssId(styleSheetId);
        }
    }

    /**
     * Deletes the style sheets, or none of them if a group still uses one. The entries of groups that point to one that
     * is gone already go as well.
     *
     * @return the file name of the first one that is in use, null if all are deleted
     */
    public String delete(Collection<Integer> ids) {
        for (Integer id : ids) {
            MeasurementCSSLocation styleSheet = styleSheets.find(id);
            if (styleSheet != null && !groups.findByCssId(id).isEmpty()) {
                return styleSheet.getLocation();
            }
        }
        for (Integer id : ids) {
            MeasurementCSSLocation styleSheet = styleSheets.find(id);
            if (styleSheet == null) {
                groups.findByCssId(id).forEach(group -> groups.remove(group.getId()));
            } else {
                styleSheets.remove(id);
                deleteFileAfterCommit(styleSheet.getLocation());
            }
        }
        return null;
    }

    /** As long as the file is there, no other one can be uploaded under its name. */
    private static void deleteFileAfterCommit(String fileName) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    Files.deleteIfExists(PathValidationUtils.validatePath(
                            PathValidationUtils.validatePathComponent(fileName, "styleSheet"), folder()).toPath());
                } catch (IOException | RuntimeException failure) {
                    LOG.warn("The file of a measurement style sheet is still there: {}", LogSafe.exceptionTrace(failure));
                }
            }
        });
    }

    private static File folder() {
        return PathValidationUtils.resolveConfiguredDirectory(
                CarlosProperties.getInstance().getProperty("oscarMeasurement_css_upload_path"), "style sheets");
    }
}
