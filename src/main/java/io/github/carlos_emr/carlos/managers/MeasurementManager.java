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

package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.File;
import java.net.URL;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.function.UnaryOperator;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;

/**
 * Service interface for high-level measurement operations in OpenO EMR.
 * This manager provides business logic layer operations for clinical measurements,
 * abstracting complex database operations and providing security-aware access to measurement data.
 * 
 * <p>The MeasurementManager serves as the primary business service for:</p>
 * <ul>
 *   <li><strong>Data retrieval</strong>: Security-aware measurement queries with proper authorization</li>
 *   <li><strong>Data creation</strong>: Adding new measurements with validation and audit trails</li>
 *   <li><strong>Integration support</strong>: Methods for measurement mapping and external system integration</li>
 *   <li><strong>Flowsheet management</strong>: Dynamic flowsheet generation and HTML template handling</li>
 *   <li><strong>Configuration management</strong>: Measurement-related property and setting management</li>
 * </ul>
 * 
 * <p>All methods require {@link LoggedInInfo} for security context and audit logging,
 * ensuring that measurement access is properly authenticated and authorized according to
 * healthcare privacy requirements.</p>
 * 
 * <p>Common usage patterns:</p>
 * <pre>{@code
 * // Get measurements with security context
 * List<Measurement> measurements = measurementManager.getMeasurementByType(
 *     loggedInInfo, demographicId, Arrays.asList("BP", "WT"));
 * 
 * // Add new measurement with audit trail
 * Measurement newMeasurement = new Measurement();
 * // ... set measurement properties
 * Measurement saved = measurementManager.addMeasurement(loggedInInfo, newMeasurement);
 * 
 * // Get recent measurements for patient
 * List<Measurement> recent = measurementManager.getMeasurementByDemographicIdAfter(
 *     loggedInInfo, demographicId, thirtyDaysAgo);
 * }</pre>
 * 
 * @since 2006
 * @see Measurement
 * @see MeasurementMap  
 * @see io.github.carlos_emr.carlos.commn.dao.MeasurementDao
 * @see MeasurementManagerImpl
 */
public interface MeasurementManager {

    /**
     * Retrieves measurements created after a specific date with security authorization.
     * Supports pagination for large datasets and incremental synchronization scenarios.
     * 
     * @param loggedInInfo LoggedInInfo security context for authorization and audit
     * @param updatedAfterThisDateExclusive Date cutoff date (exclusive) for measurement creation
     * @param itemsToReturn int maximum number of measurements to return
     * @return List<Measurement> measurements created after the specified date
     */
    public List<Measurement> getCreatedAfterDate(LoggedInInfo loggedInInfo, Date updatedAfterThisDateExclusive,
                                                 int itemsToReturn);

    /** Reads the next visible SOAP sync page, including any tie at its final timestamp. */
    List<Measurement> getCreatedAfterDateForSync(LoggedInInfo caller, Date after, int limit,
            java.util.function.Function<List<Measurement>, List<Measurement>> visible);

    /**
     * Retrieves a single measurement by ID with proper security authorization.
     * 
     * @param loggedInInfo LoggedInInfo security context for authorization and audit
     * @param id Integer the measurement ID to retrieve
     * @return Measurement the requested measurement, or null if not found or not authorized
     */
    public Measurement getMeasurement(LoggedInInfo loggedInInfo, Integer id);

    /**
     * Retrieves measurements of specific types for a patient with security authorization.
     * Essential method for clinical workflows requiring specific measurement categories.
     * 
     * @param loggedInInfo LoggedInInfo security context for authorization and audit
     * @param id Integer the patient's demographic ID
     * @param types List<String> measurement type codes to retrieve (e.g., ["BP", "WT", "HT"])
     * @return List<Measurement> measurements of the specified types for the patient
     */
    public List<Measurement> getMeasurementByType(LoggedInInfo loggedInInfo, Integer id, List<String> types);

    /**
     * Retrieves measurements for a patient updated after a specific date.
     * Useful for tracking measurement changes and synchronization workflows.
     * 
     * @param loggedInInfo LoggedInInfo security context for authorization and audit
     * @param demographicId Integer the patient's demographic ID
     * @param updateAfter Date cutoff date for measurement updates
     * @return List<Measurement> measurements for the patient updated after the date
     */
    public List<Measurement> getMeasurementByDemographicIdAfter(LoggedInInfo loggedInInfo, Integer demographicId,
                                                                Date updateAfter);

    /**
     * Retrieves all measurement mapping configurations for laboratory integration.
     * Returns mappings between internal measurement types and external codes (LOINC, etc.).
     * 
     * @return List<MeasurementMap> all configured measurement mappings
     */
    public List<MeasurementMap> getMeasurementMaps();

