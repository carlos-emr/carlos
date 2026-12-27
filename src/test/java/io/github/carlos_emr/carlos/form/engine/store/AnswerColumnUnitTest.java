/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Codec;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import io.github.carlos_emr.carlos.form.engine.store.AnswerColumn.Cell;
import io.github.carlos_emr.carlos.form.engine.store.AnswerColumn.Unfit;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Column;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Reason;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
class AnswerColumnUnitTest {
    private static Column text(String type, String charset, int characters, int bytes, boolean nullable) {
        return new Column("c", type, false, nullable, null, false, false, charset, characters, bytes, 0, -1);
    }

    private static Column number(String type, boolean unsigned, int precision, int scale, boolean nullable) {
        return new Column("c", type, unsigned, nullable, null, false, false, null, 0, 0, precision, scale);
    }

    private static final Column LATIN = text("varchar", "latin1", 10, 10, true);

    private static AnswerColumn bind(Type type, Codec codec, Column column, String cleared, String unset, String... codes) throws StorageMismatch {
        return AnswerColumn.bind(FakePlans.question("q", type, codes), FakePlans.field("q", codec, cleared, unset), column, false, 0, 0);
    }

    private static AnswerColumn child(Column column, int characters, int bytes) throws StorageMismatch {
        return AnswerColumn.bind(FakePlans.question("q", Type.STRING), FakePlans.field("q", null, null, null), column, true, characters, bytes);
    }

    private static Reason fault(AnswerColumn column, String text) {
        var unfit = catchThrowableOfType(Unfit.class, () -> column.write(Answer.of(text)));
        return unfit == null ? null : unfit.reason;
    }

    private static Answer kept(String text) {
        return new Answer(State.UNREPRESENTED, text);
    }

    @Test
    void shouldTellNullBlankAndValueApart_onRead() throws StorageMismatch {
        var column = bind(Type.STRING, Codec.TEXT, LATIN, null, null);

        assertThat(column.read(null)).isEqualTo(Answer.NULL);
        assertThat(column.read("")).isEqualTo(Answer.BLANK);
        assertThat(column.read(" ")).isEqualTo(new Answer(State.VALUE, " "));
        assertThat(column.read("null")).isEqualTo(new Answer(State.VALUE, "null"));
    }

    @ParameterizedTest
    @CsvSource({"1,true,", "0,false,", "2,,2", "-1,,-1", "01,,01"})
    void shouldReadFlag_onlyFromZeroAndOne(String stored, String answer, String unexpressed) throws StorageMismatch {
        var column = bind(Type.BOOLEAN, null, number("tinyint", false, 3, 0, true), null, null);

        assertThat(column.read(stored)).isEqualTo(answer != null ? Answer.of(answer) : kept(unexpressed));
    }

    @Test
    void shouldUseDeclaredWords_forTextFlags() throws Exception {
        var question = FakePlans.question("q", Type.BOOLEAN);
        var strict = AnswerColumn.bind(question, new Storage.Field("q", "c", null, List.of(), Codec.FLAG_TEXT, "Yes", "No", null, null, null, false, Set.of(), false), LATIN, false, 0, 0);
        var loose = AnswerColumn.bind(question, new Storage.Field("q", "c", null, List.of(), Codec.FLAG_TEXT, "Yes", "", null, null, null, true, Set.of(), false), LATIN, false, 0, 0);

        assertThat(strict.read("Yes")).isEqualTo(Answer.YES);
        assertThat(strict.read("yes")).isEqualTo(kept("yes"));
        assertThat(strict.read("No")).isEqualTo(Answer.NO);
        assertThat(strict.read("")).isEqualTo(Answer.BLANK);
        assertThat(strict.write(Answer.NO)).isEqualTo(Cell.of("No"));
        assertThat(strict.write(Answer.NULL)).isEqualTo(Cell.NULL);
        assertThat(loose.read("YES")).isEqualTo(Answer.YES);
        assertThat(loose.read("")).isEqualTo(Answer.NO);
        assertThat(loose.write(Answer.NO)).isEqualTo(Cell.of(""));
    }

