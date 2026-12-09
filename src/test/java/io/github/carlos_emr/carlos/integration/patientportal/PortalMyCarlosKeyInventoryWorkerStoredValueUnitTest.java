/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosKeyTestFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The stored-value reader of {@link PortalMyCarlosKeyInventoryWorker}, driven directly.
 *
 * <p>{@code read()} and {@code isPublished(...)} load without a locking read, so they need no
 * owned transaction and a mocked {@link PropertyDao} can hand the worker any stored text. Every
 * refusal must be the one fixed {@code IllegalArgumentException}, and a refused value must never
 * be rewritten: the worker "never repairs an ambiguous history automatically".
 *
 * <p>Almost every refusal carries the same message, so a case only proves its own check when the
 * stored text is otherwise valid. Each case below therefore starts from a valid stored value and
 * breaks exactly one thing. The nesting depth limit is the one parser limit that no
 * otherwise-valid value can reach: it is pinned as a refusal but cannot tell a removed check from
 * the shape checks behind it, and its case says so. The UTF-8 byte cap is reachable, because a
 * clinic id may be non-ASCII: a valid value of exactly the character cap whose clinic id holds
 * multibyte letters is over the byte cap and nothing else refuses it.
 */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosKeyInventoryWorkerStoredValueUnitTest extends CarlosUnitTestBase {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String INVALID = "persisted clinic public key catalogue is invalid";
    private static final int CAP = PortalMyCarlosKeyInventoryWorker.MAX_STORED_BYTES;
    private static final String OTHER_DIGEST = "A".repeat(43);

    private PropertyDao properties;

    /** A valid stored root with no publication; the base every refusal case breaks one thing in. */
    private static ObjectNode root() {
        try {
            ObjectNode root = MAPPER.createObjectNode();
            root.put("schema_version", 1);
            root.set("catalogue", MAPPER.readTree(catalogue().toStoredJson()));
            root.putNull("publication");
            return root;
        } catch (Exception failure) {
            throw new AssertionError("FAKE stored catalogue fixture failed", failure);
        }
    }

    /** A valid, not yet acknowledged, unleased publication for {@code TARGET_A}. */
    private static ObjectNode pending() {
        ObjectNode publication = MAPPER.createObjectNode();
        publication.put("clinic_id", CLINIC);
        publication.put("target_uri", TARGET_A.endpoint().toASCIIString());
        publication.put("generation", 1);
        publication.put("content_digest", catalogue().contentDigest());
        publication.put("published", false);
        publication.putNull("acknowledged_at");
        publication.putNull("lease_token");
        publication.putNull("lease_expires_at");
        publication.put("failures", 0);
        publication.putNull("next_attempt_at");
        return publication;
    }

    private static String valid() {
        return root().toString();
    }

    private static String withRoot(Consumer<ObjectNode> edit) {
        ObjectNode root = root();
        edit.accept(root);
        return root.toString();
    }

    private static String withPublication(Consumer<ObjectNode> edit) {
        ObjectNode publication = pending();
        edit.accept(publication);
        ObjectNode root = root();
        root.set("publication", publication);
        return root.toString();
    }

    private static String withCatalogue(Consumer<ObjectNode> edit) {
        ObjectNode root = root();
        edit.accept((ObjectNode) root.get("catalogue"));
        return root.toString();
    }

    /**
     * Valid JSON of exactly {@code characters} characters. The padding goes inside the document:
     * {@code Property.setValue} trims, so trailing white space would silently disappear.
     */
    private static String padded(String value, int characters) {
        return "{" + " ".repeat(characters - value.length()) + value.substring(1);
    }

    /**
     * A valid stored root with no publication whose catalogue belongs to a clinic whose id is
     * {@code letters} non-ASCII letters (two bytes each in UTF-8). The clinic id is only checked
     * for being non-blank, trimmed and at most 128 characters.
     */
    private static ObjectNode rootForNonAsciiClinic(int letters) {
        try {
            ObjectNode root = root();
            root.set("catalogue", MAPPER.readTree(
                    PortalMyCarlosKeyInventory.create(String.valueOf((char) 0xE9).repeat(letters), List.of(FIRST))
                            .toStoredJson()));
            return root;
        } catch (Exception failure) {
            throw new AssertionError("FAKE non-ASCII stored catalogue fixture failed", failure);
        }
    }

    private static JsonNode nested(int depth) {
        ArrayNode node = MAPPER.createArrayNode();
        ArrayNode inner = node;
        for (int i = 1; i < depth; i++) {
            inner = inner.addArray();
        }
        return node;
    }

    private Property row(String value) {
        Property row = new Property(PortalMyCarlosKeyInventoryWorker.PROPERTY_NAME);
        row.setValue(value);
        return row;
    }

    private PortalMyCarlosKeyInventoryWorker workerStoring(Property row) {
        properties = mock(PropertyDao.class);
        when(properties.findByName(PortalMyCarlosKeyInventoryWorker.PROPERTY_NAME)).thenReturn(List.of(row));
        return new PortalMyCarlosKeyInventoryWorker(properties);
    }

    static Stream<Arguments> refusedValues() {
        return Stream.of(
                // The value itself: null, not JSON, cut short, and the parser's strict modes.
                // (Property.setValue turns an empty or blank string into null, so null covers those.)
                Arguments.of("valueIsNull", null),
                Arguments.of("valueIsNotJson", "not json"),
                Arguments.of("valueIsCutShort", valid().substring(0, valid().length() / 2)),
                Arguments.of("tokenFollowsTheDocument", valid() + "{}"),
                Arguments.of("duplicateFieldInTheRoot",
                        "{\"schema_version\":1," + valid().substring(1)),
                // Valid JSON, one character over the cap: only the cap refuses it.
                Arguments.of("oneCharacterOverTheCap", padded(valid(), CAP + 1)),
                // Exactly at the character cap but over it in UTF-8, because three letters of the
                // clinic id take two bytes each (CAP + 3 bytes). Only the byte cap refuses this
                // value: it is valid JSON, the clinic id is a legal id and the shape is intact.
                Arguments.of("multibyteClinicAtTheCharacterCap", padded(rootForNonAsciiClinic(3).toString(), CAP)),
                // Multibyte text after the document at the character cap: the trailing-token check
                // would refuse it even without the byte cap, so this row is not evidence for it.
                Arguments.of("multibyteTextAfterTheDocumentAtTheCharacterCap",
                        valid() + String.valueOf((char) 0xE9).repeat(CAP - valid().length())),
                // No otherwise-valid value nests deeper than the shape allows, so the depth limit
                // shares its refusal with the shape check that follows it.
                Arguments.of("nestingBeyondTheDepthLimit", withRoot(root -> root.set("publication", nested(40)))),

                // The root: object-ness, exact field set, version.
                Arguments.of("rootIsAnArray", "[]"),
                Arguments.of("rootIsAString", "\"stored\""),
                Arguments.of("rootIsJsonNull", "null"),
                Arguments.of("rootHasAnExtraField", withRoot(root -> root.put("unexpected", 1))),
                Arguments.of("rootLacksThePublicationField", withRoot(root -> root.remove("publication"))),
                Arguments.of("rootLacksTheCatalogueField", withRoot(root -> root.remove("catalogue"))),
                Arguments.of("schemaVersionIsTwo", withRoot(root -> root.put("schema_version", 2))),
                Arguments.of("schemaVersionIsZero", withRoot(root -> root.put("schema_version", 0))),
                Arguments.of("schemaVersionIsText", withRoot(root -> root.put("schema_version", "1"))),
                Arguments.of("schemaVersionIsFractional", withRoot(root -> root.put("schema_version", 1.5))),
                Arguments.of("schemaVersionIsNull", withRoot(root -> root.putNull("schema_version"))),

                // The catalogue is read by the inventory's own strict reader.
                Arguments.of("catalogueIsJsonNull", withRoot(root -> root.putNull("catalogue"))),
                Arguments.of("catalogueIsEmpty", withRoot(root -> root.set("catalogue", MAPPER.createObjectNode()))),
                Arguments.of("catalogueGenerationIsZero", withCatalogue(catalogue -> catalogue.put("generation", 0))),
                Arguments.of("catalogueSchemaVersionIsTwo",
                        withCatalogue(catalogue -> catalogue.put("schema_version", 2))),

                // The publication: object-ness, exact field set.
                Arguments.of("publicationIsAString", withRoot(root -> root.put("publication", "pending"))),
                Arguments.of("publicationIsAnArray", withRoot(root -> root.set("publication", MAPPER.createArrayNode()))),
                Arguments.of("publicationIsEmpty", withRoot(root -> root.set("publication", MAPPER.createObjectNode()))),
                Arguments.of("publicationHasAnExtraField", withPublication(publication -> publication.put("unexpected", 1))),
                Arguments.of("publicationLacksFailures", withPublication(publication -> publication.remove("failures"))),

                // The publication's fields, each read through its own PortalJson reader.
                Arguments.of("publicationClinicIsBlank", withPublication(publication -> publication.put("clinic_id", " "))),
                Arguments.of("publicationClinicIsNull", withPublication(publication -> publication.putNull("clinic_id"))),
                Arguments.of("publicationTargetIsNotHttps",
                        withPublication(publication -> publication.put("target_uri",
                                "http://portal-a.example" + PortalMyCarlosPublicationState.ENDPOINT_PATH))),
                Arguments.of("publicationTargetIsNotAUri",
                        withPublication(publication -> publication.put("target_uri", "not a uri"))),
                Arguments.of("publicationTargetHasTheWrongPath",
                        withPublication(publication -> publication.put("target_uri", "https://portal-a.example/other"))),
                Arguments.of("publicationGenerationIsZero", withPublication(publication -> publication.put("generation", 0))),
                Arguments.of("publicationGenerationIsText", withPublication(publication -> publication.put("generation", "1"))),
                Arguments.of("publicationDigestIsShort", withPublication(publication -> publication.put("content_digest", "short"))),
                Arguments.of("publicationDigestIsNull", withPublication(publication -> publication.putNull("content_digest"))),
                Arguments.of("publicationPublishedIsText", withPublication(publication -> publication.put("published", "false"))),
                Arguments.of("publicationPublishedWithoutAnAcknowledgement",
                        withPublication(publication -> publication.put("published", true))),
                Arguments.of("publicationAcknowledgedButNotPublished",
                        withPublication(publication -> publication.put("acknowledged_at", NOW.toString()))),
                Arguments.of("publicationAcknowledgementIsNotATimestamp",
                        withPublication(publication -> publication.put("acknowledged_at", "yesterday"))),
                Arguments.of("publicationAcknowledgementIsANumber",
                        withPublication(publication -> publication.put("acknowledged_at", 5))),
                Arguments.of("publicationLeaseTokenIsTooShort",
                        withPublication(publication -> {
                            publication.put("lease_token", "short");
                            publication.put("lease_expires_at", NOW.toString());
                        })),
                Arguments.of("publicationLeaseTokenIsANumber",
                        withPublication(publication -> publication.put("lease_token", 5))),
                Arguments.of("publicationLeaseTokenWithoutAnExpiry",
                        withPublication(publication -> publication.put("lease_token", TOKEN_A))),
                Arguments.of("publicationLeaseExpiryWithoutAToken",
                        withPublication(publication -> publication.put("lease_expires_at", NOW.toString()))),
                Arguments.of("publicationLeaseExpiryIsNotATimestamp",
                        withPublication(publication -> {
                            publication.put("lease_token", TOKEN_A);
                            publication.put("lease_expires_at", "later");
                        })),
                Arguments.of("publicationFailuresIsNegative", withPublication(publication -> publication.put("failures", -1))),
                Arguments.of("publicationFailuresIsPastTheLimit", withPublication(publication -> publication.put("failures", 31))),
                Arguments.of("publicationFailuresIsText", withPublication(publication -> publication.put("failures", "0"))),
                Arguments.of("publicationNextAttemptIsNotATimestamp",
                        withPublication(publication -> publication.put("next_attempt_at", "soon"))),

                // The publication must describe this catalogue: clinic, generation and digest.
                Arguments.of("publicationBelongsToAnotherClinic",
                        withPublication(publication -> publication.put("clinic_id", "other-clinic"))),
                Arguments.of("publicationBelongsToAnotherGeneration",
                        withPublication(publication -> publication.put("generation", 2))),
                Arguments.of("publicationHasAnotherDigest",
                        withPublication(publication -> publication.put("content_digest", OTHER_DIGEST))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedValues")
    void shouldRefuseTheStoredValue_withoutRewritingIt(String name, String stored) {
        Property row = row(stored);
        PortalMyCarlosKeyInventoryWorker worker = workerStoring(row);

        assertThatThrownBy(worker::read).isInstanceOf(IllegalArgumentException.class).hasMessage(INVALID);
        assertThatThrownBy(() -> worker.isPublished(TARGET_A))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(INVALID);
        assertThat(row.getValue()).isEqualTo(stored);
        verify(properties, never()).persist(any(Property.class));
        verify(properties, never()).merge(any(Property.class));
    }

    @Test
    void shouldReadTheCatalogue_whenTheStoredValueHasNoPublication() {
        var worker = workerStoring(row(valid()));

        assertThat(worker.read().orElseThrow().publication().keys()).containsExactly(FIRST);
        assertThat(worker.isPublished(TARGET_A)).isFalse();
    }

    @Test
    void shouldReadTheCatalogue_whenTheStoredValueIsExactlyAtTheCap() {
        var worker = workerStoring(row(padded(valid(), CAP)));

        assertThat(worker.read()).isPresent();
    }

    @Test
    void shouldReadTheCatalogue_whenANonAsciiClinicValueIsExactlyAtTheByteCap() {
        // Three two-byte letters: CAP - 3 characters are exactly CAP bytes, so this is the
        // accepted twin of "multibyteClinicAtTheCharacterCap" and pins the boundary of the byte cap.
        String stored = padded(rootForNonAsciiClinic(3).toString(), CAP - 3);
        assertThat(stored.getBytes(StandardCharsets.UTF_8)).hasSize(CAP);
        var worker = workerStoring(row(stored));

        assertThat(worker.read()).isPresent();
    }

    @Test
    void shouldReadALeasedPublication_andReportItUnpublished() {
        var worker = workerStoring(row(withPublication(publication -> {
            publication.put("lease_token", TOKEN_A);
            publication.put("lease_expires_at", NOW.plusSeconds(120).toString());
        })));

        assertThat(worker.read()).isPresent();
        assertThat(worker.isPublished(TARGET_A)).isFalse();
    }

    @Test
    void shouldReportPublished_onlyForTheAcknowledgedTarget() {
        var worker = workerStoring(row(withPublication(publication -> {
            publication.put("published", true);
            publication.put("acknowledged_at", NOW.toString());
        })));

        assertThat(worker.isPublished(TARGET_A)).isTrue();
        assertThat(worker.isPublished(TARGET_B)).isFalse();
    }

    @Test
    void shouldRefuseTwoGlobalRows_withoutRewritingEither() {
        Property first = row(valid());
        Property second = row(valid());
        second.setProviderNo(" "); // blank is global too
        properties = mock(PropertyDao.class);
        when(properties.findByName(PortalMyCarlosKeyInventoryWorker.PROPERTY_NAME)).thenReturn(List.of(first, second));
        var worker = new PortalMyCarlosKeyInventoryWorker(properties);

        assertThatThrownBy(worker::read).isInstanceOf(IllegalArgumentException.class).hasMessage(INVALID);
        assertThatThrownBy(() -> worker.isPublished(TARGET_A))
                .isInstanceOf(IllegalArgumentException.class).hasMessage(INVALID);
        assertThat(first.getValue()).isEqualTo(valid());
        assertThat(second.getValue()).isEqualTo(valid());
        verify(properties, never()).persist(any(Property.class));
        verify(properties, never()).merge(any(Property.class));
    }

    @Test
    void shouldIgnoreAProviderScopedRow_whenOneGlobalRowIsStored() {
        Property provider = row("not a catalogue");
        provider.setProviderNo("fake-provider");
        properties = mock(PropertyDao.class);
        when(properties.findByName(PortalMyCarlosKeyInventoryWorker.PROPERTY_NAME))
                .thenReturn(List.of(provider, row(valid())));
        var worker = new PortalMyCarlosKeyInventoryWorker(properties);

        assertThat(worker.read().orElseThrow().publication().keys()).containsExactly(FIRST);
        assertThat(provider.getValue()).isEqualTo("not a catalogue");
    }

    @Test
    void shouldReportNothing_whenNoGlobalRowIsStored() {
        properties = mock(PropertyDao.class);
        when(properties.findByName(PortalMyCarlosKeyInventoryWorker.PROPERTY_NAME)).thenReturn(List.of());
        var worker = new PortalMyCarlosKeyInventoryWorker(properties);

        assertThat(worker.read()).isEmpty();
        assertThat(worker.isPublished(TARGET_A)).isFalse();
    }
}
