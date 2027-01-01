/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.prevention;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Pins the retired prevention codes to the files that must agree with them (issue #6987): the
 * OSCAR 19 import's own table, the prevention types CARLOS defines, and every prevention type a
 * shipped flowsheet or clinic report names.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("prevention")
@DisplayName("Retired prevention type codes")
class PreventionTypeAliasesUnitTest {

    private static final Path IMPORT_MANIFEST = Path.of("debian/assets/o19-manifest/o19map_schema.json");
    private static final Path PREVENTION_ITEMS = Path.of("src/main/resources/oscar/prevention/PreventionItems.xml");
    private static final Path FLOWSHEETS = Path.of("src/main/resources/oscar/encounter/oscarMeasurements/flowsheets");
    private static final Path WEBAPP = Path.of("src/main/webapp");
    private static final Path REPORTS = Path.of("src/main/java/io/github/carlos_emr/carlos/prevention/reports");
    private static final Pattern REPORT_LOOKUP =
            Pattern.compile("getExactPreventionData\\(\\s*loggedInInfo\\s*,\\s*\"([^\"]+)\"");

    @Test
    @DisplayName("should be the table the OSCAR 19 import rewrites stored rows with")
    void shouldMatchImportTable_forEveryRetiredCode() throws Exception {
        JsonNode manifest = new ObjectMapper().readTree(IMPORT_MANIFEST.toFile());
        Map<String, String> importTable = new ObjectMapper().convertValue(
                manifest.get("PREVENTION_TYPE_MAP"), new TypeReference<TreeMap<String, String>>() { });

        assertThat(importTable).isNotEmpty();
        assertThat(new TreeMap<>(PreventionTypeAliases.retiredToCurrent())).isEqualTo(importTable);
    }

    @Test
    @DisplayName("should replace each retired code with a type CARLOS defines, and never retire a defined type")
    void shouldMapOnlyToDefinedTypes_forEveryRetiredCode() throws Exception {
        Set<String> defined = definedTypes();

        assertThat(defined).containsAll(PreventionTypeAliases.retiredToCurrent().values());
        // A retired code that is also a current type would merge two different types' histories.
        assertThat(defined).doesNotContainAnyElementsOf(PreventionTypeAliases.retiredToCurrent().keySet());
    }

    @Test
    @DisplayName("should know every prevention type a shipped flowsheet names")
    void shouldResolveToDefinedType_forEveryShippedFlowsheetItem() throws Exception {
        Set<String> defined = definedTypes();
        List<String> unknown = new ArrayList<>();
        List<String> named = new ArrayList<>();
        try (Stream<Path> files = Files.list(FLOWSHEETS)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".xml")).sorted().toList()) {
                for (String type : attributeValues(file, "item", "prevention_type")) {
                    named.add(type);
                    if (!defined.contains(PreventionTypeAliases.current(type))) {
                        unknown.add(file.getFileName() + ": " + type);
                    }
                }
            }
        }

        // The shipped flowsheets keep the retired names: clinic customisations are keyed by them.
        assertThat(named).as("prevention items read from the shipped flowsheets")
                .hasSizeGreaterThanOrEqualTo(20).contains("Flu", "Pneumovax", "PAP");
        assertThat(unknown).as("flowsheet prevention types that no lookup can find").isEmpty();
    }

    @Test
    @DisplayName("should have the clinic reports ask for types under the code they are recorded under")
    void shouldAskForCurrentCode_forEveryReportLookup() throws Exception {
        Set<String> defined = definedTypes();
        Set<String> asked = new TreeSet<>();
        try (Stream<Path> files = Files.list(REPORTS)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                Matcher lookup = REPORT_LOOKUP.matcher(Files.readString(file, StandardCharsets.UTF_8));
                while (lookup.find()) {
                    asked.add(lookup.group(1));
                }
            }
        }

        assertThat(asked).contains("Inf", "MMR-Var", "PAP", "MAM", "FOBT");
        assertThat(defined).containsAll(asked);
    }

    @Test
    @DisplayName("should open the form of the current type when a link or a stored row names a retired code")
    void shouldResolveRetiredCode_beforeTheAddFormLooksItsTypeUp() throws Exception {
        String source = Files.readString(Path.of(
                        "src/main/java/io/github/carlos_emr/carlos/prevention/web/AddPreventionViewModelAssembler.java"),
                StandardCharsets.UTF_8);
        int resolved = source.indexOf("prevention = PreventionTypeAliases.current(prevention);");

        // A flowsheet's "Flu Vaccine" link passes prevention=Flu; the form, its lot numbers and
        // the save are all defined for "Inf". Unresolved, the page said "prevention not found".
        assertThat(resolved).isPositive();
        assertThat(source.indexOf("request.getParameter(\"prevention\")")).isBetween(0, resolved);
        // A lot may first need the generic label to decide whether a reverse lookup is needed.
        // Normalize the resulting clinic name before resolving the form and its lot list.
        assertThat(source.lastIndexOf(".getOscarName()")).isBetween(0, resolved);
        assertThat(source.indexOf("findLotNrs(prevention")).isGreaterThan(resolved);
        assertThat(source.indexOf("prevHash = pdc.getPrevention(prevention)")).isGreaterThan(resolved);
    }

    @Test
    @DisplayName("should have no page compare a stored type with a retired code")
    void shouldCompareWithCurrentCodes_inEveryPage() throws Exception {
        Pattern retiredComparison = Pattern.compile("\\.equals\\(\"("
                + String.join("|", PreventionTypeAliases.retiredToCurrent().keySet().stream()
                        .map(Pattern::quote).sorted().toList())
                + ")\"\\)");
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(WEBAPP)) {
            for (Path file : files.filter(path -> path.toString().matches(".*\\.jspf?")).sorted().toList()) {
                Matcher comparison = retiredComparison.matcher(Files.readString(file, StandardCharsets.UTF_8));
                while (comparison.find()) {
                    found.add(WEBAPP.relativize(file) + ": " + comparison.group());
                }
            }
        }

        assertThat(found).as("a stored type is recorded under the current code, so this never matches").isEmpty();
        // The BC health passport form is the page that did: it now resolves the stored type first.
        for (String form : List.of("formbchppg1.jsp", "formbchppg2.jsp")) {
            assertThat(Files.readString(WEBAPP.resolve("WEB-INF/jsp/form").resolve(form), StandardCharsets.UTF_8))
                    .contains("PreventionTypeAliases.current((String) vacHash.get(\"type\"))")
                    .contains("type.equals(\"Inf\")");
        }
        // Page 2 leaves out the vaccine page 1 lists. That label may have been saved under a
        // retired code, so it is resolved too and never compared as it was stored.
        assertThat(Files.readString(WEBAPP.resolve("WEB-INF/jsp/form/formbchppg2.jsp"), StandardCharsets.UTF_8))
                .contains("PreventionTypeAliases.current(props.getProperty(\"pg1_otherVac\"))")
                .contains("!type.equals(pageOneOtherVaccine)")
                .doesNotContain("type.equals(props.getProperty(\"pg1_otherVac\"))");
    }

    @Test
    @DisplayName("should give the current code for a retired one and leave every other value alone")
    void shouldReturnCurrentCode_forRetiredAndCurrentCodes() {
        assertThat(PreventionTypeAliases.current("Flu")).isEqualTo("Inf");
        assertThat(PreventionTypeAliases.current("Pneumovax")).isEqualTo("Pneu-P-23");
        assertThat(PreventionTypeAliases.current("MMRV")).isEqualTo("MMR-Var");
        assertThat(PreventionTypeAliases.current("Inf")).isEqualTo("Inf");
        assertThat(PreventionTypeAliases.current("MAM")).isEqualTo("MAM");
        assertThat(PreventionTypeAliases.current("not a type")).isEqualTo("not a type");
        assertThat(PreventionTypeAliases.current(null)).isNull();
    }

    @Test
    @DisplayName("should compare codes exactly, because DTaP and the retired dTap are different vaccines")
    void shouldCompareExactly_forCodesThatDifferOnlyInCase() {
        assertThat(PreventionTypeAliases.current("dTap")).isEqualTo("Tdap");
        assertThat(PreventionTypeAliases.current("DTaP")).isEqualTo("DTaP");
        assertThat(PreventionTypeAliases.current("flu")).isEqualTo("flu");
        assertThat(PreventionTypeAliases.storedNames("DTaP")).containsExactly("DTaP");
    }

    @Test
    @DisplayName("should list the current code first, then the codes it replaced")
    void shouldListEveryStoredName_forRetiredAndCurrentCodes() {
        assertThat(PreventionTypeAliases.storedNames("Flu")).containsExactly("Inf", "Flu");
        assertThat(PreventionTypeAliases.storedNames("Inf")).containsExactly("Inf", "Flu");
        assertThat(PreventionTypeAliases.storedNames("Tdap")).containsExactly("Tdap", "dTap");
        assertThat(PreventionTypeAliases.storedNames("MAM")).containsExactly("MAM");
        for (Map.Entry<String, String> retired : PreventionTypeAliases.retiredToCurrent().entrySet()) {
            assertThat(PreventionTypeAliases.storedNames(retired.getKey()))
                    .startsWith(retired.getValue())
                    .contains(retired.getKey())
                    .isEqualTo(PreventionTypeAliases.storedNames(retired.getValue()));
        }
    }

    @Test
    @DisplayName("should answer no stored name for a missing type instead of failing")
    void shouldListNoStoredName_forNullType() {
        // No record is stored under a null type. The record lookup hands any type it is given to
        // this list, and used to get an empty answer for null from the database.
        assertThat(PreventionTypeAliases.storedNames(null)).isEmpty();
        assertThat(PreventionTypeAliases.current(null)).isNull();
    }

    /** The {@code name} of every prevention type in {@code PreventionItems.xml}. */
    private static Set<String> definedTypes() throws Exception {
        Set<String> names = new TreeSet<>(attributeValues(PREVENTION_ITEMS, "item", "name"));
        assertThat(names).contains("Inf", "Pneu-P-23", "MMR-Var", "MAM");
        return names;
    }

    private static List<String> attributeValues(Path file, String element, String attribute) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        List<String> values = new ArrayList<>();
        try (var in = Files.newInputStream(file)) {
            NodeList elements = factory.newDocumentBuilder().parse(in).getElementsByTagName(element);
            for (int i = 0; i < elements.getLength(); i++) {
                Element found = (Element) elements.item(i);
                if (found.hasAttribute(attribute)) {
                    values.add(found.getAttribute(attribute));
                }
            }
        } catch (IOException | org.xml.sax.SAXException unreadable) {
            throw new IllegalStateException("Could not read " + file, unreadable);
        }
        return values;
    }
}