    /** No is an answer. A column that needs one gets it only from a package that says so. */
    @Test
    void shouldStoreNothing_forYesOrNoThatNobodyAnswered() throws Exception {
        var flag = number("tinyint", false, 3, 0, true);
        for (var column : List.of(mark(LATIN, false, "N", null, null), mark(LATIN, false, null, null, null), bind(Type.BOOLEAN, null, flag, null, null))) {
            assertThat(List.of(column.unset(), column.write(Answer.NULL), column.write(Answer.BLANK), column.cell(null, true))).containsOnly(Cell.NULL);
            assertThat(column.makes(null, Answer.NO, true)).isFalse();
        }
        assertThat(mark(LATIN, false, "N", null, null).write(Answer.NO)).isEqualTo(Cell.of("N"));
        assertThat(bind(Type.BOOLEAN, null, flag, null, null).write(Answer.NO)).isEqualTo(Cell.of("0"));

        String[][] incomplete = {{null, null}, {"zero", null}, {null, "zero"}};
        for (String[] rules : incomplete) {
            assertThatThrownBy(() -> mark(REQUIRED, false, "N", rules[0], rules[1])).isInstanceOf(StorageMismatch.class).hasMessageContaining("the package has to state unset and cleared for q");
            assertThatThrownBy(() -> bind(Type.BOOLEAN, null, number("tinyint", false, 3, 0, false), rules[0], rules[1])).isInstanceOf(StorageMismatch.class).hasMessageContaining("unset and cleared");
        }
        assertThat(mark(REQUIRED, false, "N", "zero", "zero").unset()).isEqualTo(Cell.of("N"));
    }

    /**
     * What a save may read back. In a new row {@code none} is a question that was never answered, and {@code unset} counts. In a copied
     * one it is an answer that the clinician emptied, and {@code cleared} counts.
     */
    @ParameterizedTest
    @CsvSource({
            // A box that is stored as 0 when nobody touched it.
            "BOOLEAN,zero,zero,true,none,0,true", "BOOLEAN,zero,zero,true,none,1,false", "BOOLEAN,zero,zero,true,none,2,false", "BOOLEAN,zero,zero,true,true,0,false",
            "BOOLEAN,zero,zero,true,true,1,true", "BOOLEAN,zero,zero,true,true,,false", "BOOLEAN,zero,zero,true,false,0,true", "BOOLEAN,zero,zero,true,false,,false",
            "BOOLEAN,zero,zero,false,none,0,true", "BOOLEAN,zero,zero,false,none,1,false", "BOOLEAN,zero,zero,false,true,0,false",
            // Emptying is another rule than never answering.
            "BOOLEAN,null,zero,true,none,,false", "BOOLEAN,null,zero,false,none,0,false", "BOOLEAN,null,zero,false,none,,true",
            "DECIMAL,null,zero,true,none,0,true", "DECIMAL,null,zero,false,none,0,false", "DECIMAL,null,zero,false,none,,true",
            "DECIMAL,zero,null,true,none,0,false", "DECIMAL,zero,null,true,none,,true", "DECIMAL,zero,null,false,none,0,true",
            // A number that is 0 is an answer.
            "DECIMAL,null,null,true,0,0,true", "DECIMAL,null,null,true,0,,false", "DECIMAL,null,null,false,0,,false", "DECIMAL,null,null,true,0,1,false",
            "DECIMAL,null,null,true,7,0,false", "DECIMAL,null,null,true,none,0,false", "DECIMAL,null,null,false,none,0,false"})
    void shouldAcceptOnlyWhatThePackageDeclares_forEveryAnswer(Type type, String cleared, String unset, boolean isNew, String sent, String stored, boolean expected)
            throws StorageMismatch {
        var column = bind(type, null, number("int", false, 10, 0, true), cleared, unset);
        Answer answer = sent.equals("none") ? null : Answer.of(sent);

        assertThat(column.makes(answer, column.read(stored), isNew)).isEqualTo(expected);
        if (answer == null) assertThat(column.makes(Answer.NULL, column.read(stored), isNew)).isEqualTo(expected);
    }

    @Test
    void shouldAcceptTheSpellingOfTheColumn_butNoOtherValue() throws StorageMismatch {
        var money = bind(Type.DECIMAL, null, number("decimal", false, 5, 2, false), "zero", "zero");
        assertThat(money.makes(null, money.read("0.00"), true)).isTrue();
        assertThat(money.makes(null, money.read("0.01"), true)).isFalse();
        assertThat(money.makes(Answer.of("7.5"), money.read("7.50"), true)).isTrue();
        assertThat(money.makes(Answer.of("7.5"), money.read("7.05"), true)).isFalse();
        var time = bind(Type.STRING, Codec.TIME, number("time", false, 0, -1, true), null, null);
        assertThat(time.makes(Answer.of("14:30"), time.read("14:30:00"), false)).isTrue();
        assertThat(time.makes(Answer.of("14:30"), time.read("14:31:00"), false)).isFalse();
        var text = bind(Type.STRING, Codec.TEXT, LATIN, null, null);
        assertThat(text.makes(Answer.of("FAKE a"), text.read("FAKE b"), false)).isFalse();
        assertThat(text.makes(null, text.read("FAKE b"), false)).isFalse();
    }

