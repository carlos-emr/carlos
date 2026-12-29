/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.ingest;

import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.lab.ForwardingRules;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Decides in whose inboxes a report from OLIS arrives. It is the rule for reports that a laboratory sends itself
 * ({@code MessageUploader.routeToProviders}): somebody has to open the inbox, and the forwarding rules of the clinic
 * apply.
 *
 * @since 2026-12-25
 */
public class OlisRecipientResolver {

    private static final String HL7 = ProviderLabRoutingDao.LAB_TYPE.HL7.name();

    private final MrpRoutingService routing;

    /**
     * @param routing MrpRoutingService knows whether somebody opens an inbox
     */
    public OlisRecipientResolver(MrpRoutingService routing) {
        this.routing = Objects.requireNonNull(routing, "routing");
    }

    /**
     * Finds the inboxes for a report.
     *
     * @param clinicians Collection&lt;String&gt; provider numbers of the clinicians whom the report concerns
     * @return Map&lt;String, String&gt; provider numbers, each with the status of its new inbox entry; empty when nobody
     *         opens any of the inboxes
     */
    public Map<String, String> resolve(Collection<String> clinicians) {
        Map<String, String> recipients = new LinkedHashMap<>();
        for (String clinician : clinicians) {
            // One who left stays a recipient while a rule sends the reports on, as with other laboratories.
            if (routing.reachesActiveInbox(clinician, HL7)) {
                add(clinician, new ForwardingRules(), recipients);
            }
        }
        return recipients;
    }

    private static void add(String providerNo, ForwardingRules rules, Map<String, String> recipients) {
        if (recipients.containsKey(providerNo)) {
            return; // Rules can form a circle.
        }
        recipients.put(providerNo, Objects.requireNonNullElse(
                rules.getStatus(providerNo, HL7), ProviderLabRoutingDao.STATUS.N.name()));
        List<ArrayList<String>> forwardedTo = rules.getProviders(providerNo, HL7);
        forwardedTo.forEach(recipient -> add(recipient.getFirst(), rules, recipients));
    }
}
