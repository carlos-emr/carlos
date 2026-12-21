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
package io.github.carlos_emr.carlos.prescript.sig;

import io.github.carlos_emr.carlos.prescript.util.SigOutputFormat;
import io.github.carlos_emr.carlos.prescript.util.SigPinnedInputs;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Architecture rules of the {@code prescript.sig} package that no single behaviour test can see:
 * regular-expression types stay inside the class that owns the expression, every {@link ParsedSig}
 * is built through its builder, the package depends on the JDK alone, each component holds only
 * the components it is allowed, and each word list is declared once.
 *
 * <p>Sources are read from the project tree the way {@code PatientLetterArchitectureUnitTest} reads
 * them; classes are found by reflection from the same file list.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("prescript.sig architecture rules")
class SigArchitectureUnitTest {

    private static final Pattern EYE_SPELLING =
            Pattern.compile("o\\.?[su]\\.?", Pattern.CASE_INSENSITIVE);

    private static final Path PROJECT_ROOT = Path.of(System.getProperty("basedir", "."));
    private static final Path SIG_PACKAGE = PROJECT_ROOT.resolve(
            "src/main/java/io/github/carlos_emr/carlos/prescript/sig");
    private static final String PACKAGE_NAME = "io.github.carlos_emr.carlos.prescript.sig";
    private static final List<String> REGEX_TYPES = List.of(
            "java.util.regex.Pattern", "java.util.regex.Matcher", "java.util.regex.MatchResult");
    private static final Pattern IMPORT = Pattern.compile("(?m)^import\\s++(?:static\\s++)?([\\w.]++)");
    /** The segmentation questions a document answers once: a call of any of them, by name. */
    private static final Pattern SEGMENTATION_CALL = Pattern.compile("\\b(administrationText|splitTaperSteps"
            + "|isTaperEndMarker|laterDoseSentenceBreak|dosingClause|splitClauses|clauseSpans|firstSentenceBreak"
            + "|dispensedCourseStart)\\s*+\\(");
    /** A call that lexes a text: the lexer itself, or a method that lexes for its caller, by name. */
    private static final Pattern LEXING_CALL =
            Pattern.compile("\\b(tokenize|lexed|clauseTokens|withoutClosingStop)\\s*+\\(");
    /** The one sentence-boundary rule's own names. */
    private static final Pattern SENTENCE_RULE_NAME = Pattern.compile("\\b(SENTENCE_PUNCTUATION|isAbbreviationDot)\\b");
    /** A method, constructor or nested record declared one level inside a top-level class, by name. */
    private static final Pattern MEMBER_DECLARATION = Pattern.compile(
            "(?m)^    (?:(?:public|private|protected|static|final)\\s++)*+(?:<[^>]++>\\s++)?"
                    + "(?:[\\w.<>\\[\\]?]++(?:,\\s*+[\\w.<>\\[\\]?]++)*+\\s++)?(\\w++)\\s*+\\(");

    private static List<Path> packageSources() throws IOException {
        try (Stream<Path> list = Files.list(SIG_PACKAGE)) {
            return list.filter(file -> file.getFileName().toString().endsWith(".java")).sorted().toList();
        }
    }

    private static List<Class<?>> packageClasses() throws IOException, ClassNotFoundException {
        List<Class<?>> classes = new ArrayList<>();
        for (Path file : packageSources()) {
            String name = file.getFileName().toString().replace(".java", "");
            if (!"package-info".equals(name)) {
                addWithNested(Class.forName(PACKAGE_NAME + "." + name), classes);
            }
        }
        return classes;
    }

    private static void addWithNested(Class<?> type, List<Class<?>> classes) {
        classes.add(type);
        for (Class<?> nested : type.getDeclaredClasses()) {
            addWithNested(nested, classes);
        }
    }

    private static boolean namesRegexType(Type type) {
        String name = type.getTypeName();
        return REGEX_TYPES.stream().anyMatch(name::contains);
    }

