/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.billing.CA.ON.model.Billing3rdPartyAddress;
import io.github.carlos_emr.carlos.commn.model.Billingreferral;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.Institution;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.commn.model.ProfessionalContact;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.model.security.SecProvider;
import io.github.carlos_emr.carlos.phone.PhoneField.Store;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.Column;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.IntFunction;
import java.util.stream.Stream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.BeanUtils;

/**
 * Every contact column of every entity, saved and loaded through Hibernate (spec "Where stored
 * becomes shown"): the setter stores the stored form, the getter shows the readable form, a value
 * nobody changed is never written, and nothing written past the entity is rewritten until a
 * conversion is on record. Parameterised over each (entity class, column) that
 * {@link PhoneFields#contact()} lists with store {@code COLUMN}.
 *
 * <p>Every entity here goes through the JPA {@code EntityManager}, so {@code entityManager.flush()}
 * is the flush that writes. Updates are counted with Hibernate's statistics, enabled for each test
 * and switched off after it. Fixture values are 555-01XX numbers or the brief's literals.
 */
@Tag("integration")
@Tag("phone")
@ResourceLock(PhoneStorageStateTestSupport.LOCK)
@DisplayName("Phone entity mapping")
class PhoneEntityMappingIntegrationTest extends CarlosTestBase {

    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private Statistics statistics;

    /** How to make a minimal valid row of an entity class, and change a field that is not a number. */
    private record Fixture(String idColumn, IntFunction<Object> create, BiConsumer<Object, Integer> touch) {
    }

    private static final Map<Class<?>, Fixture> FIXTURES = Map.ofEntries(
            Map.entry(Demographic.class, new Fixture("demographic_no", n -> {
                Demographic d = new Demographic();
                d.setLastName("FAKE-Last");
                d.setFirstName("FAKE-First");
                d.setSex("F");
                return d;
            }, (e, n) -> ((Demographic) e).setCity("FAKE-City-" + n))),
            Map.entry(Provider.class, new Fixture("provider_no", n -> {
                Provider p = new Provider();
                p.setProviderNo("B9" + n);
                p.setLastName("FAKE-Last");
                p.setFirstName("FAKE-First");
                p.setProviderType("doctor");
                p.setSex("F");
                p.setSpecialty("GP");
                return p;
            }, (e, n) -> ((Provider) e).setTeam("T" + n))),
            Map.entry(ProviderData.class, new Fixture("provider_no", n -> {
                ProviderData p = new ProviderData();
                p.set("B9" + n);
                p.setLastName("FAKE-Last");
                p.setFirstName("FAKE-First");
                p.setProviderType("doctor");
                p.setSex("F");
                p.setSpecialty("GP");
                return p;
            }, (e, n) -> ((ProviderData) e).setTeam("T" + n))),
            Map.entry(SecProvider.class, new Fixture("provider_no", n -> {
                SecProvider p = new SecProvider();
                p.setProviderNo("B9" + n);
                p.setLastName("FAKE-Last");
                p.setFirstName("FAKE-First");
                p.setProviderType("doctor");
                p.setSex("F");
                p.setSpecialty("GP");
                return p;
            }, (e, n) -> ((SecProvider) e).setTeam("T" + n))),
            Map.entry(Clinic.class, new Fixture("clinic_no", n -> {
                Clinic c = new Clinic();
                c.setClinicName("FAKE Clinic");
                return c;
            }, (e, n) -> ((Clinic) e).setClinicCity("FAKE-City-" + n))),
            Map.entry(Site.class, new Fixture("site_id", n -> {
                Site s = new Site();
                s.setName("FAKE Site " + n);
                s.setShortName("S" + n);
                return s;
            }, (e, n) -> ((Site) e).setCity("FAKE-City-" + n))),
            Map.entry(Contact.class, new Fixture("id", n -> {
                Contact c = new Contact();
                c.setLastName("FAKE-Last");
                return c;
            }, (e, n) -> ((Contact) e).setCity("FAKE-City-" + n))),
            Map.entry(ProfessionalContact.class, new Fixture("id", n -> {
                ProfessionalContact c = new ProfessionalContact();
                c.setLastName("FAKE-Last");
                return c;
            }, (e, n) -> ((ProfessionalContact) e).setCity("FAKE-City-" + n))),
            Map.entry(ProfessionalSpecialist.class, new Fixture("specId", n -> {
                ProfessionalSpecialist s = new ProfessionalSpecialist();
                s.setLastName("FAKE-Last");
                s.setFirstName("FAKE-First");
                return s;
            }, (e, n) -> ((ProfessionalSpecialist) e).setAnnotation("FAKE note " + n))),
            Map.entry(PharmacyInfo.class, new Fixture("recordID", n -> {
                PharmacyInfo p = new PharmacyInfo();
                p.setName("FAKE Pharmacy");
                return p;
            }, (e, n) -> ((PharmacyInfo) e).setCity("FAKE-City-" + n))),
            Map.entry(Billingreferral.class, new Fixture("billingreferral_no", n -> {
                Billingreferral b = new Billingreferral();
                b.setReferralNo("9" + n);
                return b;
            }, (e, n) -> ((Billingreferral) e).setCity("FAKE-City-" + n))),
            Map.entry(Billing3rdPartyAddress.class, new Fixture("id", n -> {
                Billing3rdPartyAddress a = new Billing3rdPartyAddress();
                a.setCompanyName("FAKE Company");
                return a;
            }, (e, n) -> ((Billing3rdPartyAddress) e).setCity("FAKE-City-" + n))),
            Map.entry(Institution.class, new Fixture("id", n -> {
                Institution i = new Institution();
                i.setName("FAKE Institution");
                return i;
            }, (e, n) -> ((Institution) e).setCity("FAKE-City-" + n))),
            Map.entry(Facility.class, new Fixture("id", n -> {
                Facility f = new Facility();
                f.setName("FAKE Facility " + n);
                f.setDescription("FAKE");
                return f;
            }, (e, n) -> ((Facility) e).setDescription("FAKE " + n))),
            Map.entry(Program.class, new Fixture("id", n -> {
                Program p = new Program();
                p.setName("FAKE Program " + n);
                p.setMaxAllowed(10);
                return p;
            }, (e, n) -> ((Program) e).setDescription("FAKE " + n))));

