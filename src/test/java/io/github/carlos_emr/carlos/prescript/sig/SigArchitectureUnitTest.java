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
import java.util.Arrays;
import java.util.Deque;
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
            "UnitCount ProductForm ProductStrength ProductNames CombinedStrengths WrittenStrengths",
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

    /** The phrase and its kinds know each other: a sealed type names its records, and they implement it. */
    private static final Set<String> PHRASES = Set.of("SigPhrase", "Dose", "Schedule", "Course", "Site");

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

    /** Removes comments, and what stands between quotation marks, from Java source. */
    static String codeOf(String source) {
        StringBuilder code = new StringBuilder(source.length());
        int i = 0;
        while (i < source.length()) {
            char c = source.charAt(i);
            if (source.startsWith("//", i)) {
                i = source.indexOf('\n', i);
            } else if (source.startsWith("/*", i)) {
                i = source.indexOf("*/", i) + 2;
            } else if (c == '"' || c == '\'') {
                int end = i + 1;
                while (source.charAt(end) != c) {
                    end += source.charAt(end) == '\\' ? 2 : 1;
                }
                code.append(c).append(c);
                i = end + 1;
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

    @Test
    void shouldRemoveCommentsAndTexts_beforeTheSourcesAreSearched() {
        assertThat(codeOf("a // b\n/* c */ d(\"e \\\" f\", 'g', '\\'') h")).isEqualTo("a \n d(\"\", '', '') h");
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
        List<String> found = new ArrayList<>();
        for (String name : CODE.keySet()) {
            Set<String> reached = new TreeSet<>();
            Deque<String> open = new ArrayDeque<>(usedBy(name));
            while (!open.isEmpty()) {
                String next = open.pop();
                if (reached.add(next)) {
                    open.addAll(usedBy(next));
                }
            }
            if (reached.contains(name) && !PHRASES.contains(name)) {
                found.add(name);
            }
        }

        assertThat(found).isEmpty();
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
    void shouldHoldNoStaticFieldThatChanges_inAnyClass() throws ClassNotFoundException {
        List<String> found = new ArrayList<>();
        for (String name : CODE.keySet()) {
            Class<?> type = Class.forName(SigParser.class.getPackageName() + "." + name);
            Stream.concat(Stream.of(type), Arrays.stream(type.getDeclaredClasses()))
                    .flatMap(each -> Arrays.stream(each.getDeclaredFields()))
                    .filter(field -> !field.isSynthetic() && Modifier.isStatic(field.getModifiers()))
                    .filter(field -> !Modifier.isFinal(field.getModifiers()))
                    .map(Field::toString).forEach(found::add);
        }

        assertThat(found).isEmpty();
    }
}
