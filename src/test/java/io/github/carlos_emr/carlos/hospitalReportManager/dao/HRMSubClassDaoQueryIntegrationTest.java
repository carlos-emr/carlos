/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMSubClass;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Runs {@code listAll} and the two sub-class mapping lookups of {@link HRMSubClassDao}, {@code findSubClassMapping}
 * and {@code findApplicableSubClassMapping}, against an isolated in-memory H2 database with the real Hibernate
 * mappings of {@link HRMSubClass} and {@link HRMCategory}. No other test calls them
 * ({@code HRMSubClassDaoIntegrationTest} persists and finds one row through the Spring context). No Spring
 * context is started; the DAO's entity manager is set by reflection, as the field is injected in production.
 * Every class name, sub-class name, mnemonic and facility id is synthetic.
 *
 * <p>Limits of this harness. Both lookups are JPQL with named parameters and no vendor syntax, so nothing here
 * depends on H2 versus MariaDB. They return the first row of an unordered result, so a test that matches more
 * than one row accepts any of them, and every test that needs one particular row makes it the only match.
 * The private facility-ignoring lookup is reached only through {@code findApplicableSubClassMapping}.
 */
@Tag("integration")
@Tag("dao")
@Tag("query")
@Tag("hrm")
@DisplayName("HRMSubClassDao mapping lookups against a real isolated database")
class HRMSubClassDaoQueryIntegrationTest {
    private Connection keeper;
    private SessionFactory factory;
    private EntityManager manager;
    private HRMSubClassDao dao;

