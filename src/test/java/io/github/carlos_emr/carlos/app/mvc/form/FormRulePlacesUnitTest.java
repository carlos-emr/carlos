/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import org.hibernate.validator.constraints.Range;
import org.hibernate.validator.constraints.ScriptAssert;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.commn.model.Icd9;

/** The shapes that a form object can have and the places of its rules. Everything else stops the start. */
@DisplayName("Shapes of form objects and places of their rules")
@Tag("unit")
class FormRulePlacesUnitTest {

    private static final String SHAPES = ", but a form has only text, numbers, booleans, enums, dates and uploaded files,"
            + " alone, in an array or in a List, and other classes made for a form, with rules, as @Valid Row or"
            + " List<@Valid Row>; a method that is no getter can give anything else";
    private static final String PLACES = " is in the wrong place: a rule is on a field, a rule between fields on a boolean"
            + " isX(), and @Valid on a field or on a getX() of the form itself; no field is called x then";

    // What is right.

    enum Colour { RED }

    /** A part of a form. */
    public record Row(@NotBlank String code) {
        // Only what it declares is looked at.
    }

    /** A part has its own parts in its fields. */
    public record Box(@NotEmpty List<@NotBlank String> names, @Valid Row first, List<@Valid Box> boxes) {
        @AssertTrue
        public boolean isRight() {
            return true;
        }
    }

    /** Every shape that there is. */
    record Shapes(String text, Integer number, BigDecimal amount, boolean yes, Boolean maybe, Colour colour, String[] texts,
                  int[] numbers, List<String> words, List<Colour> colours, MultipartFile file, List<MultipartFile> files) {

        @Valid
        public Row getRow() {
            return null;
        }

        @NotEmpty
        public List<@Valid Row> getRows() {
            return List.of();
        }

        public List<@Valid Box> getBoxes() {
            return List.of();
        }

        public BigInteger getBig() {
            return null;
        }

        public float getShare() {
            return 0;
        }

        public Date getMoment() {
            return null;
        }

        public List<LocalDate> getDays() {
            return List.of();
        }

        @AssertTrue
        public boolean isRight() {
            return true;
        }

        /** Nobody takes this for a property, and it has no rule. */
        Map<String, List<Row>> byCode() {
            return Map.of();
        }
    }

    /** Its setter takes a text apart. The rules are on its fields, and a getter only gives what is in its field. */
    public static class Changeable {
        @NotBlank
        private String text;
        @Valid
        private Row first;
        private List<@Valid Row> rows;

        public void setText(String text) {
            this.text = text;
            first = new Row(text);
            rows = List.of(first);
        }

        public String getText() {
            return text;
        }

        public Row getFirst() {
            return first;
        }

        public List<Row> getRows() {
            return rows;
        }

        @AssertTrue
        public boolean isShort() {
            return text.length() < 9;
        }
    }

    /** What the rules for numbers are for, and a rule for an array. */
    record Numbers(@Positive Integer number, List<@Range(max = 9) Long> numbers, @WholeNumber(min = 1) String text,
                   List<@WholeNumber String> texts, @NotEmpty String[] names) {
        // Only what it declares is looked at.
    }

    // Other shapes.

    interface AnyRow {
        // Only what it declares is looked at.
    }

    sealed interface SealedRow {
        // Only what it declares is looked at.
    }

    record SealedImpl(@NotBlank String code) implements SealedRow {
        // Only what it declares is looked at.
    }

    abstract static class AbstractRow {
        @NotBlank
        String code;
    }

    static class Rows extends ArrayList<Row> {
        // Only what it declares is looked at.
    }

    static class Pair<A> {
        @Valid
        A value;
    }

    /** Leads on to a new class at every step. */
    static class Growing<A> {
        public Growing<List<A>> getMore() {
            return null;
        }
    }

    /** Each of its getters has one of them. */
    @SuppressWarnings("rawtypes")
    interface Others<T, R extends Row> {
        Row getUnmarked();

        List<Row> getUnmarkedList();

        @Valid
        List<Row> getMarkedList();

