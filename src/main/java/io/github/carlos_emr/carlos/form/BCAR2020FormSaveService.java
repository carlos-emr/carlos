/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020DataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020TextDao;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Data;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Text;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Saves each BC-AR 2020 version, including both field tables, in one transaction. */
@Service
public class BCAR2020FormSaveService {
    // List of global fields that exist on all pages
    private static final Set<String> GLOBAL_FIELDS = Set.of(
            "t_patientSurname", "t_patientGivenName", "t_patientAddress", "t_patientCity",
            "t_patientProvince", "t_patientPostal", "t_patientPhone", "t_patientHIN",
            "t_patientPhoneWork", "t_patientPhoneCell", "d_confirmedEDD");

    private final FormBCAR2020Dao bcar2020Dao;
    private final FormBCAR2020DataDao bcar2020DataDao;
    private final FormBCAR2020TextDao bcar2020TextDao;
    private final SecurityInfoManager securityInfoManager;
    private final OriginalFormTable originals;

    /**
     * Creates the save boundary with Spring-managed DAOs that participate in its transaction.
     *
     * @param bcar2020Dao FormBCAR2020Dao form header DAO
     * @param bcar2020DataDao FormBCAR2020DataDao ordinary field DAO
     * @param bcar2020TextDao FormBCAR2020TextDao large text field DAO
     * @param securityInfoManager SecurityInfoManager patient and form privilege checker
     * @param originals OriginalFormTable tells whether an original page may still save this form
     */
    public BCAR2020FormSaveService(FormBCAR2020Dao bcar2020Dao, FormBCAR2020DataDao bcar2020DataDao,
            FormBCAR2020TextDao bcar2020TextDao, SecurityInfoManager securityInfoManager, OriginalFormTable originals) {
        this.bcar2020Dao = bcar2020Dao;
        this.bcar2020DataDao = bcar2020DataDao;
        this.bcar2020TextDao = bcar2020TextDao;
        this.securityInfoManager = securityInfoManager;
        this.originals = originals;
    }

