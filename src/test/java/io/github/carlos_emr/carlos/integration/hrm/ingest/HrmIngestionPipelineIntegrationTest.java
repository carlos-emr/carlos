/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmVersionService;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmFacilitySubClassRuleRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HrmReportSubClassAssignmentRepository;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationService;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmRoutingService;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayRequest;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModel.ChartCorrection;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmReportDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.integration.hrm.crypto.HrmPayloadDecryptor;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmPollItem.Outcome;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmRemoteFile;
import io.github.carlos_emr.carlos.integration.hrm.sftp.HrmSftpClient;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Receives hospital reports from a pretend hospital server into a real database, with the real repositories,
 * routing and stored files. Only the clinic's provider and patient tables are stand-ins.
 */
@Tag("integration")
@Tag("hrm")
@DisplayName("HRM reports received into the database")
@ExtendWith(MockInvocationReleaseExtension.class)
class HrmIngestionPipelineIntegrationTest {

    private static final String KEY = HexFormat.of().formatHex(new SecureRandom().generateSeed(16));
    private static final int MAXIMUM_SIZE = 25 * 1024 * 1024;
    private static final int CHART = 4711;
    private static final int OTHER_CHART = 4712;

    @TempDir
    Path documentDirectory;

    /** File name to content, as the hospital server holds them. */
    private final Map<String, byte[]> server = new HashMap<>();
    private final ProviderDao providers = mock(ProviderDao.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private final HrmSftpClient hospital = mock(HrmSftpClient.class);
    private final CommitWithoutReply transactions = new CommitWithoutReply();

    private IsolatedJpaTestDatabase database;
    private LocalContainerEntityManagerFactoryBean factoryBean;
    private EntityManager entityManager;
    private HRMDocumentDao documents;
    private HRMDocumentToDemographicDao patientLinks;
    private HRMDocumentToProviderDao routes;
    private HrmIngestionPipelineService pipeline;
    private HrmProviderRoutingService routing;
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private HrmReportMutationService staff;
    private Object formerAuditLog;
    private String formerDocumentDirectory;

    @BeforeEach
    void setUp() throws Exception {
        formerDocumentDirectory = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDirectory.toString());
        database = new IsolatedJpaTestDatabase("hrm_ingestion");
        factoryBean = new LocalContainerEntityManagerFactoryBean();
        factoryBean.setDataSource(database.dataSource());
        factoryBean.setManagedTypes(PersistenceManagedTypes.of(HRMDocument.class.getName(),
                HRMDocumentToDemographic.class.getName(), HRMDocumentToProvider.class.getName(),
                HRMDocumentSubClass.class.getName(), HRMDocumentComment.class.getName(), HRMCategory.class.getName(),
                HrmFacilitySubClassRule.class.getName(), OscarLog.class.getName()));
        factoryBean.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factoryBean.setJpaPropertyMap(database.jpaProperties());
        factoryBean.afterPropertiesSet();
        EntityManagerFactory factory = factoryBean.getObject();
        entityManager = SharedEntityManagerCreator.createSharedEntityManager(factory);
        transactions.real = new JpaTransactionManager(factory);

        documents = bind(new HRMDocumentDao());
        patientLinks = bind(new HRMDocumentToDemographicDao());
        routes = bind(new HRMDocumentToProviderDao());
        routing = new HrmProviderRoutingService(routes, mock(IncomingLabRulesDao.class), documents);
        HrmReportSubClassAssignmentRepository subClasses = bind(new HrmReportSubClassAssignmentRepository());
        pipeline = new HrmIngestionPipelineService(new HrmPayloadDecryptor(), new HrmSchemaValidator(),
                documents, patientLinks, routes, bind(new HrmFacilitySubClassRuleRepository()), bind(new HRMCategoryDao()),
                new HrmRoutingService(documents, routes, subClasses, providers, patients, mock(DemographicCustDao.class),
                        mock(IncomingLabRulesDao.class), transactions),
                new HrmDocumentStorageHelper(documentDirectory::toFile, Clock.systemUTC()), transactions,
                Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC));