        List<? extends Row> getLimited();

        List getRaw();

        List<List<@Valid Row>> getNested();

        List<@NotEmpty List<@NotBlank String>> getNestedTexts();

        Row[] getArray();

        @Valid
        Row[] getMarkedArray();

        List<@Valid Row[]> getListOfArrays();

        List<@Valid Row>[] getArrayOfLists();

        String[][] getTable();

        Map<String, @Valid Row> getMap();

        Map<String, List<@NotBlank String>> getMapOfLists();

        Set<@Size(max = 3) Integer> getSet();

        Optional<@Valid Row> getOptional();

        Optional<List<@NotBlank String>> getOptionalList();

        Stream<@Valid Row> getStream();

        Class<Row> getKind();

        T getAny();

        List<@Valid T> getAnyList();

        @Valid
        R getBound();

        @Valid
        Rows getCollection();

        @Valid
        Pair<Row> getPair();

        Growing<String> getGrowing();

        @Valid
        AnyRow getInterface();

        List<@Valid SealedRow> getSealed();

        @Valid
        AbstractRow getAbstract();

        @Valid
        Icd9 getEntity();

        Object getObject();

        Locale getLanguage();

        @Valid
        String getMarkedText();

        List<@Valid String> getMarkedTexts();

        @Valid
        Colour getMarkedColour();

        @Valid
        boolean isMarked();
    }

    public static class InField {
        private String name;
        private Row row;

        public void setName(String name) {
            this.name = name;
            this.row = new Row(name);
        }
    }

    record InHiddenGetter(String name) {
        private Row getRow() {
            return new Row(name);
        }
    }

    /** The getter has the name of the field and gives something else. */
    record InOtherGetter(String rows) {
        public List<Row> getRows() {
            return List.of();
        }
    }

    record InPart(String name) {
        record Part(String name, Row row) {
            // Only what it declares is looked at.
        }

        @Valid
        public Part getPart() {
            return null;
        }
    }

    @SuppressWarnings("rawtypes")
    record InRawPart(String name) {
        @Valid
        public Pair getPair() {
            return null;
        }
    }

    /** With a form in itself its methods would be asked at every depth. */
    record InItself(String name) {
        public List<@Valid InItself> getMore() {
            return List.of(new InItself(name));
        }
    }

    abstract static class WithRows<T> {
        public List<T> getRows() {
            return List.of();
        }
    }

    static class InBaseClass extends WithRows<Row> {
        // Only what it declares is looked at.
    }

    interface WithRow {
        default Row getRow() {
            return null;
        }
    }

    interface WithMore extends WithRow {
        // Only what it declares is looked at.
    }

    record InInterface(String name) implements WithMore {
        // Only what it declares is looked at.
    }

    // Rules in the wrong place.

    interface OnMethods {
        @AssertTrue
        boolean complete();

        @AssertTrue
        boolean isIn(String order);

        @AssertTrue
        Boolean isBoxed();

        @AssertTrue
        boolean hasOrder();

        @AssertTrue
        boolean getReady();

        @AssertTrue
        static boolean isShared() {
            return true;
        }

        @NotBlank
        String getText();

        List<@WholeNumber String> getNumbers();

        java.util.@NotEmpty List<@Valid Row> getRows();

        List<@Valid Row> rows();

        void take(@Valid Row row);

        void takeAll(Map<String, @NotBlank String> texts);

        void takeAny(List<? extends @Valid Row> rows);
    }

    @ScriptAssert(lang = "none", script = "none")
    interface OnInterface {
        // Only what it declares is looked at.
    }

    @ScriptAssert(lang = "none", script = "none")
    record Elsewhere(@Size(max = 9) String name, boolean sent, String row) implements OnInterface {

        @NotNull
        static final Object SHARED = new Object();

        Elsewhere(@NotBlank String name, boolean sent, String row) {
            this.name = name;
            this.sent = sent;
            this.row = row;
        }

        @NotEmpty
        public String name() {
            return name;
        }

        public String name(@NotNull String instead) {
            return name == null ? instead : name;
        }

