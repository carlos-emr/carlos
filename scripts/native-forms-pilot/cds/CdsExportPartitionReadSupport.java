/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportReviewException;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceCatalogue;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceReadLock;
import jakarta.persistence.EntityManager;
import java.util.Set;
import java.util.stream.Collectors;

/** Read-only checks in the disposable partition rehearsal's existing CDS capture transaction. */
final class CdsExportPartitionReadSupport {
    private CdsExportPartitionReadSupport() {}

    // Each detached build pins a single historical character set across its physical profiles.
    private static final Set<String> LATIN1 = CdsExportSourceCatalogue.current()
            .physical(CdsExportSourceReadLock.TABLE).orElseThrow().columns().stream()
            .filter(c -> "latin1".equals(c.charset()))
            .map(c -> c.name())
            .collect(Collectors.toUnmodifiableSet());

    /**
     * The pager, its length/hash and every subsequent byte range must see identical UTF-8.
     * MariaDB's latin1 mapping includes Windows characters. Use the server's own conversion
     * and check the reverse bytes. A failed round trip deliberately yields NULL for a
     * non-NULL source cell, which the pager rejects as an inconsistent descriptor.
     */
    static String bytes(String table, String column) {
        String value = "d.`" + column + "`";
        if (!CdsExportSourceReadLock.TABLE.equals(table) || !LATIN1.contains(column))
            return "CAST(" + value + " AS BINARY)";
        String utf8 = "CONVERT(" + value + " USING utf8mb4)";
        return "CASE WHEN BINARY CONVERT(" + utf8 + " USING latin1) = BINARY " + value
                + " THEN CAST(" + utf8 + " AS BINARY) END";
    }

    /**
     * Refuse a torn installation before exporting any of its rows. The projection is checked
     * for drift, but all report content comes directly from reviewed, patient-scoped base
     * tables. The archive is pinned while the new tables share the chart's InnoDB snapshot.
     * A mounted ancestor must belong to this chart and strictly precede its child. Checking
     * every row and the reverse ledger count makes this transitive even for long histories.
     */
    private static final String COMPLETE = """
            SELECT 1
              FROM native_form_partition_profile p
              JOIN information_schema.VIEWS v
                ON v.TABLE_SCHEMA=DATABASE() AND v.TABLE_NAME=p.logical_name
             WHERE p.logical_name='formRourke2009' AND p.phase='READY'
               AND p.schema_sha256=:schema AND p.projection_sha256=SHA2(v.VIEW_DEFINITION,256)
               AND v.SECURITY_TYPE='INVOKER' AND v.IS_UPDATABLE='NO'
               AND p.archive_rows=(SELECT COUNT(*) FROM formRourke2009_archive)
               AND p.archive_max=(SELECT COALESCE(MAX(ID),0) FROM formRourke2009_archive)
               AND 13=(SELECT COUNT(DISTINCT EVENT_OBJECT_TABLE,EVENT_MANIPULATION)
                         FROM information_schema.TRIGGERS
                        WHERE TRIGGER_SCHEMA=DATABASE() AND ACTION_TIMING='BEFORE'
                          AND BINARY ACTION_STATEMENT =
                              'SIGNAL SQLSTATE ''45000'' SET MESSAGE_TEXT=''Immutable form revision'''
                          AND (EVENT_OBJECT_TABLE='formRourke2009_archive'
                            OR (EVENT_OBJECT_TABLE IN ('native_rourke2009','native_rourke2009_p1',
                                'native_rourke2009_p2','native_rourke2009_p3','native_rourke2009_p4')
                                AND EVENT_MANIPULATION IN ('UPDATE','DELETE'))))
               AND NOT EXISTS (SELECT 1 FROM formRourke2009_archive
                                WHERE demographic_no IS NULL OR demographic_no<1 OR ID<1)
               AND NOT EXISTS (SELECT 1 FROM native_rourke2009
                                WHERE demographic_no IS NULL OR demographic_no<1 OR ID<=p.archive_max)
               AND NOT EXISTS (
                    SELECT 1 FROM formRourke2009_archive a
                      LEFT JOIN native_form_ledger l ON l.native_table=p.logical_name
                       AND l.demographic_no=a.demographic_no AND l.record_id=a.ID
                       AND l.form_key='rourke-2009' AND l.edition='2009'
                       AND l.origin IN ('CARLOS','OSCAR19') AND l.source_id IS NULL
                       AND l.manifest_sha256=UNHEX(:release)
                     WHERE a.demographic_no=:patient AND l.record_id IS NULL)
               AND NOT EXISTS (
                    SELECT 1 FROM native_rourke2009 h
                      LEFT JOIN native_rourke2009_p1 g1 ON g1.ID=h.ID
                      LEFT JOIN native_rourke2009_p2 g2 ON g2.ID=h.ID
                      LEFT JOIN native_rourke2009_p3 g3 ON g3.ID=h.ID
                      LEFT JOIN native_rourke2009_p4 g4 ON g4.ID=h.ID
                      LEFT JOIN native_form_ledger l ON l.native_table=p.logical_name
                       AND l.demographic_no=h.demographic_no AND l.record_id=h.ID
                       AND l.form_key='rourke-2009' AND l.edition='2009'
                       AND l.manifest_sha256=UNHEX(:release) AND l.origin='MOUNTED'
                       AND l.source_id>=0 AND l.source_id<h.ID
                      LEFT JOIN native_form_ledger parent ON parent.native_table=p.logical_name
                       AND parent.demographic_no=h.demographic_no AND parent.record_id=l.source_id
                     WHERE h.demographic_no=:patient AND (l.record_id IS NULL
                        OR g1.ID IS NULL OR g2.ID IS NULL OR g3.ID IS NULL OR g4.ID IS NULL
                        OR (l.source_id>0 AND parent.record_id IS NULL)))
               AND (SELECT COUNT(*) FROM native_form_ledger
                     WHERE native_table=p.logical_name AND demographic_no=:patient)
                   = (SELECT COUNT(*) FROM formRourke2009_archive WHERE demographic_no=:patient)
                   + (SELECT COUNT(*) FROM native_rourke2009 WHERE demographic_no=:patient)
               AND NOT EXISTS (SELECT 1 FROM native_rourke2009_p1 g
                               LEFT JOIN native_rourke2009 h USING(ID) WHERE h.ID IS NULL)
               AND NOT EXISTS (SELECT 1 FROM native_rourke2009_p2 g
                               LEFT JOIN native_rourke2009 h USING(ID) WHERE h.ID IS NULL)
               AND NOT EXISTS (SELECT 1 FROM native_rourke2009_p3 g
                               LEFT JOIN native_rourke2009 h USING(ID) WHERE h.ID IS NULL)
               AND NOT EXISTS (SELECT 1 FROM native_rourke2009_p4 g
                               LEFT JOIN native_rourke2009 h USING(ID) WHERE h.ID IS NULL)
            """;

    static void requireComplete(EntityManager manager, int patient) {
        CdsExportSourceReadLock.requirePinned();
        if (CdsExportPatientTableReadSupport.query(manager, COMPLETE)
                .setParameter("schema", "22e129ae8cf9562382509ec5b2a7d9db364380509b2f6e6d64debb8cb079b68a")
                .setParameter("release", "bce7169ba20efb66e995d2f77acbcf642f5e5addabedc46abb2d4b9c315d0da0")
                .setParameter("patient", patient).getResultList().size() != 1)
            throw new CdsExportReviewException(CdsExportReviewException.Reason.CLINICAL_SOURCE_UNREVIEWED);
    }
}
