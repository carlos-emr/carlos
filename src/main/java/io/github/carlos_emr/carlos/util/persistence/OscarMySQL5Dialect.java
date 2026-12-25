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
package io.github.carlos_emr.carlos.util.persistence;

import org.hibernate.dialect.MySQLDialect;
import org.hibernate.dialect.sql.ast.MySQLSqlAstTranslator;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.query.sqm.CastType;
import org.hibernate.sql.ast.SqlAstTranslator;
import org.hibernate.sql.ast.SqlAstTranslatorFactory;
import org.hibernate.sql.ast.spi.StandardSqlAstTranslatorFactory;
import org.hibernate.sql.ast.tree.Statement;
import org.hibernate.sql.ast.tree.from.QueryPartTableReference;
import org.hibernate.sql.exec.spi.JdbcOperation;

/**
 * Custom MySQL dialect for CARLOS EMR.
 *
 * <p>In Hibernate 5.x, this class extended {@code MySQL5Dialect} and registered custom type
 * mappings for {@code LONGVARBINARY} and {@code LONGVARCHAR} to prevent
 * {@link org.hibernate.MappingException}. In Hibernate 6.x, {@code MySQLDialect} handles
 * these types natively, so the custom type registrations are no longer needed.</p>
 *
 * <p>This class is retained to avoid changing the {@code hibernate.dialect} property in
 * configuration files ({@code carlos.properties}) that reference it by fully-qualified name.</p>
 *
 * @since 2006-01-01
 */
public class OscarMySQL5Dialect extends MySQLDialect {

    public OscarMySQL5Dialect() {
        super();
    }

    /** Uses a cast target accepted by MariaDB and current MySQL releases. */
    @Override
    public String castPattern(CastType from, CastType to) {
        // Hibernate's MySQL FLOAT(53) cast target is rejected by MariaDB.
        // DOUBLE retains the floating-point semantics of existing HQL casts.
        return to == CastType.DOUBLE ? "cast(?1 as double)" : super.castPattern(from, to);
    }

    /**
     * Names the columns of a select in a FROM clause inside that select. Hibernate writes them behind its
     * alias, {@code (select ...) ranked(c0,c1)}, for MySQL 8. MariaDB refuses that before 11.7, and CARLOS
     * supports 11.4 (#7483).
     */
    @Override
    public SqlAstTranslatorFactory getSqlAstTranslatorFactory() {
        return new StandardSqlAstTranslatorFactory() {
            @Override
            protected <T extends JdbcOperation> SqlAstTranslator<T> buildTranslator(
                    SessionFactoryImplementor sessionFactory, Statement statement) {
                return new MySQLSqlAstTranslator<>(sessionFactory, statement, OscarMySQL5Dialect.this) {
                    @Override
                    public void visitQueryPartTableReference(QueryPartTableReference tableReference) {
                        emulateQueryPartTableReferenceColumnAliasing(tableReference);
                    }
                };
            }
        };
    }

    /**
     * Uses the shared MySQL/MariaDB locking syntax. MariaDB rejects MySQL's
     * alias-qualified {@code FOR UPDATE OF alias} clause.
     * @return false so locking clauses cover the selected tables without an OF list
     */
    @Override
    protected boolean supportsAliasLocks() {
        return false;
    }

    /**
     * Keeps pessimistic read locks compatible with MariaDB as well as MySQL.
     * @return false to use {@code LOCK IN SHARE MODE}, not MySQL-only FOR SHARE
     */
    @Override
    protected boolean supportsForShare() {
        return false;
    }
}
