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
package io.github.carlos_emr.carlos.form.structured.rourke;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Release;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import org.apache.logging.log4j.LogManager;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A verified replacement for the print layout alone. The recorded definition still supplies
 * the answers, images, editor, ledger identity and any subsequent revision.
 */
record RourkeReprint(JsonNode layout, String correction, boolean unavailable) {
    private static final String PRINT = "assets/print.json";
    private static final String PAGES = "pages";
    private static final String FIELD = "field";
    private static final String DISCLOSED = "unplacedLabels";
    private static final List<String> ARTWORK = List.of("assets/page1.png", "assets/page2.png",
            "assets/page3.png", "assets/page4.png", "assets/check.png", "assets/cross.png");

    // These pins identify reviewed manifests, including when the repair has itself been archived.
    // No package can opt itself into this policy, nominate a successor or chain to a later edition.
    private static final Release GUIDE_2017 = new Release("rourke-2017", "2017",
            "34db3eda5bf615cba2934fba81d26cd7711c53a82204bd1b904185a0e1e0ee4e"); // 2.2.1
    private static final Release GUIDE_2020 = new Release("rourke-2020", "2020",
            "1df5097bc366613dafeb763cab4d33ec3a12c4e0a22d5d66cf52756f17ac400a"); // 2.0.1
    private static final Map<String, Release> REPAIRS = Map.of(
            "f103eec9cab21a6076ba3f0cf9bacdf5cf9937dbfddb7534e013ca327a3a0df7", GUIDE_2017, // 2.0.4
            "d006832ebdc966fb29c3737cb08126af6cebd6dba5510c9bdba82ebb50850137", GUIDE_2017, // 2.1.0
            "444ef275cb2059b693a7b64632dec67ad474a59824873d040869d06c936e737d", GUIDE_2017, // 2.2.0
            "43f7b3c6a80732aea7b50eb7ed0b702e7d68727f771429a746c2dbb9171d1fa2", GUIDE_2020); // 2.0.0

    /** A missing repair must leave the recorded answers and their original disclosures readable. */
    static RourkeReprint forDisplay(Definition source) {
        JsonNode original = source.asset(PRINT);
        try {
            return forPrint(source, original);
        } catch (IOException failure) {
            LogManager.getLogger(RourkeReprint.class).warn(
                    "Verified print correction unavailable for manifest {}", source.digest(), failure);
            return new RourkeReprint(original, null, true);
        }
    }

    /** Resolve again for each print or export. Never fall back to a known incorrect layout. */
    static RourkeReprint forPrint(Definition source, JsonNode original) throws IOException {
        Release pin = REPAIRS.get(source.digest());
        if (pin == null) return new RourkeReprint(original, null, false);
        Definition target = NativeFormRegistry.captured(source.view(), pin);
        if (!pin.equals(target.release()) || !sameRoute(source, target) || !source.bindings().equals(target.bindings())) {
            throw new IOException("Incompatible report edition");
        }
        for (String asset : ARTWORK) {
            String image = source.assets().get(asset);
            if (image == null || !image.equals(target.assets().get(asset))) {
                throw new IOException("Incompatible report artwork");
            }
        }
        // Verify the raw layout, never resolve a correction recursively.
        JsonNode corrected = RourkeReport.verify(target);
        compare(original, corrected);
        return new RourkeReprint(corrected, pin.digest(), false);
    }

    private static boolean sameRoute(Definition source, Definition target) {
        return source.family().equals(target.family()) && source.formClass().equals(target.formClass())
                && source.table().equals(target.table()) && source.view().equals(target.view())
                && source.views().equals(target.views());
    }

    void identify(PDDocumentInformation metadata, String recorded) {
        if (correction != null) {
            metadata.setCustomMetadataValue("CARLOS-Source-Manifest-SHA256", recorded);
            metadata.setCustomMetadataValue("CARLOS-Print-Manifest-SHA256", correction);
        }
    }

    private record Symbol(JsonNode check, JsonNode cross, int width, int height) {
        void requirePreviouslyDisclosed(JsonNode labels) throws IOException {
            for (JsonNode keys : List.of(check, cross)) {
                for (JsonNode key : keys) {
                    if (!labels.has(key.textValue())) throw new IOException("Unapproved report symbol");
                }
            }
        }
    }

    private record Sheet(List<JsonNode> text, Set<Symbol> symbols) {
        static Sheet read(JsonNode page) throws IOException {
            var text = new ArrayList<JsonNode>();
            var symbols = new HashSet<Symbol>();
            for (var item : page.required("placements")) {
                if (item.has(FIELD)) {
                    text.add(item);
                } else if (!symbols.add(new Symbol(item.required("check"), item.required("cross"),
                        item.required("width").intValue(), item.required("height").intValue()))) {
                    throw new IOException("Ambiguous report symbols");
                }
            }
            return new Sheet(text, symbols);
        }
    }

    private static void compare(JsonNode original, JsonNode corrected) throws IOException {
        for (int index = 0; index < original.required(PAGES).size(); index++) {
            var prior = Sheet.read(original.required(PAGES).get(index));
            var next = Sheet.read(corrected.required(PAGES).get(index));
            if (!prior.text().equals(next.text()) || !next.symbols().containsAll(prior.symbols())) {
                throw new IOException("Incompatible report placements");
            }
            for (Symbol symbol : next.symbols()) {
                if (!prior.symbols().contains(symbol)) {
                    symbol.requirePreviouslyDisclosed(original.path(DISCLOSED));
                }
            }
        }
        // Both layouts have passed the bound-field and page checks in RourkeReport.verify.
        // A repair may now print a previously unplaced text area on its own guide.
        // Existing note fields must keep their guide and relative order.
        JsonNode disclosed = original.path(DISCLOSED);
        if (!priorNotes(original, disclosed).equals(priorNotes(corrected, disclosed))) {
            throw new IOException("Incompatible supplemental notes");
        }
    }

    private static Map<Integer, List<String>> priorNotes(JsonNode layout, JsonNode disclosed) {
        var fields = new HashMap<Integer, List<String>>();
        for (var sheet : layout.path("supplemental")) {
            var keys = new ArrayList<String>();
            for (var item : sheet.required("items")) {
                String key = item.required(FIELD).textValue();
                if (!disclosed.has(key)) keys.add(key);
            }
            if (!keys.isEmpty()) fields.put(sheet.required("page").intValue(), keys);
        }
        return fields;
    }
}
