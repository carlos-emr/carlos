/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Assembles {@link PathNetSearchReportsViewModel} for {@code lab/CA/BC/searchreports.jsp}.
 *
 * <p>No per-patient lock filter is added here because DEF-070 is owner-deferred under the
 * role-based access decision in {@code remaining/access-findings.md}.</p>
 *
 * @since 2027-01-01
 */
@Service
public class PathNetSearchReportsViewModelAssembler {

    private final Hl7LinkDao linkDao;

    /**
     * Creates the assembler.
     *
     * @param linkDao Hl7LinkDao PathNet report search repository
     */
    public PathNetSearchReportsViewModelAssembler(Hl7LinkDao linkDao) {
        this.linkDao = linkDao;
    }

    /**
     * Searches PathNet reports using the supplied filters.
     *
     * @param rawStart String start date text
     * @param rawEnd String end date text
     * @param rawProviderNo String provider filter or special token ({@code -APL}, {@code -ULL}, {@code -UAP})
     * @param rawOrderBy String sort column key
     * @param rawCommand String search command parameter
     * @param contextPath String servlet context path
     * @return PathNetSearchReportsViewModel immutable page model
     */
    public PathNetSearchReportsViewModel assemble(String rawStart, String rawEnd, String rawProviderNo,
            String rawOrderBy, String rawCommand, String contextPath) {
        String startParam = Misc.check(rawStart, "").trim();
        String endParam = Misc.check(rawEnd, "").trim();
        Date start = ConversionUtils.fromDateString(startParam);
        Date end = ConversionUtils.fromDateString(endParam);
        String providerNo = Misc.check(rawProviderNo, "");
        String orderBy = Misc.check(rawOrderBy, "pid_id");
        String command = Misc.check(rawCommand, "");

        List<PathNetSearchReportsViewModel.ProviderOption> providers = new ArrayList<>();
        providers.add(new PathNetSearchReportsViewModel.ProviderOption("-APL", "Linked Labs", "-APL".equals(providerNo)));
        providers.add(new PathNetSearchReportsViewModel.ProviderOption("-ULL", "Unlinked Labs", "-ULL".equals(providerNo)));
        providers.add(new PathNetSearchReportsViewModel.ProviderOption("-UAP", "Unassigned Patients", "-UAP".equals(providerNo)));
        for (Object[] row : linkDao.findProvidersWithReports()) {
            String value = row[0] == null ? "" : String.valueOf(row[0]);
            String lastName = row[1] == null ? "" : String.valueOf(row[1]);
            String firstName = row[2] == null ? "" : String.valueOf(row[2]);
            providers.add(new PathNetSearchReportsViewModel.ProviderOption(
                    value, lastName + ", " + firstName, value.equals(providerNo)));
        }

        List<PathNetSearchReportsViewModel.Row> rows = new ArrayList<>();
        boolean odd = true;
        for (Object[] entry : linkDao.findReports(start, end, providerNo, orderBy, command)) {
            String pid = entry[0] == null ? "" : String.valueOf(entry[0]);
            String patientName = entry[1] == null ? "" : String.valueOf(entry[1]);
            String orderingProvider = entry[2] == null ? "" : String.valueOf(entry[2]);
            String resultCopiesTo = entry[3] == null ? "" : String.valueOf(entry[3]);
            String status = entry[4] == null ? null : String.valueOf(entry[4]);
            String signedOn = entry[5] == null ? "" : String.valueOf(entry[5]);
            String lastName = entry[6] == null ? "" : String.valueOf(entry[6]);
            String firstName = entry[7] == null ? "" : String.valueOf(entry[7]);
            String dateTime = entry[8] == null ? "" : entry[8].toString();
            String signingProvider = lastName.isEmpty() ? "" : lastName + ", " + firstName;
            rows.add(new PathNetSearchReportsViewModel.Row(
                    pid,
                    patientName,
                    splitTilde(orderingProvider),
                    splitTilde(resultCopiesTo),
                    statusLabel(status),
                    dateOnly(signedOn),
                    signingProvider,
                    dateOnly(dateTime),
                    odd));
            odd = !odd;
        }

        String ctx = contextPath == null ? "" : contextPath;
        String base = ctx + "/lab/CA/BC/ViewSearchReports";
        return new PathNetSearchReportsViewModel(
                providerNo,
                startParam,
                endParam,
                providers,
                ctx + "/lab/CA/BC/ViewReport",
                sortUrl(base, providerNo, startParam, endParam, null),
                sortUrl(base, providerNo, startParam, endParam, "patient_name"),
                sortUrl(base, providerNo, startParam, endParam, "ordering_provider"),
                sortUrl(base, providerNo, startParam, endParam, "result_copies_to"),
                sortUrl(base, providerNo, startParam, endParam, "status"),
                sortUrl(base, providerNo, startParam, endParam, "signed_on"),
                sortUrl(base, providerNo, startParam, endParam, "last_name"),
                sortUrl(base, providerNo, startParam, endParam, "date_time"),
                rows);
    }

    private static String sortUrl(String base, String providerNo, String startParam, String endParam, String orderBy) {
        LocalAddress address = LocalAddress.of(base)
                .with("cmd_search", "search")
                .with("provider_no", providerNo)
                .withOptional("start", startParam)
                .withOptional("end", endParam);
        if (orderBy != null) {
            address.with("orderby", orderBy);
        }
        return address.toString();
    }

    private static String statusLabel(String status) {
        if (status == null || status.isEmpty()) {
            return "";
        }
        return switch (status.charAt(0)) {
            case 'S' -> "Signed";
            case 'P' -> "Pending";
            case 'A' -> "Assigned";
            case 'N' -> "New";
            default -> "";
        };
    }

    private static String dateOnly(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        int space = value.indexOf(' ');
        return space > -1 ? value.substring(0, space) : value;
    }

    private static List<String> splitTilde(String value) {
        if (value == null || value.isEmpty()) {
            return List.of();
        }
        return Arrays.asList(value.split("~", -1));
    }
}
