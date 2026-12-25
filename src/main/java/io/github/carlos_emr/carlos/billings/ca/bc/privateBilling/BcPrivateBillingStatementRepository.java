/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.privateBilling;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.billing.CA.BC.model.BcBillingConstants;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.dao.AbstractJpaDao;

/**
 * Read-only JPA repository for BC private billing statement summaries, invoice line items,
 * and third-party billing recipients. All queries are static parameterized native SQL
 * statements with zero string concatenation.
 *
 * @since 2026-12-19
 */
@Repository
@Transactional(readOnly = true)
public class BcPrivateBillingStatementRepository extends AbstractJpaDao {

    /** The provider filter's value for every provider. */
    static final String ALL_PROVIDERS = "%";

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    /** True for a recipient row that names somebody: a row whose fields were all saved empty does not. */
    private static final String SQL_RECIPIENT_NOT_BLANK =
            "TRIM(CONCAT(COALESCE(br.name, ''), COALESCE(br.address, ''), COALESCE(br.city, ''), "
                    + "COALESCE(br.province, ''), COALESCE(br.postal, ''))) <> '' ";

    /**
     * Joins at most one recipient to each bill, so that a bill whose recipient is stored twice is
     * still counted once. The table has no unique key on the bill; the newest row counts, which is
     * also the one the receipt shows ({@code BillRecipientsDao.findByBillingNo}). An all-blank row
     * is not joined: such a bill has no recipient and is addressed to the patient.
     */
    private static final String SQL_JOIN_RECIPIENT =
            "LEFT JOIN (SELECT billingNo, MAX(id) AS id FROM bill_recipients GROUP BY billingNo) latest "
                    + "ON latest.billingNo = b.billing_no "
                    + "LEFT JOIN bill_recipients br ON br.id = latest.id AND " + SQL_RECIPIENT_NOT_BLANK;

    /** The province lists of the chart store CA-BC and the receipt BC; both are one address of one payer. */
    private static final String SQL_PROVINCE =
            "LOWER(CASE WHEN TRIM(br.province) LIKE 'CA-__' THEN RIGHT(TRIM(br.province), 2) "
                    + "ELSE TRIM(COALESCE(br.province, '')) END)";

    private static final String SQL_PROVINCE_OF_REQUESTED_RECIPIENT =
            "LOWER(CASE WHEN TRIM(br2.province) LIKE 'CA-__' THEN RIGHT(TRIM(br2.province), 2) "
                    + "ELSE TRIM(COALESCE(br2.province, '')) END)";

    private static final String SQL_UNPAID_SUMMARIES_ALL =
            "SELECT b.demographic_no, "
                    + "MAX(b.demographic_name) AS demographic_name, "
                    + "MAX(b.provider_no) AS provider_no, "
                    + "MAX(br.id) AS recipient_id, "
                    + "COALESCE(MAX(br.name), '') AS recipient_name, "
                    + "MAX(b.status) AS billing_status, "
                    + "COUNT(bm.billingmaster_no) AS item_count, "
                    + "SUM(COALESCE(CAST(NULLIF(TRIM(bm.bill_amount), '') AS DECIMAL(12, 2)), 0) "
                    + "    - COALESCE(bh.total_received, 0)) AS total_balance, "
                    + "MAX(b.billing_date) AS latest_billing_date "
                    + "FROM billing b "
                    + "INNER JOIN billingmaster bm ON bm.billing_no = b.billing_no "
                    + SQL_JOIN_RECIPIENT
                    + "LEFT JOIN ("
                    + "    SELECT billingmaster_no, "
                    + "           SUM(COALESCE(CAST(NULLIF(TRIM(amount_received), '') AS DECIMAL(12, 2)), 0)) "
                    + "               AS total_received "
                    + "    FROM billing_history "
                    + "    GROUP BY billingmaster_no"
                    + ") bh ON bh.billingmaster_no = bm.billingmaster_no "
                    + "WHERE UPPER(b.billingtype) = 'PRI' "
                    + "  AND b.status <> 'A' "
                    + "  AND bm.billingstatus = 'P' "
                    + "GROUP BY b.demographic_no, "
                    + "         LOWER(TRIM(COALESCE(br.name, ''))), "
                    + "         LOWER(TRIM(COALESCE(br.address, ''))), "
                    + "         LOWER(TRIM(COALESCE(br.city, ''))), "
                    + "         " + SQL_PROVINCE + ", "
                    + "         LOWER(TRIM(COALESCE(br.postal, ''))) "
                    + "ORDER BY MAX(b.billing_date) DESC";

