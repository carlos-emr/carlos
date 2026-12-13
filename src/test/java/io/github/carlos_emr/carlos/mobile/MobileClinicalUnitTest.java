/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentStatus;
import io.github.carlos_emr.carlos.demographic.dto.DemographicHeaderDTO;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.Security;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import java.util.Properties;
import java.util.Set;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

import javax.crypto.KeyGenerator;
import java.sql.Date;
import java.sql.Time;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("unit")
class MobileClinicalUnitTest extends CarlosUnitTestBase {
    private static final ZoneId ZONE = ZoneId.of("America/Toronto");

    @Test
    @ResourceLock("EncryptionUtils.SECRET_KEY_SPEC")
    void shouldBindPagesAndLinksToExactGrantAndSnapshot_whenVisitsTieAcrossBoundary() throws Exception {
        var key = EncryptionUtils.class.getDeclaredField("SECRET_KEY_SPEC");
        key.setAccessible(true);
        Object previous = key.get(null);
        try {
            key.set(null, KeyGenerator.getInstance("AES").generateKey());
            String grant = MobileProof.random();
            String link = MobileReferences.reference("visit", grant, 19, 43);
            assertThat(MobileReferences.visit("visit", grant, link)).isEqualTo(new MobileReferences.Link(19, 43));
            assertThat(assertThrows(MobileError.class, () -> MobileReferences.visit("patient", grant, link)).status)
                    .isEqualTo(404);
            assertThrows(MobileError.class, () -> MobileReferences.visit("visit", "other", link));
            assertThrows(MobileError.class, () -> MobileReferences.visit("visit", grant, link.substring(5)));
            var rows = new ArrayList<MobileVisits.Visit>();
            for (int i = 1; i <= 26; i++) {
                rows.add(new MobileVisits.Visit(i, 43, OffsetDateTime.parse("2026-10-01T12:00:00-04:00"), 10, "booked"));
            }
            rows.sort(MobileVisits.ORDER.reversed());
            Function<MobileVisits.Visit, Integer> ids = MobileVisits.Visit::id;
            var first = MobileClinical.page(rows, grant, link, Map.of(), null, ids);
            String cursor = first.nextCursor();
            assertThat(first.items()).hasSize(25).isSortedAccordingTo(java.util.Comparator.reverseOrder());
            assertThat(first.items().getLast()).isEqualTo(2);
            var last = MobileClinical.page(rows, grant, link, Map.of(), cursor, ids);
            assertThat(last.items()).containsExactly(1);
            assertThat(last.nextCursor()).isNull();
            assertThrows(MobileError.class, () -> MobileClinical.page(rows, "other", link, Map.of(), cursor, ids));
            assertThrows(MobileError.class, () -> MobileClinical.page(rows, grant, "other", Map.of(), cursor, ids));
            rows.removeFirst();
            assertThat(assertThrows(MobileError.class,
                    () -> MobileClinical.page(rows, grant, link, Map.of(), cursor, ids)).status).isEqualTo(409);
        } finally {
            key.set(null, previous);
        }
    }

    @Test
    void shouldUseAllRowsWithoutExposingDescriptions_whenHistoricalCodeIsInactive() {
        List<AppointmentStatus> statuses = new ArrayList<>();
        for (int i = 0; i < 105; i++) {
            var status = new AppointmentStatus();
            status.setStatus("code" + i);
            statuses.add(status);
        }
        for (String code : List.of("B", "t")) {
            var status = new AppointmentStatus();
            status.setStatus(code);
            status.setDescription("private clinic text");
            status.setActive("B".equals(code) ? 0 : 1);
            statuses.add(status);
        }
        var catalogue = new MobileVisits("B:completed,t:booked", statuses);
        assertThat(catalogue.legend(Locale.CANADA_FRENCH)).containsExactly(new MobileVisits.Status("booked", "Planifié"));
        assertThat(catalogue.resolve("B", true)).isEqualTo("completed");
        assertThat(catalogue.resolve("B", false)).isNull();
        assertThat(catalogue.resolve("t1", false)).isEqualTo("booked");
        for (String code : List.of("C", "CS", "D", "DS", "N", "NS")) assertThat(catalogue.resolve(code, true)).isNull();
        assertThat(assertThrows(MobileError.class, () -> catalogue.resolve("?", true)).status).isEqualTo(503);
        assertThrows(MobileError.class, () -> new MobileVisits("C:booked", statuses));
    }

    @Test
    void shouldPreservePartialBirthAndTypedFields_whenUnapprovedDataExists() throws Exception {
        var header = new DemographicHeaderDTO();
        assertThat(MobileVisits.birth(header)).isNull();
        header.setYearOfBirth("1996");
        assertThat(MobileVisits.birth(header)).isEqualTo("1996");
        header.setMonthOfBirth("2");
        assertThat(MobileVisits.birth(header)).isEqualTo("1996-02");
        header.setDateOfBirth("29");
        assertThat(MobileVisits.birth(header)).isEqualTo("1996-02-29");
        header.setDateOfBirth("30");
        assertThrows(MobileError.class, () -> MobileVisits.birth(header));
        var json = new ObjectMapper();
        var row = new MobileClinical.Scheduled("opaque", "2026-07-01T12:00-04:00", 15, "booked", null);
        assertThat(json.valueToTree(row).size()).isEqualTo(4);
        assertThat(json.valueToTree(row).has("patientLabel")).isFalse();
        assertThat(json.valueToTree(new MobileClinical.Card("link", "Example", "1996", null)).size()).isEqualTo(3);
    }

