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


package io.github.carlos_emr.carlos.prevention;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlAttribute;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlTreeParser;
import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMappingDao;
import io.github.carlos_emr.carlos.commn.dao.CVCMedicationDao;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import io.github.carlos_emr.carlos.managers.CanadianVaccineCatalogueManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class PreventionDisplayConfig {
    public static final String CATALOGUE_WARNING = "Catalogue match uncertain. Check the original record.";
    private static Logger log = MiscUtils.getLogger();
    private static PreventionDisplayConfig preventionDisplayConfig = new PreventionDisplayConfig();

    private record HistoricalType(String type, String code) {}

    private HashMap<String, HashMap<String, String>> prevHash = null;
    private ArrayList<HashMap<String, String>> prevList = null;
    private Map<String, String> preferredNames = Map.of();
    private Set<String> historyOnly = Set.of();
    private List<String> uncertainNames = List.of();
    private Map<String, List<String>> historicalNames = Map.of();
    private Map<String, HistoricalType> confirmedHistory = Map.of();

    private volatile List<Map<String, Object>> configList;

    static CVCImmunizationDao cvcImmunizationDao = SpringUtils.getBean(CVCImmunizationDao.class);
    static CVCMedicationDao cvcMedicationDao = null;

    static CanadianVaccineCatalogueManager cvcManager = SpringUtils.getBean(CanadianVaccineCatalogueManager.class);
    static CVCMappingDao cvcMapping = SpringUtils.getBean(CVCMappingDao.class);

    private PreventionDisplayConfig() {
        // use getInstance()
    }

    // The loader creates prevList before it builds the history mappings. A second
    // chart request must wait for both before evaluating reminders.
    public static PreventionDisplayConfig getInstance() {
        synchronized (preventionDisplayConfig) {
            if (preventionDisplayConfig.prevList == null) {
                preventionDisplayConfig.loadPreventions();
            }
        }
        return preventionDisplayConfig;
    }

    public synchronized ArrayList<HashMap<String, String>> getPreventions() {
        if (prevList == null) {
            loadPreventions();
        }
        return prevList.stream().map(HashMap::new).collect(Collectors.toCollection(ArrayList::new));
    }

    /** The choice for a new entry. Reads and edits keep the stored prevention type. */
    public synchronized String preferredName(String name) {
        return name == null ? null : preferredNames.getOrDefault(name, name);
    }

    /**
     * Returns the unique configured type for a generic history row only when the
     * recorded name and SNOMED code agree. A null result keeps the stored type.
     */
    public synchronized String confirmedType(String recordedName, String snomedCode) {
        var match = recordedName == null ? null : confirmedHistory.get(recordedName);
        return match != null && match.code().equals(snomedCode) ? match.type() : null;
    }

    /** Whether a lookup of this configured type needs to check historical generic rows. */
    public synchronized boolean hasConfirmedHistory(String currentType) {
        return currentType != null && historicalNames.getOrDefault(currentType, List.of()).stream()
                .anyMatch(confirmedHistory::containsKey);
    }

    /** Whether the recorded name has no unique, reliable catalogue code. */
    public synchronized boolean isCatalogueUncertain(String name) {
        return name != null && uncertainNames.contains(name);
    }

    /** A historical picklist key remains readable without creating a duplicate add option. */
    public synchronized boolean isOffered(String name) {
        return name != null && name.equals(preferredName(name)) && !historyOnly.contains(name);
    }

    public synchronized HashMap<String, String> getPrevention(String s) {
        if (prevHash == null) {
            loadPreventions();
        }
        log.debug("getting " + s);
        var item = prevHash.get(s);
        return item == null ? null : new HashMap<>(item);
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    public synchronized void loadPreventions() {
        prevList = new ArrayList<HashMap<String, String>>();
        prevHash = new HashMap<String, HashMap<String, String>>();
        preferredNames = Map.of();
        historyOnly = Set.of();
        uncertainNames = List.of();
        historicalNames = Map.of();
        confirmedHistory = Map.of();
        // The classic sets also depend on the current vaccine catalogue.
        configList = null;
        log.debug("STARTING2");

        InputStream is = null;
        try {
            if (CarlosProperties.getInstance().getProperty("PREVENTION_ITEMS") != null) {
                String filename = CarlosProperties.getInstance().getProperty("PREVENTION_ITEMS");
                if (filename.startsWith("classpath:")) {
                    is = this.getClass().getClassLoader().getResourceAsStream(filename.substring(10));
                } else {
                    is = new FileInputStream(PathValidationUtils.resolveTrustedPath(new File(filename)));
                }
            } else {
                is = this.getClass().getClassLoader().getResourceAsStream("oscar/prevention/PreventionItems.xml");
            }

            XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
            XmlDocument doc = parser.parse(is);
            XmlElement root = doc.getRootElement();
            List items = root.getChildren("item");
            for (int i = 0; i < items.size(); i++) {
                XmlElement e = (XmlElement) items.get(i);
                List attr = e.getAttributes();
                HashMap<String, String> h = new HashMap<String, String>();
                for (int j = 0; j < attr.size(); j++) {
                    XmlAttribute att = (XmlAttribute) attr.get(j);
                    h.put(att.getName(), att.getValue());
                }

                if (h.get("name") != null) {
                    prevList.add(h);
                    prevHash.put(h.get("name"), h);
                }
            }

            applyCatalogue(PreventionCatalogue.resolve(prevHash.keySet(), cvcMapping, cvcImmunizationDao,
                    cvcManager.getGenericImmunizationList()));

        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        } finally {
            try {
                if (is != null) is.close();
            } catch (IOException e) {
                log.error("Unexpected error", e);
            }
        }
    }

    private void applyCatalogue(PreventionCatalogue catalogue) {
        uncertainNames = catalogue.uncertainNames();
        historyOnly = java.util.stream.Stream.concat(uncertainNames.stream(),
                        catalogue.historyOnly().stream().map(CVCImmunization::getPicklistName))
                .collect(Collectors.toUnmodifiableSet());
        historicalNames = catalogue.historicalNames();
        catalogue.details().forEach((name, vaccine) -> {
            var prevention = prevHash.get(name);
            prevention.put("snomedConceptCode", vaccine.getSnomedConceptId());
            prevention.put("cvcName", vaccine.getPicklistName());
            prevention.put("ispa", String.valueOf(vaccine.isIspa()));
        });
        // Stored rows are indexed by the original type. Keep it in the
        // chart and print lists alongside a differently named replacement.
        // Only the generic with the very same name takes its place.
        preferredNames = catalogue.replacements();
        var addTypes = catalogue.addTypes();
        Map<String, HistoricalType> confirmed = new HashMap<>();
        prevList.removeIf(item -> item.get("name").equals(preferredNames.get(item.get("name"))));
        var generics = new ArrayList<>(catalogue.generics());
        generics.addAll(catalogue.historyOnly());
        for (CVCImmunization imm : generics) {
            HashMap<String, String> h = new HashMap<String, String>();
            h.put("resultDesc", "");
            h.put("desc", imm.getDisplayName());
            h.put("name", imm.getPicklistName());
            String addType = addTypes.get(imm.getPicklistName());
            if (addType != null) {
                h.put("addType", addType);
                if (!addType.equals(imm.getPicklistName())) {
                    confirmed.put(imm.getPicklistName(), new HistoricalType(addType, imm.getSnomedConceptId()));
                }
            }
            h.put("cvcName", imm.getPicklistName());
            h.put("healthCanadaType", imm.getPicklistName());
            h.put("layout", "injection");
            h.put("atc", "");
            h.put("showIfMinRecordNum", "1");
            h.put("snomedConceptCode", imm.getSnomedConceptId());
            h.put("ispa", String.valueOf(imm.isIspa()));
            prevList.add(h);
            prevHash.put(h.get("name"), h);
        }
        confirmedHistory = Map.copyOf(confirmed);
        for (String name : uncertainNames) {
            // A name is sufficient to read a recorded dose. It cannot supply a
            // SNOMED code, vaccine description, eligibility or automatic choice.
            var item = new HashMap<String, String>();
            item.put("name", name);
            item.put("desc", CATALOGUE_WARNING);
            item.put("layout", "injection");
            item.put("resultDesc", "");
            item.put("showIfMinRecordNum", "1");
            item.put("catalogueUncertain", "true");
            prevList.add(item);
            prevHash.put(name, item);
        }
    }

    public synchronized ArrayList<Map<String, Object>> getConfigurationSets() {
        log.debug("returning config sets");
        if (configList == null) {
            loadConfigurationSets();
        }
        log.debug("returning config sets" + configList);
        var copies = new ArrayList<Map<String, Object>>();
        if (configList != null) {
            for (Map<String, Object> set : configList) {
                var copy = new HashMap<>(set);
                if (set.get("prevList") instanceof String[] names) copy.put("prevList", names.clone());
                copies.add(copy);
            }
        }
        return copies;
    }


    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    public synchronized void loadConfigurationSets() {
        if (prevList == null) loadPreventions();
        List<Map<String, Object>> loaded = new ArrayList<>();

        InputStream is = null;
        try {
            if (CarlosProperties.getInstance().getProperty("PREVENTION_CONFIG_SETS") != null) {
                String filename = CarlosProperties.getInstance().getProperty("PREVENTION_CONFIG_SETS");
                if (filename.startsWith("classpath:")) {
                    is = this.getClass().getClassLoader().getResourceAsStream(filename.substring(10));
                } else {
                    is = new FileInputStream(PathValidationUtils.resolveTrustedPath(new File(filename)));
                }
            } else {
                is = this.getClass().getClassLoader().getResourceAsStream("oscar/prevention/PreventionConfigSets.xml");
            }

            XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
            XmlDocument doc = parser.parse(is);
            XmlElement root = doc.getRootElement();
            for (XmlElement set : root.getChildren("set")) {
                Map<String, Object> h = configurationSet(set);
                loaded.add(Map.copyOf(h));
            }
            // Never file a dose under a particular vaccine based on an uncertain label.
            // The page omits this separate group when the patient has no such doses.
            if (!uncertainNames.isEmpty()) {
                var review = new HashMap<String, Object>();
                review.put("title", "Immunizations to verify");
                review.put("catalogueReview", true);
                review.put("prevList", uncertainNames.toArray(String[]::new));
                loaded.add(Map.copyOf(review));
            }
            configList = List.copyOf(loaded);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        } finally {
            try {
                if (is != null) is.close();
            } catch (IOException e) {
                log.error("Unexpected error", e);
            }
        }

    }


    private Map<String, Object> configurationSet(XmlElement set) {
        Map<String, Object> values = new HashMap<>();
        for (XmlAttribute attribute : set.getAttributes()) {
            if ("prevList".equals(attribute.getName())) {
                // Classic view starts from XML sets. Keep each stored history key once.
                var names = new LinkedHashSet<String>();
                for (String name : attribute.getValue().split(",")) {
                    names.add(name);
                    names.add(preferredName(name));
                    names.addAll(historicalNames.getOrDefault(name, List.of()));
                }
                // Names with no reliable code appear only in the verification group.
                names.removeAll(uncertainNames);
                values.put(attribute.getName(), names.toArray(String[]::new));
            } else {
                values.put(attribute.getName(), attribute.getValue());
            }
        }
        return values;
    }

    /**
     * Returns the style attribute for a configuration set on the prevention page.
     *
     * @param setHash the configuration set
     * @param demograph the patient, already looked up by the caller through
     *        {@code DemographicManager}, which checks the caller's privileges
     * @return {@code ""} when the set has an age range or a sex and the patient meets every one
     *         it has; otherwise {@code style="display:none;"}, which also covers a set with
     *         neither and an error such as a missing patient
     */
    public String getDisplay(Map<String, Object> setHash, Demographic demograph) {
        String hidden = "style=\"display:none;\"";
        if (demograph == null) {
            return hidden;
        }
        try {
            if (Boolean.TRUE.equals(setHash.get("catalogueReview"))) return "";
            String minAge = (String) setHash.get("minAge");
            String maxAge = (String) setHash.get("maxAge");
            String sex = (String) setHash.get("sex");
            return matchesDemographic(minAge, maxAge, sex, demograph.getAgeInYears(), demograph.getSex())
                    ? "" : hidden;
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
            return hidden;
        }
    }

    public boolean display(LoggedInInfo loggedInInfo, Map<String, String> setHash, String Demographic_no, int numberOfPrevs) {
        DemographicData dData = new DemographicData();
        log.debug("demoage " + Demographic_no);
        Demographic demograph = dData.getDemographic(loggedInInfo, Demographic_no);
        return display(setHash, demograph, numberOfPrevs);
    }

    /**
     * Whether a prevention type shows for the patient, as
     * {@link #display(LoggedInInfo, Map, String, int)} decides, for a patient the caller has
     * already looked up through {@code DemographicManager}, which checks the caller's privileges.
     * In its default view the prevention page calls this once per type, passing the patient from
     * its {@link PreventionPageData}.
     *
     * @param setHash the prevention type
     * @param demograph the patient
     * @param numberOfPrevs how many preventions of this type the patient has
     * @return whether the type shows; {@code false} also on an error such as a missing patient
     */
    public boolean display(Map<String, String> setHash, Demographic demograph, int numberOfPrevs) {
        return display(setHash, demograph, numberOfPrevs,
                name -> SpringUtils.getBean(PreventionManager.class).hideItem(name));
    }

    /**
     * {@link #display(Map, Demographic, int)}, with the clinic's hidden prevention types given by the
     * caller: one that checks many types for one patient (the ChartSpace Preventions box) reads the
     * setting once rather than once per type.
     *
     * @param hidden whether a type name is hidden, as {@code PreventionManager.hideItem} answers it
     */
    public boolean display(Map<String, String> setHash, Demographic demograph, int numberOfPrevs,
                           java.util.function.Predicate<String> hidden) {
        // A patient can disappear while an asynchronous prevention request is still running.
        // This is an expected absence, not a configuration error to log once per type.
        if (demograph == null) {
            return false;
        }
        try {
            if (hidden.test(setHash.get("name")) && numberOfPrevs == 0) {
                return false;
            }
            String minAge = setHash.get("minAge");
            String maxAge = setHash.get("maxAge");
            String sex = setHash.get("sex");
            String minNumPrevs = setHash.get("showIfMinRecordNum");
            int demoAge = demograph.getAgeInYears();
            String demoSex = demograph.getSex();
            // Existing records override the age and sex filters, as in the original display rules.
            if (minNumPrevs != null && numberOfPrevs >= Integer.parseInt(minNumPrevs)) {
                return true;
            }
            return matchesDemographic(minAge, maxAge, sex, demoAge, demoSex);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
            return false;
        }
    }

    private static boolean matchesDemographic(String minAge, String maxAge, String sex, int age, String patientSex) {
        // Parse both bounds before comparing, so malformed configuration still reaches the error logger.
        Integer minimum = minAge == null ? null : Integer.valueOf(minAge);
        Integer maximum = maxAge == null ? null : Integer.valueOf(maxAge);
        if ((minimum != null && age < minimum) || (maximum != null && age > maximum)) {
            return false;
        }
        if (sex != null) {
            return sex.equals(patientSex);
        }
        // With no configured filter, a type/set stays hidden unless the record threshold showed it.
        return minimum != null || maximum != null;
    }
}
