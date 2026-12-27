/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import io.github.carlos_emr.carlos.webserv.transfer_objects.AppointmentTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.CalendarScheduleCodePairTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DayWorkScheduleTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DemographicTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DocumentTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.DrugTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.LoginResultTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.MeasurementTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.PrescriptionTransfer;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ScheduleTemplateCodeTransfer;
import jakarta.jws.WebParam;
import jakarta.xml.soap.MessageFactory;

import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Base64;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Properties;
import java.util.Queue;
import java.util.TimeZone;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_16;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Real HTTP requests that exercise behavior beyond the literal WSDL. Check decoded
 * arguments at the stub, so accepting a message while dropping its contents fails.
 */
final class CompatibilityProbe {
    private static final String EMPTY_ACTION = "\"\"";
    private static final String LOGIN = "LoginService.login";
    private static final String LOGIN_ARGS = "<arg0>42</arg0><arg1>école</arg1>";
    private static final String ACTION = "\"http://ws.oscarehr.org/LoginWs/loginRequest\"";
    private static final String TEXT = "Synthetic é <&>";
    private final StringBuilder report = new StringBuilder("key\tgroup\tstatus\tprofile\tvary\tcontentType\n");
    private HttpClient client;
    private Queue<String> calls;
    private Path output;
    private String base;
    private volatile boolean populate;
    private volatile Object responseOverride;
    private volatile List<?> received;

    Object reply(String name, List<?> args) {
        received = args;
        if (responseOverride != null) return responseOverride;
        return populate ? populated(name) : null;
    }

    void run(String authority, HttpClient client, Queue<String> calls, Path output) throws Exception {
        this.client = client;
        this.calls = calls;
        this.output = output;
        this.base = authority + "/carlos/ws/";
        int variant = 0;
        for (String query : List.of("?WSDL", "?Wsdl", "?wsdl=", "?wsdl&lang=en", "/?wsdl")) {
            var request = HttpRequest.newBuilder(URI.create(base + "LoginService" + query));
            String key = "metadata-" + ++variant;
            var bytes = exchange(key, "metadata", request, 200, null);
            String address = base + "LoginService" + (query.startsWith("/") ? "/" : "");
            String wsdl = new String(bytes, UTF_8);
            assertThat(wsdl).contains("location=\"" + address + "\"");
            Files.writeString(output.resolve(key + ".body"), wsdl.replace(authority, "http://localhost"));
        }
        login("slash", "LoginService/", UTF_8, EMPTY_ACTION, 200);
        login("latin1", "LoginService", ISO_8859_1, EMPTY_ACTION, 200);
        login("utf16", "LoginService", UTF_16, EMPTY_ACTION, 200);
        login("no-action", "LoginService", UTF_8, null, 200);
        login("ws-action", "LoginService", UTF_8, ACTION, 200);
        login("wrong-action", "LoginService", UTF_8, "\"login\"", 500);
        soapMediaTypes();
        legacyArguments();
        labUploadArguments();
        characterResponses();
        inlineDocumentResponses();
        bulkPrescriptionResponses();
        for (var profile : XmlWireProfile.values()) {
            dates(profile.wireName());
        }
        populate = true;
        try {
            for (String operation : List.of(LOGIN, "ScheduleService.getAppointment", "DocumentService.getDocument",
                    "DemographicService.getDemographic", "ScheduleService.getScheduleTemplateCodes",
                    "PrescriptionService.getPrescription")) {
                for (var profile : XmlWireProfile.values()) {
                    String key = "values-" + operation + "-" + profile.wireName();
                    post(key, "values", operation, "", profile.wireName(), 200);
                }
            }
        } finally {
            populate = false;
        }
        Files.writeString(output.resolve("compatibility.tsv"), report);
    }