        when(user.getLoggedInProviderNo()).thenReturn("FAKE-CLERK");
        when(security.isAllowedAccessToPatientRecord(eq(user), anyInt())).thenReturn(true);
        when(security.hasPrivilege(eq(user), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(security.hasPrivilegeReadOnly(eq(user), anyString(), anyString(), anyString())).thenReturn(true);
        staff = new HrmReportMutationService(security, documents, patientLinks, routes, null, null, subClasses, null,
                patients, providers, routing, null, transactions);
        formerAuditLog = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", bind(new OscarLogDaoImpl()));

        when(hospital.downloadFile(anyString(), anyString(), anyInt()))
                .thenAnswer(call -> server.get(call.<String>getArgument(1)));
        doAnswer(call -> server.remove(call.<String>getArgument(1))).when(hospital).deleteFile(anyString(), anyString());
        practitioner("FAKE-A", "123456");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (formerDocumentDirectory == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", formerDocumentDirectory);
        }
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", formerAuditLog);
        factoryBean.destroy();
        database.close();
    }

    @Test
    @DisplayName("a report whose commit went through keeps its file when only the reply is lost")
    void shouldKeepTheStoredFile_whenOnlyTheReplyToTheCommitIsLost() throws Exception {
        transactions.replyLost = true;

        HrmIngestionResult result = receive(report("FAKE-1").xml());

        HRMDocument stored = onlyDocument();
        assertThat(documentDirectory.resolve(stored.getReportFile())).hasContent(report("FAKE-1").xml());
        assertThat(result.outcome()).isEqualTo(Outcome.INGESTED);
        assertThat(result.hrmDocumentId()).isEqualTo(stored.getId());
        assertThat(server).isEmpty();
    }

    @Test
    void shouldKeepTheStoredFile_whenTheDatabaseCannotBeAskedAfterALostReply() throws Exception {
        transactions.replyLost = true;
        transactions.databaseGone = true;

        HrmIngestionResult result = receive(report("FAKE-1").xml());

        assertThat(result.outcome()).isEqualTo(Outcome.PERSIST_FAILED);
        assertThat(server).hasSize(1);
        transactions.databaseGone = false;
        assertThat(documentDirectory.resolve(onlyDocument().getReportFile())).hasContent(report("FAKE-1").xml());

        assertThat(receive(report("FAKE-1").xml()).outcome()).isEqualTo(Outcome.DUPLICATE_EXACT);
        assertThat(server).isEmpty();
    }

    @Test
    void shouldRemoveTheWrittenFile_whenTheTransactionIsRolledBack() throws Exception {
        transactions.refuseCommit = true;

        assertThat(receive(report("FAKE-1").xml()).outcome()).isEqualTo(Outcome.PERSIST_FAILED);

        assertThat(server).hasSize(1);
        assertThat(documentDirectory).isEmptyDirectory();
        assertThat(all("SELECT d FROM HRMDocument d", HRMDocument.class)).isEmpty();
    }

    @Test
    @DisplayName("a stored report whose file is gone gets it back before the hospital's copy is deleted")
    void shouldRestoreTheMissingFile_whenTheSameReportIsSentAgain() throws Exception {
        receive(report("FAKE-1").xml());
        Path file = documentDirectory.resolve(onlyDocument().getReportFile());
        Files.delete(file);

        assertThat(receive(report("FAKE-1").xml()).outcome()).isEqualTo(Outcome.DUPLICATE_EXACT);

        assertThat(documentDirectory.resolve(onlyDocument().getReportFile())).isEqualTo(file)
                .hasContent(report("FAKE-1").xml());
        assertThat(server).isEmpty();
    }

    @Test
    void shouldRestoreTheMissingFile_whenAnotherRecipientsCopyArrives() throws Exception {
        practitioner("FAKE-B", "654321");
        receive(report("FAKE-1").xml());
        Files.delete(documentDirectory.resolve(onlyDocument().getReportFile()));
        String copy = report("FAKE-1").to("D654321").xml();

        assertThat(receive(copy).outcome()).isEqualTo(Outcome.ROUTED_EXISTING);

        assertThat(documentDirectory.resolve(onlyDocument().getReportFile())).hasContent(copy);
        assertThat(server).isEmpty();
    }

    @Test
    void shouldLeaveTheHospitalsCopy_whenTheMissingFileCannotBeRestored() throws Exception {
        receive(report("FAKE-1").xml());
        Files.delete(documentDirectory.resolve(onlyDocument().getReportFile()));
        Files.delete(documentDirectory);

        assertThat(receive(report("FAKE-1").xml()).outcome()).isEqualTo(Outcome.STORAGE_FAILED);

        assertThat(server).hasSize(1);
        assertThat(onlyDocument().getNumDuplicatesReceived()).isZero();
        Files.createDirectory(documentDirectory);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(nullValues = "none", value = {
            "no name and a year of birth,           ' ',   ' ',     1950,    none,       ' ',     ' ',     1960,    none",
            "a name on one report only,             FAKE,  Adams,   1950,    none,       ' ',     ' ',     1950,    none",
            "no name and a month of birth,          ' ',   ' ',     1950-01, none,       ' ',     ' ',     1950-02, none",
            "names in Chinese characters,           伟,     王,      1950,    none,       芳,      李,      1950,    none",
            "names in Arabic letters,               محمد,  خان,     1950,    none,       أحمد,    علي,     1950,    none",
            "no name and two health numbers,        ' ',   ' ',     1950,    9999999999, ' ',     ' ',     1950,    8888888888",
            "one name and two health numbers,       FAKE,  Smith,   1950,    9999999999, FAKE,    Smith,   1950,    8888888888",
            "one birth date and two health numbers, ' ',   ' ',     1950-01-02, 9999999999, ' ',  ' ',     1950-01-02, 8888888888",
            "one name and two years of birth,       FAKE,  Smith,   1950,    none,       FAKE,    Smith,   1980,    none",
            "one name and two months of birth,      FAKE,  Smith,   1950-01, none,       FAKE,    Smith,   1950-02, none",
            "one name and one full birth date,      FAKE,  Smith,   1950-01-02, none,    FAKE,    Smith,   1980,    none",
            "one name and one health number,        FAKE,  Smith,   1950,    9999999999, FAKE,    Smith,   1980,    none",
            "newborns of one day with one name,     Boy,   FAKE,    2026-12-01, none,    ' ',     ' ',     2026-12-01, none",
            "newborns of one day without a name,    ' ',   ' ',     2026-12-01, none,    ' ',     ' ',     2026-12-01, none"})
    @DisplayName("a report number used for two patients makes two reports")
    void shouldKeepTwoReports_whenNothingShowsThatThePatientIsTheSame(String description, String firstName1,
            String lastName1, String birth1, String number1, String firstName2, String lastName2, String birth2,
            String number2) throws Exception {
        receive(report("FAKE-1").of(firstName1, lastName1, birth1, number1).xml());
        receive(report("FAKE-1").of(firstName2, lastName2, birth2, number2).withStatus("C").xml());

        assertThat(all("SELECT d FROM HRMDocument d", HRMDocument.class)).hasSize(2)
                .allSatisfy(stored -> assertThat(stored.getParentReport()).isNull());
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(nullValues = "none", value = {
            "the health number without a name,     ' ',  ' ',   1950,       9999999999, ' ',  ' ',   1950,       9999999999",
            "one name missing beside the number,  FAKE, Adams, 1950,     9999999999, ' ',  ' ',   1950,       9999999999",
            "the name in Chinese characters,      伟,    王,    1950-01-02, none,       伟,    王,    1950-01-02, none",
            "the name in two forms of one letter, FAKE, Dub\u00e9, 1950-01-02, none,  FAKE, Dube\u0301, 1950-01-02, none",
            "the name and a corrected number,     FAKE, Adams, 1950-01-02, 9999999999, FAKE, Adams, 1950-01-02, 8888888888"})
    @DisplayName("a later version is linked by the health number, or by the name with the full birth date")
    void shouldLinkTheVersions_whenThePatientIsTheSame(String description, String firstName1,
            String lastName1, String birth1, String number1, String firstName2, String lastName2, String birth2,
            String number2) throws Exception {
        receive(report("FAKE-1").of(firstName1, lastName1, birth1, number1).xml());
        receive(report("FAKE-1").of(firstName2, lastName2, birth2, number2).withStatus("C").xml());

        List<HRMDocument> stored = all("SELECT d FROM HRMDocument d ORDER BY d.id", HRMDocument.class);
        assertThat(stored).hasSize(2);
        assertThat(stored.getLast().getParentReport()).isEqualTo(stored.getFirst().getId());
    }

    @Test
    @DisplayName("a report sent again after its cancellation is its newest version, stored once for all recipients")
    void shouldStoreANewVersion_whenAReportIsSentAgainAfterItsCancellation() throws Exception {
        practitioner("FAKE-B", "654321");
        Integer original = receive(sent("202612010800", report("FAKE-1"))).hrmDocumentId();
        Integer cancellation = receive(sent("202612020800", report("FAKE-1").withStatus("C"))).hrmDocumentId();

        HrmIngestionResult again = receive(sent("202612030800", report("FAKE-1")));

        assertThat(again.outcome()).isEqualTo(Outcome.INGESTED);
        Integer reissued = again.hrmDocumentId();
        assertThat(versionsNewestFirst()).containsExactly(reissued + " S", cancellation + " C", original + " S");
        assertThat(newestDocument().getParentReport()).isEqualTo(original);
        assertThat(routes.findByHrmDocumentId(reissued))
                .extracting(HRMDocumentToProvider::getProviderNo, HRMDocumentToProvider::getSignedOff)
                .containsExactly(tuple("FAKE-A", 0));
        assertThat(server).isEmpty();

        for (String messageDate : List.of("202612030800", "202612040800", "202612010800")) {
            HrmIngestionResult copy = receive(sent(messageDate, report("FAKE-1")));
            assertThat(copy.outcome()).as(messageDate).isEqualTo(Outcome.DUPLICATE_EXACT);
            assertThat(copy.hrmDocumentId()).isEqualTo(reissued);
            copy = receive(sent(messageDate, report("FAKE-1").to("D654321")));
            assertThat(copy.outcome()).as(messageDate).isEqualTo(Outcome.ROUTED_EXISTING);
            assertThat(copy.hrmDocumentId()).isEqualTo(reissued);
        }
        assertThat(versionsNewestFirst()).hasSize(3);
        assertThat(documents.find(reissued).getNumDuplicatesReceived()).isEqualTo(3);
        assertThat(routes.findByHrmDocumentId(reissued)).extracting(HRMDocumentToProvider::getProviderNo)
                .containsExactlyInAnyOrder("FAKE-A", "FAKE-B");

        HrmIngestionResult cancelledAgain = receive(sent("202612050800", report("FAKE-1").withStatus("C")));
        assertThat(cancelledAgain.outcome()).isEqualTo(Outcome.INGESTED);
        assertThat(versionsNewestFirst()).hasSize(4).first().isEqualTo(cancelledAgain.hrmDocumentId() + " C");
    }

    @Test
    void shouldGiveBothRecipientsOneNewVersion_whenTheOtherRecipientsCopyArrivesFirst() throws Exception {
        practitioner("FAKE-B", "654321");
        receive(sent("202612010800", report("FAKE-1")));
        receive(sent("202612020800", report("FAKE-1").withStatus("C")));

        HrmIngestionResult again = receive(sent("202612030800", report("FAKE-1").to("D654321")));
        assertThat(again.outcome()).isEqualTo(Outcome.INGESTED);
        HrmIngestionResult copy = receive(sent("202612030800", report("FAKE-1")));

        assertThat(copy.outcome()).isEqualTo(Outcome.ROUTED_EXISTING);
        assertThat(copy.hrmDocumentId()).isEqualTo(again.hrmDocumentId());
        assertThat(versionsNewestFirst()).hasSize(3).first().isEqualTo(again.hrmDocumentId() + " S");
        assertThat(routes.findByHrmDocumentId(again.hrmDocumentId())).extracting(HRMDocumentToProvider::getProviderNo)
                .containsExactlyInAnyOrder("FAKE-A", "FAKE-B");
    }

    /** The message ID starts with the date on which HRM processed the message; the hospital's date is the sixth part. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(textBlock = """
            its late copy with the old date,          20261201080100000^^^^^202612010800, 202612020800, false
            the same day and processed before,        20261202080001000^^^^^202612020800, 202612020800, false
            the same day and processed after,         20261202120000000^^^^^202612020800, 202612020800, true
            a later date and no date of processing,   ^^^^^202612030800,                  202612020800, true
            no date at all,                           FAKE-MSG,                           202612020800, false
            dated and the cancellation has no date,   20261203080100000^^^^^202612030800, '',           false
            """)
    @DisplayName("only a later date makes a report with known content a new version")
    void shouldAddAVersion_onlyWhenADateShowsThatItFollowsTheCancellation(
            String description, String messageId, String cancelled, boolean added) throws Exception {
        practitioner("FAKE-B", "654321");
        Integer original = receive(sent("202612010800", report("FAKE-1"))).hrmDocumentId();
        Integer cancellation = receive(cancelled.isEmpty()
                ? report("FAKE-1").withStatus("C").xml()
                : sent(cancelled, report("FAKE-1").withStatus("C"))).hrmDocumentId();

        HrmIngestionResult toFirst = receive(withMessageId(messageId, report("FAKE-1")));
        HrmIngestionResult toSecond = receive(withMessageId(messageId, report("FAKE-1").to("D654321")));

        assertThat(List.of(toFirst.outcome(), toSecond.outcome())).containsExactly(
                added ? Outcome.INGESTED : Outcome.DUPLICATE_EXACT, Outcome.ROUTED_EXISTING);
        assertThat(toSecond.hrmDocumentId()).isEqualTo(toFirst.hrmDocumentId());
        assertThat(versionsNewestFirst()).hasSize(added ? 3 : 2)
                .first().isEqualTo(added ? toFirst.hrmDocumentId() + " S" : cancellation + " C");
        assertThat(toFirst.hrmDocumentId().equals(original)).isEqualTo(!added);
    }

    @Test
    void shouldStoreANewVersion_whenOnlyTheOriginalHasNoDate() throws Exception {
        receive(withMessageId("FAKE-MSG", report("FAKE-1")));
        receive(sent("202612020800", report("FAKE-1").withStatus("C")));

        HrmIngestionResult again = receive(sent("202612030800", report("FAKE-1")));

        assertThat(again.outcome()).isEqualTo(Outcome.INGESTED);
        assertThat(versionsNewestFirst()).hasSize(3).first().isEqualTo(again.hrmDocumentId() + " S");
    }

    @Test
    @DisplayName("an earlier importer stored the report twice, and only one of the two rows has the cancellation")
    void shouldStoreANewVersion_whenTheReportHadBeenStoredTwice() throws Exception {
        Integer original = receive(sent("202612010800", report("FAKE-1"))).hrmDocumentId();
        receive(sent("202612020800", report("FAKE-1").withStatus("C")));
        HRMDocument first = documents.find(original);
        HRMDocument second = new HRMDocument();
        second.setReportFile(first.getReportFile());
        second.setReportStatus(first.getReportStatus());
        second.setReportHash(first.getReportHash());
        second.setReportLessTransactionInfoHash(first.getReportLessTransactionInfoHash());
        second.setReportLessDemographicInfoHash(first.getReportLessDemographicInfoHash());
        second.setTimeReceived(first.getTimeReceived());
        inTransaction(() -> documents.persist(second));

        assertThat(receive(sent("202612010800", report("FAKE-1"))).outcome()).isEqualTo(Outcome.DUPLICATE_EXACT);
        HrmIngestionResult again = receive(sent("202612030800", report("FAKE-1")));

        assertThat(again.outcome()).isEqualTo(Outcome.INGESTED);
        assertThat(versionsNewestFirst()).hasSize(4).first().isEqualTo(again.hrmDocumentId() + " S");
    }

    @Test
    void shouldRestoreTheFileOfTheNewestVersion_whenItIsMissing() throws Exception {
        receive(sent("202612010800", report("FAKE-1")));
        receive(sent("202612020800", report("FAKE-1").withStatus("C")));
        Integer reissued = receive(sent("202612030800", report("FAKE-1"))).hrmDocumentId();
        Path file = documentDirectory.resolve(documents.find(reissued).getReportFile());
        Files.delete(file);

        HrmIngestionResult copy = receive(sent("202612030800", report("FAKE-1")));

        assertThat(copy.outcome()).isEqualTo(Outcome.DUPLICATE_EXACT);
        assertThat(copy.hrmDocumentId()).isEqualTo(reissued);
        assertThat(file).exists();
        assertThat(versionsNewestFirst()).hasSize(3).first().isEqualTo(reissued + " S");
    }

    @Test
    void shouldCountACopyOnTheIndependentReport_whenAUserSeparatedIt() throws Exception {
        receive(sent("202612010800", report("FAKE-1")));
        receive(sent("202612020800", report("FAKE-1").withStatus("C")));
        Integer reissued = receive(sent("202612030800", report("FAKE-1"))).hrmDocumentId();
        HRMDocument separated = documents.find(reissued);
        separated.setParentReport(null);
        separated.setIndependent(true);
        inTransaction(() -> documents.merge(separated));

        HrmIngestionResult copy = receive(sent("202612030800", report("FAKE-1")));

        assertThat(copy.outcome()).isEqualTo(Outcome.DUPLICATE_EXACT);
        assertThat(copy.hrmDocumentId()).isEqualTo(reissued);
        assertThat(versionsNewestFirst()).hasSize(3);
    }

    @Test
    void shouldStoreANewVersion_whenTheHospitalTakesACorrectionOfThePatientBack() throws Exception {
        patient(CHART, "FAKE-Last", "1985-06-15", "F", "9999999999");
        patient(OTHER_CHART, "FAKE-Right", "1990-02-03", "F", "8888888888");
        Report first = report("FAKE-1").of("FAKE", "FAKE-Last", "1985-06-15", "9999999999");
        Integer original = receive(sent("202612010800", first)).hrmDocumentId();
        receive(sent("202612020800", report("FAKE-1").of("FAKE", "FAKE-Right", "1990-02-03", "8888888888")));

        HrmIngestionResult again = receive(sent("202612030800", first));

        assertThat(again.outcome()).isEqualTo(Outcome.INGESTED);
        assertThat(newestDocument().getParentReport()).isEqualTo(original);
        assertThat(chartsOf(again.hrmDocumentId())).containsExactly(CHART);
        assertThat(versionsNewestFirst()).hasSize(3).first().isEqualTo(again.hrmDocumentId() + " S");
    }

    @ParameterizedTest(name = "copies to {0} and {1}")
    @CsvSource({"D123456, D888888", "D888888, D123456"})
    @DisplayName("a report stays on the unclaimed list while one of its recipients is unknown")
    void shouldStayUnclaimed_whenOnlyOneRecipientIsKnown(String first, String second) throws Exception {
        receive(report("FAKE-1").to(first).xml());
        receive(report("FAKE-1").to(second).xml());

        assertThat(unclaimedReports()).containsExactly(onlyDocument().getId());
        assertThat(holders()).containsExactlyInAnyOrder("FAKE-A", "-1");
        assertThat(onlyDocument().getUnmatchedProviders()).isEqualTo("D888888 (FAKE-Doc, FAKE-Clin)");
    }

    @Test
    void shouldStayUnclaimed_whenThePatientsMainProviderGetsAReportForAnUnknownRecipient() throws Exception {
        receive(report("FAKE-1").to("D888888").xml());

        inTransaction(() -> routing.reconcileMrpRouting(onlyDocument().getId(), 4711, "FAKE-A"));

        assertThat(unclaimedReports()).containsExactly(onlyDocument().getId());
        assertThat(holders()).containsExactlyInAnyOrder("FAKE-A", "-1");
    }

    @Test
    void shouldLeaveTheUnclaimedList_whenTheRecipientIsKnownAtTheNextDelivery() throws Exception {
        receive(report("FAKE-1").xml());
        receive(report("FAKE-1").to("D888888").xml());
        practitioner("FAKE-B", "888888");

        // Sent again with another message number, so that it is not an exact duplicate.
        receive(report("FAKE-1").to("D888888").xml().replace("<MessageUniqueID>", "<MessageUniqueID>FAKE-2-"));

        assertThat(unclaimedReports()).isEmpty();
        assertThat(holders()).containsExactlyInAnyOrder("FAKE-A", "FAKE-B");
        assertThat(onlyDocument().getUnmatchedProviders()).isNull();
    }

    @Test
    void shouldLeaveTheUnclaimedList_whenStaffAssignTheReport() throws Exception {
        receive(report("FAKE-1").to("D888888").xml());
        receive(report("FAKE-1").xml());

        inTransaction(() -> routing.assignProvider(onlyDocument().getId(), "FAKE-B", "FAKE-CLERK"));

        assertThat(unclaimedReports()).isEmpty();
        assertThat(holders()).containsExactlyInAnyOrder("FAKE-A", "FAKE-B");
        assertThat(onlyDocument().getUnmatchedProviders()).isNull();
    }

    @Test
    void shouldStayUnclaimed_whenAHolderForwardsOrSignsOffTheReport() throws Exception {
        receive(report("FAKE-1").xml());
        receive(report("FAKE-1").to("D888888").xml());
        int id = onlyDocument().getId();

        inTransaction(() -> routing.assignProvider(id, "FAKE-B", "FAKE-A"));
        inTransaction(() -> routing.setSignedOff(id, "FAKE-A", 1, new Date(0)));
        inTransaction(() -> routing.setSignedOff(id, "FAKE-C", 1, new Date(0)));

        assertThat(unclaimedReports()).containsExactly(id);
        assertThat(holders()).containsExactlyInAnyOrder("FAKE-A", "FAKE-B", "FAKE-C", "-1");
    }

    @Test
    void shouldStayUnclaimed_whenStaffAssignOneProviderForTwoUnknownRecipients() throws Exception {
        receive(report("FAKE-1").to("D888888").xml());
        receive(report("FAKE-1").to("D777777").xml());
        int id = onlyDocument().getId();

        inTransaction(() -> routing.assignProvider(id, "FAKE-B", "FAKE-CLERK"));
        assertThat(unclaimedReports()).containsExactly(id);

        inTransaction(() -> assertThat(routing.dismissUnknownRecipients(id)).isTrue());
        assertThat(unclaimedReports()).isEmpty();
        assertThat(holders()).containsExactly("FAKE-B");
        assertThat(onlyDocument().getUnmatchedProviders()).isNull();
    }

    @Test
    void shouldStayUnclaimed_whenNobodyHoldsTheReportThatStaffDismiss() throws Exception {
        receive(report("FAKE-1").to("D888888").xml());

        inTransaction(() -> assertThat(routing.dismissUnknownRecipients(onlyDocument().getId())).isFalse());

        assertThat(unclaimedReports()).hasSize(1);
        assertThat(onlyDocument().getUnmatchedProviders()).startsWith("D888888");
    }

    @Test
    void shouldLeaveTheUnclaimedList_whenAProviderSignsOffAReportThatNobodyHolds() throws Exception {
        receive(report("FAKE-1").to("D888888").xml());

        inTransaction(() -> routing.setSignedOff(onlyDocument().getId(), "FAKE-C", 1, new Date(0)));

        assertThat(unclaimedReports()).isEmpty();
        assertThat(holders()).containsExactly("FAKE-C");
        assertThat(onlyDocument().getUnmatchedProviders()).isNull();
    }

    @Test
    @DisplayName("a report that staff took out of a chart stays out of it when the next version arrives")
    void shouldLeaveTheOriginalOutOfTheChart_whenStaffRemovedItFromThere() throws Exception {
        patient(CHART, "FAKE-Last", "1985-06-15", "F", "9999999999");
        receive(report("FAKE-1").xml());
        Integer original = onlyDocument().getId();
        assertThat(chartsOf(original)).containsExactly(CHART);
        assertThat(staff.removeDemographic(user, original.toString()).success()).isTrue();

        receive(report("FAKE-1").withStatus("C").xml());

        HRMDocument next = newestDocument();
        assertThat(next.getParentReport()).isEqualTo(original);
        assertThat(chartsOf(next.getId())).containsExactly(CHART);
        assertThat(chartsOf(original)).isEmpty();
        assertThat(correctionShownWith(next)).isEqualTo(new ChartCorrection(false, "", ""));
    }

    @Test
    void shouldFileTheOriginalWithTheCorrectedPatient_whenStaffRemovedItFromAnotherChart() throws Exception {
        patient(CHART, "FAKE-Last", "1985-06-15", "F", "9999999999");
        patient(OTHER_CHART, "FAKE-Right", "1990-02-03", "F", "8888888888");
        receive(report("FAKE-1").xml());
        Integer original = onlyDocument().getId();
        assertThat(staff.removeDemographic(user, original.toString()).success()).isTrue();

        receive(report("FAKE-1").of("FAKE", "FAKE-Right", "1990-02-03", "8888888888").xml());

        assertThat(newestDocument().getParentReport()).isEqualTo(original);
        assertThat(chartsOf(newestDocument().getId())).containsExactly(OTHER_CHART);
        assertThat(chartsOf(original)).containsExactly(OTHER_CHART);
        assertThat(correctionShownWith(newestDocument())).isNull();
    }

    @ParameterizedTest(name = "result status {0}")
    @CsvSource({"C", "D"})
    @DisplayName("a report that staff moved to the right chart is linked to its next version")
    void shouldLinkTheNextVersion_whenStaffMovedTheReportToAnotherChart(String status) throws Exception {
        patient(CHART, "FAKE-Last", "1985-06-15", "F", "9999999999");
        patient(OTHER_CHART, "FAKE-Right", "1990-02-03", "F", "8888888888");
        receive(report("FAKE-1").xml());
        Integer original = onlyDocument().getId();
        assertThat(staff.assignDemographic(user, original.toString(), "" + OTHER_CHART).success()).isTrue();

        receive(report("FAKE-1").withStatus(status).xml());

        HRMDocument next = newestDocument();
        assertThat(next.getParentReport()).isEqualTo(original);
        assertThat(chartsOf(next.getId())).containsExactly(CHART);
        assertThat(chartsOf(original)).containsExactly(OTHER_CHART);
        assertThat(correctionShownWith(next)).isEqualTo(new ChartCorrection(true, "" + OTHER_CHART, "FAKE-Right, FAKE"));

        when(security.isAllowedAccessToPatientRecord(user, OTHER_CHART)).thenReturn(false);
        assertThat(correctionShownWith(next)).as("a chart the reader may not open")
                .isEqualTo(new ChartCorrection(true, "", ""));
        when(security.isAllowedAccessToPatientRecord(user, OTHER_CHART)).thenReturn(true);
        assertThat(staff.assignDemographic(user, next.getId().toString(), "" + OTHER_CHART).success()).isTrue();
        assertThat(correctionShownWith(next)).as("both versions in one chart").isNull();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "another patient,       FAKE-Third, 1970-01-01, 7777777777, F",
            "another name,          FAKE-Third, 1985-06-15, 9999999999, F",
            "another sex,           FAKE-Last,  1985-06-15, 9999999999, M",
            "another birth date,    FAKE-Last,  1970-01-01, 9999999999, F",
            "another health number, FAKE-Last,  1985-06-15, 7777777777, F"})
    @DisplayName("a report number used again is no version of a moved report when a patient detail differs")
    void shouldKeepTwoReports_whenAPatientDetailDiffersFromTheMovedReport(
            String description, String lastName, String birthDate, String healthNumber, String sex) throws Exception {
        patient(CHART, "FAKE-Last", "1985-06-15", "F", "9999999999");
        patient(OTHER_CHART, "FAKE-Right", "1990-02-03", "F", "8888888888");
        receive(report("FAKE-1").xml());
        Integer original = onlyDocument().getId();
        assertThat(staff.assignDemographic(user, original.toString(), "" + OTHER_CHART).success()).isTrue();
        patient(4713, lastName, birthDate, sex, healthNumber);

        receive(report("FAKE-1").of("FAKE-First", lastName, birthDate, healthNumber).withStatus("C").xml()
                .replace("<Gender>F", "<Gender>" + sex));

        assertThat(chartsOf(newestDocument().getId())).containsExactly(4713);
        assertThat(newestDocument().getParentReport()).isNull();
    }

    /** What the report page says about a chart that staff corrected. */
    /** A search by date reads the stored date, which must not be taken for one that the hospital gave. */
    @Test
    void shouldFindTheReportByTheTimeOfReceipt_whenTheHospitalGaveNoDate() throws Exception {
        Date received = Date.from(Instant.parse("2026-12-20T12:00:00Z"));

        receive(report("FAKE-1").xml().replaceFirst("<EventDateTime>.*</EventDateTime>", ""));

        HRMDocument stored = onlyDocument();
        assertThat(routes.findForInbox(null, List.of(), null, received, received, 2, 2, false, null, null, null, List.of()))
                .extracting(HRMDocumentToProvider::getHrmDocumentId).containsExactly(stored.getId());
        HRMReport file = new HRMReport(HRMReportParser.unmarshal(
                Files.newInputStream(documentDirectory.resolve(stored.getReportFile()))), stored.getReportFile());
        assertThat(pageOf(stored, file).reportDateDisplay()).isEmpty();
    }

    private ChartCorrection correctionShownWith(HRMDocument stored) {
        return pageOf(stored, mock(HRMReport.class)).chartCorrection();
    }

    private HrmReportDisplayViewModel pageOf(HRMDocument stored, HRMReport file) {
        var assembler = new HrmReportDisplayViewModelAssembler(documents, patientLinks, routes, null, null, null, null,
                patients, providers, new HrmVersionService(documents, patientLinks, security), security);
        return assembler.assemble(user, new HrmReportDisplayRequest(stored.getId(), null, null, false, true, null, null),
                stored, file, patientLinks.findByHrmDocumentId(stored.getId()), Locale.ENGLISH);
    }

    private void patient(int chart, String lastName, String birthDate, String sex, String healthNumber) {
        Demographic patient = new Demographic();
        patient.setDemographicNo(chart);
        patient.setFirstName("FAKE");
        patient.setLastName(lastName);
        patient.setYearOfBirth(birthDate.substring(0, 4));
        patient.setMonthOfBirth(birthDate.substring(5, 7));
        patient.setDateOfBirth(birthDate.substring(8));
        patient.setSex(sex);
        when(patients.searchDemographicByHIN(healthNumber)).thenReturn(List.of(patient));
        when(patients.getDemographicById(chart)).thenReturn(patient);
    }

    private List<Integer> chartsOf(Integer report) {
        return patientLinks.findByHrmDocumentId(report).stream().map(HRMDocumentToDemographic::getDemographicNo).toList();
    }

    /** ID and status of every stored version, in the order in which the report page lists them. */
    private List<String> versionsNewestFirst() {
        return new HrmVersionService(documents, patientLinks, security)
                .newestFirst(all("SELECT d FROM HRMDocument d", HRMDocument.class)).stream()
                .map(stored -> stored.getId() + " " + stored.getReportStatus()).toList();
    }

    private static String sent(String messageDate, Report report) {
        return withMessageId(messageDate + "05000^FAKE^FAKE^MR^1^" + messageDate + "^P", report);
    }

    private static String withMessageId(String messageId, Report report) {
        return report.xml().replaceFirst("<MessageUniqueID>.*</MessageUniqueID>",
                "<MessageUniqueID>" + messageId + "</MessageUniqueID>");
    }

    private HRMDocument newestDocument() {
        return all("SELECT d FROM HRMDocument d ORDER BY d.id", HRMDocument.class).getLast();
    }

    private List<Integer> unclaimedReports() {
        return documents.query(null, true, false, false, 0, 10, null, null).stream().map(HRMDocument::getId).toList();
    }

    private List<String> holders() {
        return all("SELECT r.providerNo FROM HRMDocumentToProvider r", String.class);
    }

    private void inTransaction(Runnable work) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> work.run());
    }

    /** Puts one report on the hospital server and receives it. */
    private HrmIngestionResult receive(String xml) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/ECB/PKCS5Padding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(HexFormat.of().parseHex(KEY), "AES"));
        byte[] encrypted = cipher.doFinal(xml.getBytes(StandardCharsets.UTF_8));
        server.put("FAKE-report.enc", encrypted);
        return pipeline.ingestRemoteFile(hospital, "Test",
                new HrmRemoteFile("FAKE-report.enc", encrypted.length, 1_700_000_000L), KEY, MAXIMUM_SIZE, true, 1L);
    }

    private void practitioner(String providerNo, String licence) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setStatus("1");
        when(providers.getProvider(providerNo)).thenReturn(provider);
        when(providers.getProvidersByPractitionerNo(licence)).thenReturn(List.of(provider));
    }

    private HRMDocument onlyDocument() {
        List<HRMDocument> stored = all("SELECT d FROM HRMDocument d", HRMDocument.class);
        assertThat(stored).hasSize(1);
        return stored.getFirst();
    }

    private <T> List<T> all(String jpql, Class<T> type) {
        return entityManager.createQuery(jpql, type).getResultList();
    }

    private <T> T bind(T dao) {
        // The provider route repository hides the field of its base class with one of its own.
        ReflectionTestUtils.setField(dao, "entityManager", entityManager);
        ReflectionTestUtils.setField(dao, AbstractDaoImpl.class, "entityManager", entityManager, EntityManager.class);
        return dao;
    }

    private static Report report(String number) {
        return new Report(number, "FAKE-First", "FAKE-Last", "<cdsd:FullDate>1985-06-15</cdsd:FullDate>",
                "9999999999", "D123456", "2026-12-01", "S");
    }

    /** One hospital report; {@code birthDate} is the XML of a full or partial date, or {@code null}. */
    private record Report(String number, String firstName, String lastName, String birthDate, String healthNumber,
            String deliverTo, String eventDate, String status) {

        Report to(String recipient) {
            return new Report(number, firstName, lastName, birthDate, healthNumber, recipient, eventDate, status);
        }

        Report withStatus(String newStatus) {
            return new Report(number, firstName, lastName, birthDate, healthNumber, deliverTo, eventDate, newStatus);
        }

        /** The same report for another patient; {@code birth} is a year, a month or a day. */
        Report of(String first, String last, String birth, String healthCardNumber) {
            String precision = birth.length() == 4 ? "YearOnly" : birth.length() == 7 ? "YearMonth" : "FullDate";
            return new Report(number, first, last, "<cdsd:" + precision + ">" + birth + "</cdsd:" + precision + ">",
                    healthCardNumber, deliverTo, eventDate, status);
        }

        String xml() {
            return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                    + "<OmdCds xmlns=\"cds\" xmlns:cdsd=\"cds_dt\"><PatientRecord><Demographics>"
                    + "<Names><cdsd:LegalName namePurpose=\"L\"><cdsd:FirstName><cdsd:Part>" + firstName
                    + "</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType></cdsd:FirstName><cdsd:LastName><cdsd:Part>" + lastName
                    + "</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType></cdsd:LastName></cdsd:LegalName></Names>"
                    + (birthDate == null ? "" : "<DateOfBirth>" + birthDate + "</DateOfBirth>")
                    + (healthNumber == null ? "" : "<HealthCard><cdsd:Number>" + healthNumber + "</cdsd:Number>"
                            + "<cdsd:Version>AB</cdsd:Version><cdsd:ProvinceCode>CA-ON</cdsd:ProvinceCode></HealthCard>")
                    + "<Gender>F</Gender><UniqueVendorIdSequence>1</UniqueVendorIdSequence>"
                    + "<PersonStatusCode>A</PersonStatusCode></Demographics><ReportsReceived>"
                    + "<Media>Download</Media><Format>Text</Format><FileExtensionAndVersion>.txt</FileExtensionAndVersion>"
                    + "<Content><cdsd:TextContent>FAKE body " + number + " " + status + "</cdsd:TextContent></Content>"
                    + "<Class>Medical Records Report</Class><SubClass>Discharge Summary</SubClass>"
                    + "<EventDateTime><cdsd:FullDate>" + eventDate + "</cdsd:FullDate></EventDateTime>"
                    + "<SendingFacility>FAKE</SendingFacility><SendingFacilityReportNumber>" + number
                    + "</SendingFacilityReportNumber><ResultStatus>" + status + "</ResultStatus></ReportsReceived>"
                    + "<TransactionInformation><MessageUniqueID>FAKE-MSG-" + number + "-" + deliverTo + "</MessageUniqueID>"
                    + "<DeliverToUserID>" + deliverTo + "</DeliverToUserID><Provider><cdsd:FirstName>FAKE-Clin</cdsd:FirstName>"
                    + "<cdsd:LastName>FAKE-Doc</cdsd:LastName></Provider></TransactionInformation></PatientRecord></OmdCds>\n";
        }
    }

    /** The database, with a connection that can fail at the moment of a commit. */
    private static final class CommitWithoutReply implements PlatformTransactionManager {

        private PlatformTransactionManager real;
        private boolean refuseCommit;
        private boolean replyLost;
        private boolean databaseGone;
        private boolean failed;

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) throws TransactionException {
            if (failed && databaseGone) {
                throw new DataAccessResourceFailure();
            }
            return real.getTransaction(definition);
        }

        @Override
        public void commit(TransactionStatus status) throws TransactionException {
            if (status.isNewTransaction() && refuseCommit) {
                refuseCommit = false;
                real.rollback(status);
                throw new DataAccessResourceFailure();
            }
            real.commit(status);
            if (status.isNewTransaction() && replyLost) {
                replyLost = false;
                failed = true;
                throw new DataAccessResourceFailure();
            }
        }

        @Override
        public void rollback(TransactionStatus status) throws TransactionException {
            real.rollback(status);
        }
    }

    private static final class DataAccessResourceFailure extends DataAccessResourceFailureException {
        private static final long serialVersionUID = 1L;

        DataAccessResourceFailure() {
            super("FAKE connection lost");
        }
    }
}
