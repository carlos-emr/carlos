/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine;

import io.github.carlos_emr.carlos.util.persistence.OscarMySQL5Dialect;
import jakarta.persistence.EntityManager;
import java.util.Arrays;
import java.util.Map;
import javax.sql.DataSource;
import org.hibernate.dialect.H2Dialect;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

/** The same shared persistence context, dialect and transaction manager as spring_jpa.xml. */
public final class FormJpa implements AutoCloseable {
    private final LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
    public final EntityManager em;
    public final JpaTransactionManager transactions;

    public FormJpa(DataSource pool, Class<?>... types) {
        this(pool, OscarMySQL5Dialect.class, types);
    }

    public static FormJpa h2(DataSource pool) {
        return new FormJpa(pool, H2Dialect.class, new Class<?>[0]);
    }

    private FormJpa(DataSource pool, Class<?> dialect, Class<?>[] types) {
        factory.setDataSource(pool);
        if (types.length > 0) factory.setManagedTypes(PersistenceManagedTypes.of(Arrays.stream(types).map(Class::getName).toArray(String[]::new)));
        else factory.setPackagesToScan("io.github.carlos_emr.carlos.form.model.nativeforms");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.dialect", dialect.getName()));
        factory.afterPropertiesSet();
        var emf = factory.getObject();
        em = SharedEntityManagerCreator.createSharedEntityManager(emf);
        transactions = new JpaTransactionManager(emf);
    }

    @Override
    public void close() {
        factory.destroy();
    }
}
