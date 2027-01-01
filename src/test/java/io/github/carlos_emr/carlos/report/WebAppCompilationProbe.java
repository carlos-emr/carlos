/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report;

import io.github.carlos_emr.carlos.drools.CompilerStartupListener;
import io.github.carlos_emr.carlos.drools.DroolsHelper;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.MeasurementDSHelper;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.RuleBaseCreator;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.text.DateFormat;
import java.text.FieldPosition;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.Executors;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.JRParameter;
import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.SimpleJasperReportsContext;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import net.sf.jasperreports.engine.util.DefaultFormatFactory;
import org.kie.api.KieBase;
import org.springframework.mock.web.MockServletContext;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs inside the isolated web-application class loader. Baseline captured with the ECJ adapters
 * on {@code release/2026.08}.
 *
 * @since 2026-12-26
 */
public final class WebAppCompilationProbe {
    private static final Path ROOT = Path.of("src/main/resources");
    private static final Path TEST = Path.of("src/test/resources");

    /**
     * Verifies {@link CompilerStartupListener} is actively registered in {@code web.xml}, initializes
     * it against {@code target/classes} and an isolated temporary work directory, compiles every
     * bundled DRL, generated flowsheet rule group, and Jasper template against
     * {@code compiler-results.txt}, runs concurrent label compilations, and verifies the temporary
     * rule archive is removed on {@code contextDestroyed}.
     *
     * @throws Exception if descriptor parsing, listener lifecycle, or compilation assertions fail
     */
    public static void run() throws Exception {
        Path tempDir = Files.createTempDirectory("carlos-probe-work-");
        try {
            var context = new MockServletContext() {
                @Override
                public String getRealPath(String path) {
                    assertThat(path).isEqualTo("/WEB-INF/classes");
                    return Path.of("target/classes").toAbsolutePath().toString();
                }
            };
            context.setAttribute(ServletContext.TEMPDIR, tempDir.toFile());
            var event = new ServletContextEvent(context);
            assertListenerRegistered(CompilerStartupListener.class.getName());
            var listener = new CompilerStartupListener();
            listener.contextInitialized(event);
            try {
                List<String> results = new ArrayList<>();
                try (var files = Files.walk(ROOT)) {
                    for (Path path : files.sorted().toList()) {
                        if (path.toString().endsWith(".drl")) {
                            results.add(ROOT.relativize(path) + " " + count(DroolsHelper.createKieBaseFromDrl(Files.readString(path))));
                        } else if (JasperReportTemplatesIntegrationTest.isJasperTemplate(path)) {
                            results.add(ROOT.relativize(path) + " " + fill(path));
                        }
                    }
                }
                generatedRules(results);
                assertThat(results).containsExactlyElementsOf(Files.readAllLines(TEST.resolve("compiler-results.txt")));
                concurrentLabels();
            } finally {
                listener.contextDestroyed(event);
            }
            try (var remaining = Files.newDirectoryStream(tempDir, "carlos-rules-*.jar")) {
                assertThat(remaining).isEmpty();
            }
        } finally {
            try (var files = Files.walk(tempDir)) {
                for (Path path : files.sorted((a, b) -> b.compareTo(a)).toList()) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }

    private static void assertListenerRegistered(String listenerClass) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        var document = factory.newDocumentBuilder().parse(Path.of("src/main/webapp/WEB-INF/web.xml").toFile());
        var nodes = document.getElementsByTagName("listener-class");
        List<String> listeners = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            listeners.add(nodes.item(i).getTextContent().trim());
        }
        assertThat(listeners).contains(listenerClass);
    }

    private static int count(KieBase base) {
        return base.getKiePackages().stream().mapToInt(pkg -> pkg.getRules().size()).sum();
    }

    private static void generatedRules(List<String> results) throws Exception {
        var groups = new LinkedHashMap<String, List<String>>();
        String golden = Files.readString(TEST.resolve("flowsheet/shipped-rule-text.golden.txt"));
        for (String entry : golden.split("(?m)^## ")) {
            if (entry.isBlank()) continue;
            int end = entry.indexOf('\n');
            String key = entry.substring(0, end).replaceFirst(" [0-9]+$", "");
            groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(entry.substring(end + 1));
        }
        var creator = new RuleBaseCreator();
        for (var group : groups.entrySet()) {
            var base = creator.getRuleBase("test_" + results.size(), group.getValue());
            results.add(group.getKey() + " " + count(base));
            if (group.getKey().equals("diabetesQueensFlowsheet.xml A1C target")) {
                for (double value : new double[]{9.5, 5.0, 1.5}) {
                    var fact = new MeasurementDSHelper() {
                        String color;
                        @Override public double getDataAsDouble() { return value; }
                        @Override public void setIndicationColor(String c) { color = c; }
                    };
                    base.newStatelessKieSession().execute(fact);
                    assertThat(fact.color).isEqualTo(value == 5.0 ? null : "HIGH");
                }
            }
        }
    }