    /**
     * Adds a new measurement to the system with security validation and audit logging.
     * Performs validation, authorization checks, and maintains audit trails.
     * 
     * @param loggedInInfo LoggedInInfo security context for authorization and audit
     * @param measurement Measurement the measurement data to add
     * @return Measurement the persisted measurement with generated ID and audit information
     * @throws SecurityException if user lacks permission to add measurements for this patient
     */
    public Measurement addMeasurement(LoggedInInfo loggedInInfo, Measurement measurement);

    /**
     * Adds the measurement unless the patient already has an identical active reading from the same
     * provider: the exact same (case-sensitive) provider, type, measuring instruction, value,
     * comments and {@code dateObserved}. When an identical active reading already exists, records a
     * patient-scoped audit entry and returns that stored reading without inserting a duplicate. When
     * an identical reading exists only in the archive, throws {@link ArchivedReadingConflict}.
     *
     * <p>The lookup and insert run in a {@code READ_COMMITTED} read-write transaction under the
     * patient's scalar primary-key lock (callers require a read-write transaction with effective JDBC
     * isolation {@code READ_COMMITTED}; read-only {@code READ_COMMITTED}, read-write
     * {@code READ_UNCOMMITTED}, {@code REPEATABLE_READ}, and {@code SERIALIZABLE} transactions are
     * rejected with {@link org.springframework.transaction.IllegalTransactionStateException}), so
     * overlapping identical requests store one reading without locking joined provider or merge rows.</p>
     *
     * @param loggedInInfo LoggedInInfo security context for patient audit logging
     * @param measurement Measurement transient reading to add ({@code id} must be {@code null});
     *                    non-null {@code dateObserved} and {@code createDate} values are normalized
     *                    to whole-second database {@code DATETIME} wall-clock precision
     * @return Measurement the newly persisted measurement, or the identical active measurement already stored
     * @throws NullPointerException if {@code loggedInInfo} or {@code measurement} is {@code null}
     * @throws IllegalArgumentException if {@code measurement} is non-transient, its patient does not
     *                                  exist, required fields are missing or invalid, {@code providerNo}
     *                                  exceeds 6 printable characters, or timestamps fall outside the
     *                                  supported database {@code DATETIME} range
     * @throws ArchivedReadingConflict when the identical reading exists only in the archive
     * @throws org.springframework.transaction.IllegalTransactionStateException if no active read-write
     *         {@code READ_COMMITTED} transaction is present
     * @since 2026-11-28
     */
    public Measurement addMeasurementUnlessStored(LoggedInInfo loggedInInfo, Measurement measurement);

    /**
     * Resolves the effective wall-clock {@link java.util.TimeZone} used by the persistence layer
     * when binding and reading {@code DATETIME} columns.
     *
     * @return java.util.TimeZone the persistence layer's {@code DATETIME} timezone
     * @since 2026-11-28
     */
    default java.util.TimeZone getDatabaseTimeZone() {
        return java.util.TimeZone.getDefault();
    }

    /** A dated retry must not recreate a retired reading. */
    final class ArchivedReadingConflict extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /** The requested reading was already archived or has associated data requiring source-specific correction. */
    final class CorrectionConflict extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /**
     * Prepare a validated replacement under the patient and reading locks, then archive, replace and audit atomically.
     * @param caller authorized clinician making the correction
     * @param patient authorized patient
     * @param id original reading id
     * @param prepare constructs a new reading from the original without mutating it
     * @return the replacement or null if the original does not belong to this patient
     * @throws CorrectionConflict if the reading is already retired or linked to external data
     */
    default Measurement correctMeasurement(LoggedInInfo caller, int patient, int id,
                                           UnaryOperator<Measurement> prepare) {
        throw new UnsupportedOperationException("This manager cannot correct measurements atomically");
    }

    public List<Measurement> getMeasurementsByProgramProviderDemographicDate(LoggedInInfo loggedInInfo,
                                                                             Integer programId, String providerNo, Integer demographicId, Calendar updatedAfterThisDateExclusive,
                                                                             int itemsToReturn);

    /**
     * Retrieves HTML template content for measurement flowsheet display groups.
     * Used for dynamic flowsheet rendering based on measurement group configurations.
     * 
     * @param groupName String the measurement group name to get HTML template for
     * @return String HTML template content, or null if group not found
     */
    public String getDShtml(String groupName);

    /**
     * Checks if a measurement-related property exists in the system configuration.
     * 
     * @param prop String the property name to check
     * @return boolean true if the property exists, false otherwise
     */
    public boolean isProperty(String prop);

    /**
     * Finds the internal ID for a measurement group by name.
     * Used for measurement group management and flowsheet organization.
     * 
     * @param groupName String the measurement group name
     * @return String the group ID, or null if not found
     */
    public String findGroupId(String groupName);

