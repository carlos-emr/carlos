/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Originally written for the Department of Family Medicine, McMaster University.
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 *
 * Modifications by CARLOS Contributors, 2026.
 */


package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.logging.log4j.Logger;
import org.kie.api.KieBase;
import org.xml.sax.SAXParseException;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.dao.FlowsheetDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.commn.model.Flowsheet;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlAttribute;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlFormat;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlTreeParser;
import org.springframework.beans.factory.InitializingBean;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.ExportMeasurementType;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.FlowsheetConfigPersistenceService;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.DSCondition;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.FlowsheetRuleValidator;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.InvalidRuleDefinitionException;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.Recommendation;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.RuleBaseCreator;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Central configuration manager for clinical measurement flowsheet templates in CARLOS EMR.
 *
 * <p>This singleton class is the primary entry point for loading, managing, and resolving
 * flowsheet configurations that define which clinical measurements (e.g., blood pressure,
 * blood glucose, HbA1c) appear on a patient's flowsheet view, and what decision support
 * rules apply to those measurements. Flowsheets are clinical tools that present a patient's
 * measurement data in a tabular, time-ordered format to support care planning.</p>
 *
 * <h3>Flowsheet Sources</h3>
 * <p>Flowsheet definitions are loaded from three sources, in order:</p>
 * <ol>
 *   <li><strong>File-based flowsheets</strong> -- XML files injected via Spring configuration
 *       (the {@code flowSheets} property). These are the built-in, system-supplied flowsheets
 *       (e.g., diabetes, hypertension).</li>
 *   <li><strong>User-created flowsheets</strong> -- Stored in the database via
 *       {@link FlowSheetUserCreated} and managed through the {@link FlowSheetUserCreatedDao}.
 *       These allow clinics to define custom flowsheets with their own diagnosis code triggers
 *       and measurement items.</li>
 *   <li><strong>Database-stored flowsheets</strong> -- Full XML content stored in the
 *       {@link Flowsheet} entity (non-external entries), enabling runtime-editable
 *       flowsheet definitions without file system access.</li>
 * </ol>
 *
 * <h3>Trigger System</h3>
 * <p>Each flowsheet can be activated by one of three mechanisms:</p>
 * <ul>
 *   <li><strong>Diagnosis code triggers</strong> -- ICD/diagnostic codes in the patient's
 *       problem list automatically surface the relevant flowsheet (e.g., diabetes diagnosis
 *       triggers the diabetes flowsheet).</li>
 *   <li><strong>Program triggers</strong> -- Enrollment in a clinical program (e.g., CAISI
 *       community programs) activates associated flowsheets.</li>
 *   <li><strong>Universal flag</strong> -- Flowsheets marked as universal appear for all
 *       patients regardless of diagnosis or program enrollment.</li>
 * </ul>
 *
 * <h3>Decision Support Integration</h3>
 * <p>Flowsheet items can include decision support rules that are compiled into Drools
 * {@link org.kie.api.KieBase} instances. These rules evaluate measurement data (via
 * {@link MeasurementInfo}) and generate clinical recommendations or warnings. The DRL
 * rule text is generated programmatically by {@link RuleBaseCreator} from
 * {@link DSCondition} objects parsed from the flowsheet XML.</p>
 *
 * <h3>Personalization</h3>
 * <p>Flowsheets can be customized at three scopes (checked in priority order):
 * patient-specific, provider-specific, and clinic-wide. Customizations allow adding,
 * updating, or removing individual measurement items from a base flowsheet via
 * {@link FlowSheetCustomization} records.</p>
 *
 * <p>This class implements {@link InitializingBean} to register itself as the singleton
 * instance after Spring initialization. It uses lazy loading: flowsheet definitions are
 * not parsed until the first call to {@link #getInstance()}.</p>
 *
 * @see MeasurementFlowSheet
 * @see FlowSheetItem
 * @see RuleBaseCreator
 * @see DSCondition
 * @since 2001-01-01
 */
public class MeasurementTemplateFlowSheetConfig implements InitializingBean {

    private static Logger log = MiscUtils.getLogger();

    private static final String MEASUREMENT_TYPE = "measurement_type";
    private static final String PREVENTION_TYPE = "prevention_type";
    private static final String RULES = "rules";
    private static final String RULESET = "ruleset";
    private static final String DS_RULES = "ds_rules";

    /** Only an explicit clinic override has higher priority than an uploaded definition. */
    private record CustomDefinition(Integer id, boolean clinicOverride) { }

    /** Build a separate registry before publishing it to readers. */
    private static final class FlowsheetSnapshot {
        final ArrayList<String> dxTriggers = new ArrayList<>();
        final ArrayList<String> programTriggers = new ArrayList<>();
        final Hashtable<String, ArrayList<String>> dxTrigHash = new Hashtable<>();
        final HashMap<String, ArrayList<String>> programTrigHash = new HashMap<>();
        final Hashtable<String, String> flowsheetDisplayNames = new Hashtable<>();
        final ArrayList<String> universalFlowSheets = new ArrayList<>();
        final Hashtable<String, MeasurementFlowSheet> flowsheets = new Hashtable<>();
        final HashMap<String, Flowsheet> flowsheetSettings = new HashMap<>();
        final Hashtable<String, File> flowsheetFiles = new Hashtable<>();
        final Map<String, CustomDefinition> customDefinitions = new HashMap<>();

        FlowsheetSnapshot() {
        }

        /** JSPs read both the registry label and the definition itself. Keep them consistent. */
        void register(String name, MeasurementFlowSheet sheet) {
            String label = Objects.requireNonNullElse(sheet.getDisplayName(), name);
            sheet.setDisplayName(label);
            unregister(name);
            flowsheets.put(name, sheet);
            flowsheetDisplayNames.put(name, label);
        }

        void unregister(String name) {
            if (flowsheets.remove(name) != null) {
                customDefinitions.remove(name);
                flowsheetDisplayNames.remove(name);
                flowsheetFiles.remove(name);
                universalFlowSheets.remove(name);
                removeTriggers(name, dxTriggers, dxTrigHash);
                removeTriggers(name, programTriggers, programTrigHash);
            }
        }

        private static void removeTriggers(String name, List<String> triggers, Map<String, ArrayList<String>> index) {
            index.values().removeIf(names -> {
                names.remove(name);
                return names.isEmpty();
            });
            triggers.retainAll(index.keySet());
        }

        /** Runtime registration adds to the existing registry without mutating the published maps. */
        FlowsheetSnapshot(FlowsheetSnapshot source) {
            dxTriggers.addAll(source.dxTriggers);
            programTriggers.addAll(source.programTriggers);
            source.dxTrigHash.forEach((key, names) -> dxTrigHash.put(key, new ArrayList<>(names)));
            source.programTrigHash.forEach((key, names) -> programTrigHash.put(key, new ArrayList<>(names)));
            flowsheetDisplayNames.putAll(source.flowsheetDisplayNames);
            universalFlowSheets.addAll(source.universalFlowSheets);
            flowsheets.putAll(source.flowsheets);
            flowsheetSettings.putAll(source.flowsheetSettings);
            flowsheetFiles.putAll(source.flowsheetFiles);
            customDefinitions.putAll(source.customDefinitions);
        }
    }

    /** Serializes initial loading, full reloads, and runtime registrations. */
    private final Object loadLock = new Object();

    /** Published flowsheet snapshot; {@code null} until {@link #loadFlowsheets()} completes. */
    private final AtomicReference<FlowsheetSnapshot> snapshotRef = new AtomicReference<>();

    // A committed write can outlive a failed reload. Retry on the next singleton
    // lookup, then back off if the database is still unavailable.
    private volatile Long retryAfterNanos;

    /** List of XML flowsheet definition files injected by Spring configuration. */
    private List<File> flowSheets;

    private FlowsheetDao flowsheetDao;
    private FlowSheetUserCreatedDao flowSheetUserCreatedDao;
    private MeasurementTypeImportService measurementTypeImportService;
    private FlowsheetConfigPersistenceService flowsheetConfigPersistenceService;
    private EctMeasurementTypeBeanHandler measurementTypeBeanHandler;
    private ValidationsDao validationsDao;

    /** Spring registers the configuration before loading the first snapshot. */
    static final AtomicReference<MeasurementTemplateFlowSheetConfig> INSTANCE = new AtomicReference<>();

    /**
     * Injects the DAO used to read flowsheet settings and stored uploads.
     *
     * @param flowsheetDao FlowsheetDao the flowsheet DAO bean
     */
    public void setFlowsheetDao(FlowsheetDao flowsheetDao) {
        this.flowsheetDao = flowsheetDao;
    }

    /**
     * Injects the DAO used to read user-created flowsheet records.
     *
     * @param flowSheetUserCreatedDao FlowSheetUserCreatedDao the user-created flowsheet DAO bean
     */
    public void setFlowSheetUserCreatedDao(FlowSheetUserCreatedDao flowSheetUserCreatedDao) {
        this.flowSheetUserCreatedDao = flowSheetUserCreatedDao;
    }

    /**
     * Injects the transactional service used to import measurement types declared in flowsheets.
     *
     * @param measurementTypeImportService MeasurementTypeImportService the import service bean
     */
    public void setMeasurementTypeImportService(MeasurementTypeImportService measurementTypeImportService) {
        this.measurementTypeImportService = measurementTypeImportService;
    }

    /**
     * Injects the transactional service used to persist flowsheet toggles and uploads.
     *
     * @param flowsheetConfigPersistenceService FlowsheetConfigPersistenceService the persistence service bean
     */
    public void setFlowsheetConfigPersistenceService(
            FlowsheetConfigPersistenceService flowsheetConfigPersistenceService) {
        this.flowsheetConfigPersistenceService = flowsheetConfigPersistenceService;
    }

    /**
     * Injects the handler used to look up measurement type definitions when exporting flowsheets.
     *
     * @param measurementTypeBeanHandler EctMeasurementTypeBeanHandler the measurement type handler bean
     */
    public void setMeasurementTypeBeanHandler(EctMeasurementTypeBeanHandler measurementTypeBeanHandler) {
        this.measurementTypeBeanHandler = measurementTypeBeanHandler;
    }

    /**
     * Injects the DAO used to look up validation rules when exporting measurement types.
     *
     * @param validationsDao ValidationsDao the validations DAO bean
     */
    public void setValidationsDao(ValidationsDao validationsDao) {
        this.validationsDao = validationsDao;
    }

    /**
     * Returns the mapping of flowsheet names to their source XML files on disk.
     *
     * <p>This map only contains file-based flowsheets (not database-stored or user-created ones).</p>
     *
     * @return Hashtable&lt;String, File&gt; map of flowsheet names to their XML definition files
     */
    public Hashtable<String, File> getFileMap() {
        return currentSnapshot().flowsheetFiles;
    }

    /**
     * Spring {@link InitializingBean} callback that registers this instance as the singleton.
     *
     * <p>Called automatically by the Spring container after all properties have been set.
     * This establishes the static singleton reference used by {@link #getInstance()}.</p>
     *
     * @throws Exception if initialization fails
     */
    public void afterPropertiesSet() throws Exception {
        INSTANCE.set(this);
    }

    /**
     * Private constructor enforcing singleton pattern.
     *
     * <p>Instantiation is managed by the Spring container. Access the singleton
     * via {@link #getInstance()}.</p>
     */
    private MeasurementTemplateFlowSheetConfig() {
    }


    /**
     * Returns the singleton instance, loading all flowsheet definitions on first access.
     *
     * <p>If flowsheets have not yet been loaded (i.e., this is the first call), this method
     * triggers a full load from all three sources: file-based, user-created, and database-stored
     * flowsheets, publishing the complete snapshot atomically.</p>
     *
     * @return MeasurementTemplateFlowSheetConfig the singleton configuration manager
     */
    static public MeasurementTemplateFlowSheetConfig getInstance() {
        MeasurementTemplateFlowSheetConfig config = INSTANCE.get();
        if (config.snapshotRef.get() == null || config.retryDue()) {
            config.ensureLoaded();
        }
        return config;
    }

    private boolean retryDue() {
        Long deadline = retryAfterNanos;
        return deadline != null && System.nanoTime() - deadline >= 0;
    }

    private void ensureLoaded() {
        synchronized (loadLock) {
            if (snapshotRef.get() == null) {
                loadFlowsheets();
            } else if (retryDue()) {
                retryAfterNanos = null;
                try {
                    loadFlowsheets();
                } catch (RuntimeException failure) {
                    retryAfterNanos = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
                    log.warn("Flowsheet reload failed again, retaining previous snapshot ({})",
                            failure.getClass().getSimpleName());
                }
            }
        }
    }

    private FlowsheetSnapshot currentSnapshot() {
        FlowsheetSnapshot snap = snapshotRef.get();
        if (snap != null) {
            return snap;
        }
        // A newly constructed configuration can be populated by registration before first load.
        return new FlowsheetSnapshot();
    }

    /**
     * Resolves which flowsheets should be displayed for a patient based on their diagnosis codes.
     *
     * <p>Iterates through all registered diagnosis code triggers and checks if any match
     * the patient's active diagnosis codes. When a match is found, the corresponding
     * flowsheet names are collected. Duplicate flowsheet names are suppressed so each
     * flowsheet appears at most once in the result, even if multiple diagnosis codes
     * trigger the same flowsheet.</p>
     *
     * <p>Note: This method does not distinguish between coding systems (e.g., ICD-9 vs ICD-10).
     * All diagnosis codes are compared as plain strings.</p>
     *
     * @param coll List of String diagnosis codes from the patient's problem list
     * @return ArrayList&lt;String&gt; list of unique flowsheet names triggered by the diagnosis codes
     * @see #getFlowsheetForDxCode(String)
     */
    public ArrayList<String> getFlowsheetsFromDxCodes(List coll) {
        FlowsheetSnapshot snap = currentSnapshot();
        ArrayList<String> alist = new ArrayList<String>();

        // Iterate through known triggers rather than patient codes to leverage the trigger index
        log.debug("Triggers size {}", snap.dxTriggers.size());
        for (int i = 0; i < snap.dxTriggers.size(); i++) {
            String dx = snap.dxTriggers.get(i);
            log.debug("Checking dx {}", dx);
            if (coll.contains(dx) && !alist.contains(dx)) {
                log.debug("coll contains {}", dx);
                ArrayList<String> triggeredFlowsheets = snap.dxTrigHash.get(dx);
                if (triggeredFlowsheets == null) {
                    continue;
                }
                log.debug("Size of flowsheets for {} is {}", dx, triggeredFlowsheets.size());
                // Add each matching flowsheet, preventing duplicates
                for (int j = 0; j < triggeredFlowsheets.size(); j++) {
                    String flowsheet = triggeredFlowsheets.get(j);
                    if (!alist.contains(flowsheet)) {
                        log.debug("adding flowsheet {}", flowsheet);
                        alist.add(flowsheet);
                    }
                }
            }
        }
        log.debug("alist size {}", alist.size());
        return alist;
    }

    /**
     * Resolves which flowsheets should be displayed for a patient based on their program enrollments.
     *
     * <p>Works identically to {@link #getFlowsheetsFromDxCodes(List)} but matches against
     * program IDs instead of diagnosis codes. Used for CAISI and other program-based care
     * models where flowsheet visibility is determined by program enrollment rather than
     * clinical diagnoses.</p>
     *
     * @param coll List&lt;String&gt; of program IDs the patient is enrolled in
     * @return ArrayList&lt;String&gt; list of unique flowsheet names triggered by program enrollment
     * @see #getFlowsheetForProgramId(String)
     */
    public ArrayList<String> getFlowsheetsFromPrograms(List<String> coll) {
        FlowsheetSnapshot snap = currentSnapshot();
        ArrayList<String> alist = new ArrayList<String>();

        log.debug("Triggers size {}", snap.programTriggers.size());
        for (int i = 0; i < snap.programTriggers.size(); i++) {
            String programId = snap.programTriggers.get(i);
            log.debug("Checking programId {}", programId);
            if (coll.contains(programId) && !alist.contains(programId)) {
                ArrayList<String> triggeredFlowsheets = snap.programTrigHash.get(programId);
                if (triggeredFlowsheets == null) {
                    continue;
                }
                log.debug("Size of flowsheets for {} is {}", programId, triggeredFlowsheets.size());
                for (int j = 0; j < triggeredFlowsheets.size(); j++) {
                    String flowsheet = triggeredFlowsheets.get(j);
                    if (!alist.contains(flowsheet)) {
                        log.debug("adding flowsheet {}", flowsheet);
                        alist.add(flowsheet);
                    }
                }
            }
        }
        log.debug("alist size {}", alist.size());
        return alist;
    }

    /**
     * Returns the list of flowsheet names that are flagged as universal.
     *
     * <p>Universal flowsheets are displayed for every patient regardless of their
     * diagnosis codes or program enrollments.</p>
     *
     * @return ArrayList&lt;String&gt; names of all universal flowsheets
     */
    public ArrayList<String> getUniveralFlowsheets() {
        return currentSnapshot().universalFlowSheets;
    }

    /**
     * Returns the complete mapping of diagnosis codes to their triggered flowsheet names.
     *
     * @return Hashtable&lt;String, ArrayList&lt;String&gt;&gt; map where keys are diagnosis codes
     *         and values are lists of flowsheet names triggered by that code
     */
    public Hashtable<String, ArrayList<String>> getDxTrigHash() {
        return currentSnapshot().dxTrigHash;
    }

    /**
     * Returns the complete mapping of program IDs to their triggered flowsheet names.
     *
     * @return HashMap&lt;String, ArrayList&lt;String&gt;&gt; map where keys are program IDs
     *         and values are lists of flowsheet names triggered by that program
     */
    public HashMap<String, ArrayList<String>> getProgramTrigHash() {
        return currentSnapshot().programTrigHash;
    }

    /**
     * Returns the human-readable display name for a flowsheet.
     *
     * @param name String the internal flowsheet name (e.g., "DM" for diabetes mellitus)
     * @return String the display name shown in the UI, or {@code null} if not found
     */
    public String getDisplayName(String name) {
        return currentSnapshot().flowsheetDisplayNames.get(name);
    }

    /**
     * Returns the complete mapping of flowsheet internal names to display names.
     *
     * @return Hashtable&lt;String, String&gt; map of internal names to display names
     */
    public Hashtable<String, String> getFlowsheetDisplayNames() {
        return currentSnapshot().flowsheetDisplayNames;
    }


    /**
     * Registers a new flowsheet in the runtime configuration.
     *
     * <p>If the flowsheet has no name, an auto-generated name is assigned using the
     * pattern "U{n}" where n is the current number of loaded flowsheets plus one.
     * The flowsheet is added to the in-memory registry and its diagnosis code triggers
     * are indexed for later resolution.</p>
     *
     * @param m MeasurementFlowSheet the flowsheet to register
     * @return String the name assigned to the flowsheet (may be auto-generated)
     */
    public String addFlowsheet(MeasurementFlowSheet m) {
        return addFlowsheet(m, null);
    }

    /** Publish a newly created unscoped sheet with its identity so deletion works before a reload. */
    public String addFlowsheet(MeasurementFlowSheet m, Integer createdId) {
        synchronized (loadLock) {
            FlowsheetSnapshot snap = new FlowsheetSnapshot(currentSnapshot());
            if (m.getName() == null || m.getName().equals("")) {
                // Auto-generate a unique name for unnamed flowsheets
                m.setName("U" + (snap.flowsheets.size() + 1));
            }

            if (createdId != null && snap.flowsheets.containsKey(m.getName())) {
                // A concurrent reload can already have installed the new row, an upload
                // or a clinic override. Keep the definition selected by the full load.
                return m.getName();
            }
            registerDefinition(snap, m, null);
            if (createdId != null) {
                snap.customDefinitions.put(m.getName(), new CustomDefinition(createdId, false));
            }
            snapshotRef.set(snap);
            return m.getName();
        }
    }

    /**
     * Enables a flowsheet by updating its database record and reloading all configurations.
     *
     * <p>If a database record exists for the flowsheet, its enabled flag is set to {@code true}.
     * If no record exists, a new one is created as an enabled external flowsheet. This
     * establishes the database tracking record for future enable/disable toggling.</p>
     *
     * @param name String the internal name of the flowsheet to enable
     */
    public void enableFlowsheet(String name) {
        setEnabled(name, true);
    }

    /** Disables the named flowsheet, creating an external tracking record if necessary. */
    public void disableFlowsheet(String name) {
        setEnabled(name, false);
    }

    private void setEnabled(String name, boolean enabled) {
        synchronized (loadLock) {
            Flowsheet saved = flowsheetConfigPersistenceService.setEnabled(name, enabled);
            // A committed toggle must remain visible even if another definition
            // cannot reload. Update aliases that matched the same database row.
            if (snapshotRef.get() != null) {
                FlowsheetSnapshot updated = new FlowsheetSnapshot(currentSnapshot());
                if (saved.getId() != null) {
                    updated.flowsheetSettings.replaceAll((key, row) ->
                            saved.getId().equals(row.getId()) ? saved : row);
                }
                updated.flowsheetSettings.put(name, saved);
                snapshotRef.set(updated);
            }
            reloadFlowsheets();
        }
    }

    // Flowsheet.content is MEDIUMTEXT and Flowsheet.name is VARCHAR(25).
    private static final int MAX_UPLOAD_BYTES = (1 << 24) - 1;
    private static final int MAX_UPLOAD_NAME_LENGTH = 25;

    public enum UploadResult { INVALID, SAVED, REFRESH_PENDING, STORAGE_MISMATCH }

    /** Only reuse the validated rules for the exact record and XML that were persisted. */
    private record ValidatedUpload(Flowsheet row, MeasurementFlowSheet sheet, String xml) {
        boolean matches(Flowsheet stored) {
            return stored != null && !stored.isExternal()
                    && (row == stored || (row.getId() != null && row.getId().equals(stored.getId())))
                    && sheet.getName().equals(stored.getName()) && xml.equals(stored.getContent());
        }
    }

    /** Serialize committed uploads with toggles and other registry changes. */
    public UploadResult saveUpload(String xml) {
        ParsedFlowsheet parsed = parseValidatedUpload(xml);
        if (parsed == null) {
            return UploadResult.INVALID;
        }
        MeasurementFlowSheet sheet = parsed.sheet();
        String name = sheet.getName();
        synchronized (loadLock) {
            Flowsheet upload = flowsheetConfigPersistenceService.persistUpload(
                    name, xml, parsed.hasMeasurements() ? parsed.root() : null);
            try {
                return reloadFlowsheets(new ValidatedUpload(upload, sheet, xml))
                        ? UploadResult.SAVED : UploadResult.STORAGE_MISMATCH;
            } catch (RuntimeException failure) {
                // Validation and persistence already imported the types and compiled the rules. An unrelated
                // failure must not let a subsequent toggle reactivate a superseded sheet.
                // Retain any clinic override and the existing setting, including a disabled one.
                FlowsheetSnapshot previous = currentSnapshot();
                CustomDefinition custom = previous.customDefinitions.get(name);
                if (previous.flowsheets.containsKey(name) && (custom == null || !custom.clinicOverride())) {
                    FlowsheetSnapshot updated = new FlowsheetSnapshot(previous);
                    sheet.markUploadedDefinition();
                    registerDefinition(updated, sheet, previous.flowsheetSettings.getOrDefault(name, upload));
                    snapshotRef.set(updated);
                }
                log.warn("Flowsheet saved, registry refresh pending ({})", failure.getClass().getSimpleName());
                return UploadResult.REFRESH_PENDING;
            }
        }
    }

    /** Remove only the deleted record, never a different definition with the same name. */
    public void evictDeletedCustomFlowsheet(int id) {
        synchronized (loadLock) {
            FlowsheetSnapshot current = currentSnapshot();
            for (var entry : current.customDefinitions.entrySet()) {
                if (Integer.valueOf(id).equals(entry.getValue().id())) {
                    FlowsheetSnapshot updated = new FlowsheetSnapshot(current);
                    updated.unregister(entry.getKey());
                    snapshotRef.set(updated);
                    return;
                }
            }
        }
    }

    /**
     * Rebuilds all in-memory flowsheet data from persistent sources and atomically publishes
     * the new snapshot.
     *
     * <p>Because the replacement snapshot is constructed in fresh collections and published
     * atomically via {@link #snapshotRef}, concurrent readers never observe empty or partially
     * populated trigger indexes, display name mappings, or flowsheet objects during reload.</p>
     */
    public void reloadFlowsheets() {
        reloadFlowsheets(null);
    }

    private boolean reloadFlowsheets(ValidatedUpload upload) {
        synchronized (loadLock) {
            retryAfterNanos = null;
            try {
                return loadFlowsheets(upload);
            } catch (RuntimeException failure) {
                retryAfterNanos = System.nanoTime();
                throw failure;
            }
        }
    }

    /**
     * Loads all flowsheet definitions from the three configuration sources.
     *
     * <p>In increasing order of priority, register files, unscoped rows from Create New
     * Flowsheet, uploaded XML, and explicit clinic definitions. This matches chart lookup:
     * {@link FlowSheetUserCreatedDao#findByClinicScopeName} selects only clinic-scoped rows
     * before falling back to the registry. Patient and provider definitions remain local
     * to the charts that {@link #getScopedFlowsheets} serves.</p>
     *
     * <p>Preload settings with {@link FlowsheetDao#findAll()} so each definition resolves
     * its settings in memory without a separate database lookup.</p>
     *
     * @see #parseFlowsheetDetailed(InputStream, MeasurementFlowSheet)
     */
    void loadFlowsheets() {
        loadFlowsheets(null);
    }

    /** Collects parsed measurement-type roots across a full load so they import in one transaction. */
    private static final class PendingImports {
        final List<XmlElement> roots = new ArrayList<>();
        final List<String> names = new ArrayList<>();

        void add(String name, ParsedFlowsheet parsed) {
            if (parsed.hasMeasurements()) {
                roots.add(parsed.root());
                names.add(name);
            }
        }
    }

    /** A successful database read that contradicts an upload must not publish its in-memory rules. */
    private boolean loadFlowsheets(ValidatedUpload upload) {
        synchronized (loadLock) {
            FlowsheetSnapshot built = new FlowsheetSnapshot();

            // Preload all Flowsheet settings records once to avoid N+1 findByName lookups.
            List<Flowsheet> allFlowsheets = flowsheetDao.findAll();
            if (upload != null && (allFlowsheets == null || allFlowsheets.stream().noneMatch(upload::matches))) {
                log.error("The stored flowsheet does not match the validated upload");
                return false;
            }
            Map<String, Flowsheet> flowsheetByName = new HashMap<>();
            Map<Integer, Flowsheet> rows = new HashMap<>();
            if (allFlowsheets != null) {
                for (Flowsheet fs : allFlowsheets) {
                    if (fs != null && fs.getName() != null) {
                        flowsheetByName.putIfAbsent(fs.getName(), fs);
                        rows.put(fs.getId(), fs);
                    }
                }
            }

            List<FlowSheetUserCreated> custom = flowSheetUserCreatedDao.getAllUserCreatedFlowSheets();
            Map<String, FlowSheetUserCreated> clinic = new LinkedHashMap<>();
            List<FlowSheetUserCreated> other = new ArrayList<>();
            if (custom != null) {
                for (FlowSheetUserCreated row : custom) {
                    if (FlowSheetUserCreated.SCOPE_CLINIC.equals(row.getScope())) {
                        // Generated names can collide. Both DAO queries return the oldest
                        // active row first, so index the one that opens in the chart.
                        clinic.putIfAbsent(row.getName(), row);
                    } else {
                        other.add(row);
                    }
                }
            }

            retryAfterNanos = null;
            PendingImports pendingImports = new PendingImports();
            loadFiles(built, flowsheetByName, pendingImports);
            loadCustomFlowsheets(built, flowsheetByName, other, pendingImports);
            loadDatabaseDefinitions(built, allFlowsheets == null ? List.of() : allFlowsheets, upload, pendingImports);
            loadCustomFlowsheets(built, flowsheetByName, clinic.values(), pendingImports);
            if (!pendingImports.roots.isEmpty()) {
                importPendingMeasurements(built, pendingImports);
            }
            if (!flowsheetByName.isEmpty()) {
                resolveSettings(built, flowsheetDao, custom, rows);
            }
            snapshotRef.set(built);
            return true;
        }
    }

    private void importPendingMeasurements(FlowsheetSnapshot built, PendingImports pendingImports) {
        MeasurementTypeImportService.BatchImportResult result =
                measurementTypeImportService.importMeasurementsIsolatingFailures(
                        pendingImports.roots, snapshotRef.get() != null);
        // Do not activate superseded clinical rules whose replacement could not import its types.
        for (int index : result.failedIndices()) {
            String name = pendingImports.names.get(index);
            if (name != null) {
                built.unregister(name);
            }
        }
        if (result.transientFailure()) {
            retryAfterNanos = System.nanoTime();
        }
    }

    private void loadDatabaseDefinitions(FlowsheetSnapshot built, List<Flowsheet> allFlowsheets,
            ValidatedUpload upload, PendingImports pendingImports) {
        // The newest upload replaces earlier definitions, independently of the DAO's row order.
        var uploads = allFlowsheets.stream().filter(Objects::nonNull).filter(fs -> !fs.isExternal())
                .sorted(Comparator.comparing(Flowsheet::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        for (Flowsheet fs : uploads) {
            if (upload != null && upload.matches(fs)) {
                // The upload path already imported types and compiled rules before committing.
                upload.sheet().markUploadedDefinition();
                registerDefinition(built, upload.sheet(), fs);
                continue;
            }
            try {
                loadDatabaseDefinition(built, fs, pendingImports);
            } catch (RuntimeException failure) {
                handleDefinitionFailure(built, fs.getName(), failure);
                log.error("Unable to load the uploaded flowsheet record {}", fs.getId(), failure);
            }
        }
    }

    private void loadDatabaseDefinition(FlowsheetSnapshot built, Flowsheet fs, PendingImports pendingImports) {
        String content = fs.getContent();
        if (content == null) {
            log.warn("Missing XML for stored flowsheet {}", fs.getId());
            return;
        }
        ParsedFlowsheet parsed = parseFlowsheetDetailed(
                new ByteArrayInputStream(content.getBytes(StandardCharsets.UTF_8)), null);
        MeasurementFlowSheet sheet = parsed.sheet();
        // A rejected definition must not prevent publication of the other sheets.
        if (sheet.getName() == null || sheet.getName().isBlank()) {
            log.warn("Missing name for stored flowsheet {}", fs.getId());
            return;
        }
        if (!sheet.itemRulesLoaded()) {
            logRejectedRule("Flowsheet", fs.getId());
        }
        sheet.markUploadedDefinition();
        registerDefinition(built, sheet, fs);
        pendingImports.add(sheet.getName(), parsed);
    }

    /**
     * An earlier row can match under the database collation even if a later spelling
     * matches exactly. The toggle follows the first matching row even when the
     * registered XML came from a later upload with the same name.
     */
    private static void resolveSettings(FlowsheetSnapshot built, FlowsheetDao dao,
            List<FlowSheetUserCreated> custom, Map<Integer, Flowsheet> rows) {
        List<String> names = new ArrayList<>(built.flowsheets.keySet());
        if (custom != null) {
            for (FlowSheetUserCreated row : custom) {
                if (isForOnePatientOrProvider(row) && row.getName() != null) {
                    names.add(row.getName());
                }
            }
        }
        Map<String, Integer> ids;
        try {
            ids = dao.findSettingIds(names);
        } catch (RuntimeException failure) {
            // A failed batch need not take down the registry. Let the database
            // match names individually so collation and disabled settings still
            // agree with the admin toggle. If that fails too, abort publication.
            log.warn("Unable to batch flowsheet settings, reading by name ({})", failure.getClass().getSimpleName());
            for (String name : names.stream().distinct().toList()) {
                Flowsheet match = dao.findByName(name);
                if (match != null) {
                    built.flowsheetSettings.put(name, match);
                }
            }
            return;
        }
        ids.forEach((name, id) -> {
            Flowsheet match = rows.get(id);
            if (match != null) {
                built.flowsheetSettings.put(name, match);
            }
        });
    }

    /**
     * Keep a working registry on a transient import failure. On first load there
     * is no previous snapshot, so serve the other definitions and retry next time.
     * Only the registry builder calls this, under loadLock.
     */
    private void handleDefinitionFailure(FlowsheetSnapshot built, String name, Exception failure) {
        if (failure instanceof RuntimeException runtime && isTransientImportFailure(runtime)) {
            if (snapshotRef.get() != null) {
                throw runtime;
            }
            // Do not activate superseded clinical rules while the replacement is unavailable.
            if (name != null) {
                built.unregister(name);
            }
            retryAfterNanos = System.nanoTime();
        }
    }

    private static boolean isTransientImportFailure(RuntimeException failure) {
        var seen = new java.util.HashSet<Throwable>();
        for (Throwable cause = failure; cause != null && seen.add(cause); cause = cause.getCause()) {
            if (cause instanceof org.springframework.dao.TransientDataAccessException
                    || cause instanceof org.springframework.dao.RecoverableDataAccessException
                    || cause instanceof org.springframework.dao.DataAccessResourceFailureException
                    || cause instanceof org.springframework.transaction.TransactionException
                    || cause instanceof jakarta.persistence.RollbackException
                    || cause instanceof jakarta.persistence.QueryTimeoutException
                    || cause instanceof jakarta.persistence.LockTimeoutException
                    || cause instanceof org.hibernate.exception.JDBCConnectionException
                    || cause instanceof java.sql.SQLTransientException
                    || cause instanceof java.sql.SQLRecoverableException) {
                return true;
            }
        }
        return false;
    }

    private void loadFiles(FlowsheetSnapshot built, Map<String, Flowsheet> settings, PendingImports pendingImports) {
        if (flowSheets == null) {
            return;
        }
        for (File file : flowSheets) {
            try (InputStream stream = new FileInputStream(file)) {
                ParsedFlowsheet parsed = parseFlowsheetDetailed(stream, null);
                MeasurementFlowSheet sheet = parsed.sheet();
                registerDefinition(built, sheet, settings.get(sheet.getName()));
                built.flowsheetFiles.put(sheet.getName(), file);
                pendingImports.add(sheet.getName(), parsed);
            } catch (Exception e) {
                handleDefinitionFailure(built, null, e);
                log.error("Unable to load a flowsheet file", e);
            }
        }
    }

    private void loadCustomFlowsheets(FlowsheetSnapshot built, Map<String, Flowsheet> settings,
            Collection<FlowSheetUserCreated> records, PendingImports pendingImports) {
        for (FlowSheetUserCreated row : records) {
            try {
                String name = row.getName();
                Flowsheet setting = settings.get(name);
                if (setting != null) {
                    built.flowsheetSettings.put(name, setting);
                }
                // Scoped definitions are resolved for the requesting chart, never clinic-wide.
                if (!isForOnePatientOrProvider(row)) {
                    ParsedFlowsheet parsed = storedDefinitionParsed(row);
                    MeasurementFlowSheet sheet = buildCustomFlowsheet(row, parsed == null ? null : parsed.sheet());
                    built.register(name, sheet);
                    built.customDefinitions.put(name, new CustomDefinition(row.getId(),
                            FlowSheetUserCreated.SCOPE_CLINIC.equals(row.getScope())));
                    addTriggers(built, sheet.getDxTriggers(), name);
                    if (parsed != null) {
                        pendingImports.add(name, parsed);
                    }
                }
            } catch (Exception e) {
                handleDefinitionFailure(built, row.getName(), e);
                log.error("Unable to load the custom flowsheet record {}", row.getId(), e);
            }
        }
    }

    private static void registerDefinition(FlowsheetSnapshot built, MeasurementFlowSheet sheet, Flowsheet setting) {
        String name = sheet.getName();
        built.register(name, sheet);
        if (sheet.isUniversal()) {
            built.universalFlowSheets.add(name);
        } else if (sheet.getDxTriggers() != null && sheet.getDxTriggers().length > 0) {
            addTriggers(built, sheet.getDxTriggers(), name);
        } else if (sheet.getProgramTriggers() != null && sheet.getProgramTriggers().length > 0) {
            addProgramTriggers(built, sheet.getProgramTriggers(), name);
        }
        if (setting != null) {
            built.flowsheetSettings.put(name, setting);
        }
    }

    /**
     * Returns the database-level settings for all loaded flowsheets.
     *
     * <p>These settings include enabled/disabled state. An earlier external tracking row
     * can control a later {@link MeasurementFlowSheet#isUploadedDefinition() uploaded definition}.</p>
     *
     * @return HashMap&lt;String, Flowsheet&gt; map of flowsheet names to their database settings
     */
    public HashMap<String, Flowsheet> getFlowsheetSettings() {
        return currentSnapshot().flowsheetSettings;
    }

    /**
     * Returns the list of flowsheet names triggered by a specific diagnosis code.
     *
     * @param code String the diagnosis code (e.g., ICD-9 or ICD-10 code)
     * @return ArrayList&lt;String&gt; list of flowsheet names, or {@code null} if no flowsheets
     *         are triggered by this code
     */
    public ArrayList<String> getFlowsheetForDxCode(String code) {
        return currentSnapshot().dxTrigHash.get(code);
    }

    /**
     * Returns the list of flowsheet names triggered by a specific program ID.
     *
     * @param code String the program ID
     * @return ArrayList&lt;String&gt; list of flowsheet names, or {@code null} if no flowsheets
     *         are triggered by this program
     */
    public ArrayList<String> getFlowsheetForProgramId(String code) {
        return currentSnapshot().programTrigHash.get(code);
    }

    /**
     * Indexes diagnosis code triggers for a flowsheet into the trigger lookup structures.
     *
     * <p>Each diagnosis code is added to the master trigger list (if not already present)
     * and mapped to the flowsheet name in the trigger hash. A single code can map to
     * multiple flowsheets, and duplicates are prevented in both structures.</p>
     *
     * @param snap FlowsheetSnapshot target snapshot being populated
     * @param dxTrig String array of diagnosis codes that trigger the flowsheet
     * @param name String the internal name of the flowsheet being triggered
     */
    private static void addTriggers(FlowsheetSnapshot snap, String[] dxTrig, String name) {
        if (dxTrig != null) {
            for (String aDxTrig : dxTrig) {
                // Add to master list of all known trigger codes
                if (!snap.dxTriggers.contains(aDxTrig)) {
                    snap.dxTriggers.add(aDxTrig);
                }
                // Map this code to the flowsheet name, creating the list if needed
                if (snap.dxTrigHash.containsKey(aDxTrig)) {
                    ArrayList<String> l = snap.dxTrigHash.get(aDxTrig);
                    if (!l.contains(name)) {
                        l.add(name);
                    }
                } else {
                    ArrayList<String> l = new ArrayList<String>();
                    l.add(name);
                    snap.dxTrigHash.put(aDxTrig, l);
                }
            }
        }
    }

    /**
     * Indexes program triggers for a flowsheet into the program trigger lookup structures.
     *
     * <p>Works identically to {@link #addTriggers(FlowsheetSnapshot, String[], String)} but for
     * program IDs instead of diagnosis codes.</p>
     *
     * @param snap FlowsheetSnapshot target snapshot being populated
     * @param programTrig String array of program IDs that trigger the flowsheet
     * @param name String the internal name of the flowsheet being triggered
     */
    private static void addProgramTriggers(FlowsheetSnapshot snap, String[] programTrig, String name) {
        if (programTrig != null) {
            for (String aProgramTrig : programTrig) {
                if (!snap.programTriggers.contains(aProgramTrig)) {
                    snap.programTriggers.add(aProgramTrig);
                }
                if (snap.programTrigHash.containsKey(aProgramTrig)) {
                    ArrayList<String> l = snap.programTrigHash.get(aProgramTrig);
                    if (!l.contains(name)) {
                        l.add(name);
                    }
                } else {
                    ArrayList<String> l = new ArrayList<String>();
                    l.add(name);
                    snap.programTrigHash.put(aProgramTrig, l);
                }
            }
        }
    }


    /**
     * Creates a flowsheet from an XML input stream and registers it in the runtime configuration.
     *
     * @param is InputStream containing the flowsheet XML definition
     * @return MeasurementFlowSheet the parsed and registered flowsheet
     */
    public MeasurementFlowSheet createflowsheet(InputStream is) {
        ParsedFlowsheet parsed = parseFlowsheetDetailed(is, null);
        if (parsed.hasMeasurements()) {
            measurementTypeImportService.importMeasurements(parsed.root());
        }
        MeasurementFlowSheet d = parsed.sheet();

        synchronized (loadLock) {
            FlowsheetSnapshot snap = new FlowsheetSnapshot(currentSnapshot());
            registerDefinition(snap, d, null);
            snapshotRef.set(snap);
        }
        return d;
    }

    /**
     * Recursively processes XML elements to build the hierarchical item tree for a flowsheet.
     *
     * <p>This method handles two types of XML elements:</p>
     * <ul>
     *   <li><strong>{@code <header>}</strong> -- Creates a grouping node with children. Headers
     *       provide visual organization in the flowsheet UI (e.g., grouping related measurements
     *       like "Cardiovascular" or "Metabolic").</li>
     *   <li><strong>{@code <item>}</strong> -- Creates a leaf node representing an individual
     *       clinical measurement or prevention item. Items can include two types of decision
     *       support rules:
     *       <ul>
     *         <li><strong>{@code <rules>/<recommendation>}</strong> -- Time-based recommendations
     *             that fire when a measurement has not been recorded within a specified period
     *             (parsed into {@link Recommendation} objects).</li>
     *         <li><strong>{@code <ruleset>/<rule>}</strong> -- Value-based rules that color-code
     *             measurement values based on clinical thresholds (parsed into
     *             {@link TargetColour} objects and compiled into Drools rules).</li>
     *       </ul>
     *   </li>
     * </ul>
     *
     * @param elements List&lt;XmlElement&gt; the XML child elements to process
     * @param aLevels List&lt;Node&gt; the output list of nodes at the current level of the hierarchy
     * @param parent Node the parent node (null for top-level elements)
     * @param mFlowSheet MeasurementFlowSheet the flowsheet being populated with items
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private void processItems(List<XmlElement> elements, List<Node> aLevels, Node parent, MeasurementFlowSheet mFlowSheet) {
        processItems(elements, aLevels, parent, mFlowSheet, null);
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private void processItems(List<XmlElement> elements, List<Node> aLevels, Node parent,
            MeasurementFlowSheet mFlowSheet, MeasurementFlowSheet ruleSource) {
        for (XmlElement e : elements) {
            // Extract all XML attributes into a properties map for the FlowSheetItem
            Hashtable<String, String> h = new Hashtable<String, String>();
            List<XmlAttribute> attr = e.getAttributes();
            for (XmlAttribute att : attr) {
                h.put(att.getName(), att.getValue());
            }
            FlowSheetItem item = new FlowSheetItem(h);
            Node node = new Node();
            node.flowSheetItem = item;
            node.parent = parent;
            if (e.getName().equalsIgnoreCase("header")) {
                // Header elements are grouping containers -- recurse into their children
                List<XmlElement> children = e.getChildren();
                node.children = new ArrayList<Node>();
                aLevels.add(node);
                processItems(children, node.children, node, mFlowSheet, ruleSource);
            } else if (e.getName().equalsIgnoreCase("item")) {

                String itemType = h.getOrDefault(MEASUREMENT_TYPE, h.get(PREVENTION_TYPE));
                if (itemType != null) {
                    parseItemRules(e, item, itemType);
                }

                node.flowSheetItem = registerItem(mFlowSheet, item, ruleSource);
                aLevels.add(node);
            }
        }

    }

    private static FlowSheetItem registerItem(MeasurementFlowSheet sheet, FlowSheetItem item,
            MeasurementFlowSheet ruleSource) {
        // Clones reuse the matching item's compiled rules when available.
        FlowSheetItem source = ruleSource == null ? null : ruleSource.getFlowSheetItem(item.getItemName());
        if (source == null) {
            return sheet.addListItem(item);
        }
        return sheet.addListItemWithCompiledRules(item, source.getRuleBase());
    }

    private static void parseItemRules(XmlElement element, FlowSheetItem item, String itemType) {
        XmlElement rules = element.getChild(RULES);
        if (rules != null) {
            List<Recommendation> recommendations = new ArrayList<>();
            int ruleCount = 0;
            for (XmlElement recommendation : rules.getChildren("recommendation")) {
                // Preserve rule names and their XML declaration order.
                recommendations.add(new Recommendation(recommendation, itemType + (++ruleCount), itemType));
            }
            item.setRecommendations(recommendations);
        }
        XmlElement thresholds = element.getChild(RULESET);
        if (thresholds != null) {
            List<TargetColour> colours = new ArrayList<>();
            for (XmlElement rule : thresholds.getChildren("rule")) {
                colours.add(new TargetColour(rule));
            }
            if (!colours.isEmpty()) {
                item.setTargetColour(colours);
            }
        }
    }

    /**
     * Represents a node in the hierarchical tree structure of flowsheet items.
     *
     * <p>Flowsheet items are organized into a tree where {@code <header>} elements create
     * branch nodes with children, and {@code <item>} elements create leaf nodes. This
     * tree structure enables grouped display of measurements in the flowsheet UI
     * (e.g., all cardiovascular measurements under a single expandable header).</p>
     *
     * <p>The node provides stateful iteration via {@link #numSibling}, allowing sequential
     * traversal through children using {@link #getFirstChild()} followed by repeated
     * calls to {@link #getNextSibling()}.</p>
     *
     * @see FlowSheetItem
     * @see MeasurementFlowSheet#setItemHeirarchy(List)
     */
    public class Node {
        /** Reference to the parent node, or {@code null} for top-level nodes. */
        public Node parent;

        /** Child nodes (for header/grouping nodes), or {@code null} for leaf item nodes. */
        public List<Node> children;

        /** The flowsheet item data associated with this node. */
        public FlowSheetItem flowSheetItem;

        /**
         * Stateful sibling index used for iteration. Tracks the current position
         * within the parent's children list during traversal. Initialized to -1
         * (no iteration in progress).
         */
        public int numSibling = -1;

        /**
         * Returns the first child node and resets the sibling iteration counter.
         *
         * @return Node the first child, or {@code null} if this node has no children
         */
        public Node getFirstChild() {
            if (children != null && children.size() > 0) {
                numSibling = 0;
                return children.get(numSibling);
            }

            return null;
        }

        /**
         * Returns the next sibling node by advancing the parent's sibling counter.
         *
         * <p>This method modifies the parent's {@link #numSibling} state. It should be
         * called after {@link #getFirstChild()} to iterate through remaining siblings.</p>
         *
         * @return Node the next sibling, or {@code null} if no more siblings exist
         *         or this is a root node
         */
        public Node getNextSibling() {

            if (parent != null) {
                ++parent.numSibling;
                if (parent.numSibling < parent.children.size()) {
                    return parent.children.get(parent.numSibling);
                }
            }

            return null;
        }

        /**
         * Checks whether there are more siblings after the current position.
         *
         * @return boolean {@code true} if there is at least one more sibling to visit,
         *         {@code false} if this is a root node or all siblings have been visited
         */
        public boolean hasNextSibling() {
            if (parent == null) {
                return false;
            }

            return (parent.numSibling < parent.children.size() - 1);
        }
    }

    /**
     * Parses a flowsheet XML definition from an input stream into a {@link MeasurementFlowSheet}.
     *
     * <p>This is the core parsing method that converts XML into the runtime flowsheet model.
     * It performs the following steps:</p>
     * <ol>
     *   <li>Returns the parsed flowsheet alongside its XML root when measurement types must be
     *       imported (via {@link MeasurementTypeImportService}).</li>
     *   <li>Parses colour indicators that map severity keys (e.g., "HIGH", "LOW") to
     *       CSS colour values.</li>
     *   <li>Recursively processes item and header elements via
     *       {@link #processItems(List, List, Node, MeasurementFlowSheet)}.</li>
     *   <li>Extracts flowsheet-level attributes: name, display name, HTML header file,
     *       decision support rules file, trigger codes, colours, and flags.</li>
     *   <li>Compiles all item-level decision support rules into a Drools
     *       {@link org.kie.api.KieBase} via {@link MeasurementFlowSheet#loadRuleBase()}.</li>
     * </ol>
     *
     * @param is InputStream containing the flowsheet XML definition
     * @param ruleSource MeasurementFlowSheet optional base sheet supplying pre-compiled rules
     * @return ParsedFlowsheet the parsed flowsheet and optional measurement-import XML root
     */
    private record ParsedFlowsheet(MeasurementFlowSheet sheet, XmlElement root) {
        boolean hasMeasurements() {
            return root != null;
        }
    }

    private ParsedFlowsheet parseFlowsheetDetailed(InputStream is, MeasurementFlowSheet ruleSource) {
        MeasurementFlowSheet d = new MeasurementFlowSheet();
        XmlElement measurementRoot = null;

        try {
            XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
            XmlDocument doc = parser.parse(is);
            XmlElement root = doc.getRootElement();

            if (ruleSource == null && root != null && !root.getChildren("measurement").isEmpty()) {
                // Defer DB writes so batch loads import all types in a single transaction.
                measurementRoot = root;
            }

            // Parse indicator colour mappings (e.g., key="LOW" colour="blue")
            List indi = root.getChildren("indicator");
            for (int i = 0; i < indi.size(); i++) {
                XmlElement e = (XmlElement) indi.get(i);
                d.AddIndicator(e.getAttributeValue("key"), e.getAttributeValue("colour"));
            }

            // Build the hierarchical item tree from all child elements
            List<XmlElement> elements = root.getChildren();
            List<Node> aItems = new ArrayList<Node>();

            processItems(elements, aItems, null, d, ruleSource);
            d.setItemHeirarchy(aItems);

            // Extract flowsheet-level attributes from the root element
            if (root.getAttribute("name") != null) {
                d.setName(root.getAttribute("name").getValue());
            }
            if (root.getAttribute("display_name") != null) {
                d.setDisplayName(root.getAttribute("display_name").getValue());
            }

            if (root.getAttribute("top_HTML") != null) {
                d.setTopHTMLFileName(root.getAttribute("top_HTML").getValue());
            }

            // Load external DRL decision support rules file if specified (skipped when cloning rules from base)
            String rulesFile = root.getAttributeValue(DS_RULES);
            if (ruleSource == null && rulesFile != null && !rulesFile.isEmpty()) {
                d.loadRuleBase(rulesFile);
            }

            parseVisibilityAndColours(root, d);

        } catch (Exception e) {
            measurementRoot = null;
            MiscUtils.getLogger().error("Error", e);
        }

        if (ruleSource != null) {
            d.copyCompiledRulesFrom(ruleSource);
        } else {
            // Compile all item-level decision support rules into the Drools KieBase
            d.loadRuleBase();
        }
        return new ParsedFlowsheet(d, measurementRoot);
    }

    private static void parseVisibilityAndColours(XmlElement root, MeasurementFlowSheet sheet) {
        String diagnoses = root.getAttributeValue("dxcode_triggers");
        if (diagnoses != null) {
            sheet.parseDxTriggers(diagnoses);
        }
        String programs = root.getAttributeValue("program_triggers");
        if (programs != null) {
            sheet.parseProgramTriggers(programs);
        }
        String warning = root.getAttributeValue("warning_colour");
        if (warning != null) {
            sheet.setWarningColour(warning);
        }
        String recommendation = root.getAttributeValue("recommendation_colour");
        if (recommendation != null) {
            sheet.setRecommendationColour(recommendation);
        }
        String universal = root.getAttributeValue("is_universal");
        if (universal != null) {
            sheet.setUniversal("true".equals(universal));
        }
        String medical = root.getAttributeValue("is_medical");
        if (medical != null) {
            sheet.setMedical("true".equals(medical));
        }
    }

    private static boolean isNamedFlowsheet(XmlElement root) {
        String name = root.getAttributeValue("name");
        return "flowsheet".equals(root.getName()) && root.getNamespaceURI().isEmpty()
                && name != null && !name.isBlank();
    }

    /**
     * Validates a flowsheet XML string by attempting to parse it into a {@link MeasurementFlowSheet}.
     *
     * <p>This method performs the same parsing as
     * {@link #parseFlowsheetDetailed(InputStream, MeasurementFlowSheet)} but does not
     * register the result in the runtime configuration. It is used to verify that user-supplied
     * or database-stored flowsheet XML is syntactically and structurally valid before saving.</p>
     *
     * <p>Unlike {@link #createflowsheet(InputStream)}, this method returns {@code null} on any
     * parsing error rather than throwing an exception, making it safe for validation workflows.</p>
     *
     * @param data String the flowsheet XML content to validate
     * @return MeasurementFlowSheet the parsed flowsheet if valid, or {@code null} if the XML
     *         cannot be parsed or contains structural errors
     */
    public MeasurementFlowSheet validateFlowsheet(String data) {
        ParsedFlowsheet parsed = parseValidatedUpload(data);
        if (parsed == null) {
            return null;
        }
        if (parsed.hasMeasurements()) {
            try {
                measurementTypeImportService.importMeasurements(parsed.root());
            } catch (Exception e) {
                log.warn("Unable to validate uploaded flowsheet ({})", e.getClass().getSimpleName());
                return null;
            }
        }
        return parsed.sheet();
    }

    private ParsedFlowsheet parseValidatedUpload(String data) {
        if (data == null || data.isBlank()) return null;
        byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_UPLOAD_BYTES) return null;
        InputStream is = new ByteArrayInputStream(bytes);

        MeasurementFlowSheet d = new MeasurementFlowSheet();

        try {
            XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
            XmlDocument doc = parser.parse(is);
            XmlElement root = doc.getRootElement();
            // Reject unrelated XML before importing any measurement types or modifying registries.
            if (!isNamedFlowsheet(root)) return null;
            String name = root.getAttributeValue("name");
            if (name.codePointCount(0, name.length()) > MAX_UPLOAD_NAME_LENGTH) return null;

            // Parse indicator colour mappings
            List indi = root.getChildren("indicator");
            for (int i = 0; i < indi.size(); i++) {
                XmlElement e = (XmlElement) indi.get(i);
                d.AddIndicator(e.getAttributeValue("key"), e.getAttributeValue("colour"));
            }

            // Build the hierarchical item tree
            List<XmlElement> elements = root.getChildren();
            List<Node> aItems = new ArrayList<Node>();

            processItems(elements, aItems, null, d);
            d.setItemHeirarchy(aItems);

            // Extract flowsheet-level attributes
            d.setName(root.getAttributeValue("name"));
            if (root.getAttribute("display_name") != null) {
                d.setDisplayName(root.getAttribute("display_name").getValue());
            }

            if (root.getAttribute("top_HTML") != null) {
                d.setTopHTMLFileName(root.getAttribute("top_HTML").getValue());
            }

            if (root.getAttribute(DS_RULES) != null) {
                d.loadRuleBase(root.getAttribute(DS_RULES).getValue());
            }
            parseVisibilityAndColours(root, d);

            // Reject invalid rules before importing their measurement types.
            d.loadRuleBase();
            if (!d.itemRulesLoaded()) {
                return null;
            }
            XmlElement measurementRoot = !root.getChildren("measurement").isEmpty() ? root : null;
            return new ParsedFlowsheet(d, measurementRoot);
        } catch (SAXParseException e) {
            log.warn("Unable to parse uploaded flowsheet XML at line {} column {}",
                    e.getLineNumber(), e.getColumnNumber());
            return null;
        } catch (Exception e) {
            log.warn("Unable to validate uploaded flowsheet ({})", e.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Returns a personalized flowsheet by applying a list of customizations to a base flowsheet.
     *
     * <p>Creates a deep copy of the base flowsheet (via XML serialization/deserialization round-trip)
     * and then applies each {@link FlowSheetCustomization} in order. Supported customization
     * actions are:</p>
     * <ul>
     *   <li>{@link FlowSheetCustomization#ADD} -- Adds a new measurement item after the
     *       specified measurement position. The item's XML payload is parsed and its
     *       value-based rules are compiled.</li>
     *   <li>{@link FlowSheetCustomization#UPDATE} -- Replaces an existing measurement item's
     *       configuration (display name, guidelines, rules, etc.). An item whose values are marked by
     *       a rules file keeps that file unless the update has colour rules of its own.</li>
     *   <li>{@link FlowSheetCustomization#DELETE} -- Hides a measurement from the flowsheet
     *       display without removing it from the underlying data.</li>
     * </ul>
     *
     * <p>If the customization list is empty, or if any error occurs during customization,
     * the unmodified base flowsheet is returned as a fallback.</p>
     *
     * @param flowsheetName String the internal name of the base flowsheet to customize
     * @param list List&lt;FlowSheetCustomization&gt; the customizations to apply
     * @return MeasurementFlowSheet the personalized flowsheet, or the base flowsheet on error
     * @see FlowSheetCustomization
     */
    public MeasurementFlowSheet getFlowSheet(String flowsheetName, List<FlowSheetCustomization> list) {
        return customizeFlowSheet(getFlowSheet(flowsheetName), list);
    }

    /**
     * Resolves the patient/provider/clinic definition before applying item customizations.
     * Changes are applied to an independent copy so another patient's cached definition
     * is not modified. If customization fails, the resolved definition is retained.
     *
     * @param flowsheetName internal flowsheet identifier
     * @param providerNo current provider number
     * @param demographicNo patient demographic number
     * @param list ordered item customizations for this patient and provider
     * @return customized copy, or the resolved definition when no changes apply
     */
    public MeasurementFlowSheet getFlowSheet(String flowsheetName, String providerNo,
            Integer demographicNo, List<FlowSheetCustomization> list) {
        return customizeFlowSheet(getFlowSheet(flowsheetName, providerNo, demographicNo), list);
    }

    private MeasurementFlowSheet customizeFlowSheet(MeasurementFlowSheet baseFlowsheet,
            List<FlowSheetCustomization> list) {
        log.debug("IN CUSTOMIZED FLOWSHEET ");
        if (baseFlowsheet != null && list.size() > 0) {
            log.debug("IN CUSTOMIZED FLOWSHEET {}", list.size());
            try {
                // Create a deep copy of the base flowsheet via XML round-trip
                MeasurementFlowSheet personalizedFlowsheet = makeNewFlowsheet(baseFlowsheet);

                // Apply each customization action in order
                for (FlowSheetCustomization cust : list) {
                    if (FlowSheetCustomization.ADD.equals(cust.getAction())) {
                        log.debug(" CUST ADDING");
                        FlowSheetItem item = loadCustomizedItem(personalizedFlowsheet, cust);
                        if (item == null) {
                            continue;
                        }
                        // A scoped definition may omit an anchor from a broader scope.
                        // Keep the added item by appending it when that anchor is absent.
                        String anchor = cust.getMeasurement();
                        if (!personalizedFlowsheet.getMeasurementList().contains(anchor)) {
                            anchor = null;
                        }
                        personalizedFlowsheet.addAfter(anchor, item);
                    } else if (FlowSheetCustomization.UPDATE.equals(cust.getAction())) {
                        log.debug(" CUST UPDATING");
                        if (!personalizedFlowsheet.getMeasurementList().contains(cust.getMeasurement())) {
                            continue;
                        }
                        FlowSheetItem item = loadCustomizedItem(personalizedFlowsheet, cust);
                        if (item == null) {
                            continue;
                        }
                        keepRulesFile(baseFlowsheet.getFlowSheetItem(cust.getMeasurement()), item);
                        personalizedFlowsheet.updateMeasurementFlowSheetInfo(cust.getMeasurement(), item);


                    } else if (FlowSheetCustomization.DELETE.equals(cust.getAction())) {
                        if (personalizedFlowsheet.getMeasurementList().contains(cust.getMeasurement())) {
                            personalizedFlowsheet.setToHidden(cust.getMeasurement());
                        }
                        log.debug(" CUST DELETE");
                    }
                }
                // Recompile the Drools rule base after all customizations are applied
                personalizedFlowsheet.loadCustomizedRuleBase();
                return personalizedFlowsheet;
            } catch (Exception e) {
                MiscUtils.getLogger().error("Error", e);
            }
        }
        log.debug("Returning normal flowsheet");
        return baseFlowsheet;
    }

    private FlowSheetItem loadCustomizedItem(MeasurementFlowSheet flowsheet, FlowSheetCustomization customization) {
        FlowSheetItem item = getItemFromString(customization.getPayload());
        if (item == null) {
            logRejectedRule("flowsheet_customization", customization.getId());
            return null;
        }
        List<Recommendation> recommendations = item.getRecommendations();
        if (recommendations != null && recommendations.removeIf(recommendation -> {
            try {
                FlowsheetRuleValidator.validate(recommendation, item.getItemName());
                return false;
            } catch (InvalidRuleDefinitionException ignored) {
                return true;
            }
        })) {
            logRejectedRule("flowsheet_customization", customization.getId());
            if (recommendations.isEmpty()) {
                return null;
            }
        }
        if (item.getTargetColour() != null && !item.getTargetColour().isEmpty()) {
            KieBase rules = flowsheet.loadMeasurementRuleBase(item.getTargetColour());
            if (rules == null) {
                logRejectedRule("flowsheet_customization", customization.getId());
                return null;
            }
            item.setRuleBase(rules);
        }
        return item;
    }

    /**
     * Keeps marking an updated item by the rules file it has in the flowsheet. Update Flowsheet neither shows that
     * file nor stores its name, so an update cannot have meant to remove it. Colour rules set in the update are the
     * user's own choice and replace the file.
     *
     * @param original the item before any customization, or {@code null} for an item a customization added
     * @param updated the item that takes its place
     */
    private static void keepRulesFile(FlowSheetItem original, FlowSheetItem updated) {
        String rulesFile = original == null ? null : original.getAllFields().get(DS_RULES);
        boolean ownColourRules = updated.getTargetColour() != null && !updated.getTargetColour().isEmpty();
        if (rulesFile != null && !rulesFile.isBlank() && !ownColourRules) {
            updated.getAllFields().put(DS_RULES, rulesFile);
            updated.setRuleBase(original.getRuleBase());
        }
    }

    private static void logRejectedRule(String source, Integer id) {
        log.warn("Stored flowsheet rule rejected: source={} id={}", source, id);
    }

    /**
     * Returns a flowsheet resolved with scope-based overrides (patient, provider, then clinic).
     *
     * <p>Looks up custom flowsheet definitions using a cascading scope resolution strategy.
     * The scopes are checked in priority order:</p>
     * <ol>
     *   <li><strong>Patient scope</strong> -- A flowsheet customized specifically for this patient.</li>
     *   <li><strong>Provider scope</strong> -- A flowsheet customized by the provider for all
     *       their patients.</li>
     *   <li><strong>Clinic scope</strong> -- A flowsheet customized at the clinic level for
     *       all patients.</li>
     * </ol>
     *
     * <p>The name is matched against the flowsheet a custom one replaces first, then against the
     * custom flowsheets' own names, so that one made for a single patient or provider opens in
     * the charts it was made for and in no other.</p>
     *
     * <p>If no custom definition is found at any scope, the built-in (out-of-the-box)
     * flowsheet is returned. A custom flowsheet that is switched off in Manage Flowsheets, or has no
     * definition that can be read, is passed over: neither may take the place of the flowsheet it
     * was made to replace.</p>
     *
     * @param flowsheetName String the internal name of the base flowsheet
     * @param providerNo String the provider number for provider-scope lookup
     * @param demographicNo Integer the patient demographic number for patient-scope lookup;
     *        if {@code null}, replacements of a built-in flowsheet are not looked up
     * @return MeasurementFlowSheet the resolved flowsheet at the most specific scope available, or
     *         {@code null} if none of that name is known to this patient, provider or the clinic
     */
    public MeasurementFlowSheet getFlowSheet(String flowsheetName, String providerNo, Integer demographicNo) {
        MeasurementFlowSheet m = loadChartFlowSheet(flowsheetName, providerNo, demographicNo);
        // No custom definition found; fall back to the built-in flowsheet
        return m != null ? m : getFlowSheet(flowsheetName);
    }

    private MeasurementFlowSheet loadChartFlowSheet(String flowsheetName, String providerNo, Integer demographicNo) {
        if (demographicNo != null) {
            MeasurementFlowSheet patientSheet = importChartSheet(
                    replacingDefinition(flowSheetUserCreatedDao.findByPatientScope(flowsheetName, demographicNo)));
            if (patientSheet != null) {
                return patientSheet;
            }
            MeasurementFlowSheet providerSheet = importChartSheet(
                    replacingDefinition(flowSheetUserCreatedDao.findByProviderScope(flowsheetName, providerNo)));
            if (providerSheet != null) {
                return providerSheet;
            }
            MeasurementFlowSheet clinicSheet = importChartSheet(
                    replacingDefinition(flowSheetUserCreatedDao.findByClinicScope(flowsheetName)));
            if (clinicSheet != null) {
                return clinicSheet;
            }
        }
        return getFlowSheetByName(flowsheetName, providerNo, demographicNo);
    }

    /** The custom flowsheet that opens in place of another one: its record and parsed definition. */
    private record Replacement(FlowSheetUserCreated row, ParsedFlowsheet parsed) {
    }

    /** Cascading scope resolution, patient, provider, clinic; {@code null} when nothing replaces the flowsheet. */
    private Replacement replacementFor(String flowsheetName, String providerNo, Integer demographicNo) {
        if (demographicNo == null) {
            return null;
        }
        FlowSheetUserCreated row = flowSheetUserCreatedDao.findByPatientScope(flowsheetName, demographicNo);
        ParsedFlowsheet parsed = replacingDefinition(row);
        if (parsed == null) {
            row = flowSheetUserCreatedDao.findByProviderScope(flowsheetName, providerNo);
            parsed = replacingDefinition(row);
        }
        if (parsed == null) {
            row = flowSheetUserCreatedDao.findByClinicScope(flowsheetName);
            parsed = replacingDefinition(row);
        }
        return parsed == null ? null : new Replacement(row, parsed);
    }

    /** What the record puts in place of another flowsheet; {@code null} while it is switched off or cannot be read. */
    private ParsedFlowsheet replacingDefinition(FlowSheetUserCreated fsuc) {
        return isSwitchedOff(fsuc) ? null : storedDefinitionParsed(fsuc);
    }

    /** Whether an administrator switched the custom flowsheet off in Manage Flowsheets. */
    private boolean isSwitchedOff(FlowSheetUserCreated fsuc) {
        // Read with the record, not from the settings kept in memory, which a reload empties for a moment.
        Flowsheet setting = fsuc == null ? null : flowsheetDao.findByName(fsuc.getName());
        return setting != null && !setting.isEnabled();
    }

    /**
     * Lists the flowsheets made for this patient or this provider only, which are not among the
     * clinic's registered ones. Those switched off in Manage Flowsheets are left out. Their items
     * are not loaded: this serves lists of links.
     *
     * @param providerNo the provider whose own flowsheets are wanted
     * @param demographicNo the patient whose own flowsheets are wanted
     * @param offered names of the flowsheets the user can already open from the same list. The one
     *        version that opens under such an entry is left out; every other one needs its own link
     * @return the flowsheets with their name, title and triggers
     */
    public List<MeasurementFlowSheet> getScopedFlowsheets(String providerNo, Integer demographicNo,
            Collection<String> offered) {
        List<MeasurementFlowSheet> scoped = new ArrayList<>();
        for (FlowSheetUserCreated fsuc : flowSheetUserCreatedDao.getAllUserCreatedFlowSheets()) {
            boolean own = FlowSheetUserCreated.SCOPE_PATIENT.equals(fsuc.getScope())
                    ? fsuc.getScopeDemographicNo() != null && fsuc.getScopeDemographicNo().equals(demographicNo)
                    : isForOnePatientOrProvider(fsuc) && fsuc.getScopeProviderNo() != null
                            && fsuc.getScopeProviderNo().equals(providerNo);
            if (own && !isSwitchedOff(fsuc) && !opensUnderOfferedName(fsuc, providerNo, demographicNo, offered)) {
                scoped.add(withRecordSettings(new MeasurementFlowSheet(), fsuc));
            }
        }
        return scoped;
    }

    /**
     * Lists every flowsheet made for one patient or one provider, whoever it is, for the
     * administrator who switches flowsheets on and off. Their items are not loaded.
     *
     * @return the flowsheets with their name, title and triggers
     */
    public List<MeasurementFlowSheet> getAllScopedFlowsheets() {
        List<MeasurementFlowSheet> scoped = new ArrayList<>();
        for (FlowSheetUserCreated fsuc : flowSheetUserCreatedDao.getAllUserCreatedFlowSheets()) {
            if (isForOnePatientOrProvider(fsuc)) {
                scoped.add(withRecordSettings(new MeasurementFlowSheet(), fsuc));
            }
        }
        return scoped;
    }

    private boolean opensUnderOfferedName(FlowSheetUserCreated fsuc, String providerNo, Integer demographicNo,
            Collection<String> offered) {
        if (fsuc.getTemplate() == null || !offered.contains(fsuc.getTemplate())) {
            return false;
        }
        Replacement replacement = replacementFor(fsuc.getTemplate(), providerNo, demographicNo);
        return replacement != null && Objects.equals(replacement.row().getId(), fsuc.getId());
    }

    private static boolean isForOnePatientOrProvider(FlowSheetUserCreated fsuc) {
        return FlowSheetUserCreated.SCOPE_PATIENT.equals(fsuc.getScope())
                || FlowSheetUserCreated.isProviderScope(fsuc.getScope());
    }

    /**
     * Builds a custom flowsheet from its record. Without a definition that can be read it is an
     * empty sheet that still opens: its items may all be customizations.
     */
    private MeasurementFlowSheet buildCustomFlowsheet(FlowSheetUserCreated fsuc, MeasurementFlowSheet parsedSheet) {
        MeasurementFlowSheet m = parsedSheet == null ? new MeasurementFlowSheet() : parsedSheet;
        if (m.getIndicatorHashtable().isEmpty()) {
            addIndicatorsInCustomFlowsheet(m);
        }
        return withRecordSettings(m, fsuc);
    }

    /** The name, title, triggers and colours are the record's, whatever the stored definition says. */
    private static MeasurementFlowSheet withRecordSettings(MeasurementFlowSheet m, FlowSheetUserCreated fsuc) {
        m.setName(fsuc.getName());
        m.setDisplayName(fsuc.getDisplayName() != null ? fsuc.getDisplayName() : fsuc.getName());
        if (fsuc.getDxcodeTriggers() != null) {
            m.parseDxTriggers(fsuc.getDxcodeTriggers());
        }
        if (fsuc.getWarningColour() != null) {
            m.setWarningColour(fsuc.getWarningColour());
        }
        if (fsuc.getRecommendationColour() != null) {
            m.setRecommendationColour(fsuc.getRecommendationColour());
        }
        return m;
    }

    /**
     * Reads the definition a custom flowsheet's record holds without importing its measurement types.
     *
     * @param fsuc the record, or {@code null}
     * @return the parsed definition, or {@code null} when there is no record or it holds none that can be read
     */
    private ParsedFlowsheet storedDefinitionParsed(FlowSheetUserCreated fsuc) {
        if (fsuc == null || fsuc.getXmlContent() == null || fsuc.getXmlContent().isBlank()) {
            return null;
        }
        // The flowsheet manager stores the definition in a namespace the reader does not know.
        String xml = fsuc.getXmlContent().replace("<flowsheet xmlns=\"flowsheets.oscarehr.org\"", "<flowsheet");
        ParsedFlowsheet parsed = parseFlowsheetDetailed(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), null);
        MeasurementFlowSheet m = parsed.sheet();
        if (!m.itemRulesLoaded()) {
            logRejectedRule("FlowSheetUserCreated", fsuc.getId());
        }
        // For XML that cannot be read, parseFlowsheetDetailed logs the error and returns an empty sheet.
        return m.getName() == null && m.getMeasurementList().isEmpty() ? null : parsed;
    }

    private MeasurementFlowSheet importChartSheet(ParsedFlowsheet parsed) {
        if (parsed == null) {
            return null;
        }
        if (parsed.hasMeasurements()) {
            try {
                measurementTypeImportService.importMeasurements(parsed.root());
            } catch (RuntimeException failure) {
                log.error("Error importing measurement types for custom flowsheet: {}", LogSafe.exceptionTrace(failure));
                return null;
            }
        }
        return parsed.sheet();
    }

    /**
     * Returns a custom flowsheet by its own internal name with scope-based resolution, or {@code null} if none exists.
     *
     * <p>Unlike {@link #getFlowSheet(String, String, Integer)}, this method finds a flowsheet by
     * its own name rather than that of the flowsheet it replaces, and has no built-in fallback.</p>
     *
     * @param flowsheetName String the internal name of the flowsheet to look up
     * @param providerNo String the provider number for provider-scope lookup
     * @param demographicNo Integer the patient demographic number for patient-scope lookup;
     *        if {@code null}, patient scope is skipped
     * @return MeasurementFlowSheet the resolved custom flowsheet, empty when its record holds no
     *         definition that can be read, or {@code null} if no record exists at any scope
     */
    public MeasurementFlowSheet getFlowSheetByName(String flowsheetName, String providerNo, Integer demographicNo) {
        // Cascading scope resolution by name: patient -> provider -> clinic
        FlowSheetUserCreated fsuc = demographicNo == null ? null
                : flowSheetUserCreatedDao.findByPatientScopeName(flowsheetName, demographicNo);
        if (fsuc == null) {
            fsuc = flowSheetUserCreatedDao.findByProviderScopeName(flowsheetName, providerNo);
        }
        if (fsuc == null) {
            fsuc = flowSheetUserCreatedDao.findByClinicScopeName(flowsheetName);
        }
        if (fsuc == null) {
            return null;
        }
        return buildCustomFlowsheet(fsuc, importChartSheet(storedDefinitionParsed(fsuc)));
    }

    /**
     * Returns the base (non-customized) flowsheet by its internal name.
     *
     * @param flowsheetName String the internal name of the flowsheet (e.g., "DM", "HTN")
     * @return MeasurementFlowSheet the flowsheet, or {@code null} if no flowsheet with that
     *         name is loaded
     */
    public MeasurementFlowSheet getFlowSheet(String flowsheetName) {
        FlowsheetSnapshot snap = currentSnapshot();
        MeasurementFlowSheet sheet = snap.flowsheets.get(flowsheetName);
        log.debug("GET FLOWSHEET {}  {}", flowsheetName, sheet);
        return sheet;
    }

    /**
     * Returns the list of XML flowsheet definition files injected by Spring.
     *
     * @return List&lt;File&gt; the file-based flowsheet definition files
     */
    public List<File> getFlowSheets() {
        return flowSheets;
    }

    /**
     * Sets the list of XML flowsheet definition files, called by Spring during bean initialization.
     *
     * <p>This is a Spring property setter. The flowsheet files are typically configured in the
     * Spring application context XML with a list of classpath or filesystem references to
     * flowsheet XML definitions.</p>
     *
     * @param flowSheets List&lt;File&gt; the flowsheet definition files to load
     */
    public void setFlowSheets(List<File> flowSheets) {
        log.debug("SETTING FLOWSHEETS");
        this.flowSheets = flowSheets;
    }


    /**
     * Creates a deep copy of a flowsheet via XML serialization and re-parsing.
     *
     * <p>This method serializes the given flowsheet to XML, then re-parses that XML into
     * a new {@link MeasurementFlowSheet} instance. This XML round-trip ensures a fully
     * independent copy that can be safely modified (e.g., for per-patient customizations)
     * without affecting the cached base flowsheet.</p>
     *
     * <p>Because the source flowsheet is already loaded in memory, cloning skips redundant
     * {@link MeasurementTypeImportService} database checks and reuses the base's compiled immutable
     * {@link KieBase} state (both flowsheet-level and per-item) while preserving exact
     * {@code #4433} rule precedence.</p>
     *
     * @param mFlowsheet MeasurementFlowSheet the source flowsheet to copy
     * @return MeasurementFlowSheet a new independent copy of the flowsheet
     * @throws Exception if XML serialization or parsing fails
     */
    public MeasurementFlowSheet makeNewFlowsheet(MeasurementFlowSheet mFlowsheet) throws Exception {
        XmlElement va = exportFlowsheet(mFlowsheet, false);
        // The copy takes the base's compiled rule state directly instead of loading or compiling DRL again.
        va.removeAttribute(DS_RULES);

        // Serialize to XML bytes and re-parse to create an independent copy
        ByteArrayOutputStream byteArrayout = new ByteArrayOutputStream();
        byteArrayout.write(va.toXml(XmlFormat.raw()).getBytes(StandardCharsets.UTF_8));

        InputStream is = new ByteArrayInputStream(byteArrayout.toByteArray());

        return parseFlowsheetDetailed(is, mFlowsheet).sheet();
    }

    /**
     * Parses an XML string representation of a single flowsheet item into a {@link FlowSheetItem}.
     *
     * <p>Used to deserialize flowsheet item payloads stored in {@link FlowSheetCustomization}
     * records. The XML string should represent a single {@code <item>} element with optional
     * nested {@code <rules>} and {@code <ruleset>} children for decision support rules.</p>
     *
     * <p>The method parses both time-based recommendations ({@code <rules>/<recommendation>})
     * and value-based threshold rules ({@code <ruleset>/<rule>}) from the XML, identical to
     * the parsing done in {@link #processItems(List, List, Node, MeasurementFlowSheet)}.</p>
     *
     * @param s String the XML representation of a flowsheet item
     * @return FlowSheetItem the parsed item with its rules and attributes, or {@code null}
     *         if parsing fails
     * @see FlowSheetCustomization#getPayload()
     */
    public FlowSheetItem getItemFromString(String s) {
        FlowSheetItem item = null;
        try {
            XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
            XmlDocument doc = parser.parse(new StringReader(s));
            XmlElement root = doc.getRootElement();

            // Extract all XML attributes into a properties map
            List<XmlAttribute> attr = root.getAttributes();
            Hashtable<String, String> h = new Hashtable<String, String>();
            for (XmlAttribute att : attr) {
                h.put(att.getName(), att.getValue());
            }
            item = new FlowSheetItem(h);

            // Preserve the legacy rule-name prefix, including "null" for an absent measurement type.
            parseItemRules(root, item, String.valueOf(h.get(MEASUREMENT_TYPE)));
        } catch (Exception e) {
            return null;
        }
        return item;
    }


    /**
     * Serializes a {@link FlowSheetItem} into an XML {@link XmlElement} for export.
     *
     * <p>This is the inverse of {@link #getItemFromString(String)}. It converts a runtime
     * {@link FlowSheetItem} back into XML format suitable for storage in the database
     * or for inclusion in an exported flowsheet definition. All item attributes, time-based
     * recommendation rules, and value-based threshold rules are serialized.</p>
     *
     * @param fsi FlowSheetItem the item to serialize
     * @return XmlElement the XML element representing the item
     * @see #getItemFromString(String)
     */
    public XmlElement getItemFromObject(FlowSheetItem fsi) {
        XmlElement item = new XmlElement("item");

        Map h2 = fsi.getAllFields();

        // Serialize item attributes, skipping any that are null
        addAttributeifValueNotNull(item, PREVENTION_TYPE, fsi.getPreventionType());
        addAttributeifValueNotNull(item, MEASUREMENT_TYPE, fsi.getMeasurementType());
        addAttributeifValueNotNull(item, "display_name", fsi.getDisplayName());
        addAttributeifValueNotNull(item, "guideline", fsi.getGuideline());
        addAttributeifValueNotNull(item, "graphable", (String) h2.get("graphable"));
        addAttributeifValueNotNull(item, DS_RULES, (String) h2.get(DS_RULES));
        addAttributeifValueNotNull(item, "value_name", fsi.getValueName());

        // Serialize decision support rules only for measurement items (not prevention items)
        if (h2.get(MEASUREMENT_TYPE) != null) {
            log.debug("Measurement type {}", h2.get(MEASUREMENT_TYPE));

            // Serialize time-based recommendations into <rules> element
            List<Recommendation> dsR = fsi.getRecommendations();
            if (dsR != null) {
                XmlElement rules = new XmlElement(RULES);
                for (Recommendation e : dsR) {
                    log.debug("BEFORE ADDING ");
                    rules.addContent(e.getFlowsheetXML());
                }
                item.addContent(rules);
            }

            // Serialize value-based threshold rules into <ruleset> element
            List<TargetColour> targetColour = fsi.getTargetColour();

            if (targetColour != null) {
                XmlElement ruleset = new XmlElement(RULESET);

                for (TargetColour t : targetColour) {
                    ruleset.addContent(t.getFlowsheetXML());
                }
                item.addContent(ruleset);
            }
        }
        return item;
    }


    /**
     * Exports an entire flowsheet to an XML {@link XmlElement} for serialization.
     *
     * <p>This method produces a complete XML representation of a {@link MeasurementFlowSheet},
     * including:</p>
     * <ul>
     *   <li>Flowsheet-level attributes (name, display name, colours, triggers, HTML header file,
     *       flowsheet-level {@code ds_rules} file, and the universal/medical flags).</li>
     *   <li>Indicator colour definitions (e.g., HIGH_1 = red, LOW = blue).</li>
     *   <li>All measurement and prevention items with their rules.</li>
     *   <li>Measurement type definitions via {@link ExportMeasurementType}, allowing the
     *       exported XML to be self-contained and importable on another system.</li>
     * </ul>
     *
     * <p>This method is used by {@link #makeNewFlowsheet(MeasurementFlowSheet)} for deep
     * copying and can also be used for flowsheet export/backup functionality.</p>
     *
     * @param mFlowsheet MeasurementFlowSheet the flowsheet to export
     * @return XmlElement the root {@code <flowsheet>} element containing the full definition
     */
    public XmlElement getExportFlowsheet(MeasurementFlowSheet mFlowsheet) {
        return exportFlowsheet(mFlowsheet, true);
    }

    private XmlElement exportFlowsheet(MeasurementFlowSheet mFlowsheet, boolean includeMeasurementDefinitions) {
        EctMeasurementTypeBeanHandler mType = includeMeasurementDefinitions
                ? measurementTypeBeanHandler
                : null;
        XmlElement va = new XmlElement("flowsheet");


        // Serialize flowsheet-level attributes. makeNewFlowsheet re-parses this element to copy a
        // flowsheet for customization, so every root attribute createflowsheet reads must be
        // written here, in the form createflowsheet reads it, or the copy silently loses it (#4433).
        addAttributeifValueNotNull(va, "name", mFlowsheet.getName());
        addAttributeifValueNotNull(va, "display_name", mFlowsheet.getDisplayName());
        addAttributeifValueNotNull(va, "warning_colour", mFlowsheet.getWarningColour());
        addAttributeifValueNotNull(va, "recommendation_colour", mFlowsheet.getRecommendationColour());
        // top_HTML is a file name; the rendered HTML (getTopHTMLStream) would be re-read as a name.
        addAttributeifValueNotNull(va, "top_HTML", mFlowsheet.getTopHTMLFileName());
        // Without ds_rules the copy never loads the flowsheet's DRL and has no decision support.
        addAttributeifValueNotNull(va, DS_RULES, mFlowsheet.getDsRulesFileName());
        addAttributeifValueNotNull(va, "dxcode_triggers", mFlowsheet.getDxTriggersString());
        addAttributeifValueNotNull(va, "program_triggers", mFlowsheet.getProgramTriggersString());
        // Flags are written only when they differ from createflowsheet's defaults.
        if (mFlowsheet.isUniversal()) {
            va.setAttribute("is_universal", "true");
        }
        if (!mFlowsheet.isMedical()) {
            va.setAttribute("is_medical", "false");
        }

        // Serialize indicator colour mappings (severity key -> CSS colour)
        Hashtable indicatorHash = mFlowsheet.getIndicatorHashtable();
        Enumeration enu = indicatorHash.keys();
        while (enu.hasMoreElements()) {
            String key = (String) enu.nextElement();
            XmlElement ind = new XmlElement("indicator");
            addAttributeifValueNotNull(ind, "key", key);
            addAttributeifValueNotNull(ind, "colour", (String) indicatorHash.get(key));
            va.addContent(ind);
        }

        List<String> measurements = mFlowsheet.getMeasurementList();

        log.debug("SET HAS MEASUREMENTS" + measurements);
        if (measurements != null) {
            for (String mstring : measurements) {
                va.addContent(exportItem(mFlowsheet, mstring));

                if (includeMeasurementDefinitions) {
                    EctMeasurementTypesBean measurementTypesBean = mType.getMeasurementType(mstring);
                    // Include the measurement type definition for self-contained export
                    if (measurementTypesBean != null) {
                        ExportMeasurementType emt = new ExportMeasurementType(validationsDao);
                        XmlElement export = emt.exportElement(measurementTypesBean);
                        va.addContent(export);
                    } else {
                        log.debug("--- not loaded --- {}", mstring);
                    }
                }
            }
        }
        return va;
    }

    private XmlElement exportItem(MeasurementFlowSheet mFlowsheet, String mstring) {
        Map h2 = mFlowsheet.getMeasurementFlowSheetInfo(mstring);

        XmlElement item = new XmlElement("item");


        addAttributeifValueNotNull(item, PREVENTION_TYPE, (String) h2.get(PREVENTION_TYPE));
        addAttributeifValueNotNull(item, MEASUREMENT_TYPE, (String) h2.get(MEASUREMENT_TYPE));
        addAttributeifValueNotNull(item, "display_name", (String) h2.get("display_name"));
        addAttributeifValueNotNull(item, "guideline", (String) h2.get("guideline"));
        addAttributeifValueNotNull(item, "graphable", (String) h2.get("graphable"));
        addAttributeifValueNotNull(item, "value_name", (String) h2.get("value_name"));
        addAttributeifValueNotNull(item, DS_RULES, (String) h2.get(DS_RULES));

        // Rules are exported for prevention items as well as measurement items: processItems()
        // attaches <rules> to both (Flu, PAP, MAM, ... on Diabetes, HIV and Periodic Health
        // Visit), and customizeFlowSheet() rebuilds every customized copy from this export, so a
        // measurement-only guard here silently dropped those reminders (#4433). Items are keyed
        // by their measurement or prevention type, which is mstring.
        // Serialize time-based recommendations into <rules> child element
        List<Recommendation> dsR = mFlowsheet.getDSElements(mstring);
        if (dsR != null) {
            XmlElement rules = new XmlElement(RULES);
            for (Recommendation e : dsR) {
                rules.addContent(e.getFlowsheetXML());
            }
            item.addContent(rules);
        }

        // Serialize value-based threshold rules into <ruleset> child element
        FlowSheetItem fsi = mFlowsheet.getFlowSheetItem(mstring);
        List<TargetColour> targetColour = fsi.getTargetColour();

        if (targetColour != null) {
            XmlElement ruleset = new XmlElement(RULESET);

            for (TargetColour t : targetColour) {
                ruleset.addContent(t.getFlowsheetXML());
            }
            item.addContent(ruleset);
        }

        return item;
    }

    /**
     * Conditionally sets an XML attribute on an element, skipping null values.
     *
     * <p>Helper method to avoid setting attributes with null values, which would
     * throw a {@link NullPointerException}.</p>
     *
     * @param element XmlElement the element to set the attribute on
     * @param attr String the attribute name
     * @param value String the attribute value, or {@code null} to skip
     */
    private void addAttributeifValueNotNull(XmlElement element, String attr, String value) {
        if (value != null) {
            element.setAttribute(attr, value);
        }
    }

    /**
     * Adds default indicator colour mappings to a user-created flowsheet.
     *
     * <p>User-created flowsheets (from {@link FlowSheetUserCreated} records) do not include
     * indicator definitions in their simplified data model, so this method applies a standard
     * set of clinical severity indicators:</p>
     * <ul>
     *   <li><strong>HIGH_1</strong> -- Critical high, displayed as red (#E00000)</li>
     *   <li><strong>HIGH</strong> -- Above normal, displayed as orange</li>
     *   <li><strong>LOW</strong> -- Below normal, displayed as light blue (#9999FF)</li>
     * </ul>
     *
     * @param m MeasurementFlowSheet the user-created flowsheet to add indicators to
     */
    public void addIndicatorsInCustomFlowsheet(MeasurementFlowSheet m) {
        m.AddIndicator("HIGH_1", "#E00000");
        m.AddIndicator("HIGH", "orange");
        m.AddIndicator("LOW", "#9999FF");
    }


}