    /**
     * Columns whose untouched setter trimmed an empty value to null: {@code setX("")} over NULL
     * leaves NULL ({@code ProfessionalSpecialist}'s phone and fax).
     */
    private static final Set<String> EMPTY_OVER_NULL_STAYS_NULL = Set.of(
            "professionalSpecialists.phone", "professionalSpecialists.fax");

    /**
     * Columns whose untouched getter showed NULL as {@code ""} and whose setter stored {@code ""}
     * for an empty value ({@code Demographic}'s phone and phone2; callers rely on a non-null phone
     * and {@code DemographicNullableFieldsFlushIntegrationTest} pins both). For these,
     * {@code setX(getX())} over NULL stores {@code ''}, exactly as on the untouched branch.
     */
    private static final Set<String> NULL_SHOWN_AS_EMPTY = Set.of("demographic.phone", "demographic.phone2");

    /** One (entity class, column) pair to exercise. */
    record Target(Class<?> type, String table, String column, PhoneFieldKind kind, Field field, int width) {

        @Override
        public String toString() {
            return type.getSimpleName() + "." + field.getName();
        }

        boolean extension() {
            return kind == PhoneFieldKind.EXTENSION;
        }

        String property() {
            return Character.toUpperCase(field.getName().charAt(0)) + field.getName().substring(1);
        }

        /** The literals of each test, by kind: a number column, or a separate extension column. */
        String typed() {
            return extension() ? "x22" : "(604) 555-1234 x22";
        }

        String stored() {
            return extension() ? "22" : "+16045551234;ext=22";
        }

        String shown() {
            return extension() ? "22" : "604-555-1234 ext. 22";
        }

        String equalityParameter() {
            return extension() ? "ext. 22" : "604 555 1234 ext 22";
        }

        String likeMiss() {
            return extension() ? "%x2%" : "%604-555%";
        }

        String likeHit() {
            return extension() ? "%22%" : "%604555%";
        }

