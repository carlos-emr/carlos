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

import java.io.InputStream;
import java.sql.SQLRecoverableException;
import java.sql.SQLTransientException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Vector;

import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.QueryTimeoutException;
import jakarta.persistence.RollbackException;

import org.apache.logging.log4j.Logger;
import org.hibernate.exception.JDBCConnectionException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctValidationsBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementTypes;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.EctFindMeasurementTypeUtil;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;

/**
 * Persists missing clinical measurement types and their validation rules within a single
 * transaction and refreshes the shared {@link MeasurementTypes} catalog only after commit.
 *
 * @since 2027-01-01
 */
@Service
public class MeasurementTypeImportService {

    private static final Logger log = MiscUtils.getLogger();

    private final MeasurementTypeDao measurementTypeDao;
    private final ValidationsDao validationsDao;
    private final TransactionTemplate transactionTemplate;

    /**
     * Outcome of a batched measurement import that retries each flowsheet root individually
     * when the combined batch transaction fails.
     *
     * @param failedIndices List&lt;Integer&gt; zero-based indices into the submitted roots that failed import
     * @param transientFailure boolean whether any isolated root failed with a transient database error
     */
    public record BatchImportResult(List<Integer> failedIndices, boolean transientFailure) {
    }

    /**
     * Creates a measurement type import service backed by the given DAOs and transaction manager.
     *
     * @param measurementTypeDao MeasurementTypeDao for looking up and persisting measurement types
     * @param validationsDao ValidationsDao for looking up and persisting validation rules
     * @param transactionManager PlatformTransactionManager used for per-root fallback isolation
     */
    public MeasurementTypeImportService(MeasurementTypeDao measurementTypeDao, ValidationsDao validationsDao,
            PlatformTransactionManager transactionManager) {
        this.measurementTypeDao = measurementTypeDao;
        this.validationsDao = validationsDao;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
    }

    /**
     * Imports any missing measurement types declared directly under the given flowsheet XML root.
     *
     * <p>The {@link MeasurementTypes} catalog is refreshed only after the transaction commits so
     * rolled-back writes never pollute the in-memory cache.</p>
     *
     * @param root XmlElement the parsed flowsheet root element, or {@code null} to do nothing
     */
    @Transactional
    public void importMeasurements(XmlElement root) {
        if (root == null) {
            return;
        }
        if (importMeasurementElements(root)) {
            scheduleCatalogRefresh();
        }
    }

    /**
     * Imports any missing measurement types across a batch of parsed flowsheet XML roots in a
     * single transaction.
     *
     * <p>The {@link MeasurementTypes} catalog is refreshed once after commit if at least one new
     * measurement type was persisted.</p>
     *
     * @param roots List&lt;XmlElement&gt; the parsed flowsheet root elements to scan
     */
    @Transactional
    public void importMeasurements(List<XmlElement> roots) {
        importRootsInCurrentTransaction(roots);
    }

    /**
     * Imports measurement types for a batch of flowsheet XML roots in one transaction, and if the
     * combined batch fails with a non-transient error (or on initial load with no prior snapshot),
     * retries each root in its own transaction so a single bad definition cannot roll back or
     * unregister healthy flowsheets.
     *
     * @param roots List&lt;XmlElement&gt; the parsed flowsheet root elements to import
     * @param rethrowTransient boolean whether transient failures should propagate to preserve a prior snapshot
     * @return BatchImportResult indices of roots whose individual import failed and whether any failure was transient
     */
    public BatchImportResult importMeasurementsIsolatingFailures(List<XmlElement> roots, boolean rethrowTransient) {
        if (roots == null || roots.isEmpty()) {
            return new BatchImportResult(List.of(), false);
        }
        try {
            transactionTemplate.executeWithoutResult(status -> importRootsInCurrentTransaction(roots));
            return new BatchImportResult(List.of(), false);
        } catch (RuntimeException failure) {
            if (rethrowTransient && isTransient(failure)) {
                throw failure;
            }
            log.error("Batch flowsheet measurement import failed; retrying each flowsheet individually: {}",
                    LogSafe.exceptionTrace(failure));
        }
        List<Integer> failedIndices = new ArrayList<>();
        boolean transientFailure = false;
        for (int i = 0; i < roots.size(); i++) {
            XmlElement root = roots.get(i);
            if (root == null) {
                continue;
            }
            try {
                transactionTemplate.executeWithoutResult(status -> {
                    if (importMeasurementElements(root)) {
                        scheduleCatalogRefresh();
                    }
                });
            } catch (RuntimeException singleFailure) {
                boolean isTransient = isTransient(singleFailure);
                if (rethrowTransient && isTransient) {
                    throw singleFailure;
                }
                failedIndices.add(i);
                transientFailure |= isTransient;
                log.error("Unable to import measurement types for flowsheet index {}: {}",
                        i, LogSafe.exceptionTrace(singleFailure));
            }
        }
        return new BatchImportResult(failedIndices, transientFailure);
    }

