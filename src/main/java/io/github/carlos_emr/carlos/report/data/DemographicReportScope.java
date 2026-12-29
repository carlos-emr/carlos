/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.report.data;

import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.utility.MariaDbSqlParser;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.AllColumns;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.util.TablesNamesFinder;

/** Limits patient-restricted QBE reports to rows with demonstrable patient ownership. */
final class DemographicReportScope {
    private DemographicReportScope() {
    }

    /** Whether each returned row represents exactly one physical demographic. */
    static boolean hasIndependentlyScopedDemographicRows(String sql) {
        try {
            Statement parsed = MariaDbSqlParser.parse(sql);
            if (!(parsed instanceof PlainSelect select) || !(select.getFromItem() instanceof Table table)
                    || !(AsciiStrings.equalsIgnoreCase("demographic", table.getName())
                         || AsciiStrings.equalsIgnoreCase("`demographic`", table.getName()))
                    || select.getJoins() != null || select.getWithItemsList() != null
                    || select.getGroupBy() != null || select.getHaving() != null || select.getLimit() != null
                    || select.getOffset() != null || select.getFetch() != null) {
                return false;
            }
            for (var item : select.getSelectItems()) {
                if (!(item.getExpression() instanceof Column || item.getExpression() instanceof AllColumns)) {
                    return false;
                }
            }
            if (select.getOrderByElements() != null && select.getOrderByElements().stream()
                    .anyMatch(order -> !(order.getExpression() instanceof Column))) {
                return false;
            }
            var visitor = new QueryBlockCounter();
            visitor.getTables((Statement) select);
            return visitor.count == 1;
        } catch (JSQLParserException | RuntimeException _) {
            return false;
        }
    }

    private static final class QueryBlockCounter extends TablesNamesFinder<Void> {
        private int count;

        @Override
        public <S> Void visit(PlainSelect select, S context) {
            count++;
            return super.visit(select, context);
        }
    }
}
