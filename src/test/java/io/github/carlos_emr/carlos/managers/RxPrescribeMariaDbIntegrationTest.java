/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.managers;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails;
import io.github.carlos_emr.carlos.commn.dao.*;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.Favorite;
import io.github.carlos_emr.carlos.commn.model.Favorites;
import io.github.carlos_emr.carlos.commn.model.FormBPMH;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prescription;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxProviderData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.providers.data.ProSignatureData;
import io.github.carlos_emr.carlos.webserv.rest.RxWebService;
import io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl;
import io.github.carlos_emr.carlos.webserv.rest.conversion.PrescriptionConverterImpl;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageImpl;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.springframework.test.util.AopTestUtils;
import jakarta.persistence.*;
import java.lang.reflect.*;
import java.sql.*;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.MockedStatic;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.orm.jpa.*;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

/** Actual Rx transaction, medication/header DAOs and physical commit outcomes; text rendering is isolated. */
@ExtendWith(SpringExtension.class)
@ContextConfiguration(classes=RxPrescribeMariaDbIntegrationTest.Config.class)
@Tag("integration") @Tag("mariadb-native")
@EnabledIfEnvironmentVariable(named="CARLOS_TEST_MARIADB_DAO",matches="true")
class RxPrescribeMariaDbIntegrationTest {
    @Autowired CommitFaultDataSource dataSource;
    @Autowired EntityManagerFactory factory;
    @Autowired PlatformTransactionManager transactions;
    private DrugDaoImpl drugs;
    private PrescriptionDaoImpl headers;
    private RxManager manager;
    private LoggedInInfo actor;
    private JdbcTemplate jdbc;
    private MockedStatic<LogAction> audit;
    @BeforeEach void setup() {
        dataSource.mode.set(0);
        jdbc = new JdbcTemplate(dataSource);
        jdbc.update("DELETE FROM drugReason");
        jdbc.update("DELETE FROM partial_date");
        jdbc.update("DELETE FROM drugs");
        jdbc.update("DELETE FROM prescription");
        var em=SharedEntityManagerCreator.createSharedEntityManager(factory);drugs=spy(new DrugDaoImpl());headers=new PrescriptionDaoImpl();
        ReflectionTestUtils.setField(drugs,"entityManager",em);ReflectionTestUtils.setField(headers,"entityManager",em);
        var target=new RxManagerImpl();target.drugDao=drugs;target.securityInfoManager=mock(SecurityInfoManager.class);
        when(target.securityInfoManager.hasPrivilege(any(),eq("_rx"),eq("w"),eq(42))).thenReturn(true);
        // Bypass only legacy prescription text rendering; the actual header DAO joins the same transaction.
        target.prescriptionManager=mock(PrescriptionManager.class);
        when(target.prescriptionManager.createNewPrescription(any(),anyList(),eq(42))).thenAnswer(call -> {
            var row=new Prescription();row.setDemographicId(42);row.setProviderNo("FAKE");row.setDatePrescribed(new Date());List<Drug> prescribed = call.getArgument(1);
            row.setTextView(prescribed.stream().map(Drug::getFullOutLine).collect(java.util.stream.Collectors.joining("\n")));
            headers.persist(row);return row;
        });
        var proxy=new ProxyFactory(target);proxy.addAdvice(new TransactionInterceptor(transactions,new AnnotationTransactionAttributeSource()));
        manager=(RxManager)proxy.getProxy();actor=mock(LoggedInInfo.class);when(actor.getLoggedInProviderNo()).thenReturn("FAKE");audit=mockStatic(LogAction.class);
    }
    @AfterEach void closeAudit() {dataSource.mode.set(0);if(audit!=null)audit.close();}
    private static Drug drug(String name) {
        var row=new Drug();row.setDemographicId(42);row.setProviderNo("FAKE");row.setGenericName(name);row.setBrandName("Synthetic");
        row.setPosition(1);row.setSpecial("Synthetic dose");row.setRxDate(new Date(1_000_000_000_000L));row.setEndDate(new Date(1_100_000_000_000L));return row;
    }
    private int count(String table) { // Table choice is fixed by these tests, not supplied by a request.
        return jdbc.queryForObject(switch(table){case "drugs" -> "SELECT COUNT(*) FROM drugs";case "prescription" -> "SELECT COUNT(*) FROM prescription";default -> throw new IllegalArgumentException();},Integer.class);
    }
    @Test
    void shouldKeepOneReplacement_whenTwoTransactionsArchiveTheSameMedication() throws Exception {
        Drug source = drug("original");
        new TransactionTemplate(transactions).executeWithoutResult(status -> drugs.addNewDrug(source));
        var inserted = new java.util.concurrent.CountDownLatch(2);
        java.util.concurrent.Callable<Boolean> toggle = () -> {
            try (var threadAudit = mockStatic(LogAction.class)) {
                return new TransactionTemplate(transactions).execute(status -> {
                    assertThat(drugs.addNewDrug(drug("replacement"))).isTrue();
                    inserted.countDown();
                    try {
                        assertThat(inserted.await(15, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(interrupted);
                    }
                    boolean archived = manager.archiveDrug(actor, source.getId(), 42, Drug.REPRESCRIBED);
                    if (!archived) status.setRollbackOnly();
                    return archived;
                });
            } catch (RxSourceVersionValidator.Conflict stale) {
                // A concurrent snapshot conflict unwinds the entire transaction, including the replacement.
                return false;
            }
        };
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = executor.submit(toggle);
            var second = executor.submit(toggle);
            assertThat(List.of(first.get(30, java.util.concurrent.TimeUnit.SECONDS), second.get(30, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
        assertThat(jdbc.queryForList("SELECT GN FROM drugs WHERE archived=0", String.class)).containsExactly("replacement");
        assertThat(jdbc.queryForList("SELECT drugid FROM drugs WHERE archived=1", Integer.class)).containsExactly(source.getId());
        assertThat(count("drugs")).isEqualTo(2);
    }

    @Test void shouldCommitPrescriptionAndDrugs_whenNativeWritesSucceed() {
        var result=manager.prescribe(actor,List.of(drug("first"),drug("last")),42);
        assertThat(result.drugs).hasSize(2);assertThat(count("prescription")).isEqualTo(1);assertThat(count("drugs")).isEqualTo(2);
        assertThat(jdbc.queryForList("SELECT script_no FROM drugs",Integer.class)).containsOnly(result.prescription.getId());
    }
    @Test void shouldRollbackHeaderEarlierDrugsAndArchive_whenALaterNativeWriteFails() {
        Drug source = drugWithVersionDetails();
        int original=source.getId();
        doAnswer(call -> {Drug row=call.getArgument(0);return "late".equals(row.getGenericName())?false:call.callRealMethod();}).when(drugs).addNewDrug(any());
        assertThatThrownBy(() -> manager.prescribe(actor,List.of(source,drug("late")),42)).isInstanceOf(PrescriptionWriteException.class);
        assertThat(count("prescription")).isZero();assertThat(count("drugs")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT archived FROM drugs WHERE drugid=?",Boolean.class,original)).isFalse();
        assertThat(jdbc.queryForList("SELECT drugId FROM drugReason", Integer.class)).containsExactly(original);
        assertThat(jdbc.queryForList("SELECT table_id FROM partial_date", Integer.class)).containsExactly(original, original);
    }

    @Test void shouldRetainRecordedPrecision_whenOnlyTimeOfDayDiffers() {
        assertReplacementPrecision(false, false);
    }

    @Test void shouldDropOnlyStartPrecision_whenStartDayChanges() {
        assertReplacementPrecision(true, false);
    }

    @Test void shouldDropOnlyWrittenPrecision_whenWrittenDayChanges() {
        assertReplacementPrecision(false, true);
    }

    private void assertReplacementPrecision(boolean changeStart, boolean changeWritten) {
        Drug original = drugWithVersionDetails();
        int originalId = original.getId();
        var storedStart = jdbc.queryForObject("SELECT rx_date FROM drugs WHERE drugid=?", java.sql.Date.class, originalId);
        var storedWritten = jdbc.queryForObject("SELECT written_date FROM drugs WHERE drugid=?", java.sql.Date.class, originalId);
        original.setRxDate(java.sql.Timestamp.valueOf(storedStart.toLocalDate().plusDays(changeStart ? 1 : 0).atTime(12, 30)));
        original.setWrittenDate(java.sql.Timestamp.valueOf(storedWritten.toLocalDate().plusDays(changeWritten ? 1 : 0).atTime(15, 45)));
        assertThat(original.getRxDate().getTime()).isNotEqualTo(storedStart.getTime());
        assertThat(original.getWrittenDate().getTime()).isNotEqualTo(storedWritten.getTime());
        int replacementId = manager.prescribe(actor, List.of(original), 42).drugs.get(0).getId();

        assertThat(replacementId).isNotEqualTo(originalId);
        assertThat(jdbc.queryForList("SELECT drugId FROM drugReason WHERE code = ? AND archivedFlag = 0", Integer.class, "SYNTHETIC"))
                .containsExactlyInAnyOrder(originalId, replacementId);
        String dateOwners = "SELECT table_id FROM partial_date WHERE table_name = ? AND field_name = ? AND format = ?";
        assertThat(jdbc.queryForList(dateOwners, Integer.class, PartialDate.DRUGS, PartialDate.DRUGS_STARTDATE, PartialDate.YEARMONTH))
                .containsExactlyInAnyOrderElementsOf(changeStart ? List.of(originalId) : List.of(originalId, replacementId));
        assertThat(jdbc.queryForList(dateOwners, Integer.class, PartialDate.DRUGS, PartialDate.DRUGS_WRITTENDATE, PartialDate.YEARONLY))
                .containsExactlyInAnyOrderElementsOf(changeWritten ? List.of(originalId) : List.of(originalId, replacementId));
    }

    @Test void shouldSnapshotReconciledDispensing_whenReplacingMedication() {
        Drug source = drug("existing");
        source.setTakeMin(2f);
        source.restoreNullDefaultColumns(2);
        source.setQuantity("7");
        source.setUnitName("mL");
        source.setSpecial("Take as directed\nQty:7 mL Repeats:0\nUse an amber bottle");
        new TransactionTemplate(transactions).executeWithoutResult(status -> assertThat(drugs.addNewDrug(source)).isTrue());
        int originalId = source.getId();
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        var dto = converter.getAsTransferObject(actor, source);
        dto.setQuantity(14);
        dto.setRepeats(2);
        var result = manager.prescribe(actor, List.of(converter.getAsDomainObject(actor, dto)), 42);

        String expected = "Take as directed\nQty:14 mL Repeats:2\nUse an amber bottle";
        var replacement = drugs.find(result.drugs.getFirst().getId());
        assertThat(replacement.getQuantity()).isEqualTo("14");
        assertThat(replacement.getUnitName()).isEqualTo("mL");
        assertThat(replacement.getSpecial()).isEqualTo(expected);
        assertThat(headers.find(result.prescription.getId()).getTextView()).isEqualTo(Drug.getFullOutLine(expected));
        assertThat(drugs.find(originalId).isArchived()).isTrue();
        assertThat(drugs.find(originalId).getSpecial()).isEqualTo(source.getSpecial());
        assertThat(jdbc.queryForObject("SELECT takemax FROM drugs WHERE drugid=?", Float.class, originalId)).isNull();
        assertThat(jdbc.queryForObject("SELECT takemax FROM drugs WHERE drugid=?", Float.class, replacement.getId())).isNull();
        var detailed = converter.getAsTransferObject(actor, replacement);
        detailed.setMedicationDetails(MedicationDetails.read(
                replacement.getQuantity(), replacement.getUnitName(), replacement.getDosage(), replacement.getMedicationComponents()));
        detailed.setTakeMax(0f);
        var corrected = manager.prescribe(actor, List.of(converter.getAsDomainObject(actor, detailed)), 42);
        assertThat(jdbc.queryForObject("SELECT takemax FROM drugs WHERE drugid=?", Float.class,
                corrected.drugs.getFirst().getId())).isZero();
    }

    @Test
    void shouldPreserveThePackageOnAnEditedRow_andRefuseIssuingEmptyPatientDirections() {
        String written = "Mitte:1 box (30 tablets) Repeats:0";
        Drug source = drug("existing");
        source.setQuantity("1");
        source.setUnitName("box");
        source.setRepeat(0);
        source.setSpecial(written);
        new TransactionTemplate(transactions).executeWithoutResult(status -> assertThat(drugs.addNewDrug(source)).isTrue());
        var stored = drugs.find(source.getId());
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        var request = converter.getAsTransferObject(actor, stored);
        String directions = io.github.carlos_emr.carlos.prescript.util.RxUtil.renewalDirections(stored);
        assertThat(directions).isEmpty();
        request.setInstructions(directions);

        assertThat(manager.prescribe(actor, List.of(converter.getAsDomainObject(actor, request)), 42)).isNull();
        assertThat(count("prescription")).isZero();
        assertThat(count("drugs")).isOne();
        assertThat(drugs.find(source.getId()).isArchived()).isFalse();
        var replacement = manager.updateDrug(actor, converter.getAsDomainObject(actor, request));
        var saved = drugs.find(replacement.getId());
        assertThat(saved.getSpecial()).isEqualTo(written);
        assertThat(saved.getQuantity()).isEqualTo("1");
        assertThat(saved.getUnitName()).isEqualTo("box");
        assertThat(saved.getRepeat()).isZero();
        assertThat(saved.isArchived()).isFalse();
        assertThat(drugs.find(source.getId()).getSpecial()).isEqualTo(written);
        assertThat(drugs.find(source.getId()).isArchived()).isTrue();
        assertThat(count("prescription")).isZero();
        assertThat(count("drugs")).isEqualTo(2);
    }

    @Test
    void shouldKeepTheMeasuredBottleAndUnknownRefills_whenOnlyItsCountIsEdited() {
        String written = "Take as directed\nQty:1 bottle (120 mL)";
        Drug source = drug("existing");
        source.setQuantity("1");
        source.setUnitName("bottle");
        source.setRepeat(null);
        source.setSpecial(written);
        new TransactionTemplate(transactions).executeWithoutResult(status -> assertThat(drugs.addNewDrug(source)).isTrue());
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        var request = converter.getAsTransferObject(actor, drugs.find(source.getId()));
        request.setQuantity(2);
        var replacement = manager.updateDrug(actor, converter.getAsDomainObject(actor, request));

        var saved = drugs.find(replacement.getId());
        assertThat(saved.getSpecial()).isEqualTo("Take as directed\nQty:2 bottle (120 mL)");
        assertThat(saved.getQuantity()).isEqualTo("2");
        assertThat(saved.getUnitName()).isEqualTo("bottle");
        assertThat(saved.getRepeat()).isNull();
        var original = drugs.find(source.getId());
        assertThat(original.isArchived()).isTrue();
        assertThat(original.getSpecial()).isEqualTo(written);
    }

    @Test
    void shouldRecordTheRenewingClinicianOnTheHeaderAndMedication_whenAnImportedSourceHasAnotherPrescriber() {
        when(actor.getLoggedInProviderNo()).thenReturn("456");
        var source = drug("existing");
        source.setProviderNo("123");
        source.setOutsideProviderName("Original clinician");
        source.setCdsCurrentness("CURRENT");
        source.setCdsDoseText("1");
        source.setCdsProjectionIncomplete(false);
        source.setNoSubs(false);
        source.setNonAuthoritative(false);
        new TransactionTemplate(transactions).executeWithoutResult(status -> assertThat(drugs.addNewDrug(source)).isTrue());

        RxManagerImpl target = AopTestUtils.getTargetObject(manager);
        when(target.securityInfoManager.hasPrivilege(actor, "_rx", "r", 42)).thenReturn(true);
        when(target.securityInfoManager.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        var prescriptionManager = new PrescriptionManagerImpl();
        ReflectionTestUtils.setField(prescriptionManager, "prescriptionDao", headers);
        ReflectionTestUtils.setField(prescriptionManager, "securityInfoManager", target.securityInfoManager);
        target.prescriptionManager = prescriptionManager;
        var service = new RxWebService() {
            @Override protected LoggedInInfo getLoggedInInfo() { return actor; }
        };
        ReflectionTestUtils.setField(service, "securityInfoManager", target.securityInfoManager);
        ReflectionTestUtils.setField(service, "rxManager", manager);
        ReflectionTestUtils.setField(service, "drugConverter", new DrugConverterImpl());
        ReflectionTestUtils.setField(service, "prescriptionConverter", new PrescriptionConverterImpl());
        var message = new MessageImpl();
        var exchange = new org.apache.cxf.message.ExchangeImpl();
        exchange.setInMessage(message);
        message.put(Message.QUERY_STRING, "includeMedicationDetails=true");
        try (var chain = mockStatic(PhaseInterceptorChain.class)) {
            chain.when(PhaseInterceptorChain::getCurrentMessage).thenReturn(message);
            var draft = service.represcribe(source.getId()).getDrug();
            draft.setEndDate(new Date());
            // Only isolate the legacy patient/provider header text. The real manager sets and stores the signer.
            try (var patients = mockStatic(RxPatientData.class);
                 var providers = mockConstruction(RxProviderData.class);
                 var signatures = mockConstruction(ProSignatureData.class);
                 var textView = mockStatic(RxPrescriptionData.class)) {
                textView.when(() -> RxPrescriptionData.textViewHeader(isNull(), isNull(), isNull(), any(Date.class)))
                        .thenReturn("Synthetic header\n");
                var issued = service.prescribe(List.of(draft), 42);
                assertThat(issued.isSuccess()).isTrue();
                var header = headers.find(issued.getPrescription().getScriptId());
                var replacement = drugs.find(issued.getDrugs().getFirst().getDrugId());
                assertThat(header.getProviderNo()).isEqualTo("456");
                assertThat(replacement.getScriptNo()).isEqualTo(header.getId());
                assertThat(replacement.getProviderNo()).isEqualTo("456");
                assertThat(replacement.getOutsideProviderName()).isNullOrEmpty();
                assertThat(replacement.isArchived()).isFalse();
                textView.verify(() -> RxPrescriptionData.textViewHeader(isNull(), isNull(), isNull(), any(Date.class)));
                textView.verifyNoMoreInteractions();
            }
        }
        var original = drugs.find(source.getId());
        assertThat(original.isArchived()).isTrue();
        assertThat(original.getProviderNo()).isEqualTo("123");
        assertThat(original.getOutsideProviderName()).isEqualTo("Original clinician");
        assertThat(count("drugs")).isEqualTo(2);
        assertThat(count("prescription")).isOne();
    }

    @Test void shouldKeepOriginalActiveAndBatchUnwritten_whenDispensingNeedsReconciliation() {
        Drug source = drug("existing");
        source.setQuantity("7");
        source.setUnitName("mL");
        source.setSpecial("Take as directed\nQty:7 mL weekly until pickup Repeats:0");
        new TransactionTemplate(transactions).executeWithoutResult(status -> assertThat(drugs.addNewDrug(source)).isTrue());
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        var dto = converter.getAsTransferObject(actor, source);
        dto.setQuantity(14);
        assertThatThrownBy(() -> manager.prescribe(actor, List.of(drug("first"), converter.getAsDomainObject(actor, dto)), 42))
                .isInstanceOf(PrescriptionWriteException.class).hasMessageContaining("written dispensing instructions");

        dto.setQuantity(7);
        dto.setInstructions("Take as directed\nQty:14 mL Repeats:0");
        assertThatThrownBy(() -> manager.prescribe(actor, List.of(drug("first"), converter.getAsDomainObject(actor, dto)), 42))
                .isInstanceOf(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        dto.setQuantity(14);
        dto.setRepeats(2);
        dto.setInstructions("Take with meals\nQty:7 mL Repeats:2");
        assertThatThrownBy(() -> manager.prescribe(actor, List.of(drug("first"), converter.getAsDomainObject(actor, dto)), 42))
                .isInstanceOf(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        Drug newMedication = drug("new with unconfirmed repeats");
        newMedication.setQuantity("7");
        newMedication.setUnitName("mL");
        newMedication.setRepeat(null);
        newMedication.setSpecial("Take with meals\nQty:7 mL Repeats:2");
        assertThatThrownBy(() -> manager.prescribe(actor, List.of(drug("first"), newMedication), 42))
                .isInstanceOf(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        newMedication.setSpecial("Take with meals\nQty:14 mL Repeats:");
        assertThatThrownBy(() -> manager.prescribe(actor, List.of(drug("first"), newMedication), 42))
                .isInstanceOf(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        assertThat(count("prescription")).isZero();
        assertThat(count("drugs")).isOne();
        assertThat(drugs.find(source.getId()).isArchived()).isFalse();
        assertThat(drugs.find(source.getId()).getQuantity()).isEqualTo("7");

        newMedication.setSpecial("Take with meals");
        var accepted = manager.prescribe(actor, List.of(newMedication), 42);
        Drug recorded = drugs.find(accepted.drugs.getFirst().getId());
        assertThat(recorded.getRepeat()).isNull();
        assertThat(recorded.getSpecial()).isEqualTo("Take with meals");
    }

    @Test void shouldRoundTripWideMedicationAndHistoryFields_withTheInstalledSchema() {
        String text = "Médicament Ω ".repeat(110).stripTrailing();
        String quantity = "量".repeat(1024);
        String history = "[{\"description\":\"" + text + "\"}]";
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var em = SharedEntityManagerCreator.createSharedEntityManager(factory);
            Drug medication = drug("Synthetic");
            medication.setDosage(text);
            medication.setDuration(quantity);
            medication.setMethod("Rub well in");
            medication.setQuantity(quantity);
            medication.setUnit("tablet");
            medication.setUnitName("bottle");
            medication.setSpecial(text);
            medication.setSpecialInstruction(text);
            medication.setComment(text);
            em.persist(medication);
            var favorite = new Favorite();
            favorite.setProviderNo("FAKE");
            favorite.setName("Synthetic history");
            favorite.setMethod("Rub well in");
            favorite.setDosage(text);
            favorite.setSpecial(text);
            favorite.setQuantity(quantity);
            favorite.setDuration(quantity);
            favorite.setRepeat(200);
            String components = "[{\"name\":\"Recorded ingredient\",\"strength\":\"5\",\"unit\":\"mg\"}]";
            favorite.setMedicationComponents(components);
            em.persist(favorite);
            var form = new FormBPMH();
            form.setDemographicNo(42);
            form.setProviderNo(42);
            form.setFormCreated(new Date());
            form.setFormEdited(new Date());
            form.setAllergies(history);
            String medicationHistory = "[{\"instruction\":\"" + "💊".repeat(17_000) + "\"}]";
            form.setDrugs(medicationHistory);
            form.setNote(text);
            form.setOtcReviewed(true);
            em.persist(form);
            em.flush();
            em.clear();
            var stored = em.find(Drug.class, medication.getId());
            assertThat(List.of(stored.getDosage(), stored.getSpecial(), stored.getSpecialInstruction(), stored.getComment()))
                    .containsExactly(text, text, text, text);
            assertThat(List.of(stored.getDuration(), stored.getQuantity())).containsExactly(quantity, quantity);
            var storedFavorite = em.find(Favorite.class, favorite.getId());
            assertThat(storedFavorite.getDosage()).isEqualTo(text);
            assertThat(stored.getUnit()).isEqualTo("tablet");
            assertThat(stored.getUnitName()).isEqualTo("bottle");
            assertThat(stored.getMethod()).isEqualTo("Rub well in");
            assertThat(storedFavorite.getMethod()).isEqualTo(stored.getMethod());
            assertThat(em.find(Favorites.class, favorite.getId()).getDosage()).isEqualTo(text);
            assertThat(storedFavorite.getSpecial()).isEqualTo(text);
            assertThat(storedFavorite.getQuantity()).isEqualTo(quantity);
            assertThat(storedFavorite.getDuration()).isEqualTo(quantity);
            assertThat(storedFavorite.getRecordedRepeat()).isEqualTo(200);
            assertThat(storedFavorite.getMedicationComponents()).isEqualTo(components);
            var restored = em.find(FormBPMH.class, form.getId());
            assertThat(restored.getAllergies()).isEqualTo(history);
            assertThat(restored.getDrugs()).isEqualTo(medicationHistory);
            assertThat(restored.getNote()).isEqualTo(text);
            assertThat(restored.getOtcReviewed()).isTrue();
        });
    }

    @Test
    void shouldDistinguishStrengthUnitPrefixesInBrandAndCustomNames_underCaseInsensitiveCollation() {
        var favorites = new FavoriteDaoImpl();
        ReflectionTestUtils.setField(favorites, "entityManager", SharedEntityManagerCreator.createSharedEntityManager(factory));
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var existing = new Favorite();
            existing.setProviderNo("FAKE");
            existing.setName("Strength identity");
            existing.setBn("Synthetic brand 1 mIU");
            existing.setCustomName("Synthetic medication 1 mIU");
            favorites.persist(existing);
            favorites.flush();

            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM favorites WHERE favoriteid=? AND bn=? AND customName=?",
                    Integer.class, existing.getId(), "Synthetic brand 1 MIU", "Synthetic medication 1 MIU")).isOne();
            var brand = existing.copyWithName(existing.getName());
            brand.setBn("Synthetic brand 1 MIU");
            var custom = existing.copyWithName(existing.getName());
            custom.setCustomName("Synthetic medication 1 MIU");
            assertThat(favorites.findDuplicate(existing)).isNotNull();
            assertThat(favorites.findDuplicate(brand)).isNull();
            assertThat(favorites.findDuplicate(custom)).isNull();
            status.setRollbackOnly();
        });
    }

    @Test void shouldKeepIndicationsAndDirectionsSeparate_whenTheProductChanges() {
        Drug original = drugWithVersionDetails();
        int id = original.getId();
        var replacement = drug("Distinct medication");
        replacement.setId(id);
        replacement.setQuantity("14");
        replacement.setSpecial("Use new directions\nQty:7 Repeats:0");
        assertThatThrownBy(() -> manager.prescribe(actor, List.of(replacement), 42))
                .isInstanceOf(PrescriptionWriteException.class);
        assertThat(drugs.find(id).isArchived()).isFalse();
        assertThat(count("prescription")).isZero();
        replacement.setSpecial("Use new directions\nQty:14 Repeats:0");
        var result = manager.prescribe(actor, List.of(replacement), 42);
        int newId = result.drugs.getFirst().getId();
        assertThat(drugs.find(id).isArchived()).isTrue();
        assertThat(drugs.find(newId).getSpecial()).isEqualTo(replacement.getSpecial());
        assertThat(jdbc.queryForList("SELECT drugId FROM drugReason", Integer.class)).containsExactly(id);
        assertThat(jdbc.queryForList("SELECT table_id FROM partial_date", Integer.class)).containsExactly(id, id);
    }

    private Drug drugWithVersionDetails() {
        Drug source = drug("existing");
        source.setWrittenDate(new Date(1_000_000_000_000L));
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            assertThat(drugs.addNewDrug(source)).isTrue();
            var entityManager = SharedEntityManagerCreator.createSharedEntityManager(factory);
            var reason = new DrugReason();
            reason.setDrugId(source.getId());
            reason.setDemographicNo(42);
            reason.setProviderNo("FAKE");
            reason.setArchivedFlag(false);
            reason.setPrimaryReasonFlag(true);
            reason.setCode("SYNTHETIC");
            entityManager.persist(reason);
            entityManager.persist(new PartialDate(PartialDate.DRUGS, source.getId(), PartialDate.DRUGS_STARTDATE, PartialDate.YEARMONTH));
            entityManager.persist(new PartialDate(PartialDate.DRUGS, source.getId(), PartialDate.DRUGS_WRITTENDATE, PartialDate.YEARONLY));
        });
        return source;
    }
    @Test void shouldRollbackPhysicalState_whenCommitFailsBeforeSubmission() {
        dataSource.mode.set(1);
        assertThatThrownBy(() -> manager.prescribe(actor,List.of(drug("first"),drug("last")),42)).isInstanceOf(org.springframework.dao.DataAccessResourceFailureException.class).hasRootCauseInstanceOf(SQLException.class);
        assertThat(dataSource.mode.get()).isZero();assertThat(count("prescription")).isZero();assertThat(count("drugs")).isZero();
    }
    @Test void shouldRequireReconciliation_whenCommitSucceedsButAcknowledgementIsLost() {
        dataSource.mode.set(2);
        assertThatThrownBy(() -> manager.prescribe(actor,List.of(drug("first"),drug("last")),42)).isInstanceOf(org.springframework.dao.DataAccessResourceFailureException.class).hasRootCauseInstanceOf(SQLException.class);
        assertThat(dataSource.mode.get()).isZero();assertThat(count("prescription")).isEqualTo(1);assertThat(count("drugs")).isEqualTo(2);
        // The manager does not automatically retry a non-idempotent operation after uncertain commit.
    }
    static final class CommitFaultDataSource extends AbstractDataSource {
        final DataSource delegate;final AtomicInteger mode=new AtomicInteger();
        CommitFaultDataSource(DataSource delegate){this.delegate=delegate;}
        @Override public Connection getConnection() throws SQLException {return wrap(delegate.getConnection());}
        @Override public Connection getConnection(String user,String password) throws SQLException {return wrap(delegate.getConnection(user,password));}
        private Connection wrap(Connection actual) throws SQLException {
            assertThat(actual.getMetaData().getDatabaseProductVersion()).contains("MariaDB");
            return (Connection)Proxy.newProxyInstance(getClass().getClassLoader(),new Class<?>[]{Connection.class},(proxy,method,args) -> {
                int fault=method.getName().equals("commit")?mode.getAndSet(0):0;
                if(fault==1)throw new SQLException("Synthetic missing commit acknowledgement","08006");
                Object result;try {result=method.invoke(actual,args);}catch(InvocationTargetException failed){throw failed.getCause();}
                if(fault==2)throw new SQLException("Synthetic missing commit acknowledgement","08006");return result;
            });
        }
    }
    @Configuration static class Config {
        @Bean(destroyMethod="close") IsolatedJpaTestDatabase ownedDatabase() throws Exception {return new IsolatedJpaTestDatabase("rx_prescribe");}
        @Bean CommitFaultDataSource dataSource(IsolatedJpaTestDatabase database) {return new CommitFaultDataSource(database.dataSource());}
        @Bean LocalContainerEntityManagerFactoryBean entityManagerFactory(CommitFaultDataSource source,IsolatedJpaTestDatabase database) {
            var bean=new LocalContainerEntityManagerFactoryBean();bean.setDataSource(source);
            bean.setManagedTypes(PersistenceManagedTypes.of(Drug.class.getName(), Prescription.class.getName(),
                    DrugReason.class.getName(), PartialDate.class.getName(), Favorite.class.getName(),
                    Favorites.class.getName(), FormBPMH.class.getName()));
            bean.setJpaVendorAdapter(new HibernateJpaVendorAdapter());bean.setJpaPropertyMap(database.jpaProperties());return bean;
        }
        @Bean PlatformTransactionManager transactionManager(EntityManagerFactory factory){return new JpaTransactionManager(factory);}
    }

    @Test
    void shouldStoreOmittedDoseBoundsAsNull_forANewOrDifferentProduct() throws Exception {
        var converter = new DrugConverterImpl();
        var submitted = converter.getAsTransferObject(actor, drug("Initial medication"));
        submitted.setMedicationDetails(MedicationDetails.read(null, null, null, null));
        submitted.setTakeMin(null);
        submitted.setTakeMax(2f);
        var issued = manager.prescribe(actor, List.of(converter.getAsDomainObject(actor, submitted)), 42).drugs.getFirst();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM drugs WHERE drugid=? AND takemin IS NULL AND takemax=2",
                Integer.class, issued.getId())).isOne();

        submitted.setDrugId(issued.getId());
        submitted.setRowVersion(issued.getRowVersion());
        submitted.setGenericName("Replacement medication");
        submitted.setTakeMin(0f);
        submitted.setTakeMax(null);
        var replaced = manager.updateDrug(actor, converter.getAsDomainObject(actor, submitted));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM drugs WHERE drugid=? AND takemin=0 AND takemax IS NULL",
                Integer.class, replaced.getId())).isOne();
    }

    @Test
    void shouldStoreExplicitZerosAndRefuseUnrecordedUnits_whenWritingAnOrder() {
        var original = drug("Synthetic ingredient");
        original.restoreNullDefaultColumns(7);
        original.setQuantity("2");
        original.setUnitName("inhalers");
        original.setSpecial("Use as directed");
        new TransactionTemplate(transactions).executeWithoutResult(status -> drugs.addNewDrug(original));
        var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
        var request = converter.getAsTransferObject(actor, original);
        request.setMedicationDetails(MedicationDetails.read(original.getQuantity(), original.getUnitName(),
                original.getDosage(), original.getMedicationComponents()));
        request.setRepeats(0);
        request.setTakeMin(0f);
        request.setTakeMax(0f);
        request.setInstructions("Use as directed\nQty:2 inhalers Repeats:0");
        var issued = manager.prescribe(actor, List.of(converter.getAsDomainObject(actor, request)), 42);
        int replacement = issued.drugs.getFirst().getId();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM drugs WHERE drugid=? AND takemin=0 AND takemax=0 AND " +
                "`repeat`=0 AND unitName='inhalers'", Integer.class, replacement)).isOne();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM drugs WHERE drugid=? AND takemin IS NULL AND takemax IS NULL AND " +
                "`repeat` IS NULL", Integer.class, original.getId())).isOne();
        var contradictory = drug("Another");
        contradictory.setQuantity("2");
        contradictory.setUnitName(null);
        contradictory.setSpecial("Use as directed\nQty:2 bottles Repeats:0");
        assertThatThrownBy(() -> manager.prescribe(actor, List.of(drug("first"), contradictory), 42))
                .isInstanceOf(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        var fractional = drug("Fractional supply");
        fractional.setQuantity("7 1/2");
        fractional.setUnitName("tablets");
        fractional.setRepeat(0);
        fractional.setSpecial("Use as directed\nQty:7 Repeats:0");
        assertThatThrownBy(() -> manager.prescribe(actor, List.of(fractional), 42))
                .isInstanceOf(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException.class);
        assertThat(count("drugs")).isEqualTo(2);
        assertThat(count("prescription")).isOne();
        fractional.setSpecial("Use as directed\nQty:7.5 Repeats:0");
        var result = manager.prescribe(actor, List.of(fractional), 42);
        assertThat(drugs.find(result.drugs.getFirst().getId()).getQuantity()).isEqualTo("7 1/2");
    }

}