    @Test
    void shouldRejectMissingHourAndUseFirstAutumnOffset_whenClocksChange() {
        var row = new Appointment();
        row.setId(38);
        row.setDemographicNo(12);
        row.setAppointmentDate(Date.valueOf("2026-03-08"));
        row.setStartTime(Time.valueOf("02:00:00"));
        row.setEndTime(Time.valueOf("02:15:00"));
        assertThat(assertThrows(MobileError.class, () -> MobileVisits.project(row, ZONE, "booked")).status).isEqualTo(503);
        row.setStartTime(Time.valueOf("01:45:00"));
        assertThrows(MobileError.class, () -> MobileVisits.project(row, ZONE, "booked"));
        row.setEndTime(Time.valueOf("03:15:00"));
        assertThat(MobileVisits.project(row, ZONE, "booked").duration()).isEqualTo(30);
        row.setAppointmentDate(Date.valueOf("2026-11-01"));
        assertThat(MobileVisits.project(row, ZONE, "booked").duration()).isEqualTo(150);
        row.setStartTime(Time.valueOf("01:00:00"));
        row.setEndTime(Time.valueOf("01:15:00"));
        assertThat(MobileVisits.project(row, ZONE, "booked").start().toString()).isEqualTo("2026-11-01T01:00-04:00");
        row.setStartTime(Time.valueOf("23:45:00"));
        row.setEndTime(Time.valueOf("00:00:00"));
        assertThat(MobileVisits.project(row, ZONE, "booked").duration()).isEqualTo(15);
    }

