/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.utility.xml.XmlWireProfile;
import io.github.carlos_emr.carlos.webserv.rest.to.model.AllowedAppointmentTypeTransfer;
import io.github.carlos_emr.carlos.webserv.rest.to.model.SearchConfigTo1;
import io.github.carlos_emr.carlos.webserv.transfer_objects.ScheduleTemplateCodeTransfer;
import jakarta.xml.bind.annotation.*;
import java.util.List;
import java.util.Map;
import io.github.carlos_emr.carlos.webserv.rest.RestApplication;
import io.github.carlos_emr.carlos.webserv.rest.RestServlet;
import io.github.carlos_emr.carlos.test.base.RestTestClient;
import io.github.carlos_emr.carlos.test.base.RestTestResponse;
import org.springframework.mock.web.MockServletConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.junit.jupiter.api.*;
import static org.assertj.core.api.Assertions.assertThat;

/** Real Spring WebMVC reader/writer dispatch, including no-header requests immediately after a profiled request. */
@Tag("integration")
@Tag("xml")
class XmlWireProfileIntegrationTest {
    private static final String ADDRESS = "http://localhost/xml-wire-profiles";
    private static RestServlet server;

    @XmlRootElement(name = "value")
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class Payload {
        public Demographic patient;
        public io.github.carlos_emr.carlos.webserv.rest.to.model.AppointmentExtTo appointment;
        public Integer codePoint;
        @jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter(io.github.carlos_emr.carlos.utility.xml.DateXmlAdapter.class)
        @XmlSchemaType(name = "dateTime")
        public java.util.Date legacyDate;
        public ScheduleTemplateCodeTransfer scalar;
        public AllowedAppointmentTypeTransfer array;
        public SearchConfigTo1 map;
        public io.github.carlos_emr.carlos.webserv.transfer_objects.DrugTransfer[] drugs;
    }

    @RequestMapping(value = "/xml", produces = "application/xml")
    public static class Resource {
        @GetMapping
        public Payload get() {
            Payload payload = new Payload();
            payload.appointment = new io.github.carlos_emr.carlos.webserv.rest.to.model.AppointmentExtTo();
            payload.appointment.setAppointmentNo(7); payload.appointment.setDemographicNo(42);
            payload.appointment.setLastName("Synthetic"); payload.appointment.sethPhoneExt("é<&");
            payload.patient = new Demographic();
            payload.patient.setYearOfBirth("1980");
            payload.patient.setMonthOfBirth("07");
            payload.patient.setDateOfBirth("15");
            payload.scalar = new ScheduleTemplateCodeTransfer();
            payload.scalar.setCode('A');
            payload.codePoint = (int) payload.scalar.getCode();
            payload.array = new AllowedAppointmentTypeTransfer();
            payload.array.setCodes(new Character[]{'A', '0', '7', '\0', null, 'é'});
            payload.drugs = new io.github.carlos_emr.carlos.webserv.transfer_objects.DrugTransfer[2];
            for (int i = 0; i < payload.drugs.length; i++) {
                var drug = new io.github.carlos_emr.carlos.webserv.transfer_objects.DrugTransfer();
                drug.seteTreatmentType("treatment-" + i + "é<&");
                drug.setDuration("7"); drug.setUnitName("mg");
                payload.drugs[i] = drug;
            }
            payload.map = new SearchConfigTo1();
            payload.map.setAppointmentCodeDurations(Map.of('A', 3));
            return payload;
        }

        @PostMapping(consumes = "application/xml")
        public Payload echo(@RequestBody Payload payload) {
            payload.codePoint = payload.scalar == null || payload.scalar.getCode() == null
                    ? null : (int) payload.scalar.getCode();
            return payload;
        }
    }

    @BeforeAll
    static void start() throws Exception {
        server = new RestServlet(new RestApplication(List.of(new Resource()),
                List.of(new io.github.carlos_emr.carlos.utility.xml.CompatibilityJaxbProvider()), List.of()));
        server.init(new MockServletConfig());
    }

    @AfterAll
    static void stop() {
        if (server != null) server.destroy();
    }

    private record Result(int status, String body, String profile, String vary) {}

