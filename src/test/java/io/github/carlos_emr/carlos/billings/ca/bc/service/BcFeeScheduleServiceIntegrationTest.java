/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.time.LocalDate;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import io.github.carlos_emr.carlos.commn.model.SecObjectName;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeScheduleService.PublishedFee;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDaoImpl;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import jakarta.persistence.EntityManagerFactory;

/**
 * The fee schedule as it is stored.
 *
 * @since 2026-12-31
 */
@DisplayName("The stored fee schedule of British Columbia")
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes = BcFeeScheduleServiceIntegrationTest.Config.class)
@Tag("integration")
@Tag("billing")
class BcFeeScheduleServiceIntegrationTest {

    private static final LocalDate TODAY = LocalDate.now();

    @Autowired private BcFeeScheduleService schedule;
    @Autowired private RefusingFees fees;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void startWithoutCodes() {
        fees.refuse(null);
        jdbc.update("DELETE FROM billingservice");
        jdbc.update("DELETE FROM secObjectName");
        // Whoever changes the schedule locks this row first.
        jdbc.update("INSERT INTO secObjectName (objectName) VALUES ('_admin.billing')");
    }

    private int store(String code, String price, LocalDate from, String region) {
        String quote = jdbc.execute((Connection connection) -> connection.getMetaData().getIdentifierQuoteString());
        jdbc.update("INSERT INTO billingservice (service_code, description, " + quote + "value" + quote
                + ", billingservice_date, termination_date,"
                + " region, gstFlag, sliFlag) VALUES (?, 'FAKE service', ?, ?, '9999-12-31', ?, false, false)",
                code, price, from, region);
        return jdbc.queryForObject("SELECT MAX(billingservice_no) FROM billingservice", Integer.class);
    }

    /** Each row as code, price, first day, last day and description. */
    private List<String> stored() {
        return jdbc.query("SELECT * FROM billingservice ORDER BY billingservice_no", (row, _) -> String.join(" ",
                row.getString("service_code"), row.getString("value"), row.getString("billingservice_date"),
                row.getString("termination_date"), row.getString("description")));
    }

    private static List<String> codes(List<BillingService> fees) {
        return fees.stream().map(fee -> fee.getServiceCode() + " " + fee.getValue()).toList();
    }

    @Test
    void shouldListEachCodeOnce_withTheFeeOfToday() {
        store("00100", "10.00", TODAY.minusYears(2), "BC");
        store("00100", "20.00", TODAY, "BC");
        store("00100", "30.00", TODAY.plusDays(1), "BC");
        store("00101", "40.00", TODAY, "BC");
        store("00102", "50.00", TODAY, "ON");
        store("10010", "60.00", TODAY, "BC");

        assertThat(codes(schedule.codesBeginningWith("001", false))).containsExactly("00100 20.00", "00101 40.00");
        assertThat(codes(schedule.codesBeginningWith("001", true))).containsExactly("00101 40.00", "00100 20.00");
    }

    @Test
    void shouldAddACodeWithoutEnd_fromTodayOn() {
        assertThat(schedule.add("AFAKE", "FAKE private code", "12.34")).isTrue();

        assertThat(stored()).containsExactly("AFAKE 12.34 " + TODAY + " 9999-12-31 FAKE private code");
        assertThat(jdbc.queryForObject("SELECT region FROM billingservice", String.class)).isEqualTo("BC");
    }

    @Test
    void shouldAddNothing_whenTheCodeIsInUse() {
        store("AFAKE", "10.00", TODAY, "BC");

        assertThat(schedule.add("AFAKE", "FAKE other", "12.34")).isFalse();

        assertThat(stored()).hasSize(1);
    }

    /** "A1" is free although "A10" exists, and the page of "A1" must not offer the price of "A10" for a change. */
    @Test
    void shouldTellACode_fromTheCodesThatBeginWithIt() {
        store("AFAKE10", "10.00", TODAY, "BC");
        store("AFAKE1", "99.00", TODAY, "ON");

        assertThat(schedule.add("AFAKE1", "FAKE service", "12.34")).isTrue();

        assertThat(codes(schedule.feesOf("AFAKE1"))).containsExactly("AFAKE1 12.34");
    }

    @Test
    void shouldAddNothing_whenTheCodeHasAFeeThatBeginsLater() {
        store("AFAKE", "10.00", TODAY.plusDays(1), "BC");

        assertThat(schedule.add("AFAKE", "FAKE other", "12.34")).isFalse();

        assertThat(stored()).hasSize(1);
    }

    private static PublishedFee published(String code, String price) {
        return new PublishedFee(code, "FAKE text of MSP", price);
    }

    @Test
    void shouldAddNewCodesAndAFurtherFeeForKnownOnes_whenMspHasPublishedThem() {
        store("00100", "10.00", LocalDate.of(2024, 1, 1), "BC");
        store("00100", "20.00", LocalDate.of(2025, 1, 1), "BC");

        assertThat(schedule.takeOver(List.of(published("00100", "31.50"), published("99999", "12.00")))).isOne();

        assertThat(stored()).containsExactly("00100 10.00 2024-01-01 9999-12-31 FAKE service",
                "00100 20.00 2025-01-01 9999-12-31 FAKE service",
                "00100 31.50 " + TODAY + " 9999-12-31 FAKE service",
                "99999 12.00 " + TODAY + " 9999-12-31 FAKE text of MSP");
        assertThat(codes(schedule.codesBeginningWith("001", false))).containsExactly("00100 31.50");
    }

