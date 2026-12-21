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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONDiskNameDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONFilenameDao;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingONHeaderDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONItemDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.DateRange;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issue #6994 through filing and regeneration on the real claim tables: a bonus claim saved
 * without patient identity is filed as status I, filing marks it B on
 * {@code billing_on_cheader1}, and regenerating the file writes it as it was filed.
 *
 * <p>The writer runs over the real claim header, item, disk name and filename DAOs, and on real
 * files. The patient chart lookups, sites and service-code catalogue are mocks.</p>
 */
@DisplayName("OHIP claim file regeneration of a filed bonus claim (real persistence)")
@Tag("integration")
@Tag("billing")
@Transactional
class OhipClaimFileBonusRegenerationIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER_NO = "999998";
    private static final int PATIENT = 700052;

    @Autowired private BillingONCHeader1Dao headerDao;
    @Autowired private BillingONItemDao itemDao;
    @Autowired private BillingONDiskNameDao diskNameDao;
    @Autowired private BillingONFilenameDao filenameDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @TempDir
    Path billingDirectory;

    private final LoggedInInfo loggedInInfo = new LoggedInInfo();
    private final DemographicManager demographicManager = mock(DemographicManager.class);
    private final BillingOnLookupService lookupService = mock(BillingOnLookupService.class);
    private Object homeDirBefore;

    @BeforeEach
    void setUp() {
        CarlosProperties properties = CarlosProperties.getInstance();
        homeDirBefore = properties.get("HOME_DIR");
        properties.setProperty("HOME_DIR", billingDirectory.toString() + File.separator);

        // The chart of the patient the bonus was entered from, as the billing lookup returns it:
        // last name, first name, date of birth, health number, version code, province, sex.
        Demographic chart = mock(Demographic.class);
        when(chart.getRosterStatus()).thenReturn("RO");
        when(chart.getBirthDayAsString()).thenReturn("1980-01-01");
        when(chart.getSex()).thenReturn("F");
        when(demographicManager.getDemographic(loggedInInfo, String.valueOf(PATIENT))).thenReturn(chart);
        when(lookupService.getPatientCurBillingDemo(loggedInInfo, String.valueOf(PATIENT)))
                .thenReturn(List.of("DOE", "JANE", "19800101", "1234567890", "AB", "ON", "F"));
    }

    @AfterEach
    void restoreHomeDir() {
        if (homeDirBefore == null) {
            CarlosProperties.getInstance().remove("HOME_DIR");
        } else {
            CarlosProperties.getInstance().put("HOME_DIR", homeDirBefore);
        }
    }

    @Test
    void shouldRegenerateBonusClaimAsFiled_whenFilingHasMarkedItBilled() throws Exception {
        int bonus = persistClaim("I", "Q040A", "", "", "", "", "");
        int patientClaim = persistClaim("O", "A001A", "1234567890", "AB", "19800101", "DOE,JANE", "F");

        OhipClaimFileService filing = newWriter();
        filing.createBillingFileStr(loggedInInfo, "0", new String[] {"O", "I"}, true, "P", false);
        String filed = filing.getValue();
        Files.writeString(billingDirectory.resolve("HJ999998.001"), filed);
        filing.updateHeader1BilledBatchId(String.valueOf(bonus), "1");
        filing.updateHeader1BilledBatchId(String.valueOf(patientClaim), "1");
        entityManager.flush();
        entityManager.clear();
        assertThat(headerDao.find(bonus).getStatus()).isEqualTo("B");
        assertThat(headerDao.find(patientClaim).getStatus()).isEqualTo("B");

        OhipClaimFileService regeneration = newWriter();
        regeneration.setOhipFilename("HJ999998.001");
        regeneration.readInBillingNo();
        regeneration.createBillingFileStr(loggedInInfo, "0", new String[] {"B"}, true, "P", false);

        assertThat(filing.getErrorFatalMsg()).isEmpty();
        assertThat(regeneration.getErrorFatalMsg()).isEmpty();
        assertThat(regeneration.getErrorMsg()).doesNotContain("HIN is invalid");
        String bonusNumber = String.format("%08d", bonus);
        assertThat(claimRecord(regeneration.getValue(), bonus))
                .isEqualTo(claimRecord(filed, bonus))
                .isEqualTo("HEH" + " ".repeat(20) + bonusNumber + "HCPP" + " ".repeat(44));
        assertThat(claimRecord(regeneration.getValue(), patientClaim))
                .isEqualTo(claimRecord(filed, patientClaim))
                .startsWith("HEH1234567890AB19800101" + String.format("%08d", patientClaim) + "HCPP");
        assertThat(regeneration.getValue()).contains("\nHETQ040A").contains("\nHETA001A");
    }

    @Test
    void shouldRegenerateWithTheChartsIdentity_whenTheFiledRecordNamedThePatient() throws Exception {
        // A claim stored without identity but filed while it had status O went out with the chart's
        // identity. Regeneration keeps doing that: the stored header alone does not make a bonus.
        int claim = persistClaim("O", "A001A", "", "", "", "", "");

        OhipClaimFileService filing = newWriter();
        filing.createBillingFileStr(loggedInInfo, "0", new String[] {"O"}, true, "P", false);
        String filed = filing.getValue();
        Files.writeString(billingDirectory.resolve("HJ999998.002"), filed);
        filing.updateHeader1BilledBatchId(String.valueOf(claim), "1");
        entityManager.flush();
        entityManager.clear();

        OhipClaimFileService regeneration = newWriter();
        regeneration.setOhipFilename("HJ999998.002");
        regeneration.readInBillingNo();
        regeneration.createBillingFileStr(loggedInInfo, "0", new String[] {"B"}, true, "P", false);

        assertThat(claimRecord(regeneration.getValue(), claim))
                .isEqualTo(claimRecord(filed, claim))
                .startsWith("HEH1234567890AB19800101" + String.format("%08d", claim) + "HCPP");
    }

    private OhipClaimFileService newWriter() {
        SiteDao sites = mock(SiteDao.class);
        when(sites.getAllSites()).thenReturn(List.of());
        OhipClaimFileService writer = new OhipClaimFileService(
                demographicManager, headerDao, mock(BillingONHeaderDao.class), filenameDao, sites,
                itemDao, mock(BillingServiceDao.class), diskNameDao, lookupService);
        writer.setProviderNo(PROVIDER_NO);
        writer.setDateRange(new DateRange(
                java.sql.Date.valueOf("2026-03-01"), java.sql.Date.valueOf("2026-03-31")));
        writer.setEFlag("0");
        writer.setContextPath("");
        return writer;
    }

    /** Persists one claim with one item, both carrying {@code status}, and the given stored identity. */
    private int persistClaim(String status, String serviceCode, String hin, String ver, String dob,
                             String name, String sex) {
        BillingONCHeader1 header = new BillingONCHeader1();
        header.setHeaderId(0);
        header.setTranscId("HE");
        header.setRecId("H");
        header.setHin(hin);
        header.setVer(ver);
        header.setDob(dob);
        header.setDemographicName(name);
        header.setSex(sex);
        header.setProvince("ON");
        header.setPayProgram("HCP");
        header.setPayee("P");
        header.setRefNum("");
        header.setFaciltyNum("0000");
        header.setRefLabNum("");
        header.setManReview("");
        header.setLocation("0000");
        header.setDemographicNo(PATIENT);
        header.setProviderNo(PROVIDER_NO);
        header.setAppointmentNo(0);
        header.setStatus(status);
        header.setBillingDate(java.sql.Date.valueOf("2026-03-04"));
        header.setBillingTime(java.sql.Time.valueOf("09:00:00"));
        header.setVisitType("00");
        header.setTotal(new BigDecimal("25.00"));
        header.setPaid(new BigDecimal("0.00"));
        header.setProviderOhipNo("123456");
        header.setProviderRmaNo("");
        header.setApptProviderNo(PROVIDER_NO);
        header.setCreator(PROVIDER_NO);
        header.setComment("");
        BillingONItem item = new BillingONItem();
        item.setTranscId("HE");
        item.setRecId("T");
        item.setServiceCode(serviceCode);
        item.setServiceCount("1");
        item.setFee("25.00");
        item.setDx("401");
        item.setDx1("");
        item.setDx2("");
        item.setServiceDate(java.sql.Date.valueOf("2026-03-04"));
        item.setStatus(status);
        header.addBillingItem(item);
        entityManager.persist(header);
        entityManager.flush();
        entityManager.clear();
        return header.getId();
    }

    /** The claim header record (HEH) of one claim in a generated file. */
    private static String claimRecord(String file, int claim) {
        String claimNumber = String.format("%08d", claim);
        return file.lines()
                .filter(line -> line.startsWith("HEH") && line.length() >= 31
                        && line.substring(23, 31).equals(claimNumber))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no header record for claim " + claimNumber));
    }
}