    private static final String SQL_UNPAID_SUMMARIES_BY_PROVIDER =
            "SELECT b.demographic_no, "
                    + "MAX(b.demographic_name) AS demographic_name, "
                    + "MAX(b.provider_no) AS provider_no, "
                    + "MAX(br.id) AS recipient_id, "
                    + "COALESCE(MAX(br.name), '') AS recipient_name, "
                    + "MAX(b.status) AS billing_status, "
                    + "COUNT(bm.billingmaster_no) AS item_count, "
                    + "SUM(COALESCE(CAST(NULLIF(TRIM(bm.bill_amount), '') AS DECIMAL(12, 2)), 0) "
                    + "    - COALESCE(bh.total_received, 0)) AS total_balance, "
                    + "MAX(b.billing_date) AS latest_billing_date "
                    + "FROM billing b "
                    + "INNER JOIN billingmaster bm ON bm.billing_no = b.billing_no "
                    + SQL_JOIN_RECIPIENT
                    + "LEFT JOIN ("
                    + "    SELECT billingmaster_no, "
                    + "           SUM(COALESCE(CAST(NULLIF(TRIM(amount_received), '') AS DECIMAL(12, 2)), 0)) "
                    + "               AS total_received "
                    + "    FROM billing_history "
                    + "    GROUP BY billingmaster_no"
                    + ") bh ON bh.billingmaster_no = bm.billingmaster_no "
                    + "WHERE UPPER(b.billingtype) = 'PRI' "
                    + "  AND b.status <> 'A' "
                    + "  AND bm.billingstatus = 'P' "
                    + "  AND b.provider_no = :providerId "
                    + "GROUP BY b.demographic_no, "
                    + "         LOWER(TRIM(COALESCE(br.name, ''))), "
                    + "         LOWER(TRIM(COALESCE(br.address, ''))), "
                    + "         LOWER(TRIM(COALESCE(br.city, ''))), "
                    + "         " + SQL_PROVINCE + ", "
                    + "         LOWER(TRIM(COALESCE(br.postal, ''))) "
                    + "ORDER BY MAX(b.billing_date) DESC";

    /** What each bill line received, apart from what the clinic adjusted itself. Both change what is owed. */
    private static final String SQL_JOIN_RECEIVED_AND_ADJUSTED =
            "LEFT JOIN (SELECT billingmaster_no, SUM(CASE WHEN adjusted THEN 0 ELSE amount END) AS total_received, "
                    + "SUM(CASE WHEN adjusted THEN amount ELSE 0 END) AS total_adjusted "
                    + "FROM (SELECT billingmaster_no, "
                    + "COALESCE(CAST(NULLIF(TRIM(amount_received), '') AS DECIMAL(12, 2)), 0) AS amount, "
                    + "payment_type_id = " + BcBillingConstants.PAYTYPE_IA + " AS adjusted "
                    + "FROM billing_history) entry GROUP BY billingmaster_no) bh "
                    + "ON bh.billingmaster_no = bm.billingmaster_no ";

    private static final String SQL_LINE_ITEMS_NO_RECIPIENT =
            "SELECT b.billing_no, "
                    + "bm.billingmaster_no, "
                    + "b.billing_date, "
                    + "b.provider_no, "
                    + "bm.billing_code, "
                    + "COALESCE(bs.description, '') AS service_description, "
                    + "COALESCE(CAST(NULLIF(TRIM(bm.bill_amount), '') AS DECIMAL(12, 2)), 0) AS line_amount, "
                    + "COALESCE(bh.total_received, 0) AS line_received, "
                    + "COALESCE(bh.total_adjusted, 0) AS line_adjusted "
                    + "FROM billing b "
                    + "INNER JOIN billingmaster bm ON bm.billing_no = b.billing_no "
                    + SQL_JOIN_RECIPIENT
                    + "LEFT JOIN ("
                    + "    SELECT service_code, MAX(description) AS description "
                    + "    FROM billingservice "
                    + "    GROUP BY service_code"
                    + ") bs ON bs.service_code = bm.billing_code "
                    + SQL_JOIN_RECEIVED_AND_ADJUSTED
                    + "WHERE UPPER(b.billingtype) = 'PRI' "
                    + "  AND b.status <> 'A' "
                    + "  AND bm.billingstatus = 'P' "
                    + "  AND b.demographic_no = :demographicNo "
                    + "  AND (:providerId = '%' OR b.provider_no = :providerId) "
                    + "  AND br.id IS NULL "
                    + "ORDER BY b.billing_date DESC, b.billing_no DESC";

