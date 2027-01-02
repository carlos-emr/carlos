/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Recipient;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.privateBilling.BcPrivateBillingStatementRepository;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcClaimNoteService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcReceiptService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcReceiptService.Outcome;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;


/**
 * "Update Invoice" of a private receipt in British Columbia, with real commits. A private bill is stored as one invoice
 * for each service and its receipt combines them, so the recipient belongs to every one of them: all are written, or none.
 *
 * <p>The class keeps the name under which the MariaDB lane of the build runs it.</p>
 */
@Tag("integration")
@Tag("billing")
@DisplayName("BC receipt update (database)")
@ContextConfiguration(inheritLocations = false, locations = "classpath:test-bc-billing-context.xml")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BillingUpdateBillingControllerIntegrationTest extends CarlosTestBase {

    private static final int PATIENT = 985571;
    private static final int OTHER_PATIENT = 985572;
    private static final String PAYEE = "111111";
    private static final String INSURER = "FAKE Insurer|1 FAKE Road|Testville|BC|V0V0V0";
    private static final String NOTE = "FAKE receipt note\nof two lines";

    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private BcPrivateBillingStatementRepository statements;
    @Autowired private BillingDao invoices;
    @Autowired private BillRecipientsDao recipients;
    @Autowired private DataSource dataSource;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    /** Reads on a connection of its own, so it sees committed rows only. */
    private JdbcTemplate observer;
    private final SecurityInfoManager access = mock(SecurityInfoManager.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private RefusingNotes notes;
    private BcReceiptService receipts;
    private final List<Integer> bills = new ArrayList<>();

    @BeforeEach
    void allowBilling() {
        observer = new JdbcTemplate(dataSource);
        var beans = applicationContext.getAutowireCapableBeanFactory();
        notes = beans.createBean(RefusingNotes.class);
        // Finished by Spring, so the transaction is the real one.
        receipts = (BcReceiptService) beans.initializeBean(
                new BcReceiptService(access, invoices, recipients, notes), "bcReceiptService");
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(access.hasPrivilege(any(), any(), any(), any(String.class))).thenReturn(true);
        when(access.hasPrivilege(any(), any(), any(), (String) isNull())).thenReturn(true);
        when(access.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
    }

    @AfterEach
    void removeCommittedFixtures() {
        for (Integer bill : bills) {
            observer.update("delete from billingnote where billingmaster_no in "
                    + "(select billingmaster_no from billingmaster where billing_no=?)", bill);
            observer.update("delete from bill_recipients where billingNo=?", bill);
            observer.update("delete from billingmaster where billing_no=?", bill);
            observer.update("delete from billing where billing_no=?", bill);
        }
    }

    @Test
    void shouldAddressEveryBillOfTheReceipt_whenTheRecipientChanges() {
        int first = bill(PATIENT);
        int second = bill(PATIENT);

        assertThat(update(first, first, second)).isEqualTo(Outcome.UPDATED);

        assertThat(recipients(first)).containsExactly(INSURER);
        assertThat(recipients(second)).containsExactly(INSURER);
        // One receipt is one entry on the statements page, not one for the insurer and one for the patient.
        assertThat(statements.findUnpaidSummaries("%")).filteredOn(row -> row.demographicNo() == PATIENT)
                .singleElement().satisfies(row -> {
                    assertThat(row.recipientName()).isEqualTo("FAKE Insurer");
                    assertThat(row.itemCount()).isEqualTo(2);
                });
        assertThat(notes(first)).containsExactly("999998|2|FAKE receipt note of two lines");
        assertThat(notes(second)).isEmpty();
        // A change of the recipient once blanked the payee (#4717).
        assertThat(payee(first)).isEqualTo(PAYEE);
        assertThat(payee(second)).isEqualTo(PAYEE);
    }

    @Test
    void shouldReplaceTheStoredRecipients_whenTheReceiptIsUpdatedAgain() {
        int first = bill(PATIENT);
        int second = bill(PATIENT);
        observer.update("insert into bill_recipients (name, address, city, province, postal, creationTime, updateTime, billingNo) "
                + "values ('FAKE Former Payer', '', '', '', '', now(), now(), ?)", second);

        assertThat(update(first, first, second)).isEqualTo(Outcome.UPDATED);
        assertThat(update(second, second, first)).isEqualTo(Outcome.UPDATED);

        assertThat(recipients(first)).containsExactly(INSURER);
        assertThat(recipients(second)).containsExactly(INSURER);
    }

    @Test
    void shouldUpdateTheBillAlone_whenTheReceiptNamesNoOther() {
        int bill = bill(PATIENT);

        assertThat(update(bill)).isEqualTo(Outcome.UPDATED);

        assertThat(recipients(bill)).containsExactly(INSURER);
    }

    @Test
    void shouldWriteNothing_whenABillBelongsToAnotherPatient() {
        int first = bill(PATIENT);
        int other = bill(OTHER_PATIENT);

        assertThat(update(first, first, other)).isEqualTo(Outcome.SEVERAL_PATIENTS);

        assertUnchanged(first, other);
    }

    @Test
    void shouldWriteNothing_whenABillDoesNotExist() {
        int first = bill(PATIENT);

        assertThat(update(first, first, 999999999)).isEqualTo(Outcome.UNKNOWN_INVOICE);

        assertUnchanged(first);
        assertThat(recipients(999999999)).isEmpty();
    }

    @Test
    void shouldWriteNothing_whenThePatientRecordIsClosedToTheUser() {
        int first = bill(PATIENT);
        int second = bill(PATIENT);
        when(access.isAllowedAccessToPatientRecord(any(), any())).thenReturn(false);

        assertThatThrownBy(() -> update(first, first, second)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_billing)");

        assertUnchanged(first, second);
    }

    @Test
    void shouldWriteNothing_whenTheNoteCannotBeSaved() {
        int first = bill(PATIENT);
        int second = bill(PATIENT);
        notes.refuse();

        assertThatThrownBy(() -> update(first, first, second)).isInstanceOf(IllegalStateException.class);

        assertUnchanged(first, second);
    }

    /** The notes, which are written last. */
    static class RefusingNotes extends BcClaimNoteService {
        private boolean refuse;

        RefusingNotes(BillingNoteDao notes, @Qualifier("billingmasterDAO") BillingmasterDAO claims) {
            super(notes, claims);
        }

        /** A method: the test holds a proxy, whose fields are not those of the service. */
        public void refuse() {
            refuse = true;
        }

        @Override
        public void addToInvoice(int invoice, String provider, String text) {
            if (refuse) throw new IllegalStateException("synthetic note failure");
            super.addToInvoice(invoice, provider, text);
        }
    }

    private void assertUnchanged(int... numbers) {
        for (int number : numbers) {
            assertThat(recipients(number)).isEmpty();
            assertThat(notes(number)).isEmpty();
            assertThat(payee(number)).isEqualTo(PAYEE);
        }
    }

    private Outcome update(int invoice, Integer... receipt) {
        return receipts.update(user, invoice, List.of(receipt),
                new Recipient("FAKE Insurer", "1 FAKE Road", "Testville", "BC", "v0v0v0"), NOTE);
    }

    /** One service line of a private receipt: an invoice of its own with one line, still owing. */
    private int bill(int patient) {
        return new TransactionTemplate(transactionManager).execute(tx -> {
            Billing bill = new Billing();
            bill.setStatus("O");
            bill.setProviderNo("999998");
            bill.setBillingtype("Pri");
            bill.setDemographicNo(patient);
            bill.setDemographicName("FAKE-PATIENT,FAKE");
            bill.setAppointmentNo(0);
            entityManager.persist(bill);
            Billingmaster line = new Billingmaster();
            line.setBillingNo(bill.getId());
            line.setBillingstatus("P");
            line.setBillAmount("42.50");
            line.setPayeeNo(PAYEE);
            entityManager.persist(line);
            bills.add(bill.getId());
            return bill.getId();
        });
    }

    private List<String> recipients(int bill) {
        return observer.query("select name, address, city, province, postal from bill_recipients where billingNo=?",
                (row, _) -> String.join("|", row.getString(1), row.getString(2), row.getString(3), row.getString(4),
                        row.getString(5)), bill);
    }

    private List<String> notes(int bill) {
        return observer.query("select n.provider_no, n.note_type, n.note from billingnote n join billingmaster m "
                + "on m.billingmaster_no=n.billingmaster_no where m.billing_no=?",
                (row, _) -> String.join("|", row.getString(1), row.getString(2), row.getString(3)), bill);
    }

    private String payee(int bill) {
        return observer.queryForObject("select payee_no from billingmaster where billing_no=?", String.class, bill);
    }
}
