/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import java.time.LocalDate;
import org.mockito.Mockito;
import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao.VisitRow;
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
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import jakarta.persistence.PersistenceException;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Properties;
import java.util.Set;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

import javax.crypto.KeyGenerator;
import java.sql.Date;
import java.sql.Time;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("unit")
class MobileClinicalUnitTest extends CarlosUnitTestBase {
    private static final ZoneId ZONE = ZoneId.of("America/Toronto");

    private static MobileGrantsService.Grant syntheticGrant() {
        return new MobileGrantsService.Grant("synthetic", "token", "https://example.test", "https://example.test",
                "jkt", Set.of("schedule.read"), Instant.now().plusSeconds(900),
                new MobileDao.Device("jkt", 1, "720001", 7, Instant.now().plusSeconds(86400).getEpochSecond(), true));
    }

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
            assertThat(link).matches("[A-Za-z0-9_-]{48,512}");
            assertThat(MobileReferences.keyIdOf(link)).isEqualTo("k1");
            String rotated = MobileReferences.reference("visit", grant, 19, 43, "k2");
            assertThat(rotated).matches("[A-Za-z0-9_-]{48,512}");
            assertThat(MobileReferences.keyIdOf(rotated)).isEqualTo("k2");
            assertThat(MobileReferences.visit("visit", grant, link)).isEqualTo(new MobileReferences.Link(19, 43));
            assertThat(MobileReferences.visit("visit", grant, rotated)).isEqualTo(new MobileReferences.Link(19, 43));
            assertThat(assertThrows(MobileError.class, () -> MobileReferences.visit("patient", grant, link)).status)
                    .isEqualTo(404);
            assertThrows(MobileError.class, () -> MobileReferences.visit("visit", "other", link));
            assertThrows(MobileError.class, () -> MobileReferences.visit("visit", grant, link.substring(5)));

