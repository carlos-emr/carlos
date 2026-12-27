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

import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Codec;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Column;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Kind;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch.Reason;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.function.IntPredicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Conversion between the answers of one question and one live column. Reading never fails: a stored text that the question
 * cannot express is returned as it is. Writing never changes an answer: what the column cannot hold exactly is refused.
 *
 * @param child the column belongs to a row that exists only for this answer
 * @param characters limit of the package for a child value, 0 when only the column limits it
 * @param bytes the same in bytes of the column's character set
 * @param dayOnly the column has a time that the save writes, and the question shows only its day
 */
record AnswerColumn(Question question, Storage.Field field, Codec codec, Column column, boolean child, int characters, int bytes, boolean dayOnly) {
    private static final Pattern CLOCK = Pattern.compile("[0-9]{1,2}:[0-9]{2}(:[0-9]{2})?");
    private static final Pattern MOMENT = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}[ T][0-9]{2}:[0-9]{2}(:[0-9]{2})?");
    private static final Pattern INTEGER = Pattern.compile("-?[0-9]+");
    private static final Pattern FRACTION = Pattern.compile("(:[0-9]{2})\\.0+$");
    private static final Pattern ONE_DIGIT = Pattern.compile("(?<![0-9])[0-9](?![0-9])");
    private static final String MIDNIGHT = " 00:00:00";
    private static final int DAY = "yyyy-MM-dd".length();

    /** What a column or a child row becomes. An absent child row is no row; an absent column takes the default of the database. */
    record Cell(boolean present, String text) {
        static final Cell ABSENT = new Cell(false, null);
        static final Cell NULL = new Cell(true, null);

        static Cell of(String text) {
            return new Cell(true, text);
        }
    }

    /** The column cannot hold the answer. */
    static final class Unfit extends Exception {
        private static final long serialVersionUID = 1L;
        final StoreRefusal.Reason reason;
        final transient StoreRefusal.Size size;

        Unfit(StoreRefusal.Reason reason) {
            this(reason, null);
        }

        Unfit(StoreRefusal.Reason reason, StoreRefusal.Size size) {
            super(reason.name(), null, false, false);
            this.reason = reason;
            this.size = size;
        }
    }

    /** Chooses the conversion that was left out and checks that question, conversion, rules and column belong together. */
    static AnswerColumn bind(Question question, Storage.Field field, Column column, boolean child, int characters, int bytes) throws StorageMismatch {
        Codec codec = field.codec() != null ? field.codec() : usual(question.type(), column.kind());
        var bound = new AnswerColumn(question, field, codec, column, child, characters, bytes, false);
        boolean typeFits = switch (question.type()) {
            case BOOLEAN -> codec == Codec.FLAG || codec == Codec.FLAG_TEXT;
            case DATE -> codec == Codec.DATE || codec == Codec.TIMESTAMP || codec == Codec.DATE_TEXT;
            case DECIMAL -> codec == Codec.DECIMAL || codec == Codec.INTEGER || codec == Codec.TEXT;
            case CHOICE -> codec == Codec.CODE || codec == Codec.TEXT || codec == Codec.INTEGER;
            case STRING, TEXT -> codec != Codec.FLAG && codec != Codec.FLAG_TEXT;
        };
        boolean columnFits = column.kind() == Kind.TEXT || switch (codec) {
            case FLAG, INTEGER, CODE -> column.kind() == Kind.INTEGER || column.kind() == Kind.DECIMAL && column.scale() == 0;
            case DECIMAL -> column.kind() == Kind.DECIMAL || column.kind() == Kind.FLOAT || column.kind() == Kind.INTEGER;
            case DATE -> column.kind() == Kind.DATE;
            case TIMESTAMP -> column.kind() == Kind.DATETIME;
            case TIME -> column.kind() == Kind.TIME;
            case OPAQUE -> true;
            case TEXT, DATE_TEXT, FLAG_TEXT -> false;
        };
        if (!typeFits || !columnFits || codec == Codec.FLAG_TEXT && field.yes() == null) throw bound.mismatch("cannot hold the question");
        for (boolean unset : new boolean[] {false, true}) {
            String rule = unset ? field.unset() : field.cleared();
            if (bound.needsAnswer(rule)) continue;
            Cell cell = bound.emptied(rule, unset);
            if (cell.equals(Cell.NULL) && !column.nullable()) throw bound.mismatch("cannot be NULL for an unchosen answer");
            if (!cell.present() && unset && !child && !column.nullable() && !column.defaulted()) throw bound.mismatch("has no default for an unanswered");
        }
        return bound;
    }

    /** The same column for a date that the save writes with its time. An untouched answer is copied with it. */
    AnswerColumn withDayOnly() {
        return new AnswerColumn(question, field, codec, column, child, characters, bytes, true);
    }

    private static Codec usual(Question.Type type, Kind kind) {
        return switch (type) {
            case BOOLEAN -> kind == Kind.TEXT ? Codec.FLAG_TEXT : Codec.FLAG;
            case CHOICE -> Codec.CODE;
            case DATE -> switch (kind) {
                case DATE -> Codec.DATE;
                case DATETIME -> Codec.TIMESTAMP;
                default -> Codec.DATE_TEXT;
            };
            case DECIMAL -> kind == Kind.INTEGER ? Codec.INTEGER : Codec.DECIMAL;
            case STRING, TEXT -> switch (kind) {
                case TEXT -> Codec.TEXT;
                case INTEGER -> Codec.INTEGER;
                case DECIMAL, FLOAT -> Codec.DECIMAL;
                case DATE -> Codec.DATE;
                case DATETIME -> Codec.TIMESTAMP;
                case TIME -> Codec.TIME;
                case BINARY, OTHER -> Codec.OPAQUE;
            };
        };
    }

    private StorageMismatch mismatch(String fault) {
        return new StorageMismatch(Reason.COLUMN_TYPE, "Column " + column.name() + " " + fault + " " + question.linkId());
    }

    /** @param stored exact text from the database, null for SQL NULL */
    Answer read(String stored) {
        if (stored == null) return Answer.NULL;
        if (stored.isEmpty() && !(codec == Codec.FLAG_TEXT && stored.equals(field.no()))) return Answer.BLANK;
        String text = switch (codec) {
            case FLAG -> stored.equals("1") ? "true" : stored.equals("0") ? "false" : null;
            case FLAG_TEXT -> same(stored, field.yes()) || field.readAsYes().stream().anyMatch(word -> same(stored, word)) ? "true" : same(stored, field.no()) ? "false" : null;
            case CODE -> question.options().stream().map(Question.Option::code).filter(code -> same(stored, code)).findFirst().orElse(stored);
            case TIMESTAMP -> question.type() == Question.Type.DATE && (dayOnly || stored.endsWith(MIDNIGHT))
                    ? stored.substring(0, Math.min(stored.length(), DAY)) : withoutFraction(stored);
            case DATE_TEXT -> question.type() == Question.Type.DATE ? iso(stored) : stored;
            case TIME -> withoutFraction(stored);
            case TEXT, INTEGER, DECIMAL, DATE, OPAQUE -> stored;
        };
        return text != null && AnswerText.expresses(question, text) ? new Answer(State.VALUE, text) : new Answer(State.UNREPRESENTED, stored);
    }

    /** Stored form of an edited answer. */
    Cell write(Answer answer) throws Unfit {
        var fault = AnswerText.fault(question, answer);
        if (fault.isPresent()) throw new Unfit(fault.get());
        if (codec == Codec.OPAQUE) throw new Unfit(StoreRefusal.Reason.NOT_AVAILABLE);
        if (answer.state() == State.BLANK && column.kind() == Kind.TEXT && field.cleared() == null && !child && question.type() != Question.Type.BOOLEAN) return Cell.of("");
        // A mark that is taken away and has no word of its own is stored like a cleared answer: as an empty value, as NULL, or by removing its row.
        boolean isTakenAway = codec == Codec.FLAG_TEXT && field.no() == null && answer.equals(Answer.NO);
        if (answer.state() != State.VALUE || isTakenAway) return empty(field.cleared(), false);
        String stored = withoutPadding(encode(answer.text()));
        if (stored != null) checkFits(stored);
        if (!keeps(answer, read(stored))) throw new Unfit(StoreRefusal.Reason.WRONG_TYPE);
        return Cell.of(stored);
    }

    /**
     * Stored form of a value that the save sets by itself. The value is an answer text; a plain number or date column has its
     * own spelling for yes, no and midnight. Nobody can edit this copy, so a character that an older column does not know must
     * not stop the save.
     */
    Cell copy(String value) throws Unfit {
        String text = value;
        if (codec == Codec.INTEGER && value != null && (value.equals("true") || value.equals("false"))) text = value.equals("true") ? "1" : "0";
        if (codec == Codec.TIMESTAMP && value != null && AnswerText.isDate(value)) text = value + MIDNIGHT;
        return write(Answer.of(text == null ? null : supported(text)));
    }

    /** Whether the column holds this text without leaving out or replacing a character. */
    boolean holdsWhole(String text) {
        try {
            write(Answer.of(text));
            return true;
        } catch (Unfit unfit) {
            return false;
        }
    }

    /** What an unanswered question becomes in a new record. */
    Cell unset() throws Unfit {
        return empty(field.unset(), true);
    }

    /** Stored form of an answer. Only a new row can have questions that were never answered; in a copied one an empty answer was emptied. */
    Cell cell(Answer answer, boolean isNew) throws Unfit {
        return isNew && (answer == null || answer.state() == State.NULL) ? unset() : write(answer);
    }

    /** Whether {@code stored} is exactly what the rules of this column make of {@code sent}. */
    boolean makes(Answer sent, Answer stored, boolean isNew) {
        Cell cell;
        try {
            cell = cell(sent == null ? Answer.NULL : sent, isNew);
        } catch (Unfit neverWritten) {
            return false;
        }
        if (cell.present()) return reads(cell.text(), stored);
        if (child) return stored == null || !stored.isRecorded();
        // The package leaves the column to the database. Only what an expression gives cannot be known here, such as the current time.
        return !column.initial().isKnown() || reads(column.initial().text(), stored);
    }

    private boolean reads(String written, Answer stored) {
        Answer expected = read(written);
        if (!expected.isRecorded()) return stored == null || !stored.isRecorded();
        return stored != null && expected.state() == stored.state() && (expected.equals(stored) || stores(column, expected.text(), stored.text()));
    }

    /** A CHAR column drops the blanks at the end, and only those. Every other white space of an answer is stored or refused. */
    private String withoutPadding(String text) {
        if (text == null || !column.type().equals("char")) return text;
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == ' ') end--;
        return text.substring(0, end);
    }

    private String encode(String text) throws Unfit {
        return switch (codec) {
            case FLAG -> text.equals("true") ? "1" : "0";
            case FLAG_TEXT -> text.equals("true") ? field.yes() : field.no();
            case TEXT, DATE, OPAQUE -> text;
            case CODE, INTEGER -> column.kind() == Kind.TEXT ? text : whole(text).toString();
            case DECIMAL -> column.kind() == Kind.INTEGER ? whole(text).toString() : text;
            case TIMESTAMP -> question.type() == Question.Type.DATE ? text + MIDNIGHT : moment(text);
            case DATE_TEXT -> question.type() == Question.Type.DATE ? LocalDate.parse(text).format(pattern()) : text;
            case TIME -> column.kind() == Kind.TEXT ? text : clock(text);
        };
    }

    private static String moment(String text) throws Unfit {
        if (!MOMENT.matcher(text).matches() || !AnswerText.isDate(text.substring(0, 10))) throw new Unfit(StoreRefusal.Reason.WRONG_TYPE);
        return text.substring(0, 10) + " " + clock(text.substring(11));
    }

    private static BigInteger whole(String text) throws Unfit {
        try {
            return new BigDecimal(text).toBigIntegerExact();
        } catch (ArithmeticException | NumberFormatException notWhole) {
            throw new Unfit(StoreRefusal.Reason.WRONG_TYPE);
        }
    }

    private static String clock(String text) throws Unfit {
        try {
            if (!CLOCK.matcher(text).matches()) throw new Unfit(StoreRefusal.Reason.WRONG_TYPE);
            return LocalTime.parse(text.indexOf(':') == 1 ? "0" + text : text).format(DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT));
        } catch (DateTimeException invalid) {
            throw new Unfit(StoreRefusal.Reason.WRONG_TYPE);
        }
    }

    private void checkFits(String stored) throws Unfit {
        switch (column.kind()) {
            case INTEGER -> {
                if (!INTEGER.matcher(stored).matches()) throw new Unfit(StoreRefusal.Reason.WRONG_TYPE);
                if (!column.holds(new BigInteger(stored))) throw new Unfit(StoreRefusal.Reason.OUT_OF_RANGE);
            }
            case DECIMAL, FLOAT -> checkNumber(AnswerText.decimal(stored).orElseThrow(() -> new Unfit(StoreRefusal.Reason.WRONG_TYPE)));
            case TEXT -> checkText(stored);
            case DATE -> {
                if (!AnswerText.isDate(stored)) throw new Unfit(StoreRefusal.Reason.WRONG_TYPE);
            }
            default -> { }
        }
    }

    private void checkNumber(BigDecimal value) throws Unfit {
        BigDecimal plain = value.stripTrailingZeros();
        boolean fits = column.scale() < 0 || plain.scale() <= column.scale() && plain.precision() - plain.scale() <= column.precision() - column.scale();
        if (fits && column.type().equals("double")) fits = Double.isFinite(value.doubleValue()) && new BigDecimal(Double.toString(value.doubleValue())).compareTo(value) == 0;
        if (fits && column.type().equals("float")) fits = Float.isFinite(value.floatValue()) && new BigDecimal(Float.toString(value.floatValue())).compareTo(value) == 0;
        if (!fits) throw new Unfit(StoreRefusal.Reason.OUT_OF_RANGE);
    }

    private void checkText(String stored) throws Unfit {
        long size = switch (column.charset() == null ? "" : column.charset()) {
            case "latin1" -> encodedLength(stored, Charset.forName("windows-1252"));
            case "ascii" -> encodedLength(stored, StandardCharsets.US_ASCII);
            case "utf8", "utf8mb3" -> {
                if (stored.codePoints().anyMatch(Character::isSupplementaryCodePoint)) throw new Unfit(StoreRefusal.Reason.UNSUPPORTED_CHARACTER);
                yield stored.getBytes(StandardCharsets.UTF_8).length;
            }
            default -> stored.getBytes(StandardCharsets.UTF_8).length;
        };
        var tooLong = tooLong(stored.codePointCount(0, stored.length()), size);
        if (tooLong != null) throw new Unfit(StoreRefusal.Reason.TOO_LONG, tooLong);
    }

    /** Whether every text of so many characters fits, whatever characters it has. */
    boolean holdsAny(int length) {
        int widest = switch (column.charset() == null ? "" : column.charset()) {
            case "latin1", "ascii" -> 1;
            case "utf8", "utf8mb3" -> 3;
            default -> 4;
        };
        return column.kind() != Kind.TEXT || tooLong(length, (long) length * widest) == null;
    }

    /** The text with a question mark for every character that this column cannot hold. */
    String supported(String text) {
        if (column.kind() != Kind.TEXT) return text;
        IntPredicate holds = switch (column.charset() == null ? "" : column.charset()) {
            case "latin1" -> encodable(Charset.forName("windows-1252"));
            case "ascii" -> encodable(StandardCharsets.US_ASCII);
            case "utf8", "utf8mb3" -> Character::isBmpCodePoint;
            default -> _ -> true;
        };
        return text.codePoints().mapToObj(each -> holds.test(each) ? Character.toString(each) : "?").collect(Collectors.joining());
    }

    private static IntPredicate encodable(Charset charset) {
        var encoder = charset.newEncoder();
        return each -> encoder.canEncode(Character.toString(each));
    }

    private static long encodedLength(String text, Charset charset) throws Unfit {
        if (!charset.newEncoder().canEncode(text)) throw new Unfit(StoreRefusal.Reason.UNSUPPORTED_CHARACTER);
        return text.getBytes(charset).length;
    }

    /** The limit that the text exceeds, in characters when it has more than the column and the package allow. Null when it fits. */
    private StoreRefusal.Size tooLong(long textCharacters, long textBytes) {
        long mostCharacters = least(column.characters(), characters);
        long mostBytes = least(column.bytes(), bytes);
        if (textCharacters > mostCharacters) return new StoreRefusal.Size(textCharacters, mostCharacters, false);
        return textBytes > mostBytes ? new StoreRefusal.Size(textBytes, mostBytes, true) : null;
    }

    /** A limit of 0 is none. */
    private static long least(long one, long two) {
        return Math.min(one == 0 ? Long.MAX_VALUE : one, two == 0 ? Long.MAX_VALUE : two);
    }

    private boolean keeps(Answer written, Answer read) {
        if (read.equals(Answer.of(withoutPadding(written.text())))) return true;
        if (read.state() != State.VALUE) return false;
        if (codec == Codec.TIME || codec == Codec.TIMESTAMP) return true;
        return question.type() == Question.Type.DECIMAL && AnswerText.decimal(written.text()).orElseThrow().compareTo(new BigDecimal(read.text())) == 0;
    }

    /** Whether the database holds what was written, although it may print a number or a time with more digits. */
    static boolean stores(Column column, String written, String stored) {
        if (written == null || stored == null) return written == null && stored == null;
        return switch (column.kind()) {
            case INTEGER, DECIMAL, FLOAT -> AnswerText.isDecimal(written) && AnswerText.isDecimal(stored) && new BigDecimal(written).compareTo(new BigDecimal(stored)) == 0;
            case DATETIME, TIME -> withoutFraction(written).equals(withoutFraction(stored));
            default -> written.equals(stored);
        };
    }

    static String withoutFraction(String clock) {
        return FRACTION.matcher(clock).replaceFirst("$1");
    }

    /** A date that must exist has no value that says "not answered": the zero date reads like a wrong answer. Without a rule the answer is required. */
    private boolean needsAnswer(String rule) {
        return rule == null && !child && !column.nullable() && (column.kind() == Kind.DATE || column.kind() == Kind.DATETIME || column.kind() == Kind.TIME);
    }

    private Cell empty(String rule, boolean unset) throws Unfit {
        if (needsAnswer(rule)) throw new Unfit(StoreRefusal.Reason.CANNOT_BE_EMPTY);
        try {
            return emptied(rule, unset);
        } catch (StorageMismatch checkedWhenBound) {
            throw new IllegalStateException(checkedWhenBound);
        }
    }

    private Cell emptied(String rule, boolean unset) throws StorageMismatch {
        boolean text = column.kind() == Kind.TEXT;
        String chosen = rule != null ? rule : usualRule(unset, text);
        return switch (chosen) {
            case "remove", "absent" -> {
                if (chosen.equals("remove") && !child) throw mismatch("has no row to remove for");
                yield Cell.ABSENT;
            }
            case "null" -> {
                if (!column.nullable()) throw mismatch("cannot be NULL for");
                yield Cell.NULL;
            }
            case "blank" -> {
                if (!text) throw mismatch("cannot be blank for");
                yield Cell.of("");
            }
            case "zero" -> {
                if (codec == Codec.FLAG_TEXT) yield Cell.of(field.no());
                if (!text && column.kind() != Kind.INTEGER && column.kind() != Kind.DECIMAL && column.kind() != Kind.FLOAT) throw mismatch("cannot be zero for");
                yield Cell.of("0");
            }
            default -> throw mismatch("cannot be NULL, so the package has to state unset and cleared for");
        };
    }

    private String usualRule(boolean unset, boolean text) {
        if (child) return unset ? "absent" : "remove";
        boolean isYesNo = question.type() == Question.Type.BOOLEAN;
        if (text && !isYesNo && !(unset && column.nullable())) return "blank";
        if (column.nullable()) return "null";
        // A number or a mark that must exist cannot say "not answered", and a No that nobody has chosen would be a wrong answer. The package has to choose.
        return "undeclared";
    }

    private boolean same(String stored, String expected) {
        return expected != null && (field.ignoreCase() ? stored.equalsIgnoreCase(expected) : stored.equals(expected));
    }

    private DateTimeFormatter pattern() {
        String format = field.format() == null || field.format().equals("typed") ? "yyyy-MM-dd" : field.format();
        return DateTimeFormatter.ofPattern(format.replace('y', 'u'), Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    }

    /** The stored text of a date that was read although its day or month has one digit, null for any other. */
    String oneDigitText(String stored) {
        return stored != null && field.oneDigit() && ONE_DIGIT.matcher(stored).find() && iso(stored) != null ? stored : null;
    }

    private String iso(String stored) {
        String full = field.oneDigit() ? ONE_DIGIT.matcher(stored).replaceAll("0$0") : stored;
        try {
            LocalDate date = LocalDate.parse(full, pattern());
            return date.format(pattern()).equals(full) ? date.toString() : null;
        } catch (DateTimeException other) {
            return null;
        }
    }
}
