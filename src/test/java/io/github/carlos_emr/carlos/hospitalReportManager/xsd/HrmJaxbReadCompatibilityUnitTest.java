/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmTokenFilter;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.JAXBException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import javax.xml.datatype.XMLGregorianCalendar;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.sax.SAXSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.xml.sax.SAXException;

/**
 * Pins what the OntarioMD HRM 1.1.2 binding classes of this package read from a report, so that
 * the classes can be replaced (for example regenerated from the bundled schema) without changing
 * what CARLOS reads from a stored report or from one that arrives per the specification.
 *
 * <p>Inputs: every demo report stored under {@code .devcontainer/db/db_data/hrm}, every conformance
 * fixture under {@code src/test/resources/hrm/conformance}, {@code spec-every-element.xml} (a
 * synthetic report that uses every element, choice and code value the schema allows), and
 * variants of it built here: each remaining code value and date form, padded and split token
 * values, other line endings and encodings, and out-of-spec values seen in practice (a date of
 * the wrong form, an unknown or blank code, an unknown or repeated element, a missing namespace).
 *
 * <p>Each input is read twice with the production JAXB provider: with schema validation, as
 * {@link HRMReportParser#unmarshal} reads a stored report for display, and without, as
 * {@code ReadHRMFile} reads a stored report for the older demographic export. The outcome and
 * every value the getters return are compared with
 * {@code src/test/resources/hrm/jaxb-read/expected-reads.txt}. Regenerate that file only for an
 * intended change in what is read, and review its diff:
 * {@code mvn test -Dtest=HrmJaxbReadCompatibilityUnitTest -Dcarlos.hrmJaxbRead.writeBaseline=true}.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@DisplayName("HRM binding classes: what CARLOS reads from stored and per-spec reports")
class HrmJaxbReadCompatibilityUnitTest {

    private static final Path PROJECT_ROOT = Path.of(System.getProperty("basedir", "."));
    private static final Path STORED_REPORTS = PROJECT_ROOT.resolve(".devcontainer/db/db_data/hrm");
    private static final Path CONFORMANCE_REPORTS = PROJECT_ROOT.resolve("src/test/resources/hrm/conformance");
    private static final Path FIXTURES = PROJECT_ROOT.resolve("src/test/resources/hrm/jaxb-read");
    private static final Path SPEC_REPORT = FIXTURES.resolve("spec-every-element.xml");
    private static final Path EXPECTED_READS = FIXTURES.resolve("expected-reads.txt");
    private static final String WRITE_BASELINE = "carlos.hrmJaxbRead.writeBaseline";

    private static final String SPEC_REPORT_NAME = "spec/every-element.xml";
    private static final String BINDING_PACKAGE = OmdCds.class.getPackageName() + ".";

    /** Conformance fixtures written to fail: the schema rejects them. */
    private static final Set<String> CONFORMANCE_OUT_OF_SPEC =
            Set.of("fake-hrm-invalid-schema.xml", "fake-hrm-malformed.xml", "fake-hrm-xxe.xml");

    /** Strings longer than this are recorded by length, SHA-256 and first characters. */
    private static final int MAX_RECORDED_TEXT = 200;
    private static final int RECORDED_TEXT_START = 60;

    private static final List<String> HEADER = List.of(
            "# SPDX-License-Identifier: AGPL-3.0-or-later",
            "# Copyright (C) 2026 CARLOS Contributors",
            "#",
            "# What the OntarioMD HRM 1.1.2 binding classes (hospitalReportManager.xsd) read from each input of",
            "# HrmJaxbReadCompatibilityUnitTest, written by that test. \"with schema\" is the validating read of",
            "# HRMReportParser.unmarshal; \"without schema\" is a plain read, as ReadHRMFile reads a stored",
            "# report for the older demographic export. A full section lists every value the getters return",
            "# from the read without schema (a line \"path = ClassName\" marks an object that is present). A",
            "# section for a variant of spec/every-element.xml lists only what differs from that report: \"-\"",
            "# for a value the variant no longer reads and \"+\" for a value it reads instead. Regenerate only",
            "# for an intended change in what CARLOS reads from a report, and review the diff:",
            "#   mvn test -Dtest=HrmJaxbReadCompatibilityUnitTest -Dcarlos.hrmJaxbRead.writeBaseline=true");

    private static List<Input> inputs;
    private static Map<String, Reads> reads;

    /**
     * One report to read.
     *
     * @param name                its section name in the expected file
     * @param xml                 its bytes
     * @param perSpec             whether the HRM 1.1.2 schema accepts it
     * @param variantOfSpecReport whether its values are recorded as a difference from the spec report
     */
    private record Input(String name, byte[] xml, boolean perSpec, boolean variantOfSpecReport) {
    }

    /** One read: whether it produced an {@link OmdCds}, and the values its getters returned. */
    private record Read(boolean succeeded, List<String> values) {
    }

    private record Reads(Read withSchema, Read withoutSchema) {
    }

    @BeforeAll
    static void readEveryInput() throws Exception {
        JAXBContext context = JAXBContext.newInstance(OmdCds.class);
        assertThat(context.getClass().getName())
                .as("reads must use the production JAXB provider (Glassfish), not the MOXy test oracle")
                .startsWith("org.glassfish.jaxb.runtime");
        inputs = buildInputs();
        reads = new LinkedHashMap<>();
        for (Input input : inputs) {
            Reads previous = reads.put(input.name(),
                    new Reads(readWithSchema(input.xml()), readWithoutSchema(context, input.xml())));
            assertThat(previous).as("input names must be unique: " + input.name()).isNull();
        }
    }

    @Test
    @DisplayName("should read each stored, per-spec and out-of-spec report as recorded in expected-reads.txt")
    void shouldReadEachReportAsRecorded_forStoredSpecAndOutOfSpecInputs() throws IOException {
        List<String> observed = observedLines();
        if (Boolean.getBoolean(WRITE_BASELINE)) {
            Files.write(EXPECTED_READS, observed, UTF_8);
        }
        List<String> expected = Files.readAllLines(EXPECTED_READS, UTF_8);
        if (!observed.equals(expected)) {
            fail("The HRM binding classes read differently from " + PROJECT_ROOT.relativize(EXPECTED_READS)
                    + ". If the change is intended, regenerate it with -D" + WRITE_BASELINE + "=true and review"
                    + " the diff.\n" + describeDifferences(expected, observed));
        }
    }

    @Test
    @DisplayName("should accept exactly the per-spec inputs when the schema is applied")
    void shouldAcceptOnlyThePerSpecInputs_whenTheSchemaIsApplied() {
        List<String> misclassified = inputs.stream()
                .filter(input -> reads.get(input.name()).withSchema().succeeded() != input.perSpec())
                .map(input -> input.name()
                        + (input.perSpec() ? " (per spec, but rejected)" : " (out of spec, but read)"))
                .toList();
        assertThat(misclassified).as("inputs whose schema verdict differs from the test's classification").isEmpty();
    }

    @Test
    @DisplayName("should read the same values with and without the schema when the schema accepts a report")
    void shouldReadTheSameValues_whenTheSchemaAcceptsAReport() {
        List<String> different = new ArrayList<>();
        for (Input input : inputs) {
            Reads read = reads.get(input.name());
            if (read.withSchema().succeeded() && !read.withSchema().equals(read.withoutSchema())) {
                different.add(input.name());
            }
        }
        assertThat(different).as("inputs read differently with and without schema validation").isEmpty();
    }

    @Test
    @DisplayName("should preserve name codes and collapse XML whitespace across SAX callbacks")
    void shouldReadTheSameCodes_whenTokensSpanTextAndCdata() throws Exception {
        String xml = replaceOnce(Files.readString(SPEC_REPORT), "namePurpose=\"HC\"", "namePurpose=\"&#x9; HC &#xD;\"");
        xml = replaceOnce(xml, "<PhoneNumber phoneNumberType=\"R\"><cdsd:phoneNumber>555-0100",
                "<PhoneNumber phoneNumberType=\"&#xA; R &#x9;\"><cdsd:phoneNumber>555-0100");
        xml = replaceOnce(xml, "<cdsd:PartQualifier>BR</cdsd:PartQualifier>",
                "<cdsd:PartQualifier> B<![CDATA[R]]> </cdsd:PartQualifier>");
        xml = replaceOnce(xml, "<Class>Diagnostic Imaging Report</Class>",
                "<Class>&#x9;Diagnostic &#xD;<![CDATA[ Imaging]]>&#xA;Report </Class>");
        byte[] bytes = xml.getBytes(UTF_8);
        Read expected = reads.get(SPEC_REPORT_NAME).withSchema();
        assertThat(readWithSchema(bytes)).isEqualTo(expected);
        assertThat(readWithoutSchema(JAXBContext.newInstance(OmdCds.class), bytes)).isEqualTo(expected);
    }

    @Test
    @DisplayName("should preserve non-XML spaces that make a code invalid")
    void shouldRejectNonXmlSpaces_whenValidatingTokenElementsAndAttributes() throws Exception {
        String spec = Files.readString(SPEC_REPORT);
        String element = replaceOnce(spec, "<Gender>F</Gender>", "<Gender>&#x2003;F</Gender>");
        String attribute = replaceOnce(spec, "namePurpose=\"HC\"", "namePurpose=\"HC&#xA0;\"");

        assertThat(readWithSchema(element.getBytes(UTF_8)).succeeded()).isFalse();
        assertThat(readWithSchema(attribute.getBytes(UTF_8)).succeeded()).isFalse();
    }

    @Test
    @DisplayName("should read every property of every reachable binding class and every code from the per-spec inputs")
    void shouldReadEveryPropertyAndCode_fromThePerSpecInputs() {
        Map<String, Property> properties = new TreeMap<>();
        collectProperties(OmdCds.class, "", properties, new ArrayDeque<>(List.of(OmdCds.class)));

        Set<String> readProperties = new HashSet<>();
        Set<String> readValues = new HashSet<>();
        for (Input input : inputs) {
            if (!input.perSpec()) {
                continue;
            }
            for (String line : reads.get(input.name()).withSchema().values()) {
                int separator = line.indexOf(" = ");
                Property property = properties.get(line.substring(0, separator).replaceAll("\\[\\d+]", "[]"));
                assertThat(property).as("dumped path missing from the binding classes: " + line).isNotNull();
                readProperties.add(property.owner());
                readValues.add(line.substring(separator + 3));
            }
        }

        Set<String> unread = new TreeSet<>();
        for (Property property : properties.values()) {
            if (!readProperties.contains(property.owner())) {
                unread.add("property " + property.owner());
            }
            if (Enum.class.isAssignableFrom(property.type())) {
                for (Object constant : property.type().getEnumConstants()) {
                    if (!readValues.contains(leaf(constant))) {
                        unread.add("code " + leaf(constant));
                    }
                }
            }
        }
        assertThat(unread).as("properties and codes that no per-spec input gives a value").isEmpty();
    }

    // ---------------------------------------------------------------------------------------------
    // Inputs

    private static List<Input> buildInputs() throws IOException {
        List<Input> built = new ArrayList<>();
        List<Path> stored = list(STORED_REPORTS, null);
        assertThat(stored).as("stored demo reports under " + STORED_REPORTS).hasSizeGreaterThanOrEqualTo(40);
        for (Path report : stored) {
            built.add(new Input("stored/" + report.getFileName(), Files.readAllBytes(report), true, false));
        }
        List<Path> conformance = list(CONFORMANCE_REPORTS, ".xml");
        assertThat(conformance).as("conformance fixtures under " + CONFORMANCE_REPORTS).hasSizeGreaterThanOrEqualTo(18);
        for (Path report : conformance) {
            String file = report.getFileName().toString();
            built.add(new Input("conformance/" + file, Files.readAllBytes(report),
                    !CONFORMANCE_OUT_OF_SPEC.contains(file), false));
        }
        String spec = Files.readString(SPEC_REPORT, UTF_8);
        built.add(new Input(SPEC_REPORT_NAME, spec.getBytes(UTF_8), true, false));
        built.addAll(perSpecVariants(spec));
        built.addAll(outOfSpecVariants(spec));
        built.add(new Input("out-of-spec/empty OmdCds element",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<OmdCds xmlns=\"cds\"/>\n".getBytes(UTF_8), false, false));
        return built;
    }

    private static List<Path> list(Path directory, String suffix) throws IOException {
        try (Stream<Path> files = Files.list(directory)) {
            return files.filter(Files::isRegularFile)
                    .filter(file -> suffix == null || file.getFileName().toString().endsWith(suffix))
                    .sorted(Comparator.comparing(file -> file.getFileName().toString()))
                    .toList();
        }
    }

    /** Variants the schema accepts: every remaining code value and date form, and lexical variations. */
    private static List<Input> perSpecVariants(String spec) {
        List<Input> variants = new ArrayList<>();
        for (String prefix : List.of("Miss", "Mr", "Mssr", "Ms", "Prof", "Reeve", "Rev", "RtHon", "Sen", "Sgt", "Sr")) {
            variants.add(perSpec("NamePrefix " + prefix, spec,
                    "<cdsd:NamePrefix>Mrs</cdsd:NamePrefix>", "<cdsd:NamePrefix>" + prefix + "</cdsd:NamePrefix>"));
        }
        for (String suffix : List.of("Jr", "Sr", "II", "IV")) {
            variants.add(perSpec("LastNameSuffix " + suffix, spec,
                    "<cdsd:LastNameSuffix>III</cdsd:LastNameSuffix>",
                    "<cdsd:LastNameSuffix>" + suffix + "</cdsd:LastNameSuffix>"));
        }
        for (String gender : List.of("M", "O", "U")) {
            variants.add(perSpec("Gender " + gender, spec, "<Gender>F</Gender>", "<Gender>" + gender + "</Gender>"));
        }
        for (String phone : List.of("R", "W")) {
            variants.add(perSpec("PreferredPhone " + phone, spec,
                    "<PreferredPhone>C</PreferredPhone>", "<PreferredPhone>" + phone + "</PreferredPhone>"));
        }
        variants.add(perSpec("PreferredOfficialLanguage ENG", spec,
                "<PreferredOfficialLanguage>FRE</PreferredOfficialLanguage>",
                "<PreferredOfficialLanguage>ENG</PreferredOfficialLanguage>"));
        for (String status : List.of("I", "D", "O")) {
            variants.add(perSpec("PersonStatusCode " + status, spec,
                    "<PersonStatusCode>A</PersonStatusCode>", "<PersonStatusCode>" + status + "</PersonStatusCode>"));
        }
        // The spec report gives DateOfBirth as a FullDate without a time zone; these are the other forms.
        String dateOfBirth = "<DateOfBirth><cdsd:FullDate>1980-02-03</cdsd:FullDate></DateOfBirth>";
        String[][] dateForms = {
                {"YearOnly", "1980"},
                {"YearOnly", "1980-05:00"},
                {"YearMonth", "1980-02"},
                {"YearMonth", "1980-02+01:00"},
                {"FullDate", "1980-02-03Z"},
                {"DateTime", "1980-02-03T04:05:06"},
                {"DateTime", "1980-02-03T04:05:06.789-05:00"}};
        for (String[] form : dateForms) {
            variants.add(perSpec("DateOfBirth " + form[0] + " " + form[1], spec, dateOfBirth,
                    "<DateOfBirth><cdsd:" + form[0] + ">" + form[1] + "</cdsd:" + form[0] + "></DateOfBirth>"));
        }

        // Token values: the schema collapses their white space before it checks them.
        variants.add(perSpec("Gender padded", spec, "<Gender>F</Gender>", "<Gender> F </Gender>"));
        variants.add(perSpec("Class padded", spec,
                "<Class>Diagnostic Imaging Report</Class>", "<Class>  Diagnostic Imaging Report </Class>"));
        variants.add(perSpec("Class with a doubled inner space", spec,
                "<Class>Diagnostic Imaging Report</Class>", "<Class>Diagnostic  Imaging Report</Class>"));
        variants.add(perSpec("Class split across lines", spec,
                "<Class>Diagnostic Imaging Report</Class>", "<Class>Diagnostic\n        Imaging Report</Class>"));
        variants.add(perSpec("Media padded", spec, "<Media>Email</Media>", "<Media> Email </Media>"));
        variants.add(perSpec("Format padded", spec,
                "<Media>Email</Media>\n      <Format>Text</Format>",
                "<Media>Email</Media>\n      <Format> Text </Format>"));
        variants.add(perSpec("PreferredPhone padded", spec,
                "<PreferredPhone>C</PreferredPhone>", "<PreferredPhone> C </PreferredPhone>"));
        variants.add(perSpec("PreferredOfficialLanguage padded", spec,
                "<PreferredOfficialLanguage>FRE</PreferredOfficialLanguage>",
                "<PreferredOfficialLanguage> FRE </PreferredOfficialLanguage>"));
        variants.add(perSpec("NamePrefix padded", spec,
                "<cdsd:NamePrefix>Mrs</cdsd:NamePrefix>", "<cdsd:NamePrefix> Mrs </cdsd:NamePrefix>"));
        variants.add(perSpec("FirstName PartType padded", spec,
                "<cdsd:Part>FAKE-Alice</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType>",
                "<cdsd:Part>FAKE-Alice</cdsd:Part><cdsd:PartType> GIV </cdsd:PartType>"));
        variants.add(perSpec("phoneNumberType padded", spec,
                "<PhoneNumber phoneNumberType=\"R\"><cdsd:phoneNumber>555-0100",
                "<PhoneNumber phoneNumberType=\" R \"><cdsd:phoneNumber>555-0100"));
        variants.add(perSpec("ChartNumber padded", spec,
                "<ChartNumber>FAKE-CHART-1</ChartNumber>", "<ChartNumber>  FAKE-CHART-1  </ChartNumber>"));
        variants.add(perSpec("SendingFacility padded", spec,
                "<SendingFacility>F001</SendingFacility>", "<SendingFacility> F001 </SendingFacility>"));

        // Lexical forms of the same text.
        variants.add(perSpec("TextContent in a CDATA section", spec,
                "<cdsd:TextContent>FAKE cardio respiratory text</cdsd:TextContent>",
                "<cdsd:TextContent><![CDATA[FAKE <b>cardio</b> & respiratory text]]></cdsd:TextContent>"));
        variants.add(perSpec("TextContent with character references for CR LF", spec,
                "<cdsd:TextContent>FAKE cardio respiratory text</cdsd:TextContent>",
                "<cdsd:TextContent>FAKE cardio&#xD;&#xA;respiratory text</cdsd:TextContent>"));
        variants.add(new Input("spec/Windows CR LF line endings",
                spec.replace("\n", "\r\n").getBytes(UTF_8), true, true));
        variants.add(new Input("spec/encoded as ISO-8859-1",
                replaceOnce(replaceOnce(spec, " \u4e2d", ""), "encoding=\"UTF-8\"", "encoding=\"ISO-8859-1\"")
                        .getBytes(ISO_8859_1), true, true));
        variants.add(perSpec("root declares xsi:schemaLocation", spec,
                "<OmdCds xmlns=\"cds\" xmlns:cds=\"cds\" xmlns:cdsd=\"cds_dt\">",
                "<OmdCds xmlns=\"cds\" xmlns:cds=\"cds\" xmlns:cdsd=\"cds_dt\""
                        + " xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\""
                        + " xsi:schemaLocation=\"cds ontariomd_hrm.xsd\">"));
        return variants;
    }

    /** Variants the schema rejects, as they arrive in practice; read here only without the schema. */
    private static List<Input> outOfSpecVariants(String spec) {
        String dateOfBirth = "<cdsd:FullDate>1980-02-03</cdsd:FullDate>";
        String enrollmentDate = "<cdsd:YearMonth>2020-01</cdsd:YearMonth>";
        String terminationDate = "<cdsd:YearOnly>2024</cdsd:YearOnly>";
        String statusDate = "<cdsd:DateTime>2026-07-15T13:14:15-04:00</cdsd:DateTime>";
        String text = "<cdsd:TextContent>FAKE cardio respiratory text</cdsd:TextContent>";
        List<Input> variants = new ArrayList<>();

        // Dates of the wrong form or blank.
        variants.add(outOfSpec("FullDate holds a date-time", spec, dateOfBirth,
                "<cdsd:FullDate>1980-02-03T04:05:06-05:00</cdsd:FullDate>"));
        variants.add(outOfSpec("FullDate holds a slash date", spec,
                dateOfBirth, "<cdsd:FullDate>1980/02/03</cdsd:FullDate>"));
        variants.add(outOfSpec("FullDate holds text", spec,
                dateOfBirth, "<cdsd:FullDate>FAKE-not-a-date</cdsd:FullDate>"));
        variants.add(outOfSpec("FullDate is blank", spec, dateOfBirth, "<cdsd:FullDate></cdsd:FullDate>"));
        variants.add(outOfSpec("DateOfBirth holds two date forms", spec, dateOfBirth,
                "<cdsd:YearOnly>1980</cdsd:YearOnly><cdsd:FullDate>1980-02-03</cdsd:FullDate>"));
        variants.add(outOfSpec("YearOnly holds a full date", spec,
                terminationDate, "<cdsd:YearOnly>2024-03-04</cdsd:YearOnly>"));
        variants.add(outOfSpec("YearOnly holds a date-time", spec, terminationDate,
                "<cdsd:YearOnly>2024-03-04T05:06:07Z</cdsd:YearOnly>"));
        variants.add(outOfSpec("YearMonth holds a full date", spec,
                enrollmentDate, "<cdsd:YearMonth>2020-01-15</cdsd:YearMonth>"));
        variants.add(outOfSpec("Expirydate holds a date-time", spec,
                "<cdsd:Expirydate>2030-12-31</cdsd:Expirydate>",
                "<cdsd:Expirydate>2030-12-31T23:59:59-05:00</cdsd:Expirydate>"));
        variants.add(outOfSpec("DateTime holds a date", spec, statusDate, "<cdsd:DateTime>2026-07-15</cdsd:DateTime>"));
        variants.add(outOfSpec("DateTime uses a space separator", spec, statusDate,
                "<cdsd:DateTime>2026-07-15 13:14:15</cdsd:DateTime>"));

        // Codes the schema does not define, blank codes, and string codes with white space.
        variants.add(outOfSpec("Gender unknown code", spec, "<Gender>F</Gender>", "<Gender>X</Gender>"));
        variants.add(outOfSpec("Gender lower case", spec, "<Gender>F</Gender>", "<Gender>f</Gender>"));
        variants.add(outOfSpec("Gender blank", spec, "<Gender>F</Gender>", "<Gender></Gender>"));
        variants.add(outOfSpec("Gender empty element", spec, "<Gender>F</Gender>", "<Gender/>"));
        variants.add(outOfSpec("Class not an HRM class", spec,
                "<Class>Other Letter</Class>", "<Class>FAKE Lab Report</Class>"));
        variants.add(outOfSpec("Class lower case", spec,
                "<Class>Consultant Report</Class>", "<Class>consultant report</Class>"));
        variants.add(outOfSpec("Format Image", spec,
                "<Media>Hardcopy</Media>\n      <Format>Binary</Format>",
                "<Media>Hardcopy</Media>\n      <Format>Image</Format>"));
        variants.add(outOfSpec("Media Fax", spec, "<Media>Email</Media>", "<Media>Fax</Media>"));
        variants.add(outOfSpec("PreferredPhone unknown code", spec,
                "<PreferredPhone>C</PreferredPhone>", "<PreferredPhone>H</PreferredPhone>"));
        variants.add(outOfSpec("ResultStatus unknown code", spec,
                "<ResultStatus>P</ResultStatus>", "<ResultStatus>X</ResultStatus>"));
        variants.add(outOfSpec("PersonStatusCode padded", spec,
                "<PersonStatusCode>A</PersonStatusCode>", "<PersonStatusCode> A </PersonStatusCode>"));
        variants.add(outOfSpec("LastNameSuffix padded", spec,
                "<cdsd:LastNameSuffix>III</cdsd:LastNameSuffix>", "<cdsd:LastNameSuffix> III </cdsd:LastNameSuffix>"));
        variants.add(outOfSpec("addressType padded", spec,
                "<Address addressType=\"R\"><cdsd:Structured><cdsd:Line1>FAKE 5 Short Lane",
                "<Address addressType=\" R \"><cdsd:Structured><cdsd:Line1>FAKE 5 Short Lane"));
        variants.add(outOfSpec("ContactPurpose padded", spec,
                "cds:ContactPurpose=\"GT\"", "cds:ContactPurpose=\" GT \""));
        variants.add(outOfSpec("ContactPurpose unknown code", spec,
                "cds:ContactPurpose=\"O\"", "cds:ContactPurpose=\"X\""));
        variants.add(outOfSpec("ContactPurpose not namespace-qualified", spec,
                "cds:ContactPurpose=\"NK\"", "ContactPurpose=\"NK\""));
        variants.add(outOfSpec("LegalName namePurpose HC", spec,
                "<cdsd:LegalName namePurpose=\"L\">", "<cdsd:LegalName namePurpose=\"HC\">"));
        variants.add(outOfSpec("LegalName namePurpose missing", spec,
                "<cdsd:LegalName namePurpose=\"L\">", "<cdsd:LegalName>"));
        variants.add(outOfSpec("FirstName PartType FAMC", spec,
                "<cdsd:Part>FAKE-Alice</cdsd:Part><cdsd:PartType>GIV</cdsd:PartType>",
                "<cdsd:Part>FAKE-Alice</cdsd:Part><cdsd:PartType>FAMC</cdsd:PartType>"));
        variants.add(outOfSpec("ChartNumber longer than 15", spec,
                "<ChartNumber>FAKE-CHART-1</ChartNumber>", "<ChartNumber>FAKE-CHART-1-LONGER-THAN-15</ChartNumber>"));

        // Phone numbers that mix or reorder the two forms.
        variants.add(outOfSpec("phone number forms mixed", spec,
                "<cdsd:phoneNumber>555-0100</cdsd:phoneNumber>",
                "<cdsd:areaCode>555</cdsd:areaCode><cdsd:phoneNumber>555-0100</cdsd:phoneNumber>"));
        variants.add(outOfSpec("phone number parts reordered", spec,
                "<cdsd:areaCode>555</cdsd:areaCode><cdsd:number>0102</cdsd:number><cdsd:extension>345</cdsd:extension>"
                        + "<cdsd:exchange>010</cdsd:exchange>",
                "<cdsd:exchange>010</cdsd:exchange><cdsd:extension>345</cdsd:extension><cdsd:number>0102</cdsd:number>"
                        + "<cdsd:areaCode>555</cdsd:areaCode>"));

        // Structure: elements the schema does not define, in the wrong place or repeated.
        variants.add(outOfSpec("unknown element in Demographics", spec,
                "<ChartNumber>FAKE-CHART-1</ChartNumber>",
                "<ChartNumber>FAKE-CHART-1</ChartNumber><FAKEUnknownElement>FAKE</FAKEUnknownElement>"));
        variants.add(outOfSpec("unknown attribute on Gender", spec,
                "<Gender>F</Gender>", "<Gender fakeAttribute=\"FAKE\">F</Gender>"));
        variants.add(outOfSpec("ChartNumber and Gender out of order", spec,
                "<ChartNumber>FAKE-CHART-1</ChartNumber>\n      <Gender>F</Gender>",
                "<Gender>F</Gender>\n      <ChartNumber>FAKE-CHART-1</ChartNumber>"));
        variants.add(outOfSpec("ChartNumber repeated", spec,
                "<ChartNumber>FAKE-CHART-1</ChartNumber>",
                "<ChartNumber>FAKE-CHART-1</ChartNumber><ChartNumber>FAKE-CHART-2</ChartNumber>"));
        variants.add(outOfSpec("Gender in the data-type namespace", spec,
                "<Gender>F</Gender>", "<cdsd:Gender>F</cdsd:Gender>"));
        variants.add(outOfSpec("ChartNumber xsi:nil", spec,
                "<ChartNumber>FAKE-CHART-1</ChartNumber>",
                "<ChartNumber xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" xsi:nil=\"true\"/>"));
        variants.add(outOfSpec("Content holds both TextContent and Media", spec, text,
                "<cdsd:TextContent>FAKE cardio respiratory text</cdsd:TextContent><cdsd:Media>RkFLRQ==</cdsd:Media>"));
        variants.add(outOfSpec("Media not base64", spec,
                "<cdsd:Media>JVBERi0xLjQKJUZBS0UgSFJNIFBERiBCWVRFUwolJUVPRgo=</cdsd:Media>",
                "<cdsd:Media>FAKE not base64 !!</cdsd:Media>"));
        variants.add(outOfSpec("root element in no namespace", spec,
                "<OmdCds xmlns=\"cds\" xmlns:cds=\"cds\" xmlns:cdsd=\"cds_dt\">",
                "<OmdCds xmlns:cds=\"cds\" xmlns:cdsd=\"cds_dt\">"));
        return variants;
    }

    private static Input perSpec(String name, String spec, String find, String replacement) {
        return new Input("spec/" + name, replaceOnce(spec, find, replacement).getBytes(UTF_8), true, true);
    }

    private static Input outOfSpec(String name, String spec, String find, String replacement) {
        return new Input("out-of-spec/" + name, replaceOnce(spec, find, replacement).getBytes(UTF_8), false, true);
    }

    /** Replaces the only occurrence of {@code find}, so that a fixture edit cannot silently void a variant. */
    private static String replaceOnce(String text, String find, String replacement) {
        int at = text.indexOf(find);
        if (at < 0 || text.indexOf(find, at + 1) >= 0) {
            throw new IllegalStateException("Expected exactly one occurrence of: " + find);
        }
        return text.substring(0, at) + replacement + text.substring(at + find.length());
    }

    // ---------------------------------------------------------------------------------------------
    // Reads

    /** Reads as a stored report is read for display: validated against the bundled schema. */
    private static Read readWithSchema(byte[] xml) {
        try {
            return new Read(true, dump(HRMReportParser.unmarshal(new ByteArrayInputStream(xml))));
        } catch (IOException | SAXException | ParserConfigurationException | JAXBException rejected) {
            return new Read(false, List.of());
        }
    }

    /** Reads as {@code ReadHRMFile} does: hardened parser, no schema, default event handling. */
    private static Read readWithoutSchema(JAXBContext context, byte[] xml)
            throws ParserConfigurationException, SAXException {
        try {
            SAXSource source = XmlUtils.createSecureJaxbSource(new ByteArrayInputStream(xml));
            source.setXMLReader(new HrmTokenFilter(source.getXMLReader()));
            Object root = context.createUnmarshaller().unmarshal(source);
            return root instanceof OmdCds omdCds ? new Read(true, dump(omdCds)) : new Read(false, List.of());
        } catch (JAXBException failed) {
            return new Read(false, List.of());
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Recording what was read

    private static List<String> dump(OmdCds root) {
        List<String> lines = new ArrayList<>();
        dumpProperties("", root, lines);
        return lines;
    }

    private static void dumpProperties(String prefix, Object bean, List<String> lines) {
        for (Method getter : getters(bean.getClass())) {
            dumpValue(prefix + propertyName(getter), invoke(getter, bean), lines);
        }
    }

    private static void dumpValue(String path, Object value, List<String> lines) {
        if (value == null) {
            return;
        }
        if (value instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                dumpValue(path + "[" + i + "]", list.get(i), lines);
            }
        } else if (isLeafType(value.getClass())) {
            lines.add(path + " = " + leaf(value));
        } else if (value.getClass().getName().startsWith(BINDING_PACKAGE)) {
            lines.add(path + " = " + value.getClass().getSimpleName());
            dumpProperties(path + ".", value, lines);
        } else {
            throw new AssertionError("Unexpected value type " + value.getClass().getName() + " at " + path);
        }
    }

    private static String leaf(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof String string) {
            return text(string);
        }
        if (value instanceof Enum<?> constant) {
            return constant.getDeclaringClass().getSimpleName() + "." + constant.name()
                    + " " + quote(enumValue(constant));
        }
        if (value instanceof XMLGregorianCalendar calendar) {
            return "calendar(" + schemaType(calendar) + ") " + calendar.toXMLFormat();
        }
        if (value instanceof byte[] bytes) {
            return "bytes[" + bytes.length + "] sha256=" + sha256(bytes);
        }
        if (value instanceof JAXBElement<?> element) {
            return "element " + element.getName() + " scope=" + element.getScope().getSimpleName()
                    + (element.isNil() ? " nil" : "") + " " + leaf(element.getValue());
        }
        return value.getClass().getSimpleName() + " " + value;
    }

    private static String text(String text) {
        if (text.length() <= MAX_RECORDED_TEXT) {
            return quote(text);
        }
        return "text[" + text.length() + "] sha256=" + sha256(text.getBytes(UTF_8))
                + " starts " + quote(text.substring(0, RECORDED_TEXT_START));
    }

    /** Quotes a string in ASCII, escaping white space and every non-printable or non-ASCII character. */
    private static String quote(String text) {
        StringBuilder quoted = new StringBuilder(text.length() + 2).append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> quoted.append("\\\"");
                case '\\' -> quoted.append("\\\\");
                case '\n' -> quoted.append("\\n");
                case '\r' -> quoted.append("\\r");
                case '\t' -> quoted.append("\\t");
                default -> {
                    if (c < 0x20 || c > 0x7e) {
                        quoted.append(String.format("\\u%04x", (int) c));
                    } else {
                        quoted.append(c);
                    }
                }
            }
        }
        return quoted.append('"').toString();
    }

    private static String enumValue(Enum<?> constant) {
        try {
            return String.valueOf(constant.getDeclaringClass().getMethod("value").invoke(constant));
        } catch (ReflectiveOperationException noValueMethod) {
            return constant.name();
        }
    }

    private static String schemaType(XMLGregorianCalendar calendar) {
        try {
            return calendar.getXMLSchemaType().getLocalPart();
        } catch (IllegalStateException noSchemaType) {
            return "?";
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------------------------------------------------------------------------------------------
    // The binding classes' properties

    /** The public no-argument getters of a binding class, ordered by property name. */
    private static List<Method> getters(Class<?> type) {
        return Arrays.stream(type.getMethods())
                .filter(method -> !Modifier.isStatic(method.getModifiers()) && method.getParameterCount() == 0)
                .filter(method -> method.getDeclaringClass() != Object.class)
                .filter(method -> (method.getName().startsWith("get") && method.getName().length() > 3)
                        || (method.getName().startsWith("is") && method.getName().length() > 2
                        && (method.getReturnType() == boolean.class || method.getReturnType() == Boolean.class)))
                .sorted(Comparator.comparing(HrmJaxbReadCompatibilityUnitTest::propertyName))
                .toList();
    }

    /** The getter's name without its {@code get} or {@code is} prefix, so paths read like the XML. */
    private static String propertyName(Method getter) {
        return getter.getName().substring(getter.getName().startsWith("get") ? 3 : 2);
    }

    private static Object invoke(Method getter, Object bean) {
        try {
            return getter.invoke(bean);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new AssertionError("Getter " + getter + " failed", e);
        }
    }

    private static boolean isLeafType(Class<?> type) {
        return type == String.class || Enum.class.isAssignableFrom(type)
                || XMLGregorianCalendar.class.isAssignableFrom(type)
                || type == byte[].class || Number.class.isAssignableFrom(type) || type == Boolean.class
                || type.isPrimitive() || JAXBElement.class.isAssignableFrom(type);
    }

    /**
     * A property reachable from {@link OmdCds}.
     *
     * @param owner the declaring binding class and property, such as {@code DateFullOrPartial#FullDate}
     * @param type  its value type, or its element type for a list
     */
    private record Property(String owner, Class<?> type) {
    }

    /** Collects every property path reachable from {@code type}, with list positions written {@code []}. */
    private static void collectProperties(Class<?> type, String prefix, Map<String, Property> properties,
                                          Deque<Class<?>> path) {
        String owner = type.getName().substring(BINDING_PACKAGE.length()).replace('$', '.') + "#";
        for (Method getter : getters(type)) {
            String name = prefix + propertyName(getter);
            Class<?> valueType = getter.getReturnType();
            if (List.class.isAssignableFrom(valueType)) {
                name += "[]";
                valueType = listElementType(getter);
            }
            properties.put(name, new Property(owner + propertyName(getter), valueType));
            if (isLeafType(valueType)) {
                continue;
            }
            if (!valueType.getName().startsWith(BINDING_PACKAGE)) {
                throw new AssertionError("Unexpected property type " + valueType.getName() + " at " + name);
            }
            if (path.contains(valueType)) {
                throw new AssertionError("Recursive binding type " + valueType.getName() + " at " + name);
            }
            path.push(valueType);
            collectProperties(valueType, name + ".", properties, path);
            path.pop();
        }
    }

    private static Class<?> listElementType(Method listGetter) {
        Type argument = ((ParameterizedType) listGetter.getGenericReturnType()).getActualTypeArguments()[0];
        return argument instanceof ParameterizedType parameterized
                ? (Class<?>) parameterized.getRawType()
                : (Class<?>) argument;
    }

    // ---------------------------------------------------------------------------------------------
    // The expected file

    private static List<String> observedLines() {
        List<String> lines = new ArrayList<>(HEADER);
        List<String> specValues = reads.get(SPEC_REPORT_NAME).withoutSchema().values();
        for (Input input : inputs) {
            Reads read = reads.get(input.name());
            lines.add("");
            lines.add("== " + input.name());
            lines.add("with schema: " + (read.withSchema().succeeded() ? "read" : "rejected"));
            lines.add("without schema: " + (read.withoutSchema().succeeded() ? "read" : "failed"));
            List<String> values = read.withoutSchema().values();
            if (!input.variantOfSpecReport()) {
                values.forEach(value -> lines.add("  " + value));
            } else if (read.withoutSchema().succeeded()) {
                Set<String> variant = new HashSet<>(values);
                Set<String> base = new HashSet<>(specValues);
                specValues.stream().filter(value -> !variant.contains(value))
                        .forEach(value -> lines.add("  - " + value));
                values.stream().filter(value -> !base.contains(value))
                        .forEach(value -> lines.add("  + " + value));
            }
        }
        return lines;
    }

    /** Lists, per section of the expected file, the lines that were expected and those observed instead. */
    private static String describeDifferences(List<String> expected, List<String> observed) {
        Map<String, List<String>> expectedSections = sections(expected);
        Map<String, List<String>> observedSections = sections(observed);
        Set<String> names = new LinkedHashSet<>(observedSections.keySet());
        names.addAll(expectedSections.keySet());
        StringBuilder description = new StringBuilder();
        int reported = 0;
        for (String name : names) {
            List<String> was = expectedSections.getOrDefault(name, List.of());
            List<String> now = observedSections.getOrDefault(name, List.of());
            if (Objects.equals(was, now)) {
                continue;
            }
            description.append(name.isEmpty() ? "(header)" : name).append('\n');
            Set<String> nowSet = new HashSet<>(now);
            Set<String> wasSet = new HashSet<>(was);
            for (String line : was) {
                if (!nowSet.contains(line) && reported++ < 200) {
                    description.append("  expected: ").append(line).append('\n');
                }
            }
            for (String line : now) {
                if (!wasSet.contains(line) && reported++ < 200) {
                    description.append("  observed: ").append(line).append('\n');
                }
            }
        }
        return reported > 200 ? description.append("... (").append(reported - 200).append(" more lines)").toString()
                : description.toString();
    }

    private static Map<String, List<String>> sections(List<String> lines) {
        Map<String, List<String>> sections = new LinkedHashMap<>();
        String current = "";
        sections.put(current, new ArrayList<>());
        for (String line : lines) {
            if (line.startsWith("== ")) {
                current = line;
                sections.put(current, new ArrayList<>());
            } else {
                sections.get(current).add(line);
            }
        }
        return sections;
    }
}