    private static void collectRegexSignatures(Executable member, String label, List<String> found) {
        if (Modifier.isPrivate(member.getModifiers()) || member.isSynthetic()) {
            return;
        }
        for (Type parameter : member.getGenericParameterTypes()) {
            if (namesRegexType(parameter)) {
                found.add(label + " takes " + parameter.getTypeName());
            }
        }
        if (member instanceof Method method && namesRegexType(method.getGenericReturnType())) {
            found.add(label + " returns " + method.getGenericReturnType().getTypeName());
        }
    }

    @Test
    void shouldKeepRegexTypesInsideEachClass_forEveryNonPrivateMember() throws Exception {
        List<String> found = new ArrayList<>();
        for (Class<?> type : packageClasses()) {
            for (Method method : type.getDeclaredMethods()) {
                collectRegexSignatures(method, type.getSimpleName() + "." + method.getName(), found);
            }
            for (Constructor<?> constructor : type.getDeclaredConstructors()) {
                collectRegexSignatures(constructor, type.getSimpleName() + ".<init>", found);
            }
            if (type.isRecord()) {
                for (RecordComponent component : type.getRecordComponents()) {
                    if (namesRegexType(component.getGenericType())) {
                        found.add(type.getSimpleName() + "." + component.getName() + " component");
                    }
                }
            }
        }

        assertThat(found).as("non-private members carrying regex types").isEmpty();
    }

    /**
     * The save blocker and the suggestion multiplier are fields of the one parse
     * ({@link ParsedSig#saveBlocker()}, {@link ParsedSig#suggestionSites()}); a second entry point
     * that derives either again from the text could disagree with the parse.
     */
    @Test
    void shouldAnswerEveryFacadeQuestionFromParse_forSigParser() {
        List<String> found = new ArrayList<>();
        for (Method method : SigParser.class.getDeclaredMethods()) {
            if (method.getName().equals("eyeDirectionClarification")
                    || method.getName().equals("quantitySuggestionSites")) {
                found.add(method.getName());
            }
        }

        assertThat(found).as("SigParser methods answering a facade question outside parse").isEmpty();
    }

    @Test
    void shouldBuildResultsThroughTheBuilder_forEverySource() throws IOException {
        List<String> found = new ArrayList<>();
        for (Path file : packageSources()) {
            if (file.getFileName().toString().equals("ParsedSig.java")) {
                continue;
            }
            String source = Files.readString(file, StandardCharsets.UTF_8);
            if (source.contains("new ParsedSig(")) {
                found.add(file.getFileName().toString());
            }
        }

        assertThat(found).as("sources constructing ParsedSig directly").isEmpty();
    }

    @Test
    void shouldImportOnlyTheJdk_forEveryPackageSource() throws IOException {
        List<String> found = new ArrayList<>();
        for (Path file : packageSources()) {
            Matcher imported = IMPORT.matcher(Files.readString(file, StandardCharsets.UTF_8));
            while (imported.find()) {
                String name = imported.group(1);
                if (!name.startsWith("java.") && !name.startsWith(PACKAGE_NAME + ".")) {
                    found.add(file.getFileName() + " imports " + name);
                }
            }
        }

        assertThat(packageSources()).isNotEmpty();
        assertThat(found).as("imports outside the JDK and the package").isEmpty();
    }

    /**
     * The segmentation questions {@code SigParser} asks, by the method that asks them. Where the
     * administration text, the taper steps, a step's dosing clause, its end marker, its first
     * sentence break and the clauses of the directions are derived is decided once per document,
     * in {@code document} and the step readings it calls ({@code SigDocument}), and the clause spans
     * the directions are lexed by in {@code clauseTokens}, which the document uses. The other entries
     * are the questions a parse still asks of a text no document holds: a taper step with its
     * blanks set aside or with an inherited route ({@code inheritTaperContext}, {@code readTaper},
     * {@code eyeSitesOf}), and the dosing clause after the frequency a parse read
     * ({@code parseSingleStep}), and the sentences of that clause after the first, which the residual
     * number check walks once to set aside a note sentence no parser read from ({@code unreadNumbers}),
     * and, once a number is left over, where the administration text set a dispensing schedule aside,
     * whose course belongs to the supply note ({@code dispensedCourse}).
     * A new caller, in any class or any method, fails here until it is reviewed and listed.
     */
    private static final Map<String, Set<String>> SIG_PARSER_SEGMENTATION = Map.of(
            "document", Set.of("administrationText", "splitTaperSteps", "dosingClause", "splitClauses"),
            "step", Set.of("dosingClause", "isTaperEndMarker", "laterDoseSentenceBreak"),
            "firstSegmentDosing", Set.of("splitTaperSteps", "dosingClause"),
            "eyeSitesOf", Set.of("administrationText"),
            "inheritTaperContext", Set.of("dosingClause"),
            "readTaper", Set.of("dosingClause"),
            "parseSingleStep", Set.of("dosingClause"),
            "unreadNumbers", Set.of("firstSentenceBreak"),
            "dispensedCourse", Set.of("dispensedCourseStart"),
            "clauseTokens", Set.of("clauseSpans"));