            LocalDate window = LocalDate.of(2026, 3, 9);
            var position = new MobileReferences.Keyset(LocalDate.of(2026, 3, 8), LocalTime.of(12, 0), 2,
                    MobileProof.digest("snapshot"));
            String cursor = MobileReferences.keysetCursor(grant, link, window, position, "k2");
            assertThat(cursor).matches("[A-Za-z0-9_-]{48,512}");
            assertThat(MobileReferences.keyIdOf(cursor)).isEqualTo("k2");
            assertThat(MobileReferences.openKeyset(cursor, grant, link, window)).isEqualTo(position);
            assertThat(MobileReferences.openKeyset(null, grant, link, window)).isNull();
            assertThat(assertThrows(MobileError.class,
                    () -> MobileReferences.openKeyset(cursor, "other", link, window)).status).isEqualTo(400);
            assertThat(assertThrows(MobileError.class,
                    () -> MobileReferences.openKeyset(cursor, grant, "other", window)).status).isEqualTo(400);
            assertThat(assertThrows(MobileError.class,
                    () -> MobileReferences.openKeyset(cursor, grant, link, window.plusDays(1))).status).isEqualTo(409);
            assertThat(assertThrows(MobileError.class,
                    () -> MobileReferences.openKeyset(cursor.substring(4), grant, link, window)).status).isEqualTo(400);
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
        for (String invalid : List.of("+2", "０２", "002", "-2")) {
            header.setMonthOfBirth(invalid);
            assertThrows(MobileError.class, () -> MobileVisits.birth(header));
            header.setMonthOfBirth("02");
            header.setDateOfBirth(invalid);
            assertThrows(MobileError.class, () -> MobileVisits.birth(header));
            header.setDateOfBirth("03");
        }
        header.setDateOfBirth("30");
        assertThrows(MobileError.class, () -> MobileVisits.birth(header));
        var json = new ObjectMapper();
        var row = new MobileClinicalService.Scheduled("opaque", "2026-07-01T12:00-04:00", 15, "booked", null);
        assertThat(json.valueToTree(row).size()).isEqualTo(4);
        assertThat(json.valueToTree(row).has("patientLabel")).isFalse();
        assertThat(json.valueToTree(new MobileClinicalService.Card("link", "Example", "1996", null)).size()).isEqualTo(3);
    }

    @Test
    void shouldRejectMissingHourAndUseFirstAutumnOffset_whenClocksChange() {
        var row = new Appointment();
        row.setId(38);
        row.setDemographicNo(12);
        row.setAppointmentDate(Date.valueOf("2026-03-08"));
        row.setStartTime(Time.valueOf("02:00:00"));
        row.setEndTime(Time.valueOf("02:15:00"));
        assertThat(assertThrows(MobileError.class, () -> MobileVisits.project(visit(row, false), ZONE, "booked")).status).isEqualTo(503);
        row.setStartTime(Time.valueOf("01:45:00"));
        assertThrows(MobileError.class, () -> MobileVisits.project(visit(row, false), ZONE, "booked"));
        row.setEndTime(Time.valueOf("03:14:00"));
        assertThat(MobileVisits.project(visit(row, false), ZONE, "booked").duration()).isEqualTo(30);
        row.setAppointmentDate(Date.valueOf("2026-11-01"));
        assertThat(MobileVisits.project(visit(row, false), ZONE, "booked").duration()).isEqualTo(150);
        row.setStartTime(Time.valueOf("01:00:00"));
        row.setEndTime(Time.valueOf("01:15:00"));
        assertThat(MobileVisits.project(visit(row, false), ZONE, "booked").start().toString()).isEqualTo("2026-11-01T01:00-04:00");
        row.setStartTime(Time.valueOf("23:45:00"));
        row.setEndTime(Time.valueOf("23:59:00"));
        assertThat(MobileVisits.project(visit(row, false), ZONE, "booked").duration()).isEqualTo(15);
    }

    @Test
    void shouldFailExplicitly_whenAnAlternativeManagerOrDaoDoesNotImplementFilteredReads() {
        var dao = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao.class,
                org.mockito.Mockito.CALLS_REAL_METHODS);
        var schedule = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.ScheduleManager.class,
                org.mockito.Mockito.CALLS_REAL_METHODS);
        var appointments = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.AppointmentManager.class,
                org.mockito.Mockito.CALLS_REAL_METHODS);
        var patients = Mockito.mock(io.github.carlos_emr.carlos.managers.DemographicManager.class,
                Mockito.CALLS_REAL_METHODS);
        assertThrows(UnsupportedOperationException.class, () -> patients.getReadablePatientLabels(null, Set.of(1)));
        assertThrows(UnsupportedOperationException.class, () -> patients.getHeaderForAuditedRead(null, 1));
        var catalogue = Mockito.mock(io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDao.class,
                Mockito.CALLS_REAL_METHODS);
        assertThrows(UnsupportedOperationException.class, () -> catalogue.findSnapshot(true));
        assertThrows(UnsupportedOperationException.class, () -> schedule.getOwnDay(null, null, 10));
        assertThrows(UnsupportedOperationException.class, () -> schedule.getOwnDayPage(null, null, null, null, 10));
        assertThrows(UnsupportedOperationException.class, () -> appointments.getOwnVisit(null, 1, 1));
        assertThrows(UnsupportedOperationException.class, () -> dao.getProviderVisit("1", 1, 1));
        assertThrows(UnsupportedOperationException.class, () -> dao.getProviderDay("1", null, 10));
        assertThrows(UnsupportedOperationException.class, () -> dao.getProviderDayPage("1", null, null, null, 10));
        assertThrows(UnsupportedOperationException.class, () -> schedule.getStatusCatalogue(null, true));
        assertThrows(UnsupportedOperationException.class, () -> appointments.getOwnHistory(null, 1, 7, null, null, 0, 100));
        assertThrows(UnsupportedOperationException.class, () -> appointments.getOwnHistoryPage(null, 1, 7, null, null, null, null, null, 100));
        assertThrows(UnsupportedOperationException.class, () -> dao.getProviderHistory(1, "1", 1, null, null, 0, 100));
        assertThrows(UnsupportedOperationException.class, () -> dao.getProviderHistoryPage(1, "1", 1, null, null, null, null, null, 100));
        var standard = new io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDaoImpl();
        assertThrows(IllegalArgumentException.class,
                () -> standard.getProviderHistory(1, "1", 1, null, null, 0, 251));
        assertThrows(IllegalArgumentException.class,
                () -> standard.getProviderDayPage("1", null, null, null, 251));
        assertThrows(IllegalArgumentException.class,
                () -> standard.getProviderHistoryPage(1, "1", 1, null, null, null, null, null, 251));
    }

    @Test
    @ResourceLock("EncryptionUtils.SECRET_KEY_SPEC")
    void shouldIsolateMappingErrorsAndDistinguishPermissionOutages_fromAValidEmptyDay() throws Exception {
        var props = new Properties();
        props.setProperty("mobile.facilityMapping", "program");
        props.setProperty("mobile.statuses", "H:arrived");
        var schedule = org.mockito.Mockito.mock(ScheduleManager.class);
        var policy = org.mockito.Mockito.mock(SecurityInfoManager.class);
        var merged = org.mockito.Mockito.mock(DemographicMergedDao.class);
        var legacy = Mockito.mock(io.github.carlos_emr.carlos.managers.DemographicManager.class, Mockito.CALLS_REAL_METHODS);
        var metrics = new MobileMetrics();
        var clinical = new MobileClinicalService(new MobileSettings(props), schedule, null, legacy, merged, policy,
                Mockito.mock(PlatformTransactionManager.class), metrics);
        var config = new MobileSettings.Config("https://example.test", "https://app.example.test", ZONE, true, true);
        var actor = new LoggedInInfo();
        var provider = new Provider();
        provider.setProviderNo("720001");
        actor.setLoggedInProvider(provider);
        var login = new Security();
        login.setId(1);
        actor.setLoggedInSecurity(login);
        var grant = syntheticGrant();
        var access = new MobileGrantsService.Access(actor, grant, Set.of("schedule.read"), "Clinic Seven");
        var code = new AppointmentStatus();
        code.setStatus("H");
        code.setActive(1);
        org.mockito.Mockito.when(schedule.getStatusCatalogue(actor, true)).thenReturn(List.of(code));
        var day = Date.valueOf(java.time.LocalDate.now(ZONE));
        var cancelled = new VisitRow(1, "720001", 100, day.toString(), null, null, "CS", null, null, false);
        var unresolved = new VisitRow(2, "720001", 100, day.toString(), null, null, "H", null, null, false);
        var unknown = new VisitRow(3, "720001", 100, day.toString(), null, null, null, 1, 7, false);
        Mockito.when(schedule.getOwnDayPage(actor, day, null, null, 100))
                .thenReturn(new ScheduleManager.DayPage(List.of(cancelled), null))
                .thenReturn(new ScheduleManager.DayPage(List.of(unresolved), null))
                .thenReturn(new ScheduleManager.DayPage(List.of(unknown), null));
        java.util.function.Supplier<Object> read = () -> clinical.read(access, config, "schedule", null,
                Map.of("date", day.toString()), Locale.ENGLISH);
        assertThat(((MobileClinicalService.Page<?>) read.get()).items()).isEmpty();
        Mockito.verify(merged).findCurrentMergedIds(Set.of(100));
        logActionMock.verify(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.schedule", "authorized",
                MobileProof.digest("synthetic:schedule"), null, "login=1 facility=7 date=" + day));
        var tomorrow = day.toLocalDate().plusDays(1);
        Mockito.when(schedule.getOwnDayPage(actor, Date.valueOf(tomorrow), null, null, 100))
                .thenReturn(new ScheduleManager.DayPage(List.of(), null));
        clinical.read(access, config, "schedule", null, Map.of("date", tomorrow.toString()), Locale.ENGLISH);
        logActionMock.verify(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.schedule", "authorized",
                MobileProof.digest("synthetic:schedule"), null, "login=1 facility=7 date=" + tomorrow));
        assertThat(assertThrows(MobileError.class, read::get).code).isEqualTo("facility_mapping_unavailable");
        assertThat(clinical.features(config, access.scopes())).containsExactly("schedule.read");
        assertThat(assertThrows(MobileError.class, read::get).code).isEqualTo("status_mapping_unavailable");
        assertThat(clinical.features(config, access.scopes())).containsExactly("schedule.read");
        code.setStatus("T");
        assertThat(assertThrows(MobileError.class, read::get).code).isEqualTo("status_mapping_unavailable");
        assertThat(clinical.features(config, access.scopes())).isEmpty();
        code.setStatus("H");
        var visible = new VisitRow(4, "720001", 100, day.toString(), "09:30:00", "09:44:00", "H", 1, 7, false);
        Mockito.when(schedule.getOwnDayPage(actor, day, null, null, 100))
                .thenReturn(new ScheduleManager.DayPage(List.of(visible), null));
        Mockito.when(policy.hasPrivilegeReadOnlyOrThrow(actor, "_demographic", "r", null)).thenReturn(true);
        var named = new MobileGrantsService.Access(actor, grant, Set.of("schedule.read", "patient.basic.read"), "Clinic Seven");
        var failure = assertThrows(MobileError.class, () -> clinical.read(named, config, "schedule", null,
                Map.of("date", day.toString()), Locale.ENGLISH));
        assertThat(failure.status).isEqualTo(503);
        assertThat(failure.code).isEqualTo("patient_lookup_unavailable");
        logActionMock.verify(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.schedule", "patient_lookup_unavailable",
                MobileProof.digest("synthetic:schedule"), null, "login=1 facility=7"));
        var nameless = new java.util.HashMap<Integer, String>();
        nameless.put(100, null);
        Mockito.doReturn(Map.of(100, "")).doReturn(nameless)
                .when(legacy).getReadablePatientLabels(actor, Set.of(100));
        assertThat(assertThrows(MobileError.class, () -> clinical.read(named, config, "schedule", null,
                Map.of("date", day.toString()), Locale.ENGLISH)).code).isEqualTo("patient_lookup_unavailable");
        var key = EncryptionUtils.class.getDeclaredField("SECRET_KEY_SPEC");
        key.setAccessible(true);
        Object previous = key.get(null);
        try {
            key.set(null, KeyGenerator.getInstance("AES").generateKey());
            var namelessPage = (MobileClinicalService.Page<?>) clinical.read(named, config, "schedule", null,
                    Map.of("date", day.toString()), Locale.ENGLISH);
            assertThat(namelessPage.items()).hasSize(1);
            assertThat(((MobileClinicalService.Scheduled) namelessPage.items().getFirst()).patientLabel()).isNull();
        } finally {
            key.set(null, previous);
        }
        Mockito.verify(policy, Mockito.never()).getReadableDemographicIds(Mockito.any(), Mockito.anyCollection());
        Mockito.when(merged.findCurrentMergedIds(Set.of(100))).thenReturn(Set.of(100))
                .thenThrow(new org.springframework.dao.DataAccessResourceFailureException("synthetic"));
        assertThat(((MobileClinicalService.Page<?>) read.get()).items()).isEmpty();
        var storageOutage = assertThrows(MobileError.class, read::get);
        assertThat(storageOutage.status).isEqualTo(503);
        assertThat(storageOutage.code).isEqualTo("storage_unavailable");
        assertThat(metrics.snapshot(clinical.isCircuitOpen()).storageFailures()).isEqualTo(1);
        assertThat(clinical.isCircuitOpen()).isTrue();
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
        var transactions = Mockito.mock(PlatformTransactionManager.class);
        var tx = new org.springframework.transaction.support.SimpleTransactionStatus();
        Mockito.when(transactions.getTransaction(Mockito.any())).thenAnswer(invocation -> {
            org.springframework.transaction.TransactionDefinition definition = invocation.getArgument(0);
            assertThat(definition.isReadOnly()).isTrue();
            assertThat(definition.getIsolationLevel()).isEqualTo(java.sql.Connection.TRANSACTION_REPEATABLE_READ);
            return tx;
        });
        var clinical = new MobileClinicalService(new MobileSettings(props), schedule, null, null, null, null,
                transactions, new MobileMetrics());
        var config = new MobileSettings.Config("https://example.test", "https://app.example.test", ZONE, true, true);
        var actor = new LoggedInInfo();
        var login = new Security();
        login.setId(1);
        actor.setLoggedInSecurity(login);
        var grant = syntheticGrant();
        var access = new MobileGrantsService.Access(actor, grant, Set.of("schedule.read"), "Clinic Seven");
        assertThat(assertThrows(MobileError.class, () ->
                clinical.read(access, config, "card", "test", Map.of(), Locale.ENGLISH)).status).isEqualTo(403);
        logActionMock.verify(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.card", "insufficient_scope",
                MobileProof.digest("synthetic:test"), null, "login=1 facility=7"));

        props.setProperty("mobile.statuses", "H:arrived,H:booked");
        assertThat(clinical.features(config, Set.copyOf(MobileSettings.SCOPES))).containsExactly("profile.read");
        assertThat(assertThrows(MobileError.class, () ->
                clinical.read(access, config, "statuses", null, Map.of(), Locale.ENGLISH)).status).isEqualTo(503);
        props.setProperty("mobile.statuses", "H:arrived");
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
        logActionMock.when(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.statuses", "authorized",
                MobileProof.digest("synthetic:statuses"), null, "login=1 facility=7")).thenAnswer(ignored -> {
                    Mockito.verify(transactions).commit(tx);
                    return null;
                });
        clinical.read(access, config, "statuses", null, Map.of(), Locale.ENGLISH);
        assertThat(clinical.features(config, access.scopes())).containsExactly("schedule.read");

        logActionMock.when(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.schedule", "invalid_date",
                MobileProof.digest("synthetic:schedule"), null, "login=1 facility=7"))
                .thenThrow(new IllegalStateException("unavailable"));
        var invalid = assertThrows(MobileError.class, () ->
                clinical.read(access, config, "schedule", null, Map.of("date", "invalid"), Locale.ENGLISH));
        assertThat(invalid.status).isEqualTo(503);
        assertThat(invalid.code).isEqualTo("audit_unavailable");
        assertThat(clinical.features(config, access.scopes())).isEmpty();
        logActionMock.when(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.statuses", "authorized",
                MobileProof.digest("synthetic:statuses"), null, "login=1 facility=7"))
                .thenThrow(new IllegalStateException("unavailable"));
        var failure = assertThrows(MobileError.class, () ->
                clinical.read(access, config, "statuses", null, Map.of(), Locale.ENGLISH));
        assertThat(failure.status).isEqualTo(503);
        assertThat(failure.code).isEqualTo("audit_unavailable");
        assertThat(clinical.features(config, access.scopes())).isEmpty();
    }

    private static VisitRow visit(Appointment row, boolean imported) {
        return new VisitRow(row.getId(), row.getProviderNo(), row.getDemographicNo(), row.getAppointmentDate().toString(),
                row.getStartTime().toString(), row.getEndTime().toString(), row.getStatus(), row.getProgramId(), 7, imported);
    }

    @Test
    void shouldCountTheNativeLastMinuteAndImportedExclusiveEnd_whenReadingDurations() {
        var row = new Appointment();
        row.setId(1);
        row.setAppointmentDate(Date.valueOf("2026-03-08"));
        row.setStartTime(Time.valueOf("09:30:00"));
        row.setEndTime(Time.valueOf("09:30:00"));
        assertThat(MobileVisits.project(visit(row, false), ZONE, "booked").duration()).isOne();
        assertThrows(MobileError.class, () -> MobileVisits.project(visit(row, true), ZONE, "booked"));
        row.setEndTime(Time.valueOf("09:44:00"));
        assertThat(MobileVisits.project(visit(row, false), ZONE, "booked").duration()).isEqualTo(15);
        row.setEndTime(Time.valueOf("09:45:00"));
        assertThat(MobileVisits.project(visit(row, true), ZONE, "booked").duration()).isEqualTo(15);
        row.setStartTime(Time.valueOf("01:45:00"));
        row.setEndTime(Time.valueOf("03:15:00"));
        assertThat(MobileVisits.project(visit(row, true), ZONE, "booked").duration()).isEqualTo(30);
        row.setStartTime(Time.valueOf("23:45:00"));
        row.setEndTime(Time.valueOf("00:14:00"));
        assertThat(MobileVisits.project(visit(row, false), ZONE, "booked").duration()).isEqualTo(30);
    }

    @Test
    void shouldPreferExactActivityAndFirstSupportedLanguage_forStatusVariants() {
        List<AppointmentStatus> rows = new ArrayList<>();
        for (String code : List.of("t", "t1", "Z1")) {
            var status = new AppointmentStatus();
            status.setStatus(code);
            status.setActive("t1".equals(code) ? 0 : 1);
            rows.add(status);
        }
        var visits = new MobileVisits("t:booked,Z:arrived", rows);
        assertThat(visits.resolve("t1", false)).isNull();
        assertThat(visits.resolve("t1", true)).isEqualTo("booked");
        assertThat(visits.resolve("t2", false)).isEqualTo("booked");
        assertThat(visits.resolve("Z1", false)).isEqualTo("arrived");
        assertThrows(MobileError.class, () -> visits.resolve("Z2", false));
        var noHeader = Mockito.mock(jakarta.servlet.http.HttpServletRequest.class);
        Mockito.when(noHeader.getLocales()).thenReturn(java.util.Collections.enumeration(List.of(Locale.CANADA_FRENCH)));
        assertThat(MobileProtocol.preferredLocale(noHeader)).isEqualTo(Locale.ENGLISH);
        Mockito.when(noHeader.getHeader("Accept-Language")).thenReturn("   ");
        assertThat(MobileProtocol.preferredLocale(noHeader)).isEqualTo(Locale.ENGLISH);
        var withHeader = new org.springframework.mock.web.MockHttpServletRequest();
        withHeader.setPreferredLocales(List.of(Locale.GERMANY, Locale.CANADA_FRENCH));
        assertThat(visits.legend(MobileProtocol.preferredLocale(withHeader))).containsExactly(
                new MobileVisits.Status("arrived", "Arrivé"), new MobileVisits.Status("booked", "Planifié"));
        withHeader.setPreferredLocales(List.of(Locale.ENGLISH, Locale.CANADA_FRENCH));
        assertThat(MobileProtocol.preferredLocale(withHeader)).isEqualTo(Locale.ENGLISH);
        withHeader.setPreferredLocales(List.of(Locale.GERMANY));
        assertThat(MobileProtocol.preferredLocale(withHeader)).isEqualTo(Locale.ENGLISH);
    }

    @Test
    void shouldPreserveFourDigitPartialYears_whileRejectingAmbiguousYears() {
        var header = new DemographicHeaderDTO();
        header.setYearOfBirth("0001");
        assertThat(MobileVisits.birth(header)).isEqualTo("0001");
        header.setMonthOfBirth("02");
        header.setDateOfBirth("03");
        for (String year : List.of("84", "984", "+1984", "１９８４", "19840")) {
            header.setYearOfBirth(year);
            assertThat(assertThrows(MobileError.class, () -> MobileVisits.birth(header)).code)
                    .isEqualTo("invalid_birth_date");
        }
    }

    @Test
    void shouldNotWrapIntoEligibleVisits_forInvalidSqlClockValues() {
        for (String time : List.of("24:00:00", "25:15:00", "-01:00:00", "09:60:00", "09:30:00.01")) {
            var row = new VisitRow(1, "720001", 100, "2026-12-12", time, "09:44:00", "t", 1, 7, false);
            assertThat(assertThrows(MobileError.class, () -> MobileVisits.project(row, ZONE, "booked")).code)
                    .isEqualTo("invalid_visit_time");
        }
    }

    @Test
    void shouldRequireValidStartButNoDuration_forHistory() {
        for (boolean imported : new boolean[]{false, true}) {
            var visit = new VisitRow(1, "720001", 100, "2026-08-19", "09:00:00",
                    imported ? "09:00:00" : "08:59:00", "H", 1, 7, imported);
            assertThat(MobileVisits.history(visit, ZONE, "arrived").start().toLocalTime())
                    .isEqualTo(java.time.LocalTime.of(9, 0));
            assertThrows(MobileError.class, () -> MobileVisits.project(visit, ZONE, "arrived"));
        }
        var invalid = new VisitRow(1, "720001", 100, "2026-08-19", "24:00:00", null, "H", 1, 7, false);
        assertThrows(MobileError.class, () -> MobileVisits.history(invalid, ZONE, "arrived"));
    }

    @Test
    void shouldReturnForbiddenAndNotFound_whenReadDeniedOrOperationUnknown() {
        var props = new Properties();
        props.setProperty("mobile.facilityMapping", "program");
        props.setProperty("mobile.statuses", "H:arrived");
        var schedule = Mockito.mock(ScheduleManager.class);
        var clinical = new MobileClinicalService(new MobileSettings(props), schedule, null, null, null, null,
                Mockito.mock(PlatformTransactionManager.class), new MobileMetrics());
        var config = new MobileSettings.Config("https://example.test", "https://app.example.test", ZONE, true, true);
        var actor = new LoggedInInfo();
        var login = new Security();
        login.setId(1);
        actor.setLoggedInSecurity(login);
        var grant = syntheticGrant();
        var access = new MobileGrantsService.Access(actor, grant, Set.of("schedule.read"), "Clinic Seven");
        var code = new AppointmentStatus();
        code.setStatus("H");
        code.setActive(1);
        Mockito.when(schedule.getStatusCatalogue(actor, true))
                .thenThrow(new jakarta.ws.rs.ForbiddenException("denied"))
                .thenReturn(List.of(code));
        var denied = assertThrows(MobileError.class, () ->
                clinical.read(access, config, "statuses", null, Map.of(), Locale.ENGLISH));
        assertThat(denied.status).isEqualTo(403);
        assertThat(denied.code).isEqualTo("forbidden");
        logActionMock.verify(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.statuses", "forbidden",
                MobileProof.digest("synthetic:statuses"), null, "login=1 facility=7"));
        var missing = assertThrows(MobileError.class, () ->
                clinical.read(access, config, "other", null, Map.of(), Locale.ENGLISH));
        assertThat(missing.status).isEqualTo(404);
        assertThat(missing.code).isEqualTo("not_found");
        logActionMock.verify(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.other", "not_found",
                MobileProof.digest("synthetic:other"), null, "login=1 facility=7"));
    }

    @Test
    void shouldTranslateJpaPersistenceExceptionIntoAudited503Cooldown_whenStorageFails() {
        var props = new Properties();
        props.setProperty("mobile.facilityMapping", "program");
        props.setProperty("mobile.statuses", "H:arrived");
        var schedule = Mockito.mock(ScheduleManager.class);
        var metrics = new MobileMetrics();
        var clinical = new MobileClinicalService(new MobileSettings(props), schedule, null, null, null, null,
                Mockito.mock(PlatformTransactionManager.class), metrics);
        var config = new MobileSettings.Config("https://example.test", "https://app.example.test", ZONE, true, true);
        var actor = new LoggedInInfo();
        var login = new Security();
        login.setId(1);
        actor.setLoggedInSecurity(login);
        var access = new MobileGrantsService.Access(actor, syntheticGrant(), Set.of("schedule.read"), "Clinic Seven");
        Mockito.when(schedule.getStatusCatalogue(actor, true))
                .thenThrow(new PersistenceException("raw Hibernate/JPA failure"));
        var outage = assertThrows(MobileError.class, () ->
                clinical.read(access, config, "statuses", null, Map.of(), Locale.ENGLISH));
        assertThat(outage.status).isEqualTo(503);
        assertThat(outage.code).isEqualTo("storage_unavailable");
        assertThat(clinical.isCircuitOpen()).isTrue();
        assertThat(clinical.features(config, access.scopes())).isEmpty();
        assertThat(metrics.snapshot(clinical.isCircuitOpen()).storageFailures()).isEqualTo(1);
        logActionMock.verify(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.statuses", "storage_unavailable",
                MobileProof.digest("synthetic:statuses"), null, "login=1 facility=7"));
    }

    @Test
    @ResourceLock("EncryptionUtils.SECRET_KEY_SPEC")
    void shouldTranslateUnsupportedManagerDefaultsIntoAudited503_whenAlternativeManagersUsed() throws Exception {
        var props = new Properties();
        props.setProperty("mobile.facilityMapping", "program");
        props.setProperty("mobile.statuses", "H:arrived");
        var schedule = Mockito.mock(ScheduleManager.class, Mockito.CALLS_REAL_METHODS);
        var appointments = Mockito.mock(AppointmentManager.class, Mockito.CALLS_REAL_METHODS);
        var patients = Mockito.mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        var merged = Mockito.mock(DemographicMergedDao.class);
        var policy = Mockito.mock(SecurityInfoManager.class);
        var clinical = new MobileClinicalService(new MobileSettings(props), schedule, appointments, patients, merged,
                policy, Mockito.mock(PlatformTransactionManager.class), new MobileMetrics());
        var config = new MobileSettings.Config("https://example.test", "https://app.example.test", ZONE, true, true);
        var actor = new LoggedInInfo();
        var provider = new Provider();
        provider.setProviderNo("720001");
        actor.setLoggedInProvider(provider);
        var login = new Security();
        login.setId(1);
        actor.setLoggedInSecurity(login);
        var access = new MobileGrantsService.Access(actor, syntheticGrant(),
                Set.of("schedule.read", "patient.basic.read", "appointment.history.read"), "Clinic Seven");

        var statusError = assertThrows(MobileError.class, () ->
                clinical.read(access, config, "statuses", null, Map.of(), Locale.ENGLISH));
        assertThat(statusError.status).isEqualTo(503);
        assertThat(statusError.code).isEqualTo("schedule_unavailable");
        logActionMock.verify(() -> LogAction.addLogStrictInNewTransaction(actor, "Mobile.statuses", "schedule_unavailable",
                MobileProof.digest("synthetic:statuses"), null, "login=1 facility=7"));

        var code = new AppointmentStatus();
        code.setStatus("H");
        code.setActive(1);
        Mockito.doReturn(List.of(code)).when(schedule).getStatusCatalogue(actor, true);
        clinical.read(access, config, "statuses", null, Map.of(), Locale.ENGLISH);
        assertThat(clinical.isCircuitOpen()).isFalse();
        assertThat(clinical.features(config, access.scopes())).contains("schedule.read");
        var day = LocalDate.now(ZONE);
        var dayError = assertThrows(MobileError.class, () ->
                clinical.read(access, config, "schedule", null, Map.of("date", day.toString()), Locale.ENGLISH));
        assertThat(dayError.status).isEqualTo(503);
        assertThat(dayError.code).isEqualTo("schedule_unavailable");
        assertThat(clinical.isCircuitOpen()).isTrue();
        assertThat(clinical.features(config, access.scopes())).isEmpty();

        var key = EncryptionUtils.class.getDeclaredField("SECRET_KEY_SPEC");
        key.setAccessible(true);
        Object previous = key.get(null);
        try {
            key.set(null, KeyGenerator.getInstance("AES").generateKey());
            String visitRef = MobileReferences.reference("visit", "synthetic", 11, 100);
            String patientRef = MobileReferences.reference("patient", "synthetic", 11, 100);
            Mockito.when(policy.hasPrivilegeReadOnlyOrThrow(actor, "_demographic", "r", null)).thenReturn(true);
            Mockito.when(policy.hasPrivilegeReadOnlyOrThrow(actor, "_demographic", "r", "100")).thenReturn(true);
            Mockito.when(policy.hasPrivilegeReadOnlyOrThrow(actor, "_appointment", "r", null)).thenReturn(true);
            Mockito.when(policy.hasPrivilegeReadOnlyOrThrow(actor, "_appointment", "r", "100")).thenReturn(true);
            Mockito.when(policy.isAllowedAccessToPatientRecord(actor, 100)).thenReturn(true);
            Mockito.when(merged.findCurrentByDemographicNo(100)).thenReturn(List.of());
            var cardError = assertThrows(MobileError.class, () ->
                    clinical.read(access, config, "card", visitRef, Map.of(), Locale.ENGLISH));
            assertThat(cardError.status).isEqualTo(503);
            assertThat(cardError.code).isEqualTo("schedule_unavailable");

            var row = new VisitRow(11, "720001", 100, day.toString(), "09:00:00", "09:14:00", "H", 1, 7, false);
            Mockito.doReturn(row).when(appointments).getOwnVisit(actor, 100, 11);
            var header = new DemographicHeaderDTO();
            header.setDemographicNo(100);
            header.setLastName("Example");
            header.setFirstName("Pat");
            header.setPatientStatus("AC");
            Mockito.when(patients.getHeaderForAuditedRead(actor, 100)).thenReturn(header);
            var historyError = assertThrows(MobileError.class, () ->
                    clinical.read(access, config, "history", patientRef, Map.of(), Locale.ENGLISH));
            assertThat(historyError.status).isEqualTo(503);
            assertThat(historyError.code).isEqualTo("history_unavailable");
        } finally {
            key.set(null, previous);
        }
    }

    @Nested
    @ResourceLock("EncryptionUtils.SECRET_KEY_SPEC")
    class ClinicalPaging {
        private final ScheduleManager schedule = Mockito.mock(ScheduleManager.class);
        private final AppointmentManager appointments = Mockito.mock(AppointmentManager.class);
        private final LoggedInInfo actor = new LoggedInInfo();
        private final LocalDate today = LocalDate.now(ZONE);
        private final MobileSettings.Config config = new MobileSettings.Config(
                "https://example.test", "https://app.example.test", ZONE, true, true);
        private MobileClinicalService clinical;
        private MobileGrantsService.Access access;
        private String patientRef;
        private java.lang.reflect.Field key;
        private Object previous;

        @BeforeEach
        void setUpClinicalReads() throws Exception {
            key = EncryptionUtils.class.getDeclaredField("SECRET_KEY_SPEC");
            key.setAccessible(true);
            previous = key.get(null);
            key.set(null, KeyGenerator.getInstance("AES").generateKey());
            patientRef = MobileReferences.reference("patient", "synthetic", 1, 100);
            var props = new Properties();
            props.setProperty("mobile.facilityMapping", "program");
            props.setProperty("mobile.statuses", "H:arrived");
            var patients = Mockito.mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
            var merged = Mockito.mock(DemographicMergedDao.class);
            var policy = Mockito.mock(SecurityInfoManager.class);
            clinical = new MobileClinicalService(new MobileSettings(props), schedule, appointments, patients, merged,
                    policy, Mockito.mock(PlatformTransactionManager.class), new MobileMetrics());
            var provider = new Provider();
            provider.setProviderNo("720001");
            actor.setLoggedInProvider(provider);
            var login = new Security();
            login.setId(1);
            actor.setLoggedInSecurity(login);
            access = new MobileGrantsService.Access(actor, syntheticGrant(),
                    Set.of("schedule.read", "patient.basic.read", "appointment.history.read"), "Clinic Seven");
            var code = new AppointmentStatus();
            code.setStatus("H");
            code.setActive(1);
            Mockito.when(schedule.getStatusCatalogue(actor, true)).thenReturn(List.of(code));
            Mockito.when(merged.findCurrentMergedIds(Mockito.anySet())).thenReturn(Set.of());
            Mockito.when(merged.findCurrentByDemographicNo(100)).thenReturn(List.of());
            Mockito.when(policy.hasPrivilegeReadOnlyOrThrow(actor, "_demographic", "r", null)).thenReturn(true);
            Mockito.when(policy.hasPrivilegeReadOnlyOrThrow(actor, "_demographic", "r", "100")).thenReturn(true);
            Mockito.when(policy.hasPrivilegeReadOnlyOrThrow(actor, "_appointment", "r", null)).thenReturn(true);
            Mockito.when(policy.hasPrivilegeReadOnlyOrThrow(actor, "_appointment", "r", "100")).thenReturn(true);
            Mockito.when(policy.isAllowedAccessToPatientRecord(actor, 100)).thenReturn(true);
            Mockito.when(patients.getReadablePatientLabels(actor, Set.of(100))).thenReturn(Map.of(100, "Example, Pat"));
            var visit = new VisitRow(1, "720001", 100, today.toString(), "09:00:00", "09:14:00", "H", 1, 7, false);
            Mockito.when(appointments.getOwnVisit(actor, 100, 1)).thenReturn(visit);
            var header = new DemographicHeaderDTO();
            header.setDemographicNo(100);
            header.setLastName("Example");
            header.setFirstName("Pat");
            header.setPatientStatus("AC");
            Mockito.when(patients.getHeaderForAuditedRead(actor, 100)).thenReturn(header);
        }

        @AfterEach
        void restoreKey() throws Exception {
            key.set(null, previous);
        }

        @Test
        void shouldContinueThroughRestrictedBatchesAndRejectStaleCursor_whenVisitMovesAcrossBoundary() {
            var rows = new ArrayList<VisitRow>();
            for (int i = 1; i <= 26; i++) {
                rows.add(new VisitRow(i, "720001", 100, today.toString(), "09:00:00", "09:14:00", "H", 1, 7, false));
            }
            var firstBatch = new ArrayList<>(rows.subList(0, 25));
            var lastBatch = new ArrayList<>(rows.subList(25, rows.size()));
            // A second clinic can have bookings for this provider and the same patient.
            lastBatch.add(new VisitRow(27, "720001", 100, today.toString(), "09:30:00", "09:44:00", "H", 1, 8, false));
            // A fully restricted batch and a short filtered batch both have more raw rows.
            Mockito.when(schedule.getOwnDayPage(actor, Date.valueOf(today), null, null, 100))
                    .thenReturn(new ScheduleManager.DayPage(List.of(), new ScheduleManager.DayPosition("08:00:00", 100)));
            Mockito.when(schedule.getOwnDayPage(actor, Date.valueOf(today), Time.valueOf("08:00:00"), 100, 100))
                    .thenReturn(new ScheduleManager.DayPage(firstBatch,
                            new ScheduleManager.DayPosition("09:00:00", 25)));
            Mockito.when(schedule.getOwnDayPage(actor, Date.valueOf(today), Time.valueOf("09:00:00"), 25, 100))
                    .thenReturn(new ScheduleManager.DayPage(lastBatch, null));

            @SuppressWarnings("unchecked")
            var page1 = (MobileClinicalService.Page<MobileClinicalService.Scheduled>) clinical.read(
                    access, config, "schedule", null, Map.of("date", today.toString()), Locale.ENGLISH);
            assertThat(page1.items()).hasSize(25);
            assertThat(page1.nextCursor()).isNotNull();

            @SuppressWarnings("unchecked")
            var page2 = (MobileClinicalService.Page<MobileClinicalService.Scheduled>) clinical.read(
                    access, config, "schedule", null,
                    Map.of("date", today.toString(), "cursor", page1.nextCursor()), Locale.ENGLISH);
            assertThat(page2.items()).hasSize(1);
            assertThat(page2.nextCursor()).isNull();
            assertThat(MobileReferences.visit("visit", "synthetic", page2.items().getFirst().appointmentRef()).visit())
                    .isEqualTo(26);

            // An already delivered visit moves past the boundary without changing the row count.
            firstBatch.removeFirst();
            lastBatch.add(new VisitRow(1, "720001", 100, today.toString(), "10:00:00", "10:14:00", "H", 1, 7, false));
            var stale = assertThrows(MobileError.class, () -> clinical.read(access, config, "schedule", null,
                    Map.of("date", today.toString(), "cursor", page1.nextCursor()), Locale.ENGLISH));
            assertThat(stale.status).isEqualTo(409);
            assertThat(stale.code).isEqualTo("snapshot_changed");
        }

        @Test
        void shouldPageTiedHistoryAcrossCancelledVisitsAndRejectStaleCursor_whenTailChanges() {
            var yesterday = today.minusDays(1);
            var historyRows = new ArrayList<VisitRow>();
            for (int i = 101; i >= 2; i--) {
                String status = i % 4 == 1 ? "H" : "C";
                historyRows.add(new VisitRow(i, "720001", 100, yesterday.toString(), "08:00:00", "08:14:00",
                        status, 1, 7, false));
            }
            var tail = new VisitRow(1, "720001", 100, yesterday.toString(), "08:00:00", "08:14:00",
                    "H", 1, 7, false);
            Mockito.when(appointments.getOwnHistoryPage(actor, 100, 7, Date.valueOf(today.minusMonths(12)),
                    Date.valueOf(today), null, null, null, 100)).thenReturn(historyRows);
            var remaining = new ArrayList<>(List.of(tail));
            Mockito.when(appointments.getOwnHistoryPage(actor, 100, 7, Date.valueOf(today.minusMonths(12)),
                    Date.valueOf(today), Date.valueOf(yesterday), Time.valueOf("08:00:00"), 2, 100))
                    .thenReturn(remaining);

            @SuppressWarnings("unchecked")
            var hPage1 = (MobileClinicalService.Page<MobileClinicalService.History>) clinical.read(
                    access, config, "history", patientRef, Map.of(), Locale.ENGLISH);
            assertThat(hPage1.items()).hasSize(25);
            assertThat(hPage1.nextCursor()).isNotNull();

            @SuppressWarnings("unchecked")
            var hPage2 = (MobileClinicalService.Page<MobileClinicalService.History>) clinical.read(
                    access, config, "history", patientRef, Map.of("cursor", hPage1.nextCursor()), Locale.ENGLISH);
            assertThat(hPage2.items()).hasSize(1);
            assertThat(hPage2.nextCursor()).isNull();

            // Changes beyond the boundary also invalidate the approved snapshot.
            remaining.clear();
            var staleHistory = assertThrows(MobileError.class, () -> clinical.read(access, config, "history",
                    patientRef, Map.of("cursor", hPage1.nextCursor()), Locale.ENGLISH));
            assertThat(staleHistory.status).isEqualTo(409);
            assertThat(staleHistory.code).isEqualTo("snapshot_changed");
        }

        @Test
        void shouldWithholdPartialSchedule_whenScanBudgetIsExhausted() {
            // Return a readable first visit, then keep encountering fully restricted batches.
            var row = new VisitRow(1, "720001", 100, today.toString(), "09:00:00", "09:14:00", "H", 1, 7, false);
            Mockito.when(schedule.getOwnDayPage(Mockito.eq(actor), Mockito.eq(Date.valueOf(today)),
                    Mockito.any(), Mockito.any(), Mockito.eq(100))).thenAnswer(call -> {
                Integer after = call.getArgument(3);
                return new ScheduleManager.DayPage(after == null ? List.of(row) : List.of(),
                        new ScheduleManager.DayPosition("09:00:00", after == null ? 100 : after + 100));
            });
            var error = assertThrows(MobileError.class, () -> clinical.read(access, config, "schedule", null,
                    Map.of("date", today.toString()), Locale.ENGLISH));
            assertThat(error.status).isEqualTo(503);
            assertThat(error.code).isEqualTo("schedule_unavailable");
            Mockito.verify(schedule, Mockito.times(50)).getOwnDayPage(Mockito.eq(actor), Mockito.any(),
                    Mockito.any(), Mockito.any(), Mockito.eq(100));
        }

        @Test
        void shouldWithholdPartialHistory_whenScanBudgetIsExhausted() {
            Mockito.when(appointments.getOwnHistoryPage(Mockito.eq(actor), Mockito.eq(100), Mockito.eq(7), Mockito.any(),
                    Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.eq(100))).thenAnswer(call -> {
                Integer before = call.getArgument(7);
                int first = before == null ? 5001 : before - 1;
                var batch = new ArrayList<VisitRow>();
                for (int id = first; id > first - 100; id--) {
                    batch.add(new VisitRow(id, "720001", 100, today.toString(), "08:00:00", "08:14:00",
                            id == 5001 ? "H" : "C", 1, 7, false));
                }
                return batch;
            });
            var error = assertThrows(MobileError.class, () -> clinical.read(access, config, "history",
                    patientRef, Map.of(), Locale.ENGLISH));
            assertThat(error.status).isEqualTo(503);
            assertThat(error.code).isEqualTo("history_unavailable");
            Mockito.verify(appointments, Mockito.times(50)).getOwnHistoryPage(Mockito.eq(actor), Mockito.eq(100), Mockito.eq(7),
                    Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.eq(100));
        }
    }
}