    /** The package leaves the column out, so the database gives its default. Nothing else is expected there. */
    @ParameterizedTest
    @CsvSource(quoteCharacter = '"', value = {"0,0,true", "0,5,false", "0,,false", "3,3,true", "3,0,false", ",,true", ",0,false", "NULL,,true", "NULL,0,false",
            "'0',0,true", "'0',1,false", "uuid_short(),0,true"})
    void shouldExpectTheDefaultOfTheDatabase_whenTheColumnIsLeftOut(String declared, String stored, boolean expected) throws StorageMismatch {
        var column = bind(Type.DECIMAL, null, new Column("c", "int", false, true, declared, false, false, null, 0, 0, 10, 0), "null", "absent");

        assertThat(column.makes(null, column.read(stored), true)).isEqualTo(expected);
        assertThat(column.makes(Answer.of("7"), column.read(stored), true)).isFalse();
    }

    @Test
    void shouldReadTextDefault_asTheDatabaseDeclaresIt() {
        assertThat(new Column("c", "varchar", false, true, "'FAKE it''s'", false, false, "latin1", 20, 20, 0, -1).initial()).isEqualTo(new Column.Initial(true, "FAKE it's"));
        assertThat(new Column("c", "varchar", false, true, "'FAKE \\\\ x'", false, false, "latin1", 20, 20, 0, -1).initial().isKnown()).isFalse();
        assertThat(new Column("c", "timestamp", false, false, "current_timestamp()", false, false, null, 0, 0, 0, -1).initial().isKnown()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"abcdefghij,", "abcdefghijk,TOO_LONG", "\u20AC,", "\u4E2D,UNSUPPORTED_CHARACTER", "\uD83D\uDE00,UNSUPPORTED_CHARACTER"})
    void shouldCheckTextOfLatinColumn_beforeWriting(String text, Reason reason) throws StorageMismatch {
        assertThat(fault(bind(Type.STRING, Codec.TEXT, LATIN, null, null), text)).isEqualTo(reason);
    }

    /** For a copy from the chart that nobody can edit. */
    @ParameterizedTest
    @CsvSource({"latin1,FAKE-?\u00F3? \u20AC?", "ascii,FAKE-??? ??", "utf8mb3,FAKE-\u017B\u00F3\u0142 \u20AC?", "utf8mb4,FAKE-\u017B\u00F3\u0142 \u20AC\uD83D\uDE00"})
    void shouldReplaceCharacters_thatTheColumnCannotHold(String charset, String expected) throws StorageMismatch {
        var column = bind(Type.STRING, Codec.TEXT, text("varchar", charset, 40, 160, true), null, null);
        String supported = column.supported("FAKE-\u017B\u00F3\u0142 \u20AC\uD83D\uDE00");
        assertThat(supported).isEqualTo(expected);
        assertThat(fault(column, supported)).isNull();
    }

    @Test
    void shouldCountCharactersAndBytes_forEachCharacterSet() throws StorageMismatch {
        var wide = bind(Type.STRING, Codec.TEXT, text("varchar", "utf8mb4", 3, 12, true), null, null);
        assertThat(fault(wide, "\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00")).isNull();
        assertThat(fault(wide, "\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00a")).isEqualTo(Reason.TOO_LONG);
        assertThat(fault(wide, "\uD83D")).isEqualTo(Reason.UNSUPPORTED_CHARACTER);
        var three = bind(Type.STRING, Codec.TEXT, text("tinytext", "utf8mb3", 0, 255, true), null, null);
        assertThat(fault(three, "\u4E2D".repeat(85))).isNull();
        assertThat(fault(three, "\u4E2D".repeat(85) + "a")).isEqualTo(Reason.TOO_LONG);
        assertThat(fault(three, "\uD83D\uDE00")).isEqualTo(Reason.UNSUPPORTED_CHARACTER);
        var limited = child(text("varchar", "utf8mb4", 100, 400, true), 5, 8);
        assertThat(fault(limited, "abcde")).isNull();
        assertThat(fault(limited, "abcdef")).isEqualTo(Reason.TOO_LONG);
        assertThat(fault(limited, "\u4E2D\u4E2D\u4E2D")).isEqualTo(Reason.TOO_LONG);
        // The smaller limit counts, and the characters come first, because a clinician can count them.
        assertThat(size(wide, "\uD83D\uDE00\uD83D\uDE00\uD83D\uDE00a")).isEqualTo(new StoreRefusal.Size(4, 3, false));
        assertThat(size(three, "\u4E2D".repeat(85) + "a")).isEqualTo(new StoreRefusal.Size(256, 255, true));
        assertThat(size(limited, "abcdef")).isEqualTo(new StoreRefusal.Size(6, 5, false));
        assertThat(size(limited, "\u4E2D\u4E2D\u4E2D")).isEqualTo(new StoreRefusal.Size(9, 8, true));
        assertThat(size(wide, "\uD83D")).isNull();
    }