        String unreadable() {
            return extension() ? "22 (mom)" : "604-555-1234 (mom)";
        }

        String readablePast() {
            return extension() ? "ext 99" : "(604) 555-9999";
        }

        String readablePastStored() {
            return extension() ? "99" : "+16045559999";
        }

        String bareLabel() {
            return extension() ? "ext" : "604-555-1234 ext";
        }
    }

    static Stream<Target> targets() {
        List<Target> targets = new ArrayList<>();
        for (PhoneField field : PhoneFields.contact()) {
            if (field.store() != Store.COLUMN) {
                continue;
            }
            for (String entity : field.entityClasses()) {
                Class<?> type = PhonePolicySupport.entityClass(entity);
                Field mapped = PhonePolicySupport.locate(type, field.column()).orElseThrow().field();
                assertThat(mapped).as("%s.%s is mapped by field", entity, field.column()).isNotNull();
                Column column = mapped.getAnnotation(Column.class);
                int width = column == null ? 255 : column.length();
                targets.add(new Target(type, field.table(), field.column(), field.kind(), mapped, width));
            }
        }
        return targets.stream();
    }

    static Stream<Arguments> targetsInBothStorageStates() {
        return targets().flatMap(target -> Stream.of(Arguments.of(target, false), Arguments.of(target, true)));
    }

    static Stream<Target> specialistPhoneAndFaxTargets() {
        return targets().filter(target -> target.type() == ProfessionalSpecialist.class
                && Set.of("phone", "fax").contains(target.column()));
    }

    static Stream<Arguments> keyValueRows() {
        return Stream.of(DemographicExt.class, Property.class, UserProperty.class)
                .flatMap(type -> Stream.of(Arguments.of(type, false), Arguments.of(type, true)));
    }

    @Test
    void shouldKeepNativePhones_whenAWholeChartIsCopiedFromAHibernateReference() {
        Demographic patient = (Demographic) FIXTURES.get(Demographic.class).create().apply(0);
        Object id = persist(patient);
        String olderPhone = " (604) 555-0126 ";
        entityManager.createNativeQuery("update demographic set phone = ?1, phone2 = null where demographic_no = ?2")
                .setParameter(1, olderPhone).setParameter(2, id).executeUpdate();
        entityManager.clear();
        Demographic reference = entityManager.getReference(Demographic.class, id);
        assertThat(org.hibernate.Hibernate.isInitialized(reference)).isFalse();
        Demographic copy = new Demographic(reference);
        assertThat(org.springframework.test.util.ReflectionTestUtils.getField(copy, "phone")).isEqualTo(olderPhone);
        assertThat(org.springframework.test.util.ReflectionTestUtils.getField(copy, "phone2")).isNull();
    }

    @ParameterizedTest(name = "{0}, active={1}")
    @MethodSource("keyValueRows")
    void shouldWriteNothing_whenAKeyValueRowIsLoadedAndCommitted(Class<?> type, boolean active) throws Exception {
        if (active) {
            PhoneStorageStateTestSupport.activate();
        }
        Object row;
        String table;
        if (type == DemographicExt.class) {
            Demographic patient = (Demographic) FIXTURES.get(Demographic.class).create().apply(0);
            persist(patient);
            row = new DemographicExt("p", patient.getDemographicNo(), "demo_cell", "");
            table = "demographicExt";
        } else {
            row = type.getConstructor().newInstance();
            type.getMethod("setName", String.class).invoke(row, "rxPhone");
            type.getMethod("setValue", String.class).invoke(row, "");
            table = "property";
        }
        Object id = persist(row);
        for (String legacy : List.of(" (604) 555-0126 ", " \t ", "")) {
            entityManager.createNativeQuery("update " + table + " set value = ?1 where id = ?2")
                    .setParameter(1, legacy).setParameter(2, id).executeUpdate();
            entityManager.clear();
            statistics.clear();

            Object loaded = entityManager.find(type, id);
            String shown = (String) type.getMethod("getValue").invoke(loaded);
            assertThat(shown).isEqualTo(legacy.isBlank() ? "" : legacy);
            type.getMethod("setValue", String.class).invoke(loaded, shown);
            entityManager.flush();

            assertThat(statistics.getEntityUpdateCount()).isZero();
            assertThat(entityManager.createNativeQuery("select value from " + table + " where id = ?1")
                    .setParameter(1, id).getSingleResult()).isEqualTo(legacy);
        }
    }