    private static Result call(String profile, String input) {
        var client = RestTestClient.local(ADDRESS, server, new MockHttpServletRequest(), List.of());
        try {
            client.path("/xml").accept("application/xml");
            if (profile != null) client.header(XmlWireProfile.HEADER, profile);
            try (RestTestResponse response = input == null ? client.get() : client.type("application/xml").post(input)) {
                return new Result(response.getStatus(), response.readEntity(String.class),
                        response.getHeaderString(XmlWireProfile.HEADER), response.getHeaderString("Vary"));
            }
        } finally {
            client.close();
        }
    }

    @Test
    void shouldAcceptXmlExtension_withoutExplicitAcceptHeader() {
        try (var client = RestTestClient.local(ADDRESS, server, new MockHttpServletRequest(), List.of());
             var response = client.path("/xml.xml").get()) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getMediaType().getSubtype()).isEqualTo("xml");
            assertThat(response.readEntity(String.class)).contains("<code>A</code>");
        }
    }

    @Test
    void shouldSelectMoxyOrdering_explicitlyWithoutChangingTheDefault() {
        Result legacy = call("moxy-legacy", null);
        assertThat(legacy.status).isEqualTo(200);
        assertThat(legacy.profile).isEqualTo("moxy-legacy");
        assertThat(legacy.body).contains("<birthDay>1980-07-15</birthDay>");
        assertThat(legacy.body.indexOf("<hPhoneExt>")).isLessThan(legacy.body.indexOf("<lastName>"));
        Result normal = call(null, null);
        assertThat(normal.status).isEqualTo(200);
        assertThat(normal.body.indexOf("<hPhoneExt>")).isGreaterThan(normal.body.indexOf("<lastName>"));
    }

    @Test
    void shouldKeepPublishedDefault_afterExplicitMoxyBirthday() {
        Result legacy = call("moxy-date-only-birthday", null);
        assertThat(legacy.status).isEqualTo(200);
        assertThat(legacy.body).contains("<birthDay>1980-07-15</birthDay>", "<code>A</code>");
        assertThat(legacy.profile).isEqualTo("moxy-date-only-birthday");
        assertThat(legacy.vary).contains(XmlWireProfile.HEADER);
        Result normal = call(null, null);
        assertThat(normal.status).isEqualTo(200);
        assertThat(normal.body).contains("<birthDay>1980-07-15T00:00:00", "<code>A</code>");
        assertThat(normal.profile).isEqualTo("published");
    }

    @Test
    void shouldPreserveNumericCharacterIdentity_forScalarsArraysAndMaps() {
        Result legacy = call("glassfish-numeric-characters", null);
        assertThat(legacy.status).isEqualTo(200);
        assertThat(legacy.body).contains("<code>65</code>", "<codes>65</codes>", "<codes>48</codes>",
                "<codes>55</codes>", "<codes>0</codes>", "<codes>233</codes>", "<key>65</key>");
        Result echoed = call("glassfish-numeric-characters", legacy.body);
        assertThat(echoed.status).isEqualTo(200);
        assertThat(echoed.body).isEqualTo(legacy.body);
        Result normal = call(null, null);
        assertThat(normal.body).contains("<code>A</code>", "<codes>0</codes>", "<codes>7</codes>");
    }

    @Test
    void shouldPreserveLegacyDrugSequenceAndNumericCodes_onlyForTheExplicitLegacyProfile() {
        Result legacy = call("glassfish-legacy", null);
        assertThat(legacy.status).isEqualTo(200);
        assertThat(legacy.profile).isEqualTo("glassfish-legacy");
        assertThat(legacy.body).contains("<code>65</code>", "treatment-0é&lt;&amp;", "treatment-1é&lt;&amp;");
        for (String drug : legacy.body.split("<drugs>")) {
            if (!drug.contains("<eTreatmentType>")) continue;
            assertThat(drug.indexOf("<eTreatmentType>")).isGreaterThan(drug.indexOf("<unitName>"));
        }
        Result echo = call("glassfish-legacy", legacy.body);
        assertThat(echo.status).isEqualTo(200);
        assertThat(echo.body).isEqualTo(legacy.body);
        for (String profile : java.util.Arrays.asList(null, "published", "glassfish-numeric-characters")) {
            Result ordinary = call(profile, null);
            assertThat(ordinary.status).isEqualTo(200);
            assertThat(ordinary.body.indexOf("<eTreatmentType>")).isLessThan(ordinary.body.indexOf("<unitName>"));
        }
    }

    @Test
    void shouldDisambiguateSingleDigits_usingOnlyTheRequestedProfile() {
        for (String code : List.of("0", "7")) {
            String xml = "<value><scalar><code>" + code + "</code></scalar></value>";
            Result numeric = call("glassfish-numeric-characters", xml);
            assertThat(numeric.status).isEqualTo(200);
            assertThat(numeric.body).contains("<code>" + code + "</code>", "<codePoint>" + Integer.parseInt(code) + "</codePoint>");
            Result literal = call("published", xml);
            assertThat(literal.status).isEqualTo(200);
            assertThat(literal.body).contains("<code>" + code + "</code>", "<codePoint>" + (int) code.charAt(0) + "</codePoint>");
        }
    }

    @Test
    void shouldRejectMalformedCharacters_withoutSilentlyNullingTheirValues() {
        for (String code : List.of("65536", "-1", "A", "", " 65 ")) {
            Result invalid = call("glassfish-numeric-characters", "<value><scalar><code>" + code + "</code></scalar></value>");
            assertThat(invalid.status).as("numeric code %s", code).isEqualTo(400);
        }
        Result literal = call(null, "<value><map><appointmentCodeDurations><entry><key>65</key><value>1</value>"
                + "</entry></appointmentCodeDurations></map></value>");
        assertThat(literal.status).isEqualTo(400);
    }

    /** Represents the unchanged Glassfish Character reader, without CARLOS package adapters. */
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class OldScalar {
        public int bookinglimit;
        public Character code;
        public String color;
        public String confirm;
        public String description;
        public String duration;
        public Integer id;
    }

    @Test
    void shouldRemainReadableByTheOldNumericClient_withoutItsOwnCompatibilityAdapter() throws Exception {
        var context = org.glassfish.jaxb.runtime.v2.ContextFactory.createContext(new Class<?>[]{OldScalar.class}, Map.of());
        Result numeric = call("glassfish-numeric-characters", null);
        var document = io.github.carlos_emr.carlos.utility.XmlUtils.createSecureDocumentBuilderFactory()
                .newDocumentBuilder().parse(new org.xml.sax.InputSource(new java.io.StringReader(numeric.body)));
        var scalar = document.getElementsByTagName("scalar").item(0);
        document.renameNode(scalar, null, "value");
        var reader = context.createUnmarshaller();
        reader.setEventHandler(event -> false);
        assertThat(reader.unmarshal(new javax.xml.transform.dom.DOMSource(scalar), OldScalar.class).getValue().code)
                .isEqualTo('A');
        for (String text : List.of("0", "7", "48", "55", "233", "65535")) {
            String xml = "<value><scalar><code>" + text + "</code></scalar></value>";
            Result echoed = call("glassfish-numeric-characters", xml);
            assertThat(echoed.status).isEqualTo(200);
            assertThat(echoed.body).contains("<codePoint>" + Integer.parseInt(text) + "</codePoint>");
        }
    }

    @Test
    void shouldKeepProfilesIsolated_acrossConcurrentAndSubsequentRequests() throws Exception {
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(3)) {
            var results = pool.invokeAll(List.<java.util.concurrent.Callable<Result>>of(
                    () -> call("glassfish-numeric-characters", null),
                    () -> call("moxy-date-only-birthday", null),
                    () -> call(null, null)));
            assertThat(results.get(0).get().body).contains("<code>65</code>");
            assertThat(results.get(1).get().body).contains("<birthDay>1980-07-15</birthDay>", "<code>A</code>");
            assertThat(results.get(2).get().body).contains("<birthDay>1980-07-15T", "<code>A</code>");
        }
        assertThat(call(null, null).profile).isEqualTo("published");
    }

    @Test
    void shouldRetainBlankLegacyRestDates_withoutRelaxingCharacterValidation() {
        Result response = call(null, "<value><legacyDate>   </legacyDate></value>");
        assertThat(response.status).isEqualTo(200);
        assertThat(response.body).doesNotContain("<legacyDate>");
        Result invalid = call(null, "<value><legacyDate/><scalar><code>65</code></scalar></value>");
        assertThat(invalid.status).isEqualTo(400);
    }

    @Test
    void shouldRejectUnknownOrCombinedProfiles_withoutEchoingRawInput() {
        for (String name : List.of("unknown-patient-name", "", "published,moxy-date-only-birthday")) {
            Result invalid = call(name, null);
            assertThat(invalid.status).isEqualTo(400);
            assertThat(invalid.body).doesNotContain("unknown-patient-name");
        }
    }
}