        @AssertTrue
        public boolean isSent() {
            return sent;
        }

        @Valid
        public Row getRow() {
            return new Row(row);
        }
    }

    public static class OnOtherConstructor {
        private String name;

        public OnOtherConstructor() {
        }

        public OnOtherConstructor(@NotBlank String name) {
            this.name = name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    record OnTypes(java.lang.@NotBlank String text, String @NotEmpty [] texts, java.lang.@Size(max = 9) String[] words) {
        // Only what it declares is looked at.
    }

    record OnMethodsOfPart(String name) {
        record Part(String text) {
            public List<@Valid Row> getRows() {
                return List.of(new Row(text));
            }

            public List<@WholeNumber String> getNumbers() {
                return List.of(text);
            }
        }

        @Valid
        public Part getPart() {
            return new Part(name);
        }
    }

    // Rules that the library knows and that are mistakes all the same.

    record NumbersInTexts(@Range(max = 9) String text, List<@Max(9) String> texts) {
        record Amount(@Digits(integer = 3, fraction = 2) String amount) {
            // Only what it declares is looked at.
        }

        @Valid
        public Amount getAmount() {
            return new Amount(text);
        }
    }

    record WithUnknownLabel(String name) {
        record Labelled(@Label("no.such.key") @NotBlank String word) {
            // Only what it declares is looked at.
        }

        @Valid
        public Labelled getLabelled() {
            return new Labelled(name);
        }
    }

    abstract static class WithPart {
        @Valid
        public Row getRow() {
            return null;
        }
    }

    static class SaidTwice extends WithPart {
        @Override
        @Valid
        public Row getRow() {
            return super.getRow();
        }
    }

    /** Takes each form as a page does whose user sees only a 400. */
    @SuppressWarnings("unused")
    private static final class Handlers {
        void shapes(@Valid Shapes form) { /* declared only */ }

        void changeable(@Valid Changeable form) { /* declared only */ }

        void numbers(@Valid Numbers form) { /* declared only */ }

        void others(@Valid Others<?, ?> form) { /* declared only */ }

        void inField(InField form) { /* declared only */ }

        void inHiddenGetter(InHiddenGetter form) { /* declared only */ }

        void inOtherGetter(InOtherGetter form) { /* declared only */ }

        void inPart(@Valid InPart form) { /* declared only */ }

        void inRawPart(@Valid InRawPart form) { /* declared only */ }

        void inItself(@Valid InItself form) { /* declared only */ }

        void inBaseClass(InBaseClass form) { /* declared only */ }

        void inInterface(InInterface form) { /* declared only */ }

        void onMethods(@Valid OnMethods form) { /* declared only */ }

        void elsewhere(@Valid Elsewhere form) { /* declared only */ }

        void onOtherConstructor(OnOtherConstructor form) { /* declared only */ }

        void onTypes(@Valid OnTypes form) { /* declared only */ }

        void onMethodsOfPart(@Valid OnMethodsOfPart form) { /* declared only */ }

        void numbersInTexts(@Valid NumbersInTexts form) { /* declared only */ }

        void withUnknownLabel(@Valid WithUnknownLabel form) { /* declared only */ }

        void saidTwice(@Valid SaidTwice form) { /* declared only */ }
    }

    private static List<String> mistakes(String handler) {
        Method taking = Stream.of(Handlers.class.getDeclaredMethods()).filter(method -> method.getName().equals(handler))
                .findAny().orElseThrow();
        try (FormValidator validator = new FormValidator()) {
            return new FormRules(validator, new StaticMessageSource()).mistakes(taking.getParameters()[0], false);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"shapes", "changeable", "numbers"})
    @DisplayName("should say nothing of a form whose rules are all checked")
    void shouldFindNoMistake_whereEveryRuleIsChecked(String handler) {
        assertThat(mistakes(handler)).isEmpty();
    }

    @Test
    @DisplayName("should refuse every other shape with one message that names the shapes there are")
    void shouldRefuseShape_unlessAFormCanHaveIt() {
        assertThat(mistakes("others")).allMatch(mistake -> mistake.endsWith(SHAPES))
                .extracting(mistake -> mistake.replace(SHAPES, "").replace("Others.", ""))
                .containsExactlyInAnyOrder(
                        "getUnmarked() has the type Row",
                        "getUnmarkedList() has the type List<Row>",
                        "getMarkedList() has the type List<Row> with @Valid",
                        "getLimited() has the type List<? extends Row>",
                        "getRaw() has the type List",
                        "getNested() has the type List<List<Row>>",
                        "getNestedTexts() has the type List<List<String>>",
                        "getArray() has the type Row[]",
                        "getMarkedArray() has the type Row[] with @Valid",
                        "getListOfArrays() has the type List<Row[]>",
                        "getArrayOfLists() has the type List<Row>[]",
                        "getTable() has the type String[][]",
                        "getMap() has the type Map<String, Row>",
                        "getMapOfLists() has the type Map<String, List<String>>",
                        "getSet() has the type Set<Integer>",
                        "getOptional() has the type Optional<Row>",
                        "getOptionalList() has the type Optional<List<String>>",
                        "getStream() has the type Stream<Row>",
                        "getKind() has the type Class<Row>",
                        "getAny() has the type T",
                        "getAnyList() has the type List<T> with @Valid",
                        "getBound() has the type R with @Valid",
                        "getCollection() has the type Rows with @Valid",
                        "getPair() has the type Pair<Row> with @Valid",
                        "getGrowing() has the type Growing<String>",
                        "getInterface() has the type AnyRow with @Valid",
                        "getSealed() has the type List<SealedRow> with @Valid",
                        "getAbstract() has the type AbstractRow with @Valid",
                        "getEntity() has the type Icd9 with @Valid",
                        "getObject() has the type Object",
                        "getLanguage() has the type Locale",
                        "getMarkedText() has the type String with @Valid",
                        "getMarkedTexts() has the type List<String> with @Valid",
                        "getMarkedColour() has the type Colour with @Valid",
                        "isMarked() has the type boolean with @Valid");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "inField|InField.row has the type Row",
            "inHiddenGetter|InHiddenGetter.getRow() has the type Row",
            "inOtherGetter|InOtherGetter.getRows() has the type List<Row>",
            "inPart|Part.row has the type Row",
            "inRawPart|Pair.value has the type A with @Valid",
            "inItself|InItself.getMore() has the type List<InItself> with @Valid",
            "inBaseClass|InBaseClass.getRows() has the type List<T>",
            "inInterface|InInterface.getRow() has the type Row"})
    @DisplayName("should look at everything that a form has, takes over or leads to")
    void shouldFindOtherShape_whereverItIs(String handler, String mistake) {
        assertThat(mistakes(handler)).containsExactly(mistake + SHAPES);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "onMethods|@AssertTrue on OnMethods.complete(), @AssertTrue on OnMethods.isIn(), "
                    + "@AssertTrue on OnMethods.isBoxed(), @AssertTrue on OnMethods.hasOrder(), "
                    + "@AssertTrue on OnMethods.getReady(), @AssertTrue on OnMethods.isShared(), "
                    + "@NotBlank on OnMethods.getText(), "
                    + "@WholeNumber on OnMethods.getNumbers(), @NotEmpty on OnMethods.getRows(), "
                    + "@Valid on OnMethods.rows(), @Valid on OnMethods.take(), @NotBlank on OnMethods.takeAll(), "
                    + "@Valid on OnMethods.takeAny()",
            "elsewhere|@ScriptAssert on Elsewhere, @ScriptAssert on OnInterface, @NotNull on Elsewhere.SHARED, "
                    + "@NotBlank on a constructor of Elsewhere, "
                    + "@NotEmpty on Elsewhere.name(), @NotNull on Elsewhere.name(), @AssertTrue on Elsewhere.isSent(), "
                    + "@Valid on Elsewhere.getRow()",
            "onOtherConstructor|@NotBlank on a constructor of OnOtherConstructor",
            "onTypes|@NotBlank on OnTypes.text, @NotEmpty on OnTypes.texts, @Size on OnTypes.words",
            "onMethodsOfPart|@Valid on Part.getRows(), @WholeNumber on Part.getNumbers()"})
    @DisplayName("should name each rule that nothing would check, or that would be asked about broken values")
    void shouldRefuseRule_inTheWrongPlace(String handler, String rules) {
        assertThat(mistakes(handler)).allMatch(mistake -> mistake.endsWith(PLACES))
                .extracting(mistake -> mistake.replace(PLACES, "")).containsExactlyInAnyOrder(rules.split(", "));
    }

