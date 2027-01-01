/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.business;

import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportedDispenseUnitResolver;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.BeanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.util.CaseNoteParser;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.util.JsonUtil;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.deser.std.DateDeserializers;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.base.Ascii;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.nio.charset.StandardCharsets;
import org.apache.commons.codec.digest.DigestUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/*
 * Author: Dennis Warren
 * Company: Colcamex Resources
 * Date: November 2014
 * For: UBC Pharmacy Clinic and McMaster Department of Family Medicine
 *
 *
 * This handler pulls specific data from Oscar's database related to a Demographic's Medication history.
 * Only certian data can be modified from a POST:
 *
 * - Family Physician Fax and Phone numbers
 * - BpmhDrug Bean data: Why, When, How, Instruction
 *   (Why, When and How have not been tested)
 * - Notes - summary notes at the bottom of a form
 *
 * The following Order of use demonstrates a typical use for building a form into a
 * request scope.
 * RETRIEVE
 * 1. setFormHistory(formBPMH.id) to retrieve form history or setDemographic(Demographic.id) to create a new form
 * 2. populateFormBean() - requests required data from database.
 * 3. redirect bean to form
 *
 * SAVE
 * 1. setDemographicNo(Demographic.id) - from request
 * 2. populateFormBean() - merges database data with edited request data
 * 3. saveFormHistory() - saves contents of form bean to the formBPMH data table.
 *
 * Additional Notes:
 *  - data persists to the formBPMH table only.
 *  - Lazy collections of BpmhDrug and Allergy beans are persisted as JSON.
 *  - form history data is retrieved from the formBPMH table as JSON and then converted to beans.
 *  - if a NULL is sent to any of the set form bean signatures - parameters will be populated with
 *  	new data automatically.
 *
 */
