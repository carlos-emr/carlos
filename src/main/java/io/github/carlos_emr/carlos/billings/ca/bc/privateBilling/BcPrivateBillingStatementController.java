/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.privateBilling;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.commn.ISO36612;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Clean-room Struts 7 MVC controller for BC private billing statement listing
 * and printable statement previews.
 *
 * <p>Every entry point enforces {@code _billing} read privilege and the BC deployment
 * province guard (returning HTTP 404 on non-BC deployments) prior to database access.</p>
 *
 * @since 2026-12-19
 */
@PageController
public class BcPrivateBillingStatementController extends PageSupport {

    public static final String RESULT_LIST = "list";
    public static final String RESULT_PREVIEW = "preview";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient BcPrivateBillingStatementRepository statementRepository;
    private final transient ProviderDao providerDao;
    private final transient DemographicManager demographicManager;
    private final transient BillingPreferencesDAO billingPreferencesDao;
    private final transient BcPayeeAndClinicDisplayResolver payeeAndClinicResolver;

    /**
     * Constructs the action with its required Spring collaborators.
     *
     * @param securityInfoManager privilege and patient-access enforcement service
     * @param statementRepository read-only BC private billing query repository
     * @param providerDao provider directory DAO
     * @param demographicManager patient demographic lookup service
     * @param billingPreferencesDao BC provider billing preferences DAO
     * @param payeeAndClinicResolver shared BC payee and clinic display resolver
     */
    @Autowired
    public BcPrivateBillingStatementController(SecurityInfoManager securityInfoManager,
                                            BcPrivateBillingStatementRepository statementRepository,
                                            ProviderDao providerDao,
                                            DemographicManager demographicManager,
                                            @Qualifier("BillingPreferencesDAO") BillingPreferencesDAO billingPreferencesDao,
                                            BcPayeeAndClinicDisplayResolver payeeAndClinicResolver) {
        this.securityInfoManager = securityInfoManager;
        this.statementRepository = statementRepository;
        this.providerDao = providerDao;
        this.demographicManager = demographicManager;
        this.billingPreferencesDao = billingPreferencesDao;
        this.payeeAndClinicResolver = payeeAndClinicResolver;
    }

