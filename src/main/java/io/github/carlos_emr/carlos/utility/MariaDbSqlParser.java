/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import java.util.BitSet;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeoutException;

import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParser;
import net.sf.jsqlparser.parser.CCJSqlParserConstants;
import net.sf.jsqlparser.parser.CCJSqlParserTokenManager;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.parser.SimpleCharStream;
import net.sf.jsqlparser.parser.StringProvider;
import net.sf.jsqlparser.parser.Token;
import net.sf.jsqlparser.parser.TokenMgrException;
import net.sf.jsqlparser.parser.feature.Feature;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.Statements;

/**
 * The one way CARLOS parses SQL with JSqlParser. Do not call {@link CCJSqlParserUtil} directly.
 *
 * <p>CARLOS's SQL checks (reports, the CDS admission guard, the patient scope of a report) decide on
 * what the parser returns, so it has to be the whole statement MariaDB will run, or a refusal.
 * JSqlParser 5.4 alone does not promise that: when its lexer cannot read some text, several lookahead
 * methods catch the error and the caller is handed only the part before it. MariaDB reads
 * {@code $$} as a name, so a check could pass {@code SELECT a} while the database ran
 * {@code SELECT a $$ FROM other_table}.</p>
 *
 * <p>The library itself is unmodified. This class overrides its public extension points and never
 * changes the SQL text, so positions in the parsed statement still point into the caller's SQL.</p>
 */
public final class MariaDbSqlParser {

    /**
     * Words 5.4 reserves for other databases' statements. MariaDB accepts each as a bare name, except
     * {@code CONVERT}: there 5.4 expects the type first, so it took {@code NOW()} in {@code CONVERT(NOW(), CHAR)}
     * for a type and no check saw the call. As a name, {@code CONVERT} is a function like any other.
     */
    private static final BitSet PLAIN_NAMES = kinds(
            CCJSqlParserConstants.K_CONVERT, CCJSqlParserConstants.K_CSV, CCJSqlParserConstants.K_ERRORS,
            CCJSqlParserConstants.K_FBV, CCJSqlParserConstants.K_FILE, CCJSqlParserConstants.K_IMPORT,
            CCJSqlParserConstants.K_PREWHERE, CCJSqlParserConstants.K_RETURNS, CCJSqlParserConstants.K_SAFE_CONVERT,
            CCJSqlParserConstants.K_SCRIPT, CCJSqlParserConstants.K_SETTINGS, CCJSqlParserConstants.K_STATEMENT,
            CCJSqlParserConstants.K_TRY_CONVERT, CCJSqlParserConstants.K_VERIFY);

    /** What may follow a type word when it starts a typed literal such as {@code DATE '2026-01-31'}. */
    private static final BitSet LITERALS = kinds(
            CCJSqlParserConstants.S_CHAR_LITERAL, CCJSqlParserConstants.S_LONG, CCJSqlParserConstants.S_DOUBLE);

    static {
        // 5.4 splits a quoted column name at its dots: `Dr. Name` became column " Name" of table "Dr", and
        // "10.0.0.1" could not be read. The library reads this switch, its own, for every quoted name.
        System.setProperty("SPLIT_NAMES_ON_DELIMITER", "false");
    }

    private MariaDbSqlParser() {
    }

