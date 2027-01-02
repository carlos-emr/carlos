/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada

 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.integration.dhir;

import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.managers.DHIRSubmissionManager;
import io.github.carlos_emr.carlos.commn.model.DHIRSubmissionLog;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.hl7.fhir.dstu3.model.Bundle;
import org.hl7.fhir.dstu3.model.Immunization;
import org.hl7.fhir.dstu3.model.Patient;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.TransactionException;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/** Submit the consented, session-held bundle once. The result view has no transport or persistence code. */
@Controller
public class SubmitImmunizationController {

    /** Whether it is not known what became of the bundle. */
    private static final String PENDING = "dhirPending";

    private final DhirSubmissionService transport;
    private final SecurityInfoManager securityInfoManager;
    private final DHIRSubmissionManager dhirSubmissionManager;

    public SubmitImmunizationController(SecurityInfoManager securityInfoManager, DhirSubmissionService transport,
            DHIRSubmissionManager dhirSubmissionManager) {
        this.securityInfoManager = securityInfoManager;
        this.transport = transport;
        this.dhirSubmissionManager = dhirSubmissionManager;
    }

    @PostMapping("/dhir/submit")
    @RequiresPrivilege(value = "_prevention", level = SecurityInfoManager.WRITE)
    public String submit(@RequestParam(required = false) String uuid, LoggedInInfo user, HttpServletRequest request,
            Model model) {
        try {
            model.addAttribute("dhirSubmitted", isSubmitted(uuid, user, request.getSession(), model));
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            MiscUtils.getLogger().warn("Unable to confirm DHIR submission: {}", LogSafe.exceptionTrace(e));
            model.addAttribute("dhirSubmitted", false);
        }
        return "prevention/dhirSubmission";
    }

    private boolean isSubmitted(String uuid, LoggedInInfo actor, HttpSession session, Model model) throws IOException {
        Review review = reviewIn(session, uuid);
        if (review == null) return false;
        if (!securityInfoManager.hasPrivilege(actor, "_prevention", "w", review.patient().toString())
                || !securityInfoManager.isAllowedAccessToPatientRecord(actor, review.patient())) {
            throw new SecurityException("missing required sec object (_prevention)");
        }
        Identity identity = identityIn(session);
        if (identity == null) return false;
        var config = CarlosProperties.getInstance();
        var endpoints = DhirSubmissionService.Endpoints.configured(config.getProperty("backendEconsultUrl"),
                config.getProperty("dhir.url"), config.getProperty("dhir.timeout", "60"));
        List<DHIRSubmissionLog> logs = review.logs(actor.getLoggedInProviderNo());
        if (!isClaimed(review, logs, session, model)) return false;

        model.addAttribute(PENDING, true);
        // The identifier of the bundle, made by the server, stays the same when this review is sent again.
        var result = transport.submit(endpoints, review.bundle(), uuid, identity.email(), identity.token());
        if (result == null) return false;
        if (!result.delivered()) {
            handBack(review, logs, session, model);
            return false;
        }
        recordOutcome(result, logs, model);
        return !result.rejected();
    }

    /**
     * A bundle that waits in the session until the user sends it.
     *
     * @param waiting       all bundles of the session
     * @param immunizations the numbers of the immunizations in the bundle
     */
    private record Review(Map<?, ?> waiting, String uuid, Bundle bundle, Integer patient, List<Integer> immunizations) {

        private List<DHIRSubmissionLog> logs(String provider) {
            var logs = new ArrayList<DHIRSubmissionLog>();
            for (Integer id : immunizations) {
                var log = new DHIRSubmissionLog();
                log.setDateCreated(new Date());
                log.setDemographicNo(patient);
                log.setPreventionId(id);
                log.setSubmitterProviderNo(provider);
                log.setBundleId(uuid);
                log.setClientRequestId(uuid);
                logs.add(log);
            }
            return logs;
        }
    }

