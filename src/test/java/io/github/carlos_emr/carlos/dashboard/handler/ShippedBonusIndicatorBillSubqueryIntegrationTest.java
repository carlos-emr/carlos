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
 */
package io.github.carlos_emr.carlos.dashboard.handler;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.w3c.dom.Document;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.dashboard.query.RangeInterface;
import io.github.carlos_emr.carlos.dashboard.query.RangeUpperLimit;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Runs the childhood immunization bonus drill-down's "service code used" (BILL) derived table,
 * exactly as {@link DrilldownQueryHandler} binds it from the shipped template, against an isolated
 * H2 database with synthetic bills (#7154 D8).
 * <p>
 * Before the fix the derived table joined items on the header id and had no GROUP BY, so it
 * returned one row for the whole clinic (and MariaDB with {@code ONLY_FULL_GROUP_BY} refused it).
 * H2 is not a faithful {@code ONLY_FULL_GROUP_BY} check; this test pins which bill's code is
 * reported. Only the template's {@code STR_TO_DATE} cutoff is replaced by a fixed date literal,
 * because H2 has no {@code STR_TO_DATE}; every other token is the shipped text.
 *
 * @since 2026-12-10
 */
@Tag("integration")
@Tag("dashboard")
@DisplayName("Childhood immunization bonus drill-down latest-bill service code against isolated H2")
class ShippedBonusIndicatorBillSubqueryIntegrationTest {

    private static final Path TEMPLATE = Paths.get("src", "main", "resources", "indicatorXMLTemplates",
            "childhood_immunization_bonus.xml");
    private static final String CUTOFF = "DATE '2026-03-31'";
    private static final String BILL_START = "LEFT JOIN (";
    private static final String BILL_END = ") BILL";

    private MockedStatic<SpringUtils> springUtils;
    private Connection connection;

    @BeforeEach
    void createOwnedDatabase() throws SQLException {
        springUtils = Mockito.mockStatic(SpringUtils.class);
        springUtils.when(() -> SpringUtils.getBean(DashboardManager.class))
                .thenReturn(Mockito.mock(DashboardManager.class));
        springUtils.when(() -> SpringUtils.getBean(DemographicExtDao.class))
                .thenReturn(Mockito.mock(DemographicExtDao.class));
        // Closing this, the only connection, destroys the in-memory database, including on failure.
        connection = DriverManager.getConnection("jdbc:h2:mem:bonus_bill_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "");
        try (Statement ddl = connection.createStatement()) {
            ddl.execute("CREATE TABLE billing_on_cheader1 (id INT PRIMARY KEY, demographic_no INT NOT NULL,"
                    + " status CHAR(1))");
            ddl.execute("CREATE TABLE billing_on_item (id INT PRIMARY KEY, ch1_id INT NOT NULL,"
                    + " service_code VARCHAR(20) NOT NULL, service_date DATE NOT NULL, status CHAR(1))");
        }
    }

    @AfterEach
    void closeOwnedDatabase() throws SQLException {
        try {
            if (connection != null) {
                connection.close();
            }
        } finally {
            if (springUtils != null) {
                springUtils.close();
            }
        }
    }

    @Test
    @DisplayName("should report each patient's latest qualifying bill code, not the highest code ever billed")
    void shouldReportLatestBillServiceCode_perPatient() throws Exception {
        // Patient 101: an older bill with a "higher" code, then the latest bill with G538A.
        header(1, 101);
        item(1, 1, "G845A", "2025-01-10", "S");
        header(5, 101);
        item(9, 5, "G538A", "2025-06-01", "S");
        item(10, 5, "A007A", "2025-06-01", "S");
        // Patient 102: the latest qualifying bill is before the cutoff; a later one after it is ignored.
        header(2, 102);
        item(2, 2, "G840A", "2025-02-01", "S");
        header(6, 102);
        item(11, 6, "G848A", "2026-05-01", "S");
        // Patient 103: only a non-immunization code, so no BILL row.
        header(3, 103);
        item(3, 3, "A007A", "2025-03-01", "S");

        Map<Integer, String> codes = runBillSubquery();

        assertThat(codes).containsExactly(Map.entry(101, "G538A"), Map.entry(102, "G840A"));
    }

    @Test
    @DisplayName("should pass over a deleted latest bill and report the one before it")
    void shouldIgnoreDeletedBill_whenItIsTheLatest() throws Exception {
        // Patient 201: the whole latest claim is deleted. Patient 202: only its item is.
        header(1, 201);
        item(1, 1, "G840A", "2025-01-10", "S");
        header(2, 201, "D");
        item(2, 2, "G538A", "2025-07-01", "D");
        header(3, 202);
        item(3, 3, "G841A", "2025-01-10", "S");
        header(4, 202);
        item(4, 4, "G848A", "2025-07-01", "D");
        item(5, 4, "A007A", "2025-07-01", "S");
        // Patient 203: a deleted item beside the live one of the same claim. Patient 204: nothing else billed.
        header(5, 203);
        item(6, 5, "G848A", "2025-07-01", "D");
        item(7, 5, "G538A", "2025-07-01", "S");
        header(6, 204, "D");
        item(8, 6, "G538A", "2025-07-01", "S");

        Map<Integer, String> codes = runBillSubquery();

        assertThat(codes).containsExactly(
                Map.entry(201, "G840A"), Map.entry(202, "G841A"), Map.entry(203, "G538A"));
    }

    private Map<Integer, String> runBillSubquery() throws Exception {
        AbstractQueryHandler.BoundQuery bound = boundDrilldown();
        String sql = bound.sql();
        int start = sql.indexOf(BILL_START + " SELECT boc2.demographic_no");
        assertThat(start).as("BILL derived table in the bound drill-down").isNotNegative();
        int end = sql.indexOf(BILL_END, start);
        assertThat(end).isGreaterThan(start);
        String derivedTable = sql.substring(start + BILL_START.length(), end);

        // Every ? in the bound SQL is a bind marker (filterQueryString strips literal ones), so the
        // derived table's values are the slice that starts after the markers that precede it.
        int offset = markers(sql.substring(0, start + BILL_START.length()));
        List<Object> values = bound.parameters().subList(offset, offset + markers(derivedTable));

        Map<Integer, String> codes = new LinkedHashMap<>();
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT BILL.demographic_no, BILL.service_code FROM (" + derivedTable + ") BILL"
                        + " ORDER BY BILL.demographic_no")) {
            for (int i = 0; i < values.size(); i++) {
                query.setObject(i + 1, values.get(i));
            }
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    codes.put(rows.getInt(1), rows.getString(2));
                }
            }
        }
        return codes;
    }

    private static AbstractQueryHandler.BoundQuery boundDrilldown() throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document document;
        try (InputStream in = Files.newInputStream(TEMPLATE)) {
            document = factory.newDocumentBuilder().parse(in);
        }
        IndicatorTemplateXML xml = new IndicatorTemplateXML(document);
        xml.setProviderNo("999998");

        List<RangeInterface> ranges = new ArrayList<>();
        for (RangeInterface range : xml.getDrilldownRanges()) {
            if (range instanceof RangeUpperLimit upper && "date".equals(upper.getId().trim())) {
                upper.setValue(CUTOFF);
            }
            ranges.add(range);
        }
        DrilldownQueryHandler handler = new DrilldownQueryHandler();
        handler.setParameters(xml.getDrilldownParameters(null));
        handler.setRanges(ranges);
        return handler.buildBoundQuery(xml.getDrilldownQuery());
    }

    private static int markers(String sql) {
        return (int) sql.chars().filter(c -> c == '?').count();
    }

    private void header(int id, int demographicNo) throws SQLException {
        header(id, demographicNo, "S");
    }

    private void header(int id, int demographicNo, String status) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO billing_on_cheader1 (id, demographic_no, status) VALUES (?, ?, ?)")) {
            insert.setInt(1, id);
            insert.setInt(2, demographicNo);
            insert.setString(3, status);
            insert.executeUpdate();
        }
    }

    private void item(int id, int headerId, String code, String date, String status) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO billing_on_item (id, ch1_id, service_code, service_date, status) VALUES (?, ?, ?, ?, ?)")) {
            insert.setInt(1, id);
            insert.setInt(2, headerId);
            insert.setString(3, code);
            insert.setDate(4, Date.valueOf(date));
            insert.setString(5, status);
            insert.executeUpdate();
        }
    }
}
