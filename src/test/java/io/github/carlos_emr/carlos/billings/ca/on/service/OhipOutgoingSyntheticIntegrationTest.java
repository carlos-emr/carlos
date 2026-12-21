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
import io.github.carlos_emr.carlos.billing.CA.ON.model.BillingONHeader;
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
import java.sql.Date;
import java.sql.Time;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Exercise the production writer with invented H2 bills. Never use production charts or
 * settings. The expected records come from the fixture plan, independently of the DAOs.
 * CI exports only the synthetic text files into a newly created directory for Python.
 */
@Tag("integration")
@Tag("billing")
@Transactional
@DisplayName("Ontario solo billing from fictional database rows to outgoing records")
class OhipOutgoingSyntheticIntegrationTest extends CarlosTestBase {
    private static final String PROVIDER = "999997";
    private static final String CARD = "9876543217"; // Ministry §4.14 worked example
    private static final int PATIENT = 710000;
    private static final String[] CODES = {
            "A001A", "A007A", "K013A", "A003A", "C002A",
            "A005A", "G590A", "K005A", "A007A", "Q040A"
    };

    @Autowired private BillingONCHeader1Dao headerDao;
    @Autowired private BillingONItemDao itemDao;
    @Autowired private BillingONHeaderDao batchDao;
    @Autowired private BillingONDiskNameDao diskNameDao;
    @Autowired private BillingONFilenameDao filenameDao;
    @PersistenceContext
    private EntityManager em;

    private final LoggedInInfo login = new LoggedInInfo();
    private final DemographicManager charts = mock(DemographicManager.class);
    private final BillingOnLookupService lookup = mock(BillingOnLookupService.class);

    @Test
    void shouldWriteOnlyEligibleClaims_whenMixedBillsAreStoredInH2(@TempDir Path temp) throws Exception {
        boolean large = "true".equals(System.getenv("OHIP_SYNTHETIC_LARGE"));
        if (large) {
            em.unwrap(org.hibernate.Session.class).doWork(connection ->
                    assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("H2"));
        }
        Path destination = large ? Files.createDirectory(Path.of("target", "ohip-synthetic")) : temp;
        CarlosProperties properties = CarlosProperties.getInstance();
        Object previous = properties.put("HOME_DIR", temp.toAbsolutePath() + File.separator);
        try {
            for (int i = 0; i < CODES.length; i++) {
                String id = Integer.toString(PATIENT + i);
                Demographic chart = mock(Demographic.class);
                when(chart.getRosterStatus()).thenReturn("RO");
                when(chart.getBirthDayAsString()).thenReturn("1980-02-29");
                when(chart.getSex()).thenReturn("F");
                when(charts.getDemographic(login, id)).thenReturn(chart);
                when(lookup.getPatientCurBillingDemo(login, id)).thenReturn(List.of(
                        "TEST", "ALPHA", "19800229", i == 1 ? "000123456" : CARD,
                        i == 1 ? "" : "AB", i == 1 ? "AB" : "ON", "2"));
            }
            for (int day = 1; day <= (large ? 10 : 1); day++) {
                exerciseBatch(temp, destination, day, large ? 1000 : 20);
            }
        } finally {
            if (previous == null) {
                properties.remove("HOME_DIR");
            } else {
                properties.put("HOME_DIR", previous);
            }
        }
    }

