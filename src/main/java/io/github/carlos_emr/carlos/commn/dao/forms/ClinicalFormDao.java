/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.dao.forms;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.form.model.clinical.BigIntClinicalForm;
import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormEntity;
import io.github.carlos_emr.carlos.form.model.clinical.MentalHealthStatutoryForm;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Table;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Date;
import java.util.List;
import javax.xml.parsers.ParserConfigurationException;
import org.hibernate.Session;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.w3c.dom.Document;

/**
 * Patient-bound versions of the single-table clinical forms migrated to JPA (issue #5693).
 *
 * <p>Every method is typed by the clinical form entity class. No caller supplies SQL, a table or
 * a column name: the one native statement for optional XML interchange archiving names only the
 * entity's own {@code @Table} and its compile-time primary-key column name ({@code ID} or
 * {@code id}).</p>
 *
 * @since 2026-12-26
 */
@Repository
public class ClinicalFormDao {
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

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
        Object patientKey = Long.class.equals(demoPath.getJavaType())
                ? Long.valueOf(patient) : Integer.valueOf(patient);
        var idPath = form.get("id");
        Object idKey = Long.class.equals(idPath.getJavaType())
                ? Long.valueOf(id) : Integer.valueOf(id);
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
        entityManager.persist(form);
    }

    /** Sends pending inserts to the database inside the caller's transaction. */
    @Transactional
    public void flush() {
        entityManager.flush();
    }

    /**
     * Reads a committed version as the optional XML interchange copy, keeping its JDBC column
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
        String sql = archiveSql(tableOf(type), idColumnOf(type));
        return entityManager.unwrap(Session.class).doReturningWork(connection -> archive(connection, sql, patient, id));
    }

    private static String idColumnOf(Class<? extends ClinicalFormEntity> type) {
        return BigIntClinicalForm.class.isAssignableFrom(type)
                || MentalHealthStatutoryForm.class.isAssignableFrom(type) ? "id" : "ID";
    }

    private static String archiveSql(String table, String idColumn) {
        // Table and primary-key identifiers cannot be JDBC-bound. The table is the mapped entity's
        // compile-time @Table value validated by tableOf, and idColumn is the compile-time constant
        // "ID" or "id"; patient and version remain bind parameters.
        // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
        return "SELECT * FROM " + table + " WHERE demographic_no = ? AND " + idColumn + " = ?"; // NOSONAR javasecurity:S2077 -- entity @Table name and fixed id column; values are bound
    }

    // SQL_INJECTION_JDBC is a false positive here: archiveSql is the only caller's source of the
    // text, its table identifier is the @Table name of an entity the persistence unit maps
    // (validated against form[A-Za-z0-9]+ by tableOf), and its key column is the literal "ID" or
    // "id". The patient and version are bound parameters.
    @SuppressFBWarnings(value = "SQL_INJECTION_JDBC", justification = "the only SQL text is archiveSql's: the @Table name of a mapped clinical form entity validated by tableOf against form[A-Za-z0-9]+ and the fixed key column ID or id; patient and version are bound parameters")
    private static Document archive(Connection connection, String sql, int patient, int id) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(sql)) {
            query.setInt(1, patient);
            query.setInt(2, id);
            // The text is archiveSql's: one tableOf-validated entity @Table name; values are bound.
            // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
            try (ResultSet rows = query.executeQuery()) {
                return JDBCUtil.toDocument(rows);
            }
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException("Unable to create clinical form XML", e);
        }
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