    /**
     * Lists unpaid BC private billing statement summaries, optionally filtered by provider.
     *
     * @return {@link #RESULT_LIST} on success, or {@link ActionSupport#NONE} if refused by the province guard
     * @throws Exception if an I/O or framework error occurs
     */
    @RequestMapping(path = "/billing/CA/BC/privateBilling/Statements", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "list", view = "/WEB-INF/jsp/billing/CA/BC/privateBilling/viewStatement.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        requireBillingReadPrivilege(loggedInInfo);
        if (!requireBcProvince(response)) {
            return NONE;
        }

        String normalizedProviderId = BcPrivateBillingStatementRepository.providerFilter(request.getParameter("providerId"));

        List<Provider> providers = providerDao.getActiveProviders();
        if (providers == null) {
            providers = List.of();
        }
        Map<String, String> providerNames = indexProviderNames(providers);

        List<BcPrivateBillingSummary> rawSummaries = statementRepository.findUnpaidSummaries(normalizedProviderId);
        List<BcPrivateBillingSummary> enrichedSummaries = new ArrayList<>(rawSummaries.size());
        for (BcPrivateBillingSummary summary : rawSummaries) {
            if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, summary.demographicNo())) {
                continue;
            }
            String providerName = resolveProviderDisplayName(summary.providerNo(), providerNames);
            enrichedSummaries.add(new BcPrivateBillingSummary(
                    summary.demographicNo(),
                    summary.demographicName(),
                    summary.providerNo(),
                    providerName,
                    summary.recipientId(),
                    summary.recipientName(),
                    summary.billingStatus(),
                    summary.itemCount(),
                    summary.balance(),
                    summary.latestBillingDate()));
        }

        request.setAttribute("providers", providers);
        request.setAttribute("providerId", normalizedProviderId);
        request.setAttribute("bills", List.copyOf(enrichedSummaries));
        return RESULT_LIST;
    }

    /**
     * Builds printable BC private billing statements for the requested patient/recipient pairs, with the bills of the
     * provider the list was filtered to. A pair whose bills are owed to several payees gets a statement for each.
     *
     * @return {@link #RESULT_PREVIEW} on success, or {@link ActionSupport#NONE} on validation/province refusal
     * @throws Exception if an I/O or framework error occurs
     */
    @RequestMapping(path = "/billing/CA/BC/privateBilling/StatementPreview",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "preview", view = "/WEB-INF/jsp/billing/CA/BC/privateBilling/printPreview.jsp")
    public String preview() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        requireBillingReadPrivilege(loggedInInfo);
        if (!requireBcProvince(response)) {
            return NONE;
        }

        List<BcPrivateBillingBillRef> billRefs = parseBillRefs(request.getParameter("billIds"));
        if (billRefs == null || billRefs.isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        String providerId = BcPrivateBillingStatementRepository.providerFilter(request.getParameter("providerId"));
        boolean billToClinic = Boolean.parseBoolean(request.getParameter("billToClinic"));
        BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock clinicBlock =
                payeeAndClinicResolver.resolveClinicDisplay(createClinicData());
        Map<String, String> providerNameCache = new HashMap<>();
        Map<String, Payee> payeeCache = new HashMap<>();
        String printingProviderNo = loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : "";
        List<BcPrivateBillingPreview> previews = new ArrayList<>(billRefs.size());

        for (BcPrivateBillingBillRef ref : billRefs) {
            if (!securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, ref.demographicNumber())) {
                throw new SecurityException("missing required patient record access");
            }

            Demographic demographic = demographicManager.getDemographic(loggedInInfo, ref.demographicNumber());
            List<BcPrivateBillingLineItem> rawItems =
                    statementRepository.findUnpaidLineItems(ref.demographicNumber(), ref.recipientId(), providerId);

            List<BcPrivateBillingLineItem> enrichedItems = new ArrayList<>(rawItems.size());
            for (BcPrivateBillingLineItem item : rawItems) {
                String practitionerName = resolveProviderDisplayName(item.providerNo(), providerNameCache);
                enrichedItems.add(new BcPrivateBillingLineItem(
                        item.billingNo(),
                        item.billingmasterNo(),
                        item.billingDate(),
                        item.providerNo(),
                        practitionerName,
                        item.gstNo(),
                        item.serviceCode(),
                        item.description(),
                        item.gstAmount(),
                        item.amount(),
                        item.received(),
                        item.adjustments()));
            }

            BcPrivateBillingRecipient recipient =
                    resolveRecipient(ref.recipientId(), ref.demographicNumber(), demographic);
            Map<Payee, List<BcPrivateBillingLineItem>> itemsByPayee = billToClinic
                    ? Map.of(new Payee("", true), enrichedItems)
                    : groupByPayee(enrichedItems, printingProviderNo, payeeCache);
            itemsByPayee.forEach((payee, items) -> previews.add(new BcPrivateBillingPreview(
                    ref.demographicNumber(),
                    formatPatientName(demographic),
                    demographic != null ? nonNull(demographic.getAddress()) : "",
                    demographic != null ? nonNull(demographic.getCity()) : "",
                    demographic != null ? nonNull(ISO36612.forAddress(demographic.getProvince())) : "",
                    demographic != null ? nonNull(demographic.getPostal()) : "",
                    demographic != null ? nonNull(demographic.getFormattedDob()) : "",
                    recipient,
                    clinicBlock,
                    payee.info(),
                    payee.clinicShown(),
                    items,
                    BcPrivateBillingTotals.fromLineItems(items))));
        }

        request.setAttribute("date", LocalDate.now().format(DATE_FORMATTER));
        request.setAttribute("billToClinic", billToClinic);
        request.setAttribute("providerId", providerId);
        request.setAttribute("billIds", OBJECT_MAPPER.writeValueAsString(billRefs));
        request.setAttribute("patientBills", List.copyOf(previews));
        return RESULT_PREVIEW;
    }

    /**
     * Factory hook for constructing {@link ClinicData}, overridable in unit tests.
     *
     * @return a new {@link ClinicData} instance
     */
    protected ClinicData createClinicData() {
        return new ClinicData();
    }

    /** What a statement prints under "Please Make Cheque Payable To". */
    private record Payee(String info, boolean clinicShown) {
    }

    /**
     * Splits a patient's items by the payee of the provider who billed them, in the order of the items, so that no
     * statement asks for money that is owed to somebody else. Providers with the same payee share a statement. An item
     * without a provider goes with the first that has one. Without any, the payee is that of the user who prints.
     */
    private Map<Payee, List<BcPrivateBillingLineItem>> groupByPayee(List<BcPrivateBillingLineItem> items,
            String printingProviderNo, Map<String, Payee> payeeCache) {
        String fallbackProviderNo = items.stream()
                .map(BcPrivateBillingLineItem::providerNo)
                .filter(providerNo -> providerNo != null && !providerNo.isBlank())
                .findFirst()
                .orElse(printingProviderNo);
        Map<Payee, List<BcPrivateBillingLineItem>> itemsByPayee = new LinkedHashMap<>();
        for (BcPrivateBillingLineItem item : items) {
            String providerNo = item.providerNo() == null || item.providerNo().isBlank()
                    ? fallbackProviderNo : item.providerNo();
            itemsByPayee.computeIfAbsent(payeeCache.computeIfAbsent(providerNo, this::resolvePayee),
                    payee -> new ArrayList<>()).add(item);
        }
        return itemsByPayee.isEmpty() ? Map.of(resolvePayee(fallbackProviderNo), items) : itemsByPayee;
    }

    private Payee resolvePayee(String providerNo) {
        BillingPreference preference = providerNo != null && !providerNo.isBlank()
                ? billingPreferencesDao.getUserBillingPreference(providerNo)
                : null;
        return new Payee(payeeAndClinicResolver.resolvePayeeInfo(preference, providerNo, true),
                payeeAndClinicResolver.shouldDisplayClinicInfo(providerNo));
    }

    private void requireBillingReadPrivilege(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
    }

    private boolean requireBcProvince(HttpServletResponse response) throws IOException {
        String region = CarlosProperties.getInstance().getProperty("billregion", "").trim();
        if ("BC".equals(region.toUpperCase(Locale.ROOT))) {
            return true;
        }
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
        return false;
    }

    static List<BcPrivateBillingBillRef> parseBillRefs(String rawJson) {
        if (rawJson == null || rawJson.isBlank()) {
            return null;
        }
        try {
            JsonNode root = OBJECT_MAPPER.readTree(rawJson);
            if (root == null || !root.isArray() || root.isEmpty()) {
                return null;
            }
            List<BcPrivateBillingBillRef> refs = new ArrayList<>(root.size());
            for (JsonNode entry : root) {
                if (entry == null || !entry.isObject()) {
                    return null;
                }
                JsonNode demoNode = entry.get("demographicNumber");
                Integer demoNo = parsePositiveIntNode(demoNode);
                if (demoNo == null) {
                    return null;
                }

                JsonNode recipientNode = entry.get("recipientId");
                String recipientId = "";
                if (recipientNode != null && !recipientNode.isNull()) {
                    if (recipientNode.isIntegralNumber()) {
                        long idVal = recipientNode.asLong();
                        if (idVal < 0 || idVal > Integer.MAX_VALUE) {
                            return null;
                        }
                        recipientId = String.valueOf(idVal);
                    } else if (recipientNode.isTextual()) {
                        String text = recipientNode.asText().trim();
                        if (!text.isEmpty()) {
                            Integer parsed = parsePositiveIntString(text);
                            if (parsed == null) {
                                return null;
                            }
                            recipientId = String.valueOf(parsed);
                        }
                    } else {
                        return null;
                    }
                }
                refs.add(new BcPrivateBillingBillRef(demoNo, recipientId));
            }
            return List.copyOf(refs);
        } catch (IOException ex) {
            return null;
        }
    }

    private static Integer parsePositiveIntNode(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isIntegralNumber()) {
            long val = node.asLong();
            return (val > 0 && val <= Integer.MAX_VALUE) ? (int) val : null;
        }
        if (node.isTextual()) {
            return parsePositiveIntString(node.asText().trim());
        }
        return null;
    }

    private static Integer parsePositiveIntString(String text) {
        if (text == null || text.isEmpty() || text.length() > 10) {
            return null;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return null;
            }
        }
        try {
            long value = Long.parseLong(text);
            return (value > 0 && value <= Integer.MAX_VALUE) ? (int) value : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private BcPrivateBillingRecipient resolveRecipient(
            String recipientId, int demographicNumber, Demographic demographic) {
        if (recipientId != null && !recipientId.isBlank()) {
            Optional<BcPrivateBillingRecipient> found =
                    statementRepository.findRecipientById(Integer.parseInt(recipientId), demographicNumber);
            if (found.isPresent()) {
                return found.get();
            }
        }
        return new BcPrivateBillingRecipient(
                "",
                formatPatientName(demographic),
                demographic != null ? nonNull(demographic.getAddress()) : "",
                demographic != null ? nonNull(demographic.getCity()) : "",
                demographic != null ? nonNull(ISO36612.forAddress(demographic.getProvince())) : "",
                demographic != null ? nonNull(demographic.getPostal()) : "");
    }

    private Map<String, String> indexProviderNames(List<Provider> providers) {
        Map<String, String> names = new HashMap<>();
        for (Provider provider : providers) {
            if (provider != null && provider.getProviderNo() != null) {
                names.put(provider.getProviderNo(), formatProviderName(provider));
            }
        }
        return names;
    }

    private String resolveProviderDisplayName(String providerNo, Map<String, String> cache) {
        if (providerNo == null || providerNo.isBlank()) {
            return "";
        }
        return cache.computeIfAbsent(providerNo, key -> {
            Provider provider = providerDao.getProvider(key);
            return provider != null ? formatProviderName(provider) : key;
        });
    }

    private static String formatProviderName(Provider provider) {
        String full = provider.getFullName();
        if (full != null && !full.isBlank()) {
            return full;
        }
        String first = nonNull(provider.getFirstName()).trim();
        String last = nonNull(provider.getLastName()).trim();
        return (first + " " + last).trim();
    }

    private static String formatPatientName(Demographic demographic) {
        if (demographic == null) {
            return "";
        }
        String first = nonNull(demographic.getFirstName()).trim();
        String last = nonNull(demographic.getLastName()).trim();
        return (first + " " + last).trim();
    }

    private static String nonNull(String value) {
        return value != null ? value : "";
    }
}