    @Test
    @DisplayName("should refuse a rule that calculates with a text of any length")
    void shouldRefuseRuleForNumbers_onText() {
        assertThat(mistakes("numbersInTexts")).extracting(mistake -> mistake.substring(0, mistake.indexOf(':')))
                .containsExactlyInAnyOrder("@Range on NumbersInTexts.text calculates with a text of any length",
                        "@Max on NumbersInTexts.texts calculates with a text of any length",
                        "@Digits on Amount.amount calculates with a text of any length");
    }

    @Test
    @DisplayName("should refuse a label that no text file has, also in a part")
    void shouldRefuseLabel_withoutText() {
        assertThat(mistakes("withUnknownLabel")).containsExactly("no text file has the label no.such.key of Labelled.word");
    }

    @Test
    @DisplayName("should name the class whose rules the library refuses")
    void shouldNameTheClass_whenTheLibraryRefusesItsRules() {
        assertThat(mistakes("saidTwice")).singleElement().asString().startsWith("the rules of SaidTwice cannot be used: ");
    }

    // A controller whose fields are filled in from the request has no rules at all.

    @PageController
    @PublicPage
    public static class FieldOfController {
        @FormField
        @NotBlank
        private String name;

        public void setName(String name) {
            this.name = name;
        }

        @PostMapping("/mistake")
        public void save(HttpServletResponse response) {
            // Only what the class declares is looked at.
        }
    }

