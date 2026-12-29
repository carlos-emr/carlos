/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.privateBilling.BcPrivateBillingStatementRepository;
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
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Update Invoice on a BC private receipt against a real database, with real commits. A private
 * bill is one row per service line and its receipt combines them, so the receipt's recipient and
 * payee belong to every one of those rows: all of them are written, or none.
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

    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private BcPrivateBillingStatementRepository statements;
    @Autowired private DataSource dataSource;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    /** Reads on a connection of its own, so it sees committed rows only. */
    private JdbcTemplate observer;
    private final SecurityInfoManager access = mock(SecurityInfoManager.class);
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final List<Integer> bills = new ArrayList<>();

    @BeforeEach
    void allowBilling() {
        observer = new JdbcTemplate(dataSource);
        when(access.hasPrivilege(any(), any(), any(), any(String.class))).thenReturn(true);
        when(access.hasPrivilege(any(), any(), any(), (String) Mockito.isNull())).thenReturn(true);
        when(access.hasPrivilege(any(), any(), any(), anyInt())).thenReturn(true);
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
    void shouldAddressEveryBillOfTheReceipt_whenTheRecipientChanges() throws Exception {
        int first = bill(PATIENT);
        int second = bill(PATIENT);

        assertThat(update(null, first, first, second)).isEqualTo(receiptOf(first, second));

        assertThat(recipients(first)).containsExactly(INSURER);
        assertThat(recipients(second)).containsExactly(INSURER);
        // One receipt is one entry on the statements page, not one for the insurer and one for the patient.
        assertThat(statements.findUnpaidSummaries("%")).filteredOn(row -> row.demographicNo() == PATIENT)
                .singleElement().satisfies(row -> {
                    assertThat(row.recipientName()).isEqualTo("FAKE Insurer");
                    assertThat(row.itemCount()).isEqualTo(2);
                });
        assertThat(notes(first)).containsExactly("FAKE receipt note");
        assertThat(notes(second)).isEmpty();
        assertThat(payee(first)).isEqualTo(PAYEE);
        assertThat(payee(second)).isEqualTo(PAYEE);
    }

    @Test
    void shouldReplaceTheStoredRecipients_whenTheReceiptIsUpdatedAgain() throws Exception {
        int first = bill(PATIENT);
        int second = bill(PATIENT);
        observer.update("insert into bill_recipients (name, address, city, province, postal, creationTime, updateTime, billingNo) "
                + "values ('FAKE Former Payer', '', '', '', '', now(), now(), ?)", second);

        assertThat(update(null, first, first, second)).isEqualTo(receiptOf(first, second));
        assertThat(update(null, second, second, first)).isEqualTo(receiptOf(second, first));

        assertThat(recipients(first)).containsExactly(INSURER);
        assertThat(recipients(second)).containsExactly(INSURER);
    }

    @Test
    void shouldSetThePayeeOfEveryBill_whenAProviderIsSent() throws Exception {
        int first = bill(PATIENT);
        int second = bill(PATIENT);

        assertThat(update("222222", first, first, second)).isEqualTo(receiptOf(first, second));

        assertThat(payee(first)).isEqualTo("222222");
        assertThat(payee(second)).isEqualTo("222222");
    }

    @Test
    void shouldWriteNothing_whenABillBelongsToAnotherPatient() throws Exception {
        int first = bill(PATIENT);
        int other = bill(OTHER_PATIENT);

        assertThat(update("222222", first, first, other)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        assertUnchanged(first, other);
    }

    @Test
    void shouldWriteNothing_whenABillDoesNotExist() throws Exception {
        int first = bill(PATIENT);

        assertThat(update("222222", first, first, 999999999)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(404);
        assertUnchanged(first);
        assertThat(recipients(999999999)).isEmpty();
    }

    @Test
    void shouldWriteNothing_whenThePatientRecordIsClosedToTheUser() {
        int first = bill(PATIENT);
        int second = bill(PATIENT);
        when(access.isAllowedAccessToPatientRecord(any(), any())).thenReturn(false);

        assertThatThrownBy(() -> update("222222", first, first, second)).isInstanceOf(SecurityException.class);

        assertUnchanged(first, second);
    }

    @Test
    void shouldWriteNothing_whenTheNoteCannotBeSaved() {
        int first = bill(PATIENT);
        int second = bill(PATIENT);

        try (var _ = Mockito.mockConstruction(BillingNote.class, (note, _) ->
                Mockito.doThrow(new IllegalStateException("synthetic note failure"))
                        .when(note).addNoteFromBillingNo(any(), any(), any()))) {
            assertThatThrownBy(() -> update("222222", first, first, second)).isInstanceOf(IllegalStateException.class);
        }

        assertUnchanged(first, second);
    }

    /** After a save the browser opens the receipt with all its bills again. */
    private static String receiptOf(int first, int second) {
        return "redirect:/billing/CA/BC/billingView?billing_no=" + first + "&billing_no=" + second + "&receipt=yes";
    }

    private void assertUnchanged(int... numbers) {
        for (int number : numbers) {
            assertThat(recipients(number)).isEmpty();
            assertThat(notes(number)).isEmpty();
            assertThat(payee(number)).isEqualTo(PAYEE);
        }
    }

    /** Posts the receipt page's Update Invoice form. */
    private String update(String provider, int billingNo, int... receipt) throws Exception {
        var request = new MockHttpServletRequest("POST", "/billing/CA/BC/UpdateBilling");
        request.getSession().setAttribute("user", "999998");
        if (provider != null) request.setParameter("billingProvider", provider);
        try (var context = Mockito.mockStatic(CurrentRequest.class);
             var session = Mockito.mockStatic(LoggedInInfo.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(mock(LoggedInInfo.class));
            var action = newController(BillingUpdateBillingController.class);
            ReflectionTestUtils.setField(action, "securityInfoManager", access);
            action.setBillingNo(String.valueOf(billingNo));
            action.setReceiptBillingNo(java.util.Arrays.stream(receipt).mapToObj(String::valueOf).toArray(String[]::new));
            action.setRecipientName("FAKE Insurer");
            action.setRecipientAddress("1 FAKE Road");
            action.setRecipientCity("Testville");
            action.setRecipientProvince("BC");
            action.setRecipientPostal("V0V 0V0");
            action.setMessageNotes("FAKE receipt note");
            return action.execute();
        }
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
        return observer.queryForList("select n.note from billingnote n join billingmaster m "
                + "on m.billingmaster_no=n.billingmaster_no where m.billing_no=?", String.class, bill);
    }

    private String payee(int bill) {
        return observer.queryForObject("select payee_no from billingmaster where billing_no=?", String.class, bill);
    }
}
