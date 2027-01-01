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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.commn.model.Provider;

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

    /**
     * One provider entry displayed on the lab forwarding rules administration page.
     *
     * @param providerNo String the provider number
     * @param firstName String the provider first name
     * @param lastName String the provider last name
     */
    public record ProviderOption(String providerNo, String firstName, String lastName) {
    }

    /**
     * View model for {@code admin/labforwardingrules.jsp}.
     *
     * @param providerNo String selected provider number ({@code "0"} when none is selected)
     * @param rulesSet boolean whether any current rule exists for the selected provider
     * @param status String incoming status code ({@code "N"} or {@code "F"})
     * @param autoFileLabs boolean whether {@code AUTO_FILE_LABS} is active
     * @param allProviders List&lt;ProviderOption&gt; doctors and residents for selection
     * @param forwardedProviders List&lt;ProviderOption&gt; current forwarding recipients
     * @param availableProviders List&lt;ProviderOption&gt; providers eligible to be added
     */
    public record AdminForwardingRulesViewModel(
            String providerNo,
            boolean rulesSet,
            String status,
            boolean autoFileLabs,
            List<ProviderOption> allProviders,
            List<ProviderOption> forwardedProviders,
            List<ProviderOption> availableProviders) {
    }

    private final IncomingLabRulesDao rules;
    private final ProviderDao providers;

    /**
     * Creates a forwarding rules service.
     *
     * @param rules IncomingLabRulesDao persistence for forwarding rules
     * @param providers ProviderDao lookup for doctors and residents
     */
    public ForwardingRulesService(IncomingLabRulesDao rules, ProviderDao providers) {
        this.rules = rules;
        this.providers = providers;
    }

    /**
     * Loads the data required to render {@code admin/labforwardingrules.jsp} for the selected provider.
     *
     * @param providerNo String selected provider number, or {@code null}/blank for none
     * @return AdminForwardingRulesViewModel page model with provider lists, current rules, and clinic settings
     */
    @Transactional(readOnly = true)
    public AdminForwardingRulesViewModel loadAdminPage(String providerNo) {
        String selected = (providerNo == null || providerNo.isBlank()) ? NOBODY : providerNo;
        List<Provider> candidates = new ArrayList<>();
        List<Provider> doctors = providers.getProvidersByType(ProviderDao.PR_TYPE_DOCTOR);
        if (doctors != null) {
            candidates.addAll(doctors);
        }
        List<Provider> residents = providers.getProvidersByType(ProviderDao.PR_TYPE_RESIDENT);
        if (residents != null) {
            candidates.addAll(residents);
        }
        candidates.sort(Comparator.comparing(Provider::getFormattedName));
        List<ProviderOption> allProviders = candidates.stream()
                .map(p -> new ProviderOption(p.getProviderNo(), p.getFirstName(), p.getLastName()))
                .toList();

        boolean rulesSet = false;
        String status = NEW;
        List<ProviderOption> forwardedProviders = List.of();
        if (!NOBODY.equals(selected)) {
            List<IncomingLabRules> current = rules.findCurrentByProviderNo(selected);
            rulesSet = current != null && !current.isEmpty();
            if (rulesSet) {
                String storedStatus = current.get(0).getStatus();
                status = (storedStatus == null || storedStatus.isEmpty()) ? NEW : storedStatus;
            }
            List<Object[]> ruleRows = rules.findRules(selected);
            if (ruleRows != null) {
                forwardedProviders = ruleRows.stream()
                        .map(row -> (Provider) row[1])
                        .map(p -> new ProviderOption(p.getProviderNo(), p.getFirstName(), p.getLastName()))
                        .toList();
            }
        }
        Set<String> forwardedIds = forwardedProviders.stream()
                .map(ProviderOption::providerNo)
                .collect(Collectors.toSet());
        List<ProviderOption> availableProviders = allProviders.stream()
                .filter(p -> !selected.equals(p.providerNo()) && !forwardedIds.contains(p.providerNo()))
                .toList();
        boolean autoFileLabs = CarlosProperties.getInstance().isPropertyActive("AUTO_FILE_LABS");
        return new AdminForwardingRulesViewModel(selected, rulesSet, status, autoFileLabs,
                allProviders, forwardedProviders, availableProviders);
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