    /**
     * Comments and string literals are blanked first, so a Javadoc link that names a method is not a call.
     */
    @Test
    void shouldSegmentOncePerDocument_inSigParserOnly() throws IOException {
        List<String> found = new ArrayList<>();
        Map<String, Set<String>> calledBySigParser = new TreeMap<>();
        for (Path file : packageSources()) {
            String name = file.getFileName().toString();
            if (name.equals("SigClauseSplitter.java")) {
                continue;
            }
            String code = codeOnly(Files.readString(file, StandardCharsets.UTF_8));
            Matcher call = SEGMENTATION_CALL.matcher(code);
            while (call.find()) {
                if (name.equals("SigParser.java")) {
                    calledBySigParser.computeIfAbsent(enclosingMember(code, call.start()), key -> new TreeSet<>())
                            .add(call.group(1));
                } else {
                    found.add(name + " calls " + call.group(1));
                }
            }
        }

        assertThat(found).as("segmentation calls outside SigParser and SigClauseSplitter").isEmpty();
        assertThat(calledBySigParser).as("segmentation calls in SigParser.java, by method")
                .isEqualTo(SIG_PARSER_SEGMENTATION);
    }

    /**
     * Every place a text is lexed, as {@code file#method calls callee}, with how many times, and the
     * text it lexes and why the tokens a document already holds cannot serve it. A new lexing call
     * anywhere in the package, or another call at a pinned place, fails here until it is reviewed
     * and listed.
     */
    private static final Map<String, String> LEXING_SITES = Map.ofEntries(
            Map.entry("SigParser.java#document calls lexed x3", "the administration text with fractions as"
                    + " numbers (the document's tokens), then, in the clause context, the text as written and the"
                    + " single-step reading's text: other texts than the first, each lexed once per document"),
            Map.entry("SigParser.java#document calls clauseTokens x1", "the directions with their notes, clause"
                    + " by clause: the first pass never read the notes, and a clause is read alone"),
            Map.entry("SigParser.java#lexed calls tokenize x1", "a text a document asks for, once per text and"
                    + " context"),
            Map.entry("SigParser.java#clauseTokens calls tokenize x1", "each clause span alone: the blank-form"
                    + " site rule reads its whole input, so a pass over all clauses would let one decide another"),
            Map.entry("SigParser.java#eyeSitesOf calls tokenize x1", "a taper step text with an inherited route"
                    + " that this parse composed; no document holds it"),
            Map.entry("SigLexer.java#tokenize calls tokenize x1", "the one-argument overload, which hands its"
                    + " input to the two-argument one with no context"),
            Map.entry("SigLexer.java#withoutClosingStop calls tokenize x1", "a dotted spelling without the full"
                    + " stop that ends its clause (TOP. before a new sentence), as the clause alone reads it"),
            Map.entry("SigClauseSplitter.java#tokensIn calls withoutClosingStop x1", "a token of the document"
                    + " whose closing full stop ends the clause or sentence that holds it"));