    @BeforeEach
    void createOwnedDatabase() throws SQLException {
        var source = new DriverManagerDataSource("jdbc:h2:mem:hrm_subclass_dao_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        // Closing the last connection destroys this test's database, including when a test fails.
        keeper = source.getConnection();
        Configuration configuration = new Configuration()
                .addAnnotatedClass(HRMSubClass.class)
                .addAnnotatedClass(HRMCategory.class)
                .setProperty("hibernate.hbm2ddl.auto", "create")
                .setProperty("hibernate.show_sql", "false");
        configuration.getProperties().put("hibernate.connection.datasource", source);
        factory = configuration.buildSessionFactory();
        manager = factory.createEntityManager();
        dao = new HRMSubClassDao();
        ReflectionTestUtils.setField(dao, "entityManager", manager);
    }

    @AfterEach
    void closeOwnedDatabase() throws SQLException {
        try {
            if (manager != null) manager.close();
        } finally {
            try {
                if (factory != null) factory.close();
            } finally {
                if (keeper != null) keeper.close();
            }
        }
    }

    private void inTransaction(Runnable work) {
        manager.getTransaction().begin();
        try {
            work.run();
            manager.getTransaction().commit();
        } catch (RuntimeException failure) {
            if (manager.getTransaction().isActive()) manager.getTransaction().rollback();
            throw failure;
        }
    }

    /** A synthetic mapping row; the description names it so a test can say which row came back. */
    private void mapping(String description, String className, String subClassName, String mnemonic,
            String facility) {
        var row = new HRMSubClass();
        row.setSubClassDescription(description);
        row.setClassName(className);
        row.setSubClassName(subClassName);
        row.setSubClassMnemonic(mnemonic);
        row.setSendingFacilityId(facility);
        inTransaction(() -> manager.persist(row));
    }

    /**
     * The shared fixture. A, B and C differ only by mnemonic (C has none) for facility FAC1; D is the same
     * mnemonic as A at facility FAC2; E and F differ from A in the class and in the sub-class name; G is the
     * only row of its class and sub-class, at facility FAC3, and is what a fallback must find.
     */
    private void fixture() {
        mapping("A", "CLS1", "SUB1", "MN1", "FAC1");
        mapping("B", "CLS1", "SUB1", "MN2", "FAC1");
        mapping("C", "CLS1", "SUB1", null, "FAC1");
        mapping("D", "CLS1", "SUB1", "MN1", "FAC2");
        mapping("E", "CLS9", "SUB1", "MN1", "FAC1");
        mapping("F", "CLS1", "SUB9", "MN1", "FAC1");
        mapping("G", "CLS2", "SUB2", "MN3", "FAC3");
        manager.clear();
    }

    private static String described(HRMSubClass row) {
        return row == null ? null : row.getSubClassDescription();
    }

    @Test
    @DisplayName("should list every mapping of every class and facility, and nothing when there is none")
    void shouldListEveryMapping_withoutAnyFilter() {
        assertThat(dao.listAll()).isEmpty();

        fixture();

        // The query has no ORDER BY, so no order is promised and none is asserted.
        assertThat(dao.listAll()).extracting(HRMSubClass::getSubClassDescription)
                .containsExactlyInAnyOrder("A", "B", "C", "D", "E", "F", "G");
    }

    @Test
    @DisplayName("should find the mapping of the class, sub-class, mnemonic and facility together")
    void shouldFindTheExactMapping_whenAllFourMatch() {
        fixture();

        assertThat(described(dao.findSubClassMapping("CLS1", "SUB1", "MN1", "FAC1"))).isEqualTo("A");
        assertThat(described(dao.findSubClassMapping("CLS1", "SUB1", "MN2", "FAC1"))).isEqualTo("B");
        assertThat(described(dao.findSubClassMapping("CLS1", "SUB1", "MN1", "FAC2"))).isEqualTo("D");
        assertThat(described(dao.findSubClassMapping("CLS9", "SUB1", "MN1", "FAC1"))).isEqualTo("E");
        assertThat(described(dao.findSubClassMapping("CLS1", "SUB9", "MN1", "FAC1"))).isEqualTo("F");
    }

    @Test
    @DisplayName("should find nothing when the class, sub-class, mnemonic or facility does not match")
    void shouldFindNothing_whenOneOfTheFourDoesNotMatch() {
        fixture();

        assertThat(dao.findSubClassMapping("CLS-NONE", "SUB1", "MN1", "FAC1")).isNull();
        assertThat(dao.findSubClassMapping("CLS1", "SUB-NONE", "MN1", "FAC1")).isNull();
        assertThat(dao.findSubClassMapping("CLS1", "SUB1", "MN-NONE", "FAC1")).isNull();
        assertThat(dao.findSubClassMapping("CLS1", "SUB1", "MN1", "FAC-NONE")).isNull();
        assertThat(dao.findSubClassMapping("CLS1", "SUB1", "MN1", null)).isNull();
        // The sub-class and the mnemonic belong to different rows, so no single row matches.
        assertThat(dao.findSubClassMapping("CLS2", "SUB2", "MN1", "FAC3")).isNull();
    }

    @Test
    @DisplayName("should leave the mnemonic out of the match when none is given, and answer one row")
    void shouldMatchOnTheOtherThree_whenTheMnemonicIsNull() {
        fixture();

        // A, B and C all match class, sub-class and facility; any one of them is a valid answer.
        assertThat(described(dao.findSubClassMapping("CLS1", "SUB1", null, "FAC1"))).isIn("A", "B", "C");
        // Only G has this class and sub-class, so the answer is exact; a different facility still misses.
        assertThat(described(dao.findSubClassMapping("CLS2", "SUB2", null, "FAC3"))).isEqualTo("G");
        assertThat(dao.findSubClassMapping("CLS2", "SUB2", null, "FAC1")).isNull();
    }

    @Test
    @DisplayName("should prefer the mapping of the sending facility over the same mapping of another facility")
    void shouldPreferTheFacilityMapping_whenBothFacilitiesHaveOne() {
        fixture();

        assertThat(described(dao.findApplicableSubClassMapping("CLS1", "SUB1", "MN1", "FAC2"))).isEqualTo("D");
        assertThat(described(dao.findApplicableSubClassMapping("CLS1", "SUB1", "MN1", "FAC1"))).isEqualTo("A");
    }

    @Test
    @DisplayName("should fall back to a mapping of another facility when the sending facility has none")
    void shouldFallBackToAnyFacility_whenTheSendingFacilityHasNoMapping() {
        fixture();

        assertThat(described(dao.findApplicableSubClassMapping("CLS2", "SUB2", "MN3", "FAC-OTHER"))).isEqualTo("G");
        assertThat(described(dao.findApplicableSubClassMapping("CLS2", "SUB2", "MN3", null))).isEqualTo("G");
        assertThat(described(dao.findApplicableSubClassMapping("CLS2", "SUB2", null, "FAC-OTHER"))).isEqualTo("G");
    }

    @Test
    @DisplayName("should find nothing when the fallback finds no mapping of that class, sub-class and mnemonic")
    void shouldFindNothing_whenTheFallbackFindsNoMatchingMapping() {
        fixture();

        assertThat(dao.findApplicableSubClassMapping("CLS2", "SUB2", "MN-NONE", "FAC-OTHER")).isNull();
        assertThat(dao.findApplicableSubClassMapping("CLS2", "SUB-NONE", "MN3", "FAC-OTHER")).isNull();
        assertThat(dao.findApplicableSubClassMapping("CLS-NONE", "SUB2", "MN3", "FAC-OTHER")).isNull();
    }

    @Test
    @DisplayName("should compare the mnemonic as plain text, so a wildcard character matches nothing but itself")
    void shouldCompareTheMnemonicAsText_whenTheLookupHoldsAWildcardCharacter() {
        mapping("H", "CLS3", "SUB3", "MNX1", "FAC4");
        mapping("I", "CLS3", "SUB3", "MN%1", "FAC4");

        // "_" and "%" stand for characters in a LIKE pattern; an equality comparison takes them as themselves.
        assertThat(dao.findSubClassMapping("CLS3", "SUB3", "MN_1", "FAC4")).isNull();
        assertThat(dao.findSubClassMapping("CLS3", "SUB3", "MN%", "FAC4")).isNull();
        assertThat(dao.findApplicableSubClassMapping("CLS3", "SUB3", "MN_1", "FAC4")).isNull();
        assertThat(dao.findApplicableSubClassMapping("CLS3", "SUB3", "MN_1", "FAC-OTHER")).isNull();
        assertThat(dao.findApplicableSubClassMapping("CLS3", "SUB3", "MN%", "FAC-OTHER")).isNull();
        assertThat(described(dao.findSubClassMapping("CLS3", "SUB3", "MN%1", "FAC4"))).isEqualTo("I");
        assertThat(described(dao.findApplicableSubClassMapping("CLS3", "SUB3", "MN%1", "FAC-OTHER"))).isEqualTo("I");
    }
}
