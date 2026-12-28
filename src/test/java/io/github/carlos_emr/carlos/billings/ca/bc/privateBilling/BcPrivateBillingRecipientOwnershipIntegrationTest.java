/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.privateBilling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.NativeDaoTestDatabase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Runs the BC private billing statement queries against a real, test-owned H2 database to pin
 * that a statement only ever names a third-party recipient taken from the patient's own bills, and
 * that it asks for the listed provider's money, to be paid to that provider's payee.
 *
 * <p>The statement preview takes {@code recipientId} from the request. A recipient row belongs to
 * a bill ({@code bill_recipients.billingNo = billing.billing_no}) and so to that bill's patient.
 * Access is checked for the patient named in the request, so a recipient id from another
 * patient's bill must behave exactly like an id that does not exist: the statement is addressed
 * to the patient and lists no third-party line items. Only the security and demographic services,
 * the province setting and the Struts context are stand-ins; the SQL is the repository's own.</p>
 *
 * @since 2026-12-21
 */
@Tag("integration")
@Tag("billing")
@DisplayName("BC private billing statements name only the patient's own recipients and the right payee")
class BcPrivateBillingRecipientOwnershipIntegrationTest {

    private static final int PATIENT = 101;
    private static final int OTHER_PATIENT = 202;
    private static final int INTERNAL_ADJUSTMENT = 10;
    private static final String OWN_RECIPIENT = "7";
    private static final String OTHER_PATIENTS_RECIPIENT = "8";

    private Connection keeper;
    private JdbcTemplate jdbc;
    private NativeDaoTestDatabase nativeDatabase;
    private BcPrivateBillingStatementRepository repository;
    private MockedStatic<ServletActionContext> servletContext;
    private MockedStatic<CarlosProperties> properties;
    private MockHttpServletRequest request;
    private BcPrivateBillingStatement2Action action;
    private final BcPayeeAndClinicDisplayResolver payees = mock(BcPayeeAndClinicDisplayResolver.class);

    @BeforeEach
    void createOwnedDatabase() throws SQLException {
        var source = new DriverManagerDataSource("jdbc:h2:mem:bc_private_billing_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        // Closing the last connection destroys this test's database, including on failure.
        keeper = source.getConnection();
        jdbc = new JdbcTemplate(source);
        createSchema(jdbc);
        insertFakeBills(jdbc);
        nativeDatabase = new NativeDaoTestDatabase(source);
        repository = nativeDatabase.dao(BcPrivateBillingStatementRepository.class);

        request = new MockHttpServletRequest();
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        servletContext = mockStatic(ServletActionContext.class);
        servletContext.when(ServletActionContext::getRequest).thenReturn(request);
        servletContext.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
        CarlosProperties carlosProperties = mock(CarlosProperties.class);
        when(carlosProperties.getProperty("billregion", "")).thenReturn("BC");
        properties = mockStatic(CarlosProperties.class);
        properties.when(CarlosProperties::getInstance).thenReturn(carlosProperties);

        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(loggedInInfo, "_billing", "r", null)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(loggedInInfo, PATIENT)).thenReturn(true);
        DemographicManager demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(loggedInInfo, PATIENT)).thenReturn(fakePatient());