    /**
     * Lexing happens only at the pinned places, each with the number of calls listed. Comments,
     * string literals and the names in method declarations are not calls.
     */
    @Test
    void shouldLexOnlyAtThePinnedSites_forEveryPackageSource() throws IOException {
        Map<String, Integer> calls = new TreeMap<>();
        for (Path file : packageSources()) {
            String name = file.getFileName().toString();
            String code = codeOnly(Files.readString(file, StandardCharsets.UTF_8));
            Set<Integer> declared = new TreeSet<>();
            Matcher declaration = MEMBER_DECLARATION.matcher(code);
            while (declaration.find()) {
                declared.add(declaration.start(1));
            }
            Matcher call = LEXING_CALL.matcher(code);
            while (call.find()) {
                if (!declared.contains(call.start(1))) {
                    calls.merge(name + "#" + enclosingMember(code, call.start()) + " calls " + call.group(1),
                            1, Integer::sum);
                }
            }
        }
        Map<String, Integer> pinned = new TreeMap<>();
        for (String site : LEXING_SITES.keySet()) {
            int times = site.lastIndexOf(" x");
            pinned.put(site.substring(0, times), Integer.parseInt(site.substring(times + 2)));
        }

        assertThat(calls).as("lexing calls in the package, by file, method and callee").isEqualTo(pinned);
    }

    /** Where a sentence ends is one rule, whose names only {@code SigClauseSplitter} holds. */
    @Test
    void shouldNameTheSentenceRule_inSigClauseSplitterOnly() throws IOException {
        List<String> found = new ArrayList<>();
        for (Path file : packageSources()) {
            String name = file.getFileName().toString();
            Matcher rule = SENTENCE_RULE_NAME.matcher(codeOnly(Files.readString(file, StandardCharsets.UTF_8)));
            while (rule.find()) {
                if (!name.equals("SigClauseSplitter.java")) {
                    found.add(name + " names " + rule.group(1));
                }
            }
        }

        assertThat(found).as("sentence-rule names outside SigClauseSplitter").isEmpty();
    }

    /** The name of the member of {@code code} declared last before {@code offset}. */
    private static String enclosingMember(String code, int offset) {
        Matcher declaration = MEMBER_DECLARATION.matcher(code).region(0, offset);
        String name = "";
        while (declaration.find()) {
            name = declaration.group(1);
        }
        return name;
    }

    @Test
    void shouldFindTheEnclosingMember_forTheSourceScan() {
        String code = "class A {\n    private static final Pattern P = Pattern.compile(\"x\");\n"
                + "    private List<SigStep> step(int index, Map<String, List<SigToken>> words) {\n        f(1);\n    }\n"
                + "    public static int other() {\n        g(2);\n    }\n}\n";

        assertThat(enclosingMember(code, code.indexOf("f(1)"))).isEqualTo("step");
        assertThat(enclosingMember(code, code.indexOf("g(2)"))).isEqualTo("other");
    }

    /**
     * The components, each one concept, and the components each may hold. {@code SigParser}
     * orchestrates a parse and may hold any component; a component missing here holds none. A
     * component that needs a boundary, a clause or a step and may not hold the clause splitter
     * receives it as an argument.
     */
    private static final Map<String, Set<String>> ALLOWED_COLLABORATORS = Map.ofEntries(
            Map.entry("ScheduleParser", Set.of("DoseConditionParser", "RouteResolver", "EyeSiteResolver")),
            Map.entry("EyeSiteResolver", Set.of("RouteResolver")),
            Map.entry("SigClauseSplitter", Set.of("DoseConditionParser", "DailyLimitParser")));
    private static final Set<String> COMPONENTS = Set.of(
            "SigParser", "SigLexer", "SigClauseSplitter", "ScheduleParser", "DoseParser", "RouteResolver",
            "EyeSiteResolver", "DoseConditionParser", "DailyLimitParser", "DispenseCountParser", "DispenseCalculator",
            "ResidualNumberValidator");
    /** Words that only a word list holds: a route code, a frequency code, a dose unit and a number word. */
    private static final Set<String> LISTED_WORDS = Set.of("po", "bid", "tab", "one");

    /** The package's components: the classes with a shared stateless {@code DEFAULT} instance of their own type. */
    private static List<Class<?>> components() throws IOException, ClassNotFoundException {
        List<Class<?>> found = new ArrayList<>();
        for (Class<?> type : packageClasses()) {
            for (Field field : type.getDeclaredFields()) {
                if (field.getName().equals("DEFAULT") && Modifier.isStatic(field.getModifiers())
                        && field.getType() == type) {
                    found.add(type);
                }
            }
        }
        return found;
    }