    private static StoreRefusal.Size size(AnswerColumn column, String text) {
        return catchThrowableOfType(Unfit.class, () -> column.write(Answer.of(text))).size;
    }

    @Test
    void shouldLeaveOutBlanksAtTheEnd_forFixedLengthColumn() throws Exception {
        var column = bind(Type.STRING, Codec.TEXT, text("char", "latin1", 3, 3, true), null, null);

        assertThat(column.write(Answer.of("90 "))).isEqualTo(Cell.of("90"));
        assertThat(column.write(Answer.of("120   "))).isEqualTo(Cell.of("120"));
        assertThat(column.write(Answer.of("  "))).isEqualTo(Cell.of(""));
        assertThat(column.makes(Answer.of("90 "), Answer.of("90"), true)).isTrue();
        assertThat(column.makes(Answer.of("  "), Answer.BLANK, false)).isTrue();
        assertThat(column.makes(Answer.of("90 "), Answer.of("9"), true)).isFalse();
        assertThat(column.makes(Answer.of(" 90"), Answer.of("90"), true)).isFalse();
    }

    /** The database drops no other white space, and in a column of variable length not even the blank. */
    @Test
    void shouldKeepEveryOtherWhiteSpace_forText() throws Exception {
        var fixed = bind(Type.STRING, Codec.TEXT, text("char", "latin1", 3, 3, true), null, null);
        var variable = bind(Type.STRING, Codec.TEXT, text("varchar", "latin1", 3, 3, true), null, null);

        for (String text : new String[] {" 90", "90\t", "90\n", "90\u00A0", "9 0"}) {
            assertThat(fixed.write(Answer.of(text))).isEqualTo(Cell.of(text));
            assertThat(fixed.makes(Answer.of(text), Answer.of("90"), true)).as(text).isFalse();
        }
        assertThat(fault(fixed, "9 0 1")).isEqualTo(Reason.TOO_LONG);
        assertThat(variable.write(Answer.of("90 "))).isEqualTo(Cell.of("90 "));
        assertThat(variable.makes(Answer.of("90 "), Answer.of("90"), true)).isFalse();
        assertThat(fault(variable, "120 ")).isEqualTo(Reason.TOO_LONG);
    }

    @ParameterizedTest
    @CsvSource({"DATE,date", "DATE,datetime", "STRING,time"})
    void shouldRequireAnswer_forDateThatCannotBeNull(Type type, String column) throws Exception {
        var required = bind(type, null, number(column, false, 0, -1, false), null, null);

        for (Answer empty : new Answer[] {Answer.NULL, Answer.BLANK}) {
            assertThat(catchThrowableOfType(Unfit.class, () -> required.write(empty)).reason).isEqualTo(Reason.CANNOT_BE_EMPTY);
        }
        assertThat(catchThrowableOfType(Unfit.class, required::unset).reason).isEqualTo(Reason.CANNOT_BE_EMPTY);
        // A zero is an answer that a number can give. The package has to choose it.
        assertThatThrownBy(() -> bind(Type.DECIMAL, null, number("int", false, 10, 0, false), null, null)).isInstanceOf(StorageMismatch.class);
    }

    @ParameterizedTest
    @CsvSource({"tinyint,false,127,128,-128,-129", "tinyint,true,255,256,0,-1", "smallint,false,32767,32768,-32768,-32769", "mediumint,true,16777215,16777216,0,-1",
            "int,false,2147483647,2147483648,-2147483648,-2147483649", "bigint,true,18446744073709551615,18446744073709551616,0,-1"})
    void shouldCheckRange_forIntegerColumn(String type, boolean unsigned, String greatest, String above, String least, String below) throws StorageMismatch {
        var column = bind(Type.DECIMAL, Codec.INTEGER, number(type, unsigned, 0, 0, true), null, null);

        assertThat(fault(column, greatest)).isNull();
        assertThat(fault(column, least)).isNull();
        assertThat(fault(column, above)).isEqualTo(Reason.OUT_OF_RANGE);
        assertThat(fault(column, below)).isEqualTo(Reason.OUT_OF_RANGE);
        assertThat(fault(column, "1.5")).isEqualTo(Reason.WRONG_TYPE);
    }

