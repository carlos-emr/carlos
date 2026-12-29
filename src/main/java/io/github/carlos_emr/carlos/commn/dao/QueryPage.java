// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.commn.dao;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.List;
import java.util.regex.Pattern;

/** Bounded rows and total for the simple, DAO-owned table queries used by server pagination. */
public record QueryPage<T>(List<T> rows, long total, int page, int size) {
    public List<T> getRows() { return rows; }
    public long getTotal() { return total; }
    public int getPage() { return page; }
    public int getSize() { return size; }
    // Jakarta's RecordELResolver calls property(), including computed properties.
    /** @return long the exclusive row offset after this page's actual results */
    public long end() { return (long) page * size + rows.size(); }
    /**
     * @return int the number of pages, including one empty page for an empty result
     * @throws ArithmeticException if this record was constructed with a zero page size
     */
    public int pageCount() { return (int) Math.max(1, (total + size - 1) / size); }
    /** @return boolean whether a page precedes this zero-based page */
    public boolean previous() { return page > 0; }
    /**
     * @return boolean whether another page follows this page
     * @throws ArithmeticException if this record was constructed with a zero page size
     */
    public boolean next() { return page + 1 < pageCount(); }
    public long getEnd() { return end(); }
    public int getPageCount() { return pageCount(); }
    public boolean isPrevious() { return previous(); }
    public boolean isNext() { return next(); }

    /**
     * The supplied query must be a DAO-owned single-root SELECT with no outer ORDER BY.
     * The order is an application allowlist expression, never a request value. Count and data
     * share the exact predicates and bindings. Other unpaged DAO methods keep their contracts.
     * Requests beyond the result window are clamped to its last page (page zero when empty).
     *
     * @param <T> the row result type
     * @param em EntityManager the query's persistence context
     * @param source Query the source query whose bound parameters are copied
     * @param text String the DAO-owned single-root SELECT, without an outer ORDER BY
     * @param requestedPage int the nonnegative, zero-based page number
     * @param pageSize int the positive maximum number of rows per page
     * @param order String the DAO's literal, allowlisted sort expression
     * @param nativeSql boolean whether the query is native SQL instead of JPQL
     * @param type Class of T the native SQL result type; ignored for JPQL
     * @return QueryPage of T containing the bounded rows, exact total and clamped page number
     * @throws IllegalArgumentException if the page is negative, the size is not positive or the query has no FROM
     * @throws ArithmeticException if the last page or row offset cannot be represented as an int
     */
    // S2077 reviewed: the only callers are the specialist, client and billing-tray DAO builders.
    // They supply fixed query fragments and literal sort allowlists; all search values are bound
    // below. ServerTablePagingIntegrationTest exercises SQL-syntax values in JPQL and native SQL.
    @SuppressWarnings({"unchecked", "java:S2077"})
    public static <T> QueryPage<T> load(EntityManager em, Query source, String text, int requestedPage,
            int pageSize, String order, boolean nativeSql, Class<T> type) {
        if (pageSize <= 0 || requestedPage < 0) throw new IllegalArgumentException("Invalid page");
        var from = Pattern.compile("(?i)\\bFROM\\b").matcher(text);
        if (!from.find()) throw new IllegalArgumentException("Page query has no root");
        String countText = "SELECT COUNT(*) " + text.substring(from.start());
        Query count;
        Query data;
        // Query text comes only from the three DAO builders; order comes from their literal
        // column/direction allowlists. Every request value remains a bound parameter below.
        if (nativeSql) {
            // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string, java.lang.security.audit.sqli.jpa-sqli.jpa-sqli -- DAO-owned predicates; request values are bound, never interpolated.
            count = em.createNativeQuery(countText);
            // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string, java.lang.security.audit.sqli.jpa-sqli.jpa-sqli -- DAO-owned query and literal sort allowlist; request values are bound.
            data = em.createNativeQuery(text + " ORDER BY " + order, type);
        } else {
            // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string, java.lang.security.audit.sqli.jpa-sqli.jpa-sqli -- DAO-owned predicates; request values are bound, never interpolated.
            count = em.createQuery(countText);
            // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string, java.lang.security.audit.sqli.jpa-sqli.jpa-sqli -- DAO-owned query and literal sort allowlist; request values are bound.
            data = em.createQuery(text + " ORDER BY " + order, type);
        }
        for (var parameter : source.getParameters()) {
            Object value = source.getParameterValue(parameter);
            if (parameter.getName() != null) {
                count.setParameter(parameter.getName(), value);
                data.setParameter(parameter.getName(), value);
            } else {
                count.setParameter(parameter.getPosition(), value);
                data.setParameter(parameter.getPosition(), value);
            }
        }
        long total = ((Number) count.getSingleResult()).longValue();
        int last = Math.toIntExact(Math.max(0, (total - 1) / pageSize));
        int page = Math.min(requestedPage, last);
        data.setFirstResult(Math.multiplyExact(page, pageSize));
        data.setMaxResults(pageSize);
        return new QueryPage<>(List.copyOf(data.getResultList()), total, page, pageSize);
    }
}