    /** Returns the package types {@code type} names, its type arguments and array components included. */
    private static Set<String> packageTypesOf(Type type) {
        Set<String> names = new LinkedHashSet<>();
        if (type instanceof Class<?> raw) {
            Class<?> element = raw;
            while (element.isArray()) {
                element = element.getComponentType();
            }
            if (element.getPackageName().equals(PACKAGE_NAME)) {
                names.add(element.getSimpleName());
            }
        } else if (type instanceof ParameterizedType parameterized) {
            names.addAll(packageTypesOf(parameterized.getRawType()));
            for (Type argument : parameterized.getActualTypeArguments()) {
                names.addAll(packageTypesOf(argument));
            }
        } else if (type instanceof GenericArrayType array) {
            names.addAll(packageTypesOf(array.getGenericComponentType()));
        }
        return names;
    }

    @Test
    void shouldHoldOnlyAllowedCollaborators_forEveryParserClass() throws Exception {
        List<Class<?>> components = components();
        List<String> found = new ArrayList<>();
        for (Class<?> component : components) {
            String name = component.getSimpleName();
            if (name.equals("SigParser")) {
                continue;
            }
            Set<String> allowed = ALLOWED_COLLABORATORS.getOrDefault(name, Set.of());
            for (Field field : component.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                    continue;
                }
                for (String held : packageTypesOf(field.getGenericType())) {
                    if (!allowed.contains(held)) {
                        found.add(name + "." + field.getName() + " holds " + held);
                    }
                }
            }
        }