    @Test
    void shouldFailExplicitly_whenAnAlternativeManagerOrDaoDoesNotImplementFilteredReads() {
        var dao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao.class,
                org.mockito.Mockito.CALLS_REAL_METHODS);
        var schedule = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.ScheduleManager.class,
                org.mockito.Mockito.CALLS_REAL_METHODS);
        var appointments = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.AppointmentManager.class,
                org.mockito.Mockito.CALLS_REAL_METHODS);
        assertThrows(UnsupportedOperationException.class, () -> schedule.getStatusCatalogue(null, true));
        assertThrows(UnsupportedOperationException.class, () -> appointments.getOwnHistory(null, 1, null, null, 0, 100));
        assertThrows(UnsupportedOperationException.class, () -> dao.getProviderHistory(1, "1", 1, null, null, 0, 100));
        var standard = new io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDaoImpl();
        assertThrows(IllegalArgumentException.class,
                () -> standard.getProviderHistory(1, "1", 1, null, null, 0, 251));
    }

    @Test
    void shouldIsolateMappingErrorsAndDistinguishPermissionOutages_fromAValidEmptyDay() {
        var props = new Properties();
        props.setProperty("mobile.facilityMapping", "program");
        props.setProperty("mobile.statuses", "H:arrived");
        var schedule = org.mockito.Mockito.mock(ScheduleManager.class);
        var policy = org.mockito.Mockito.mock(SecurityInfoManager.class);
        var merged = org.mockito.Mockito.mock(DemographicMergedDao.class);
        var clinical = new MobileClinical(schedule, null, null, policy, null, merged, new MobileSettings(props));
        var config = new MobileSettings.Config("https://example.test", "https://app.example.test", ZONE, true, true);
        var actor = new LoggedInInfo();
        var provider = new Provider();
        provider.setProviderNo("720001");
        actor.setLoggedInProvider(provider);
        var facility = new Facility();
        facility.setId(7);
        actor.setCurrentFacility(facility);
        var login = new Security();
        login.setId(1);
        actor.setLoggedInSecurity(login);
        var grant = org.mockito.Mockito.mock(OAuth2Authorization.class);
        org.mockito.Mockito.when(grant.getId()).thenReturn("synthetic");
        var access = new MobileGrants.Access(actor, grant, Set.of("schedule.read"));
        var code = new AppointmentStatus();
        code.setStatus("H");
        code.setActive(1);
        org.mockito.Mockito.when(schedule.getStatusCatalogue(actor, true)).thenReturn(List.of(code));
        var day = Date.valueOf(java.time.LocalDate.now(ZONE));
        var slot = new Appointment();
        slot.setProviderNo("720001");
        slot.setDemographicNo(100);
        slot.setStatus("CS");
        org.mockito.Mockito.when(schedule.getDayAppointments(actor, "720001", day)).thenReturn(List.of(slot));
        org.mockito.Mockito.when(policy.hasPrivilegeReadOnlyOrThrow(actor, "_appointment", "r", null)).thenReturn(true);
        org.mockito.Mockito.when(policy.hasPrivilegeReadOnlyOrThrow(actor, "_appointment", "r", "100")).thenReturn(true);
        org.mockito.Mockito.when(policy.isAllowedAccessToPatientRecord(actor, 100)).thenReturn(true);
        java.util.function.Supplier<Object> read = () -> clinical.read(access, config, "schedule", null,
                Map.of("date", day.toString()), Locale.ENGLISH);
        assertThat(((MobileClinical.Page<?>) read.get()).items()).isEmpty();
        slot.setStatus("H");
        assertThat(assertThrows(MobileError.class, read::get).code).isEqualTo("facility_mapping_unavailable");
        assertThat(clinical.features(config, access.scopes())).containsExactly("schedule.read");
        org.mockito.Mockito.when(policy.isAllowedAccessToPatientRecord(actor, 100)).thenReturn(false)
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("synthetic"));
        assertThat(((MobileClinical.Page<?>) read.get()).items()).isEmpty();
        assertThrows(org.springframework.dao.DataAccessResourceFailureException.class, read::get);
        logActionMock.verify(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.schedule", "storage_unavailable",
                MobileProof.digest("synthetic:schedule"), null, "login=1 facility=7"));
        assertThat(clinical.features(config, access.scopes())).isEmpty();
    }

    @Test
    void shouldWithholdResponse_whenAuditOrAScopeIsMissing() {
        var props = new Properties();
        props.setProperty("mobile.facilityMapping", "program");
        props.setProperty("mobile.statuses", "H:arrived");
        var schedule = org.mockito.Mockito.mock(ScheduleManager.class);
        var clinical = new MobileClinical(schedule, null, null, null, null, null, new MobileSettings(props));
        var config = new MobileSettings.Config("https://example.test", "https://app.example.test", ZONE, true, true);
        var actor = new LoggedInInfo();
        var facility = new Facility();
        facility.setId(7);
        actor.setCurrentFacility(facility);
        var login = new Security();
        login.setId(1);
        actor.setLoggedInSecurity(login);
        var grant = org.mockito.Mockito.mock(OAuth2Authorization.class);
        org.mockito.Mockito.when(grant.getId()).thenReturn("synthetic");
        var access = new MobileGrants.Access(actor, grant, Set.of("schedule.read"));
        assertThat(assertThrows(MobileError.class, () ->
                clinical.read(access, config, "card", "test", Map.of(), Locale.ENGLISH)).status).isEqualTo(403);
        logActionMock.verify(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.card", "insufficient_scope",
                MobileProof.digest("synthetic:test"), null, "login=1 facility=7"));

        var paused = new MobileSettings.Config(config.issuer(), config.redirect(), ZONE, true, false);
        assertThat(assertThrows(MobileError.class, () ->
                clinical.read(access, paused, "schedule", null, Map.of(), Locale.ENGLISH)).code).isEqualTo("clinical_suspended");
        logActionMock.verify(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.schedule", "clinical_suspended",
                MobileProof.digest("synthetic:schedule"), null, "login=1 facility=7"));

        logActionMock.when(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.card", "insufficient_scope",
                MobileProof.digest("synthetic:test"), null, "login=1 facility=7"))
                .thenThrow(new IllegalStateException("unavailable"));
        var rejected = assertThrows(MobileError.class, () ->
                clinical.read(access, config, "card", "test", Map.of(), Locale.ENGLISH));
        assertThat(rejected.status).isEqualTo(503);
        assertThat(rejected.code).isEqualTo("audit_unavailable");
        assertThat(clinical.features(config, access.scopes())).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(schedule);
        var code = new AppointmentStatus();
        code.setStatus("H");
        code.setActive(1);
        org.mockito.Mockito.when(schedule.getStatusCatalogue(actor, true)).thenReturn(List.of(code));
        logActionMock.when(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.schedule", "invalid_date",
                MobileProof.digest("synthetic:schedule"), null, "login=1 facility=7"))
                .thenThrow(new IllegalStateException("unavailable"));
        var invalid = assertThrows(MobileError.class, () ->
                clinical.read(access, config, "schedule", null, Map.of("date", "invalid"), Locale.ENGLISH));
        assertThat(invalid.status).isEqualTo(503);
        assertThat(invalid.code).isEqualTo("audit_unavailable");
        assertThat(clinical.features(config, access.scopes())).isEmpty();
        clinical.read(access, config, "statuses", null, Map.of(), Locale.ENGLISH);
        assertThat(clinical.features(config, access.scopes())).containsExactly("schedule.read");

        logActionMock.when(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.statuses", "authorized",
                MobileProof.digest("synthetic:statuses"), null, "login=1 facility=7"))
                .thenThrow(new IllegalStateException("unavailable"));
        var failure = assertThrows(MobileError.class, () ->
                clinical.read(access, config, "statuses", null, Map.of(), Locale.ENGLISH));
        assertThat(failure.status).isEqualTo(503);
        assertThat(failure.code).isEqualTo("audit_unavailable");
        assertThat(clinical.features(config, access.scopes())).isEmpty();
    }
}