    @ParameterizedTest(name = "active={0}")
    @ValueSource(booleans = {false, true})
    void shouldPreserveNativeNullAndClearToEmpty_forExistingContactExtras(boolean active) {
        if (active) {
            PhoneStorageStateTestSupport.activate();
        }
        Demographic patient = (Demographic) FIXTURES.get(Demographic.class).create().apply(0);
        persist(patient);
        for (String key : List.of("demo_cell", "hPhoneExt", "wPhoneExt")) {
            String typed = key.equals("demo_cell") ? "(604) 555-0129" : "x22";
            Object id = persist(new DemographicExt("p", patient.getDemographicNo(), key, typed));
            entityManager.clear();
            DemographicExt loaded = entityManager.find(DemographicExt.class, id);
            loaded.setValue(null);
            entityManager.flush();
            assertThat(entityManager.createNativeQuery("select value from demographicExt where id = ?1")
                    .setParameter(1, id).getSingleResult()).isEqualTo("");

            entityManager.createNativeQuery("update demographicExt set value = null where id = ?1")
                    .setParameter(1, id).executeUpdate();
            entityManager.clear();
            statistics.clear();
            loaded = entityManager.find(DemographicExt.class, id);
            loaded.setValue(loaded.getValue());
            entityManager.flush();
            assertThat(statistics.getEntityUpdateCount()).isZero();
            assertThat(entityManager.createNativeQuery("select value from demographicExt where id = ?1")
                    .setParameter(1, id).getSingleResult()).isNull();
        }
    }

    @ParameterizedTest(name = "active={0}")
    @ValueSource(booleans = {false, true})
    void shouldApplyThePropertyBlankConvention_whenTheFirstNameClassifiesTheValue(boolean active) {
        if (active) {
            PhoneStorageStateTestSupport.activate();
        }
        Property property = new Property();
        property.setValue(" ");
        assertThat(property.getValue()).isEqualTo(" ");
        property.setName("rxPhone");
        Object id = persist(property);
        assertThat(entityManager.createNativeQuery("select value from property where id = ?1")
                .setParameter(1, id).getSingleResult()).isNull();
    }

    @BeforeEach
    void enableStatistics() {
        statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
    }