    // With deferred JAXB output, the server can commit a truncated 200 before a
    // character adapter fails. Check the actual HTTP status and parse the whole body.
    private void characterResponses() throws Exception {
        var code = new ScheduleTemplateCodeTransfer();
        code.setCode((char) 1);
        var document = new DocumentTransfer();
        document.setStatus((char) 1);
        characterResponse("ScheduleService.getScheduleTemplateCodes", "",
                new ScheduleTemplateCodeTransfer[] {null, new ScheduleTemplateCodeTransfer(), code}, "code");
        dayWorkScheduleResponses();
        characterResponse("DocumentService.getDocument", "", document, "status");
        var documents = new DocumentTransfer[] {null, new DocumentTransfer(), document};
        characterResponse("DocumentService.getDocumentsByDemographicIdAfter", "", documents, "status");
        String updates = "DocumentService.getDocumentsUpdateAfterDate";
        characterResponse(updates, "<arg1>1</arg1>", documents, "status");
        document.setStatus('A');
        responseOverride = documents;
        try {
            post("valid-documents", "uncaptured", updates, "<arg1>1</arg1>", "published", 200);
        } finally {
            responseOverride = null;
        }
    }

    private void dayWorkScheduleResponses() throws Exception {
        String operation = "ScheduleService.getDayWorkSchedule";
        var day = new DayWorkScheduleTransfer();
        var slot = new CalendarScheduleCodePairTransfer();
        responseOverride = day;
        try {
            post("schedule-no-slots", "uncaptured", operation, "", "published", 200);
            slot.setScheduleCode('A');
            day.setTimeSlots(new CalendarScheduleCodePairTransfer[] {null, new CalendarScheduleCodePairTransfer(), slot});
            var bytes = exchange("schedule-slots", "uncaptured", request(operation, "", "published"), 200, operation);
            var body = MessageFactory.newInstance().createMessage(null, new ByteArrayInputStream(bytes)).getSOAPBody();
            assertThat(body.getElementsByTagName("timeSlots").getLength()).isEqualTo(3);
            var codes = body.getElementsByTagName("scheduleCode");
            assertThat(codes.getLength()).isEqualTo(1);
            assertThat(codes.item(0).getTextContent()).isEqualTo("A");
        } finally {
            responseOverride = null;
        }
        slot.setScheduleCode((char) 1);
        characterResponse(operation, "", day, "scheduleCode");
    }

    private void characterResponse(String operation, String args, Object result, String field) throws Exception {
        responseOverride = result;
        try {
            var factory = MessageFactory.newInstance();
            for (var profile : XmlWireProfile.values()) {
                boolean numeric = profile.numericCharacters();
                String key = "character-" + operation + "-" + profile.wireName();
                var bytes = exchange(key, "uncaptured", request(operation, args, profile.wireName()),
                        numeric ? 200 : 500, operation);
                var body = factory.createMessage(null, new ByteArrayInputStream(bytes)).getSOAPBody();
                if (numeric) {
                    var fields = body.getElementsByTagName(field);
                    assertThat(fields.item(fields.getLength() - 1).getTextContent()).as(key).isEqualTo("1");
                } else {
                    assertThat(body.getFault().getFaultCodeAsQName().getLocalPart()).as(key).isEqualTo("Server");
                    assertThat(body.getFault().getFaultString()).as(key).contains("Character cannot be represented");
                }
            }
        } finally {
            responseOverride = null;
        }
    }

    // Verify the HTTP codec writes the deferred field for each drug, without leaking order between rows.
    private void bulkPrescriptionResponses() throws Exception {
        String operation = "PrescriptionService.getPrescriptionUpdatedAfterDate";
        var row = (PrescriptionTransfer) populated("getPrescription");
        responseOverride = new PrescriptionTransfer[] {row, row};
        try {
            for (var profile : List.of(XmlWireProfile.PUBLISHED, XmlWireProfile.GLASSFISH_LEGACY)) {
                var request = request(operation, "<arg0>2026-01-01T00:00:00Z</arg0><arg1>2</arg1>", profile.wireName());
                var bytes = exchange("bulk-rx-" + profile.wireName(), "uncaptured", request, 200, operation);
                var body = MessageFactory.newInstance().createMessage(null, new ByteArrayInputStream(bytes)).getSOAPBody();
                var drugs = body.getElementsByTagName("drugs");
                assertThat(drugs.getLength()).isEqualTo(4);
                for (int i = 0; i < drugs.getLength(); i++) {
                    var drug = (org.w3c.dom.Element) drugs.item(i);
                    var treatment = drug.getElementsByTagName("eTreatmentType");
                    assertThat(treatment.getLength()).isEqualTo(1);
                    assertThat(treatment.item(0).getTextContent()).isEqualTo(TEXT);
                    assertThat(drug.getLastChild().getLocalName()).isEqualTo(
                            profile == XmlWireProfile.GLASSFISH_LEGACY ? "eTreatmentType" : "unitName");
                }
            }
        } finally {
            responseOverride = null;
        }
        post("bulk-rx-invalid", "uncaptured", operation, "<arg1>invalid</arg1>", "glassfish-legacy", 500);
    }

