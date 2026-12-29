/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.expression.UserVariable;
import net.sf.jsqlparser.parser.CCJSqlParserConstants;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.util.TablesNamesFinder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The parsed statement must be the whole statement MariaDB runs, or a refusal. Each refused statement
 * was run on MariaDB, which either read past the point where JSqlParser stopped or read the text
 * differently.
 */
@Tag("unit")
class MariaDbSqlParserUnitTest {

    @ParameterizedTest
    @ValueSource(strings = {
            // MariaDB reads $$ as a name; the 5.4 lexer fails there and its lookahead hides the error
            "SELECT a, b $$ FROM other_table",
            "SELECT a FROM t $$ JOIN other_table",
            "SELECT a FROM t WHERE b = 1 $$",
            "SELECT a FROM t 'unfinished",
            "SELECT a FROM t `unfinished"})
    void shouldRefuseTheStatement_whenTheLexerCannotReadAllOfIt(String sql) {
        assertThatThrownBy(() -> MariaDbSqlParser.parse(sql)).isInstanceOf(JSQLParserException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\n\n\n", "\n\n\n\n\n\n\n", "\r\n\n\n\n", "\r\n\r\n\r\n"})
    void shouldReadOnToTheEnd_whenBlankLinesSplitTheStatement(String blankLines) throws Exception {
        Statement parsed = MariaDbSqlParser.parse("SELECT a FROM t" + blankLines + "JOIN other_table");

        assertThat(new TablesNamesFinder<Void>().getTables(parsed)).containsExactlyInAnyOrder("t", "other_table");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT a FROM t\n/\nJOIN other_table",
            "SELECT a FROM t\ngo\nJOIN other_table",
            "SELECT a FROM t; SELECT b FROM other_table"})
    void shouldRefuseTheStatement_whenTextFollowsASeparator(String sql) {
        assertThatThrownBy(() -> MariaDbSqlParser.parse(sql)).isInstanceOf(JSQLParserException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT $$ , f() , $$ FROM t",
            "SELECT q'[ ' , f() , ' ]' FROM t",
            "SELECT 'a\\' , f() , ' FROM t",
            "SELECT 1 /*! , f() */ FROM t",
            "SELECT 1 /*M! , f() */ FROM t",
            "SELECT 1 /* /* */ , f() /* */ */ FROM t",
            "SELECT 1 --f()\n FROM t",
            "SELECT a#b\n FROM t"})
    void shouldRefuseTheStatement_whenMariaDbEndsATokenElsewhere(String sql) {
        assertThatThrownBy(() -> MariaDbSqlParser.parse(sql)).isInstanceOf(JSQLParserException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT a FROM t WHERE MATCH(a) AGAINST (f())",
            "SELECT a FROM t WHERE MATCH(a) AGAINST ('x' || f())",
            "SELECT a FROM t WHERE MATCH(a) AGAINST ((SELECT b FROM other_table) IN BOOLEAN MODE)",
            "SELECT a FROM t FOR SYSTEM_TIME AS OF f()",
            "SELECT a FROM t INTO OUTFILE '/tmp/x'",
            "SELECT a INTO DUMPFILE '/tmp/x' FROM t",
            // 5.4 reads a column named BINARY here, with the alias hidden or f
            "SELECT BINARY hidden FROM t",
            "SELECT a, BINARY f(b) FROM t",
            "SELECT COUNT(BINARY f(a)) FROM t"})
    void shouldRefuseTheStatement_whenItHoldsTextNoTableFinderVisits(String sql) {
        assertThatThrownBy(() -> MariaDbSqlParser.parse(sql)).isInstanceOf(JSQLParserException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT a FROM t WHERE MATCH(a) AGAINST ('x')",
            "SELECT a FROM t WHERE MATCH(a) AGAINST (? IN BOOLEAN MODE)",
            "SELECT a FROM t WHERE MATCH(a) AGAINST ('x' WITH QUERY EXPANSION)",
            "SELECT a, 'it''s', 'c:\\\\' FROM t -- a comment",
            "SELECT /* note */ a FROM t;\n",
            "SELECT a FROM t WHERE b = DATE '2026-01-31' AND c = BINARY 'x'",
            "SELECT REPLACE(a, \".\", \"\") FROM t WHERE a <> \"10.0.0.1\"",
            "WITH \"patients\" AS (SELECT a FROM t) SELECT a FROM patients"})
    void shouldParseTheStatement_withTextBothReadTheSameWay(String sql) throws Exception {
        assertThat(MariaDbSqlParser.parse(sql)).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"uuid", "map", "enum", "bool", "number", "settings", "statement", "script",
            "import", "errors", "csv", "verify", "returns", "fbv", "prewhere", "file", "top", "prior", "struct",
            "connect_by_root", "sel"})
    void shouldReadTheWordAsAName_forWordsMariaDbDoesNotReserve(String word) throws Exception {
        String sql = "SELECT " + word + ", t." + word + ", MAX(" + word + ") AS " + word
                + " FROM t WHERE " + word + " = 1 GROUP BY " + word + " ORDER BY " + word;

        assertThat(MariaDbSqlParser.parse(sql).toString()).isEqualToIgnoringCase(sql);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // JSqlParser alone takes f() in CONVERT(f(), CHAR) for a data type, and splits a name at its dots
            "SELECT CONVERT(f(), CHAR) FROM t",
            "SELECT CONVERT(CONVERT(f(a), BINARY) USING utf8mb4) FROM t",
            "SELECT CONVERT(CONCAT(a, b) USING utf8mb4), t.convert FROM t",
            "SELECT a, sql_buffer_result(b), COUNT(DISTINCT sql_buffer_result(a)) FROM t",
            "SELECT a AS `Dr. Name` FROM t ORDER BY `Dr. Name`",
            "SELECT a FROM t GROUP BY `.`, \"10.0.0.1\""})
    void shouldKeepEveryWord_whenTheStatementIsWrittenOut(String sql) throws Exception {
        assertThat(MariaDbSqlParser.parse(sql).toString()).isEqualTo(sql);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT CONVERT((SELECT b FROM other_table), CHAR) FROM t",
            "SELECT CONVERT((SELECT b FROM other_table) USING utf8mb4) FROM t"})
    void shouldFindTheTable_whenAConversionReadsIt(String sql) throws Exception {
        assertThat(new TablesNamesFinder<Void>().getTables(MariaDbSqlParser.parse(sql)))
                .containsExactlyInAnyOrder("t", "other_table");
    }

    /** 5.4's own finder looks at none of these parts, so a check built on it misses whatever they hold. */
    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT %s IS UNKNOWN FROM t",
            "SELECT a LIKE 'x' ESCAPE %s FROM t",
            "SELECT a LIKE BINARY %s FROM t",
            "SELECT SUBSTRING(a FROM %s) FROM t",
            "SELECT SUBSTR(a FROM 1 FOR %s) FROM t",
            "SELECT GROUP_CONCAT(a ORDER BY %s) FROM t",
            "SELECT GROUP_CONCAT(a SEPARATOR %s) FROM t",
            "SELECT GROUP_CONCAT(a LIMIT %s) FROM t",
            "SELECT GROUP_CONCAT(a LIMIT %s) OVER () FROM t",
            "SELECT RANK() OVER (PARTITION BY %s) FROM t",
            "SELECT JSON_OBJECTAGG(a, %s) FROM t",
            "SELECT JSON_ARRAYAGG(a ORDER BY %s) FROM t",
            "SELECT JSON_ARRAYAGG(a) OVER (PARTITION BY %s) FROM t",
            "SELECT JSON_ARRAYAGG(a) OVER (ORDER BY %s) FROM t",
            "SELECT TOP (%s) a FROM t",
            "SELECT (WITH c AS (SELECT %s) VALUES (1)) FROM t"})
    void shouldVisitTheWholeExpression_whereTheLibraryDoesNotLook(String sql) throws Exception {
        assertThat(visited(sql.formatted("f(hidden, @@v, (SELECT 1 FROM other_table))")))
                .contains("f", "hidden", "@@v", "other_table");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT JSON_OBJECTAGG(hidden, a) FROM t",
            "SELECT a FROM t WHERE MATCH(hidden) AGAINST ('x')",
            "SELECT a FROM t JOIN u USING (hidden)",
            "SELECT a FROM (t JOIN u USING (hidden))",
            "SELECT BINARY(hidden) FROM t"})
    void shouldVisitTheColumn_whereTheLibraryDoesNotLook(String sql) throws Exception {
        assertThat(visited(sql)).contains("hidden");
    }

    /** MariaDB reads these before the first column. 5.4 took the last word for a column, the next name for its alias. */
    @ParameterizedTest
    @ValueSource(strings = {"HIGH_PRIORITY", "sql_big_result", "SQL_SMALL_RESULT", "SQL_BUFFER_RESULT", "ALL ALL",
            "DISTINCT HIGH_PRIORITY", "SQL_CACHE SQL_BIG_RESULT", "STRAIGHT_JOIN HIGH_PRIORITY /* note */ ALL"})
    void shouldVisitTheFirstColumn_whateverOptionsPrecedeIt(String options) throws Exception {
        assertThat(visited("SELECT " + options + " hidden FROM t")).contains("hidden");
        assertThat(visited("SELECT " + options + " f(a) FROM t")).contains("f");
    }

    /** A library upgrade that gives one more word its own meaning would hide a stored function of that name. */
    @Test
    void shouldVisitTheCall_forEveryWordOfTheGrammar() {
        // MariaDB calls no stored function here either: it reads an option, an operator, a query or a built-in
        Set<String> neverStoredFunctions = Set.of("all", "distinct", "distinctrow", "exists", "high_priority",
                "json_array", "json_arrayagg", "json_object", "not", "select", "sql_cache", "sql_calc_found_rows",
                "sql_no_cache", "table", "trim", "unique", "values");
        Set<String> unseen = new TreeSet<>();
        for (String token : CCJSqlParserConstants.tokenImage) {
            if (!token.startsWith("<K_")) {
                continue;
            }
            String word = token.substring(3, token.length() - 1).toLowerCase(Locale.ROOT);
            for (String query : List.of("SELECT %s(a) FROM t", "SELECT (%s(a)) FROM t", "SELECT COUNT(%s(a)) FROM t")) {
                try {
                    if (!visited(query.formatted(word)).contains(word)) {
                        unseen.add(word);
                    }
                } catch (JSQLParserException refused) {
                    // a refused query passes no check
                }
            }
        }
        assertThat(unseen).isSubsetOf(neverStoredFunctions);
    }

    private static Set<String> visited(String sql) throws JSQLParserException {
        Set<String> names = new HashSet<>();
        names.addAll(new MariaDbSqlParser.TableFinder() {
            @Override
            public <S> Void visit(Function function, S context) {
                names.add(function.getName());
                return super.visit(function, context);
            }

            @Override
            public <S> Void visit(Column column, S context) {
                names.add(column.getFullyQualifiedName());
                return super.visit(column, context);
            }

            @Override
            public <S> Void visit(UserVariable variable, S context) {
                names.add(variable.toString());
                return super.visit(variable, context);
            }
        }.getTables(MariaDbSqlParser.parse(sql)));
        return names;
    }

    @Test
    void shouldParseEveryStatement_onTheCallersExecutor() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            assertThat(MariaDbSqlParser.parseStatements("SELECT a FROM t; DELETE FROM u;", executor)).hasSize(2);
            assertThatThrownBy(() -> MariaDbSqlParser.parseStatements("SELECT a FROM t; DELETE $$ FROM u", executor))
                    .isInstanceOf(JSQLParserException.class);
            assertThat(executor.isShutdown()).isFalse();
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void shouldLeaveTheSqlOutOfTheMessage_whenItIsRefused() {
        assertThatThrownBy(() -> MariaDbSqlParser.parse("SELECT a FROM t WHERE b = 'FAKE-NAME' INTO OUTFILE '/tmp/x'"))
                .isInstanceOf(JSQLParserException.class)
                .hasMessageNotContaining("FAKE-NAME");
    }

    @Test
    void shouldRefuseTheStatement_whenThereIsNone() {
        assertThatThrownBy(() -> MariaDbSqlParser.parse(null)).isInstanceOf(JSQLParserException.class);
        assertThatThrownBy(() -> MariaDbSqlParser.parse("")).isInstanceOf(JSQLParserException.class);
    }

    /** A check that uses the library's parser or table finder itself would miss the rules above. */
    @Test
    void shouldBeTheOnlyCaller_ofTheLibraryParserAndTableFinder() throws IOException {
        Path sources = Path.of("src/main/java");
        Set<String> callers;
        try (Stream<Path> files = Files.walk(sources)) {
            callers = files.filter(file -> file.toString().endsWith(".java")).filter(file -> {
                try {
                    String code = Files.readString(file);
                    return code.contains("CCJSqlParserUtil.parse") || code.contains("CCJSqlParserUtil.newParser")
                            || code.contains("new CCJSqlParser(") || code.contains("TablesNamesFinder");
                } catch (IOException unreadable) {
                    throw new java.io.UncheckedIOException(unreadable);
                }
            }).map(file -> file.getFileName().toString()).collect(Collectors.toSet());
        }
        assertThat(callers).containsExactly("MariaDbSqlParser.java");
    }
}