    @PageController
    @PublicPage
    public static class SetterOfController {
        private String name;

        public void setName(@FormField @NotBlank String name) {
            this.name = name;
        }

        @PostMapping("/mistake")
        public void save(HttpServletResponse response) {
            // Only what the class declares is looked at.
        }
    }

    public static class Names {
        @NotBlank
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    @PageController
    @PublicPage
    public static class ObjectOfController {
        @FormField
        private final Names names = new Names();

        public Names getNames() {
            return names;
        }

        @PostMapping("/mistake")
        public void save(HttpServletResponse response) {
            // Only what the class declares is looked at.
        }
    }

    public static class NamesInRows {
        private String name;

        public void setName(String name) {
            this.name = name;
        }

        public List<Row> getRows() {
            return List.of(new Row(name));
        }
    }

    @PageController
    @PublicPage
    public static class PartOfController {
        @FormField
        private final NamesInRows names = new NamesInRows();

        public NamesInRows getNames() {
            return names;
        }

        @PostMapping("/mistake")
        public void save(HttpServletResponse response) {
            // Only what the class declares is looked at.
        }
    }

    static Stream<Arguments> controllers() {
        return Stream.of(
                Arguments.of(FieldOfController.class, "nothing checks @NotBlank on FieldOfController.name"),
                Arguments.of(SetterOfController.class, "nothing checks @NotBlank on SetterOfController.setName()"),
                Arguments.of(ObjectOfController.class, "nothing checks the rules of Names behind @FormField"),
                Arguments.of(PartOfController.class, "nothing checks the rules of Row behind @FormField"));
    }

    @ParameterizedTest
    @MethodSource("controllers")
    @DisplayName("should not start with a rule behind @FormField")
    void shouldStopStart_forRuleBehindFormField(Class<?> controller, String mistake) {
        assertThatThrownBy(() -> new PageServletFixture(controller)).rootCause()
                .hasMessageContaining(controller.getName()).hasMessageContaining(mistake);
    }
}