        ClinicData clinicData = mock(ClinicData.class);
        action = new BcPrivateBillingStatement2Action(
                security,
                repository,
                mock(ProviderDao.class),
                demographics,
                mock(BillingPreferencesDAO.class),
                payees) {
            @Override
            protected ClinicData createClinicData() {
                return clinicData;
            }
        };
    }

    @AfterEach
    void closeOwnedDatabase() throws SQLException {
        try {
            if (properties != null) properties.close();
        } finally {
            try {
                if (servletContext != null) servletContext.close();
            } finally {
                try {
                    if (nativeDatabase != null) nativeDatabase.close();
                } finally {
                    if (keeper != null) keeper.close();
                }
            }
        }
    }

    @Test
    void shouldAddressStatementToPatient_whenRecipientIdBelongsToAnotherPatientsBill() throws Exception {
        BcPrivateBillingPreview statement = preview(PATIENT, OTHER_PATIENTS_RECIPIENT);

        assertThat(statement.recipient()).isEqualTo(new BcPrivateBillingRecipient(
                "", "FAKE-Pat FAKE-Patient", "100 Test St", "Victoria", "BC", "V8W 1A1"));
        assertThat(statement.items()).isEmpty();
    }

    @Test
    void shouldAddressStatementToRecipient_whenRecipientIdBelongsToPatientsOwnBill() throws Exception {
        BcPrivateBillingPreview statement = preview(PATIENT, OWN_RECIPIENT);

        assertThat(statement.recipient()).isEqualTo(new BcPrivateBillingRecipient(
                "7", "FAKE Insurer A", "200 Oak St", "Vancouver", "BC", "V6B2B2"));
        assertThat(statement.items()).extracting(BcPrivateBillingLineItem::billingNo).containsExactly(5001);
        assertThat(statement.totals().balance()).isEqualByComparingTo("105.00");
    }

    @Test
    void shouldAddressStatementToListedRecipient_whenPreviewUsesRecipientIdFromStatementList() throws Exception {
        List<BcPrivateBillingSummary> listed = repository.findUnpaidSummaries("%");
        BcPrivateBillingSummary insurerA = listed.stream()
                .filter(row -> row.demographicNo() == PATIENT && "FAKE Insurer A".equals(row.recipientName()))
                .findFirst()
                .orElseThrow();

        BcPrivateBillingPreview statement = preview(PATIENT, insurerA.recipientId());

        assertThat(statement.recipient().name()).isEqualTo("FAKE Insurer A");
        assertThat(statement.items()).extracting(BcPrivateBillingLineItem::billingNo).containsExactly(5001);
    }

    @Test
    void shouldListNoLineItems_whenRecipientIdBelongsToAnotherPatientsBill() {
        assertThat(repository.findUnpaidLineItems(PATIENT, OTHER_PATIENTS_RECIPIENT, "%")).isEmpty();
        assertThat(repository.findUnpaidLineItems(OTHER_PATIENT, OTHER_PATIENTS_RECIPIENT, "%"))
                .extracting(BcPrivateBillingLineItem::billingNo)
                .containsExactly(5002);
    }

    @Test
    void shouldListOnlyPermittedPatients_whenAnotherPatientsRecordIsNotAllowed() throws Exception {
        assertThat(repository.findUnpaidSummaries("%")).extracting(BcPrivateBillingSummary::demographicNo)
                .contains(PATIENT, OTHER_PATIENT);

        assertThat(action.execute()).isEqualTo(BcPrivateBillingStatement2Action.RESULT_LIST);

        @SuppressWarnings("unchecked")
        List<BcPrivateBillingSummary> listed = (List<BcPrivateBillingSummary>) request.getAttribute("bills");
        assertThat(listed).extracting(BcPrivateBillingSummary::demographicNo).containsOnly(PATIENT);
    }

    @Test
    void shouldPrintEveryListedBill_whenSomeBillsHaveNoRecipientRowAndOneIsBlank() throws Exception {
        insertBill(jdbc, 5004, PATIENT, "FAKE-PATIENT,FAKE-PAT", "2026-12-04", 6004, "42.00");
        insertBill(jdbc, 5005, PATIENT, "FAKE-PATIENT,FAKE-PAT", "2026-12-05", 6005, "20.00");
        insertBill(jdbc, 5006, PATIENT, "FAKE-PATIENT,FAKE-PAT", "2026-12-06", 6006, "63.00");
        insertBlankRecipient(10, 5006);

        BcPrivateBillingSummary withoutRecipient = listedRow(PATIENT, "");
        assertThat(withoutRecipient.itemCount()).isEqualTo(3);
        assertThat(withoutRecipient.balance()).isEqualByComparingTo("125.00");

        BcPrivateBillingPreview statement = preview(PATIENT, withoutRecipient.recipientId());

        assertThat(statement.items()).extracting(BcPrivateBillingLineItem::billingNo)
                .containsExactly(5006, 5005, 5004);
        assertThat(statement.totals().balance()).isEqualByComparingTo("125.00");
        assertThat(statement.recipient().name()).isEqualTo("FAKE-Pat FAKE-Patient");
        assertThat(statement.recipient().address()).isEqualTo("100 Test St");
    }

    @Test
    void shouldAddressStatementToPatient_whenRequestedRecipientIsBlank() throws Exception {
        insertBill(jdbc, 5004, PATIENT, "FAKE-PATIENT,FAKE-PAT", "2026-12-04", 6004, "42.00");
        insertBill(jdbc, 5006, PATIENT, "FAKE-PATIENT,FAKE-PAT", "2026-12-06", 6006, "63.00");
        insertBlankRecipient(10, 5006);

        // A list that was opened before the clerk cleared the Bill To fields still sends this id.
        BcPrivateBillingPreview statement = preview(PATIENT, "10");

        assertThat(statement.recipient().name()).isEqualTo("FAKE-Pat FAKE-Patient");
        assertThat(statement.items()).extracting(BcPrivateBillingLineItem::billingNo).containsExactly(5006, 5004);
    }

    @Test
    void shouldCountBillOnce_whenItsRecipientIsStoredTwice() throws Exception {
        insertBill(jdbc, 5007, PATIENT, "FAKE-PATIENT,FAKE-PAT", "2026-12-07", 6007, "88.00");
        insertRecipient(jdbc, 11, "FAKE Insurer C", "600 Fir St", "Kelowna", "V1Y1A1", 5007);
        insertRecipient(jdbc, 12, "FAKE Insurer C", "600 Fir St", "Kelowna", "V1Y1A1", 5007);

        BcPrivateBillingSummary listed = listedRow(PATIENT, "FAKE Insurer C");
        assertThat(listed.itemCount()).isEqualTo(1);
        assertThat(listed.balance()).isEqualByComparingTo("88.00");

        BcPrivateBillingPreview statement = preview(PATIENT, listed.recipientId());

        assertThat(statement.items()).extracting(BcPrivateBillingLineItem::billingNo).containsExactly(5007);
        assertThat(statement.totals().balance()).isEqualByComparingTo("88.00");
    }

    @Test
    void shouldUseNewestRecipient_whenBillHasTwoDifferentOnes() throws Exception {
        insertBill(jdbc, 5007, PATIENT, "FAKE-PATIENT,FAKE-PAT", "2026-12-07", 6007, "88.00");
        insertRecipient(jdbc, 11, "FAKE Insurer A", "200 Oak St", "Vancouver", "V6B2B2", 5007);
        insertRecipient(jdbc, 12, "FAKE Insurer C", "600 Fir St", "Kelowna", "V1Y1A1", 5007);

        assertThat(repository.findUnpaidSummaries("999998"))
                .filteredOn(row -> row.demographicNo() == PATIENT)
                .extracting(BcPrivateBillingSummary::recipientName, BcPrivateBillingSummary::itemCount)
                .containsExactlyInAnyOrder(
                        tuple("FAKE Insurer A", 1), tuple("FAKE Insurer B", 1), tuple("FAKE Insurer C", 1));

        assertThat(preview(PATIENT, OWN_RECIPIENT).items())
                .extracting(BcPrivateBillingLineItem::billingNo).containsExactly(5001);
        assertThat(preview(PATIENT, "12").items())
                .extracting(BcPrivateBillingLineItem::billingNo).containsExactly(5007);
    }

    @Test
    void shouldKeepOneStatement_whenAPayersProvinceIsStoredInBothForms() throws Exception {
        insertBill(jdbc, 5008, PATIENT, "FAKE-PATIENT,FAKE-PAT", "2026-12-08", 6008, "10.00");
        insertRecipient(jdbc, 13, "FAKE Insurer A", "200 Oak St", "Vancouver", "V6B2B2", 5008);
        // Bill 5001 has the same payer with BC. The province lists of the patient's chart store CA-BC.
        jdbc.update("UPDATE bill_recipients SET province = 'CA-BC' WHERE id = 13");

        assertThat(listedRow(PATIENT, "FAKE Insurer A").itemCount()).isEqualTo(2);
        BcPrivateBillingPreview statement = preview(PATIENT, "13");
        assertThat(statement.recipient().province()).isEqualTo("BC");
        assertThat(statement.items()).extracting(BcPrivateBillingLineItem::billingNo).containsExactlyInAnyOrder(5001, 5008);
    }

    /** Money received and what the clinic adjusted itself both change what is owed, but only one is a payment. */
    @Test
    void shouldNotCallAWriteOffAPayment_whenABillIsPartlyWrittenOff() throws Exception {
        insertHistory(6001, "30.00", 1);
        insertHistory(6001, "20.00", INTERNAL_ADJUSTMENT);

        assertThat(listedRow(PATIENT, "FAKE Insurer A").balance()).isEqualByComparingTo("55.00");
        BcPrivateBillingPreview statement = preview(PATIENT, OWN_RECIPIENT);

        assertThat(statement.items()).extracting(BcPrivateBillingLineItem::received)
                .containsExactly(new BigDecimal("30.00"));
        assertThat(statement.totals().totalPayments()).isEqualByComparingTo("30.00");
        assertThat(statement.totals().balance()).isEqualByComparingTo("55.00");
        assertThat(statement.totals()).hasFieldOrPropertyWithValue("adjustments", new BigDecimal("20.00"));
    }

    @Test
    void shouldAskForMore_whenTheAdjustmentIsADebit() throws Exception {
        insertBill(jdbc, 5004, PATIENT, "FAKE-PATIENT,FAKE-PAT", "2026-12-04", 6004, "42.00");
        insertHistory(6004, "-8.00", INTERNAL_ADJUSTMENT);

        BcPrivateBillingPreview statement = preview(PATIENT, "");

        assertThat(statement.totals().totalPayments()).isEqualByComparingTo("0.00");
        assertThat(statement.totals().balance()).isEqualByComparingTo("50.00");
    }

    private void insertHistory(int billingmasterNo, String amount, int paymentType) {
        jdbc.update("INSERT INTO billing_history (billingmaster_no, amount_received, payment_type_id) VALUES (?, ?, ?)",
                billingmasterNo, amount, paymentType);
    }

    /**
     * The list was filtered to one provider, so the printed statement holds that provider's bills and payee, also when
     * another provider's bill to the same recipient is newer.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "FAKE Insurer C"})
    void shouldPrintOnlyTheListedProvidersBills_whenTheListWasFilteredToOneProvider(String recipientName)
            throws Exception {
        owedToTwoProviders(recipientName);
        BcPrivateBillingSummary listed = listedRow(PATIENT, recipientName, "V1");
        assertThat(listed.balance()).isEqualByComparingTo("15.00");

        request.setParameter("providerId", " V1 ");
        BcPrivateBillingPreview statement = preview(PATIENT, listed.recipientId());

        assertThat(statement.items()).extracting(BcPrivateBillingLineItem::billingNo).containsExactly(5010);
        assertThat(statement.totals().balance()).isEqualByComparingTo("15.00");
        assertThat(statement.payeeInfo()).isEqualTo("Dr. FAKE One");
        assertThat(request.getAttribute("providerId")).isEqualTo("V1");
    }

    /** Without a filter each payee gets a statement of its own; providers who are paid through one payee share it. */
    @ParameterizedTest
    @ValueSource(strings = {"", "%"})
    void shouldPrintOneStatementForEachPayee_whenTheListShowedEveryProvider(String providerId) throws Exception {
        owedToTwoProviders("");
        insertBill(jdbc, 5012, PATIENT, "V3", "FAKE-PATIENT,FAKE-PAT", "2026-12-12", 6012, "7.00");
        when(payees.resolvePayeeInfo(any(), eq("V3"), eq(true))).thenReturn("Dr. FAKE One");
        BcPrivateBillingSummary listed = listedRow(PATIENT, "");

        request.setParameter("providerId", providerId);
        List<BcPrivateBillingPreview> statements = previews(PATIENT, listed.recipientId());

        assertThat(statements).extracting(BcPrivateBillingPreview::payeeInfo)
                .containsExactly("Dr. FAKE One", "Dr. FAKE Two");
        assertThat(statements.get(0).items()).extracting(BcPrivateBillingLineItem::billingNo).containsExactly(5012, 5010);
        assertThat(statements.get(0).totals().balance()).isEqualByComparingTo("22.00");
        assertThat(statements.get(1).items()).extracting(BcPrivateBillingLineItem::billingNo).containsExactly(5011);
        assertThat(statements.get(1).totals().balance()).isEqualByComparingTo("60.00");
        assertThat(listed.balance()).isEqualByComparingTo("82.00");
        assertThat(request.getAttribute("providerId")).isEqualTo("%");
    }

    /** Billed to the clinic, every item is payable to the clinic, so one statement holds them all. */
    @Test
    void shouldPrintOneStatement_whenTheClinicIsThePayee() throws Exception {
        owedToTwoProviders("");
        request.setParameter("billToClinic", "true");

        BcPrivateBillingPreview statement = preview(PATIENT, "");

        assertThat(statement.items()).extracting(BcPrivateBillingLineItem::billingNo).containsExactly(5011, 5010);
        assertThat(statement.totals().balance()).isEqualByComparingTo("75.00");
        assertThat(statement.payeeInfo()).isEmpty();
        assertThat(statement.displayClinicInfo()).isTrue();
    }

    /** The older bill is owed to provider V1, the newer one to V2, each its own payee. */
    private void owedToTwoProviders(String recipientName) {
        when(payees.resolvePayeeInfo(any(), eq("V1"), eq(true))).thenReturn("Dr. FAKE One");
        when(payees.resolvePayeeInfo(any(), eq("V2"), eq(true))).thenReturn("Dr. FAKE Two");
        insertBill(jdbc, 5010, PATIENT, "V1", "FAKE-PATIENT,FAKE-PAT", "2026-12-10", 6010, "15.00");
        insertBill(jdbc, 5011, PATIENT, "V2", "FAKE-PATIENT,FAKE-PAT", "2026-12-11", 6011, "60.00");
        if (!recipientName.isEmpty()) {
            insertRecipient(jdbc, 20, recipientName, "600 Fir St", "Kelowna", "V1Y1A1", 5010);
            insertRecipient(jdbc, 21, recipientName, "600 Fir St", "Kelowna", "V1Y1A1", 5011);
        }
    }

    private BcPrivateBillingSummary listedRow(int patient, String recipientName) {
        return listedRow(patient, recipientName, "%");
    }

    private BcPrivateBillingSummary listedRow(int patient, String recipientName, String providerId) {
        List<BcPrivateBillingSummary> rows = repository.findUnpaidSummaries(providerId).stream()
                .filter(row -> row.demographicNo() == patient && recipientName.equals(row.recipientName()))
                .toList();
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    private void insertBlankRecipient(int id, int billingNo) {
        jdbc.update("INSERT INTO bill_recipients (id, name, address, city, province, postal, billingNo) "
                + "VALUES (?, '', ' ', NULL, '', '', ?)", id, billingNo);
    }

    private BcPrivateBillingPreview preview(int patient, String recipientId) throws Exception {
        List<BcPrivateBillingPreview> statements = previews(patient, recipientId);
        assertThat(statements).hasSize(1);
        return statements.get(0);
    }

    private List<BcPrivateBillingPreview> previews(int patient, String recipientId) throws Exception {
        request.setParameter("billIds",
                "[{\"demographicNumber\":" + patient + ",\"recipientId\":\"" + recipientId + "\"}]");
        assertThat(action.preview()).isEqualTo(BcPrivateBillingStatement2Action.RESULT_PREVIEW);
        @SuppressWarnings("unchecked")
        List<BcPrivateBillingPreview> statements = (List<BcPrivateBillingPreview>) request.getAttribute("patientBills");
        return statements;
    }

    private static Demographic fakePatient() {
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setFirstName("FAKE-Pat");
        patient.setLastName("FAKE-Patient");
        patient.setAddress("100 Test St");
        patient.setCity("Victoria");
        patient.setProvince("CA-BC");
        patient.setPostal("V8W 1A1");
        return patient;
    }

    /** The columns the statement queries read, with the types of the BC Flyway schema. */
    private static void createSchema(JdbcTemplate jdbc) {
        jdbc.execute("CREATE TABLE billing (billing_no INT PRIMARY KEY, demographic_no INT NOT NULL DEFAULT 0, "
                + "provider_no VARCHAR(6) NOT NULL DEFAULT '', demographic_name VARCHAR(60), billing_date DATE, "
                + "status VARCHAR(1), billingtype VARCHAR(4) DEFAULT 'MSP')");
        jdbc.execute("CREATE TABLE billingmaster (billingmaster_no INT PRIMARY KEY, billing_no INT NOT NULL DEFAULT 0, "
                + "billingstatus CHAR(1), billing_code VARCHAR(10) DEFAULT '00000', "
                + "bill_amount VARCHAR(9) DEFAULT '000000000')");
        jdbc.execute("CREATE TABLE bill_recipients (id INT PRIMARY KEY, name VARCHAR(100), address VARCHAR(100), "
                + "city VARCHAR(100), province VARCHAR(100), postal VARCHAR(6), billingNo INT NOT NULL DEFAULT 0)");
        jdbc.execute("CREATE TABLE billing_history (id INT AUTO_INCREMENT PRIMARY KEY, "
                + "billingmaster_no INT NOT NULL DEFAULT 0, amount_received VARCHAR(7) NOT NULL DEFAULT '', "
                + "payment_type_id INT DEFAULT NULL)");
        jdbc.execute("CREATE TABLE billingservice (billingservice_no INT AUTO_INCREMENT PRIMARY KEY, "
                + "service_code VARCHAR(10), description TEXT)");
    }

    /**
     * Patient 101 owes on bill 5001 (recipient 7, FAKE Insurer A) and bill 5003 (recipient 9, which
     * shares its name with patient 202's recipient 8). Patient 202 owes on bill 5002 (recipient 8).
     */
    private static void insertFakeBills(JdbcTemplate jdbc) {
        insertBill(jdbc, 5001, PATIENT, "FAKE-PATIENT,FAKE-PAT", "2026-12-01", 6001, "105.00");
        insertBill(jdbc, 5002, OTHER_PATIENT, "FAKE-OTHER,FAKE-PAT", "2026-12-02", 6002, "80.00");
        insertBill(jdbc, 5003, PATIENT, "FAKE-PATIENT,FAKE-PAT", "2026-12-03", 6003, "40.00");
        insertRecipient(jdbc, 7, "FAKE Insurer A", "200 Oak St", "Vancouver", "V6B2B2", 5001);
        insertRecipient(jdbc, 8, "FAKE Insurer B", "400 Pine St", "Burnaby", "V5H1A1", 5002);
        insertRecipient(jdbc, 9, "FAKE Insurer B", "500 Elm St", "Victoria", "V8V1A1", 5003);
    }

    private static void insertBill(JdbcTemplate jdbc, int billingNo, int patient, String patientName,
                                   String billingDate, int billingmasterNo, String amount) {
        insertBill(jdbc, billingNo, patient, "999998", patientName, billingDate, billingmasterNo, amount);
    }

    private static void insertBill(JdbcTemplate jdbc, int billingNo, int patient, String providerNo,
                                   String patientName, String billingDate, int billingmasterNo, String amount) {
        jdbc.update("INSERT INTO billing (billing_no, demographic_no, provider_no, demographic_name, billing_date, "
                        + "status, billingtype) VALUES (?, ?, ?, ?, ?, 'O', 'Pri')",
                billingNo, patient, providerNo, patientName, java.sql.Date.valueOf(billingDate));
        jdbc.update("INSERT INTO billingmaster (billingmaster_no, billing_no, billingstatus, billing_code, bill_amount) "
                + "VALUES (?, ?, 'P', '00100', ?)", billingmasterNo, billingNo, amount);
    }

    private static void insertRecipient(JdbcTemplate jdbc, int id, String name, String address, String city,
                                        String postal, int billingNo) {
        jdbc.update("INSERT INTO bill_recipients (id, name, address, city, province, postal, billingNo) "
                + "VALUES (?, ?, ?, ?, 'BC', ?, ?)", id, name, address, city, postal, billingNo);
    }
}
