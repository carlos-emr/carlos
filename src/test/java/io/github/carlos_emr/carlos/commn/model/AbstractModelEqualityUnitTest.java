/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * {@link AbstractModel#equals(Object)} used to dereference both a {@code null} argument and a
 * {@code null} identifier, so {@code equals(null)} and even {@code unsaved.equals(unsaved)} threw
 * (#5303), and an identifier-based hash moved an entity to another bucket when it was saved. These
 * cases pin the null-safe, reflexive equality and the identifier-independent hash.
 */
@Tag("unit")
class AbstractModelEqualityUnitTest {

    @Test
    void shouldRecognizeOnlyTheSameDemographicExtension_beforeAnIdIsAssigned() {
        DemographicExt consent = new DemographicExt();
        DemographicExt other = new DemographicExt();

        assertThat(consent.equals(consent)).isTrue();
        assertThat(consent).isNotEqualTo(other);
    }

    @Test
    void shouldKeepADemographicExtensionInItsSet_whenSavedAndLoadedAgain() {
        DemographicExt consent = new DemographicExt();
        Set<DemographicExt> properties = new HashSet<>();
        properties.add(consent);
        int beforeSave = consent.hashCode();

        consent.setId(41);
        DemographicExt reloaded = new DemographicExt();
        reloaded.setId(41);
        DemographicExt other = new DemographicExt();
        other.setId(42);

        assertThat(consent.hashCode()).isEqualTo(beforeSave);
        assertThat(consent).isEqualTo(reloaded).isNotEqualTo(other);
        assertThat(properties.contains(consent)).isTrue();
        assertThat(properties.contains(reloaded)).isTrue();
        assertThat(properties.add(reloaded)).isFalse();
    }

    @Test
    void shouldPreserveEqualityAndSetMembership_afterSerializationRoundTrip() throws IOException, ClassNotFoundException {
        DemographicExt original = new DemographicExt("999998", 70001, "informedConsent", "YES");
        original.setId(41);
        Set<DemographicExt> properties = new HashSet<>();
        properties.add(original);

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(buffer)) {
            out.writeObject(original);
        }
        DemographicExt deserialized;
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(buffer.toByteArray()))) {
            deserialized = (DemographicExt) in.readObject();
        }

        assertThat(deserialized.getId()).isEqualTo(41);
        assertThat(deserialized.getDemographicNo()).isEqualTo(70001);
        assertThat(deserialized.getProviderNo()).isEqualTo("999998");
        assertThat(deserialized.getKey()).isEqualTo("informedConsent");
        assertThat(deserialized.getValue()).isEqualTo("YES");
        assertThat(deserialized).isEqualTo(original);
        assertThat(original).isEqualTo(deserialized);
        assertThat(deserialized.hashCode()).isEqualTo(original.hashCode());
        assertThat(properties.contains(deserialized)).isTrue();
    }

    /** Minimal entity with a fixed identifier. */
    private static final class Probe extends AbstractModel<Integer> {
        private final Integer id;

        Probe(Integer id) {
            this.id = id;
        }

        @Override
        public Integer getId() {
            return id;
        }
    }

    /** A second entity class whose identifiers overlap Probe's. */
    private static final class OtherProbe extends AbstractModel<Integer> {
        private final Integer id;

        OtherProbe(Integer id) {
            this.id = id;
        }

        @Override
        public Integer getId() {
            return id;
        }
    }

    @Test
    @DisplayName("should answer false, not throw, when compared with null")
    void shouldReturnFalse_whenComparedWithNull() {
        assertThat(new Probe(1).equals(null)).isFalse();
        assertThat(new Probe(null).equals(null)).isFalse();
    }

    @Test
    @DisplayName("should equal itself while it has no identifier")
    void shouldEqualItself_whenNotYetPersisted() {
        Probe unsaved = new Probe(null);

        assertThat(unsaved.equals(unsaved)).isTrue();
    }

    @Test
    @DisplayName("should not equal another unsaved instance")
    void shouldNotEqualAnotherInstance_whenBothAreUnsaved() {
        assertThat(new Probe(null).equals(new Probe(null))).isFalse();
    }

    @Test
    @DisplayName("should compare symmetrically between an unsaved and a persisted instance")
    void shouldBeSymmetric_betweenUnsavedAndPersisted() {
        Probe unsaved = new Probe(null);
        Probe saved = new Probe(7);

        assertThat(unsaved.equals(saved)).isFalse();
        assertThat(saved.equals(unsaved)).isFalse();
    }

    @Test
    @DisplayName("should keep identifier equality for persisted instances of the same class")
    void shouldCompareByIdentifier_forPersistedInstances() {
        assertThat(new Probe(5).equals(new Probe(5))).isTrue();
        assertThat(new Probe(5).hashCode()).isEqualTo(new Probe(5).hashCode());
        assertThat(new Probe(5).equals(new Probe(6))).isFalse();
    }

    @Test
    @DisplayName("should not equal an instance of another class with the same identifier")
    void shouldNotEqual_forOtherClassWithSameIdentifier() {
        assertThat(new Probe(5).equals(new OtherProbe(5))).isFalse();
        assertThat(new Probe(5).equals("5")).isFalse();
    }

    @Test
    @DisplayName("should let collections find and remove an unsaved entity")
    void shouldSupportCollectionMembership_forUnsavedEntity() {
        Probe unsaved = new Probe(null);
        List<Probe> list = new ArrayList<>(List.of(new Probe(3), unsaved));
        Set<Probe> set = new HashSet<>(Set.of(unsaved));

        assertThat(list.contains(unsaved)).isTrue();
        assertThat(list.indexOf(new Probe(3))).isZero();
        assertThat(set.contains(unsaved)).isTrue();
        assertThat(list.remove(unsaved)).isTrue();
        assertThat(list).hasSize(1);
    }

    /** Entity whose identifier is assigned after construction, as the database does on save. */
    private static final class MutableProbe extends AbstractModel<Integer> {
        private Integer id;

        @Override
        public Integer getId() {
            return id;
        }

        void assign(Integer assigned) {
            this.id = assigned;
        }
    }

    @Test
    @DisplayName("should keep the hash unchanged when the identifier is assigned")
    void shouldKeepHashStable_whenIdentifierIsAssigned() {
        MutableProbe entity = new MutableProbe();
        int unsavedHash = entity.hashCode();

        entity.assign(41);

        assertThat(entity.hashCode()).isEqualTo(unsavedHash);
        assertThat(entity.hashCode()).isEqualTo(new MutableProbe().hashCode());
    }

    @Test
    @DisplayName("should keep set membership when the identifier is assigned after the add")
    void shouldKeepSetMembership_whenIdentifierAssignedAfterAdd() {
        MutableProbe entity = new MutableProbe();
        Set<MutableProbe> set = new HashSet<>();
        Map<MutableProbe, String> map = new HashMap<>();
        set.add(entity);
        map.put(entity, "child");

        entity.assign(41);

        assertThat(set.contains(entity)).isTrue();
        assertThat(map.get(entity)).isEqualTo("child");
        assertThat(set.add(entity)).isFalse();
        assertThat(set.remove(entity)).isTrue();
        assertThat(set).isEmpty();
    }

    @Test
    @DisplayName("should find a reloaded copy once the saved entity carries the same identifier")
    void shouldFindReloadedCopy_afterIdentifierAssigned() {
        MutableProbe saved = new MutableProbe();
        Set<MutableProbe> set = new HashSet<>(Set.of(saved));
        saved.assign(41);
        MutableProbe reloaded = new MutableProbe();
        reloaded.assign(41);

        assertThat(saved.equals(reloaded)).isTrue();
        assertThat(set.contains(reloaded)).isTrue();
    }

    @Test
    @DisplayName("should keep distinct identifiers distinct in a set despite the shared hash")
    void shouldKeepDistinctEntitiesApart_inHashedCollections() {
        Set<AbstractModel<Integer>> set = new HashSet<>();
        for (int id = 1; id <= 50; id++) {
            set.add(new Probe(id));
        }

        assertThat(set).hasSize(50);
        assertThat(set.contains(new Probe(25))).isTrue();
        assertThat(set.contains(new Probe(51))).isFalse();
        assertThat(set.contains(new OtherProbe(25))).isFalse();
    }

    @Test
    @DisplayName("should not equal an unsaved instance of another class")
    void shouldNotEqual_forUnsavedInstanceOfOtherClass() {
        assertThat(new Probe(null).equals(new OtherProbe(null))).isFalse();
        assertThat(new Probe(null).equals(new OtherProbe(5))).isFalse();
    }

    /** Entity keyed by a non-numeric identifier, which diagnostics must not print. */
    private static final class StringKeyed extends AbstractModel<String> {
        @Override
        public String getId() {
            return "999998";
        }
    }

    /** Entity keyed by a Long identifier. */
    private static final class LongKeyed extends AbstractModel<Long> {
        @Override
        public Long getId() {
            return 12L;
        }
    }

    @Test
    @DisplayName("should report only the type and a numeric identifier in toString")
    void shouldReportTypeAndNumericId_inToString() {
        assertThat(new Probe(5).toString()).isEqualTo("Probe[id=5]");
        assertThat(new LongKeyed().toString()).isEqualTo("LongKeyed[id=12]");
        assertThat(new Probe(null).toString()).isEqualTo("Probe[id=null]");
        assertThat(new StringKeyed().toString()).isEqualTo("StringKeyed[id=protected]");
    }

    @Test
    @DisplayName("should report whether an identifier has been assigned")
    void shouldReportPersistence_byIdentifier() {
        assertThat(new Probe(null).isPersistent()).isFalse();
        assertThat(new Probe(1).isPersistent()).isTrue();
    }

    @Test
    @DisplayName("should find a list entry that shares the primary key")
    void shouldFindListEntry_byPrimaryKey() {
        List<Probe> list = List.of(new Probe(1), new Probe(2));

        assertThat(AbstractModel.existsId(list, new Probe(2))).isTrue();
        assertThat(AbstractModel.existsId(list, new Probe(3))).isFalse();
        assertThat(AbstractModel.existsId(List.<Probe>of(), new Probe(1))).isFalse();
    }

    @Test
    @DisplayName("should join identifiers as a comma separated list")
    void shouldJoinIdentifiers_asCommaSeparatedList() {
        assertThat(AbstractModel.getIdsAsStringList(List.of(new Probe(1), new Probe(22)))).isEqualTo("1,22,");
        assertThat(AbstractModel.getIdsAsStringList(List.<Probe>of())).isEmpty();
    }
}