    private void inlineDocumentResponses() throws Exception {
        var document = new DocumentTransfer();
        document.setStatus('A');
        document.setFileContents(new byte[] {0, 1, 2, -1});
        String operation = "DocumentService.getDocumentsByDemographicIdAfter";
        responseOverride = new DocumentTransfer[] {document};
        try {
            var factory = MessageFactory.newInstance();
            for (var profile : List.of(XmlWireProfile.GLASSFISH_LEGACY, XmlWireProfile.MOXY_LEGACY)) {
                var bytes = exchange("inline-" + profile.wireName(), "uncaptured",
                        request(operation, "", profile.wireName()), 200, operation);
                var body = factory.createMessage(null, new ByteArrayInputStream(bytes)).getSOAPBody();
                var encoded = body.getElementsByTagName("fileContents").item(0).getTextContent();
                assertThat(Base64.getMimeDecoder().decode(encoded)).isEqualTo(document.getFileContents());
                assertThat(body.getElementsByTagName("status").item(0).getTextContent())
                        .isEqualTo(profile.numericCharacters() ? "65" : "A");
            }
        } finally {
            responseOverride = null;
        }
    }

    // The synthetic fixture provides all required fields after each optional
    // date argument. Derive the positions and wire names independently of the retry list.
    void dateArguments(Properties requests) throws Exception {
        int count = 0;
        for (var type : MetroEndpoints.services().values()) {
            for (var method : type.getDeclaredMethods()) {
                String operation = MetroEndpoints.serviceName(type) + "." + method.getName();
                if (!requests.containsKey(operation)) continue;
                var parameters = method.getParameters();
                for (int i = 0; i < parameters.length; i++) {
                    var parameter = parameters[i];
                    if (parameter.getType() != Date.class && parameter.getType() != Calendar.class) continue;
                    var annotation = parameter.getAnnotation(WebParam.class);
                    String name = annotation == null ? "arg" + i : annotation.name();
                    String args = "<" + name + ">2026-01-02-03:30</" + name + ">" + requests.getProperty(operation);
                    String key = "date-only-" + operation + "-" + name;
                    post(key, "uncaptured", operation, args, "published", 200);
                    Object value = received.get(i);
                    var instant = value instanceof Calendar cal ? cal.toInstant() : ((Date) value).toInstant();
                    assertThat(instant).as(key).isEqualTo(Instant.parse("2026-01-02T03:30:00Z"));
                    count++;
                }
            }
        }
        assertThat(count).isEqualTo(31);
        String range = "ScheduleService.getAppointmentsForDateRangeAndProvider";
        post("date-range", "uncaptured", range, "<arg0>2026-01-02</arg0><arg1>2026-01-03Z</arg1>", "published", 200);
        assertThat(received.get(0)).isEqualTo(Date.from(LocalDate.of(2026, 1, 2).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        assertThat(received.get(1)).isEqualTo(Date.from(Instant.parse("2026-01-03T00:00:00Z")));
        int index = 0;
        for (String invalid : List.of("", "2026-02-30", "2026-01-03+15:00", "<date>2026-01-03</date>")) {
            post("date-range-invalid-" + ++index, "uncaptured", range,
                    "<arg0>2026-01-02</arg0><arg1>" + invalid + "</arg1>", "published", 500);
        }
        post("date-range-duplicate", "uncaptured", range,
                "<arg0>2026-01-02</arg0><arg0>2026-01-03</arg0>", "published", 500);
        post("date-missing-size", "uncaptured", "ScheduleService.getAppointmentsUpdatedAfterDate",
                "<arg0>2026-01-02</arg0><arg2>false</arg2>", "published", 500);
    }

    private void login(String key, String path, Charset charset, String action, int status) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base + path))
                .header("Content-Type", "text/xml; charset=" + charset.name());
        if (action != null) request.header("SOAPAction", action);
        String xml = WireProbe.envelope(WireProbe.operation("login", LOGIN_ARGS), null);
        request.POST(HttpRequest.BodyPublishers.ofString(xml, charset));
        exchange(key, "http", request, status, status == 200 ? LOGIN : null);
        if (status == 200) assertThat(received).as(key).isEqualTo(List.of("42", "école"));
    }

    private void soapMediaTypes() throws Exception {
        var plain = request(LOGIN, LOGIN_ARGS, "published").setHeader("Content-Type", "TEXT/XML");
        exchange("uppercase-media-type", "uncaptured", plain, 200, LOGIN);
        assertThat(received).isEqualTo(List.of("42", "école"));

        String xml = WireProbe.envelope(WireProbe.operation("login", LOGIN_ARGS), null);
        var latin = request(LOGIN, LOGIN_ARGS, "published").setHeader("Content-Type", "Text/Xml; charset=\"ISO-8859-1\"")
                .POST(HttpRequest.BodyPublishers.ofString(xml, ISO_8859_1));
        exchange("mixed-case-media-type", "uncaptured", latin, 200, LOGIN);
        assertThat(received).isEqualTo(List.of("42", "école"));
        soapCharsetAliases(xml);

        var unsupported = request(LOGIN, LOGIN_ARGS, "published").setHeader("Content-Type", "TEXT/XML-OTHER");
        exchange("unsupported-media-type", "uncaptured", unsupported, 415, null);
    }

    // Parse the reply bytes. An alias can cause an invalid XML declaration or
    // silently replace an unencodable character instead of escaping it.
    private void soapCharsetAliases(String xml) throws Exception {
        var result = new LoginResultTransfer();
        result.setSecurityTokenKey("écho");
        responseOverride = result;
        try {
            int index = 0;
            for (String alias : List.of("\"ISO_8859-1:1987\"", "8859_1", "819",
                    "819;", "\"ISO_8859-1:1987\";", "819; ; note=a", "ISO-8859-1;;note=a")) {
                checkAlias(++index, alias, xml, ISO_8859_1, "écho");
            }
            for (String alias : List.of("ANSI_X3.4-1968", "ISO646-US", "IBM367", "cp5348", "ISO-10646-UCS-2")) {
                checkAlias(++index, alias, xml.replace("é", "&#233;"), Charset.forName(alias), "écho");
            }
            result.setSecurityTokenKey("эхо");
            checkAlias(++index, "cp1251", xml.replace("é", "&#233;"), Charset.forName("windows-1251"), "эхо");
        } finally {
            responseOverride = null;
        }
    }

    private void checkAlias(int index, String alias, String xml, Charset charset, String expected) throws Exception {
        var request = request(LOGIN, LOGIN_ARGS, "published").setHeader("Content-Type", "Text/Xml; charset=" + alias)
                .POST(HttpRequest.BodyPublishers.ofString(xml, charset));
        byte[] bytes = exchange("charset-alias-" + index, "uncaptured", request, 200, LOGIN);
        assertThat(received).as(alias).isEqualTo(List.of("42", "école"));
        var reply = XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder()
                .parse(new ByteArrayInputStream(bytes));
        assertThat(reply.getElementsByTagName("securityTokenKey").item(0).getTextContent()).as(alias).isEqualTo(expected);
    }

    private void legacyArguments() throws Exception {
        for (String method : List.of(LOGIN, "LoginService.login2")) {
            post(method + "-reversed", "arguments", method, "<arg1>alpha</arg1><arg0>42</arg0>", "published", 200);
            assertThat(received).isEqualTo(List.of("42", "alpha"));
            post(method + "-nil", "arguments", method, "<arg0 xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\""
                    + " xsi:nil=\"true\"/><arg1>alpha</arg1>", "published", 200);
            assertThat(received).isEqualTo(List.of("", "alpha"));
        }
        typedReversedLogin();
        post("empty-id", "arguments", "ScheduleService.getAppointment", "<arg0/>", "published", 200);
        assertThat(received).isEqualTo(List.of(0));
        post("no-bool", "arguments", "ScheduleService.getAppointment2", "<arg0>42</arg0>", "published", 200);
        assertThat(received).isEqualTo(List.of(42, false));
        for (String method : List.of("getAppointmentsForProvider2", "getAppointmentsUpdatedAfterDate",
                "getAppointmentArchivesUpdatedAfterDate", "getAppointmentsForPatient2",
                "getAppointmentsForDateRangeAndProvider2", "getAppointmentsByProgramProviderDemographicDate",
                "getAppointmentsByDemographicIdAfter", "testTimeZone_1492_05_12_18_26_32")) {
            String args = switch (method) {
                case "getAppointmentsForProvider2" -> "<arg0>42</arg0><arg1>2026-01-01T00:00:00Z</arg1>";
                case "getAppointmentsUpdatedAfterDate", "getAppointmentArchivesUpdatedAfterDate" -> "<arg1>1</arg1>";
                case "getAppointmentsForPatient2" -> "<arg1>1</arg1><arg2>1</arg2>";
                case "getAppointmentsByProgramProviderDemographicDate" -> "<arg4>1</arg4>";
                default -> "";
            };
            post("no-gmt-" + method, "uncaptured", "ScheduleService." + method, args, "published", 200);
            assertThat(received.getLast()).as(method).isEqualTo(false);
        }
        post("no-active", "uncaptured", "ProviderService.getProviders", "", "published", 200);
        assertThat(received).isEqualTo(List.of(false));
        post("calendar-date", "uncaptured", "ScheduleService.getAppointmentsForProvider2",
                "<arg0>42</arg0><arg1>2026-01-01Z</arg1><arg2>true</arg2>", "published", 200);
        assertThat(((Calendar) received.get(1)).toInstant().toString()).isEqualTo("2026-01-01T00:00:00Z");
        post("range-dates", "uncaptured", "ScheduleService.getAppointmentsForDateRangeAndProvider2",
                "<arg0>2026-01-01Z</arg0><arg1>2026-01-02+02:00</arg1><arg2>42</arg2>", "published", 200);
        assertThat(((Date) received.get(1)).toInstant().toString()).isEqualTo("2026-01-01T22:00:00Z");
        assertThat(received.getLast()).isEqualTo(false);
        post("invalid-calendar", "uncaptured", "ScheduleService.getAppointmentsForProvider2",
                "<arg1>2026-02-30</arg1><arg2>true</arg2>", "published", 500);
        for (String flag : List.of("True", "1", "true")) {
            post("bool-" + flag, "arguments", "ScheduleService.getAppointment2",
                    "<arg0>42</arg0><arg1>" + flag + "</arg1>", "published", 200);
            // The legacy boolean converter recognizes only lowercase 'true' and '1' as true.
            assertThat(received).isEqualTo(List.of(42, !"True".equals(flag)));
        }
    }

    private void labUploadArguments() throws Exception {
        String operation = "LabUploadService.uploadGammaDynacare";
        String file = "<file_name>sample.txt</file_name>";
        String provider = "<oscar_provider_no>42</oscar_provider_no>";
        String contents = "<contents><![CDATA[synthetic <&>]]></contents>";
        var expected = List.of("sample.txt", "synthetic <&>", "42");
        post("lab-wsdl", "uncaptured", operation, file + contents + provider, "published", 200);
        assertThat(received).isEqualTo(expected);
        // docs/postman-soap-collection.json puts the provider before the lab contents.
        String documented = file + "\n" + provider + "\n" + contents;
        post("lab-postman", "uncaptured", operation, documented, "published", 200);
        assertThat(received).isEqualTo(expected);
        post("lab-duplicate", "uncaptured", operation, documented + contents, "published", 500);
        post("lab-unexpected", "uncaptured", operation, documented + "<extra/>", "published", 500);
        post("lab-nested", "uncaptured", operation, file + provider + "<contents><bad/></contents>", "published", 500);
        post("lab-other-order", "uncaptured", operation, provider + file + contents, "published", 500);
        post("lab-other-operation", "uncaptured", "LabUploadService.uploadCDL", documented, "published", 500);
    }

    private void typedReversedLogin() throws Exception {
        // Reordering triggers a validation retry. Both inherited QName bindings must survive,
        // including the Body's override of an Envelope declaration.
        String typed = """
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"
                            xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                            xmlns:xs="http://www.w3.org/2001/XMLSchema" xmlns:t="urn:shadowed">
                  <s:Body xmlns:t="http://www.w3.org/2001/XMLSchema">
                    <c:login xmlns:c="http://ws.oscarehr.org/">
                      <arg1 xsi:type="t:string">alpha</arg1><arg0 xsi:type="xs:string">42</arg0>
                    </c:login>
                  </s:Body>
                </s:Envelope>
                """;
        var request = HttpRequest.newBuilder(URI.create(base + "LoginService"))
                .header("Content-Type", "text/xml; charset=UTF-8").header("SOAPAction", EMPTY_ACTION)
                .POST(HttpRequest.BodyPublishers.ofString(typed));
        exchange("typed-reversed", "uncaptured", request, 200, LOGIN);
        assertThat(received).isEqualTo(List.of("42", "alpha"));
    }

    private record DateInput(String name, String value, Date expected) { }

    private void dates(String profile) throws Exception {
        var midnight = LocalDate.of(2026, 1, 1).atStartOfDay(ZoneId.systemDefault()).toInstant();
        for (var example : List.of(new DateInput("empty", "", null), new DateInput("spaces", "  ", null),
                new DateInput("date", "2026-01-01", Date.from(midnight)),
                new DateInput("timestamp", "2026-01-01T09:02:03.123-05:00", Date.from(Instant.parse("2026-01-01T14:02:03.123Z"))),
                new DateInput("invalid", "invalid", null))) {
            boolean invalid = example.name().equals("invalid");
            Date expected = example.expected();
            for (String operation : List.of("MeasurementService.addMeasurement",
                    "ScheduleService.addAppointment", "ScheduleService.updateAppointment")) {
                boolean measure = operation.startsWith("MeasurementService.");
                String args = measure
                        ? "<arg0><createDate>%1$s</createDate><dataField>synthetic</dataField><dateObserved>%1$s</dateObserved></arg0>"
                        : "<arg0><appointmentEndDateTime>%1$s</appointmentEndDateTime>"
                        + "<appointmentStartDateTime>%1$s</appointmentStartDateTime><createDateTime>%1$s</createDateTime>"
                        + "<demographicNo>42</demographicNo><programId>1</programId><updateDateTime>%1$s</updateDateTime></arg0>";
                String key = operation + "-" + profile + "-" + example.name();
                post(key, "date", operation, args.formatted(example.value()), profile, invalid ? 500 : 200);
                if (invalid) continue;
                if (measure) {
                    var dto = (MeasurementTransfer) received.getFirst();
                    assertThat(dto.getDataField()).isEqualTo("synthetic");
                    assertThat(dto.getCreateDate()).as(key).isEqualTo(expected);
                    assertThat(dto.getDateObserved()).as(key).isEqualTo(expected);
                } else {
                    var dto = (AppointmentTransfer) received.getFirst();
                    assertThat(dto.getDemographicNo()).isEqualTo(42);
                    for (var field : new Calendar[] {dto.getAppointmentStartDateTime(), dto.getAppointmentEndDateTime(),
                            dto.getCreateDateTime(), dto.getUpdateDateTime()}) {
                        assertThat(field == null ? null : field.getTime()).as(key).isEqualTo(expected);
                    }
                }
            }
        }
    }

    /** A legacy date in one field must never mask a separate structural or conversion error. */
    void checkInvalidInputs() throws Exception {
        int index = 0;
        for (String fields : List.of("<createDate/><unexpected/>", "<createDate/><createDate/>",
                "<createDate/><id>two</id>", "<createDate><inner/></createDate>", "<createDate value='x'/>",
                "<createDate/><dateObserved>invalid</dateObserved>",
                "<createDate/><dataField>x</dataField><appointmentNo>2</appointmentNo>")) {
            post("invalid-" + ++index, "uncaptured", "MeasurementService.addMeasurement",
                    "<arg0>" + fields + "</arg0>", "published", 500);
        }
        post("missing-int", "uncaptured", "ScheduleService.addAppointment",
                "<arg0><appointmentStartDateTime/></arg0>", "published", 500);
        post("bad-bool", "uncaptured", "ScheduleService.getAppointment2",
                "<arg0/><arg1>yes</arg1>", "published", 500);
        post("duplicate-login", "uncaptured", LOGIN, "<arg1>x</arg1><arg0>42</arg0><arg0>43</arg0>", "published", 500);
        System.out.println("Metro legacy inputs: 10 invalid requests rejected before dispatch");
    }

    private void post(String key, String group, String operation, String args, String profile, int status) throws Exception {
        exchange(key, group, request(operation, args, profile), status, status == 200 ? operation : null);
    }

    private HttpRequest.Builder request(String operation, String args, String profile) {
        int dot = operation.indexOf('.');
        var request = HttpRequest.newBuilder(URI.create(base + operation.substring(0, dot)))
                .header("Content-Type", "text/xml; charset=UTF-8").header("SOAPAction", EMPTY_ACTION)
                .header(XmlWireProfile.HEADER, profile);
        String xml = WireProbe.envelope(WireProbe.operation(operation.substring(dot + 1), args),
                operation.startsWith("LoginService.") ? null : "fixture-only");
        return request.POST(HttpRequest.BodyPublishers.ofString(xml));
    }

    private byte[] exchange(String key, String group, HttpRequest.Builder request, int status, String operation) throws Exception {
        received = null;
        var response = client.send(request.timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.ofByteArray());
        var bytes = response.body();
        Files.write(output.resolve(key + ".body"), bytes);
        assertThat(response.statusCode()).as(key).isEqualTo(status);
        assertThat(calls.poll()).as(key).isEqualTo(operation);
        assertThat(calls).as(key).isEmpty();
        if (operation == null) assertThat(received).as(key).isNull();
        var headers = response.headers();
        String profile = headers.firstValue(XmlWireProfile.HEADER).orElse("-");
        if (!group.equals("metadata")) {
            assertThat(profile).as(key).isEqualTo(response.request().headers().firstValue(XmlWireProfile.HEADER).orElse("published"));
        }
        // Extra dispatch assertions have no historical HTTP capture to compare against.
        if (!group.equals("uncaptured")) {
            report.append(String.join("\t", key, group, String.valueOf(status), profile,
                    String.join(",", headers.allValues("Vary")), headers.firstValue("Content-Type").orElseThrow())).append('\n');
        }
        return bytes;
    }

    private static Object populated(String name) {
        var calendar = new GregorianCalendar(TimeZone.getTimeZone("GMT"));
        calendar.setTimeInMillis(1600000000123L);
        var date = calendar.getTime();
        return switch (name) {
            case "getAppointment" -> {
                var appointment = new AppointmentTransfer();
                appointment.setId(7);
                appointment.setName(TEXT);
                appointment.setAppointmentStartDateTime(calendar);
                appointment.setDemographicNo(42);
                yield appointment;
            }
            case "getDocument" -> {
                var document = new DocumentTransfer();
                document.setDocumentNo(7);
                document.setStatus('A');
                document.setDocdesc(TEXT);
                document.setUpdatedatetime(date);
                yield document;
            }
            case "getDemographic" -> {
                var patient = new DemographicTransfer();
                patient.setDemographicNo(42);
                patient.setFirstName(TEXT);
                patient.setDateJoined(date);
                yield patient;
            }
            case "getScheduleTemplateCodes" -> {
                var code = new ScheduleTemplateCodeTransfer();
                code.setCode('A');
                code.setDescription(TEXT);
                yield new ScheduleTemplateCodeTransfer[] { code, code };
            }
            case "getPrescription" -> {
                var drug = new DrugTransfer();
                drug.setUnitName("mg");
                drug.seteTreatmentType(TEXT);
                var prescription = new PrescriptionTransfer();
                prescription.setId(77);
                prescription.setDatePrescribed(date);
                prescription.setDrugs(new DrugTransfer[] { drug, drug });
                yield prescription;
            }
            case "login" -> {
                var login = new LoginResultTransfer();
                login.setSecurityId(42);
                login.setSecurityTokenKey("synthetic");
                yield login;
            }
            default -> throw new AssertionError(name);
        };
    }
}
