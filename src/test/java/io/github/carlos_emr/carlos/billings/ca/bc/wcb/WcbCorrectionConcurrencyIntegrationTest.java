/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.sql.Date;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.WcbDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Wcb;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Verifies end-to-end optimistic concurrency protection for WorkSafeBC claim corrections against H2,
 * including parity between {@link WcbCorrectionLoader} native SQL rows and locked JPA entities.
 *
 * @since 2026-12-31
 */
@DisplayName("WCB correction concurrency")
@Tag("integration")
@Tag("billing")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class WcbCorrectionConcurrencyIntegrationTest extends CarlosTestBase {

    @Autowired
    private BillingBCDao billingDao;

    @Autowired
    @Qualifier("billingmasterDAO")
    private BillingmasterDAO billingmasterDao;

    @Autowired
    private WcbDao wcbDao;

    @Autowired
    private ProviderDao providerDao;

    @Autowired
    private TeleplanC12Dao teleplanC12Dao;

    @Autowired
    private PlatformTransactionManager transactions;

    @PersistenceContext
    private EntityManager entityManager;

    private TransactionTemplate tx;
    private WcbCorrectionLoader loader;
    private WcbCorrectionService service;
    private DemographicManager patients;
    private LoggedInInfo user;

    private Integer demographicId;
    private Integer invoiceId;
    private Integer reportId;
    private Integer claimId;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactions);
        patients = mock(DemographicManager.class);
        loader = new WcbCorrectionLoader(billingmasterDao, providerDao, billingDao, teleplanC12Dao);
        ProxyFactory proxy = new ProxyFactory(new WcbCorrectionService(billingDao, wcbDao, patients, billingmasterDao));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        service = (WcbCorrectionService) proxy.getProxy();

        Provider provider = new Provider();
        provider.setProviderNo("999998");
        user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
    }

    @AfterEach
    void deleteSeededRows() {
        tx.executeWithoutResult(status -> {
            if (claimId != null) {
                entityManager.createQuery("DELETE FROM BillingHistory h WHERE h.billingMasterNo = :claimId")
                        .setParameter("claimId", claimId).executeUpdate();
                Billingmaster claim = entityManager.find(Billingmaster.class, claimId);
                if (claim != null) {
                    entityManager.remove(claim);
                }
            }
            if (reportId != null) {
                Wcb report = entityManager.find(Wcb.class, reportId);
                if (report != null) {
                    entityManager.remove(report);
                }
            }
            if (invoiceId != null) {
                Billing invoice = entityManager.find(Billing.class, invoiceId);
                if (invoice != null) {
                    entityManager.remove(invoice);
                }
            }
            if (demographicId != null) {
                Demographic demo = entityManager.find(Demographic.class, demographicId);
                if (demo != null) {
                    entityManager.remove(demo);
                }
            }
        });
    }

    private void seedClaim(Integer initialDuration) {
        Demographic seededPatient = tx.execute(status -> {
            Demographic demo = new Demographic();
            demo.setFirstName("FAKE-Worker");
            demo.setLastName("FAKE-Claim");
            demo.setPrefName("");
            demo.setHcType("BC");
            demo.setHin("9000000042");
            demo.setPatientStatus("AC");
            demo.setProviderNo("999998");
            demo.setYearOfBirth("1985");
            demo.setMonthOfBirth("05");
            demo.setDateOfBirth("10");
            demo.setSex("M");
            demo.setAddress("1 FAKE Way");
            demo.setCity("Vancouver");
            demo.setProvince("BC");
            demo.setPostal("V6B1A1");
            demo.setPhone2("604-555-0199");
            entityManager.persist(demo);
            demographicId = demo.getDemographicNo();

            Billing invoice = new Billing();
            invoice.setDemographicNo(demographicId);
            invoice.setProviderNo("999998");
            invoice.setProviderOhipNo("91234");
            invoice.setBillingtype("WCB");
            invoice.setStatus("O");
            invoice.setBillingDate(Date.valueOf("2026-01-03"));
            entityManager.persist(invoice);
            invoiceId = invoice.getId();

            Wcb report = new Wcb();
            report.setBillingNo(invoiceId);
            report.setDemographicNo(demographicId);
            report.setProviderNo("999998");
            report.setStatus("O");
            report.setReportType("F");
            report.setBillAmount("40.00");
            report.setfName("FAKE-Worker");
            report.setlName("FAKE-Claim");
            report.setmName("A");
            report.setGender("M");
            report.setDob(Date.valueOf("1985-05-10"));
            report.setDoi(Date.valueOf("2026-01-02"));
            report.setServiceDate(Date.valueOf("2026-01-03"));
            report.setWorkDate(Date.valueOf("2026-01-03"));
            report.setEstimateDate(Date.valueOf("2026-01-10"));
            report.setEmpName("FAKE Employer");
            report.setEmpArea("604");
            report.setEmpPhone("5550101");
            report.setWcbNo("123456");
            report.setOpAddress("1 FAKE Road");
            report.setOpCity("Vancouver");
            report.setrPhysician("Y");
            report.setDuration(initialDuration);
            report.setfTreatment("FAKE Clinic");
            report.setProblem("FAKE Prior");
            report.setDiagnosis("FAKE Initial");
            report.setIcd9("724");
            report.setBp("020");
            report.setSide("L");
            report.setNoi("012");
            report.setWork("N");
            report.setClinicInfo("FAKE Info");
            report.setCapability("Y");
            report.setCapReason("FAKE None");
            report.setEstimate("0");
            report.setRehab("N");
            report.setToFollow("N");
            report.setWcbAdbvisor("N");
            report.setFeeItem("19950");
            report.setExtraFeeItem("19937");
            report.setServiceLocation("A");
            report.setPayeeNo("81234");
            report.setPracNo("91234");
            report.setFormNeeded(1);
            entityManager.persist(report);
            reportId = report.getId();

            Billingmaster claim = new Billingmaster();
            claim.setBillingNo(invoiceId);
            claim.setDemographicNo(demographicId);
            claim.setWcbId(reportId);
            claim.setBillingstatus("O");
            claim.setBillingCode("19950");
            claim.setBillingUnit("1");
            claim.setBillAmount("40.00");
            claim.setServiceDate("20260103");
            claim.setServiceLocation("A");
            claim.setDxCode1("724");
            claim.setPayeeNo("81234");
            claim.setPractitionerNo("91234");
            claim.setPaymentMethod(0);
            entityManager.persist(claim);
            claimId = claim.getBillingmasterNo();

            return demo;
        });
        when(patients.getDemographic(any(), eq(Integer.toString(demographicId)))).thenReturn(seededPatient);
    }

    private WcbCorrectionForm form(String version, String billingUnit, String diagnosis, Integer duration) {
        return new WcbCorrectionForm(
                Integer.toString(claimId),
                Integer.toString(invoiceId),
                Integer.toString(reportId),
                version,
                "O",
                null,
                null,
                billingUnit,
                "",
                "A",
                "F",
                "Q",
                "FAKE Employer",
                "604",
                "5550101",
                "123456",
                "1 FAKE Road",
                "Vancouver",
                duration == null ? "N" : "Y",
                duration,
                "FAKE Clinic",
                "FAKE Prior",
                "2026-01-03",
                diagnosis,
                "724",
                "020",
                "L",
                "012",
                "N",
                "2026-01-03",
                "2026-01-02",
                "FAKE Info",
                "Y",
                "FAKE None",
                "0",
                "2026-01-10",
                "N",
                null,
                "N",
                "N",
                "19950",
                "19937");
    }

    @Test
    void shouldRejectSecondCorrection_whenFirstSaveAlreadyCommitted() {
        seedClaim(1);
        WcbCorrectionViewModel opened = loader.find(claimId).orElseThrow();
        String firstVersion = opened.correctionVersion();
        tx.executeWithoutResult(status -> {
            Billingmaster claim = entityManager.find(Billingmaster.class, claimId);
            Wcb report = entityManager.find(Wcb.class, reportId);
            assertThat(firstVersion).isEqualTo(LegacyBillingCorrectionVersion.bcWcbCorrection(claim, reportId, report));
        });

        service.save(form(firstVersion, "2", "FAKE first diagnosis", 1), false, user);

        assertThatThrownBy(() -> service.save(form(firstVersion, "3", "FAKE stale overwrite", 1), false, user))
                .isInstanceOf(WcbCorrectionService.ReportChangedException.class);

        tx.executeWithoutResult(status -> {
            Wcb storedReport = entityManager.find(Wcb.class, reportId);
            Billingmaster storedClaim = entityManager.find(Billingmaster.class, claimId);
            assertThat(storedReport.getDiagnosis()).isEqualTo("FAKE first diagnosis");
            assertThat(storedClaim.getBillingUnit()).isEqualTo("2");
        });
    }

    @Test
    void shouldMatchLoaderAndEntityVersion_whenDurationColumnIsNull() {
        seedClaim(null);
        WcbCorrectionViewModel opened = loader.find(claimId).orElseThrow();

        tx.executeWithoutResult(status -> {
            Billingmaster claim = entityManager.find(Billingmaster.class, claimId);
            Wcb report = entityManager.find(Wcb.class, reportId);
            assertThat(opened.correctionVersion())
                    .isEqualTo(LegacyBillingCorrectionVersion.bcWcbCorrection(claim, reportId, report));
        });

        service.save(form(opened.correctionVersion(), "2", "FAKE saved with null duration", null), false, user);

        tx.executeWithoutResult(status -> assertThat(entityManager.find(Wcb.class, reportId).getDiagnosis())
                .isEqualTo("FAKE saved with null duration"));
    }
}
