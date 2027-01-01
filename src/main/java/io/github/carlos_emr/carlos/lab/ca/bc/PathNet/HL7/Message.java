/**
 * Copyright (c) 2001-2002. Andromedia. All Rights Reserved.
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
 * This software was written for
 * Andromedia, to be provided as
 * part of the OSCAR McMaster
 * EMR System
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.lab.ca.bc.PathNet.HL7;

import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MessageDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MshDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObrDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObxDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7OrcDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Message;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Obr;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Pid;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.lab.ca.all.upload.ProviderLabRouting;
import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.HL7.V2_3.MSH;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.HL7.V2_3.PID;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.util.ConversionUtils;

public class Message {
    Logger _logger = MiscUtils.getLogger();
    private final Hl7MessageDao hl7MessageDao;
    private final Hl7MshDao hl7MshDao;
    private final Hl7PidDao hl7PidDao;
    private final Hl7OrcDao hl7OrcDao;
    private final Hl7ObrDao hl7ObrDao;
    private final Hl7ObxDao hl7ObxDao;
    private final Hl7LinkDao hl7LinkDao;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final ProviderLabRoutingDao providerLabRoutingDao;
    private final ProviderDao providerDao;
    private final DemographicDao demographicDao;
    private final MrpRoutingService mrpRoutingService;
    private final PlatformTransactionManager transactionManager;

    private static final String lineBreak = "\n";

    private PID pid = null;
    private MSH msh = null;
    private Node current;

    public Message(String now,
                   Hl7MessageDao hl7MessageDao,
                   Hl7MshDao hl7MshDao,
                   Hl7PidDao hl7PidDao,
                   Hl7OrcDao hl7OrcDao,
                   Hl7ObrDao hl7ObrDao,
                   Hl7ObxDao hl7ObxDao,
                   Hl7LinkDao hl7LinkDao,
                   PatientLabRoutingDao patientLabRoutingDao,
                   ProviderLabRoutingDao providerLabRoutingDao,
                   ProviderDao providerDao,
                   DemographicDao demographicDao,
                   MrpRoutingService mrpRoutingService,
                   PlatformTransactionManager transactionManager) {
        this.current = null;
        this.hl7MessageDao = hl7MessageDao;
        this.hl7MshDao = hl7MshDao;
        this.hl7PidDao = hl7PidDao;
        this.hl7OrcDao = hl7OrcDao;
        this.hl7ObrDao = hl7ObrDao;
        this.hl7ObxDao = hl7ObxDao;
        this.hl7LinkDao = hl7LinkDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.providerLabRoutingDao = providerLabRoutingDao;
        this.providerDao = providerDao;
        this.demographicDao = demographicDao;
        this.mrpRoutingService = mrpRoutingService;
        this.transactionManager = transactionManager;
    }

    // Parses HL7 message. Splits at the line breaks and then checks to see what the
    // line starts with
    // If the line starts with MSH it create a new MSH message and calls parse on
    // the MSH object
    // If the line starts with PID it create a new PID Node and calls parse on it
    // Parse returns a in instance of itself (PID Node)
    // If the line starts with NTE it calls parse on current Node, which is the PID
    // node
    // If the line starts with anything else the pid.parse is called which. The PID
    // object handles parsing
    // any other line ie( ORC, OBR, OBX ) and returns and instance of them selves to
    // (Current)
    // This is how NTE objects get attached to OBX and OBR... because the NTE will
    // follow the OBR or OBX that it was intended for.
    public void Parse(String data) {
        _logger.debug("Parsing HL7 message");
        String[] lines = data.split(lineBreak);
        int count = lines.length;
        _logger.debug("Parsing {} lines", count);
        for (int i = 0; i < count; ++i) {
            if (lines[i].startsWith("MSH")) {
                this.msh = new MSH();
                current = this.msh.Parse(lines[i]);
            } else if (lines[i].startsWith("PID")) {
                this.pid = new PID();
                current = this.pid.Parse(lines[i]);
            } else if (lines[i].startsWith("NTE")) {
                if (current != null) {
                    current.Parse(lines[i]);
                }
            } else if (this.pid != null) {
                current = this.pid.Parse(lines[i]);
            }
        }
    }

    public String toString() {
        return pid.toString();
    }

    public void ToDatabase() throws SQLException {
        Hl7Message h = new Hl7Message();
        h.setDateTime(new Date());
        hl7MessageDao.persist(h);
        int parent = h.getId();

        msh.ToDatabase(parent, hl7MshDao);
        int id = pid.ToDatabase(parent, hl7PidDao, hl7OrcDao, hl7ObrDao, hl7ObxDao);
        linkToProvider(parent, id);
        patientRouteReport(parent);
    }

    /**
     * Routes the message to its ordering and copied-to providers, or to provider "0" (unclaimed)
     * when the OBR is missing or names no known provider whose inbox someone opens. Those are data
     * conditions: the lab must still be stored so it reaches the unclaimed inbox. Nothing is caught,
     * so a failed lookup or routing write propagates and the caller's transaction rolls the message
     * back rather than committing it unrouted or routed to the fallback instead of its provider.
     */
    public void linkToProvider(int parent, int id) {
        List<String> providers = resolveProviders(id);
        if (providers.isEmpty()) {
            ProviderLabRoutingModel l = new ProviderLabRoutingModel();
            l.setProviderNo("0");
            l.setLabNo(parent);
            l.setStatus("N");
            l.setLabType("BCP");
            providerLabRoutingDao.persist(l);
            return;
        }
        ProviderLabRouting routing = new ProviderLabRouting(providerLabRoutingDao, transactionManager);
        for (String prov : providers) {
            routing.routeMagic(parent, prov, "BCP");
        }
    }

    // The ordering provider first, then each result-copies-to provider, resolved from the ministry
    // number in the first component. A blank or unknown number is skipped, not routed to "".
    // As for other uploaded labs, a deactivated provider counts only when a forwarding rule leads
    // from them to an active one: nobody opens the inbox of a retired account.
    private List<String> resolveProviders(int pidId) {
        List<String> providers = new ArrayList<>();
        List<Hl7Obr> obrs = hl7ObrDao.findByPid(pidId);
        if (obrs.isEmpty()) {
            return providers;
        }
        Hl7Obr obr = obrs.get(0);
        addResolvedProviders(providers, obr.getOrderingProvider());
        if (obr.getResultCopiesTo() != null) {
            for (String copiedTo : obr.getResultCopiesTo().split("~")) {
                addResolvedProviders(providers, copiedTo);
            }
        }
        providers.removeIf(providerNo -> !mrpRoutingService.reachesActiveInbox(providerNo, "BCP"));
        return providers;
    }

    private void addResolvedProviders(List<String> providers, String hl7Provider) {
        if (hl7Provider == null || hl7Provider.isBlank()) {
            return;
        }
        // "^DR SMITH" names no ministry number; the provider lookup rejects a blank one, which
        // would roll the lab back instead of sending it to the unclaimed inbox. The lookup compares
        // with LIKE, so a wildcard would name every provider.
        String ministryNo = hl7Provider.split("\\^", -1)[0].trim();
        if (ministryNo.isEmpty() || ministryNo.contains("%") || ministryNo.contains("_")) {
            return;
        }
        for (String providerNo : getProviderNosFromBillingNo(ministryNo)) {
            if (!providers.contains(providerNo)) {
                providers.add(providerNo);
            }
        }
    }

    // One doctor can have two provider records, an old and a current one, with the same number.
    private List<String> getProviderNosFromBillingNo(String providerMinistryNo) {
        List<Provider> providers = providerDao.getBillableProvidersByOHIPNo(providerMinistryNo);
        // The lookup answers null when nobody has the number.
        return providers == null ? List.of() : providers.stream().map(Provider::getProviderNo).toList();
    }

    ////
    /**
     * Links the message to its patient, or to demographic 0 (unmatched) when the PID is missing,
     * cannot be parsed or matches nobody. As in {@link #linkToProvider}, only those data conditions
     * fall back; a failed lookup or routing write propagates.
     */
    public void patientRouteReport(int segmentID) {
        Integer demographicNo = matchPatient(segmentID);
        PatientLabRouting l = new PatientLabRouting();
        l.setLabNo(segmentID);
        l.setLabType("BCP");
        l.setDemographicNo(demographicNo == null ? 0 : demographicNo);
        patientLabRoutingDao.persist(l);

        for (Hl7Pid patient : hl7PidDao.findByMessageId(segmentID)) {
            Hl7Link link = new Hl7Link();
            link.setId(patient.getId());
            link.setDemographicNo(demographicNo == null ? 0 : demographicNo);
            if (demographicNo != null) link.setStatus("N");
            hl7LinkDao.persist(link);
        }

        // NOT ALL DOCS WANT ALL LABS ECHO'D INTO THERE INBOX
        if (demographicNo != null) {
            patientProviderRoute("" + segmentID, demographicNo.toString());
        }
    }

    // Never guess from name/sex or take the first of several patients. A supplied DOB must agree.
    private Integer matchPatient(int segmentID) {
        List<Hl7Pid> pids = hl7PidDao.findByMessageId(segmentID);
        if (pids.size() != 1) return null;
        Hl7Pid patient = pids.get(0);
        Date dob = patient.getDateOfBirth();
        String phn = patient.getExternalId();
        if (phn == null || phn.isBlank()) return null;
        if (dob == null && pid != null && !pid.get("date_of_birth", "").isBlank()) return null;
        List<Demographic> matches = demographicDao.findActiveByExactHin(phn).stream()
                .filter(demo -> dob == null || matchesBirthDate(demo, dob)).toList();
        return matches.size() == 1 ? matches.get(0).getDemographicNo() : null;
    }

    private boolean matchesBirthDate(Demographic demo, Date dob) {
        try {
            return Integer.parseInt(demo.getYearOfBirth()) == Integer.parseInt(new SimpleDateFormat("yyyy").format(dob))
                    && Integer.parseInt(demo.getMonthOfBirth()) == Integer.parseInt(new SimpleDateFormat("MM").format(dob))
                    && Integer.parseInt(demo.getDateOfBirth()) == Integer.parseInt(new SimpleDateFormat("dd").format(dob));
        } catch (NumberFormatException _) {
            return false;
        }
    }

    ////
    public void patientProviderRoute(String lab_no, String demographic_no) {

        Demographic demo = demographicDao.getDemographic(demographic_no);

        if (demo != null) {
            String prov_no = demo.getProviderNo();

            if (prov_no != null && !prov_no.trim().equals("")) {
                List<ProviderLabRoutingModel> routings = providerLabRoutingDao
                        .findByLabNoAndLabTypeAndProviderNo(ConversionUtils.fromIntString(lab_no), "BCP", prov_no);

                if (!routings.isEmpty()) {
                    ProviderLabRouting router = new ProviderLabRouting(providerLabRoutingDao, transactionManager);
                    router.routeMagic(ConversionUtils.fromIntString(lab_no), prov_no, "BCP");
                } else {
                    MiscUtils.getLogger().debug("prov was " + prov_no);
                }
            }
        }
    }
}
