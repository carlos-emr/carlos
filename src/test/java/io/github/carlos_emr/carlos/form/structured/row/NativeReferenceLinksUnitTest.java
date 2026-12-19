/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.row;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
class NativeReferenceLinksUnitTest {
    private static final NativeRowForm FORM = NativeRowForm.PALLIATIVE_CARE;

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "/guidance/", "http://clinic.example/resources/", "https://clinic.example:65536/",
            "https://user@clinic.example/", "https://clinic.example/notes?user=9", "https://clinic.example/#part",
            "https://clinic.example/a/../b", "https://clinic.example/a%2Fb", "https://invalid host"})
    void missingOrAmbiguousResourceProvidesNoDestination(String base) {
        assertEquals(Map.of(), NativeReferenceLinks.resolve(FORM, base));
    }

    @Test
    void eachReferenceUsesOnlyTheSiteAndApprovedTopic() {
        var topics = Set.of("pain", "gi", "gu", "skin", "psych", "resp", "other");
        var site = "https://clinic.example:9443/resources";
        var links = NativeReferenceLinks.resolve(FORM, site);
        assertEquals(topics, links.keySet());
        assertEquals(links, NativeReferenceLinks.resolve(FORM, site + "/"));
        for (String topic : topics) assertEquals(site + "/PalliativeCare/" + topic, links.get(topic));
        assertEquals(Map.of(), NativeReferenceLinks.resolve(NativeRowForm.MMSE, site));
    }

    @Test
    void missingReorderedAndUnknownTopicsFailAdmission() throws IOException {
        var nodes = new ObjectMapper().createArrayNode();
        var section = List.of("pain", "gi", "gu", "skin", "psych", "resp", "other");
        section.forEach(topic -> nodes.addObject().put("reference", topic));
        NativeReferenceLinks.verify(FORM, nodes);
        assertThrows(IOException.class, () -> NativeReferenceLinks.verify(NativeRowForm.ALPHA, nodes));
        nodes.remove(0);
        assertThrows(IOException.class, () -> NativeReferenceLinks.verify(FORM, nodes));
        nodes.addObject().put("reference", "pain");
        assertThrows(IOException.class, () -> NativeReferenceLinks.verify(FORM, nodes));
        nodes.insertObject(0).put("reference", "another");
        assertThrows(IOException.class, () -> NativeReferenceLinks.verify(FORM, nodes));
    }
}