    /**
     * Adds or updates HTML template for a measurement group.
     * Used for customizing flowsheet displays and measurement presentations.
     * 
     * @param groupName String the measurement group name
     * @param dsHTML String the HTML template content for the group
     */
    public void addMeasurementGroupDS(String groupName, String dsHTML);

    /**
     * Removes HTML template for a measurement group.
     * Cleans up custom flowsheet configurations.
     * 
     * @param propKey String the property key identifying the group template to remove
     */
    public void removeMeasurementGroupDS(String propKey);

    /**
     * Retrieves the latest measurements for a patient observed after a specific date.
     * Returns the most recent measurement for each type, filtered by observation date.
     * 
     * @param loggedInInfo LoggedInInfo security context for authorization and audit
     * @param demographicId Integer the patient's demographic ID
     * @param observedDate Date cutoff date for clinical observation (not system entry)
     * @return List<Measurement> latest measurements observed after the specified date
     */
    public List<Measurement> getLatestMeasurementsByDemographicIdObservedAfter(LoggedInInfo loggedInInfo, Integer demographicId, Date observedDate);

    /**
     * Retrieves all available flowsheet HTML template files from the system.
     * Scans both configured directories and default resource locations for templates.
     * 
     * @return List<String> list of available HTML template filenames
     */
    public static List<String> getFlowsheetDsHTML() {
        List<String> dsHtml = new ArrayList<String>();
        String path_set_by_property = CarlosProperties.getInstance().getProperty("MEASUREMENT_DS_HTML_DIRECTORY");

        if (path_set_by_property != null) {
            File[] files1 = PathValidationUtils.resolveConfiguredDirectory(path_set_by_property, "measurement resource path").listFiles();

            // listFiles() returns null if the directory is missing or unreadable (I/O error).
            if (files1 != null) {
                for (File file1 : files1) {
                    if (file1.isFile()) {
                        dsHtml.add(file1.getName());
                    }
                }
            } else {
                // Surface a misconfigured/unreadable flowsheet directory: otherwise the list silently
                // comes back short and the cause is undiagnosable.
                MiscUtils.getLogger().warn("Configured flowsheet directory missing or unreadable: {}",
                        LogSafe.sanitize(path_set_by_property));
            }
        }

        URL path_of_resource = MeasurementFlowSheet.class.getClassLoader()
                .getResource("/oscar/encounter/oscarMeasurements/flowsheets/html/");
        // getResource() returns null when the flowsheet HTML resource directory is absent from the classpath.
        if (path_of_resource != null) {
            File[] files2 = PathValidationUtils.resolveConfiguredDirectory(path_of_resource.getPath(), "measurement resource path").listFiles();

            if (files2 != null) {
                for (File file2 : files2) {
                    if (file2.isFile()) {
                        dsHtml.add(file2.getName());
                    }
                }
            } else {
                MiscUtils.getLogger().warn("Bundled flowsheet resource directory unreadable: {}",
                        LogSafe.sanitize(path_of_resource.getPath()));
            }
        }

        return dsHtml;
    }

    /**
     * Retrieves the value of a measurement-related system property.
     * Provides access to configuration values stored in the properties system.
     * 
     * @param prop String the property name to retrieve
     * @return String the property value, or null if property not found
     */
    public static String getPropertyValue(String prop) {
        PropertyDao propertyDao = (PropertyDao) SpringUtils.getBean(PropertyDao.class);
        Property p = propertyDao.checkByName(prop);
        // checkByName returns null for an unknown key; honour the documented null result instead of an NPE.
        return p == null ? null : p.getValue();
    }

    /**
     * Returns {@code true} when {@code text} contains unpaired UTF-16 surrogates or ASCII control
     * characters prohibited in clinical measurement fields.
     *
     * @param text String candidate field value (must not be {@code null})
     * @param allowLineWhitespace boolean {@code true} to permit {@code \t}, {@code \n}, and {@code \r}
     * @return boolean {@code true} if any disallowed character or unpaired surrogate is present
     * @since 2026-11-28
     */
    public static boolean containsDisallowedTextCharacters(String text, boolean allowLineWhitespace) {
        int index = 0;
        while (index < text.length()) {
            char ch = text.charAt(index);
            if (Character.isHighSurrogate(ch)) {
                if (index + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(index + 1))) {
                    return true;
                }
                index += 2;
            } else if (Character.isLowSurrogate(ch) || isDisallowedControl(ch, allowLineWhitespace)) {
                return true;
            } else {
                index++;
            }
        }
        return false;
    }

    private static boolean isDisallowedControl(char ch, boolean allowLineWhitespace) {
        if (ch >= 0x20 && ch != 0x7F) {
            return false;
        }
        return !(allowLineWhitespace && (ch == '\t' || ch == '\n' || ch == '\r'));
    }
}