    private static final String SQL_LINE_ITEMS_BY_RECIPIENT =
            "SELECT b.billing_no, "
                    + "bm.billingmaster_no, "
                    + "b.billing_date, "
                    + "b.provider_no, "
                    + "bm.billing_code, "
                    + "COALESCE(bs.description, '') AS service_description, "
                    + "COALESCE(CAST(NULLIF(TRIM(bm.bill_amount), '') AS DECIMAL(12, 2)), 0) AS line_amount, "
                    + "COALESCE(bh.total_received, 0) AS line_received, "
                    + "COALESCE(bh.total_adjusted, 0) AS line_adjusted "
                    + "FROM billing b "
                    + "INNER JOIN billingmaster bm ON bm.billing_no = b.billing_no "
                    + SQL_JOIN_RECIPIENT
                    + "INNER JOIN bill_recipients br2 ON br2.id = :recipientId "
                    + "INNER JOIN billing b2 ON b2.billing_no = br2.billingNo AND b2.demographic_no = :demographicNo "
                    + "LEFT JOIN ("
                    + "    SELECT service_code, MAX(description) AS description "
                    + "    FROM billingservice "
                    + "    GROUP BY service_code"
                    + ") bs ON bs.service_code = bm.billing_code "
                    + SQL_JOIN_RECEIVED_AND_ADJUSTED
                    + "WHERE UPPER(b.billingtype) = 'PRI' "
                    + "  AND b.status <> 'A' "
                    + "  AND bm.billingstatus = 'P' "
                    + "  AND b.demographic_no = :demographicNo "
                    + "  AND (:providerId = '%' OR b.provider_no = :providerId) "
                    + "  AND LOWER(TRIM(COALESCE(br.name, ''))) = LOWER(TRIM(COALESCE(br2.name, ''))) "
                    + "  AND LOWER(TRIM(COALESCE(br.address, ''))) = LOWER(TRIM(COALESCE(br2.address, ''))) "
                    + "  AND LOWER(TRIM(COALESCE(br.city, ''))) = LOWER(TRIM(COALESCE(br2.city, ''))) "
                    + "  AND " + SQL_PROVINCE + " = " + SQL_PROVINCE_OF_REQUESTED_RECIPIENT + " "
                    + "  AND LOWER(TRIM(COALESCE(br.postal, ''))) = LOWER(TRIM(COALESCE(br2.postal, ''))) "
                    + "ORDER BY b.billing_date DESC, b.billing_no DESC";

    private static final String SQL_RECIPIENT_BY_ID_AND_DEMOGRAPHIC =
            "SELECT br.id, br.name, br.address, br.city, br.province, br.postal "
                    + "FROM bill_recipients br "
                    + "INNER JOIN billing b ON b.billing_no = br.billingNo "
                    + "WHERE br.id = :recipientId "
                    + "  AND b.demographic_no = :demographicNo "
                    + "  AND " + SQL_RECIPIENT_NOT_BLANK;

    /**
     * Finds unpaid private billing statement summaries grouped by patient and recipient.
     *
     * @param providerId optional billing provider filter; null, blank, or {@code "%"} returns all providers
     * @return immutable list of {@link BcPrivateBillingSummary} rows ordered by most recent billing date descending
     */
    @SuppressWarnings("unchecked")
    public List<BcPrivateBillingSummary> findUnpaidSummaries(String providerId) {
        String provider = providerFilter(providerId);
        boolean filterProvider = !ALL_PROVIDERS.equals(provider);
        Query query = entityManager().createNativeQuery(
                filterProvider ? SQL_UNPAID_SUMMARIES_BY_PROVIDER : SQL_UNPAID_SUMMARIES_ALL);
        if (filterProvider) {
            query.setParameter("providerId", provider);
        }
        List<Object[]> rawRows = query.getResultList();
        List<BcPrivateBillingSummary> results = new ArrayList<>();
        if (rawRows == null) {
            return List.of();
        }
        for (Object[] row : rawRows) {
            if (row == null || row.length < 9) {
                continue;
            }
            results.add(new BcPrivateBillingSummary(
                    asInt(row[0]),
                    asString(row[1]),
                    asString(row[2]),
                    "",
                    asString(row[3]),
                    asString(row[4]),
                    asString(row[5]),
                    asInt(row[6]),
                    asMoney(row[7]),
                    asString(row[8])));
        }
        return List.copyOf(results);
    }