    private void importRootsInCurrentTransaction(List<XmlElement> roots) {
        if (roots == null || roots.isEmpty()) {
            return;
        }
        boolean added = false;
        for (XmlElement root : roots) {
            if (root != null && importMeasurementElements(root)) {
                added = true;
            }
        }
        if (added) {
            scheduleCatalogRefresh();
        }
    }

    private static boolean isTransient(RuntimeException failure) {
        Set<Throwable> seen = new HashSet<>();
        for (Throwable cause = failure; cause != null && seen.add(cause); cause = cause.getCause()) {
            if (cause instanceof TransientDataAccessException
                    || cause instanceof RecoverableDataAccessException
                    || cause instanceof DataAccessResourceFailureException
                    || cause instanceof TransactionException
                    || cause instanceof RollbackException
                    || cause instanceof QueryTimeoutException
                    || cause instanceof LockTimeoutException
                    || cause instanceof JDBCConnectionException
                    || cause instanceof SQLTransientException
                    || cause instanceof SQLRecoverableException) {
                return true;
            }
        }
        return false;
    }

    /**
     * Loads the measurement types declared by an XML form definition and inserts any missing
     * {@code (type, measuringInstruction)} entries in a single transaction.
     *
     * <p>Preserves the setup-form contract (DEF-107): opening a measurement form ensures its
     * declared measurement types exist before rendering.</p>
     *
     * @param definition InputStream XML stream for the form definition
     * @param formName String the registered form name (retained for call-site clarity)
     * @return Vector&lt;EctMeasurementTypesBean&gt; the measurement types declared in the form XML
     */
    @Transactional
    public Vector<EctMeasurementTypesBean> checkMeasurementTypes(InputStream definition, String formName) {
        Vector<EctMeasurementTypesBean> measurementTypes = EctFindMeasurementTypeUtil.loadMeasurementTypes(definition);
        boolean added = false;
        for (EctMeasurementTypesBean mt : measurementTypes) {
            if (measurementTypeDao.findByTypeAndMeasuringInstruction(mt.getType(), mt.getMeasuringInstrc()).isEmpty()
                    && addMeasurementType(mt)) {
                added = true;
            }
        }
        if (added) {
            scheduleCatalogRefresh();
        }
        return measurementTypes;
    }

    private boolean importMeasurementElements(XmlElement root) {
        List<XmlElement> measurements = root.getChildren("measurement");
        boolean added = false;
        for (XmlElement element : measurements) {
            EctMeasurementTypesBean type = readType(element);
            if (type == null) {
                continue;
            }
            if (measurementTypeDao.findByType(type.getType()).isEmpty()) {
                log.debug("Adding measurement type {}", LogSafe.sanitize(type.getType())); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
                if (addMeasurementType(type)) {
                    added = true;
                }
            }
        }
        return added;
    }

