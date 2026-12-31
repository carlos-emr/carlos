/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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

import java.io.Serializable;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.interfaces.Immunization.ImmunizationProperty;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.prevention.dto.PreventionListItemDTO;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.prevention.PreventionDS;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.PreventionDisplayConfig;
import io.github.carlos_emr.carlos.util.StringUtils;

@Service
public class PreventionManagerImpl implements Serializable, PreventionManager {
    private final transient PreventionDao preventionDao;
    private final transient PreventionExtDao preventionExtDao;
    private final transient PropertyDao propertyDao;
    private final transient ProviderLabRoutingDao coordination;
    private final transient PreventionDS preventionDS;
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the prevention manager with its required DAO, decision support, and security collaborators.
     *
     * @param preventionDao PreventionDao prevention record DAO
     * @param preventionExtDao PreventionExtDao prevention extension DAO
     * @param propertyDao PropertyDao system property DAO
     * @param coordination ProviderLabRoutingDao coordination lock DAO
     * @param preventionDS PreventionDS prevention decision support service
     * @param securityInfoManager SecurityInfoManager authorization manager
     */
    @Autowired
    public PreventionManagerImpl(
            PreventionDao preventionDao,
            PreventionExtDao preventionExtDao,
            PropertyDao propertyDao,
            ProviderLabRoutingDao coordination,
            PreventionDS preventionDS,
            SecurityInfoManager securityInfoManager) {
        this.preventionDao = preventionDao;
        this.preventionExtDao = preventionExtDao;
        this.propertyDao = propertyDao;
        this.coordination = coordination;
        this.preventionDS = preventionDS;
        this.securityInfoManager = securityInfoManager;
    }
    private static final String HIDE_PREVENTION_ITEM = "hide_prevention_item";
    private static final int WARNING_BATCH_SIZE = 500;
    /** The stop-sign setting's value when the whole prevention module is turned off. */
    private static final String MODULE_DISABLED = "master";

    private final AtomicReference<List<String>> preventionTypeList = new AtomicReference<>();

    /**
     * The stop-sign set last read from the database, whole and unmodifiable. This bean is shared by every
     * request, so each read builds its set locally and publishes it at once: a concurrent day sheet never
     * sees a set that is still being filled, or the field cleared mid-read (#6894).
     */
    private final AtomicReference<Set<String>> listMatches = new AtomicReference<>();
    // A write on another application node cannot signal this JVM. Bound remote staleness.
    private static final long MAX_CACHE_AGE = java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
    private volatile long publishedAt;

    /**
     * Held while the setting is read and published, so the set published last is always the one read from
     * the database last. Numbering the reads as they started was not enough: a read numbered later could
     * query the database first, before a settings change, and then win over a read that saw the change.
     * Only reads wait on this; answering from the published set never does. Each read's query runs in a
     * transaction of its own (the callers hold none), so a read made later sees every change committed
     * before it. A {@link ReentrantLock} is serializable, as this bean is.
     */
    private final ReentrantLock stopSignRead = new ReentrantLock();

