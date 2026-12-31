/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;

/**
 * Changes the rules for the incoming reports of a provider: who else receives them, and whether his own copy is filed
 * at once. A rule that is taken off stays in the database as archived.
 */
@Service
@Transactional
public class ForwardingRulesService {

    private static final String FILED = "F";
    private static final String NEW = "N";
    /** The recipient of a rule that only files. No report reaches a provider who has a rule without a recipient. */
    private static final String NOBODY = "0";

    private final IncomingLabRulesDao rules;

    public ForwardingRulesService(IncomingLabRulesDao rules) {
        this.rules = rules;
    }

    /** Adds recipients to those the provider has, each one once. Whether his own copy is filed is the same for all of them. */
    public void update(String provider, List<String> newRecipients, boolean file) {
        String status = file ? FILED : NEW;
        newRecipients.stream().distinct()
                .filter(recipient -> rules.findCurrentByProviderNoAndFrwdProvider(provider, recipient).isEmpty())
                .forEach(recipient -> add(provider, recipient, status));
        if (forwards(provider)) {
            archive(rules.findCurrentByProviderNoAndFrwdProvider(provider, NOBODY));
            rules.findCurrentByProviderNo(provider).forEach(rule -> rule.setStatus(status));
        } else {
            clear(provider);
            if (file) add(provider, NOBODY, FILED);
        }
    }

    public void removeRecipient(String provider, String recipient) {
        List<IncomingLabRules> removed = rules.findCurrentByProviderNoAndFrwdProvider(provider, recipient);
        archive(removed);
        boolean filed = removed.stream().anyMatch(rule -> FILED.equals(rule.getStatus()));
        // Without this setting a report is filed only while somebody else receives it.
        if (filed && !forwards(provider) && CarlosProperties.getInstance().isPropertyActive("AUTO_FILE_LABS")) {
            add(provider, NOBODY, FILED);
        }
    }

    public void clear(String provider) {
        archive(rules.findCurrentByProviderNo(provider));
    }

    private boolean forwards(String provider) {
        return !rules.findRules(provider).isEmpty();
    }

    private void add(String provider, String recipient, String status) {
        IncomingLabRules rule = new IncomingLabRules();
        rule.setProviderNo(provider);
        rule.setFrwdProviderNo(recipient);
        rule.setStatus(status);
        rules.persist(rule);
    }

    private static void archive(List<IncomingLabRules> current) {
        current.forEach(rule -> rule.setArchive("1"));
    }
}