    @ParameterizedTest
    @CsvSource({"999.99,", "-999.99,", "1.10,", "000.5,", "1.005,OUT_OF_RANGE", "1000,OUT_OF_RANGE", "1.500,", "1e2,WRONG_TYPE", "' 1',WRONG_TYPE", ".5,WRONG_TYPE"})
    void shouldRefuseRounding_forDecimalColumn(String text, Reason reason) throws StorageMismatch {
        assertThat(fault(bind(Type.DECIMAL, Codec.DECIMAL, number("decimal", false, 5, 2, true), null, null), text)).isEqualTo(reason);
    }

    @Test
    void shouldRefuseLostDigits_forFloatingColumns() throws StorageMismatch {
        var single = bind(Type.DECIMAL, Codec.DECIMAL, number("float", false, 12, -1, true), null, null);
        var twice = bind(Type.DECIMAL, Codec.DECIMAL, number("double", false, 22, -1, true), null, null);

        assertThat(fault(single, "36.6")).isNull();
        assertThat(fault(single, "16777217")).isEqualTo(Reason.OUT_OF_RANGE);
        assertThat(fault(twice, "16777217")).isNull();
        assertThat(fault(twice, "0.12345678901234567890")).isEqualTo(Reason.OUT_OF_RANGE);
        assertThat(fault(twice, "1" + "0".repeat(400))).isEqualTo(Reason.OUT_OF_RANGE);
    }

    @ParameterizedTest
    @CsvSource({"DATE,2024-02-29,2024-02-29,", "DATE,2023-02-29,,WRONG_TYPE", "DATE,0000-00-00,,WRONG_TYPE", "TIMESTAMP,2024-02-29,2024-02-29 00:00:00,"})
    void shouldWriteDate_asDatabasePrintsIt(Codec codec, String text, String stored, Reason reason) throws Exception {
        var column = bind(Type.DATE, codec, number(codec == Codec.DATE ? "date" : "datetime", false, 0, -1, true), null, null);

        assertThat(fault(column, text)).isEqualTo(reason);
        if (stored != null) {
            assertThat(column.write(Answer.of(text))).isEqualTo(Cell.of(stored));
            assertThat(column.read(stored)).isEqualTo(Answer.of(text));
        }
    }

    @Test
    void shouldKeepIncompleteDates_asTheyAreStored() throws StorageMismatch {
        var date = bind(Type.DATE, Codec.DATE, number("date", false, 0, -1, true), null, null);
        var moment = bind(Type.DATE, Codec.TIMESTAMP, number("datetime", false, 0, -1, true), null, null);
        var typed = AnswerColumn.bind(FakePlans.question("q", Type.DATE), new Storage.Field("q", "c", null, List.of(), Codec.DATE_TEXT, null, null, null, null, "dd/MM/yyyy", false, Set.of(), false),
                LATIN, false, 0, 0);

        assertThat(date.read("0000-00-00")).isEqualTo(kept("0000-00-00"));
        assertThat(date.read("2020-00-00")).isEqualTo(kept("2020-00-00"));
        assertThat(moment.read("2020-01-02 03:04:05")).isEqualTo(kept("2020-01-02 03:04:05"));
        assertThat(typed.read("05/06/2020")).isEqualTo(Answer.of("2020-06-05"));
        assertThat(typed.read("5/6/2020")).isEqualTo(kept("5/6/2020"));
        assertThat(typed.read("31/02/2020")).isEqualTo(kept("31/02/2020"));
    }