    /**
     * Copies the patient's source version and applies the submitted page. No header or field group
     * survives a failed save, even when a batch has flushed and cleared the persistence context.
     * The caller may navigate only after this Spring-proxied method returns and commits.
     *
     * @param info LoggedInInfo signed-in actor whose provider owns the new version
     * @param formId int source version, or zero for a new form
     * @param demographicNo int patient who must own both the source and new version
     * @param page int page number of the submitted fields
     * @param values Map&lt;String, String&gt; submitted field names and their first request parameter values
     * @return FormBCAR2020 the new version; its provider is always the signed-in actor
     * @throws SecurityException if write rights are missing or a requested source version is
     *         missing or belongs to another patient
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public FormBCAR2020 saveVersion(LoggedInInfo info, int formId, int demographicNo, int page,
            Map<String, String> values) {
        return appendVersion(info, formId, demographicNo, page, values, false);
    }

    /**
     * Saves an opened legacy page, checking for a newer revision under the native writer's chart lock.
     * A new legacy form without a revision may start a separate pregnancy. After installation the old
     * window can only submit that initial version if the chart still has no revision.
     *
     * @param info signed-in actor
     * @param formId source revision, or zero for a new form
     * @param demographicNo patient identifier
     * @param page submitted page number
     * @param values submitted legacy page fields
     * @param installed whether the native package now owns this route
     * @return committed form header when called through the transactional proxy
     * @throws StaleFormRevisionException if the opened version has been superseded
     * @throws SecurityException if access or chart ownership cannot be verified
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public FormBCAR2020 saveVersion(LoggedInInfo info, int formId, int demographicNo, int page,
            Map<String, String> values, boolean installed) {
        return appendVersion(info, formId, demographicNo, page, values, installed);
    }

    // Both entries read committed data. With the index on the patient, the search for the newest version then locks the
    // records of this patient only, and other charts can be saved at the same time. The lock on the chart keeps the saves
    // of one patient in order.
    private FormBCAR2020 appendVersion(LoggedInInfo info, int formId, int demographicNo, int page,
            Map<String, String> values, boolean installed) {
        if (!securityInfoManager.hasPrivilege(info, "_form", "w", demographicNo)) {
            throw new SecurityException("missing required sec object (_form)");
        }
        if (!securityInfoManager.hasPrivilege(info, "_demographic", "w", demographicNo)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        requireFormOfPatient(bcar2020Dao, formId, demographicNo);
        if ((formId > 0 || installed) && bcar2020Dao.lockLatestRevision(demographicNo) != Math.max(0, formId)) {
            throw new StaleFormRevisionException();
        }
        String providerNo = info.getLoggedInProviderNo();

        List<FormBCAR2020Data> currentRecords = bcar2020DataDao.findFields(formId);
        List<FormBCAR2020Text> currentTextRecords = bcar2020TextDao.findFields(formId);
        List<FormBCAR2020Data> addRecords = new ArrayList<>();
        List<FormBCAR2020Text> addTextRecords = new ArrayList<>();

        Map<String, String> currentValues = getMappedRecords(currentRecords);
        currentValues.putAll(getMappedTextRecords(currentTextRecords));

        Set<String> keys = values.keySet();

        originals.requireWritable("formBCAR2020");
        int source = formId;
        FormBCAR2020 formBCAR2020 = new FormBCAR2020();
        formBCAR2020.setDemographicNo(demographicNo);
        formBCAR2020.setProviderNo(providerNo);
        formBCAR2020.setFormCreated(new Date());

        bcar2020Dao.persist(formBCAR2020);
        formId = formBCAR2020.getId();

        Map<FormBCAR2020Data, String> undated = new IdentityHashMap<>();
        Map<FormBCAR2020Text, String> undatedText = new IdentityHashMap<>();
        copyPageData(formId, page, values, currentRecords, addRecords, undated);
        copyPageText(formId, page, values, currentTextRecords, addTextRecords, undatedText);
        for (String key : keys) {
            if (key.contains("mt_")) {
                applyText(formId, providerNo, page, key, values, currentValues, addTextRecords);
            } else if (key.contains("_")) {
                applyData(formId, providerNo, page, key, values, currentValues, addRecords);
            }
        }

        // The database copies the unchanged ones itself. A changed one is written as an answer of today.
        undated.entrySet().removeIf(copy -> !copy.getValue().equals(copy.getKey().getValue()));
        undatedText.entrySet().removeIf(copy -> !copy.getValue().equals(copy.getKey().getValue()));
        addRecords.removeAll(undated.keySet());
        addTextRecords.removeAll(undatedText.keySet());
        bcar2020DataDao.batchPersistAtomically(addRecords, 50);
        bcar2020TextDao.batchPersistAtomically(addTextRecords, 50);
        for (FormBCAR2020Data copy : undated.keySet()) {
            bcar2020Dao.copyUndatedField(demographicNo, source, formId, copy.getPageNo(), copy.getField(), false);
        }
        for (FormBCAR2020Text copy : undatedText.keySet()) {
            bcar2020Dao.copyUndatedField(demographicNo, source, formId, copy.getPageNo(), copy.getField(), true);
        }
        return formBCAR2020;
    }

    /**
     * OSCAR 19 data can have the zero date. Depending on its settings the driver gives no date for it or one in year 1.
     * Neither can be written back: the first would become today, the second is refused by a strict server.
     */
    private static boolean isUndated(Date edited) {
        return edited == null || edited.getTime() < 0;
    }

    private static void copyPageData(int formId, int page, Map<String, String> values,
                                     List<FormBCAR2020Data> currentRecords, List<FormBCAR2020Data> addRecords,
                                     Map<FormBCAR2020Data, String> undated) {
        for (FormBCAR2020Data rec : currentRecords) {
            if ((rec.getPageNo() == null || !rec.getPageNo().equals(page)) || StringUtils.trimToNull(values.get(rec.getField())) != null) {
                FormBCAR2020Data copy = new FormBCAR2020Data(formId, rec.getProviderNo(), rec.getPageNo(), rec.getField(), rec.getValue());
                if (isUndated(rec.getFieldEdited())) undated.put(copy, rec.getValue());
                else copy.setFieldEdited(rec.getFieldEdited());
                addRecords.add(copy);
            }
        }
    }

    private static void copyPageText(int formId, int page, Map<String, String> values,
                                     List<FormBCAR2020Text> currentTextRecords, List<FormBCAR2020Text> addTextRecords,
                                     Map<FormBCAR2020Text, String> undated) {
        for (FormBCAR2020Text rec : currentTextRecords) {
            if ((rec.getPageNo() == null || !rec.getPageNo().equals(page)) || StringUtils.trimToNull(values.get(rec.getField())) != null) {
                FormBCAR2020Text copy = new FormBCAR2020Text(formId, rec.getProviderNo(), rec.getPageNo(), rec.getField(), rec.getValue());
                if (isUndated(rec.getFieldEdited())) undated.put(copy, rec.getValue());
                else copy.setFieldEdited(rec.getFieldEdited());
                addTextRecords.add(copy);
            }
        }
    }