    /** @return {@code null} unless the session holds the bundle, with one patient and at least one immunization */
    private static Review reviewIn(HttpSession session, String uuid) {
        if (uuid == null || uuid.isBlank() || !(session.getAttribute("bundles") instanceof Map<?, ?> waiting)) {
            return null;
        }
        Object value;
        synchronized (session) {
            value = waiting.get(uuid);
        }
        if (!(value instanceof Bundle bundle) || !uuid.equals(bundle.getId())) return null;

        var patients = new ArrayList<Integer>();
        var immunizations = new ArrayList<Integer>();
        for (var entry : bundle.getEntry()) {
            if (entry.getResource() instanceof Patient person) {
                patients.add(Integer.valueOf(person.getIdElement().getIdPart()));
            } else if (entry.getResource() instanceof Immunization immunization) {
                immunizations.add(Integer.valueOf(immunization.getIdElement().getIdPart()));
            }
        }
        boolean usable = patients.size() == 1 && !immunizations.isEmpty()
                && Stream.concat(patients.stream(), immunizations.stream()).allMatch(number -> number > 0);
        return usable ? new Review(waiting, uuid, bundle, patients.getFirst(), immunizations) : null;
    }

    /** Who sends the bundle, as ONE ID has identified them. */
    private record Identity(String email, String token) {
    }

    /** @return {@code null} if the session has no ONE ID sign-in */
    private static Identity identityIn(HttpSession session) {
        Object identity = session.getAttribute("delegateOneIdEmail") instanceof String delegated && !delegated.isBlank()
                ? delegated : session.getAttribute("oneIdEmail");
        return identity instanceof String email && !email.isBlank()
                && session.getAttribute("oneid_token") instanceof String token && !token.isBlank()
                ? new Identity(email, token) : null;
    }

    /**
     * Records the submission before anything is sent, and takes the review out of the session. If that fails, nothing
     * was sent, and the review stays there to be sent again.
     */
    private boolean isClaimed(Review review, List<DHIRSubmissionLog> logs, HttpSession session, Model model) {
        synchronized (session) {
            if (review.waiting().get(review.uuid()) != review.bundle()) return false;
            try {
                if (!dhirSubmissionManager.claim(logs)) return false;
            } catch (DataAccessException | TransactionException | PersistenceException e) {
                MiscUtils.getLogger().warn("DHIR claim unavailable: {}", LogSafe.exceptionTrace(e));
                model.addAttribute("dhirRetry", true);
                return false;
            }
            review.waiting().remove(review.uuid());
            return true;
        }
    }

    /**
     * Nothing reached the registry: frees the claim and hands the review back so the user can send it again (with the
     * same request id) once ONE ID or the network is available.
     */
    private void handBack(Review review, List<DHIRSubmissionLog> logs, HttpSession session, Model model) {
        try {
            dhirSubmissionManager.release(logs);
        } catch (DataAccessException | TransactionException | PersistenceException e) {
            MiscUtils.getLogger().warn("DHIR release requires reconciliation: {}", LogSafe.exceptionTrace(e));
            return;
        }
        @SuppressWarnings("unchecked")
        var waiting = (Map<Object, Object>) review.waiting();
        synchronized (session) {
            waiting.putIfAbsent(review.uuid(), review.bundle());
        }
        model.addAttribute(PENDING, false);
        model.addAttribute("dhirNotSent", true);
    }

    private void recordOutcome(DhirSubmissionService.Receipt result, List<DHIRSubmissionLog> logs, Model model) {
        try {
            if (result.rejected()) {
                dhirSubmissionManager.reject(logs);
                model.addAttribute("dhirRejected", true);
            } else {
                dhirSubmissionManager.acknowledge(logs, result.transaction(), result.responseId());
            }
            model.addAttribute(PENDING, false);
        } catch (DataAccessException | TransactionException | PersistenceException e) {
            // Keep the durable pending claim if the registry outcome could not be recorded locally.
            MiscUtils.getLogger().warn("DHIR acknowledgement requires reconciliation: {}", LogSafe.exceptionTrace(e));
        }
    }
}