    @AfterEach
    void resetStateAndStatistics() {
        PhoneStorageStateTestSupport.reset();
        statistics.clear();
        statistics.setStatisticsEnabled(false);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("targets")
    @DisplayName("a typed number is stored in the stored form and shown in the readable form")
    void shouldStoreTheStoredForm_whenATypedNumberIsSaved(Target target) throws Exception {
        Object entity = newRow(target);
        set(target, entity, target.typed());
        Object id = persist(entity);

        assertThat(nativeValue(target, id)).isEqualTo(target.stored());

        entityManager.clear();
        Object loaded = entityManager.find(target.type(), id);
        assertThat(get(target, loaded)).isEqualTo(target.shown());
        if (!target.extension()) {
            PhoneNumber number = (PhoneNumber) target.type().getMethod(target.field().getName() + "AsNumber")
                    .invoke(loaded);
            assertThat(number.stored()).isEqualTo(target.stored());
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("targets")
    @DisplayName("loading a row and committing it writes nothing")
    void shouldWriteNothing_whenLoadedAndCommitted(Target target) throws Exception {
        PhoneStorageStateTestSupport.activate();
        Object id = persistWith(target, target.typed());
        entityManager.clear();
        statistics.clear();

        Object loaded = entityManager.find(target.type(), id);
        get(target, loaded);
        entityManager.flush();

        assertThat(statistics.getEntityUpdateCount()).isZero();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("targets")
    @DisplayName("posting back the shown value writes nothing")
    void shouldWriteNothing_whenTheShownValueIsPostedBack(Target target) throws Exception {
        PhoneStorageStateTestSupport.activate();
        Object id = persistWith(target, target.typed());
        entityManager.clear();
        statistics.clear();

        Object loaded = entityManager.find(target.type(), id);
        set(target, loaded, get(target, loaded));
        entityManager.flush();

        assertThat(statistics.getEntityUpdateCount()).isZero();
        assertThat(nativeValue(target, id)).isEqualTo(target.stored());
    }

    @ParameterizedTest(name = "{0}, active={1}")
    @MethodSource("targetsInBothStorageStates")
    @DisplayName("posting back the shown value keeps the original whitespace without an update")
    void shouldWriteNothing_whenStoredWhitespaceIsPostedBack(Target target, boolean active) throws Exception {
        if (active) {
            PhoneStorageStateTestSupport.activate();
        } else {
            PhoneStorageStateTestSupport.reset();
        }
        String whitespace = " \t\r\n ";
        Object id = persistWith(target, "");
        writePast(target, id, whitespace);

        Object loaded = entityManager.find(target.type(), id);
        String shown = get(target, loaded);
        assertThat(shown).isEqualTo(target.extension() ? whitespace : "");
        set(target, loaded, shown);
        entityManager.flush();

        assertThat(nativeValue(target, id)).isEqualTo(whitespace);
        assertThat(statistics.getEntityUpdateCount()).isZero();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("targets")
    @DisplayName("unreadable text survives a save of its row for another reason")
    void shouldKeepUnreadableText_whenRowIsSavedForAnotherReason(Target target) throws Exception {
        PhoneStorageStateTestSupport.activate();
        Object id = persistWith(target, "");
        writePast(target, id, target.unreadable());

        Object loaded = entityManager.find(target.type(), id);
        touch(target, loaded);
        entityManager.flush();

        assertThat(statistics.getEntityUpdateCount()).as("the row was saved").isPositive();
        assertThat(nativeValue(target, id)).isEqualTo(target.unreadable());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("targets")
    @DisplayName("NULL and empty are stored as today's setter stores them")
    void shouldStoreNullAndEmpty_asTodaysSetterDoes(Target target) throws Exception {
        Object id = persistWith(target, "");
        writePast(target, id, null);

        String key = target.table() + "." + target.column();
        Object loaded = entityManager.find(target.type(), id);
        if (NULL_SHOWN_AS_EMPTY.contains(key)) {
            assertThat(get(target, loaded)).isEmpty();
            set(target, loaded, get(target, loaded));
            entityManager.flush();
            assertThat(nativeValue(target, id)).as("as the untouched setter stores it").isEmpty();
            writePast(target, id, null);
            loaded = entityManager.find(target.type(), id);
        } else {
            set(target, loaded, get(target, loaded));
            entityManager.flush();
            assertThat(statistics.getEntityUpdateCount()).as("posting back a NULL column").isZero();
            assertThat(nativeValue(target, id)).isNull();
        }

        set(target, loaded, "");
        entityManager.flush();
        assertThat(nativeValue(target, id)).isEqualTo(EMPTY_OVER_NULL_STAYS_NULL.contains(key) ? null : "");

        writePast(target, id, "");
        loaded = entityManager.find(target.type(), id);
        set(target, loaded, "");
        entityManager.flush();
        assertThat(statistics.getEntityUpdateCount()).as("an empty value over ''").isZero();
        assertThat(nativeValue(target, id)).isEmpty();
    }

    @Test
    @DisplayName("a new third-party address with empty numbers is inserted with '' in both")
    void shouldInsertANewRow_whenAnEmptyNumberIsSetOnANotNullColumn() {
        Billing3rdPartyAddress address = new Billing3rdPartyAddress();
        address.setCompanyName("FAKE Company");
        address.setTelephone("");
        address.setFax("");
        entityManager.persist(address);
        entityManager.flush();

        Object[] row = (Object[]) entityManager.createNativeQuery(
                        "select telephone, fax from billing_on_3rdPartyAddress where id = ?1")
                .setParameter(1, address.getId())
                .getSingleResult();
        assertThat(row).containsExactly("", "");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("targets")
    @DisplayName("with no conversion on record, no legacy value is rewritten by a save")
    void shouldRewriteNothing_whenNoConversionIsOnRecord(Target target) throws Exception {
        PhoneStorageStateTestSupport.reset();
        Object id = persistWith(target, "");
        int checked = 0;
        for (String legacy : legacyValues(target.width())) {
            writePast(target, id, legacy);
            Object loaded = entityManager.find(target.type(), id);
            touch(target, loaded);
            entityManager.flush();
            assertThat(nativeValue(target, id)).as("legacy value %s", checked).isEqualTo(legacy);
            checked++;
        }
        assertThat(checked).as("legacy values checked").isGreaterThan(50);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("targets")
    @DisplayName("a readable value written past the entity is stored on its row's next save")
    void shouldStoreReadableValueWrittenPastTheEntity_onTheNextSaveOfItsRow(Target target) throws Exception {
        PhoneStorageStateTestSupport.activate();
        Object id = persistWith(target, "");
        writePast(target, id, target.readablePast());
        statistics.clear();

        Object loaded = entityManager.find(target.type(), id);
        entityManager.flush();
        assertThat(statistics.getEntityUpdateCount()).as("load and commit").isZero();
        assertThat(nativeValue(target, id)).isEqualTo(target.readablePast());

        touch(target, loaded);
        entityManager.flush();
        assertThat(nativeValue(target, id)).isEqualTo(target.readablePastStored());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("targets")
    @DisplayName("a placeholder and a bare label written past the entity survive a save")
    void shouldLeavePlaceholderAndBareLabel_writtenPastTheEntity(Target target) throws Exception {
        PhoneStorageStateTestSupport.activate();
        Object id = persistWith(target, "");
        for (String value : List.of("n/a", target.bareLabel())) {
            writePast(target, id, value);
            Object loaded = entityManager.find(target.type(), id);
            touch(target, loaded);
            entityManager.flush();
            assertThat(nativeValue(target, id)).isEqualTo(value);
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("targets")
    @DisplayName("equality parameters are normalised; LIKE patterns are not")
    void shouldNormaliseEqualityParameters_andNotLikePatterns(Target target) throws Exception {
        PhoneStorageStateTestSupport.activate();
        Object entity = newRow(target);
        set(target, entity, target.typed());
        persist(entity);

        assertThat(query(target, "=", target.equalityParameter())).contains(entity);
        assertThat(query(target, "like", target.likeMiss())).doesNotContain(entity);
        assertThat(query(target, "like", target.likeHit())).contains(entity);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("targets")
    @DisplayName("BeanUtils copies the stored value exactly, for a number and for unreadable text")
    void shouldCopyExactly_throughBeanUtils(Target target) throws Exception {
        for (String value : List.of(target.typed(), target.unreadable())) {
            Object source = newRow(target);
            set(target, source, value);
            Object copy = newRow(target);

            BeanUtils.copyProperties(source, copy);

            assertThat(fieldValue(target, copy)).isEqualTo(fieldValue(target, source));
        }
        assertThat(fieldValue(target, sourceWith(target, target.typed()))).isEqualTo(target.stored());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("specialistPhoneAndFaxTargets")
    @DisplayName("BeanUtils preserves whitespace in a specialist's unreadable phone or fax")
    void shouldCopyUnreadableTextExactly_fromANativelySeededSpecialist(Target target) throws Exception {
        String unreadable = " \t604-555-0123 (desk) \r\n ";
        Object id = persistWith(target, "");
        writePast(target, id, unreadable);
        Object source = entityManager.find(target.type(), id);
        Object copy = newRow(target);

        BeanUtils.copyProperties(source, copy, "id");
        Object copyId = persist(copy);

        assertThat(nativeValue(target, copyId)).isEqualTo(unreadable);
    }

    @Test
    @DisplayName("a long number passes the patient length check")
    void shouldAcceptLongNumbers_inThePatientLengthCheck() {
        Demographic demographic = new Demographic();
        demographic.setLastName("FAKE-Last");
        demographic.setFirstName("FAKE-First");
        demographic.setPhone("(604) 555-0123   extension 1234567890");
        demographic.setPhone2("+44 20 7946 0958 ext. 22");

        assertThat(demographic.phoneAsNumber().stored()).isEqualTo("+16045550123;ext=1234567890");
        assertThat(demographic.phone2AsNumber().stored()).isEqualTo("+442079460958;ext=22");
        assertThat(demographic.validateFieldLengths()).isEmpty();
    }

    @Test
    @DisplayName("the work phone number carries the separate extension field")
    void shouldJoinTheExtensionField_inTheWorkPhoneNumber() {
        Contact contact = new Contact();
        contact.setWorkPhone("(604) 555-0123");
        contact.setWorkPhoneExtension("x22");

        assertThat(contact.getWorkPhone()).isEqualTo("604-555-0123");
        assertThat(contact.getWorkPhoneExtension()).isEqualTo("22");
        assertThat(contact.workPhoneAsNumber().stored()).isEqualTo("+16045550123;ext=22");
    }

    // ---- helpers ----

    private Object newRow(Target target) {
        return fixture(target).create().apply(SEQUENCE.incrementAndGet());
    }

    private static Fixture fixture(Target target) {
        Fixture fixture = FIXTURES.get(target.type());
        assertThat(fixture).as("fixture for %s", target.type().getSimpleName()).isNotNull();
        return fixture;
    }

    private Object persistWith(Target target, String value) throws Exception {
        Object entity = newRow(target);
        set(target, entity, value);
        Object id = persist(entity);
        entityManager.clear();
        statistics.clear();
        return id;
    }

    private Object persist(Object entity) {
        entityManager.persist(entity);
        entityManager.flush();
        return entityManager.getEntityManagerFactory().getPersistenceUnitUtil().getIdentifier(entity);
    }

    private Object sourceWith(Target target, String value) throws Exception {
        Object source = newRow(target);
        set(target, source, value);
        return source;
    }

    private void touch(Target target, Object entity) {
        fixture(target).touch().accept(entity, SEQUENCE.incrementAndGet());
    }

    private static void set(Target target, Object entity, String value) throws Exception {
        Method setter = target.type().getMethod("set" + target.property(), String.class);
        setter.invoke(entity, value);
    }

    private static String get(Target target, Object entity) throws Exception {
        return (String) target.type().getMethod("get" + target.property()).invoke(entity);
    }

    private static Object fieldValue(Target target, Object entity) throws IllegalAccessException {
        target.field().setAccessible(true);
        return target.field().get(entity);
    }

    /** Writes a value straight into the column, past the entity, and empties the persistence context. */
    private void writePast(Target target, Object id, String value) {
        entityManager.flush();
        entityManager.createNativeQuery("update " + target.table() + " set " + target.column() + " = ?1 where "
                        + fixture(target).idColumn() + " = ?2")
                .setParameter(1, value)
                .setParameter(2, id)
                .executeUpdate();
        entityManager.clear();
        statistics.clear();
    }

    private String nativeValue(Target target, Object id) {
        List<?> rows = entityManager.createNativeQuery("select " + target.column() + " from " + target.table()
                        + " where " + fixture(target).idColumn() + " = ?1")
                .setParameter(1, id)
                .getResultList();
        assertThat(rows).hasSize(1);
        return (String) rows.get(0);
    }

    private List<Object> query(Target target, String operator, String parameter) {
        String entityName = entityManager.getMetamodel().entity(target.type()).getName();
        return new ArrayList<>(entityManager.createQuery("select e from " + entityName + " e where e." + target.field().getName()
                        + " " + operator + " :p", target.type())
                .setParameter("p", parameter)
                .getResultList());
    }

    /**
     * Every distinct value of the shared case file that fits the column and is not already in the
     * stored form: the legacy styles a database may hold before a conversion.
     */
    private static List<String> legacyValues(int width) throws Exception {
        Set<String> values = new LinkedHashSet<>();
        for (JsonNode c : PhoneNumberCasesUnitTest.loadCases()) {
            JsonNode value = c.get("value");
            if (value == null || !value.isTextual()) {
                continue;
            }
            String text = value.asText();
            if (!text.isEmpty() && text.codePointCount(0, text.length()) <= width && !PhoneNumber.isStoredShape(text)) {
                values.add(text);
            }
        }
        return new ArrayList<>(values);
    }
}
