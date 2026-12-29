/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.commn.model;

import io.github.carlos_emr.carlos.commn.dao.EFormDataDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDaoImpl;
import io.github.carlos_emr.carlos.webserv.transfer_objects.AppointmentTransfer;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Table;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import org.assertj.core.api.SoftAssertions;
import org.h2.util.DateTimeUtils;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.PropertyAccessorFactory;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every column that holds a time of day keeps the time that was entered, whatever the clinic's
 * daylight saving rules are on that date. Real Hibernate rows in an own database that is opened
 * after the clinic's time zone is set, because both Hibernate and H2 read the zone of the JVM.
 */
@Isolated
@Tag("integration")
class WallClockTimeIntegrationTest {

    private static final LocalDateTime SUMMER_AFTERNOON = LocalDateTime.of(2027, 7, 20, 13, 30);
    private static final LocalDateTime SUMMER_NIGHT = LocalDateTime.of(2027, 7, 20, 0, 20);
    private static final LocalDateTime WINTER_AFTERNOON = LocalDateTime.of(2027, 1, 20, 13, 30);

    private final TimeZone originalZone = TimeZone.getDefault();
    private EntityManagerFactory factory;

    @AfterEach
    void closeDatabase() {
        if (factory != null) {
            factory.close();
        }
        TimeZone.setDefault(originalZone);
        DateTimeUtils.resetCalendar();
    }