    @ParameterizedTest
    @CsvSource({"dd/MM/yyyy,1/6/2026,2026-06-01", "dd/MM/yyyy,01/6/2026,2026-06-01", "dd/MM/yyyy,1/06/2026,2026-06-01", "MM/dd/yyyy,6/1/2026,2026-06-01", "yyyy-MM-dd,2026-6-1,2026-06-01",
            "dd/MM/yyyy,31/2/2026,", "dd/MM/yyyy,1/6/26,", "dd/MM/yyyy,1/6/6,", "dd/MM/yyyy,6/15/2026,", "dd/MM/yyyy,0/6/2026,", "dd/MM/yyyy,1-6-2026,", "dd/MM/yyyy,001/6/2026,", "dd/MM/yyyy,'1/6/2026 ',",
            "dd/MM/yyyy,+1/6/2026,", "dd/MM/yyyy,2026/6/1,", "dd/MM/yyyy,1/6/2026?,"})
    void shouldReadOneDigit_onlyWhereThePackageSaysSo(String format, String stored, String day) throws Exception {
        var question = FakePlans.question("q", Type.DATE);
        var loose = AnswerColumn.bind(question, oneDigit(format, true), LATIN, false, 0, 0);
        var strict = AnswerColumn.bind(question, oneDigit(format, false), LATIN, false, 0, 0);

        assertThat(strict.read(stored)).isEqualTo(kept(stored));
        assertThat(strict.oneDigitText(stored)).isNull();
        assertThat(loose.read(stored)).isEqualTo(day == null ? kept(stored) : Answer.of(day));
        assertThat(loose.oneDigitText(stored)).isEqualTo(day == null ? null : stored);
    }

    @Test
    void shouldWriteTwoDigits_whereOneIsRead() throws Exception {
        var column = AnswerColumn.bind(FakePlans.question("q", Type.DATE), oneDigit("dd/MM/yyyy", true), LATIN, false, 0, 0);

        assertThat(column.write(Answer.of("2026-06-01"))).isEqualTo(Cell.of("01/06/2026"));
        assertThat(column.read("15/06/2026")).isEqualTo(Answer.of("2026-06-15"));
        assertThat(column.oneDigitText("15/06/2026")).isNull();
        assertThat(column.oneDigitText(null)).isNull();
        assertThat(column.read("")).isEqualTo(Answer.BLANK);
    }

    private static Storage.Field oneDigit(String format, boolean isRead) {
        return new Storage.Field("q", "c", null, List.of(), Codec.DATE_TEXT, null, null, null, null, format, false, Set.of(), false, Set.of(), isRead);
    }

    /** The save writes this time itself. The page has only a date for it. */
    @Test
    void shouldShowTheDay_ofAMomentThatTheSaveWrites() throws StorageMismatch {
        var moment = bind(Type.DATE, null, number("datetime", false, 0, -1, true), null, null).withDayOnly();

        assertThat(moment.read("2020-01-02 03:04:05")).isEqualTo(Answer.of("2020-01-02"));
        assertThat(moment.read("2020-01-02 03:04:05.000100")).isEqualTo(Answer.of("2020-01-02"));
        assertThat(moment.read("2020-01-02 00:00:00")).isEqualTo(Answer.of("2020-01-02"));
        assertThat(moment.read("0000-00-00 00:00:00")).isEqualTo(kept("0000-00-00 00:00:00"));
        assertThat(moment.read("2020-01-00 03:04:05")).isEqualTo(kept("2020-01-00 03:04:05"));
        var text = bind(Type.STRING, null, number("datetime", false, 0, -1, true), null, null).withDayOnly();
        assertThat(text.read("2020-01-02 03:04:05")).isEqualTo(Answer.of("2020-01-02 03:04:05"));
    }

    private static final Column REQUIRED = text("varchar", "utf8mb4", 255, 1020, false);

    private static AnswerColumn mark(Column column, boolean child, String no, String cleared, String unset) throws StorageMismatch {
        return AnswerColumn.bind(FakePlans.question("q", Type.BOOLEAN), new Storage.Field("q", "c", null, List.of(), Codec.FLAG_TEXT, "X", no, cleared, unset, null, false, Set.of(), false), column, child, 0, 0);
    }

    /** The earlier programs store a mark that is taken away in one of these ways, and each of them must stay different from a mark that nobody has touched. */
    @Test
    void shouldStoreMarkThatIsTakenAway_asThePackageDeclares() throws Exception {
        for (Answer away : List.of(Answer.NO, Answer.NULL)) {
            assertThat(mark(REQUIRED, true, null, "remove", "absent").write(away)).isEqualTo(Cell.ABSENT);
            assertThat(mark(REQUIRED, true, null, null, null).write(away)).isEqualTo(Cell.ABSENT);
            assertThat(mark(REQUIRED, true, null, "blank", "absent").write(away)).isEqualTo(Cell.of(""));
            assertThat(mark(REQUIRED, true, "0", "zero", "absent").write(away)).isEqualTo(Cell.of("0"));
            assertThat(mark(REQUIRED, false, null, "blank", "blank").write(away)).isEqualTo(Cell.of(""));
            assertThat(mark(LATIN, false, null, null, null).write(away)).isEqualTo(Cell.NULL);
            assertThat(mark(LATIN, false, null, "blank", "null").write(away)).isEqualTo(Cell.of(""));
        }
        var row = AnswerColumn.bind(FakePlans.question("q", Type.BOOLEAN), FakePlans.field("q", Codec.FLAG, "zero", "absent"), number("tinyint", false, 3, 0, true), true, 0, 0);
        assertThat(List.of(row.write(Answer.NO), row.write(Answer.NULL), row.unset())).containsExactly(Cell.of("0"), Cell.of("0"), Cell.ABSENT);
        assertThat(mark(REQUIRED, true, null, "blank", "absent").unset()).isEqualTo(Cell.ABSENT);
        assertThat(mark(LATIN, false, null, "blank", "null").unset()).isEqualTo(Cell.NULL);
    }