    @Override
    @org.springframework.transaction.annotation.Transactional(
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public List<Prevention> getUpdatedAfterDateForSync(LoggedInInfo caller, Date after, int limit,
            java.util.function.Function<List<Prevention>, List<Prevention>> visible) {
        List<Prevention> results = AppointmentUpdatePages.soapFeed(after, false, limit,
                (position, batch) -> preventionDao.findByUpdateDateAndId(new Date(position.millis()), position.id(), batch),
                visible, Prevention::getLastUpdateDate, Prevention::getId);
        LogAction.addLogSynchronous(caller, "PreventionManager.getUpdatedAfterDate",
                "updatedAfterThisDateExclusive=" + after);
        return results;
    }

    @Override
    public List<Prevention> getUpdatedAfterDate(LoggedInInfo loggedInInfo, Date updatedAfterThisDateExclusive,
                                                int itemsToReturn) {
        List<Prevention> results = preventionDao.findByUpdateDate(updatedAfterThisDateExclusive, itemsToReturn);

        LogAction.addLogSynchronous(loggedInInfo, "PreventionManager.getUpdatedAfterDate",
                "updatedAfterThisDateExclusive=" + updatedAfterThisDateExclusive);

        return (results);
    }

    @Override
    public List<Prevention> getByDemographicIdUpdatedAfterDate(LoggedInInfo loggedInInfo, Integer demographicId,
                                                               Date updatedAfterThisDateExclusive) {
        List<Prevention> results = preventionDao.findByDemographicIdAfterDatetimeExclusive(demographicId,
                updatedAfterThisDateExclusive);
        LogAction.addLogSynchronous(loggedInInfo, "PreventionManager.getByDemographicIdUpdatedAfterDate",
                "demographicId=" + demographicId + " updatedAfterThisDateExclusive=" + updatedAfterThisDateExclusive);

        return (results);
    }

    @Override
    public Prevention getPrevention(LoggedInInfo loggedInInfo, Integer id) {
        Prevention result = preventionDao.findWithExtensions(id);

        // --- log action ---
        if (result != null) {
            LogAction.addLogSynchronous(loggedInInfo, "PreventionManager.getPrevention", "id=" + id);
        }

        return (result);
    }

    @Override
    public List<PreventionExt> getPreventionExtByPrevention(LoggedInInfo loggedInInfo, Integer preventionId) {
        List<PreventionExt> results = preventionExtDao.findByPreventionId(preventionId);

        LogAction.addLogSynchronous(loggedInInfo, "PreventionManager.getPreventionExtByPrevention",
                "preventionId=" + preventionId);

        return (results);
    }

    List<HashMap<String, String>> configuredPreventionTypes() {
        return PreventionDisplayConfig.getInstance().getPreventions();
    }

    @Override
    public ArrayList<String> getPreventionTypeList() {
        List<String> snapshot = preventionTypeList.get();
        if (snapshot == null) {
            synchronized (this) {
                snapshot = preventionTypeList.get();
                if (snapshot == null) {
                    var names = new ArrayList<String>();
                    for (var type : configuredPreventionTypes()) {
                        if (type != null && StringUtils.filled(type.get("name"))) names.add(type.get("name").trim());
                    }
                    snapshot = List.copyOf(names);
                    preventionTypeList.set(snapshot);
                }
            }
        }
        return new ArrayList<>(snapshot);
    }

    @Override
    public ArrayList<HashMap<String, String>> getPreventionTypeDescList() {
        PreventionDisplayConfig pdc = PreventionDisplayConfig.getInstance();
        ArrayList<HashMap<String, String>> preventionTypeDescList = pdc.getPreventions();

        return preventionTypeDescList;
    }

    @Override
    public boolean isHidePrevItemExist() {
        List<Property> props = propertyDao.findByName(HIDE_PREVENTION_ITEM);
        if (props.size() > 0) {
            return true;
        }
        return false;
    }

    @Override
    public boolean hideItem(String item) {
        String itemsToRemove = null;
        Property p = propertyDao.checkByName(HIDE_PREVENTION_ITEM);

        if (p != null && p.getValue() != null) {
            itemsToRemove = p.getValue();
            List<String> items = Arrays.asList(itemsToRemove.split("\\s*,\\s*"));
            for (String i : items) {
                if (i.equals(item)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public String getCustomPreventionItems() {
        String itemsToRemove = "";
        PropertyDao propertyDao = (PropertyDao) SpringUtils.getBean(PropertyDao.class);
        Property p = propertyDao.checkByName(HIDE_PREVENTION_ITEM);
        if (p != null && p.getValue() != null) {
            itemsToRemove = p.getValue();
        }
        return itemsToRemove;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Splits the setting as {@link #hideItem(String)} does, at each comma with the white space next to it dropped,
     * but by hand: that pattern backtracks over runs of white space (SonarCloud S8786). No prevention type is named "",
     * so empty entries are left out.</p>
     */
    @Override
    public Set<String> getHiddenItems() {
        Set<String> names = new HashSet<>();
        String[] parts = getCustomPreventionItems().split(",", -1);
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            int start = 0;
            int end = part.length();
            if (i > 0) {
                while (start < end && isPatternSpace(part.charAt(start))) {
                    start++;
                }
            }
            if (i < parts.length - 1) {
                while (end > start && isPatternSpace(part.charAt(end - 1))) {
                    end--;
                }
            }
            if (end > start) {
                names.add(part.substring(start, end));
            }
        }
        return names;
    }

    private static boolean isPatternSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r';
    }

    @Override
    @Transactional
    public void addCustomPreventionItems(String items) {
        // One read decides both branches: checkByName answers the row every other reader of
        // this setting uses (the oldest), or null when there is none, so a second lookup could
        // never disagree with the first and leave nothing to update.
        Property p = propertyDao.checkByName(HIDE_PREVENTION_ITEM);
        if (p != null) {
            p.setValue(items);
            propertyDao.merge(p);
        } else {
            Property x = new Property();
            x.setName("hide_prevention_item");
            x.setValue(items);
            propertyDao.persist(x);
        }
    }

    @Override
    public void addPreventionWithExts(Prevention prevention, HashMap<String, String> exts) {
        if (prevention == null)
            return;

        preventionDao.persist(prevention);
        if (exts != null) {
            for (String keyval : exts.keySet()) {
                if (StringUtils.filled(keyval) && StringUtils.filled(exts.get(keyval))) {
                    PreventionExt preventionExt = new PreventionExt();
                    preventionExt.setPreventionId(prevention.getId());
                    preventionExt.setKeyval(keyval);
                    preventionExt.setVal(exts.get(keyval));
                    preventionExtDao.persist(preventionExt);
                }
            }
        }
    }

    /**
     * programId is ignored for now as oscar doesn't support it yet.
     */
    @Override
    public List<Prevention> getPreventionsByProgramProviderDemographicDate(LoggedInInfo loggedInInfo, Integer programId,
                                                                           String providerNo, Integer demographicId, Calendar updatedAfterThisDateExclusive, int itemsToReturn) {
        List<Prevention> results = preventionDao.findByProviderDemographicLastUpdateDate(providerNo, demographicId,
                updatedAfterThisDateExclusive.getTime(), itemsToReturn);

        LogAction.addLogSynchronous(loggedInInfo, "PreventionManager.getUpdatedAfterDate",
                "programId=" + programId + ", providerNo=" + providerNo + ", demographicId=" + demographicId
                        + ", updatedAfterThisDateExclusive=" + updatedAfterThisDateExclusive.getTime());

        return (results);
    }

    @Override
    public List<Prevention> getPreventionsByDemographicNo(LoggedInInfo loggedInInfo, Integer demographicNo) {
        if (demographicNo == null || demographicNo <= 0
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_prevention", SecurityInfoManager.READ, demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("missing required sec object (_prevention)");
        }

        List<Prevention> results = preventionDao.findUniqueByDemographicId(demographicNo);

        LogAction.addLogSynchronous(loggedInInfo, "PreventionManager.getPreventionsByDemographicNo",
                "demographicNo=" + demographicNo);

        return (results);
    }

    @Override
    public String getWarnings(LoggedInInfo loggedInInfo, String demo) {
        io.github.carlos_emr.carlos.prevention.Prevention prev = PreventionData.getPrevention(loggedInInfo,
                Integer.parseInt(demo));
        StringBuilder message = new StringBuilder();
        try {
            appendWarnings(prev, message, this::isPrevDisabled);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Failed to evaluate prevention warnings {}", LogSafe.exceptionTrace(e));
            return "[Prevention=" + PreventionDS.unavailableMessage(loggedInInfo) + "]\n";
        }
        return message.toString();
    }

    @Override
    public String getWarnings(Demographic demographic) {
        StringBuilder message = new StringBuilder();
        try {
            appendWarnings(PreventionData.getPreventionOf(demographic, demographic.getDemographicNo()),
                    message, this::isPrevDisabled);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("Prevention rules could not be evaluated", e);
        }
        return message.toString();
    }

    @Override
    public Map<Integer, Optional<String>> getWarningsForPatients(Collection<Demographic> demographics) {
        Map<Integer, Demographic> patients = new LinkedHashMap<>();
        for (Demographic patient : demographics) {
            Integer id = patient == null ? null : patient.getDemographicNo();
            if (id != null && id > 0) {
                patients.putIfAbsent(id, patient);
            }
        }

        Map<Integer, Optional<String>> warnings = new HashMap<>();
        List<Integer> ids = new ArrayList<>(patients.keySet());
        for (int start = 0; start < ids.size(); start += WARNING_BATCH_SIZE) {
            List<Integer> batch = ids.subList(start, Math.min(start + WARNING_BATCH_SIZE, ids.size()));
            PreventionData.RuleHistories histories;
            Set<String> disabled;
            try {
                histories = new PreventionData.RuleHistories(batch, preventionDao.findActiveByDemoIds(batch));
                // Transactional callers cannot publish the shared settings cache.
                disabled = getPreventionStopSigns();
            } catch (RuntimeException failure) {
                MiscUtils.getLogger().error("Failed to load prevention warning data {}", LogSafe.exceptionTrace(failure));
                batch.forEach(id -> warnings.put(id, Optional.empty()));
                continue;
            }
            for (Integer id : batch) {
                try {
                    StringBuilder message = new StringBuilder();
                    appendWarnings(histories.getPreventionOf(patients.get(id)), message, disabled::contains);
                    warnings.put(id, Optional.of(message.toString()));
                } catch (Exception failure) {
                    MiscUtils.getLogger().error("Failed to evaluate prevention warnings {}", LogSafe.exceptionTrace(failure));
                    warnings.put(id, Optional.empty());
                }
            }
        }
        return warnings;
    }

    private void appendWarnings(io.github.carlos_emr.carlos.prevention.Prevention prev, StringBuilder message,
                                Predicate<String> disabled)
            throws Exception {
        /*
         * Get defined messages for each prevention from Drools
         * This method populates the given Prevention class
         */
        preventionDS.getMessages(prev);

        /*
         * get the populated prevention warnings from the Prevention class
         */
        Map<String, Object> warningMsgs = prev.getWarningMsgs();

        /*
         * check if display of each warning message has been disabled
         */
        for (Map.Entry<String, Object> warning : warningMsgs.entrySet()) {
            if (!disabled.test(warning.getKey())) {
                message.append('[').append(warning.getKey()).append('=').append((String) warning.getValue())
                        .append("]\n");
            }
        }
    }

    @Override
    public String checkNames(String k) {
        String rebuilt = "";
        Pattern pattern = Pattern.compile("(\\[)(.*?)(\\])");
        Matcher matcher = pattern.matcher(k);

        while (matcher.find()) {
            String[] key = matcher.group(2).split("=");
            boolean prevCheck = isPrevDisabled(key[0]);

            if (prevCheck == false) {
                rebuilt = rebuilt + "[" + key[1] + "]";
            }
        }

        return rebuilt;
    }

    /**
     * refresh the prevention stop sign list with the newest list from the
     * database and then check if the module is enabled.
     *
     * @return
     */
    @Override
    public boolean isDisabled() {
        // Missing settings mean enabled, matching the legacy manager and settings page.
        return readAndPublishStopSigns().contains(MODULE_DISABLED);
    }

    @Override
    public boolean isCreated() {
        return getPreventionStopSigns().size() > 0;
    }

    /**
     * A value set in this set indicates the specified prevention is disabled.
     * Local updates invalidate this snapshot after commit. Other servers refresh
     * within 30 seconds. Use getDisabledPreventions() to read the current rows.
     */
    @Override
    public Set<String> getPreventionStopSigns() {
        Set<String> published = this.listMatches.get();
        return published != null && System.nanoTime() - publishedAt < MAX_CACHE_AGE
                ? published : readAndPublishStopSigns();
    }

    /**
     * Refreshes the shared snapshot one read at a time. A transactional read stays private
     * to its caller because the transaction can still roll back.
     *
     * @return the stop signs visible to this caller
     */
    private Set<String> readAndPublishStopSigns() {
        // An enclosing transaction can see pending writes or an older snapshot. Neither
        // belongs in the shared cache, even if this read was triggered by an expired entry.
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            return loadPreventionStopSigns();
        }
        stopSignRead.lock();
        try {
            Set<String> read = loadPreventionStopSigns();
            listMatches.set(read);
            publishedAt = System.nanoTime();
            return read;
        } finally {
            stopSignRead.unlock();
        }
    }

    /**
     * Reads the stop-sign setting into a new, unmodifiable set owned by this call.
     *
     * @return the disabled prevention names, or the single value {@code master} or {@code false}
     */
    private Set<String> loadPreventionStopSigns() {
        return Set.copyOf(getDisabledPreventions());
    }

    /**
     * Check if a specific prevention warning stop sign
     * is disabled.
     *
     * @param name prevention name
     * @return boolean
     */
    @Override
    public boolean isPrevDisabled(String name) {
        return getPreventionStopSigns().contains(name);
    }

    // Reserve a separate negative key in the shared coordination table. Report IDs are positive.
    private static final int STOP_SIGN_LOCK = ProviderLabRoutingDao.PROVIDER_LINKING_RULES_LOCK + 1;
    private static final String STOP_SIGNS = "hide_prevention_stop_signs";
    private static final Pattern STOP_SIGN = Pattern.compile("\\[([^\\[\\]]+)\\]");

    @Override
    public List<String> getDisabledPreventions() {
        return disabledNames(propertyDao.findByName(STOP_SIGNS));
    }

    private static List<String> disabledNames(List<Property> rows) {
        List<String> disabled = new ArrayList<>();
        for (Property row : rows) {
            String value = row.getValue();
            if (value == null || value.isBlank()) {
                continue;
            }
            if (MODULE_DISABLED.equals(value) || "false".equals(value)) {
                return List.of(value);
            }
            Matcher matcher = STOP_SIGN.matcher(value);
            while (matcher.find()) {
                disabled.add(matcher.group(1));
            }
        }
        return List.copyOf(disabled);
    }

    @Override
    @Transactional
    public boolean setDisabledPreventions(List<String> names) {
        return replaceDisabledPreventions(names, null);
    }

    @Override
    @Transactional
    public boolean updateDisabledPreventions(List<String> names, String revision) {
        return revision != null && replaceDisabledPreventions(names, revision);
    }

    private boolean replaceDisabledPreventions(List<String> names, String revision) {
        List<String> values = stopSignRows(names);
        if (values.isEmpty()) {
            return false;
        }
        // A locking read of the property alone cannot serialize two first saves when no row exists.
        coordination.lockRoutingReport(STOP_SIGN_LOCK);
        List<Property> current = propertyDao.findByNameForUpdate(STOP_SIGNS);
        if (revision != null && !revision.equals(PreventionManager.selectionRevision(disabledNames(current)))) {
            return false;
        }
        propertyDao.removeByName(STOP_SIGNS);
        for (String value : values) {
            Property property = new Property();
            property.setName(STOP_SIGNS);
            property.setValue(value);
            propertyDao.persist(property);
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    invalidateStopSigns();
                }
            });
        } else {
            invalidateStopSigns();
        }
        return true;
    }

    /** Validate the entire selection before replacing any 255-character property rows. */
    private static List<String> stopSignRows(List<String> names) {
        if (names == null || names.isEmpty()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        StringBuilder row = new StringBuilder();
        for (String name : names) {
            if (name == null || name.isBlank() || name.length() > 253
                    || name.indexOf('[') >= 0 || name.indexOf(']') >= 0) {
                return List.of();
            }
            if (MODULE_DISABLED.equals(name) || "false".equals(name)) {
                if (names.size() != 1) {
                    return List.of();
                }
                values.add(name);
                break;
            }
            if (row.length() + name.length() + 2 > 255) {
                values.add(row.toString());
                row.setLength(0);
            }
            row.append('[').append(name).append(']');
        }
        if (!row.isEmpty()) {
            values.add(row.toString());
        }
        return values;
    }

    private void invalidateStopSigns() {
        stopSignRead.lock();
        try {
            listMatches.set(null);
        } finally {
            stopSignRead.unlock();
        }
    }

    @Override
    public List<Prevention> getImmunizationsByDemographic(LoggedInInfo loggedInInfo, Integer demographicNo) {

        List<Prevention> results = getPreventionsByDemographicNo(loggedInInfo, demographicNo);

        // the ImmunizationInterface should really be located in Oscar/Common.
        List<Prevention> immunizations = new ArrayList<Prevention>();

        if (results == null) {
            results = Collections.emptyList();
        }

        for (Prevention prevention : results) {

            // this sets the PreventionExt values for use in the Immunization interface.
            prevention.setPreventionExtendedProperties();

            if (prevention.isImmunization() || prevention.getImmunizationProperty(ImmunizationProperty.dose) != null) {
                // this splits out a new Immunizations list of preventions.
                immunizations.add(prevention);
            }
        }

        LogAction.addLogSynchronous(loggedInInfo, "PreventionManager.getImmunizationsByDemographic",
                "demographicNo=" + demographicNo);

        return immunizations;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<PreventionListItemDTO> getPreventionDTOs(LoggedInInfo loggedInInfo, Integer demographicNo) {
        if (demographicNo == null || demographicNo <= 0
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_prevention", SecurityInfoManager.READ, demographicNo)
                || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("missing required sec object (_prevention)");
        }
        LogAction.addLogSynchronous(loggedInInfo, "PreventionManager.getPreventionDTOs",
                "demographicNo=" + demographicNo);
        return preventionDao.findPreventionDTOsByDemographicId(demographicNo);
    }

}
