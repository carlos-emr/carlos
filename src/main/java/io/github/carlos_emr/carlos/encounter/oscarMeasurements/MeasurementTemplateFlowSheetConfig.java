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
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.commons.io.IOUtils;
import org.apache.logging.log4j.Logger;
import org.kie.api.KieBase;
import org.xml.sax.SAXParseException;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.dao.FlowsheetDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetCustomization;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.commn.model.Flowsheet;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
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
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.ImportMeasurementTypes;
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

    /**
     * Immutable-reference container published atomically on every load/reload so concurrent
     * readers never observe cleared or partially populated flowsheet registries.
     */
    private static final class FlowsheetSnapshot {
        final ArrayList<String> dxTriggers;
        final ArrayList<String> programTriggers;
        final Hashtable<String, ArrayList<String>> dxTrigHash;
        final HashMap<String, ArrayList<String>> programTrigHash;
        final Hashtable<String, String> flowsheetDisplayNames;
        final ArrayList<String> universalFlowSheets;
        final Hashtable<String, MeasurementFlowSheet> flowsheets;
        final HashMap<String, Flowsheet> flowsheetSettings;

        FlowsheetSnapshot() {
            this(
                    new ArrayList<String>(),
                    new ArrayList<String>(),
                    new Hashtable<String, ArrayList<String>>(),
                    new HashMap<String, ArrayList<String>>(),
                    new Hashtable<String, String>(),
                    new ArrayList<String>(),
                    new Hashtable<String, MeasurementFlowSheet>(),
                    new HashMap<String, Flowsheet>());
        }

        FlowsheetSnapshot(
                ArrayList<String> dxTriggers,
                ArrayList<String> programTriggers,
                Hashtable<String, ArrayList<String>> dxTrigHash,
                HashMap<String, ArrayList<String>> programTrigHash,
                Hashtable<String, String> flowsheetDisplayNames,
                ArrayList<String> universalFlowSheets,
                Hashtable<String, MeasurementFlowSheet> flowsheets,
                HashMap<String, Flowsheet> flowsheetSettings) {
            this.dxTriggers = dxTriggers;
            this.programTriggers = programTriggers;
            this.dxTrigHash = dxTrigHash;
            this.programTrigHash = programTrigHash;
            this.flowsheetDisplayNames = flowsheetDisplayNames;
            this.universalFlowSheets = universalFlowSheets;
            this.flowsheets = flowsheets;
            this.flowsheetSettings = flowsheetSettings;
        }
    }

    /** Serializes initial loading, full reloads, and runtime registrations. */
    private final Object loadLock = new Object();

    /** Published flowsheet snapshot; {@code null} until {@link #loadFlowsheets()} completes. */
    private final AtomicReference<FlowsheetSnapshot> snapshotRef = new AtomicReference<>();

    /** List of XML flowsheet definition files injected by Spring configuration. */
    private List<File> flowSheets;

    /** All diagnosis codes that serve as triggers across all loaded flowsheets. */
    ArrayList<String> dxTriggers = new ArrayList<String>();

    /** All program IDs that serve as triggers across all loaded flowsheets. */
    ArrayList<String> programTriggers = new ArrayList<String>();

    /**
     * Maps each diagnosis code to the list of flowsheet names it triggers.
     * A single diagnosis code can activate multiple flowsheets.
     */
    Hashtable<String, ArrayList<String>> dxTrigHash = new Hashtable<String, ArrayList<String>>();

    /**
     * Maps each program ID to the list of flowsheet names it triggers.
     * A single program can activate multiple flowsheets.
     */
    HashMap<String, ArrayList<String>> programTrigHash = new HashMap<String, ArrayList<String>>();

    /** Maps flowsheet internal names to their human-readable display names. */
    Hashtable<String, String> flowsheetDisplayNames = new Hashtable<String, String>();

    /** Names of flowsheets that appear for all patients regardless of diagnosis or program. */
    ArrayList<String> universalFlowSheets = new ArrayList<String>();

    /** Maps flowsheet names to their source XML files (file-based flowsheets only). */
    Hashtable<String, File> flowsheetFiles = new Hashtable<String, File>();

    /** Singleton instance, set via {@link #afterPropertiesSet()} during Spring initialization. */
    static volatile MeasurementTemplateFlowSheetConfig measurementTemplateFlowSheetConfig;

    /** Loaded and parsed flowsheet configurations, keyed by flowsheet name. Null until first load. */
    volatile Hashtable<String, MeasurementFlowSheet> flowsheets = null;

    /** Database-level settings for each flowsheet (enabled/disabled state, external flag). */
    HashMap<String, Flowsheet> flowsheetSettings = null;

    /**
     * Returns the mapping of flowsheet names to their source XML files on disk.
     *
     * <p>This map only contains file-based flowsheets (not database-stored or user-created ones).</p>
     *
     * @return Hashtable&lt;String, File&gt; map of flowsheet names to their XML definition files
     */
    public Hashtable<String, File> getFileMap() {
        return flowsheetFiles;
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
        measurementTemplateFlowSheetConfig = this;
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
        MeasurementTemplateFlowSheetConfig config = measurementTemplateFlowSheetConfig;
        if (config.snapshotRef.get() == null && config.flowsheets == null) {
            config.ensureLoaded();
        }
        return config;
    }

    private void ensureLoaded() {
        synchronized (loadLock) {
            if (snapshotRef.get() == null && flowsheets == null) {
                loadFlowsheets();
            }
        }
    }

    private FlowsheetSnapshot currentSnapshot() {
        FlowsheetSnapshot snap = snapshotRef.get();
        if (snap != null) {
            return snap;
        }
        Hashtable<String, MeasurementFlowSheet> currentFlowsheets = this.flowsheets;
        return new FlowsheetSnapshot(
                this.dxTriggers,
                this.programTriggers,
                this.dxTrigHash,
                this.programTrigHash,
                this.flowsheetDisplayNames,
                this.universalFlowSheets,
                currentFlowsheets != null ? currentFlowsheets : new Hashtable<String, MeasurementFlowSheet>(),
                this.flowsheetSettings);
    }

    private void publishSnapshot(FlowsheetSnapshot built) {
        this.dxTriggers = built.dxTriggers;
        this.programTriggers = built.programTriggers;
        this.dxTrigHash = built.dxTrigHash;
        this.programTrigHash = built.programTrigHash;
        this.flowsheetDisplayNames = built.flowsheetDisplayNames;
        this.universalFlowSheets = built.universalFlowSheets;
        this.flowsheets = built.flowsheets;
        this.flowsheetSettings = built.flowsheetSettings;
        this.snapshotRef.set(built);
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
        log.debug("Triggers size " + snap.dxTriggers.size());
        for (int i = 0; i < snap.dxTriggers.size(); i++) {
            String dx = snap.dxTriggers.get(i);
            log.debug("Checking dx " + dx);
            if (coll.contains(dx) && !alist.contains(dx)) {
                log.debug("coll contains " + dx);
                ArrayList<String> triggeredFlowsheets = snap.dxTrigHash.get(dx);
                if (triggeredFlowsheets == null) {
                    continue;
                }
                log.debug("Size of flowsheets for " + dx + " is " + triggeredFlowsheets.size());
                // Add each matching flowsheet, preventing duplicates
                for (int j = 0; j < triggeredFlowsheets.size(); j++) {
                    String flowsheet = triggeredFlowsheets.get(j);
                    if (!alist.contains(flowsheet)) {
                        log.debug("adding flowsheet " + flowsheet);
                        alist.add(flowsheet);
                    }
                }
            }
        }
        log.debug("alist size " + alist.size());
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

        log.debug("Triggers size " + snap.programTriggers.size());
        for (int i = 0; i < snap.programTriggers.size(); i++) {
            String programId = snap.programTriggers.get(i);
            log.debug("Checking programId " + programId);
            if (coll.contains(programId) && !alist.contains(programId)) {
                ArrayList<String> triggeredFlowsheets = snap.programTrigHash.get(programId);
                if (triggeredFlowsheets == null) {
                    continue;
                }
                log.debug("Size of flowsheets for " + programId + " is " + triggeredFlowsheets.size());
                for (int j = 0; j < triggeredFlowsheets.size(); j++) {
                    String flowsheet = triggeredFlowsheets.get(j);
                    if (!alist.contains(flowsheet)) {
                        log.debug("adding flowsheet " + flowsheet);
                        alist.add(flowsheet);
                    }
                }
            }
        }
        log.debug("alist size " + alist.size());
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
        synchronized (loadLock) {
            FlowsheetSnapshot snap = ensureMutableSnapshot();
            if (m.getName() == null || m.getName().equals("")) {
                // Auto-generate a unique name for unnamed flowsheets
                m.setName("U" + (snap.flowsheets.size() + 1));
            }

            snap.flowsheets.put(m.getName(), m);
            snap.flowsheetDisplayNames.put(m.getName(), m.getDisplayName());
            addTriggers(snap, m.getDxTriggers(), m.getName());
            return m.getName();
        }
    }

    private FlowsheetSnapshot ensureMutableSnapshot() {
        FlowsheetSnapshot snap = snapshotRef.get();
        if (snap != null) {
            return snap;
        }
        if (this.flowsheets == null) {
            this.flowsheets = new Hashtable<String, MeasurementFlowSheet>();
        }
        FlowsheetSnapshot fallback = new FlowsheetSnapshot(
                this.dxTriggers,
                this.programTriggers,
                this.dxTrigHash,
                this.programTrigHash,
                this.flowsheetDisplayNames,
                this.universalFlowSheets,
                this.flowsheets,
                this.flowsheetSettings);
        snapshotRef.set(fallback);
        return fallback;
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
        FlowsheetDao flowsheetDao = (FlowsheetDao) SpringUtils.getBean(FlowsheetDao.class);
        Flowsheet fs = flowsheetDao.findByName(name);
        if (fs != null) {
            fs.setEnabled(true);
            flowsheetDao.merge(fs);
        } else {
            // Create a new tracking record for this externally-defined flowsheet
            fs = new Flowsheet();
            fs.setCreatedDate(new Date());
            fs.setEnabled(true);
            fs.setExternal(true);
            fs.setName(name);
            flowsheetDao.persist(fs);
        }
        reloadFlowsheets();
    }

    /**
     * Disables a flowsheet by updating its database record and reloading all configurations.
     *
     * <p>If a database record exists for the flowsheet, its enabled flag is set to {@code false}. If no record
     * exists, a new disabled, external record is created for tracking purposes.</p>
     *
     * @param name String the internal name of the flowsheet to disable
     */
    public void disableFlowsheet(String name) {
        FlowsheetDao flowsheetDao = (FlowsheetDao) SpringUtils.getBean(FlowsheetDao.class);
        Flowsheet fs = flowsheetDao.findByName(name);
        if (fs != null) {
            fs.setEnabled(false);
            flowsheetDao.merge(fs);
        } else {
            // Create a new tracking record for this externally-defined flowsheet
            fs = new Flowsheet();
            fs.setCreatedDate(new Date());
            fs.setEnabled(false);
            fs.setExternal(true);
            fs.setName(name);
            flowsheetDao.persist(fs);
        }
        reloadFlowsheets();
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
        synchronized (loadLock) {
            loadFlowsheets();
        }
    }

    /**
     * Loads all flowsheet definitions from the three configuration sources.
     *
     * <p>This method performs the complete flowsheet initialization in three phases:</p>
     * <ol>
     *   <li><strong>Phase 1 -- File-based flowsheets:</strong> Reads each XML file from the
     *       Spring-injected {@code flowSheets} list, parses it into a {@link MeasurementFlowSheet},
     *       and categorizes it as universal, diagnosis-triggered, or program-triggered.</li>
     *   <li><strong>Phase 2 -- User-created flowsheets:</strong> Loads simplified flowsheet
     *       definitions from the database via {@link FlowSheetUserCreatedDao}. These have
     *       fewer configuration options and always receive default indicator colours.</li>
     *   <li><strong>Phase 3 -- Database-stored flowsheets:</strong> Loads full XML flowsheet
     *       content stored in the {@link Flowsheet} entity. External flowsheets (those whose
     *       definitions come from files, not the database) are skipped.</li>
     * </ol>
     *
     * <p>Database {@link Flowsheet} records are preloaded once via {@link FlowsheetDao#findAll()}
     * and indexed by name before Phases 1--3 so each file-based and user-created flowsheet resolves
     * its settings record in memory instead of issuing N+1 {@code findByName} queries.</p>
     *
     * @see #createflowsheet(EctMeasurementTypeBeanHandler, InputStream)
     */
    void loadFlowsheets() {
        synchronized (loadLock) {
            FlowsheetDao flowsheetDao = (FlowsheetDao) SpringUtils.getBean(FlowsheetDao.class);
            FlowSheetUserCreatedDao flowSheetUserCreatedDao = (FlowSheetUserCreatedDao) SpringUtils.getBean(FlowSheetUserCreatedDao.class);

            FlowsheetSnapshot built = new FlowsheetSnapshot();

            // Preload all Flowsheet settings records once to avoid N+1 findByName lookups across Phases 1-3.
            List<Flowsheet> allFlowsheets = flowsheetDao.findAll();
            Map<String, Flowsheet> flowsheetByName = new HashMap<String, Flowsheet>();
            if (allFlowsheets != null) {
                for (Flowsheet fs : allFlowsheets) {
                    if (fs != null && fs.getName() != null) {
                        flowsheetByName.putIfAbsent(fs.getName(), fs);
                    }
                }
            }

            EctMeasurementTypeBeanHandler mType = new EctMeasurementTypeBeanHandler();

            // Phase 1: Load file-based flowsheet definitions from XML files on disk
            log.debug("LOADING FLOWSSHEETS");
            if (flowSheets != null) {
                for (File flowSheet : flowSheets) {
                    InputStream is = null;
                    try {
                        is = new FileInputStream(flowSheet);
                        MeasurementFlowSheet d = createflowsheet(mType, is);
                        built.flowsheets.put(d.getName(), d);

                        // Categorize the flowsheet by its trigger type
                        if (d.isUniversal())
                            built.universalFlowSheets.add(d.getName());
                        else if (d.getDxTriggers() != null && d.getDxTriggers().length > 0) {
                            String[] dxTrig = d.getDxTriggers();
                            addTriggers(built, dxTrig, d.getName());
                        } else if (d.getProgramTriggers() != null && d.getProgramTriggers().length > 0) {
                            String[] programTrig = d.getProgramTriggers();
                            addProgramTriggers(built, programTrig, d.getName());
                        }

                        built.flowsheetDisplayNames.put(d.getName(), d.getDisplayName());

                        // Link to database settings record if one exists
                        Flowsheet tmp = flowsheetByName.get(d.getName());
                        if (tmp != null) {
                            built.flowsheetSettings.put(d.getName(), tmp);
                        }
                    } catch (Exception e) {
                        MiscUtils.getLogger().error("error", e);
                    } finally {
                        if (is != null) {
                            try {
                                is.close();
                            } catch (IOException e) {
                                MiscUtils.getLogger().error("error", e);
                            }
                        }
                    }
                }
            }

            // Phase 2: Load user-created flowsheets from database records
            // These are simpler definitions without full XML, using only basic properties
            List<FlowSheetUserCreated> flowSheetUserCreateds = flowSheetUserCreatedDao.getAllUserCreatedFlowSheets();
            if (flowSheetUserCreateds != null) {
                for (FlowSheetUserCreated flowSheetUserCreated : flowSheetUserCreateds) {

                    MeasurementFlowSheet m = new MeasurementFlowSheet();
                    m.setName(flowSheetUserCreated.getName());
                    m.parseDxTriggers(flowSheetUserCreated.getDxcodeTriggers());
                    m.setDisplayName(flowSheetUserCreated.getDisplayName());
                    m.setWarningColour(flowSheetUserCreated.getWarningColour());
                    m.setRecommendationColour(flowSheetUserCreated.getRecommendationColour());
                    built.flowsheets.put(m.getName(), m);
                    String[] dxTrig = m.getDxTriggers();
                    // Apply default indicator colours (HIGH_1, HIGH, LOW) to user-created flowsheets
                    addIndicatorsInCustomFlowsheet(m);
                    addTriggers(built, dxTrig, m.getName());
                    built.flowsheetDisplayNames.put(m.getName(), m.getDisplayName());
                    Flowsheet tmp = flowsheetByName.get(m.getName());
                    if (tmp != null) {
                        built.flowsheetSettings.put(m.getName(), tmp);
                    }
                }
            }

            // Phase 3: Load database-stored flowsheets with full XML content
            // Skip external flowsheets (those are file-based and already loaded in Phase 1)
            if (allFlowsheets != null) {
                for (Flowsheet fs : allFlowsheets) {
                    if (fs.isExternal()) {
                        continue;
                    }
                    String data = fs.getContent();
                    InputStream is = null;
                    try {
                        is = new ByteArrayInputStream(data.getBytes("UTF-8"));
                    } catch (UnsupportedEncodingException e) {
                        MiscUtils.getLogger().error("error", e);
                        continue;
                    }
                    MeasurementFlowSheet d = createflowsheet(mType, is);
                    if (!d.itemRulesLoaded()) {
                        logRejectedRule("Flowsheet", fs.getId());
                    }
                    built.flowsheets.put(d.getName(), d);
                    if (d.isUniversal())
                        built.universalFlowSheets.add(d.getName());
                    else if (d.getDxTriggers() != null && d.getDxTriggers().length > 0) {
                        String[] dxTrig = d.getDxTriggers();
                        addTriggers(built, dxTrig, d.getName());
                    } else if (d.getProgramTriggers() != null && d.getProgramTriggers().length > 0) {
                        String[] programTrig = d.getProgramTriggers();
                        addProgramTriggers(built, programTrig, d.getName());
                    }
                    built.flowsheetDisplayNames.put(d.getName(), d.getDisplayName());
                    built.flowsheetSettings.put(d.getName(), fs);
                }
            }

            publishSnapshot(built);
        }
    }

    /**
     * Returns the database-level settings for all loaded flowsheets.
     *
     * <p>These settings include enabled/disabled state and the external flag indicating
     * whether the flowsheet definition comes from a file or the database.</p>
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
     * <p>This is a convenience method that creates a new {@link EctMeasurementTypeBeanHandler},
     * delegates to the private {@link #createflowsheet(EctMeasurementTypeBeanHandler, InputStream)}
     * method, and then registers the resulting flowsheet in the in-memory maps.</p>
     *
     * @param is InputStream containing the flowsheet XML definition
     * @return MeasurementFlowSheet the parsed and registered flowsheet
     */
    public MeasurementFlowSheet createflowsheet(InputStream is) {
        EctMeasurementTypeBeanHandler mType = new EctMeasurementTypeBeanHandler();
        MeasurementFlowSheet d = createflowsheet(mType, is);

        synchronized (loadLock) {
            FlowsheetSnapshot snap = ensureMutableSnapshot();
            snap.flowsheets.put(d.getName(), d);
            snap.flowsheetDisplayNames.put(d.getName(), d.getDisplayName());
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

                // Determine the item type: either a clinical measurement or a prevention item
                String item_type = h.get("measurement_type");
                if (item_type == null) item_type = h.get("prevention_type");

                if (item_type != null) {

                    log.debug("ADDING " + item_type);

                    // Parse time-based recommendation rules (e.g., "review overdue" alerts)
                    // XML structure:
                    //   <rules>
                    //     <recommendation between="3m-6m">Message text</recommendation>
                    //     <recommendation gt="6m">Warning text</recommendation>
                    //   </rules>
                    int ruleCount = 0;
                    XmlElement rules = e.getChild("rules");
                    if (rules != null) {
                        List<XmlElement> recomends = rules.getChildren("recommendation");
                        List<Recommendation> ds = new ArrayList<Recommendation>();
                        for (XmlElement reco : recomends) {
                            ruleCount++;
                            // Each recommendation gets a unique rule name: itemType + sequential number
                            ds.add(new Recommendation(reco, item_type + ruleCount, item_type));
                        }
                        item.setRecommendations(ds);
                    }
                    //<rules>
                    //  <recommendation between="3m-6m">Blood Glucose hasn't been reviewed in $NUMMONTHS months"</recommendation>
                    //  <warning gt="6m">Blood Glucose hasn't been reviewed in $NUMMONTHS months</warning>
                    //  <warning eq="-1">Blood Glucose hasn't been reviewed</warning>
                    //</rules>

                    // Parse value-based threshold rules for color-coding measurement values.
                    // These define clinical ranges that map to indicator colours (e.g., HIGH, LOW).
                    // XML structure:
                    //   <ruleset>
                    //     <rule indicationColor="HIGH">
                    //       <condition type="getDataAsDouble" value="&gt;= 7" />
                    //     </rule>
                    //   </ruleset>
                    XmlElement rulesets = e.getChild("ruleset");
                    List<TargetColour> rs = new ArrayList<TargetColour>();
                    if (rulesets != null) {
                        List<XmlElement> rulez = rulesets.getChildren("rule");
                        if (rulez != null) {
                            for (XmlElement r : rulez) {
                                rs.add(new TargetColour(r));
                            }
                        }

                    }

                    log.debug(" meas " + item_type + "  size " + rs.size());

                    if (rs.size() > 0) {
                        item.setTargetColour(rs);
                    }

                }

                // Register the item with the flowsheet and update the node reference
                // (when cloning from a loaded base flowsheet, reuse its immutable compiled KieBase)
                FlowSheetItem sourceItem = (ruleSource != null) ? ruleSource.getFlowSheetItem(item.getItemName()) : null;
                if (sourceItem != null) {
                    item = mFlowSheet.addListItemWithCompiledRules(item, sourceItem.getRuleBase());
                } else {
                    item = mFlowSheet.addListItem(item);
                }
                node.flowSheetItem = item;
                aLevels.add(node);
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
     *   <li>Ensures all referenced measurement types exist in the database (via
     *       {@link ImportMeasurementTypes}).</li>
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
     * @param mType EctMeasurementTypeBeanHandler handler for resolving measurement type metadata
     * @param is InputStream containing the flowsheet XML definition
     * @return MeasurementFlowSheet the fully parsed flowsheet with compiled decision support rules
     */
    private MeasurementFlowSheet createflowsheet(final EctMeasurementTypeBeanHandler mType, InputStream is) {
        return createflowsheet(mType, is, true, null);
    }

    private MeasurementFlowSheet createflowsheet(final EctMeasurementTypeBeanHandler mType, InputStream is,
            boolean importMeasurementTypes, MeasurementFlowSheet ruleSource) {
        MeasurementFlowSheet d = new MeasurementFlowSheet();

        try {
            XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
            XmlDocument doc = parser.parse(is);
            XmlElement root = doc.getRootElement();

            if (importMeasurementTypes) {
                // Ensure all measurement types referenced in this flowsheet exist in the database.
                // This auto-creates any missing measurement type definitions.
                ImportMeasurementTypes importer = new ImportMeasurementTypes();
                importer.importMeasurements(root);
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
            if (ruleSource == null
                    && root.getAttribute("ds_rules") != null
                    && root.getAttribute("ds_rules").getValue().length() > 0) {
                d.loadRuleBase(root.getAttribute("ds_rules").getValue());
            }

            // Parse trigger codes that determine when this flowsheet appears
            if (root.getAttribute("dxcode_triggers") != null) {
                d.parseDxTriggers(root.getAttribute("dxcode_triggers").getValue());
            }

            if (root.getAttribute("program_triggers") != null) {
                d.parseProgramTriggers(root.getAttribute("program_triggers").getValue());
            }

            // Parse UI colour settings for warnings and recommendations
            if (root.getAttribute("warning_colour") != null) {
                d.setWarningColour(root.getAttribute("warning_colour").getValue());
            }
            if (root.getAttribute("recommendation_colour") != null) {
                d.setRecommendationColour(root.getAttribute("recommendation_colour").getValue());
            }

            // Parse boolean flags controlling flowsheet visibility and classification
            if (root.getAttribute("is_universal") != null) {
                d.setUniversal("true".equals(root.getAttribute("is_universal").getValue()));
            }
            if (root.getAttribute("is_medical") != null) {
                d.setMedical("true".equals(root.getAttribute("is_medical").getValue()));
            }

        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        }

        if (ruleSource != null) {
            d.copyCompiledRulesFrom(ruleSource);
        } else {
            // Compile all item-level decision support rules into the Drools KieBase
            d.loadRuleBase();
        }
        return d;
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
     * {@link #createflowsheet(EctMeasurementTypeBeanHandler, InputStream)} but does not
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
        if (data == null || data.isBlank()) return null;
        InputStream is = null;
        try {
            is = new ByteArrayInputStream(data.getBytes("UTF-8"));
        } catch (UnsupportedEncodingException e) {
            MiscUtils.getLogger().error("error", e);
            return null;
        }

        MeasurementFlowSheet d = new MeasurementFlowSheet();

        try {
            XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
            XmlDocument doc = parser.parse(is);
            XmlElement root = doc.getRootElement();
            // Reject unrelated XML before importing any measurement types or modifying registries.
            if (!isNamedFlowsheet(root)) return null;


            // Parse indicator colour mappings
            List indi = root.getChildren("indicator");
            for (int i = 0; i < indi.size(); i++) {
                XmlElement e = (XmlElement) indi.get(i);
                d.AddIndicator(e.getAttributeValue("key"), e.getAttributeValue("colour"));
            }

            // Build the hierarchical item tree
            List<XmlElement> elements = root.getChildren();
            List<XmlElement> items = root.getChildren("item");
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

            if (root.getAttribute("ds_rules") != null) {
                d.loadRuleBase(root.getAttribute("ds_rules").getValue());
            }
            if (root.getAttribute("dxcode_triggers") != null) {
                d.parseDxTriggers(root.getAttribute("dxcode_triggers").getValue());
            }

            if (root.getAttribute("program_triggers") != null) {
                d.parseProgramTriggers(root.getAttribute("program_triggers").getValue());
            }

            if (root.getAttribute("warning_colour") != null) {
                d.setWarningColour(root.getAttribute("warning_colour").getValue());
            }
            if (root.getAttribute("recommendation_colour") != null) {
                d.setRecommendationColour(root.getAttribute("recommendation_colour").getValue());
            }
            if (root.getAttribute("is_universal") != null) {
                d.setUniversal("true".equals(root.getAttribute("is_universal").getValue()));
            }
            if (root.getAttribute("is_medical") != null) {
                d.setMedical("true".equals(root.getAttribute("is_medical").getValue()));
            }

            // Reject invalid rules before importing their measurement types.
            d.loadRuleBase();
            if (!d.itemRulesLoaded()) {
                return null;
            }
            new ImportMeasurementTypes().importMeasurements(root);
            return d;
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
     *       configuration (display name, guidelines, rules, etc.).</li>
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
        if (list.size() > 0) {
            log.debug("IN CUSTOMIZED FLOWSHEET " + list.size());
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
     * <p>If no custom definition is found at any scope, the built-in (out-of-the-box)
     * flowsheet is returned. Custom flowsheet XML has its legacy namespace stripped
     * before parsing to ensure compatibility.</p>
     *
     * @param flowsheetName String the internal name of the base flowsheet
     * @param providerNo String the provider number for provider-scope lookup
     * @param demographicNo Integer the patient demographic number for patient-scope lookup;
     *        if {@code null}, scope resolution is skipped
     * @return MeasurementFlowSheet the resolved flowsheet at the most specific scope available
     */
    public MeasurementFlowSheet getFlowSheet(String flowsheetName, String providerNo, Integer demographicNo) {
        FlowSheetUserCreatedDao flowSheetUserCreatedDao = (FlowSheetUserCreatedDao) SpringUtils.getBean(FlowSheetUserCreatedDao.class);

        MeasurementFlowSheet m = null;
        FlowSheetUserCreated fsuc = null;

        // Cascading scope resolution: patient -> provider -> clinic
        if (demographicNo != null) {
            fsuc = flowSheetUserCreatedDao.findByPatientScope(flowsheetName, demographicNo);
            if (fsuc == null) {
                fsuc = flowSheetUserCreatedDao.findByProviderScope(flowsheetName, providerNo);
                if (fsuc == null) {
                    fsuc = flowSheetUserCreatedDao.findByClinicScope(flowsheetName);
                }
            }
        }

        if (fsuc != null) {
            // Use the custom flowsheet, stripping the legacy XML namespace for compatibility
            InputStream targetStream = IOUtils.toInputStream(fsuc.getXmlContent().replaceAll("<flowsheet xmlns=\"flowsheets.oscarehr.org\"", "<flowsheet"));
            EctMeasurementTypeBeanHandler mType = new EctMeasurementTypeBeanHandler();
            m = createflowsheet(mType, targetStream);
            if (!m.itemRulesLoaded()) {
                logRejectedRule("FlowSheetUserCreated", fsuc.getId());
            }

        } else {
            // No custom definition found; fall back to the built-in flowsheet
            m = getFlowSheet(flowsheetName);
        }

        return m;
    }

    /**
     * Returns a custom flowsheet by display name with scope-based resolution, or {@code null} if none exists.
     *
     * <p>Similar to {@link #getFlowSheet(String, String, Integer)} but uses the flowsheet's
     * display name for lookup instead of its internal identifier. This supports scenarios where
     * the user searches for a flowsheet by its human-readable name.</p>
     *
     * <p>Unlike the ID-based variant, this method returns {@code null} (rather than a built-in
     * fallback) when no custom flowsheet is found at any scope, since display name lookups
     * may not correspond to a built-in flowsheet.</p>
     *
     * @param flowsheetName String the display name of the flowsheet to look up
     * @param providerNo String the provider number for provider-scope lookup
     * @param demographicNo Integer the patient demographic number for patient-scope lookup;
     *        if {@code null}, scope resolution is skipped
     * @return MeasurementFlowSheet the resolved custom flowsheet, or {@code null} if no
     *         custom definition exists at any scope
     */
    public MeasurementFlowSheet getFlowSheetByName(String flowsheetName, String providerNo, Integer demographicNo) {
        FlowSheetUserCreatedDao flowSheetUserCreatedDao = (FlowSheetUserCreatedDao) SpringUtils.getBean(FlowSheetUserCreatedDao.class);

        MeasurementFlowSheet m = null;
        FlowSheetUserCreated fsuc = null;

        // Cascading scope resolution by display name: patient -> provider -> clinic
        if (demographicNo != null) {
            fsuc = flowSheetUserCreatedDao.findByPatientScopeName(flowsheetName, demographicNo);
            if (fsuc == null) {
                fsuc = flowSheetUserCreatedDao.findByProviderScopeName(flowsheetName, providerNo);
                if (fsuc == null) {
                    fsuc = flowSheetUserCreatedDao.findByClinicScopeName(flowsheetName);
                }
            }
        }

        if (fsuc != null) {
            // Use the custom flowsheet, stripping the legacy XML namespace for compatibility
            InputStream targetStream = IOUtils.toInputStream(fsuc.getXmlContent().replaceAll("<flowsheet xmlns=\"flowsheets.oscarehr.org\"", "<flowsheet"));
            EctMeasurementTypeBeanHandler mType = new EctMeasurementTypeBeanHandler();
            m = createflowsheet(mType, targetStream);
            if (!m.itemRulesLoaded()) {
                logRejectedRule("FlowSheetUserCreated", fsuc.getId());
            }

        }

        return m;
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
        log.debug("GET FLOWSHEET " + flowsheetName + "  " + sheet);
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
     * {@link ImportMeasurementTypes} database checks and reuses the base's compiled immutable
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
        va.removeAttribute("ds_rules");

        // Serialize to XML bytes and re-parse to create an independent copy
        ByteArrayOutputStream byteArrayout = new ByteArrayOutputStream();
        byteArrayout.write(va.toXml(XmlFormat.raw()).getBytes(StandardCharsets.UTF_8));

        InputStream is = new ByteArrayInputStream(byteArrayout.toByteArray());

        return createflowsheet(null, is, false, mFlowsheet);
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

            // Parse time-based recommendation rules
            int ruleCount = 0;
            XmlElement rules = root.getChild("rules");

            if (rules != null) {
                List<XmlElement> recomends = rules.getChildren("recommendation");
                List<Recommendation> ds = new ArrayList<Recommendation>();
                for (XmlElement reco : recomends) {
                    ruleCount++;
                    ds.add(new Recommendation(reco, "" + h.get("measurement_type") + ruleCount, "" + h.get("measurement_type")));
                }
                item.setRecommendations(ds);
            }

            // Parse value-based threshold rules (colour-coding for clinical ranges)
            XmlElement rulesets = root.getChild("ruleset");
            List<TargetColour> rs = new ArrayList<TargetColour>();
            if (rulesets != null) {
                List<XmlElement> rulez = rulesets.getChildren("rule");
                if (rulez != null) {
                    for (XmlElement r : rulez) {
                        rs.add(new TargetColour(r));
                    }
                }

            }

            log.debug(" meas " + h.get("measurement_type") + "  size " + rs.size());

            if (rs.size() > 0) {
                item.setTargetColour(rs);

            }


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
        addAttributeifValueNotNull(item, "prevention_type", fsi.getPreventionType());
        addAttributeifValueNotNull(item, "measurement_type", fsi.getMeasurementType());
        addAttributeifValueNotNull(item, "display_name", fsi.getDisplayName());
        addAttributeifValueNotNull(item, "guideline", fsi.getGuideline());
        addAttributeifValueNotNull(item, "graphable", (String) h2.get("graphable"));
        addAttributeifValueNotNull(item, "ds_rules", (String) h2.get("ds_rules"));
        addAttributeifValueNotNull(item, "value_name", fsi.getValueName());

        // Serialize decision support rules only for measurement items (not prevention items)
        if (h2.get("measurement_type") != null) {
            log.debug("MEASUREMENT TYPE " + (String) h2.get("measurement_type"));

            // Serialize time-based recommendations into <rules> element
            List<Recommendation> dsR = fsi.getRecommendations();
            if (dsR != null) {
                XmlElement rules = new XmlElement("rules");
                for (Recommendation e : dsR) {
                    log.debug("BEFORE ADDING ");
                    rules.addContent(e.getFlowsheetXML());
                }
                item.addContent(rules);
            }

            // Serialize value-based threshold rules into <ruleset> element
            List<TargetColour> targetColour = fsi.getTargetColour();

            if (targetColour != null) {
                XmlElement ruleset = new XmlElement("ruleset");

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
                ? new EctMeasurementTypeBeanHandler()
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
        addAttributeifValueNotNull(va, "ds_rules", mFlowsheet.getDsRulesFileName());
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
                Map h2 = mFlowsheet.getMeasurementFlowSheetInfo(mstring);

                XmlElement item = new XmlElement("item");


                addAttributeifValueNotNull(item, "prevention_type", (String) h2.get("prevention_type"));
                addAttributeifValueNotNull(item, "measurement_type", (String) h2.get("measurement_type"));
                addAttributeifValueNotNull(item, "display_name", (String) h2.get("display_name"));
                addAttributeifValueNotNull(item, "guideline", (String) h2.get("guideline"));
                addAttributeifValueNotNull(item, "graphable", (String) h2.get("graphable"));
                addAttributeifValueNotNull(item, "value_name", (String) h2.get("value_name"));
                addAttributeifValueNotNull(item, "ds_rules", (String) h2.get("ds_rules"));

                // Rules are exported for prevention items as well as measurement items: processItems()
                // attaches <rules> to both (Flu, PAP, MAM, ... on Diabetes, HIV and Periodic Health
                // Visit), and customizeFlowSheet() rebuilds every customized copy from this export, so a
                // measurement-only guard here silently dropped those reminders (#4433). Items are keyed
                // by their measurement or prevention type, which is mstring.
                // Serialize time-based recommendations into <rules> child element
                List<Recommendation> dsR = mFlowsheet.getDSElements(mstring);
                if (dsR != null) {
                    XmlElement rules = new XmlElement("rules");
                    for (Recommendation e : dsR) {
                        rules.addContent(e.getFlowsheetXML());
                    }
                    item.addContent(rules);
                }

                // Serialize value-based threshold rules into <ruleset> child element
                FlowSheetItem fsi = mFlowsheet.getFlowSheetItem(mstring);
                List<TargetColour> targetColour = fsi.getTargetColour();

                if (targetColour != null) {
                    XmlElement ruleset = new XmlElement("ruleset");

                    for (TargetColour t : targetColour) {
                        ruleset.addContent(t.getFlowsheetXML());
                    }
                    item.addContent(ruleset);
                }

                va.addContent(item);

                if (includeMeasurementDefinitions) {
                    EctMeasurementTypesBean measurementTypesBean = mType.getMeasurementType(mstring);
                    // Include the measurement type definition for self-contained export
                    if (measurementTypesBean != null) {
                        ExportMeasurementType emt = new ExportMeasurementType();
                        XmlElement export = emt.exportElement(measurementTypesBean);
                        va.addContent(export);
                    } else {
                        log.debug("--- not loaded --- " + mstring);
                    }
                }
            }
        }
        return va;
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