    private void exerciseBatch(Path temp, Path destination, int day, int count) throws Exception {
        LocalDate date = LocalDate.of(2026, 3, day);
        Date whenBilled = Date.valueOf(date);
        String stamp = date.format(DateTimeFormatter.BASIC_ISO_DATE);
        BillingONHeader batch = new BillingONHeader();
        batch.setTransactionId("HE");
        batch.setRecordId("B");
        batch.setSpecId("V03");
        batch.setMohOffice("P");
        batch.setBatchId(stamp + "0001");
        batch.setGroupNum("0000");
        batch.setProviderRegNum("999997");
        batch.setSpecialty("00");
        batch.setBatchDate(whenBilled);
        em.persist(batch);

        List<String> expected = new ArrayList<>();
        expected.add(pad("HEBV03P" + stamp + "0001      000099999700"));
        int total = 0;
        int items = 0;
        for (int n = 0; n < count; n++) {
            int type = n % CODES.length;
            String program = switch (type) {
                case 1 -> "RMB";
                case 2 -> "WCB";
                default -> "HCP";
            };
            String status = type == 9 ? "I" : type == 2 ? "W" : "O";
            BillingONCHeader1 h = claim(type, whenBilled, n, program, status);
            List<String> lines = new ArrayList<>();
            int subtotal = 0;
            int size = type == 6 ? 3 : type == 7 ? 2 : 1;
            for (int j = 0; j < size; j++) {
                int units = type == 8 ? 99 : 1 + j;
                int cents = type == 9 ? 0 : (100 + day + n + j) * units;
                String code = j == 0 ? CODES[type] : j == 1 ? "G365A" : "G700A";
                h.addBillingItem(item(whenBilled, code, cents, units, status));
                lines.add(pad(String.format(Locale.ROOT, "HET%s  %06d%02d%s401", code, cents, units, stamp)));
                subtotal += cents;
            }
            if (type == 0) {
                h.addBillingItem(item(whenBilled, "A003A", 100, 1, "S"));
                h.addBillingItem(item(whenBilled, "A003A", 100, 1, "D"));
                // Same date and provider, including an open patient-pay bill with an insured code.
                for (String payer : List.of("PAT", "OCF", "HCP")) {
                    String excludedStatus = "HCP".equals(payer) ? (n % 20 == 0 ? "D" : "B") : "O";
                    BillingONCHeader1 excluded = claim(0, whenBilled, n, payer, excludedStatus);
                    excluded.setTotal(BigDecimal.ONE);
                    excluded.addBillingItem(item(whenBilled, "A001A", 100, 1, excludedStatus));
                    em.persist(excluded);
                }
            }
            h.setTotal(BigDecimal.valueOf(subtotal, 2));
            em.persist(h);
            total += subtotal;
            items += size;
            String identity = type == 9 ? " ".repeat(20) : type == 1 ? " ".repeat(12) + "19800229" : CARD + "AB19800229";
            String extra = switch (type) {
                case 4 -> "      1111" + stamp + "     HIP";
                case 5 -> "999996";
                case 6 -> " ".repeat(22) + "YOFF";
                default -> "";
            };
            expected.add(pad("HEH" + identity + String.format(Locale.ROOT, "%08d", h.getId())
                    + program + (type == 3 ? "S" : "P") + extra));
            if (type == 1) {
                expected.add(pad("HER000123456   TEST     ALPHA2AB"));
            }
            expected.addAll(lines);
        }
        expected.add(pad(String.format(Locale.ROOT, "HEE%04d%04d%05d", count, count / 10, items)));
        em.flush();
        em.clear();

        // Verify the negative controls exist in this same window. For a new disk
        // BillingOnDiskService requests O/W/I and relies on the DAO for filtering.
        DateRange window = new DateRange(whenBilled, whenBilled);
        List<BillingONCHeader1> controls = headerDao.findByProviderStatusAndDateRange(
                PROVIDER, List.of("B", "D"), window);
        assertThat(controls).hasSize(count / 10);
        assertThat(controls).extracting(BillingONCHeader1::getStatus).containsOnly("B", "D");
        em.clear();

        SiteDao sites = mock(SiteDao.class);
        when(sites.getAllSites()).thenReturn(List.of());
        OhipClaimFileService writer = new OhipClaimFileService(charts, headerDao, batchDao,
                filenameDao, sites, itemDao, mock(BillingServiceDao.class), diskNameDao, lookup);
        writer.setProviderNo(PROVIDER);
        writer.setDateRange(window);
        writer.setContextPath("");
        writer.setEFlag("0");
        writer.createBillingFileStr(login, batch.getId().toString(), new String[]{"O", "W", "I"}, false, "P", false);
        assertThat(writer.getErrorFatalMsg()).isEmpty();
        assertThat(writer.getErrorMsg()).isEmpty();
        assertThat(writer.getBigTotal()).isEqualByComparingTo(BigDecimal.valueOf(total, 2));
        String name = String.format(Locale.ROOT, "HC999997.%03d", day);
        writer.setOhipFilename(name);
        writer.writeFile(writer.getValue());
        Path file = temp.resolve(name);
        List<String> actual = Files.readAllLines(file);
        // CI checks the raw bytes separately. Permit either §4.2 marker if added by the writer.
        if (!actual.isEmpty() && ("\032".equals(actual.getLast()) || "\004".equals(actual.getLast()))) {
            actual.removeLast();
        }
        if (!actual.isEmpty() && actual.getFirst().length() == 79
                && "000000".equals(actual.getFirst().substring(19, 25))) {
            expected.set(0, pad("HEBV03P" + stamp + "0001000000000099999700"));
        }
        assertThat(actual.size()).isEqualTo(expected.size());
        for (int i = 0; i < expected.size(); i++) {
            assertThat(actual.get(i)).as("synthetic record %d", i + 1).isEqualTo(expected.get(i));
        }
        if (!temp.equals(destination)) {
            Files.copy(file, destination.resolve(name));
        }
        em.clear();
    }