    @Test
    void shouldExplainOnlyTheDeclaredForm_ofMarkThatIsTakenAway() throws Exception {
        var removed = mark(REQUIRED, true, null, "remove", "absent");
        assertThat(removed.makes(Answer.NO, null, false)).isTrue();
        assertThat(removed.makes(Answer.NO, removed.read("X"), false)).isFalse();
        assertThat(removed.makes(Answer.NO, removed.read("x"), false)).isFalse();
        var emptied = mark(REQUIRED, true, null, "blank", "absent");
        assertThat(emptied.makes(Answer.NO, emptied.read(""), false)).isTrue();
        assertThat(emptied.makes(Answer.NO, emptied.read("X"), false)).isFalse();
        assertThat(emptied.makes(Answer.YES, emptied.read(""), false)).isFalse();
    }

    /** Another program or an import has written other words for the same tick. An edit writes the word of this form. */
    @Test
    void shouldReadOtherWordsAsChosen_onlyWhereThePackageNamesThem() throws Exception {
        var words = new java.util.LinkedHashSet<>(List.of("on", "true", "1"));
        var question = FakePlans.question("q", Type.BOOLEAN);
        var loose = AnswerColumn.bind(question, new Storage.Field("q", "c", null, List.of(), Codec.FLAG_TEXT, "X", "0", null, null, null, true, Set.of(), false, words, false), LATIN, false, 0, 0);
        var strict = AnswerColumn.bind(question, new Storage.Field("q", "c", null, List.of(), Codec.FLAG_TEXT, "X", "0", null, null, null, false, Set.of(), false, words, false), LATIN, false, 0, 0);

        for (String word : List.of("X", "on", "true", "1")) assertThat(List.of(loose.read(word), strict.read(word))).as(word).containsOnly(Answer.YES);
        for (String word : List.of("x", "ON", "True")) assertThat(List.of(loose.read(word), strict.read(word))).as(word).containsExactly(Answer.YES, kept(word));
        for (String word : List.of("on ", "yes", "2")) assertThat(List.of(loose.read(word), strict.read(word))).as(word).containsOnly(kept(word));
        assertThat(List.of(strict.read("0"), strict.read(""), strict.read(null))).containsExactly(Answer.NO, Answer.BLANK, Answer.NULL);
        assertThat(List.of(strict.write(Answer.YES), strict.write(Answer.NO))).containsExactly(Cell.of("X"), Cell.of("0"));
        assertThat(mark(LATIN, false, null, "blank", "null").read("on")).isEqualTo(kept("on"));
    }

    @Test
    void shouldReadCodeInAnyCase_onlyWhereThePackageSaysSo() throws Exception {
        var question = FakePlans.question("q", Type.CHOICE, "High", "Low");
        var loose = AnswerColumn.bind(question, new Storage.Field("q", "c", null, List.of(), Codec.CODE, null, null, null, null, null, true, Set.of(), false), LATIN, false, 0, 0);
        var strict = AnswerColumn.bind(question, FakePlans.field("q", Codec.CODE, null, null), LATIN, false, 0, 0);

        assertThat(List.of(loose.read("High"), loose.read("hIgH"), loose.read("LOW"))).containsExactly(Answer.of("High"), Answer.of("High"), Answer.of("Low"));
        assertThat(List.of(loose.read("Delayed"), loose.read("High "), strict.read("hIgH"))).containsExactly(kept("Delayed"), kept("High "), kept("hIgH"));
        assertThat(loose.write(Answer.of("Low"))).isEqualTo(Cell.of("Low"));
        assertThat(fault(loose, "low")).isEqualTo(Reason.NOT_AN_OPTION);
    }

