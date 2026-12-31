/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The BC MSP remittance summary report (REP_MSPREMSUM, issue #4895): every sub-report
 * {@code CreateBillingReportController} loads for it is shipped and allow-listed, and is a parameter the
 * report templates declare. It used to load an "orphan adjustments" sub-report that was never committed,
 * and the report answered HTTP 500.
 */
@Tag("unit")
@Tag("billing")
@DisplayName("BC MSP remittance summary report")
class BcRemittanceSummaryReportRegressionTest {

    @Test
    @DisplayName("should enforce default 120s JDBC query timeout and preserve explicit overrides during Jasper fill")
    void shouldApplyDefaultAndPreserveExplicitQueryTimeout_whenFillingRemittanceSummaryReport() throws Exception {
        String defaultJrxml = """
                <jasperReport name="remitDefaultTimeout" pageWidth="300" pageHeight="75" columnWidth="300" leftMargin="0" rightMargin="0" topMargin="0" bottomMargin="0">
                  <query><![CDATA[SELECT 'ok' AS LABEL]]></query>
                  <field name="LABEL" class="java.lang.String"/>
                  <title height="20"><element kind="textField" x="0" y="0" width="280" height="20"><expression>$F{LABEL}</expression></element></title>
                </jasperReport>
                """;
        String explicitJrxml = """
                <jasperReport name="remitExplicitTimeout" pageWidth="300" pageHeight="75" columnWidth="300" leftMargin="0" rightMargin="0" topMargin="0" bottomMargin="0">
                  <property name="net.sf.jasperreports.jdbc.query.timeout" value="42"/>
                  <query><![CDATA[SELECT 'ok' AS LABEL]]></query>
                  <field name="LABEL" class="java.lang.String"/>
                  <title height="20"><element kind="textField" x="0" y="0" width="280" height="20"><expression>$F{LABEL}</expression></element></title>
                </jasperReport>
                """;
        assertFilledTimeout(defaultJrxml, 120);
        assertFilledTimeout(explicitJrxml, 42);
    }

    private static void assertFilledTimeout(String jrxml, int expectedSeconds) throws Exception {
        var compiled = net.sf.jasperreports.engine.JasperCompileManager.compileReport(
                new java.io.ByteArrayInputStream(jrxml.getBytes(StandardCharsets.UTF_8)));
        AccountReportComposer.withQueryTimeout(compiled);
        var recordedTimeout = new java.util.concurrent.atomic.AtomicInteger(-1);
        try (java.sql.Connection raw = java.sql.DriverManager.getConnection("jdbc:h2:mem:bcRemitTimeout_" + expectedSeconds)) {
            java.sql.Connection spyConn = (java.sql.Connection) java.lang.reflect.Proxy.newProxyInstance(
                    java.sql.Connection.class.getClassLoader(),
                    new Class<?>[] {java.sql.Connection.class},
                    (proxy, method, args) -> {
                        Object res = method.invoke(raw, args);
                        if (res instanceof java.sql.PreparedStatement ps) {
                            return java.lang.reflect.Proxy.newProxyInstance(
                                    java.sql.PreparedStatement.class.getClassLoader(),
                                    new Class<?>[] {java.sql.PreparedStatement.class},
                                    (p, m, a) -> {
                                        if ("setQueryTimeout".equals(m.getName()) && a != null && a.length == 1) {
                                            recordedTimeout.set((Integer) a[0]);
                                        }
                                        return m.invoke(ps, a);
                                    });
                        }
                        return res;
                    });
            var print = net.sf.jasperreports.engine.JasperFillManager.fillReport(compiled, new HashMap<>(), spyConn);
            assertThat(print.getPages()).isNotEmpty();
        }
        assertThat(recordedTimeout.get()).isEqualTo(expectedSeconds);
    }
}