    private static String pad(String s) {
        return s + " ".repeat(79 - s.length());
    }

    private static BillingONCHeader1 claim(int type, Date date, int n, String program, String status) {
        BillingONCHeader1 h = new BillingONCHeader1();
        h.setHeaderId(0);
        h.setTranscId("HE");
        h.setRecId("H");
        h.setHin(type == 9 ? "" : type == 1 ? "000123456" : CARD);
        h.setVer(type == 9 || type == 1 ? "" : "AB");
        h.setDob(type == 9 ? "" : "19800229");
        h.setDemographicName(type == 9 ? "" : "TEST,ALPHA");
        h.setSex(type == 9 ? "" : "2");
        h.setProvince(type == 1 ? "AB" : "ON");
        h.setPayProgram(program);
        h.setPayee(type == 3 ? "S" : "P");
        h.setRefNum(type == 5 ? "999996" : "");
        h.setFaciltyNum(type == 4 ? "1111" : "0000");
        if (type == 4) {
            h.setAdmissionDate(date);
        }
        h.setRefLabNum("");
        h.setManReview(type == 6 ? "Y" : "");
        h.setLocation(type == 4 ? "HIP" : type == 6 ? "OFF" : "0000");
        h.setDemographicNo(PATIENT + type);
        h.setProviderNo(PROVIDER);
        h.setAppointmentNo(0);
        h.setStatus(status);
        h.setBillingDate(date);
        h.setBillingTime(Time.valueOf(LocalTime.of(9, 0).plusSeconds(n)));
        h.setVisitType("00");
        h.setPaid(BigDecimal.ZERO);
        h.setProviderOhipNo(PROVIDER);
        h.setProviderRmaNo("");
        h.setApptProviderNo(PROVIDER);
        h.setCreator(PROVIDER);
        h.setComment("");
        return h;
    }

    private static BillingONItem item(Date date, String code, int cents, int count, String status) {
        BillingONItem item = new BillingONItem();
        item.setTranscId("HE");
        item.setRecId("T");
        item.setServiceCode(code);
        item.setServiceCount(Integer.toString(count));
        item.setFee(BigDecimal.valueOf(cents, 2).toPlainString());
        item.setDx("401");
        item.setDx1("");
        item.setDx2("");
        item.setServiceDate(date);
        item.setStatus(status);
        return item;
    }
}
