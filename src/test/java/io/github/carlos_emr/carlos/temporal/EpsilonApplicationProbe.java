/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.EpsilonHandler;
import io.github.carlos_emr.carlos.test.base.MariaDbTestUrl;
import io.github.carlos_emr.carlos.util.persistence.OscarMySQL5Dialect;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MariaDbCompatibilityDriver;
import io.github.carlos_emr.carlos.utility.OscarTrackingBasicDataSource;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.config.TypedStringValue;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;
import org.springframework.orm.jpa.vendor.Database;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.util.FileSystemUtils;
import org.springframework.web.context.support.GenericWebApplicationContext;

/** Isolate the process-wide rehearsal settings and static Spring lookups from the rest of the native suite. */
final class EpsilonApplicationProbe {
    private static final int PATIENT = 93317;
    private static final String PROVIDER = "970823";
    private static final String ZONE = "America/Toronto";

    private EpsilonApplicationProbe() {}

    /** Seed only the chart, ordering provider and local flowsheet mapping. */
    static void prepare(TemporalPilotDao dao) throws SQLException {
        dao.write(jdbc -> jdbc.prepareStatement("""
                INSERT INTO provider(provider_no,first_name,last_name,ohip_no,status,lastUpdateDate)
                VALUES(?,'Synthetic','Ordering',?,'1',CURRENT_TIMESTAMP)
                """), PROVIDER, PROVIDER);
        dao.write(jdbc -> jdbc.prepareStatement("""
                INSERT INTO demographic(demographic_no,last_name,first_name,year_of_birth,month_of_birth,
                    date_of_birth,sex,hin,provider_no,lastUpdateDate)
                VALUES(?,'Synthetic','Patient','1980','01','15','F','TEST000001',?,CURRENT_TIMESTAMP)
                """), PATIENT, PROVIDER);
        dao.write(jdbc -> jdbc.prepareStatement("""
                INSERT INTO measurementType(type,typeDisplayName,typeDescription,measuringInstruction,validation,createDate)
                VALUES('EPRB','Probe','Synthetic','Synthetic','',CURRENT_TIMESTAMP)
                """));
        dao.write(jdbc -> jdbc.prepareStatement("INSERT INTO measurementMap(loinc_code,ident_code,name,lab_type)"
                + " VALUES('EPRB-TEST','EPRB','Probe','FLOWSHEET')"));
        dao.write(jdbc -> jdbc.prepareStatement("INSERT INTO measurementMap(loinc_code,ident_code,name,lab_type)"
                + " VALUES('EPRB-TEST','EPS-TEST','Probe','PATHL7')"));
    }

