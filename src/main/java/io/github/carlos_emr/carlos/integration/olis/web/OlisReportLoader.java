/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.enumerator.LabType;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.web.OlisRequestResolver.ClinicalRequest;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import ca.uhn.hl7v2.HL7Exception;
import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Finds the reports of OLIS that are to be printed: one that lies in the inbox, or what a search has just found. */
@Component
@Lazy
public class OlisReportLoader {

    private final OlisRequestResolver requests;
    private final Hl7TextMessageDao messages;
    private final PatientLabRoutingDao routings;
    // Needs the key of the ONE ID store, so it is created with the first request that uses it.
    private final ObjectProvider<OlisConsentOverrideCoordinator> consents;

    public OlisReportLoader(OlisRequestResolver requests, Hl7TextMessageDao messages, PatientLabRoutingDao routings,
            ObjectProvider<OlisConsentOverrideCoordinator> consents) {
        this.requests = requests;
        this.messages = messages;
        this.routings = routings;
        this.consents = consents;
    }

    /**
     * What is to be printed.
     *
     * @param incomplete    the search ended before OLIS had sent everything
     * @param demographicNo the chart they belong to, or {@code null} for a lab without one
     */
    record PrintableReports(List<OlisNormalizedReport> reports, boolean incomplete, Integer demographicNo) {
    }

    /**
     * A report in the inbox, for a user who may read the results of the patient it is filed under.
     *
     * @throws SecurityException       if the user has no right to the results of this patient
     * @throws ResponseStatusException 404 if there is no report of OLIS with this number, 403 if it belongs to another
     *                                 patient than the request names
     */
    PrintableReports stored(ClinicalRequest asked, int labNo) {
        Integer owner = resolveOwnerDemographicNo(labNo);
        if (owner != null) {
            if (asked.demographicNo() != null && !owner.equals(asked.demographicNo())) {
                throw refuse(asked, labNo, owner);
            }
            requests.requireAccess(asked.user(), "r", owner);
        }
        Hl7TextMessage stored = messages.find(labNo);
        if (stored == null || !LabType.OLIS_HL7.name().equals(stored.getType())
                || StringUtils.isBlank(stored.getBase64EncodedeMessage())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        try {
            String er7 = new String(
                    Base64.getMimeDecoder().decode(stored.getBase64EncodedeMessage()), StandardCharsets.UTF_8);
            OlisHl7DisplayHandler handler = new OlisHl7DisplayHandler();
            handler.init(er7);
            OlisNormalizedReport report = handler.getNormalizedReport();
            if (report != null) {
                return new PrintableReports(List.of(report), false, owner);
            }
        } catch (IllegalArgumentException | HL7Exception _) {
            // What cannot be read is no report of OLIS.
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    /**
     * The reports that the last search has found, all of them or the one with this number.
     *
     * @throws ResponseStatusException 404 if this session has no such results any more, 403 if they need a consent
     *                                 override that is not in force
     */
    PrintableReports found(ClinicalRequest asked, OlisPrintForm form, HttpSession session, Instant now) {
        Integer index = form.reportIndex();
        if (index != null && index < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var stored = OlisSearchSessionStore.lookupResult(
                session, form.resultHandle(), asked.providerNo(), asked.demographicNo(), now)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        List<OlisNormalizedReport> all = stored.reports();
        if (index != null && index >= all.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        boolean overridden = form.overrideApplied() || stored.overrideVerified();
        if (overridden && !consents.getObject().hasVerifiedActiveOverride(
                asked.providerNo(), asked.demographicNo(), stored.transport())) {
            throw refuse(asked, null, asked.demographicNo());
        }
        // The page asks for no report in particular and gets every one, as the import takes every one.
        List<OlisNormalizedReport> wanted = index == null ? all : List.of(all.get(index));
        return new PrintableReports(wanted.stream().map(report -> report.withOverrideApplied(overridden)).toList(),
                stored.incomplete(), asked.demographicNo());
    }

    private static ResponseStatusException refuse(ClinicalRequest asked, Integer labNo, Integer demographicNo) {
        log(asked, LogConst.REFUSED, labNo, demographicNo);
        return new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    static void log(ClinicalRequest asked, String action, Integer labNo, Integer demographicNo) {
        LogAction.addLog(asked.user(), action, LogConst.CON_OLIS, Objects.toString(labNo, null),
                Objects.toString(demographicNo, null), "print");
    }

    private Integer resolveOwnerDemographicNo(int labNo) {
        List<PatientLabRouting> routes = routings.findByLabNoAndLabType(
                labNo, PatientLabRoutingDao.HL7);
        if (routes != null) {
            for (PatientLabRouting r : routes) {
                if (r != null && r.getDemographicNo() != null && r.getDemographicNo() > 0) {
                    return r.getDemographicNo();
                }
            }
        }
        return null;
    }
}
