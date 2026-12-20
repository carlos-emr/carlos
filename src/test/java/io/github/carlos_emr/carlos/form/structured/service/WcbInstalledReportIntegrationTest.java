/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.structured.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.WCBForm;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.form.structured.controller.SpecializedForms;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger;
import io.github.carlos_emr.carlos.form.structured.specialized.WcbProjection;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Exercise the legacy report entity and the mounted questionnaire without using a clinic database. */
@Tag("integration")
@Tag("form")
class WcbInstalledReportIntegrationTest {
    @Test
    void reportNeedsBothDatesAndRollsBackWithItsCaller() {
        var config = new Configuration().addAnnotatedClass(WCB.class)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.url", "jdbc:h2:mem:installedWcbReports;MODE=MySQL")
                .setProperty("hibernate.hbm2ddl.auto", "create-drop");
        try (var factory = config.buildSessionFactory(); var session = factory.openSession()) {
            var dao = new BillingmasterDAO();
            ReflectionTestUtils.setField(dao, "entityManager", session);
            var report = new WCB();
            report.setDemographic_no(42);
            report.setW_empname("Synthetic Employer");
            report.setW_servicedate(Date.valueOf("2024-03-01"));
            var transaction = session.beginTransaction();
            assertThatThrownBy(() -> dao.appendReport(report)).isInstanceOf(IllegalArgumentException.class);
            assertThat(report.getW_doi()).isNull();
            report.setW_doi(Date.valueOf("2024-02-29"));
            int id = dao.appendReport(report);
            assertThat(id).isPositive();
            assertThatThrownBy(() -> dao.appendReport(report)).isInstanceOf(IllegalArgumentException.class);
            session.flush();
            session.clear();
            var retained = session.find(WCB.class, id);
            assertThat(retained.getW_empname()).isEqualTo("Synthetic Employer");
            assertThat(new Date(retained.getW_doi().getTime()).toLocalDate()).hasToString("2024-02-29");
            transaction.rollback();
            session.clear();
            assertThat(session.find(WCB.class, id)).isNull();
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
    void importedReportReopensBoundToTheOriginalPatientAndCannotBeReposted(@TempDir Path temp) throws Exception {
        var json = new ObjectMapper();
        var root = Path.of(System.getProperty("carlos.forms.test.root")).toAbsolutePath();
        var manifest = Files.readAllBytes(root.resolve("bc-wcb/manifest.json"));
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(manifest));
        var catalog = temp.resolve("catalog.json");
        json.writeValue(catalog.toFile(), Map.of("format", 2, "releases", List.of(Map.of("id", "bc-wcb",
                "views", List.of("viewformwcb"), "family", "bc-wcb", "table", "wcb", "formClass", "WCB",
                "active", digest, "manifests", List.of(digest), "required", true))));
        var definition = new NativeFormRegistry().lookup("viewformwcb", root.toString(), catalog.toString(), null)
                .orElseThrow();
        var actor = mock(LoggedInInfo.class);
        var account = mock(Security.class);
        when(account.getSecurityNo()).thenReturn(97);
        when(actor.getLoggedInSecurity()).thenReturn(account);
        when(actor.getLoggedInProviderNo()).thenReturn("001");
        var policy = mock(SecurityInfoManager.class);
        when(policy.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(policy.isAllowedAccessToPatientRecord(actor, 42)).thenReturn(true);
        var ledger = mock(NativeFormLedger.class);
        var billing = mock(BillingBCDao.class);
        when(billing.findInjuryLocations()).thenReturn(List.<Object[]>of(new Object[]{"L", "Left"}));
        var request = new MockHttpServletRequest();
        request.getSession(true);
        request.setMethod("GET");
        var form = new WCBForm();
        form.setDemographic_no("42");
        form.setWcbFormId("101");
        form.setW_doi("2024-02-29");
        form.setW_servicedate("2024-03-01");
        form.setW_empname("Synthetic Employer");
        form.setFormNeeded("0");
        form.setW_clinicinfo("Historical clinical information");
        form.setW_side("L");
        try (var registry = mockStatic(NativeFormRegistry.class, CALLS_REAL_METHODS);
             var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(policy);
            spring.when(() -> SpringUtils.getBean(NativeFormLedger.class)).thenReturn(ledger);
            spring.when(() -> SpringUtils.getBean(BillingBCDao.class)).thenReturn(billing);
            registry.when(() -> NativeFormRegistry.resolve("viewformwcb", 42, 101)).thenReturn(Optional.of(definition));
            var opening = SpecializedForms.select(request, actor, "viewformwcb", 42, 101, "open").orElseThrow();
            var page = WcbProjection.project(opening, form, "001", false, false, Locale.CANADA);
            var payload = json.readTree(page.scriptData());
            assertThat(page.link()).isEqualTo("billing/CA/BC/formwcb");
            assertThat(payload.path("readOnly").booleanValue()).isTrue();
            assertThat(payload.at("/context/wcb/locations/0/code").textValue()).isEqualTo("L");
            assertThat(payload.at("/record/w_doi").textValue()).isEqualTo("2024/02/29");
            assertThat(payload.at("/record/w_empname").textValue()).isEqualTo("Synthetic Employer");
            assertThat(payload.at("/context/wcb/showReport").isMissingNode()).isTrue();
            var options = new WcbProjection.ViewOptions(false, true, true);
            var expanded = json.readTree(WcbProjection.project(opening, form, "001", options, Locale.CANADA).scriptData());
            assertThat(expanded.at("/context/wcb/showReport").booleanValue()).isTrue();
            assertThat(expanded.path("readOnly").booleanValue()).isTrue();
            assertThat(expanded.path("record")).isEqualTo(payload.path("record"));
            assertThat(expanded.at("/record/formNeeded")).isEqualTo(json.getNodeFactory().booleanNode(false));
            assertThat(expanded.at("/record/w_clinicinfo").textValue()).isEqualTo("Historical clinical information");
            assertThat(form.getFormNeeded()).isEqualTo("0");
            request.setParameter("structuredEditor", page.editor());
            request.setMethod("POST");
            assertThatThrownBy(() -> SpecializedForms.select(request, actor, "viewformwcb", 42, 101, "save"))
                    .isInstanceOf(SecurityException.class);
            form.setWcbFormId("102");
            assertThatThrownBy(() -> WcbProjection.project(opening, form, "001", options, Locale.CANADA))
                    .isInstanceOf(SecurityException.class);
            form.setWcbFormId("101");
            form.setDemographic_no("43");
            assertThatThrownBy(() -> WcbProjection.project(opening, form, "001", false, false, Locale.CANADA))
                    .isInstanceOf(SecurityException.class);
        }
    }
}