    static void upload(String database, UUID generation, byte[] key) throws Exception {
        Path dir = Files.createTempDirectory("epsilon-application-").toAbsolutePath();
        try {
            Path keyFile = Files.write(Files.createTempFile(dir, "run-", ".key"), key);
            Path log = dir.resolve("application.log");
            Path documents = Files.createDirectory(dir.resolve("documents"));
            var command = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                    "-Duser.timezone=" + ZONE, "-Xmx720m", "-XX:ActiveProcessorCount=2", "-XX:TieredStopAtLevel=1",
                    "-Djava.awt.headless=true", "-Dnet.bytebuddy.experimental=true",
                    "-Djdk.attach.allowAttachSelf=true", "-XX:+EnableDynamicAgentLoading", "-cp",
                    System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                    EpsilonApplicationProbe.class.getName(), documents.toString());
            var env = command.environment();
            env.keySet().removeIf(name -> name.startsWith("CARLOS_TEMPORAL_"));
            env.put("CARLOS_TZ", ZONE);
            env.put("CARLOS_TEMPORAL_ZONE", ZONE);
            env.put("CARLOS_TEMPORAL_REHEARSAL", database);
            env.put("CARLOS_TEMPORAL_KEY_FILE", keyFile.toString());
            env.put("CARLOS_TEMPORAL_RUN", generation.toString());
            env.put("CARLOS_TEMPORAL_REVISION", "1");
            env.put("CARLOS_TEMPORAL_SNAPSHOT", "0".repeat(64));
            env.put("CARLOS_TEMPORAL_ACTOR", "native-probe");
            env.put("CARLOS_TEMPORAL_BUILD", "1".repeat(40));
            var application = command.redirectErrorStream(true).redirectOutput(log.toFile()).start();
            try {
                assertThat(application.waitFor(5, TimeUnit.MINUTES)).as("EPSILON application completed").isTrue();
                assertThat(application.exitValue()).as("EPSILON application%n%s", Files.readString(log)).isZero();
            } finally {
                if (application.isAlive()) application.destroyForcibly().waitFor();
            }
        } finally {
            FileSystemUtils.deleteRecursively(dir);
        }
    }

    /** This process opens only the parent test's already migrated and verified catalog. */
    public static void main(String[] args) throws Exception {
        Path documents = Path.of(args[0]);
        String database = System.getenv("CARLOS_TEMPORAL_REHEARSAL");
        assertThat(database).matches("temporal_rehearsal_jdbc_[a-f0-9]{32}");
        String server = MariaDbTestUrl.requireServerUrl(System.getenv("CARLOS_TEST_MARIADB_URL"));
        String url = server + database + "?connectionCollation=utf8mb4_general_ci&zeroDateTimeBehavior=ROUND"
                + "&connectionTimeZone=" + ZONE + "&forceConnectionTimeZoneToSession=true";
        var properties = CarlosProperties.getInstance();
        properties.setProperty("cds.import.clinicalZone", ZONE);
        properties.setProperty("cds.export.clinicalZone", ZONE);
        properties.setProperty("DOCUMENT_DIR", documents.toString());
        try (var context = new GenericWebApplicationContext(new MockServletContext())) {
            new XmlBeanDefinitionReader(context).loadBeanDefinitions("classpath:test-context-full.xml");
            // The upload and filing services use only a subset of the full test context.
            for (String name : context.getBeanDefinitionNames()) {
                context.getBeanDefinition(name).setLazyInit(true);
            }
            var pool = context.getBeanDefinition("dataSource");
            pool.setBeanClassName(OscarTrackingBasicDataSource.class.getName());
            pool.getPropertyValues().add("driverClassName", MariaDbCompatibilityDriver.class.getName())
                    .add("url", url).add("username", System.getenv().getOrDefault("CARLOS_TEST_MARIADB_USER", "root"))
                    .add("password", System.getenv().getOrDefault("CARLOS_TEST_MARIADB_PASSWORD", ""))
                    .add("connectionInitSqls", List.of("SET SESSION sql_mode=''"));
            context.getBeanDefinition("databaseInitializer").getPropertyValues().add("enabled", false);
            var adapter = new HibernateJpaVendorAdapter();
            adapter.setDatabase(Database.MYSQL);
            adapter.setGenerateDdl(false);
            context.getBeanDefinition("entityManagerFactory").getPropertyValues().add("jpaVendorAdapter", adapter);
            configureHibernate(context, "entityManagerFactory", "jpaProperties");
            configureHibernate(context, "sessionFactory", "hibernateProperties");
            context.refresh();
            SpringUtils.setBeanFactory(context);
            deliver(documents);
        }
    }

    private static void configureHibernate(GenericWebApplicationContext context, String bean, String property) {
        var definition = context.getBeanDefinition(bean);
        var declared = (Properties) definition.getPropertyValues().get(property);
        var settings = new Properties();
        declared.forEach((key, value) -> settings.setProperty(text(key), text(value)));
        settings.setProperty("hibernate.dialect", OscarMySQL5Dialect.class.getName());
        settings.setProperty("hibernate.hbm2ddl.auto", "none");
        settings.setProperty("hibernate.max_fetch_depth", "3");
        settings.setProperty("hibernate.show_sql", "false");
        definition.getPropertyValues().add(property, settings);
    }

    private static String text(Object value) {
        return value instanceof TypedStringValue typed ? typed.getValue() : value.toString();
    }

    private static String report(String accession, String clock) {
        return "MSH|^~\\&|SYNTHETIC||||20250703120000-0400||ORU^R01|" + accession + "|P|2.3\r"
                + "PID|1|TEST000001|93317||Synthetic^Patient||19800115|F\r"
                + "OBR|1|" + accession + "||PANEL^Panel|R|20250702120000-0400|20250701103000-0400"
                + "|||||||||" + PROVIDER + "^Ordering^Synthetic|||||||||F\r"
                + "OBX|1|NM|EPS-TEST^Probe||9.7|mg||N|||F|||" + clock + "\r";
    }

    private static void deliver(Path documents) throws Exception {
        String filed = report("EPS-PROBE-1", "20250701123456-0400");
        String held = report("EPS-PROBE-2", "20250701123456.1250-0400");
        // Reject the second message after the first has already been routed in the same transaction.
        String rejected = filed + held.replace("|F|||", "|F||R|");
        assertThatThrownBy(() -> store(documents, rejected)).isInstanceOf(IllegalStateException.class)
                .hasMessage("EPSILON rehearsal upload rejected");
        try (var workers = Executors.newFixedThreadPool(2)) {
            var start = new CyclicBarrier(2);
            java.util.concurrent.Callable<FileUploadCheck.StoreOutcome> upload = () -> {
                start.await(15, TimeUnit.SECONDS);
                return store(documents, filed + held);
            };
            var first = workers.submit(upload);
            var second = workers.submit(upload);
            assertThat(List.of(first.get(60, TimeUnit.SECONDS), second.get(60, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(FileUploadCheck.StoreOutcome.STORED,
                            FileUploadCheck.StoreOutcome.ALREADY_RECORDED);
        }
        try (var files = Files.list(documents)) {
            assertThat(files.filter(path -> path.toString().endsWith(".hl7"))).hasSize(1);
        }
    }

    private static FileUploadCheck.StoreOutcome store(Path documents, String body) throws Exception {
        var actor = new Security();
        actor.setProviderNo(PROVIDER);
        actor.setUserName("synthetic-uploader");
        var session = new MockHttpSession();
        LoggedInInfo.setLoggedInInfoIntoSession(session, new LoggedInInfo(session, null,
                SpringUtils.getBean(ProviderDao.class).getProvider(PROVIDER), actor, Locale.CANADA));
        var info = LoggedInInfo.getLoggedInInfoFromSession(session);
        var saved = Files.writeString(Files.createTempFile(documents, "upload-", ".hl7"), body, UTF_8);
        return FileUploadCheck.storeSavedFileIfNew(saved.toFile(), documents.toFile(), "synthetic.hl7",
                info.getLoggedInProviderNo(), id -> new EpsilonHandler().parse(info, "synthetic", saved.toString(),
                        id, "127.0.0.1") != null);
    }

    /** Run after the application exits, on a new, read-only connection outside both persistence contexts. */
    static void verify(TemporalPilotDao read) throws SQLException {
        assertThat(read.rows(jdbc -> jdbc.prepareStatement("SELECT provider_no FROM fileUploadCheck WHERE filename='synthetic.hl7'"),
                r -> r.getString(1))).containsExactly(PROVIDER);
        var reports = read.rows(jdbc -> jdbc.prepareStatement("""
                SELECT t.lab_no FROM lab_temporal_report t
                JOIN providerLabRouting p ON p.lab_no=t.lab_no AND p.lab_type='HL7' AND p.provider_no=?
                WHERE t.run_id=? AND t.patient_no=? AND t.evidence_kind='FILE' ORDER BY t.message_no
                """), r -> r.getInt(1), PROVIDER, read.run, PATIENT);
        assertThat(reports).hasSize(2);
        assertThat(read.rows(jdbc -> jdbc.prepareStatement("SELECT disposition FROM lab_temporal_attempt WHERE run_id=? AND patient_no=? ORDER BY lab_no"),
                r -> r.getString(1), read.run, PATIENT)).containsExactly("FILED", "HELD");
        assertThat(read.rows(jdbc -> jdbc.prepareStatement("SELECT lab_no FROM labMeasurementFilingQueue"), r -> r.getInt(1))).isEmpty();
        assertThat(read.rows(jdbc -> jdbc.prepareStatement("""
                SELECT t.lab_no,m.type,m.dataField,m.dateObserved FROM measurements m
                LEFT JOIN lab_measurement_time t ON t.measurement_id=m.id AND t.run_id=?
                WHERE m.demographicNo=?
                """), r -> List.of(r.getInt(1), r.getString(2), r.getString(3), r.getString(4)), read.run, PATIENT))
                .containsExactly(List.of(reports.getFirst(), "EPRB", "9.7", "2025-07-01 12:34:56"));
        var history = read.observations(PATIENT, Set.copyOf(reports));
        assertThat(history.rows()).extracting(TemporalObservationHistory.Observation::lab)
                .containsExactly(reports.getLast(), reports.getFirst());
        assertThat(history.rows().getFirst().held()).isTrue();
        assertThat(history.rows().getFirst().display(read.settings.clinic().zone())).isEqualTo("2025-07-01T12:34:56.1250-04:00");
        assertThat(history.unambiguousLatest(true)).isEmpty();
        assertThat(history.rows().getLast().held()).isFalse();
        assertThat(history.rows().getLast().instant()).contains(Instant.parse("2025-07-01T16:34:56Z"));
        assertThat(read.observations(PATIENT + 1, Set.copyOf(reports)).rows()).isEmpty();
    }
}