    private boolean addMeasurementType(EctMeasurementTypesBean mt) {
        Vector<EctValidationsBean> validations = mt.getValidationRules();
        if (validations == null || validations.isEmpty()) {
            return false;
        }
        EctValidationsBean validation = validations.getFirst();
        int validationId = findOrAddValidation(validation);
        MeasurementType type = new MeasurementType();
        type.setType(mt.getType());
        type.setTypeDisplayName(mt.getTypeDisplayName());
        type.setTypeDescription(mt.getTypeDesc());
        type.setMeasuringInstruction(mt.getMeasuringInstrc());
        type.setValidation(String.valueOf(validationId));
        measurementTypeDao.persist(type);
        return true;
    }

    private int findOrAddValidation(EctValidationsBean validation) {
        Validations definition = definitionFor(validation);
        List<Validations> existing = validationsDao.findByDefinition(definition);
        if (!existing.isEmpty()) {
            return existing.getFirst().getId();
        }
        validationsDao.persist(definition);
        return definition.getId();
    }

    private static EctMeasurementTypesBean readType(XmlElement element) {
        XmlElement validationElement = element.getChild("validationRule");
        if (validationElement == null) {
            log.warn("Skipping measurement type {} with missing validationRule",
                    LogSafe.sanitize(element.getAttributeValue("type"))); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
            return null;
        }
        EctMeasurementTypesBean mtb = new EctMeasurementTypesBean();
        mtb.setType(element.getAttributeValue("type"));
        mtb.setTypeDesc(element.getAttributeValue("typeDesc"));
        mtb.setTypeDisplayName(element.getAttributeValue("typeDisplayName"));
        mtb.setMeasuringInstrc(element.getAttributeValue("measuringInstrc"));
        EctValidationsBean vb = new EctValidationsBean();
        vb.setName(validationElement.getAttributeValue("name"));
        vb.setMaxValue(validationElement.getAttributeValue("maxValue"));
        vb.setMinValue(validationElement.getAttributeValue("minValue"));
        vb.setIsDate(validationElement.getAttributeValue("isDate"));
        vb.setIsNumeric(validationElement.getAttributeValue("isNumeric"));
        vb.setRegularExp(validationElement.getAttributeValue("regularExp"));
        vb.setMaxLength(validationElement.getAttributeValue("maxLength"));
        vb.setMinLength(validationElement.getAttributeValue("minLength"));
        mtb.addValidationRule(vb);
        return mtb;
    }

    /** Lookup and creation agree on absent fields and the model's maxLength=0 default. */
    private static Validations definitionFor(EctValidationsBean validation) {
        Validations v = new Validations();
        if (validation.getName() != null && !validation.getName().isEmpty()) {
            v.setName(validation.getName());
        }
        if (validation.getRegularExp() != null && !validation.getRegularExp().isEmpty()) {
            v.setRegularExp(validation.getRegularExp());
        }
        if (validation.getMinValue() != null && !validation.getMinValue().isEmpty()) {
            v.setMinValue(Double.parseDouble(validation.getMinValue()));
        }
        if (validation.getMaxValue() != null && !validation.getMaxValue().isEmpty()) {
            v.setMaxValue(Double.parseDouble(validation.getMaxValue()));
        }
        if (validation.getMinLength() != null && !validation.getMinLength().isEmpty()) {
            v.setMinLength(Integer.parseInt(validation.getMinLength()));
        }
        if (validation.getMaxLength() != null && !validation.getMaxLength().isEmpty()) {
            v.setMaxLength(Integer.parseInt(validation.getMaxLength()));
        }
        if (validation.getIsNumeric() != null) {
            v.setNumeric("1".equals(validation.getIsNumeric()) || Boolean.parseBoolean(validation.getIsNumeric()));
        }
        if (validation.getIsDate() != null) {
            v.setDate("1".equals(validation.getIsDate()) || Boolean.parseBoolean(validation.getIsDate()));
        }
        return v;
    }

    /** Defers catalog re-initialization until commit when running inside a Spring transaction. */
    private static void scheduleCatalogRefresh() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    MeasurementTypes.getInstance().reInit();
                }
            });
        } else {
            MeasurementTypes.getInstance().reInit();
        }
    }
}