    /**
     * Parses one statement. Semicolons may follow it, nothing else.
     *
     * @param sql the statement
     * @return the parsed statement, covering all of {@code sql}
     * @throws JSQLParserException when any part of the text cannot be read as MariaDB reads it
     */
    public static Statement parse(String sql) throws JSQLParserException {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            return parseWhole(sql, parser -> CCJSqlParserUtil.parseStatement(parser, executor));
        } finally {
            executor.shutdown();
        }
    }

    /**
     * Parses every statement of {@code sql} on the caller's executor, which is left open.
     *
     * @param sql one or more statements
     * @param executor runs the parse, so the parser's own time limit can interrupt it
     * @return the parsed statements, covering all of {@code sql}
     * @throws JSQLParserException when any part of the text cannot be read as MariaDB reads it
     */
    public static Statements parseStatements(String sql, ExecutorService executor) throws JSQLParserException {
        return parseWhole(sql, parser -> CCJSqlParserUtil.parseStatements(parser, executor));
    }

    private interface Pass<T> {
        T run(CCJSqlParser parser) throws JSQLParserException;
    }

    /** The two passes of {@link CCJSqlParserUtil#parse}: the fast grammar, then the full one if nesting allows. */
    private static <T> T parseWhole(String sql, Pass<T> pass) throws JSQLParserException {
        if (sql == null || sql.isEmpty()) {
            throw new JSQLParserException("SQL statement must not be null or empty.");
        }
        Parser fast = new Parser(sql);
        try {
            return fast.readAll(false, pass);
        } catch (JSQLParserException ex) {
            Throwable cause = ex.getCause();
            boolean stopped = cause instanceof InterruptedException || cause instanceof TimeoutException
                    || cause instanceof CancellationException;
            if (stopped || CCJSqlParserUtil.getNestingDepth(sql) > fast.getAsInt(Feature.allowedNestingDepth)) {
                throw ex;
            }
            return new Parser(sql).readAll(true, pass);
        }
    }

    private static BitSet kinds(int... kinds) {
        BitSet set = new BitSet();
        for (int kind : kinds) {
            set.set(kind);
        }
        return set;
    }

    private static final class Parser extends CCJSqlParser {
        private final Lexer lexer;

        Parser(String sql) {
            super(new StringProvider(sql));
            lexer = new Lexer(sql);
            ReInit(lexer);
        }

        <T> T readAll(boolean complex, Pass<T> pass) throws JSQLParserException {
            T parsed = pass.run(withAllowComplexParsing(complex));
            try {
                requireEndOfText();
                refuseConstructsNoCheckCanSee();
            } catch (TokenMgrException unread) {
                throw new JSQLParserException(unread);
            }
            return parsed;
        }

        /** {@code Statement()} stops at the first separator and says nothing about the text after it. */
        private void requireEndOfText() {
            Token next = getNextToken();
            while (next.kind == CCJSqlParserConstants.ST_SEMICOLON) {
                next = getNextToken();
            }
            if (next.kind != CCJSqlParserConstants.EOF) {
                throw refusal("The text continues after the statement");
            }
        }

        /**
         * Refuses three constructs 5.3 could not parse. 5.4 parses them but keeps what is written
         * there (a function call, a subquery, a file name) where a {@code TablesNamesFinder} never
         * looks. Refusing them here covers every check at once. Having one check look inside is not
         * enough: the next one still would not see it.
         */
        private void refuseConstructsNoCheckCanSee() {
            for (Token token = lexer.first; token != null && token.next != null; token = token.next) {
                int next = token.next.kind;
                boolean unseen = switch (token.kind) {
                    case CCJSqlParserConstants.K_FOR -> next == CCJSqlParserConstants.K_SYSTEM_TIME;
                    case CCJSqlParserConstants.K_INTO -> next == CCJSqlParserConstants.K_OUTFILE
                            || next == CCJSqlParserConstants.K_DUMPFILE;
                    case CCJSqlParserConstants.K_AGAINST -> next == CCJSqlParserConstants.OPENING_BRACKET
                            && !isPlainSearchText(token.next.next);
                    default -> false;
                };
                if (unseen) {
                    throw refusal("The statement holds text that cannot be checked");
                }
            }
        }

        /** One string or one {@code ?}, then perhaps a search modifier: all that 5.3 read in AGAINST. */
        private static boolean isPlainSearchText(Token text) {
            if (text == null || text.next == null
                    || (text.kind != CCJSqlParserConstants.S_CHAR_LITERAL && !text.image.equals("?"))) {
                return false;
            }
            Token after = text.next;
            // The lexer reads a whole modifier, IN BOOLEAN MODE for one, as a single token.
            boolean modifier = after.image.length() > 5 && after.next != null
                    && (AsciiStrings.equalsIgnoreCase("in ", after.image.substring(0, 3))
                    || AsciiStrings.equalsIgnoreCase("with ", after.image.substring(0, 5)));
            return (modifier ? after.next : after).kind == CCJSqlParserConstants.CLOSING_BRACKET;
        }

        /**
         * 5.4 takes a bare type word ({@code uuid}, {@code map}, {@code enum}) for the start of a typed
         * literal whatever follows it, which loses every column and alias of that name.
         */
        @Override
        protected boolean isImplicitCastAhead() {
            int first = getToken(1).kind;
            if (first == CCJSqlParserConstants.K_BINARY) {
                return getToken(2).kind == CCJSqlParserConstants.S_CHAR_LITERAL; // BINARY 'text', as 5.3 read it
            }
            if (!super.isImplicitCastAhead()) {
                return false;
            }
            int second = getToken(2).kind;
            return first != CCJSqlParserConstants.DATA_TYPE || second == CCJSqlParserConstants.OPENING_BRACKET
                    || LITERALS.get(second);
        }
    }

    private static final class Lexer extends CCJSqlParserTokenManager {
        private TokenMgrException failure;
        private Token first;

        Lexer(String sql) {
            super(new SimpleCharStream(new StringProvider(sql), 1, 1));
        }

        /**
         * Reads the next token, or fails. 5.4's lookahead catches a lexer error and asks again, and the
         * lexer then answers "end of text", so a failure here is raised again on every later call.
         */
        @Override
        public Token getNextToken() {
            if (failure != null) {
                throw failure;
            }
            try {
                Token token = readAsMariaDbDoes();
                if (first == null) {
                    first = token;
                }
                return token;
            } catch (TokenMgrException unread) {
                failure = unread;
                throw unread;
            }
        }

        private Token readAsMariaDbDoes() {
            Token token = super.getNextToken();
            requireSameEnd(token);
            while (token.kind == CCJSqlParserConstants.ST_SEMICOLON && token.image.isBlank()) {
                token = super.getNextToken(); // two blank lines end a statement for JSqlParser only
                requireSameEnd(token);
            }
            if (PLAIN_NAMES.get(token.kind)) {
                token.kind = CCJSqlParserConstants.S_IDENTIFIER;
            }
            return token;
        }

        /** Refuses a token or comment that MariaDB would end somewhere else, which could hide what follows. */
        private static void requireSameEnd(Token token) {
            boolean same = switch (token.kind) {
                case CCJSqlParserConstants.EOF -> true;
                case CCJSqlParserConstants.ST_SEMICOLON -> token.image.equals(";") || token.image.isBlank();
                case CCJSqlParserConstants.S_CHAR_LITERAL, CCJSqlParserConstants.S_QUOTED_IDENTIFIER ->
                        isOneMariaDbLiteral(token.image);
                default -> token.image.indexOf('#') < 0; // a comment to the end of the line in MariaDB
            };
            for (Token comment = token.specialToken; same && comment != null; comment = comment.specialToken) {
                same = isMariaDbComment(comment.image);
            }
            if (!same) {
                throw refusal("The text is not read the same way by MariaDB");
            }
        }

        /** MariaDB has no {@code $$..$$} or {@code q'[..]'} strings, and a backslash escapes a quote. */
        private static boolean isOneMariaDbLiteral(String image) {
            int open = 0;
            while (open < image.length() && "'\"`".indexOf(image.charAt(open)) < 0) {
                open++;
            }
            if (open == image.length() || image.charAt(0) == '$') {
                return false;
            }
            char quote = image.charAt(open);
            for (int i = open + 1; i < image.length(); i++) {
                char c = image.charAt(i);
                if (c == '\\' && quote != '`') {
                    i++;
                } else if (c == quote) {
                    if (i == image.length() - 1) {
                        return true;
                    }
                    if (image.charAt(++i) != quote) {
                        return false;
                    }
                }
            }
            return false;
        }

        /** Not executable, not nested, and {@code --} only when a space or a line end follows it. */
        private static boolean isMariaDbComment(String image) {
            if (image.startsWith("/*")) {
                return !image.startsWith("/*!") && !image.startsWith("/*M!")
                        && image.indexOf("*/", 2) == image.length() - 2;
            }
            return image.startsWith("--") && (image.length() == 2 || image.charAt(2) <= ' ');
        }
    }

    /** Carries no SQL text: it can hold patient data. */
    private static TokenMgrException refusal(String reason) {
        return new TokenMgrException(reason, TokenMgrException.LEXICAL_ERROR);
    }
}
