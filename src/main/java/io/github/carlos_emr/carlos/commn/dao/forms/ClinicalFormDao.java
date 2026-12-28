/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.dao.forms;

import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.form.FormStorageUnavailableException;
import io.github.carlos_emr.carlos.form.LegacyFormColumns;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormEntity;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Table;
import jakarta.persistence.Tuple;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import javax.xml.parsers.ParserConfigurationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.w3c.dom.Document;

/**
 * Patient-bound versions of the single-table clinical forms migrated to JPA (issue #5693).
 *
 * <p>Every method is typed by the clinical form entity class. No caller supplies SQL, a table or
 * a column name. XML copies use the physical columns of a registered entity, including
 * site-specific columns that are absent from the Java class.</p>
 *
 * @since 2026-12-26
 */
@Repository
public class ClinicalFormDao {
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;
    @Autowired
    private OriginalFormTable originals;

    /**
     * Loads a single saved version owned by {@code patient}.
     *
     * @param type    the clinical form entity class
     * @param patient the patient's demographic number
     * @param id      the version ID
     * @param <E>     the clinical form entity
     * @return the patient's version, or {@code null} when the ID is missing or another patient's
     */
    @Transactional(readOnly = true)
    public <E extends ClinicalFormEntity> E findForPatient(Class<E> type, int patient, int id) {
        var builder = entityManager.getCriteriaBuilder();
        var query = builder.createQuery(type);
        var form = query.from(type);
        var demoPath = form.get("demographicNo");
        Number patientKey = FormVersionEdits.keyFor(demoPath.getJavaType(), patient);
        var idPath = form.get("id");
        Number idKey = FormVersionEdits.keyFor(idPath.getJavaType(), id);
        query.select(form).where(builder.equal(demoPath, patientKey), builder.equal(idPath, idKey));
        // Typed JPA CriteriaQuery (not a SQL string); patientKey and idKey are Criteria bind parameters.
        // nosemgrep: java.lang.security.audit.formatted-sql-string-deepsemgrep.formatted-sql-string-deepsemgrep
        var rows = entityManager.createQuery(query).getResultList();
        return rows.isEmpty() ? null : rows.getFirst();
    }

    /**
     * Serializes version allocation for the patient until the caller's transaction completes.
     *
     * @param type    the clinical form entity class
     * @param patient the patient's demographic number
     * @param from    the earliest whole second considered for the new version
     * @return stored edit times at or after {@code from}, including the caller's pending saves
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Date> lockAndFindEditsSince(Class<? extends ClinicalFormEntity> type, int patient, Date from) {
        return FormVersionEdits.lockAndFindEditsSince(entityManager, type, patient, from);
    }

    /**
     * Inserts a new version; the generated ID is assigned once the insert is flushed.
     *
     * @param form the unsaved clinical form version
     */
    @Transactional
    public void persist(ClinicalFormEntity form) {
        String table = tableOf(form.getClass());
        originals.requireWritable(table);
        requireCompleteMapping(table, form);
        entityManager.persist(form);
    }

    /** A new version would silently replace an unmapped clinic answer with its database default. */
    private void requireCompleteMapping(String table, ClinicalFormEntity form) {
        var descriptor = ClinicalForms.all().stream().filter(type -> type.entity().equals(form.getClass()))
                .findFirst().orElseThrow(FormStorageUnavailableException::new);
        var mapped = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        mapped.addAll(List.of(form.idColumnName(), "demographic_no", "formCreated", "formEdited"));
        if (form.hasProviderColumn()) mapped.add("provider_no");
        descriptor.columns().forEach(column -> mapped.add(column.name()));
        var physical = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        LegacyFormColumns.read(entityManager, table).forEach(column -> physical.add(column.name()));
        if (!mapped.equals(physical)) throw new FormStorageUnavailableException();
    }

    /** Sends pending inserts to the database inside the caller's transaction. */
    @Transactional
    public void flush() {
        entityManager.flush();
    }

    /**
     * Reads a committed version as the optional XML interchange copy, keeping its physical column
     * names and value encoding.
     *
     * <p>Called from the save's after-commit callback, where the save's EntityManager and
     * connection are still bound: {@code SUPPORTS} reads through them without acquiring a second
     * pooled connection.</p>
     *
     * @param type    the clinical form entity class
     * @param patient the patient's demographic number
     * @param id      the version ID
     * @return the row as the legacy {@code <Results><Row>} document
     */
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public Document readArchive(Class<? extends ClinicalFormEntity> type, int patient, int id) {
        String table = tableOf(type);
        var columns = LegacyFormColumns.read(entityManager, table);
        var row = (Tuple) entityManager.createNativeQuery(archiveSql(table, columns), Tuple.class)
                .setParameter(1, patient).setParameter(2, id).getSingleResult();
        var values = new LinkedHashMap<String, String>();
        for (var column : columns) {
            values.put(column.name(), Objects.toString(row.get(column.name()), null));
        }
        try {
            return JDBCUtil.formDocument(values);
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException("Unable to create clinical form XML", e);
        }
    }

    private String archiveSql(String table, List<LegacyFormColumns.Column> columns) {
        // The metamodel selects the table. Both supported databases resolve ID and id identically.
        return "SELECT " + LegacyFormColumns.projection(entityManager, columns)
                + " FROM " + LegacyFormColumns.quote(table) + " WHERE demographic_no = ? AND ID = ?";
    }

    /**
     * Resolves and validates the physical table name of a mapped clinical form entity.
     *
     * @param type the clinical form entity class
     * @return the physical table of the mapped entity
     * @throws IllegalArgumentException if the class is not a mapped clinical form entity
     */
    public String tableOf(Class<? extends ClinicalFormEntity> type) {
        Table table = type.getAnnotation(Table.class);
        // Refuse anything the persistence unit does not map, so a table name only ever comes
        // from a registered entity.
        entityManager.getMetamodel().entity(type);
        if (table == null || !table.name().matches("form[A-Za-z0-9]+")) {
            throw new IllegalArgumentException("Not a clinical form entity");
        }
        return table.name();
    }
}
