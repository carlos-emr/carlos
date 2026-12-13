/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.service.FieldNoteDateRange;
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
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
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

    /** Seed only the charts, ordering provider and local flowsheet mapping. */
    static void prepare(TemporalPilotDao dao) throws SQLException {
        dao.write(jdbc -> jdbc.prepareStatement("""
                INSERT INTO provider(provider_no,first_name,last_name,ohip_no,status,lastUpdateDate)
                VALUES(?,'Synthetic','Ordering',?,'1',CURRENT_TIMESTAMP)
                """), PROVIDER, PROVIDER);
        for (int patient : List.of(1, 2, PATIENT)) {
            dao.write(jdbc -> jdbc.prepareStatement("""
                    INSERT INTO demographic(demographic_no,last_name,first_name,year_of_birth,month_of_birth,
                        date_of_birth,sex,hin,provider_no,lastUpdateDate)
                    VALUES(?,'Synthetic','Patient','1980','01','15','F',?,?,CURRENT_TIMESTAMP)
                    """), patient, healthNumber(patient), PROVIDER);
        }
        dao.write(jdbc -> jdbc.prepareStatement("INSERT INTO measurementMap(loinc_code,ident_code,name,lab_type)"
                + " VALUES('EPRB-TEST','EPRB','Probe','FLOWSHEET')"));
        dao.write(jdbc -> jdbc.prepareStatement("INSERT INTO measurementMap(loinc_code,ident_code,name,lab_type)"
                + " VALUES('EPRB-TEST','EPS-TEST','Probe','PATHL7')"));
        for (String target : List.of("EPRB", "EALT")) {
            dao.write(jdbc -> jdbc.prepareStatement("""
                    INSERT INTO measurementType(type,typeDisplayName,typeDescription,measuringInstruction,validation,createDate)
                    VALUES(?,'Probe','Synthetic','Synthetic','',CURRENT_TIMESTAMP)
                    """), target);
            dao.write(jdbc -> jdbc.prepareStatement("INSERT INTO measurementMap(loinc_code,ident_code,name,lab_type)"
                    + " VALUES('EPRB-MIX',?,'Probe','FLOWSHEET')"), target);
        }
        dao.write(jdbc -> jdbc.prepareStatement("INSERT INTO measurementMap(loinc_code,ident_code,name,lab_type)"
                + " VALUES('EPRB-MIX','EPS-MIX','Probe','PATHL7')"));
    }

    private static String healthNumber(int patient) {
        return String.format(Locale.ROOT, "TEST%06d", patient);
    }

    record Sample(String id, int patient, int order, int observation, String raw) {}

    static List<Sample> cases(List<String> inputs, Optional<ZoneId> sender) {
        String zone = sender.map(ZoneId::getId).orElse("-");
        return inputs.stream().map(line -> line.split("\t")).filter(fields -> fields[6].equals(zone))
                .map(fields -> new Sample(fields[0], Integer.parseInt(fields[1].substring(1)),
                        Integer.parseInt(fields[2]), Integer.parseInt(fields[3]), fields[5])).toList();
    }

    static void upload(String database, UUID generation, byte[] key, Optional<ZoneId> sender,
                       List<Sample> cases) throws Exception {
        Path dir = Files.createTempDirectory("epsilon-application-").toAbsolutePath();
        try {
            Path keyFile = Files.write(Files.createTempFile(dir, "run-", ".key"), key);
            Path log = dir.resolve("application.log");
            var batch = new StringBuilder();
            for (var sample : cases) batch.append(report(sample, "9"));
            Files.writeString(dir.resolve("matrix.hl7"), batch, UTF_8);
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
            sender.ifPresent(zone -> env.put("CARLOS_TEMPORAL_SENDER", zone.getId()));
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

    /** Pad earlier ordinals with lossless final results. OBR-7 is absent in the oracle fixtures. */
    private static String report(Sample sample, String value) {
        String accession = "EPS-" + sample.id();
        var body = new StringBuilder("MSH|^~\\&|SYNTHETIC||||20250703120000-0400||ORU^R01|")
                .append(accession).append("|P|2.3\rPID|1|").append(healthNumber(sample.patient()))
                .append('|').append(sample.patient()).append("||Synthetic^Patient||19800115|F\r");
        for (int order = 1; order <= sample.order(); order++) {
            body.append("OBR|").append(order).append('|').append(accession)
                    .append("||PANEL^Panel|R|20250702120000-0400||||||||||")
                    .append(PROVIDER).append("^Ordering^Synthetic|||||||||F\r");
            for (int obx = 1; obx <= (order == sample.order() ? sample.observation() : 1); obx++) {
                String clock = order == sample.order() && obx == sample.observation()
                        ? sample.raw() : "20240701120000-0400";
                body.append("OBX|").append(obx).append("|NM|EPS-TEST^Probe||").append(value).append("|mg||N|||F");
                if (!clock.equals("-")) body.append("|||").append(clock);
                body.append('\r');
            }
        }
        return body.toString();
    }

    private static void deliver(Path documents) throws Exception {
        String matrix = Files.readString(documents.resolveSibling("matrix.hl7"), UTF_8);
        if (TemporalRehearsal.configured().sender().isPresent()) {
            assertThat(store(documents, matrix)).isEqualTo(FileUploadCheck.StoreOutcome.STORED);
            return;
        }
        String filed = report(new Sample("PROBE-1", PATIENT, 1, 1, "20250701123456-0400"), "9.7");
        String held = report(new Sample("PROBE-2", PATIENT, 1, 1, "20250701123456.1250-0400"), "9.7");
        var replay = new Sample("REPLAY", 2, 1, 1, "20250701123456-0400");
        String original = report(replay, "9.7");
        // Reject the second message after the first has already been routed in the same transaction.
        String rejected = filed + held.replace("|F|||", "|F||R|");
        assertThatThrownBy(() -> store(documents, rejected)).isInstanceOf(IllegalStateException.class)
                .hasMessage("EPSILON rehearsal upload rejected");
        try (var workers = Executors.newFixedThreadPool(2)) {
            var start = new CyclicBarrier(2);
            java.util.concurrent.Callable<FileUploadCheck.StoreOutcome> upload = () -> {
                start.await(15, TimeUnit.SECONDS);
                return store(documents, filed + held + matrix + original);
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
        // A different file checksum can cover an old report. Exercise a standalone copy
        // and a new transmission of the same original after a successful correction.
        assertThat(store(documents, report(replay, "8.1"))).isEqualTo(FileUploadCheck.StoreOutcome.STORED);
        assertThat(store(documents, original)).isEqualTo(FileUploadCheck.StoreOutcome.STORED);
        String resent = original.replace("20250703120000", "20250704120000")
                .replace("ORU^R01|EPS-REPLAY|", "ORU^R01|RESEND|");
        assertThat(store(documents, resent)).isEqualTo(FileUploadCheck.StoreOutcome.STORED);
        // Separate commits for two replacements of the already filed accession. The first
        // observation is valid in each. The second has either zero or two destinations.
        for (String code : List.of("EPS-NONE", "EPS-MIX")) {
            String replacement = report(new Sample("PROBE-1", PATIENT, 1, 1, "20250701130000-0400"), "8.1")
                    + "OBX|2|NM|" + code + "^Probe||8.2|mg||N|||F|||20250701130100-0400\r";
            assertThat(store(documents, replacement)).isEqualTo(FileUploadCheck.StoreOutcome.STORED);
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
    static List<String> verify(TemporalPilotDao read, List<Sample> cases, List<TemporalPilotDao.Source> delivered)
            throws SQLException {
        boolean controls = read.settings.sender().isEmpty();
        assertThat(delivered).hasSize(cases.size() + (controls ? 8 : 0));
        var batch = controls ? delivered.subList(0, cases.size() + 3) : delivered;
        assertThat(batch).extracting(TemporalPilotDao.Source::file).containsOnly(delivered.getFirst().file());
        assertThat(delivered.stream().map(TemporalPilotDao.Source::file).distinct()).hasSize(controls ? 6 : 1);
        assertThat(read.<Integer>one(jdbc -> jdbc.prepareStatement(
                "SELECT COUNT(*) FROM fileUploadCheck WHERE provider_no=?"), r -> r.getInt(1), PROVIDER))
                .isEqualTo(controls ? 7 : 1);
        assertThat(read.rows(jdbc -> jdbc.prepareStatement("SELECT lab_no FROM labMeasurementFilingQueue"), r -> r.getInt(1))).isEmpty();
        if (controls) {
            verifyControls(read);
            verifyReplay(read, delivered.subList(batch.size() - 1, batch.size() + 3));
        }
        var rows = new ArrayList<String>();
        for (int i = 0; i < cases.size(); i++) {
            var sample = cases.get(i);
            var source = batch.get(i + (controls ? 2 : 0));
            assertThat(source.patient()).as(sample.id()).isEqualTo(sample.patient());
            var group = read.verify(source).group();
            var target = group.results().getLast();
            assertThat(target.values()).containsExactly("9");
            boolean filed = Set.of("local", "midnight").contains(sample.id());
            assertThat(read.rows(jdbc -> jdbc.prepareStatement("""
                    SELECT a.disposition FROM lab_temporal_attempt a
                    JOIN providerLabRouting p ON p.lab_no=a.lab_no AND p.lab_type='HL7' AND p.provider_no=?
                    WHERE a.run_id=? AND a.lab_no=? AND a.patient_no=?
                    """), r -> r.getString(1), PROVIDER, read.run, source.lab(), source.patient()))
                    .as(sample.id()).containsExactly(filed ? "FILED" : "HELD");
            assertThat(read.observations(source.patient(), Set.of(source.lab())).rows())
                    .as(sample.id()).hasSize(group.results().size()).allMatch(row -> row.held() != filed);
            assertThat(read.observations(3 - source.patient(), Set.of(source.lab())).rows()).isEmpty();
            rows.add(oracleRow(read, source.lab(), target));
        }
        return rows;
    }

    /** The independent oracle gets persisted keys and clocks, including the accession assigned by the parser. */
    private static String oracleRow(TemporalPilotDao read, int lab, EpsilonEnvelope.Result target) throws SQLException {
        return read.one(jdbc -> jdbc.prepareStatement("""
                SELECT e.patient_no,e.obr_no,e.obx_no,LOWER(HEX(e.token_hash)),e.disposition,e.source_precision,
                  e.offset_seconds,e.occurred_utc,t.sender_zone,i.accessionNum
                FROM lab_temporal_event e JOIN lab_temporal_report t
                  ON t.run_id=e.run_id AND t.lab_no=e.lab_no AND t.patient_no=e.patient_no
                JOIN hl7TextInfo i ON i.lab_no=t.lab_no AND i.id=t.report_id
                WHERE e.run_id=? AND e.lab_no=? AND e.event_role='OBSERVATION'
                ORDER BY e.obr_no DESC,e.obx_no DESC LIMIT 1
                """), r -> {
            Integer offset = r.getObject(7, Integer.class);
            var instant = Optional.ofNullable(r.getObject(8, LocalDateTime.class))
                    .map(time -> time.toInstant(ZoneOffset.UTC));
            assertThat(r.getString(10)).startsWith("EPS-");
            return String.join("\t", r.getString(10).substring(4), "P" + r.getInt(1), r.getString(2), r.getString(3),
                    Integer.toString(target.values().size()), Optional.ofNullable(target.clock().raw()).orElse("-"),
                    r.getString(9) == null ? "-" : r.getString(9), r.getString(4) == null ? "-" : r.getString(4),
                    r.getString(5), r.getString(6), offset == null ? "-" : offset == 0 ? "+00:00"
                            : ZoneOffset.ofTotalSeconds(offset).getId(),
                    instant.map(Object::toString).orElse("-"),
                    instant.map(time -> time.atZone(read.settings.clinic().zone()).toLocalDate().toString()).orElse("-"));
        }, read.run, lab);
    }

    private static void verifyReplay(TemporalPilotDao read, List<TemporalPilotDao.Source> deliveries) throws SQLException {
        var labs = deliveries.stream().map(TemporalPilotDao.Source::lab).toList();
        assertThat(read.rows(jdbc -> jdbc.prepareStatement("""
                SELECT a.lab_no,a.disposition FROM lab_temporal_attempt a JOIN hl7TextInfo i ON i.lab_no=a.lab_no
                WHERE a.run_id=? AND a.patient_no=2 AND i.accessionNum='EPS-REPLAY' ORDER BY a.lab_no
                """), row -> List.of(row.getInt(1), row.getString(2)), read.run))
                .containsExactly(List.of(labs.getFirst(), "FILED"), List.of(labs.get(1), "FILED"),
                        List.of(labs.get(2), "NOT_CURRENT"), List.of(labs.getLast(), "NOT_CURRENT"));
        assertThat(read.rows(jdbc -> jdbc.prepareStatement("""
                SELECT t.lab_no,m.dataField,d.dataField FROM lab_measurement_time t
                JOIN hl7TextInfo i ON i.lab_no=t.lab_no
                LEFT JOIN measurements m ON m.id=t.measurement_id
                LEFT JOIN measurementsDeleted d ON d.id=t.archive_id
                WHERE t.run_id=? AND t.patient_no=2 AND i.accessionNum='EPS-REPLAY' ORDER BY t.lab_no
                """), row -> java.util.Arrays.asList(row.getInt(1), row.getString(2), row.getString(3)), read.run))
                .containsExactly(java.util.Arrays.asList(labs.getFirst(), null, "9.7"),
                        java.util.Arrays.asList(labs.get(1), "8.1", null));
        assertThat(read.observations(2, Set.copyOf(labs)).unambiguousLatest(true))
                .map(TemporalObservationHistory.Observation::lab).contains(labs.get(1));
    }

    private static void verifyControls(TemporalPilotDao read) throws SQLException {
        var reports = read.rows(jdbc -> jdbc.prepareStatement("""
                SELECT t.lab_no FROM lab_temporal_report t
                JOIN providerLabRouting p ON p.lab_no=t.lab_no AND p.lab_type='HL7' AND p.provider_no=?
                WHERE t.run_id=? AND t.patient_no=? AND t.evidence_kind='FILE' ORDER BY t.lab_no
                """), r -> r.getInt(1), PROVIDER, read.run, PATIENT);
        assertThat(reports).hasSize(4);
        assertThat(read.rows(jdbc -> jdbc.prepareStatement("""
                SELECT i.lab_no FROM hl7TextInfo i JOIN lab_temporal_report t ON t.report_id=i.id
                WHERE t.run_id=? AND t.patient_no=? AND i.accessionNum='EPS-PROBE-1' ORDER BY i.lab_no
                """), r -> r.getInt(1), read.run, PATIENT))
                .containsExactly(reports.getFirst(), reports.get(2), reports.get(3));
        assertThat(read.rows(jdbc -> jdbc.prepareStatement("SELECT disposition FROM lab_temporal_attempt WHERE run_id=? AND patient_no=? ORDER BY lab_no"),
                r -> r.getString(1), read.run, PATIENT)).containsExactly("FILED", "HELD", "HELD", "HELD");
        assertThat(read.rows(jdbc -> jdbc.prepareStatement("SELECT id FROM measurementsDeleted WHERE demographicNo=?"),
                r -> r.getInt(1), PATIENT)).isEmpty();
        assertThat(read.rows(jdbc -> jdbc.prepareStatement("""
                SELECT t.lab_no,m.type,m.dataField,m.dateObserved FROM measurements m
                LEFT JOIN lab_measurement_time t ON t.measurement_id=m.id AND t.run_id=?
                WHERE m.demographicNo=?
                """), r -> List.of(r.getInt(1), r.getString(2), r.getString(3), r.getString(4)), read.run, PATIENT))
                .containsExactly(List.of(reports.getFirst(), "EPRB", "9.7", "2025-07-01 12:34:56"));
        var history = read.observations(PATIENT, Set.copyOf(reports));
        assertThat(history.rows()).extracting(TemporalObservationHistory.Observation::lab)
                .containsExactly(reports.get(2), reports.get(3), reports.get(2), reports.get(3),
                        reports.get(1), reports.getFirst());
        assertThat(history.rows().subList(0, 5)).allMatch(TemporalObservationHistory.Observation::held);
        var zone = read.settings.clinic().zone();
        assertThat(history.rows().get(4).display(zone)).isEqualTo("2025-07-01T12:34:56.1250-04:00");
        var graph = history.graph(FieldNoteDateRange.parse("2025-07-01", "2025-07-01", zone));
        assertThat(graph.held()).isEqualTo(5);
        assertThat(graph.plotted()).containsExactly(history.rows().getLast());
        assertThat(history.unambiguousLatest(true)).isEmpty();
        assertThat(history.rows().getLast().held()).isFalse();
        assertThat(history.rows().getLast().instant()).contains(Instant.parse("2025-07-01T16:34:56Z"));
        assertThat(read.observations(PATIENT + 1, Set.copyOf(reports)).rows()).isEmpty();
    }
}
