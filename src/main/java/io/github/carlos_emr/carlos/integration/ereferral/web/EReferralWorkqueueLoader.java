/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * Reads one page of the referrals that a clinician may see, the open ones first.
 *
 * @since 2026-12-31
 */
@Component
@Lazy
public class EReferralWorkqueueLoader {

    static final int PAGE_SIZE = 50;

    /** Maximum batches scanned per workqueue request so heavily restricted clinics cannot exhaust CPU/DB. */
    static final int MAX_SCAN_BATCHES = 20;

    private final SecurityInfoManager rights;
    private final CaseManagementManager programs;
    private final EReferralRequestDao referrals;
    private final EReferralCommunicationDao messages;
    private final DemographicDao patients;

    public EReferralWorkqueueLoader(SecurityInfoManager rights, CaseManagementManager programs,
            EReferralRequestDao referrals, EReferralCommunicationDao messages, DemographicDao patients) {
        this.rights = rights;
        this.programs = programs;
        this.referrals = referrals;
        this.messages = messages;
        this.patients = patients;
    }

    /** The rows of one page, and where it ended when more follow. */
    record Page(List<EReferralRequest> rows, EReferralWorkqueuePosition next) {
    }

    /**
     * Reads on until the page is full of rows the clinician may see and one more shows that
     * another page follows, bounded by {@link #MAX_SCAN_BATCHES} batches per request. Access is
     * decided per patient in code, so a limit in the query alone would leave rows out unnoticed.
     *
     * @param patient the only one whose referrals are wanted, or {@code null} for all
     * @param start   where the page before this one ended, or {@code null} for the first
     */
    Page load(LoggedInInfo user, Integer patient, boolean includeClosed, EReferralWorkqueuePosition start) {
        Walk walk = new Walk(start);
        for (int batches = 0; batches < MAX_SCAN_BATCHES; batches++) {
            List<EReferralRequest> batch = referrals.findForWorkqueue(patient, walk.closed,
                    walk.read != null ? walk.read.changed() : null, walk.read != null ? walk.read.id() : null, PAGE_SIZE + 1);
            if (!walk.show(batch, readable(user, batch))) {
                return new Page(walk.rows, walk.lastShown);
            }
            if (!walk.goOn(batch, includeClosed)) {
                return new Page(walk.rows, null);
            }
        }
        return new Page(walk.rows, walk.place());
    }

    /** How far the queue is read, and which of its rows go on the page. */
    private static final class Walk {

        private final List<EReferralRequest> rows = new ArrayList<>();
        /** The section that is read: the open referrals, then the closed ones. */
        private boolean closed;
        /** The row after which the next batch starts, or {@code null} for the start of the section. */
        private EReferralWorkqueuePosition read;
        private EReferralWorkqueuePosition lastShown;
        private EReferralWorkqueuePosition lastRead;

        private Walk(EReferralWorkqueuePosition start) {
            read = start;
            closed = start != null && start.closed();
        }

        /** @return {@code false} when there is a row more than the page holds */
        private boolean show(List<EReferralRequest> batch, List<EReferralRequest> readable) {
            if (!batch.isEmpty()) {
                lastRead = EReferralWorkqueuePosition.of(batch.getLast(), closed);
            }
            for (EReferralRequest row : readable) {
                if (rows.size() == PAGE_SIZE) {
                    return false;
                }
                rows.add(row);
                lastShown = EReferralWorkqueuePosition.of(row, closed);
            }
            return true;
        }

        /** @return {@code false} at the end of the queue */
        private boolean goOn(List<EReferralRequest> batch, boolean includeClosed) {
            if (batch.size() > PAGE_SIZE) {
                read = EReferralWorkqueuePosition.of(batch.getLast(), closed);
                return true;
            }
            if (closed || !includeClosed) {
                return false;
            }
            closed = true;
            read = null;
            return true;
        }

        /** Where the next page starts when this request has read as much as one may. */
        private EReferralWorkqueuePosition place() {
            if (read != null) {
                return read;
            }
            return lastShown != null ? lastShown : lastRead;
        }
    }

    /** The patients of the rows to show, all of them already found readable, by demographic number. */
    Map<Integer, EReferralPatientDto> patientsOf(Page page) {
        List<Integer> ids = page.rows().stream().map(EReferralRequest::getDemographicNo).distinct().toList();
        return patients.getDemographics(ids).stream().collect(Collectors.toMap(
                Demographic::getDemographicNo, EReferralPatientDto::of, (_, later) -> later));
    }

    /** The ids of the referrals whose performer answered that the patient needs to be seen. */
    Set<Long> needToBeSeen(Page page) {
        return messages.findNeedsToBeSeen(
                page.rows().stream().filter(row -> !row.isRevoked()).map(EReferralRequest::getId).toList());
    }

    /** The rows whose patient's chart and consultations the clinician may open, from one read of the privileges. */
    private List<EReferralRequest> readable(LoggedInInfo user, List<EReferralRequest> batch) {
        List<EReferralRequest> rows = batch.stream()
                .filter(row -> row.getDemographicNo() != null && row.getDemographicNo() > 0)
                .toList();
        List<String> objects = new ArrayList<>();
        objects.add(SmartPrivileges.DEMOGRAPHIC);
        objects.add(SmartPrivileges.CON);
        objects.add(SmartPrivileges.EREFERRAL);
        for (EReferralRequest row : rows) {
            objects.add(SmartPrivileges.DEMOGRAPHIC + "$" + row.getDemographicNo());
            objects.add("_con$" + row.getDemographicNo());
            objects.add("_ereferral$" + row.getDemographicNo());
            objects.add("_eChart$" + row.getDemographicNo());
        }
        SecurityInfoManager.PrivilegeSnapshot access = rights.readOnlySnapshot(user, objects);
        // A failed read is thrown: leaving the rows out would look like there are no referrals.
        return rows.stream()
                .filter(row -> access.hasPrivilegeOrThrow(SmartPrivileges.DEMOGRAPHIC,
                                SecurityInfoManager.READ, String.valueOf(row.getDemographicNo()))
                        && SmartPrivileges.hasEReferralReadAccessOrThrow(access, row.getDemographicNo())
                        && SmartPrivileges.isInProgramDomain(programs,
                                user.getLoggedInProviderNo(), row.getDemographicNo())
                        && access.isAllowedAccessToPatientRecord(row.getDemographicNo()))
                .toList();
    }
}