        assertThat(found).as("component fields holding a component the table does not allow").isEmpty();
        assertThat(components).extracting(Class::getSimpleName).containsExactlyInAnyOrderElementsOf(COMPONENTS);
    }

    @Test
    void shouldDeclareEachWordListOnce_inSigVocabulary() throws Exception {
        List<String> found = new ArrayList<>();
        List<String> vocabulary = new ArrayList<>();
        for (Class<?> type : packageClasses()) {
            for (Field field : type.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                    continue;
                }
                field.setAccessible(true);
                Object value = field.get(null);
                List<Object> words = new ArrayList<>();
                if (value instanceof Set<?> set) {
                    words.addAll(set);
                } else if (value instanceof Map<?, ?> map) {
                    words.addAll(map.keySet());
                    words.addAll(map.values());
                } else {
                    continue;
                }
                if (words.stream().anyMatch(LISTED_WORDS::contains)) {
                    (type == SigVocabulary.class ? vocabulary : found).add(type.getSimpleName() + "." + field.getName());
                }
            }
        }

        assertThat(vocabulary).as("word lists in SigVocabulary").isNotEmpty();
        assertThat(found).as("word lists declared outside SigVocabulary").isEmpty();
    }

    @Test
    void shouldKeepArithmeticFreeOfTextScanning_inDispenseCalculator() throws IOException {
        String code = codeOnly(Files.readString(SIG_PACKAGE.resolve("DispenseCalculator.java"), StandardCharsets.UTF_8));

        assertThat(code).doesNotContain("Matcher", "Pattern", ".matcher(");
    }

    /**
     * A pattern two classes need is a shared fragment of {@link SigVocabulary}; any other pattern is
     * private to the class that owns it and is reached through a method that returns a typed answer.
     */
    @Test
    void shouldKeepPatternFieldsPrivate_outsideSigVocabulary() throws Exception {
        List<String> found = new ArrayList<>();
        for (Class<?> type : packageClasses()) {
            if (type == SigVocabulary.class) {
                continue;
            }
            for (Field field : type.getDeclaredFields()) {
                if (!field.isSynthetic() && !Modifier.isPrivate(field.getModifiers())
                        && namesRegexType(field.getGenericType())) {
                    found.add(type.getSimpleName() + "." + field.getName());
                }
            }
        }

        assertThat(found).as("non-private Pattern fields outside SigVocabulary").isEmpty();
    }

    /**
     * Whether {@code ou}, {@code os}, {@code o.u.} or {@code o.s.} is an eye site, the French "or"
     * or a plain word is decided once, by {@link SigLexer}; no other class keeps a second answer,
     * and the route codes the route patterns match leave the two eye sites to the lexer's tokens.
     */
    @Test
    void shouldDecideEyeAbbreviations_inSigLexerOnly() throws IOException {
        List<String> found = new ArrayList<>();
        for (Path file : packageSources()) {
            String source = Files.readString(file, StandardCharsets.UTF_8);
            for (String retired : List.of("frenchAlternativesAsOr", "resolveNumericAlternatives",
                    "hasEyeAbbreviation", "hasCapitalEyeAbbreviation", "OU_BEFORE_AMOUNT", "ADMINISTRATION_COUNT_AHEAD")) {
                if (source.contains(retired)) {
                    found.add(file.getFileName() + " names " + retired);
                }
            }
        }
        List<String> routeCodes = List.of(SigVocabulary.ROUTE_CODE_ALTERNATIVES.replace("\\.", "").split("\\|"));

        assertThat(found).as("second answers to what ou and os are").isEmpty();
        assertThat(routeCodes).as("route codes the route patterns match").doesNotContain("OS", "OU");
    }

    /**
     * In an eye context every {@code ou}, {@code os}, {@code o.u.} and {@code o.s.} is an eye site or
     * the French "or": the eye patterns and the lexer then give one answer. A plain word with one of
     * these spellings exists only where no eye rule runs (#7327).
     */
    @Test
    void shouldReadEveryEyeAbbreviation_asASiteOrOrInAnEyeContext() {
        List<SigOutputFormat.Case> cases = new ArrayList<>(SigPinnedInputs.all());
        cases.add(new SigOutputFormat.Case("1 OS BID x 7 days ou as directed", "", "", "", "", "", "", false));
        cases.add(new SigOutputFormat.Case("1 1/2 ou BID, OS only", "", "", "", "", "", "", false));
        List<String> found = new ArrayList<>();
        for (SigOutputFormat.Case c : cases) {
            ProductContext product = new ProductContext(c.form(), c.dosage(), c.unit(), c.unitName(), c.quantity(),
                    c.route(), c.customNote());
            SigDocument doc = SigParser.DEFAULT.documentOf(c.sig(), product);
            if (!doc.eyeContext()) {
                continue;
            }
            for (SigToken token : doc.tokens()) {
                if (token.kind() == SigToken.Kind.WORD && EYE_SPELLING.matcher(token.text()).matches()) {
                    found.add(c.sig() + " (" + c.form() + "): " + token.text());
                }
            }
        }

        assertThat(found).as("plain words spelled as an eye site in an eye context").isEmpty();
    }

    @Test
    void shouldBlankCommentsAndStrings_forTheSourceScan() {
        String source = "/** {@link #dosingClause(String)} */ int a = f(\"dosingClause(\", '\\'');"
                + " // splitTaperSteps(x)\n /* isTaperEndMarker( */ g.hasLaterSentenceDose(d);";

        String code = codeOnly(source);

        assertThat(code).doesNotContain("dosingClause", "splitTaperSteps", "isTaperEndMarker")
                .contains("g.hasLaterSentenceDose(d);").hasSameSizeAs(source);
    }

    /**
     * Returns {@code source} with every comment, string literal and character literal replaced by
     * spaces (line breaks kept), so only code is left to scan.
     */
    private static String codeOnly(String source) {
        StringBuilder code = new StringBuilder(source);
        int i = 0;
        while (i < source.length()) {
            char c = source.charAt(i);
            int end;
            if (source.startsWith("//", i)) {
                end = source.indexOf('\n', i);
                end = end < 0 ? source.length() : end;
            } else if (source.startsWith("/*", i)) {
                end = source.indexOf("*/", i + 2);
                end = end < 0 ? source.length() : end + 2;
            } else if (c == '"' || c == '\'') {
                end = i + 1;
                while (end < source.length() && source.charAt(end) != c) {
                    end += source.charAt(end) == '\\' ? 2 : 1;
                }
                end = Math.min(end + 1, source.length());
            } else {
                i++;
                continue;
            }
            for (int j = i; j < end; j++) {
                if (code.charAt(j) != '\n') {
                    code.setCharAt(j, ' ');
                }
            }
            i = end;
        }
        return code.toString();
    }
}
