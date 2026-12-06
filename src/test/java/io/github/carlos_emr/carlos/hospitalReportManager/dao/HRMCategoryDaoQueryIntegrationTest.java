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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import jakarta.persistence.EntityManager;
import jakarta.persistence.NonUniqueResultException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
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
 * Runs the lookups of {@link HRMCategoryDao}, {@code findById}, {@code findAll}, both
 * {@code findBySubClassNameMnemonic} overloads and {@code search}, against an isolated in-memory H2 database
 * with the real Hibernate mapping of {@link HRMCategory}. {@code HRMCategoryDaoIntegrationTest} needs the whole
 * Spring context and only persists a row. No Spring context is started here; the DAO's entity manager is set by
 * reflection, as the field is injected in production. Every category name, mnemonic and facility id is synthetic.
 *
 * <p>Limits of this harness. All five queries are JPQL with positional parameters and no vendor syntax. The
 * {@code search} method uses {@code LIKE}, which H2 compares case-sensitively and a MariaDB column with a
 * case-insensitive collation does not, so no case is pinned here. None of the queries has an {@code order by},
 * so lists are compared without regard to order.
 */
@Tag("integration")
@Tag("dao")
@Tag("query")
@Tag("hrm")
@DisplayName("HRMCategoryDao lookups against a real isolated database")
class HRMCategoryDaoQueryIntegrationTest {
    private Connection keeper;
    private SessionFactory factory;
    private EntityManager manager;
    private HRMCategoryDao dao;

