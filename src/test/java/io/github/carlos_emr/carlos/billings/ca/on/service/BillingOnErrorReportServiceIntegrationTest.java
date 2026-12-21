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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.Date;
import java.util.List;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingErrorReportDto;
import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingProviderDto;
import io.github.carlos_emr.carlos.util.ConversionUtils;

import io.github.carlos_emr.carlos.commn.dao.BillingONEAReportDao;
import io.github.carlos_emr.carlos.commn.model.BillingONEAReport;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test for {@link BillingOnErrorReportService}, exercising the
 * Action → Service → DAO chain end-to-end against H2 with the real
 * Hibernate/JPA wiring.
 *
 * <p>Specifically pins the post-{@code S-C} contract on
 * {@link BillingOnErrorReportService#updateErrorReportStatus(String, String)}:
 * the method now returns {@code true} only when a row was actually mutated,
 * so the UI's "checked" / "uncheck" AJAX response no longer lies to the
 * provider when the row id has been deleted out from under them. The
 * surrounding 2Action surfaces a 404 in the false branch — verified at the
 * unit level; this test pins the service-layer half.</p>
 *
 * @since 2026-04-29
 */
@DisplayName("BillingOnErrorReportService integration")
@Tag("integration")
@Tag("billing")
@Transactional
public class BillingOnErrorReportServiceIntegrationTest extends CarlosTestBase {

    @Autowired
    private BillingONEAReportDao billingONEAReportDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private BillingOnErrorReportService service;

    @BeforeEach
    void setUp() {
        service = new BillingOnErrorReportService(billingONEAReportDao);
    }

    @Test
    @DisplayName("should retain compact report dates and replace the matching import on retry")
    void shouldRetainReportDatesAndReplaceMatchingRows_whenImportIsRetried() {
        BillingErrorReportDto dto = new BillingErrorReportDto();
        dto.setProviderohip_no("123456");
        dto.setGroup_no("0000");
        dto.setSpecialty("00");
        dto.setProcess_date("20260101");
        dto.setBilling_no("876543");
        dto.setHin("1234567890");
        dto.setVer("AA");
        dto.setDob("19800102");
        dto.setStatus("N");
        dto.setCode("A001A");
        dto.setReport_name("date-retry.err");
        dto.setExp("01|Explanation");
        int original = service.addErrorReportRecord(dto);
        entityManager.flush();
        entityManager.clear();
        BillingONEAReport stored = entityManager.find(BillingONEAReport.class, original);
        assertThat(ConversionUtils.toDateString(stored.getProcessDate())).isEqualTo("2026-01-01");
        assertThat(ConversionUtils.toDateString(stored.getDob())).isEqualTo("1980-01-02");
        assertThat(stored.getExp()).isEqualTo("01|Explanation");

        dto.setProcess_date("20260102");
        int otherDate = service.addErrorReportRecord(dto);
        dto.setProcess_date("20260101");
        assertThat(service.deleteErrorReport(dto)).isTrue();
        int replacement = service.addErrorReportRecord(dto);
        entityManager.flush();
        entityManager.clear();
        assertThat(entityManager.find(BillingONEAReport.class, original)).isNull();
        assertThat(entityManager.find(BillingONEAReport.class, otherDate)).isNotNull();
        assertThat(entityManager.find(BillingONEAReport.class, replacement)).isNotNull();
    }

    @Test
    @DisplayName("should delete a returned report DTO while preserving another process date")
    void shouldDeleteMatchingRows_whenReturnedReportDtoIsPassedBack() {
        BillingONEAReport original = persistEAReport('N');
        original.setProcessDate(ConversionUtils.fromDateString("2026-01-01"));
        original.setCodeDate(ConversionUtils.fromDateString("2025-12-31"));
        original.setReportName("returned-date.err");
        BillingONEAReport otherDate = persistEAReport('N');
        otherDate.setProcessDate(ConversionUtils.fromDateString("2026-01-02"));
        otherDate.setCodeDate(ConversionUtils.fromDateString("2025-12-31"));
        otherDate.setReportName("other-date.err");
        entityManager.flush();
        entityManager.clear();

        BillingProviderDto provider = new BillingProviderDto();
        provider.setOhipNo("999998");
        provider.setBillingGroupNo("0000");
        provider.setSpecialtyCode("00");
        List<BillingErrorReportDto> reports = service.getErrorRecords(
                provider, "2025-12-01", "2026-01-31", "returned-date.err");
        assertThat(reports).hasSize(1);
        assertThat(reports.get(0).getProcess_date()).isEqualTo("2026-01-01");
        assertThat(service.deleteErrorReport(reports.get(0))).isTrue();
        entityManager.flush();
        entityManager.clear();
        assertThat(entityManager.find(BillingONEAReport.class, original.getId())).isNull();
        assertThat(entityManager.find(BillingONEAReport.class, otherDate.getId())).isNotNull();
    }

    @Test
    @DisplayName("should persist status change and return true when record exists")
    void shouldPersistStatusChange_whenRecordExists() {
        BillingONEAReport seeded = persistEAReport('N');

        boolean updated = service.updateErrorReportStatus(
                String.valueOf(seeded.getId()), "Y");

        assertThat(updated)
                .as("updateErrorReportStatus should return true on a real row")
                .isTrue();

        entityManager.flush();
        entityManager.clear();

        BillingONEAReport reloaded = entityManager.find(
                BillingONEAReport.class, seeded.getId());
        assertThat(reloaded.getStatus())
                .as("status field should reflect the first character of `val`")
                .isEqualTo('Y');
    }

    @Test
    @DisplayName("should return false and not throw when record id does not exist")
    void shouldReturnFalse_whenRecordIdDoesNotExist() {
        // No row seeded — pick an id that won't collide.
        boolean updated = service.updateErrorReportStatus("999999999", "Y");

        assertThat(updated)
                .as("updateErrorReportStatus must return false on a missing id "
                        + "so the action surfaces a 404 instead of a misleading "
                        + "\"checked\" AJAX response")
                .isFalse();
    }

    private BillingONEAReport persistEAReport(char status) {
        BillingONEAReport r = new BillingONEAReport();
        r.setProviderOHIPNo("999998");
        r.setGroupNo("0000");
        r.setSpecialty("00");
        r.setProcessDate(new Date());
        r.setHin("1234567890");
        r.setVersion("AB");
        r.setDob(new Date());
        r.setBillingNo(1);
        r.setRefNo("");
        r.setFacility("0000");
        r.setAdmittedDate(new Date());
        r.setClaimError("");
        r.setCode("A001A");
        r.setFee("33.70");
        r.setUnit("1");
        r.setCodeDate(new Date());
        r.setDx("401");
        r.setExp("");
        r.setCodeError("");
        r.setReportName("test.txt");
        r.setStatus(status);
        r.setComment("");
        entityManager.persist(r);
        entityManager.flush();
        return r;
    }
}