    /** Two administrators, or a reload of the answer: a code has one fee for each day on which one begins. */
    @Test
    void shouldChangeTheFeeOfToday_whenAListIsTakenOverAgain() {
        store("00100", "10.00", LocalDate.of(2024, 1, 1), "BC");

        assertThat(schedule.takeOver(List.of(published("00100", "31.50"), published("99999", "12.00")))).isOne();
        assertThat(schedule.takeOver(List.of(published("00100", "31.50"), published("99999", "12.00")))).isZero();
        assertThat(schedule.takeOver(List.of(published("00100", "32.00")))).isZero();

        assertThat(stored()).containsExactly("00100 10.00 2024-01-01 9999-12-31 FAKE service",
                "00100 32.00 " + TODAY + " 9999-12-31 FAKE service",
                "99999 12.00 " + TODAY + " 9999-12-31 FAKE text of MSP");
    }

    @Test
    void shouldKeepTheLastPrice_whenAListNamesACodeTwice() {
        assertThat(schedule.takeOver(List.of(published("99999", "12.00"), published("99999", "13.00")))).isOne();

        assertThat(stored()).containsExactly("99999 13.00 " + TODAY + " 9999-12-31 FAKE text of MSP");
    }

    @Test
    void shouldLeaveTheFeesOfAnotherProvince_whenAListIsTakenOver() {
        store("99999", "7.00", TODAY, "ON");

        assertThat(schedule.takeOver(List.of(published("99999", "12.00")))).isOne();

        assertThat(stored()).hasSize(2).first().asString().startsWith("99999 7.00 ");
    }

    @Test
    void shouldAddAFeeFromToday_whenTheOnlyFeeOfTheCodeBeginsLater() {
        store("00100", "40.00", TODAY.plusDays(1), "BC");

        assertThat(schedule.takeOver(List.of(published("00100", "31.50")))).isZero();

        assertThat(stored()).hasSize(2).contains("00100 31.50 " + TODAY + " 9999-12-31 FAKE service");
    }

    @Test
    void shouldTakeOverNothing_whenOneOfTheFeesCannotBeStored() {
        store("00100", "10.00", LocalDate.of(2024, 1, 1), "BC");
        fees.refuse("99999");

        var list = List.of(published("00100", "31.50"), published("00200", "1.00"), published("99999", "12.00"));
        assertThatThrownBy(() -> schedule.takeOver(list)).hasMessage("FAKE failure");

        assertThat(stored()).containsExactly("00100 10.00 2024-01-01 9999-12-31 FAKE service");
    }

    @Test
    void shouldChangeOneFeeOnly_whenTheCodeHasSeveral() {
        store("00100", "10.00", LocalDate.of(2024, 1, 1), "BC");
        int id = store("00100", "20.00", LocalDate.of(2025, 1, 1), "BC");

        assertThat(schedule.change(id, "25.00", ConversionUtils.fromDateString("2025-02-01"),
                ConversionUtils.fromDateString("2026-03-31"))).get().extracting(BillingService::getValue).isEqualTo("25.00");

        assertThat(stored()).containsExactly("00100 10.00 2024-01-01 9999-12-31 FAKE service",
                "00100 25.00 2025-02-01 2026-03-31 FAKE service");
        assertThat(codes(schedule.feesOf("00100"))).containsExactly("00100 10.00", "00100 25.00");
    }

    @Test
    void shouldAnswerNothing_forAFeeThatIsGone() {
        int id = store("00100", "10.00", TODAY, "BC");

        schedule.remove(id);
        schedule.remove(id);

        assertThat(stored()).isEmpty();
        assertThat(schedule.find(id)).isEmpty();
        assertThat(schedule.change(id, "1.00", null, null)).isEmpty();
    }

    /** Fails when it has to store one code. */
    static class RefusingFees extends BillingServiceDaoImpl {
        private volatile String refused;

        public void refuse(String code) {
            refused = code;
        }

        @Override
        public void persist(AbstractModel<?> fee) {
            if (((BillingService) fee).getServiceCode().equals(refused)) {
                throw new IllegalStateException("FAKE failure");
            }
            super.persist(fee);
        }
    }

    @Configuration
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config {
        @Bean(destroyMethod = "close")
        IsolatedJpaTestDatabase database() throws Exception {
            return new IsolatedJpaTestDatabase("bc_fee_schedule");
        }

        @Bean
        DataSource dataSource(IsolatedJpaTestDatabase database) {
            return database.dataSource();
        }

        @Bean
        JdbcTemplate jdbc(DataSource dataSource) {
            return new JdbcTemplate(dataSource);
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource, IsolatedJpaTestDatabase database) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setManagedTypes(PersistenceManagedTypes.of(BillingService.class.getName(), SecObjectName.class.getName()));
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setJpaPropertyMap(database.jpaProperties());
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        RefusingFees fees() {
            return new RefusingFees();
        }

        @Bean
        BcFeeScheduleService schedule(RefusingFees fees) {
            return new BcFeeScheduleService(fees);
        }
    }
}
