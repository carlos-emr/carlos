/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Holds the design rules that the package description of {@code prescript.sig} lists.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Architecture of the directions parser")
class SigArchitectureUnitTest {

    private static final Path MAIN = Path.of("src/main");
    private static final Path PACKAGE = MAIN.resolve("java/io/github/carlos_emr/carlos/prescript/sig");

    /** The layers from the lowest to the highest. A class uses the classes of its own layer and of those before it. */
    private static final List<List<String>> LAYERS = Stream.of(
            // values
            "ExactAmount Spelling SigToken SigTokens DoseUnit DayMoment Timetable Course Site Dose ScheduleCodes "
                    + "Schedule ScheduleCombiner SigPhrase PhraseMatch SigDoubt SigClarification NoQuantityReason "
                    + "ParsedSig SigText ProductContext",
            // words
            "SigVocabulary ComplaintWords FrenchWords WrittenNumbers SigLexer MisspeltWords",
            // product
            "UnitCount ProductForm ProductStrength ProductCatalogue ProductNames CombinedStrengths WrittenStrengths",
            // readers
            "AmountParser DoseParser DoseSumParser DayTimeParser CourseParser EventLengthParser EventDoseParser "
                    + "CycleParser ScheduleParser SiteParser SupplyParser HoldClauseDetector ConditionParser "
                    + "AsideAmountParser NoteTimingParser NoteParser NumberedWeekParser AlternatingDoseParser",
            // rules
            "SigReaders PhraseBuffer ScanState SigPhraseScan SeparatorRules PharmacyRules RemarkRules DoseRules "
                    + "ScheduleRules CourseRules PlaceRules EventRules RepeatRules ChangeRules OccasionRules "
                    + "NoteRules BesideDoseRules MixtureRules LeftoverRules PassedText PhraseBorders "
                    + "PhraseRuleTable SigPhraseParser",
            // reading
            "SigReading StepDraft ImpliedPartResolver RepeatedDoseResolver ComposerCursor ComposerState "
                    + "DoseMerger ScheduleMerger CourseStepFinalizer SigStepComposer",
            // answer
            "CombinationDoseResolver ProductDoseResolver MaximumDoseValidator CourseCalculator QuestionResolver "
                    + "RouteResolver SigAnswerComposer DispenseCountParser SigParser SigDispense")
            .map(names -> List.of(names.split(" "))).toList();

    /**
     * Sealed-interface wrapper records inside {@link SigPhrase} reference {@link Course} and {@link Site}, which
     * implement {@link SigPhrase}. Only those two directed edges are exempt from cycle detection; every other cycle
     * (including between {@code Dose}, {@code Schedule}, {@code Course}, and {@code Site}) fails.
     */
    private static final Map<String, Set<String>> ALLOWED_SEALED_EDGES = Map.of(
            "SigPhrase", Set.of("Course", "Site"));

    /** Matches inline fully-qualified class names such as {@code org.apache.commons.lang3.StringUtils}. */
    private static final Pattern INLINE_FQN = Pattern.compile(
            "(?<![.\\w])([a-z][a-z0-9_]*(?:\\.[a-z][a-z0-9_]*)+\\.[A-Z][A-Za-z0-9_]*)");

    private static final Pattern PACKAGE_OR_IMPORT = Pattern.compile("^\\s*(?:package|import)\\s+[^;]+;",
            Pattern.MULTILINE);

    /** What the rest of CARLOS may use. */
    private static final Set<String> PUBLIC_TYPES = Set.of("SigParser", "SigDispense", "ParsedSig", "ProductContext",
            "NoQuantityReason", "SigClarification", "ExactAmount", "DispenseCountParser");

    /** The code of each class, without comments and texts. */
    private static final Map<String, String> CODE = new TreeMap<>();