public class BpmhForm2Handler {

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper HISTORY_JSON = new ObjectMapper()
            .registerModule(new SimpleModule().addDeserializer(Date.class, new SnapshotDate()))
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);
    private static final int MEDICATION_HISTORY_BYTES = 16_777_215;
    private static final String[] IGNORE_METHODS = new String[]{
            "handler",
            "hibernateLazyInitializer",
            "hours",
            "minutes",
            "seconds",
            "reviewedVersion",
            "reviewChanged"};
    private static final String PRIMARY_DR_TITLE = "family physician";

    private BpmhForm2Bean bpmhFormBean;
    private FormBPMH formBPMH;
    private int demographicNo;
    private AllergyDao allergyDao;
    private DemographicCustDao demographicCustDao;
    private DemographicDao demographicDao;
    private DrugDao drugDao;
    private DrugReasonDao drugReasonDao;
    private ProviderDao providerDao;
    private Icd9Dao icd9Dao;
    private Icd9SynonymDao dxCodeTranslationsDao;
    private FormBPMHDao formBPMHDao;
    private ProfessionalSpecialistDao professionalSpecialistDao;
    private ContactSpecialtyDao specialtyDao;
    private ProfessionalContactDao proContactDao;
    private DemographicContactDao demographicContactDao;
    private OriginalFormTable originalFormTable;
    private CdsImportPreparationDao cdsImportPreparationDao;
    private CdsImportConfigurationService cdsImportConfigurationService;

    /**
     * Creates an unconfigured handler for callers that populate dependencies via setters.
     */
    public BpmhForm2Handler() {
        // default constructor
    }

    /**
     * Creates a handler bound to the supplied form bean and Spring-managed collaborators.
     *
     * @param bpmhFormBean                  BpmhForm2Bean initial form bean
     * @param demographicDao                DemographicDao loading patient demographics
     * @param allergyDao                    AllergyDao loading active allergies
     * @param demographicCustDao            DemographicCustDao loading family doctor fallback notes
     * @param drugDao                       DrugDao loading medications and renewal history
     * @param drugReasonDao                 DrugReasonDao loading drug indications
     * @param providerDao                   ProviderDao loading provider details
     * @param icd9Dao                       Icd9Dao loading ICD-9 descriptions
     * @param dxCodeTranslationsDao         Icd9SynonymDao loading patient-friendly ICD-9 translations
     * @param formBPMHDao                   FormBPMHDao loading and persisting BPMH snapshots
     * @param professionalSpecialistDao     ProfessionalSpecialistDao loading specialist family doctors
     * @param specialtyDao                  ContactSpecialtyDao resolving numeric contact roles
     * @param proContactDao                 ProfessionalContactDao loading professional contact family doctors
     * @param demographicContactDao         DemographicContactDao loading patient professional contacts
     * @param originalFormTable             OriginalFormTable guarding legacy table writes
     * @param cdsImportPreparationDao       CdsImportPreparationDao reading sealed CDS medication receipts
     * @param cdsImportConfigurationService CdsImportConfigurationService supplying baseline verification keys
     */
    public BpmhForm2Handler(
            BpmhForm2Bean bpmhFormBean,
            DemographicDao demographicDao,
            AllergyDao allergyDao,
            DemographicCustDao demographicCustDao,
            DrugDao drugDao,
            DrugReasonDao drugReasonDao,
            ProviderDao providerDao,
            Icd9Dao icd9Dao,
            Icd9SynonymDao dxCodeTranslationsDao,
            FormBPMHDao formBPMHDao,
            ProfessionalSpecialistDao professionalSpecialistDao,
            ContactSpecialtyDao specialtyDao,
            ProfessionalContactDao proContactDao,
            DemographicContactDao demographicContactDao,
            OriginalFormTable originalFormTable,
            CdsImportPreparationDao cdsImportPreparationDao,
            CdsImportConfigurationService cdsImportConfigurationService) {
        setBpmhFormBean(bpmhFormBean);
        setDemographicDao(demographicDao);
        setAllergyDao(allergyDao);
        setDemographicCustDao(demographicCustDao);
        setDrugDao(drugDao);
        setDrugReasonDao(drugReasonDao);
        setProviderDao(providerDao);
        setIcd9Dao(icd9Dao);
        setDxCodeTranslationsDao(dxCodeTranslationsDao);
        setFormBPMHDao(formBPMHDao);
        setProfessionalSpecialistDao(professionalSpecialistDao);
        setSpecialtyDao(specialtyDao);
        setProContactDao(proContactDao);
        setDemographicContactDao(demographicContactDao);
        setOriginalFormTable(originalFormTable);
        setCdsImportPreparationDao(cdsImportPreparationDao);
        setCdsImportConfigurationService(cdsImportConfigurationService);
    }

    public void populateFormBean() {
        populateFormBean(null);
    }

    /**
     * Populates and merges all parameters of a form bean based on directive(s):
     * - save form
     * - retrieve new form
     * - retrieve form history
     */
    public void populateFormBean(BpmhForm2Bean bpmhFormBean) {
        if (bpmhFormBean != null) {
            setBpmhFormBean(bpmhFormBean);
        }

        Demographic formBeanDemographic = null;
        String familyDrName = "";
        String familyDrPhone = "";
        String familyDrFax = "";
        List<BpmhDrug> formBeanDrugList = null;
        List<Allergy> formBeanAllergyList = null;

        // if form history is set, it has priority.
        if (getFormHistory() != null) {

            logger.debug("Retrieving form history number " + getFormHistory().getId());

            setDemographicNo(getFormHistory().getDemographicNo());
            getBpmhFormBean().setFormDate(getFormHistory().getFormCreated());
            getBpmhFormBean().setFormId(getFormHistory().getId() + "");
            getBpmhFormBean().setEditDate(getFormHistory().getFormEdited());
            var history = medicationHistory(getFormHistory().getDrugs(), getFormHistory().getProviderNo());
            formBeanAllergyList = historyRows(readHistory(getFormHistory().getAllergies()), Allergy.class);
            getBpmhFormBean().setProvider(history.providerNo() == null ? historicalProvider(getFormHistory().getProviderNo())
                    : getProviderDao().getProvider(history.providerNo()));
            formBeanDrugList = history.rows();
            familyDrName = getFormHistory().getFamilyDrName();
            familyDrPhone = getFormHistory().getFamilyDrPhone();
            familyDrFax = getFormHistory().getFamilyDrFax();
            // note is only set and saved from the form table.
            getBpmhFormBean().setNote(getFormHistory().getNote());
            getBpmhFormBean().setConfirm(Boolean.TRUE.equals(getFormHistory().getOtcReviewed()));
        }

        logger.debug("Initializing BPMH form bean for demographic no " + getDemographicNo());
        getBpmhFormBean().setDemographicNo(getDemographicNo() + "");

        logger.debug("Populating form Bean... ");

        setFormBeanDemographic(formBeanDemographic);
        logger.debug("Setting Demographic");

        setFormBeanFamilyDoctor(familyDrName, familyDrPhone, familyDrFax);
        logger.debug("Setting Family Doctor");

        setFormBeanAllergyList(formBeanAllergyList);
        setFormBeanDrugList(formBeanDrugList);

    }

    public static final class MissingHistoryProvider extends IllegalArgumentException {
        private MissingHistoryProvider() { super("BPMH author could not be identified"); }
    }

    /** The integer column holds numeric identifiers. The history envelope holds the exact spelling. */
    private static int providerNumber(String exact) {
        if (StringUtils.isBlank(exact) || exact.codePointCount(0, exact.length()) > 6
                || exact.codePoints().anyMatch(Character::isISOControl)) throw new MissingHistoryProvider();
        return exact.matches("[0-9]{1,6}") ? Integer.parseInt(exact) : -1;
    }

    private record MedicationHistory(String providerNo, List<BpmhDrug> rows) {}

    public static final class UnreadableMedicationHistory extends IllegalStateException {
        private UnreadableMedicationHistory() { super("The saved medication history requires review."); }
    }

    /**
     * OSCAR 19 stored Allergy date beans as JSON objects, including the timezone at capture.
     * Decode only within the read-only history reader. Check the calendar fields against the
     * recorded instant, independent of the current clinic timezone. Never rewrite the BLOB.
     */
    private static final class SnapshotDate extends DateDeserializers.DateDeserializer {
        @java.io.Serial private static final long serialVersionUID = 1L;

        @Override
        public Date deserialize(JsonParser input, DeserializationContext context) throws IOException {
            if (!input.hasToken(JsonToken.START_OBJECT)) return super.deserialize(input, context);
            JsonNode value = context.readTree(input);
            var time = value.path("time");
            var offset = value.path("timezoneOffset");
            if (!time.isIntegralNumber() || !time.canConvertToLong() || !offset.isIntegralNumber()
                    || !offset.canConvertToInt() || offset.intValue() < -1080 || offset.intValue() > 1080) {
                throw new UnreadableMedicationHistory();
            }
            long millis = time.longValue();
            var local = Instant.ofEpochMilli(millis).atOffset(ZoneOffset.ofTotalSeconds(-60 * offset.intValue()));
            check(value, "year", local.getYear() - 1900);
            check(value, "month", local.getMonthValue() - 1);
            check(value, "date", local.getDayOfMonth());
            check(value, "day", local.getDayOfWeek().getValue() % 7);
            if (!value.has("nanos")) return new Date(millis);
            var nanos = value.path("nanos");
            if (!nanos.isIntegralNumber() || !nanos.canConvertToInt() || nanos.intValue() < 0
                    || nanos.intValue() >= 1_000_000_000 || nanos.intValue() / 1_000_000 != local.getNano() / 1_000_000) {
                throw new UnreadableMedicationHistory();
            }
            var stamp = new java.sql.Timestamp(millis);
            stamp.setNanos(nanos.intValue());
            return stamp;
        }

        private static void check(JsonNode value, String field, int expected) {
            var part = value.path(field);
            if (!part.isIntegralNumber() || !part.canConvertToInt() || part.intValue() != expected) {
                throw new UnreadableMedicationHistory();
            }
        }
    }

    private static JsonNode readHistory(String stored) {
        if (StringUtils.isBlank(stored)) return HISTORY_JSON.createArrayNode();
        try {
            return HISTORY_JSON.readTree(stored);
        } catch (JsonProcessingException malformed) {
            throw new UnreadableMedicationHistory();
        }
    }

    private static <T> List<T> historyRows(JsonNode json, Class<T> rowType) {
        if (!json.isArray()) throw new UnreadableMedicationHistory();
        try {
            // Old forms also serialized computed getters. Read their writable fields as before.
            List<T> rows = HISTORY_JSON.readerForListOf(rowType)
                    .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).readValue(json);
            if (rows.contains(null)) throw new UnreadableMedicationHistory();
            return rows;
        } catch (IOException malformed) {
            throw new UnreadableMedicationHistory();
        }
    }

    private static MedicationHistory medicationHistory(String stored, int numericProvider) {
        var json = readHistory(stored);
        if (!json.isObject()) return new MedicationHistory(null, historyRows(json, BpmhDrug.class));

        var version = json.path("version");
        var exact = json.path("providerNo");
        if (!version.isInt() || version.intValue() != 1 || !exact.isTextual()) throw new UnreadableMedicationHistory();
        String provider = exact.textValue();
        try {
            if (providerNumber(provider) != numericProvider) throw new UnreadableMedicationHistory();
        } catch (MissingHistoryProvider malformed) {
            throw new UnreadableMedicationHistory();
        }
        return new MedicationHistory(provider, historyRows(json.path("drugs"), BpmhDrug.class));
    }

    /** An old integer history can identify a provider only if one stored spelling matches. */
    Provider historicalProvider(int number) {
        Provider match = null;
        for (String candidate = Integer.toString(number); candidate.length() <= 6; candidate = "0" + candidate) {
            Provider found = getProviderDao().getProvider(candidate);
            if (found != null) {
                if (match != null) return null;
                match = found;
            }
            if (number < 0) break;
        }
        return match;
    }

    public void setFormHistory(Integer formId) {
        this.formBPMH = getFormBPMHDao().find(formId);
    }

    public FormBPMH getFormHistory() {
        return this.formBPMH;
    }

    public Integer saveFormHistory() {
        return saveFormHistory(getBpmhFormBean());
    }

    public Integer saveFormHistory(BpmhForm2Bean bpmhFormBean) {
        return savePreparedHistory(prepareHistory(bpmhFormBean));
    }

    /** Prepare and validate the exact snapshot before a PDF is rendered or a storage claim begins. */
    public FormBPMH prepareHistory() {
        return prepareHistory(getBpmhFormBean());
    }

    public static final class HistoryCapacityExceeded extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        public HistoryCapacityExceeded() { super("The medication history exceeds the database capacity"); }
    }

    private static void requireHistoryCapacity(String value, int bytes) {
        if (StringUtils.getBytes(value, StandardCharsets.UTF_8).length > bytes) throw new HistoryCapacityExceeded();
    }

    private FormBPMH prepareHistory(BpmhForm2Bean bpmhFormBean) {
        FormBPMH formBpmh = new FormBPMH(); // BPMH form JPA model bean

        // Init JSON strings
        String jsonDrugs = "";
        String jsonAllergies = "";

        // Posted drug and allergy lists
        List<BpmhDrug> drugList = bpmhFormBean.getDrugs();
        List<Allergy> allergyList = bpmhFormBean.getAllergies();

        formBpmh.setFormCreated(bpmhFormBean.getFormDate());
        formBpmh.setFormEdited(bpmhFormBean.getEditDate());

        formBpmh.setDemographicNo(Integer.parseInt(bpmhFormBean.getDemographicNo()));
        String exactProvider = bpmhFormBean.getProvider() == null ? null : bpmhFormBean.getProvider().getProviderNo();
        int numericProvider = providerNumber(exactProvider);
        formBpmh.setProviderNo(numericProvider);
        requireHistoryCapacity(bpmhFormBean.getNote(), MEDICATION_HISTORY_BYTES);
        formBpmh.setNote(bpmhFormBean.getNote());
        formBpmh.setOtcReviewed(bpmhFormBean.isConfirm());
        formBpmh.setFamilyDrName(bpmhFormBean.getFamilyDrName());
        formBpmh.setFamilyDrPhone(bpmhFormBean.getFamilyDrPhone());
        formBpmh.setFamilyDrFax(bpmhFormBean.getFamilyDrFax());

        if (drugList != null) {
            jsonDrugs = JsonUtil.pojoCollectionToJson(drugList, IGNORE_METHODS);
        }
        // Six-digit numeric identifiers with no leading zero are already unambiguous in the integer column.
        if (numericProvider < 0 || exactProvider.length() < 6 || exactProvider.startsWith("0")) {
            var envelope = HISTORY_JSON.createObjectNode().put("version", 1).put("providerNo", exactProvider);
            try {
                envelope.set("drugs", jsonDrugs.isEmpty() ? HISTORY_JSON.createArrayNode() : HISTORY_JSON.readTree(jsonDrugs));
                jsonDrugs = HISTORY_JSON.writeValueAsString(envelope);
            } catch (JsonProcessingException malformed) {
                throw new IllegalStateException("BPMH medication history could not be stored", malformed);
            }
        }
        requireHistoryCapacity(jsonDrugs, MEDICATION_HISTORY_BYTES);

        if (allergyList != null) {
            jsonAllergies = JsonUtil.pojoCollectionToJson(allergyList, IGNORE_METHODS);
            requireHistoryCapacity(jsonAllergies, 65_535);
        }

        formBpmh.setAllergies(jsonAllergies);
        formBpmh.setDrugs(jsonDrugs);
        return formBpmh;
    }

    /** Persist the already validated snapshot, including the exact data used for a new print. */
    public Integer savePreparedHistory(FormBPMH formBpmh) {
        originalFormTable.requireWritable("formBPMH");
        getFormBPMHDao().persist(formBpmh);
        return formBpmh.getId();
    }

    public void setFormBeanDemographic(Demographic demographic) {

        if (demographic == null) {
            demographic = getDemographicDao().getDemographicById(demographicNo);
        }

        getBpmhFormBean().setDemographic(demographic);
    }

    /**
     * Sets the family Dr. Field of the BPMH form.
     * First checks the Demographic if FP is set, then checks the
     * note fields.
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public void setFormBeanFamilyDoctor(String familyDrName, String familyDrPhone, String familyDrFax) {

        String contactId = "";
        if (StringUtils.isAllBlank(familyDrName, familyDrPhone, familyDrFax) && getFormHistory() == null) {
            DemographicContact doctor = null;
            for (DemographicContact contact : getDemographicContactDao().findByDemographicNoAndCategory(
                    demographicNo, DemographicContact.CATEGORY_PROFESSIONAL)) {
                String role = contact.getRole();
                if (StringUtils.isNumeric(role)) {
                    var specialty = getSpecialtyDao().find(Integer.parseInt(role));
                    role = specialty == null ? null : specialty.getSpecialty();
                }
                if (PRIMARY_DR_TITLE.equalsIgnoreCase(role)) {
                    doctor = contact;
                }
            }

            if (doctor == null) {
                List<DemographicCust> records = getDemographicCustDao().findAllByDemographicNumber(demographicNo);
                String notes = records == null || records.isEmpty() ? null : records.getFirst().getNotes();
                if (StringUtils.isNotBlank(notes)) {
                    familyDrName = CaseNoteParser.getFamilyDr(notes);
                    familyDrPhone = CaseNoteParser.getPhoneNumber(notes);
                    familyDrFax = CaseNoteParser.getFaxNumber(notes);
                }
            } else {
                contactId = java.util.Objects.toString(doctor.getId(), "");
                String id = StringUtils.trimToEmpty(doctor.getContactId());
                // Provider numbers are strings. A numeric match in another table is a different person.
                if (doctor.getType() == DemographicContact.TYPE_PROVIDER && !id.isEmpty()) {
                    Provider provider = getProviderDao().getProvider(id);
                    if (provider != null) {
                        familyDrName = provider.getFormattedName();
                        familyDrPhone = provider.getWorkPhone();
                        familyDrFax = "";
                    }
                } else if (StringUtils.isNumeric(id)) {
                    Integer key = org.apache.commons.lang3.math.NumberUtils.toInt(id, -1);
                    if (key > 0 && doctor.getType() == DemographicContact.TYPE_PROFESSIONALSPECIALIST) {
                        ProfessionalSpecialist specialist = getProfessionalSpecialistDao().find(key);
                        if (specialist != null) {
                            familyDrName = specialist.getFormattedName();
                            familyDrPhone = specialist.getPhoneNumber();
                            familyDrFax = specialist.getFaxNumber();
                        }
                    } else if (key > 0 && doctor.getType() == DemographicContact.TYPE_CONTACT) {
                        Contact contact = getProContactDao().find(key);
                        if (contact != null) {
                            familyDrName = contact.getFormattedName();
                            familyDrPhone = contact.getWorkPhone();
                            familyDrFax = contact.getFax();
                        }
                    }
                }
            }
        }

        getBpmhFormBean().setFamilyDrContactId(contactId);
        getBpmhFormBean().setFamilyDrName(StringUtils.trimToEmpty(familyDrName));
        getBpmhFormBean().setFamilyDrPhone(StringUtils.trimToEmpty(familyDrPhone));
        getBpmhFormBean().setFamilyDrFax(StringUtils.trimToEmpty(familyDrFax));

    }

    /**
     * Set the BpmhForm2Bean with a list of BpmhDrug beans.
     * <p>
     * If sent a null parameter a new list will be built.
     * <p>
     * BpmhDrug beans contain data from the database Drugs JPA along
     * with additional transient data.
     * <p>
     * Depends on DrugDao, BpmhForm2Bean, BpmhDrug
     *
     * @param bpmhDrugBeans
     */
    // FindSecBugs BEAN_PROPERTY_INJECTION: Spring BeanUtils.copyProperties copies fixed JavaBean
    // descriptors between known CARLOS types; no user-controlled property name reaches the sink.
    @SuppressFBWarnings(value = "BEAN_PROPERTY_INJECTION",
            justification = "Spring BeanUtils.copyProperties copies fixed JavaBean descriptors between " +
                    "known CARLOS types; no user-controlled property name reaches the sink")
    public void setFormBeanDrugList(List<BpmhDrug> bpmhDrugBeans) {

        if (bpmhDrugBeans != null) {

            getBpmhFormBean().setDrugs(bpmhDrugBeans);

        } else {

            List<Drug> drugList = getDrugDao().findByDemographicId(this.demographicNo, false);

            // Every row is built from the patient's current medications. A posted row supplies only its
            // instruction, matched by drug id; any other posted field, and any id that is not a current
            // medication, is dropped (#4731).
            List<BpmhDrug> postedRows = getBpmhFormBean().getDrugs();
            Map<String, BpmhDrug> editedChartRows = new LinkedHashMap<>();
            List<BpmhDrug> reportedRows = new ArrayList<>();
            if (postedRows != null) {
                for (BpmhDrug posted : postedRows) {
                    if (posted == null) continue;
                    if (StringUtils.isNotBlank(posted.getId())) {
                        editedChartRows.putIfAbsent(posted.getId(), posted);
                    } else if (posted.getReportedMedication() != null
                            || StringUtils.isNotBlank(posted.getPatientReportedUse())
                            || StringUtils.isNotBlank(posted.getInstruction())) {
                        reportedRows.add(posted);
                    }
                }
            }
            bpmhDrugBeans = new ArrayList<>();
            StringBuilder versions = new StringBuilder().append(demographicNo).append(':');

            if (drugList != null) {
                // Use the numeric source position, retaining DAO order among equal positions.
                var dispensing = CdsImportedDispenseUnitResolver.resolveWithHistory(drugList,
                        getDrugDao()::findByDemographicId, cdsImportPreparationDao, cdsImportConfigurationService);
                List<Drug> ordered = new ArrayList<>(drugList);
                ordered.sort(Comparator.comparing(Drug::getPosition, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(Drug::getId));
                for (Drug drug : ordered) {
                    String drugId = drug.getId().toString();
                    BpmhDrug bpmhDrug = new BpmhDrug();
                    BeanUtils.copyProperties(drug, bpmhDrug);
                    bpmhDrugBeans.add(bpmhDrug);
                    // Spring's copyProperties skips Integer -> String, so the id is set here: the form posts it back
                    // to match each typed instruction to its drug (#4731).
                    bpmhDrug.setId(drugId);
                    bpmhDrug.setPrn(Boolean.toString(drug.isPrn()));
                    bpmhDrug.setRepeat(java.util.Objects.toString(drug.getRepeat(), null));
                    bpmhDrug.useChartProduct(drug.getBrandName(), drug.getMedicationComponents());
                    // The structured dose is a float on the drug and text on the form, so it is not
                    // copied either. Without it "How I take it" read "Take TAB BID" with no amount
                    // whenever the instruction text had no direction line (#6185).
                    // Only a positive number is a dose: 0 is the column default for "no structured
                    // dose" and the legacy editor stores -1 for a dose it was not given.
                    float min = drug.getTakeMin();
                    float max = drug.getTakeMax();
                    bpmhDrug.setTakeMin(min == 0 || min == -1 ? "" : DoseText.of(min));
                    bpmhDrug.setTakeMax(max == 0 || max == -1 ? "" : DoseText.of(max));
                    // A selected product's unit can be its strength unit. Its form alone
                    // cannot establish an administered dose. A CDS import records the dose unit.
                    String doseUnit = RxUtil.recordedDoseUnit(drug.getUnit(), drug.getDrugForm(),
                            drug.getDosage(), drug.getCdsDoseText());
                    if (!drug.isCustom() && StringUtils.isBlank(drug.getCdsDoseText())
                            && !org.apache.commons.lang3.Strings.CI.equals(StringUtils.trimToNull(drug.getUnit()),
                                    StringUtils.trimToNull(drug.getDrugForm()))) doseUnit = null;
                    var unitState = dispensing.state(drug);
                    bpmhDrug.setDispenseUnitUnconfirmed(unitState == CdsImportedDispenseUnitResolver.State.UNCONFIRMED);
                    bpmhDrug.usePrescriptionDirections(drug.getBrandName(), drug.getSpecialInstruction(),
                            StringUtils.isBlank(drug.getCdsDoseText()) ? doseUnit : null, drug.isPrn(),
                            RxUtil.recordedDispenseUnit(unitState.effectiveUnit(drug)));
                    if (StringUtils.isBlank(bpmhDrug.getHow()) && StringUtils.isNotBlank(drug.getCdsDoseText())) {
                        bpmhDrug.useRecordedDoseText(drug.getCdsDoseText(), doseUnit, drug.isPrn());
                    }
                    bpmhDrug.setWhy(getDrugReason(drug.getId()));
                    String version = reviewVersion(drugId, drug.getRowVersion(), bpmhDrug);
                    bpmhDrug.setReviewedVersion(version);
                    versions.append(version);
                    BpmhDrug edited = editedChartRows.remove(drugId);
                    if (edited != null) {
                        bpmhDrug.setInstruction(edited.getInstruction());
                        bpmhDrug.setPatientReportedUse(edited.getPatientReportedUse());
                    }
                    bpmhDrug.setReviewChanged(postedRows != null
                            && (edited == null || !version.equals(edited.getReviewedVersion())));
                }
            }
            var allergies = getBpmhFormBean().getAllergies();
            if (allergies != null) allergies.stream().map(allergy -> {
                StringBuilder entry = new StringBuilder();
                for (Object value : java.util.Arrays.asList(allergy.getId(), allergy.getDescription(), allergy.getReaction(),
                        allergy.getSeverityOfReaction(), allergy.getTypeCode(), allergy.getReactionType())) {
                    String text = java.util.Objects.toString(value, "");
                    entry.append(text.length()).append(':').append(text);
                }
                return DigestUtils.sha256Hex(entry.toString());
            }).sorted().forEach(versions::append);
            List<BpmhDrug> removedRows = new ArrayList<>();
            for (BpmhDrug posted : editedChartRows.values()) {
                BpmhDrug removed = new BpmhDrug();
                removed.setId(posted.getId());
                removed.setInstruction(posted.getInstruction());
                removed.setPatientReportedUse(posted.getPatientReportedUse());
                removedRows.add(removed);
                int id = org.apache.commons.lang3.math.NumberUtils.toInt(removed.getId(), 0);
                Drug previous = id > 0 ? getDrugDao().find(id) : null;
                if (previous != null && java.util.Objects.equals(previous.getDemographicId(), demographicNo)) {
                    removed.setWhat(StringUtils.firstNonBlank(previous.getCustomName(), previous.getBrandName(), previous.getGenericName()));
                }
                if (StringUtils.isNotBlank(removed.getInstruction()) || StringUtils.isNotBlank(removed.getPatientReportedUse())) {
                    // A removed chart item cannot identify a current medication. Keep the two editable
                    // notes in a draft that requires the clinician to supply a name or remove the row.
                    BpmhDrug draft = new BpmhDrug();
                    draft.setReportedMedication("");
                    draft.setInstruction(removed.getInstruction());
                    draft.setPatientReportedUse(removed.getPatientReportedUse());
                    reportedRows.add(draft);
                }
            }
            getBpmhFormBean().setReviewToken(DigestUtils.sha256Hex(versions.toString()));
            getBpmhFormBean().setRemovedReviewRows(removedRows);
            bpmhDrugBeans.addAll(reportedRows);
            getBpmhFormBean().setDrugs(bpmhDrugBeans);
        }

    }

    private static String reviewVersion(String id, Long rowVersion, BpmhDrug drug) {
        StringBuilder fields = new StringBuilder();
        for (String value : List.of(id, String.valueOf(rowVersion), drug.getWhat(), drug.getHow(), drug.getWhy())) {
            fields.append(value.length()).append(':').append(value);
        }
        if (drug.getRecordedMinimumOnly() != null || drug.getRecordedMaximumOnly() != null) {
            fields.append("|minimum=").append(StringUtils.defaultString(drug.getRecordedMinimumOnly()))
                    .append("|maximum=").append(StringUtils.defaultString(drug.getRecordedMaximumOnly()));
        }
        if (drug.isDispenseUnitUnconfirmed()) fields.append("|dispense-unit-unconfirmed");
        if (drug.getConflictingWrittenQuantity() != null) {
            fields.append("|dispense=").append(drug.getConflictingChartQuantity());
        }
        if (drug.getConflictingWrittenRepeats() != null) {
            fields.append("|repeats=").append(drug.getRepeat());
        }
        return DigestUtils.sha256Hex(fields.toString());
    }

    public String getDrugReason(Integer drugId) {

        List<DrugReason> reasons = getDrugReasonDao().getReasonsForDrugID(drugId, true);
        if (reasons == null) return "";
        List<DrugReason> orderedReasons = new ArrayList<>(reasons);
        orderedReasons.sort(Comparator.comparing(DrugReason::getId, Comparator.nullsLast(Comparator.naturalOrder())));
        List<String> descriptions = new ArrayList<>();
        for (DrugReason reason : orderedReasons) {
            String description = describeReason(reason);
            String comment = reason.getComments();
            if (StringUtils.isNotBlank(comment)) {
                descriptions.add(description.isEmpty() ? comment : description + " " + comment);
            } else if (!description.isEmpty()) {
                descriptions.add(description);
            }
        }
        return String.join("\n", descriptions);
    }

    private String describeReason(DrugReason reason) {
        String code = reason.getCode();
        if (StringUtils.isBlank(code)) return "";
        String system = reason.getCodingSystem();
        if (Ascii.equalsIgnoreCase("icd9", StringUtils.defaultString(system))) {
            Icd9Synonym translation = getDxCodeTranslationsDao().findPatientFriendlyTranslationFor(code);
            if (translation != null && StringUtils.isNotBlank(translation.getPatientFriendly())) {
                return translation.getPatientFriendly();
            }
            Icd9 entry = getIcd9Dao().findByCode(code);
            if (entry != null && StringUtils.isNotBlank(entry.getDescription())) return entry.getDescription();
        }
        return StringUtils.isBlank(system) ? code : system + " " + code;
    }

    public void setFormBeanAllergyList(List<Allergy> allergyList) {

        if (allergyList == null && getFormHistory() == null) {
            allergyList = getAllergyDao().findActiveAllergies(demographicNo);
        }

        if ((allergyList != null) && (allergyList.size() > 0)) {
            getBpmhFormBean().setAllergies(allergyList);
        }

    }

    public BpmhForm2Bean getBpmhFormBean() {
        if (bpmhFormBean == null) {
            throw new RuntimeException("BPMH Bean Not Set");
        }
        return bpmhFormBean;
    }

    public void setBpmhFormBean(BpmhForm2Bean bpmhFormBean) {
        this.bpmhFormBean = new BpmhForm2Bean();
        this.bpmhFormBean.setFormDate(bpmhFormBean.getFormDate());
        this.bpmhFormBean.setEditDate(bpmhFormBean.getEditDate());
        this.bpmhFormBean.setFormId(bpmhFormBean.getFormId());
        this.bpmhFormBean.setConfirm(bpmhFormBean.isConfirm());
        this.bpmhFormBean.setNote(bpmhFormBean.getNote());
        this.bpmhFormBean.setDemographicNo(bpmhFormBean.getDemographicNo());
        this.bpmhFormBean.setFamilyDrContactId(bpmhFormBean.getFamilyDrContactId());
        this.bpmhFormBean.setFamilyDrName(bpmhFormBean.getFamilyDrName());
        this.bpmhFormBean.setFamilyDrPhone(bpmhFormBean.getFamilyDrPhone());
        this.bpmhFormBean.setFamilyDrFax(bpmhFormBean.getFamilyDrFax());
        this.bpmhFormBean.setAllergiesString(bpmhFormBean.getAllergiesString());
        this.bpmhFormBean.setDemographic(bpmhFormBean.getDemographic());
        this.bpmhFormBean.setDemographicCust(bpmhFormBean.getDemographicCust());
        this.bpmhFormBean.setProvider(bpmhFormBean.getProvider());
        this.bpmhFormBean.setAllergies(bpmhFormBean.getAllergies());
        this.bpmhFormBean.setDrugs(bpmhFormBean.getDrugs());
    }

    public int getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(int demographicNo) {
        this.demographicNo = demographicNo;
    }

    public AllergyDao getAllergyDao() {
        return allergyDao;
    }

    public void setAllergyDao(AllergyDao allergyDao) {
        this.allergyDao = allergyDao;
    }

    public DemographicCustDao getDemographicCustDao() {
        return demographicCustDao;
    }

    public void setDemographicCustDao(DemographicCustDao demographicCustDao) {
        this.demographicCustDao = demographicCustDao;
    }

    public DemographicDao getDemographicDao() {
        return demographicDao;
    }

    public void setDemographicDao(DemographicDao demographicDao) {
        this.demographicDao = demographicDao;
    }

    public DrugDao getDrugDao() {
        return drugDao;
    }

    public void setDrugDao(DrugDao drugDao) {
        this.drugDao = drugDao;
    }

    public DrugReasonDao getDrugReasonDao() {
        return drugReasonDao;
    }

    public void setDrugReasonDao(DrugReasonDao drugReasonDao) {
        this.drugReasonDao = drugReasonDao;
    }

    public ProviderDao getProviderDao() {
        return providerDao;
    }

    public void setProviderDao(ProviderDao providerDao) {
        this.providerDao = providerDao;
    }

    public Icd9Dao getIcd9Dao() {
        return icd9Dao;
    }

    public void setIcd9Dao(Icd9Dao icd9Dao) {
        this.icd9Dao = icd9Dao;
    }

    public Icd9SynonymDao getDxCodeTranslationsDao() {
        return dxCodeTranslationsDao;
    }

    public void setDxCodeTranslationsDao(Icd9SynonymDao dxCodeTranslationsDao) {
        this.dxCodeTranslationsDao = dxCodeTranslationsDao;
    }

    public FormBPMHDao getFormBPMHDao() {
        return formBPMHDao;
    }

    public void setFormBPMHDao(FormBPMHDao formBPMHDao) {
        this.formBPMHDao = formBPMHDao;
    }

    public ProfessionalSpecialistDao getProfessionalSpecialistDao() {
        return professionalSpecialistDao;
    }

    public void setProfessionalSpecialistDao(ProfessionalSpecialistDao professionalSpecialistDao) {
        this.professionalSpecialistDao = professionalSpecialistDao;
    }

    public ContactSpecialtyDao getSpecialtyDao() {
        return specialtyDao;
    }

    public void setSpecialtyDao(ContactSpecialtyDao specialtyDao) {
        this.specialtyDao = specialtyDao;
    }

    public ProfessionalContactDao getProContactDao() {
        return proContactDao;
    }

    public void setProContactDao(ProfessionalContactDao proContactDao) {
        this.proContactDao = proContactDao;
    }

    public DemographicContactDao getDemographicContactDao() {
        return demographicContactDao;
    }

    public void setDemographicContactDao(DemographicContactDao demographicContactDao) {
        this.demographicContactDao = demographicContactDao;
    }

    public OriginalFormTable getOriginalFormTable() {
        return originalFormTable;
    }

    public void setOriginalFormTable(OriginalFormTable originalFormTable) {
        this.originalFormTable = originalFormTable;
    }

    public CdsImportPreparationDao getCdsImportPreparationDao() {
        return cdsImportPreparationDao;
    }

    public void setCdsImportPreparationDao(CdsImportPreparationDao cdsImportPreparationDao) {
        this.cdsImportPreparationDao = cdsImportPreparationDao;
    }

    public CdsImportConfigurationService getCdsImportConfigurationService() {
        return cdsImportConfigurationService;
    }

    public void setCdsImportConfigurationService(CdsImportConfigurationService cdsImportConfigurationService) {
        this.cdsImportConfigurationService = cdsImportConfigurationService;
    }

}