    @Test
    void shouldKeepUnknownCode_forChoice() throws Exception {
        var column = bind(Type.CHOICE, Codec.CODE, text("char", "latin1", 1, 1, true), null, null, "A", "B");

        assertThat(column.read("A")).isEqualTo(Answer.of("A"));
        assertThat(column.read("a")).isEqualTo(kept("a"));
        assertThat(column.write(Answer.of("B"))).isEqualTo(Cell.of("B"));
        assertThat(fault(column, "C")).isEqualTo(Reason.NOT_AN_OPTION);
        assertThat(catchThrowableOfType(Unfit.class, () -> column.write(kept("a"))).reason).isEqualTo(Reason.WRONG_TYPE);
    }

    @Test
    void shouldFollowDeclaredRule_forUnansweredQuestion() throws Exception {
        assertThat(bind(Type.STRING, Codec.TEXT, LATIN, null, null).write(Answer.NULL)).isEqualTo(Cell.of(""));
        assertThat(bind(Type.STRING, Codec.TEXT, LATIN, "null", "blank").write(Answer.NULL)).isEqualTo(Cell.NULL);
        assertThat(bind(Type.STRING, Codec.TEXT, LATIN, "null", "blank").unset()).isEqualTo(Cell.of(""));
        assertThat(bind(Type.STRING, Codec.TEXT, LATIN, null, null).unset()).isEqualTo(Cell.NULL);
        assertThat(bind(Type.BOOLEAN, Codec.FLAG, number("tinyint", false, 3, 0, false), "zero", "zero").write(Answer.NULL)).isEqualTo(Cell.of("0"));
        // Nobody has said No, so without a rule nothing may say it for him.
        assertThat(bind(Type.BOOLEAN, Codec.FLAG, number("tinyint", false, 3, 0, true), null, null).write(Answer.NULL)).isEqualTo(Cell.NULL);
        assertThat(bind(Type.DECIMAL, Codec.DECIMAL, number("decimal", false, 5, 2, true), null, null).write(Answer.BLANK)).isEqualTo(Cell.NULL);
        assertThat(child(LATIN, 0, 0).write(Answer.NULL)).isEqualTo(Cell.ABSENT);
        assertThat(child(LATIN, 0, 0).unset()).isEqualTo(Cell.ABSENT);
    }

    @Test
    void shouldReportMismatch_whenColumnCannotHoldQuestion() {
        assertThatThrownBy(() -> bind(Type.DECIMAL, null, number("decimal", false, 5, 2, false), null, null)).isInstanceOf(StorageMismatch.class);
        assertThatThrownBy(() -> bind(Type.STRING, Codec.TEXT, number("int", false, 10, 0, true), null, null)).isInstanceOf(StorageMismatch.class);
        assertThatThrownBy(() -> bind(Type.BOOLEAN, Codec.TEXT, LATIN, null, null)).isInstanceOf(StorageMismatch.class);
        assertThatThrownBy(() -> bind(Type.BOOLEAN, Codec.FLAG_TEXT, LATIN, null, null)).isInstanceOf(StorageMismatch.class);
        // Without a word for "not chosen" the column would have to be NULL.
        assertThatThrownBy(() -> mark(REQUIRED, false, null, null, null)).isInstanceOf(StorageMismatch.class);
        assertThatThrownBy(() -> mark(REQUIRED, false, null, "blank", null)).isInstanceOf(StorageMismatch.class);
        assertThatThrownBy(() -> bind(Type.STRING, Codec.TEXT, text("varchar", "latin1", 5, 5, false), "null", null)).isInstanceOf(StorageMismatch.class);
        assertThatThrownBy(() -> bind(Type.DATE, Codec.DATE, number("date", false, 0, -1, true), "zero", null)).isInstanceOf(StorageMismatch.class);
    }

    @Test
    void shouldCompareStoredText_byKindOfColumn() {
        assertThat(AnswerColumn.stores(LATIN, "a", "a ")).isFalse();
        assertThat(AnswerColumn.stores(LATIN, "a", "A")).isFalse();
        assertThat(AnswerColumn.stores(LATIN, null, "")).isFalse();
        assertThat(AnswerColumn.stores(LATIN, "", null)).isFalse();
        assertThat(AnswerColumn.stores(number("decimal", false, 5, 2, true), "1.5", "1.50")).isTrue();
        assertThat(AnswerColumn.stores(number("decimal", false, 5, 2, true), "1.505", "1.51")).isFalse();
        assertThat(AnswerColumn.stores(number("datetime", false, 6, -1, true), "2020-01-02 03:04:05", "2020-01-02 03:04:05.000000")).isTrue();
        assertThat(AnswerColumn.stores(number("datetime", false, 6, -1, true), "2020-01-02 03:04:05", "2020-01-02 03:04:05.100000")).isFalse();
    }
}