    @BeforeAll
    static void readSources() throws IOException {
        try (Stream<Path> files = Files.list(PACKAGE)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String name = file.getFileName().toString().replace(".java", "");
                if (!name.equals("package-info")) {
                    CODE.put(name, codeOf(Files.readString(file)));
                }
            }
        }
    }

    /** Removes comments, text blocks, and what stands between quotation marks from Java source safely at EOF. */
    static String codeOf(String source) {
        StringBuilder code = new StringBuilder(source.length());
        int i = 0;
        int len = source.length();
        while (i < len) {
            char c = source.charAt(i);
            if (source.startsWith("//", i)) {
                int nl = source.indexOf('\n', i + 2);
                if (nl < 0) {
                    break;
                }
                i = nl;
            } else if (source.startsWith("/*", i)) {
                int close = source.indexOf("*/", i + 2);
                if (close < 0) {
                    break;
                }
                i = close + 2;
            } else if (source.startsWith("\"\"\"", i)) {
                int end = i + 3;
                while (end < len && !source.startsWith("\"\"\"", end)) {
                    end += source.charAt(end) == '\\' ? 2 : 1;
                }
                code.append("\"\"");
                i = end < len ? end + 3 : len;
            } else if (c == '"' || c == '\'') {
                int end = i + 1;
                while (end < len && source.charAt(end) != c) {
                    end += source.charAt(end) == '\\' ? 2 : 1;
                }
                code.append(c).append(c);
                i = end < len ? end + 1 : len;
            } else {
                code.append(c);
                i++;
            }
        }
        return code.toString();
    }

    private static int layerOf(String name) {
        for (int layer = 0; layer < LAYERS.size(); layer++) {
            if (LAYERS.get(layer).contains(name)) {
                return layer;
            }
        }
        return -1;
    }

    /** The classes of the package that a class names, except where a sealed type lists its own kinds. */
    private static Set<String> usedBy(String name) {
        String code = CODE.get(name).replaceAll("permits [^{]*\\{", "{");
        Set<String> used = new TreeSet<>();
        Matcher word = Pattern.compile("\\b[A-Z]\\w*").matcher(code);
        while (word.find()) {
            if (CODE.containsKey(word.group()) && !word.group().equals(name)) {
                used.add(word.group());
            }
        }
        return used;
    }

    static List<String> findCycles(Map<String, Set<String>> graph, Map<String, Set<String>> allowedEdges) {
        List<String> found = new ArrayList<>();
        for (String name : graph.keySet()) {
            Set<String> reached = new TreeSet<>();
            Deque<String> open = new ArrayDeque<>(edgesOf(graph, allowedEdges, name));
            while (!open.isEmpty()) {
                String next = open.pop();
                if (reached.add(next)) {
                    open.addAll(edgesOf(graph, allowedEdges, next));
                }
            }
            if (reached.contains(name)) {
                found.add(name);
            }
        }
        return found;
    }

    private static Set<String> edgesOf(Map<String, Set<String>> graph, Map<String, Set<String>> allowedEdges,
            String node) {
        Set<String> raw = graph.getOrDefault(node, Set.of());
        Set<String> exempt = allowedEdges.getOrDefault(node, Set.of());
        if (exempt.isEmpty()) {
            return raw;
        }
        return raw.stream().filter(target -> !exempt.contains(target)).collect(Collectors.toSet());
    }

    static List<String> findDisallowedInlineFqns(String strippedCode, String ownPackage) {
        String body = PACKAGE_OR_IMPORT.matcher(strippedCode).replaceAll("");
        List<String> disallowed = new ArrayList<>();
        Matcher found = INLINE_FQN.matcher(body);
        while (found.find()) {
            String fqn = found.group(1);
            if (!fqn.startsWith("java.") && !fqn.startsWith(ownPackage + ".")) {
                disallowed.add(fqn);
            }
        }
        return disallowed;
    }

    static List<String> findMutableStaticOrEnumFields(Class<?> root) throws IllegalAccessException {
        List<String> violations = new ArrayList<>();
        Deque<Class<?>> queue = new ArrayDeque<>();
        queue.add(root);
        while (!queue.isEmpty()) {
            Class<?> type = queue.pop();
            for (Class<?> nested : type.getDeclaredClasses()) {
                queue.add(nested);
            }
            for (Field field : type.getDeclaredFields()) {
                if (field.isSynthetic()) {
                    continue;
                }
                int mods = field.getModifiers();
                if (Modifier.isStatic(mods)) {
                    if (!Modifier.isFinal(mods)) {
                        violations.add("non-final static: " + field);
                        continue;
                    }
                    if (field.getType().isArray() && !Modifier.isPrivate(mods)) {
                        violations.add("non-private static final array: " + field);
                    }
                    checkImmutableContainer(field, null, violations);
                } else if (type.isEnum()) {
                    if (!Modifier.isFinal(mods)) {
                        violations.add("non-final enum field: " + field);
                    }
                    if (field.getType().isArray() && !Modifier.isPrivate(mods)) {
                        violations.add("non-private enum array: " + field);
                    }
                    Object[] constants = type.getEnumConstants();
                    if (constants != null) {
                        for (Object constant : constants) {
                            checkImmutableContainer(field, constant, violations);
                        }
                    }
                }
            }
        }
        return violations;
    }

    private static void checkImmutableContainer(Field field, Object target, List<String> violations)
            throws IllegalAccessException {
        if (!Collection.class.isAssignableFrom(field.getType()) && !Map.class.isAssignableFrom(field.getType())) {
            return;
        }
        field.setAccessible(true);
        Object value = field.get(target);
        if (!isUnmodifiableContainer(value)) {
            violations.add("mutable container (" + value.getClass().getName() + "): " + field
                    + (target == null ? "" : " on " + target));
            return;
        }
        if (value instanceof Map<?, ?> map) {
            for (Object entryVal : map.values()) {
                if ((entryVal instanceof Collection<?> || entryVal instanceof Map<?, ?>)
                        && !isUnmodifiableContainer(entryVal)) {
                    violations.add("mutable nested container (" + entryVal.getClass().getName() + "): " + field);
                    break;
                }
            }
        }
    }

    private static boolean isUnmodifiableContainer(Object value) {
        if (value == null) {
            return true;
        }
        String className = value.getClass().getName();
        return className.startsWith("java.util.ImmutableCollections$")
                || className.startsWith("java.util.Collections$Unmodifiable")
                || className.startsWith("java.util.Collections$Empty")
                || className.startsWith("java.util.Collections$Singleton");
    }

    @Test
    void shouldRemoveCommentsAndTexts_beforeTheSourcesAreSearched() {
        assertThat(codeOf("a // b\n/* c */ d(\"e \\\" f\", 'g', '\\'') h")).isEqualTo("a \n d(\"\", '', '') h");
        assertThat(codeOf("a // trailing comment at EOF")).isEqualTo("a ");
        assertThat(codeOf("a /* unclosed block comment")).isEqualTo("a ");
        assertThat(codeOf("a /*/ still comment */ b")).isEqualTo("a  b");
        assertThat(codeOf("a \"\"\"text block /* not comment */ \"quoted\" \"\"\" b")).isEqualTo("a \"\" b");
        assertThat(codeOf("a \"\"\"\nline 1\n\"\"\" b")).isEqualTo("a \"\" b");
        assertThat(codeOf("a \"unterminated")).isEqualTo("a \"\"");
        assertThat(codeOf("a 'x")).isEqualTo("a ''");
    }

    @Test
    void shouldAssignEveryClass_toOneLayer() {
        assertThat(LAYERS.stream().flatMap(List::stream).toList())
                .as("a new class needs a place in the layers").containsExactlyInAnyOrderElementsOf(CODE.keySet());
    }

    @Test
    void shouldUseOnlyItsOwnLayerAndTheOnesBelow_forEveryClass() {
        List<String> found = new ArrayList<>();
        for (String name : CODE.keySet()) {
            usedBy(name).stream().filter(used -> layerOf(used) > layerOf(name))
                    .forEach(used -> found.add(name + " uses " + used));
        }

        assertThat(found).isEmpty();
    }

    @Test
    void shouldHaveNoCycle_betweenTheClasses() {
        Map<String, Set<String>> graph = new TreeMap<>();
        for (String name : CODE.keySet()) {
            graph.put(name, usedBy(name));
        }

        assertThat(findCycles(graph, ALLOWED_SEALED_EDGES)).isEmpty();
    }

    @Test
    void shouldDetectSyntheticCyclesAndDisallowedInlineFqns_inArchitectureSelfTests() {
        Map<String, Set<String>> syntheticCycle = Map.of(
                "SigPhrase", Set.of("Course", "Site"),
                "Course", Set.of("SigPhrase", "Site"),
                "Site", Set.of("SigPhrase", "Course"),
                "Dose", Set.of("Schedule"),
                "Schedule", Set.of("Dose"));
        assertThat(findCycles(syntheticCycle, ALLOWED_SEALED_EDGES))
                .containsExactlyInAnyOrder("Course", "Site", "Dose", "Schedule");

        String own = SigParser.class.getPackageName();
        String sample = "package " + own + ";\n"
                + "import java.util.List;\n"
                + "class Sample {\n"
                + "  Object a = java.util.List.of();\n"
                + "  Object b = org.apache.commons.lang3.StringUtils.EMPTY;\n"
                + "  Object c = io.github.carlos_emr.carlos.prescript.util.RxUtil.class;\n"
                + "}\n";
        assertThat(findDisallowedInlineFqns(codeOf(sample), own))
                .containsExactly(
                        "org.apache.commons.lang3.StringUtils",
                        "io.github.carlos_emr.carlos.prescript.util.RxUtil");
    }

    /** {@code split(" ")} takes a constant list of words apart; it is not used on directions. */
    @Test
    void shouldUseNoRegularExpression_inAnyClass() throws IOException {
        Pattern regular = Pattern.compile("java\\.util\\.regex|\\bPattern\\b|\\bMatcher\\b"
                + "|\\.(matches|replaceAll|replaceFirst|splitWithDelimiters)\\(");
        for (Map.Entry<String, String> source : CODE.entrySet()) {
            assertThat(regular.matcher(source.getValue()).find()).as(source.getKey()).isFalse();
            String written = Files.readString(PACKAGE.resolve(source.getKey() + ".java"));
            assertThat(written.replace(".split(\" \")", "")).as(source.getKey()).doesNotContain(".split(");
        }
    }

    @Test
    void shouldImportOnlyTheJdk_forEveryClass() {
        Pattern imported = Pattern.compile("^import (?:static )?([\\w.]+)", Pattern.MULTILINE);
        String own = SigParser.class.getPackageName();
        for (Map.Entry<String, String> source : CODE.entrySet()) {
            Matcher found = imported.matcher(source.getValue());
            while (found.find()) {
                assertThat(found.group(1)).as(source.getKey()).matches(name -> name.startsWith("java.")
                        || name.startsWith(own + "."), "is of the JDK or of this package");
            }
            assertThat(findDisallowedInlineFqns(source.getValue(), own))
                    .as("inline FQNs in " + source.getKey())
                    .isEmpty();
        }
    }

    @Test
    void shouldOfferOnlyTheListedTypes_toTheRestOfCarlos() throws ClassNotFoundException {
        for (String name : CODE.keySet()) {
            Class<?> type = Class.forName(SigParser.class.getPackageName() + "." + name);
            assertThat(Modifier.isPublic(type.getModifiers())).as(name).isEqualTo(PUBLIC_TYPES.contains(name));
        }
    }

    /** One place parses and calculates dispensing, so the card, save and services cannot diverge. */
    @Test
    void shouldBeCalledByRxUtilOnly_forParsingDirections() throws IOException {
        Pattern call = Pattern.compile("\\b(?:SigParser|SigDispense|DispenseCountParser)\\b");
        try (Stream<Path> files = Files.walk(MAIN)) {
            Set<String> callers = files.filter(path -> path.toString().matches(".*\\.(java|jspf?|tag)"))
                    .filter(path -> !path.startsWith(PACKAGE)).filter(path -> call.matcher(read(path)).find())
                    .map(path -> path.getFileName().toString()).collect(Collectors.toSet());

            assertThat(callers).containsExactly("RxUtil.java");
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.ISO_8859_1);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Requests are served at the same time by one copy of each class. */
    @Test
    void shouldHoldNoStaticFieldThatChanges_inAnyClass() throws ClassNotFoundException, IllegalAccessException {
        List<String> found = new ArrayList<>();
        for (String name : CODE.keySet()) {
            Class<?> type = Class.forName(SigParser.class.getPackageName() + "." + name);
            found.addAll(findMutableStaticOrEnumFields(type));
        }

        assertThat(found).isEmpty();
    }

    @SuppressWarnings("unused")
    private static final class SyntheticMutableFixture {
        static final Map<String, String> MUTABLE_MAP = new HashMap<>();
        static final String[] EXPOSED_ARRAY = {"a"};
        static int NON_FINAL = 1;

        enum BadEnum {
            ONE(new HashSet<>());
            final Set<String> mutable;

            BadEnum(Set<String> mutable) {
                this.mutable = mutable;
            }
        }
    }

    @Test
    void shouldRejectMutableStaticContainersEnumsAndExposedArrays_inSelfTest() throws IllegalAccessException {
        List<String> violations = findMutableStaticOrEnumFields(SyntheticMutableFixture.class);
        assertThat(violations).anySatisfy(v -> assertThat(v).contains("MUTABLE_MAP"));
        assertThat(violations).anySatisfy(v -> assertThat(v).contains("EXPOSED_ARRAY"));
        assertThat(violations).anySatisfy(v -> assertThat(v).contains("NON_FINAL"));
        assertThat(violations).anySatisfy(v -> assertThat(v).contains("BadEnum").contains("mutable"));
    }
}