    private void applyText(int formId, String providerNo, int page, String key, Map<String, String> values,
                           Map<String, String> current, List<FormBCAR2020Text> records) {
        String value = StringUtils.trimToNull(values.get(key));
        int fieldPage = isGlobalFieldName(key) ? 0 : page;
        String previous = current.get(fieldPage + "_" + key);
        if (previous == null) {
            if (value != null) records.add(new FormBCAR2020Text(formId, providerNo, fieldPage, key, value));
            return;
        }
        FormBCAR2020Text copy = getTextRecordByKey(records, key, fieldPage);
        if (copy != null && !previous.equals(value)) copy.setValue(value == null ? "" : value);
    }

    private void applyData(int formId, String providerNo, int page, String key, Map<String, String> values,
                           Map<String, String> current, List<FormBCAR2020Data> records) {
        String value = StringUtils.trimToNull(values.get(key));
        int fieldPage = isGlobalFieldName(key) ? 0 : page;
        String previous = current.get(fieldPage + "_" + key);
        if (previous == null) {
            if (value != null) {
                records.add(new FormBCAR2020Data(formId, providerNo, fieldPage, key, dataValue(key, value)));
            }
            return;
        }
        FormBCAR2020Data copy = getRecordByKey(records, key, fieldPage);
        if (copy != null && !previous.equals(value)) copy.setValue(value == null ? "" : dataValue(key, value));
    }

    private static String dataValue(String key, String value) {
        boolean checked = (key.startsWith("c_") && value.equals("checked")) || value.equals("on");
        return checked ? "X" : value;
    }

    private FormBCAR2020Data getRecordByKey(List<FormBCAR2020Data> records, String key, Integer pageNo) {
        for (FormBCAR2020Data rec : records) {
            if (pageNo.equals(rec.getPageNo()) && rec.getField().equals(key)) {
                return rec;
            }
        }
        return null;
    }

    private Map<String, String> getMappedRecords(List<FormBCAR2020Data> records) {
        Map<String, String> recordMap = new HashMap<String, String>();

        if (records != null) {
            for (FormBCAR2020Data record : records) {
                recordMap.put(record.getPageNo() + "_" + record.getField(), record.getValue());
            }
        }

        return recordMap;
    }

    private FormBCAR2020Text getTextRecordByKey(List<FormBCAR2020Text> records, String key, Integer pageNo) {
        for (FormBCAR2020Text rec : records) {
            if (pageNo.equals(rec.getPageNo()) && rec.getField().equals(key)) {
                return rec;
            }
        }
        return null;
    }

    private Map<String, String> getMappedTextRecords(List<FormBCAR2020Text> records) {
        Map<String, String> recordMap = new HashMap<String, String>();

        if (records != null) {
            for (FormBCAR2020Text record : records) {
                recordMap.put(record.getPageNo() + "_" + record.getField(), record.getValue());
            }
        }

        return recordMap;
    }

    /**
     * Classifies legacy storage names so the native layout can select the correct page coordinate.
     *
     * @param fieldName String legacy field name without a display suffix
     * @return boolean {@code true} when the answer is stored once on page zero and shared across pages
     */
    public static boolean isGlobalFieldName(String fieldName) {
        return fieldName != null && GLOBAL_FIELDS.contains(fieldName);
    }

    /**
     * Refuses a stored BC-AR 2020 form (formId above 0) that is not this patient's; 0 is a new, empty form.
     *
     * @param formDao FormBCAR2020Dao form header DAO
     * @param formId int stored form identifier, or zero for a new form
     * @param demographicNo int patient identifier expected to own the form
     * @throws SecurityException if {@code formId} is positive and missing or belongs to another patient
     */
    static void requireFormOfPatient(FormBCAR2020Dao formDao, int formId, int demographicNo) {
        if (formId <= 0) {
            return;
        }
        FormBCAR2020 form = formDao.find(formId);
        if (form == null || form.getDemographicNo() == null || form.getDemographicNo() != demographicNo) {
            throw new SecurityException("BC-AR 2020 form is not this patient's");
        }
    }
}