    /**
     * Finds unpaid private billing line items for a single patient and optional recipient. With the same provider
     * filter they are the items that {@link #findUnpaidSummaries} counted.
     *
     * @param demographicNo patient demographic number
     * @param recipientId optional recipient ID; null, blank or the ID of an all-blank recipient matches
     *                    bills without a third-party recipient
     * @param providerId optional billing provider filter; null, blank, or {@code "%"} returns all providers
     * @return immutable list of {@link BcPrivateBillingLineItem} entries ordered by billing date and invoice number descending
     */
    @SuppressWarnings("unchecked")
    public List<BcPrivateBillingLineItem> findUnpaidLineItems(int demographicNo, String recipientId, String providerId) {
        boolean hasRecipient = recipientId != null && !recipientId.isBlank();
        Query query = entityManager().createNativeQuery(
                hasRecipient ? SQL_LINE_ITEMS_BY_RECIPIENT : SQL_LINE_ITEMS_NO_RECIPIENT);
        query.setParameter("demographicNo", demographicNo);
        query.setParameter("providerId", providerFilter(providerId));
        if (hasRecipient) {
            query.setParameter("recipientId", Integer.parseInt(recipientId.trim()));
        }
        List<Object[]> rawRows = query.getResultList();
        List<BcPrivateBillingLineItem> items = new ArrayList<>();
        if (rawRows == null) {
            return List.of();
        }
        for (Object[] row : rawRows) {
            if (row == null || row.length < 9) {
                continue;
            }
            // billingmaster stores neither a GST amount nor a registration number: the tax of a taxable
            // service is part of bill_amount, and the printed statement says so.
            items.add(new BcPrivateBillingLineItem(
                    asInt(row[0]),
                    asInt(row[1]),
                    asString(row[2]),
                    asString(row[3]),
                    "",
                    "",
                    asString(row[4]),
                    asString(row[5]),
                    ZERO,
                    asMoney(row[6]),
                    asMoney(row[7]),
                    asMoney(row[8])));
        }
        return List.copyOf(items);
    }

    /**
     * Looks up a third-party billing recipient scoped to the owning patient's billing record.
     *
     * @param recipientId recipient primary key
     * @param demographicNo owning patient demographic number
     * @return matching {@link BcPrivateBillingRecipient}, or empty if absent, all blank or owned by another patient
     */
    @SuppressWarnings("unchecked")
    public Optional<BcPrivateBillingRecipient> findRecipientById(int recipientId, int demographicNo) {
        Query query = entityManager().createNativeQuery(SQL_RECIPIENT_BY_ID_AND_DEMOGRAPHIC);
        query.setParameter("recipientId", recipientId);
        query.setParameter("demographicNo", demographicNo);
        List<Object[]> rows = query.getResultList();
        if (rows == null || rows.isEmpty() || rows.get(0) == null || rows.get(0).length < 6) {
            return Optional.empty();
        }
        Object[] row = rows.get(0);
        return Optional.of(new BcPrivateBillingRecipient(
                asString(row[0]),
                asString(row[1]),
                asString(row[2]),
                asString(row[3]),
                ISO36612.forAddress(asString(row[4])),
                asString(row[5])));
    }

    /** The provider a request asks for, or {@link #ALL_PROVIDERS} when it names none. */
    static String providerFilter(String providerId) {
        return providerId == null || providerId.isBlank() ? ALL_PROVIDERS : providerId.trim();
    }

    private static int asInt(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value == null) {
            return 0;
        }
        String text = value.toString().trim();
        return text.isEmpty() ? 0 : Integer.parseInt(text);
    }

    private static String asString(Object value) {
        return value != null ? value.toString() : "";
    }

    private static BigDecimal asMoney(Object value) {
        if (value instanceof BigDecimal decimal) {
            return decimal.setScale(2, RoundingMode.HALF_UP);
        }
        if (value instanceof Number number) {
            return BigDecimal.valueOf(number.doubleValue()).setScale(2, RoundingMode.HALF_UP);
        }
        if (value == null) {
            return ZERO;
        }
        String text = value.toString().trim();
        if (text.isEmpty()) {
            return ZERO;
        }
        return new BigDecimal(text).setScale(2, RoundingMode.HALF_UP);
    }
}