    /** Every time-of-day field of every entity, so that a new one is tested without a change here. */
    private static Stream<Field> timeFields() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        return scanner.findCandidateComponents("io.github.carlos_emr").stream()
                .map(bean -> loadClass(bean.getBeanClassName()))
                .flatMap(type -> Arrays.stream(type.getDeclaredFields()))
                .filter(field -> field.isAnnotationPresent(Temporal.class)
                        && field.getAnnotation(Temporal.class).value() == TemporalType.TIME)
                .sorted(Comparator.comparing(Field::toString));
    }

    @Test
    void shouldFindEveryTimeColumn_forTheChecksBelow() {
        assertThat(timeFields()).hasSizeGreaterThanOrEqualTo(18);
    }

    @ParameterizedTest
    @ValueSource(strings = {"America/Toronto", "America/Vancouver", "America/Regina"})
    @DisplayName("should store the entered time at every save, in every time column")
    void shouldStoreEnteredTime_atEverySave(String zone) {
        openDatabaseIn(zone);
        SoftAssertions results = new SoftAssertions();
        for (Field field : timeFields().toList()) {
            for (LocalDateTime entered : List.of(SUMMER_AFTERNOON, SUMMER_NIGHT, WINTER_AFTERNOON)) {
                String name = field.getDeclaringClass().getSimpleName() + "." + field.getName() + " for " + entered;
                AbstractModel<?> row = newRow(field.getDeclaringClass());
                setTime(row, field, entered);
                inTransaction(database -> {
                    database.persist(row);
                    return null;
                });
                results.assertThat(stored(field, row.getId())).as(name + ", first save").isEqualTo(clock(entered));

                inTransaction(database -> {
                    Object again = database.find(field.getDeclaringClass(), row.getId());
                    // A form shows the stored time, and posts it back on the date of the visit.
                    Date shown = (Date) PropertyAccessorFactory.forBeanPropertyAccess(again).getPropertyValue(field.getName());
                    setTime(again, field, entered.with(LocalTime.parse(clock(shown))));
                    return null;
                });
                results.assertThat(stored(field, row.getId())).as(name + ", second save").isEqualTo(clock(entered));
            }
        }
        results.assertAll();
    }

    @Test
    @DisplayName("should store the moment of saving in the initial time of an eForm")
    void shouldStoreMomentOfSaving_forNewEForms() {
        // The offset of this zone differs from its offset of 1970 all year, not only in summer.
        openDatabaseIn("Europe/Istanbul");
        EFormData form = (EFormData) newRow(EFormData.class);
        EForm template = (EForm) newRow(EForm.class);
        inTransaction(database -> {
            database.persist(form);
            database.persist(template);
            return null;
        });

        assertThat(stored(field(EFormData.class, "formTime"), form.getId())).isEqualTo(clock(form.getFormDate()));
        assertThat(stored(field(EForm.class, "formTime"), template.getId())).isEqualTo(clock(template.getFormDate()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"America/Toronto", "America/Vancouver"})
    @DisplayName("should store the first and the last occupied second of a visit booked by another program")
    void shouldStoreBookedVisit_fromAnotherProgram(String zone) {
        openDatabaseIn(zone);
        AppointmentTransfer booking = new AppointmentTransfer();
        booking.setAppointmentStartDateTime(calendar(SUMMER_AFTERNOON));
        booking.setAppointmentEndDateTime(calendar(SUMMER_AFTERNOON.plusMinutes(15)));
        Appointment visit = booking.copyTo(new Appointment());
        inTransaction(database -> {
            database.persist(visit);
            return null;
        });

        assertThat(stored(field(Appointment.class, "startTime"), visit.getId())).isEqualTo("13:30:00");
        assertThat(stored(field(Appointment.class, "endTime"), visit.getId())).isEqualTo("13:44:59");
        assertThat(visit.getStartTimeAsFullDate()).isEqualTo(date(SUMMER_AFTERNOON));
    }

    @ParameterizedTest
    @ValueSource(strings = {"America/Toronto", "America/Vancouver"})
    @DisplayName("should find a visit by its time when the time is given with its date")
    void shouldFindVisit_byDateAndTime(String zone) {
        openDatabaseIn(zone);
        Date start = date(SUMMER_AFTERNOON);
        Date end = date(SUMMER_AFTERNOON.plusMinutes(14));
        Appointment visit = (Appointment) newRow(Appointment.class);
        visit.setProviderNo("999998");
        visit.setAppointmentDate(start);
        visit.setStartTime(start);
        visit.setEndTime(end);
        visit.setStatus("t");
        visit.setName("FAKE, Visit");
        visit.setCreator("999998");
        visit.setNotes("");
        visit.setReason("");
        visit.setDemographicNo(1);
        visit.setCreateDateTime(date(WINTER_AFTERNOON));
        Provider provider = new Provider("999998");
        provider.setLastName("FAKE");
        provider.setFirstName("Doctor");
        provider.setProviderType("doctor");
        provider.setSex("");
        provider.setSpecialty("");
        inTransaction(database -> {
            database.persist(provider);
            database.persist(visit);
            return null;
        });

        Date before = date(SUMMER_AFTERNOON.minusMinutes(5));
        Date after = date(SUMMER_AFTERNOON.plusMinutes(20));
        Date created = visit.getCreateDateTime();
        inTransaction(database -> {
            OscarAppointmentDaoImpl visits = new OscarAppointmentDaoImpl();
            ReflectionTestUtils.setField(visits, "entityManager", database);
            assertThat(visits.hasBooking("999998", start, start, after)).isTrue();
            assertThat(visits.hasBooking("999998", start, date(SUMMER_AFTERNOON.minusHours(1)), before)).isFalse();
            assertThat(visits.search_appt(start, "999998", before, after, before, after, before, after, 0)).hasSize(1);
            assertThat(visits.search_otherappt(start, start, end, before, after)).hasSize(1);
            assertThat(visits.search_appt_no("999998", start, start, end, created, "999998", 1)).isNotNull();
            assertThat(visits.search_appt_data1("999998", start, start, end, created, "999998", 1)).hasSize(1);
            assertThat(visits.find(start, "999998", start, end, "FAKE, Visit", "", "", created, "999998", 1)).hasSize(1);
            return null;
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"America/Toronto", "America/Vancouver"})
    @DisplayName("should list an eForm only when it was saved since the given moment")
    void shouldListEForm_savedSinceMoment(String zone) {
        openDatabaseIn(zone);
        EFormData form = (EFormData) newRow(EFormData.class);
        form.setDemographicId(7);
        form.setFormDate(date(SUMMER_AFTERNOON));
        form.setFormTime(date(SUMMER_AFTERNOON));
        inTransaction(database -> {
            database.persist(form);
            return null;
        });

        inTransaction(database -> {
            EFormDataDaoImpl forms = new EFormDataDaoImpl();
            ReflectionTestUtils.setField(forms, "entityManager", database);
            Date tenMinutesBefore = date(SUMMER_AFTERNOON.minusMinutes(10));
            Date tenMinutesAfter = date(SUMMER_AFTERNOON.plusMinutes(10));
            assertThat(forms.findDemographicIdSinceLastDate(tenMinutesBefore)).containsExactly(7);
            assertThat(forms.findemographicIdSinceLastDate(tenMinutesBefore)).containsExactly(7);
            assertThat(forms.findByDemographicIdSinceLastDate(7, tenMinutesBefore)).hasSize(1);
            assertThat(forms.findDemographicIdSinceLastDate(tenMinutesAfter)).isEmpty();
            assertThat(forms.findemographicIdSinceLastDate(tenMinutesAfter)).isEmpty();
            assertThat(forms.findByDemographicIdSinceLastDate(7, tenMinutesAfter)).isEmpty();
            return null;
        });
    }

    private void openDatabaseIn(String zone) {
        TimeZone.setDefault(TimeZone.getTimeZone(zone));
        DateTimeUtils.resetCalendar();
        Configuration configuration = new Configuration();
        Stream.concat(timeFields().map(Field::getDeclaringClass).distinct(),
                Stream.of(Provider.class, ProfessionalSpecialist.class, DemographicContact.class))
                .forEach(configuration::addAnnotatedClass);
        factory = configuration
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:wall_clock_" + UUID.randomUUID() + ";MODE=MySQL")
                .setProperty("hibernate.connection.username", "sa")
                .setProperty("hibernate.connection.password", "")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory();
    }

    private <T> T inTransaction(Function<EntityManager, T> work) {
        return factory.callInTransaction(work);
    }

    /** The clock time in the column itself, as every reader outside Hibernate sees it. */
    private String stored(Field field, Object id) {
        Class<?> type = field.getDeclaringClass();
        String idColumn = Arrays.stream(type.getDeclaredFields())
                .filter(candidate -> candidate.isAnnotationPresent(jakarta.persistence.Id.class))
                .map(WallClockTimeIntegrationTest::columnName).findFirst().orElseThrow();
        String table = type.isAnnotationPresent(Table.class) && !type.getAnnotation(Table.class).name().isEmpty()
                ? type.getAnnotation(Table.class).name() : type.getSimpleName();
        return inTransaction(database -> (String) database.createNativeQuery(
                        "SELECT CAST(" + columnName(field) + " AS VARCHAR(8)) FROM " + table + " WHERE " + idColumn + " = :id",
                        String.class).setParameter("id", id).getSingleResult());
    }

    private static String columnName(Field field) {
        Column column = field.getAnnotation(Column.class);
        return column == null || column.name().isEmpty() ? field.getName() : column.name();
    }

    private static AbstractModel<?> newRow(Class<?> type) {
        try {
            return (AbstractModel<?>) type.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static void setTime(Object row, Field field, LocalDateTime entered) {
        PropertyAccessorFactory.forBeanPropertyAccess(row).setPropertyValue(field.getName(), date(entered));
    }

    private static Field field(Class<?> type, String name) {
        return timeFields().filter(field -> field.getDeclaringClass() == type && field.getName().equals(name))
                .findFirst().orElseThrow();
    }

    private static Class<?> loadClass(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException failure) {
            throw new AssertionError(failure);
        }
    }

    private static Date date(LocalDateTime local) {
        return Date.from(local.atZone(ZoneId.systemDefault()).toInstant());
    }

    private static Calendar calendar(LocalDateTime local) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(date(local));
        return calendar;
    }

    private static String clock(LocalDateTime local) {
        return DateTimeFormatter.ofPattern("HH:mm:ss").format(local);
    }

    private static String clock(Date date) {
        return new java.text.SimpleDateFormat("HH:mm:ss").format(date);
    }
}