    private static String fill(Path path) throws Exception {
        System.out.println("Filling " + path);
        var manager = path.toString().contains("rourke")
                ? JasperCompileManager.getInstance(new SimpleJasperReportsContext())
                : JasperCompileManager.getInstance(net.sf.jasperreports.engine.DefaultJasperReportsContext.getInstance());
        try (var stream = Files.newInputStream(path)) {
            var report = manager.compile(stream);
            var params = new HashMap<String, Object>();
            String name = path.getFileName().toString();
            if (name.equals("pdf_rep_payref.jrxml") || name.equals("pdf_rep_payref_sum.jrxml")) {
                // The run timestamp can wrap and move every row before digest() masks the date.
                params.put(JRParameter.REPORT_FORMAT_FACTORY, new FixedRunDateFormatFactory());
            }
            if (List.of("SexualHealthClinicLabel.xml", "pdf_rep_account_rec.jrxml", "pdf_rep_invoice.jrxml",
                    "pdf_rep_rej.jrxml", "pdf_rep_wo.jrxml").contains(name)) {
                params.putAll(Map.of("demo", "42", "program", "Clinic", "startDate", "20260101",
                        "endDate", "20260131", "account", "100", "insurers", "MSP", "billCnt", "1", "demNoCnt", "1"));
                var row = new HashMap<String, Object>();
                for (var field : report.getFields()) row.put(field.getName(), "1");
                row.putAll(Map.of("demographic_no", 42, "year_of_birth", "1990", "first_name", "Alex", "last_name", "Example",
                        "serviceDate", "20260110", "rejectionDate", "20260115", "billingtype", "msp",
                        "amount", "34.50", "amtOwing", "12.25"));
                return digest(JasperFillManager.fillReport(report, params, new JRMapCollectionDataSource(List.of(row))));
            }
            return digest(JasperFillManager.fillReport(report, params, new JREmptyDataSource()));
        }
    }

    private static final class FixedRunDateFormatFactory extends DefaultFormatFactory {
        @Override
        public DateFormat createDateFormat(String pattern, Locale locale, TimeZone zone) {
            if (!"dd-MMM-yy 'at' h:mm aaa".equals(pattern)) {
                return super.createDateFormat(pattern, locale, zone);
            }
            var format = new SimpleDateFormat(pattern, Locale.CANADA) {
                @Override
                public StringBuffer format(Date date, StringBuffer result, FieldPosition pos) {
                    return super.format(Date.from(Instant.parse("2026-12-26T12:00:00Z")), result, pos);
                }
            };
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            return format;
        }
    }

    private static String digest(JasperPrint print) throws Exception {
        var output = new StringBuilder();
        for (var page : print.getPages()) {
            output.append("page\n");
            for (var element : page.getElements()) {
                output.append(element.getClass().getSimpleName()).append(' ').append(element.getX())
                        .append(' ').append(element.getY()).append(' ').append(element.getWidth())
                        .append(' ').append(element.getHeight());
                if (element instanceof JRPrintText text) {
                    // Dates generated at fill time vary between runs.
                    output.append(' ').append(text.getValue() instanceof java.util.Date ? "<date>" :
                            String.valueOf(text.getFullText()).replaceAll("Collect Date:</style>[0-9/]+", "Collect Date:</style>today"));
                }
                output.append('\n');
            }
        }
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(output.toString().getBytes(StandardCharsets.UTF_8)));
    }

    private static void concurrentLabels() throws Exception {
        Path temp = Path.of(System.getProperty("java.io.tmpdir"));
        try (var before = Files.list(temp); var pool = Executors.newFixedThreadPool(8)) {
            var original = before.toList();
            var jobs = pool.invokeAll(Collections.nCopies(120, () ->
                    JasperCompileManager.compileReport(ROOT.resolve("oscar/oscarDemographic/label.xml").toString())));
            for (var job : jobs) assertThat(job.get()).isNotNull();
            try (var after = Files.list(temp)) {
                assertThat(after).containsExactlyInAnyOrderElementsOf(original);
            }
        }
    }
}