    @BeforeEach
    void createOwnedDatabase() throws SQLException {
        var source = new DriverManagerDataSource("jdbc:h2:mem:hrm_category_dao_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        // Closing the last connection destroys this test's database, including when a test fails.
        keeper = source.getConnection();
        Configuration configuration = new Configuration()
                .addAnnotatedClass(HRMCategory.class)
                .setProperty("hibernate.hbm2ddl.auto", "create")
                .setProperty("hibernate.show_sql", "false");
        configuration.getProperties().put("hibernate.connection.datasource", source);
        factory = configuration.buildSessionFactory();
        manager = factory.createEntityManager();
        dao = new HRMCategoryDao();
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

    /** A synthetic category row; the name identifies it so a test can say which row came back. */
    private HRMCategory category(String name, String mnemonic, String facility) {
        var row = new HRMCategory();
        row.setCategoryName(name);
        row.setSubClassNameMnemonic(mnemonic);
        row.setSendingFacilityId(facility);
        inTransaction(() -> manager.persist(row));
        return row;
    }

    /**
     * The shared fixture. Lab and LabExtra are at facility FAC1 with mnemonics MNA and MNB. Imaging has the
     * same mnemonic MNA as Lab but is at FAC2. Notes (MND, FAC1) is the only row of its mnemonic. Zeta has a
     * name that does not start with "Lab" but a mnemonic, LabMN, that does. ALab holds "Lab" only inside its
     * name. NoMnemonic has neither a mnemonic nor a facility.
     */
    private void fixture() {
        category("Lab", "MNA", "FAC1");
        category("LabExtra", "MNB", "FAC1");
        category("Imaging", "MNA", "FAC2");
        category("Notes", "MND", "FAC1");
        category("Zeta", "LabMN", "FAC1");
        category("ALab", "MNZ", "FAC3");
        category("NoMnemonic", null, null);
        manager.clear();
    }

    private static List<String> names(List<HRMCategory> rows) {
        return rows.stream().map(HRMCategory::getCategoryName).toList();
    }

    @Test
    @DisplayName("should find the row of the id and nothing for an unknown id")
    void shouldFindTheRowOfTheId_whenTheIdExists() {
        HRMCategory notes = category("Notes", "MND", "FAC1");
        HRMCategory lab = category("Lab", "MNA", "FAC1");
        manager.clear();

        assertThat(names(dao.findById(notes.getId()))).containsExactly("Notes");
        assertThat(names(dao.findById(lab.getId()))).containsExactly("Lab");
        assertThat(dao.findById(notes.getId() + lab.getId() + 1000)).isEmpty();
    }

    @Test
    @DisplayName("should list every row, also one without a mnemonic or a facility, and nothing for an empty table")
    void shouldListEveryRow_whenTheTableHasRows() {
        assertThat(dao.findAll()).isEmpty();

        fixture();

        assertThat(names(dao.findAll()))
                .containsExactlyInAnyOrder("Lab", "LabExtra", "Imaging", "Notes", "Zeta", "ALab", "NoMnemonic");
    }

    @Test
    @DisplayName("should find the row of the facility and mnemonic together")
    void shouldFindTheRow_whenTheFacilityAndMnemonicBothMatch() {
        fixture();

        assertThat(dao.findBySubClassNameMnemonic("FAC1", "MNA").getCategoryName()).isEqualTo("Lab");
        assertThat(dao.findBySubClassNameMnemonic("FAC2", "MNA").getCategoryName()).isEqualTo("Imaging");
        assertThat(dao.findBySubClassNameMnemonic("FAC1", "MNB").getCategoryName()).isEqualTo("LabExtra");
        assertThat(dao.findBySubClassNameMnemonic("FAC1", "MND").getCategoryName()).isEqualTo("Notes");
    }

    @Test
    @DisplayName("should find nothing when the facility or the mnemonic does not match, or either is null")
    void shouldFindNothing_whenTheFacilityOrTheMnemonicDoesNotMatch() {
        fixture();

        assertThat(dao.findBySubClassNameMnemonic("FAC2", "MND")).isNull();
        assertThat(dao.findBySubClassNameMnemonic("FAC-NONE", "MNA")).isNull();
        assertThat(dao.findBySubClassNameMnemonic("FAC1", "MN-NONE")).isNull();
        assertThat(dao.findBySubClassNameMnemonic(null, "MNA")).isNull();
        assertThat(dao.findBySubClassNameMnemonic("FAC1", null)).isNull();
    }

    @Test
    @DisplayName("should find the only row of a mnemonic, and nothing for an unknown one")
    void shouldFindTheOnlyRow_whenTheMnemonicIsGivenAlone() {
        fixture();

        assertThat(dao.findBySubClassNameMnemonic("MND").getCategoryName()).isEqualTo("Notes");
        assertThat(dao.findBySubClassNameMnemonic("MNB").getCategoryName()).isEqualTo("LabExtra");
        assertThat(dao.findBySubClassNameMnemonic("MN-NONE")).isNull();
        assertThat(dao.findBySubClassNameMnemonic((String) null)).isNull();
    }

    @Test
    @DisplayName("should refuse a mnemonic held by rows of two facilities, as the lookup does today")
    void shouldRefuse_whenTheMnemonicAloneIsHeldByTwoFacilities() {
        fixture();

        // Current behaviour: the lookup asks for a single result and the exception is not caught.
        assertThatThrownBy(() -> dao.findBySubClassNameMnemonic("MNA")).isInstanceOf(NonUniqueResultException.class);
    }

    @Test
    @DisplayName("should search by the start of the name or of the mnemonic, not by text inside either")
    void shouldSearchByPrefix_whenTheTextStartsTheNameOrTheMnemonic() {
        fixture();

        // "Lab": Lab and LabExtra by name, Zeta by mnemonic; ALab only holds it inside its name.
        assertThat(names(dao.search("Lab"))).containsExactlyInAnyOrder("Lab", "LabExtra", "Zeta");
        // "MN": the mnemonics MNA, MNB, MND and MNZ start with it; LabMN only holds it at its end.
        assertThat(names(dao.search("MN"))).containsExactlyInAnyOrder("Lab", "LabExtra", "Imaging", "Notes", "ALab");
        assertThat(names(dao.search("MNA"))).containsExactlyInAnyOrder("Lab", "Imaging");
    }

    @Test
    @DisplayName("should search a whole name, and answer nothing for text that starts none")
    void shouldSearchTheWholeName_whenTheTextIsTheName() {
        fixture();

        assertThat(names(dao.search("Notes"))).containsExactly("Notes");
        assertThat(names(dao.search("Nothing"))).isEmpty();
    }

    @Test
    @DisplayName("should list every row that has a name or a mnemonic when the search text is empty")
    void shouldListEveryRowWithAName_whenTheSearchTextIsEmpty() {
        fixture();

        // An empty text is the pattern "%", which matches every non-null name; the row without a mnemonic has one.
        assertThat(names(dao.search("")))
                .containsExactlyInAnyOrder("Lab", "LabExtra", "Imaging", "Notes", "Zeta", "ALab", "NoMnemonic");
    }
}
