/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.service;

import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;

/**
 * The recipients of a report that CARLOS could not match to a provider, kept in
 * {@link HRMDocument#getUnmatchedProviders()}. The sending facility sends one copy for each recipient and CARLOS
 * stores the report once, so this is the only record of such a copy. While a name is there, the report keeps its
 * unclaimed route. OSCAR 19 put {@code |} before each name; CARLOS puts {@code ;} between them.
 */
public final class HrmUnmatchedProviders {

    private static final int COLUMN_LENGTH = 255;
    private static final String SEPARATOR = "; ";

    private HrmUnmatchedProviders() {
    }

    /**
     * Adds the recipient of a copy that no provider was found for.
     *
     * @param document HRMDocument the stored report, changed in place
     * @param copy     HRMReport the copy as it was received
     */
    public static void add(HRMDocument document, HRMReport copy) {
        String recipient = recipientOf(copy);
        if (recipient.isEmpty() || StringUtils.contains(document.getUnmatchedProviders(), recipient)) {
            return;
        }
        String known = StringUtils.trimToEmpty(document.getUnmatchedProviders());
        document.setUnmatchedProviders(
                StringUtils.left(known.isEmpty() ? recipient : known + SEPARATOR + recipient, COLUMN_LENGTH));
    }

    /**
     * Removes the recipient of a copy that has reached a provider after all.
     *
     * @param document HRMDocument the stored report, changed in place
     * @param copy     HRMReport the copy as it was received
     * @return boolean whether the recipient was there
     */
    static boolean remove(HRMDocument document, HRMReport copy) {
        List<String> known = names(document);
        String recipient = recipientOf(copy);
        if (!known.contains(recipient)) {
            return false;
        }
        String left = known.stream().filter(name -> !name.equals(recipient)).collect(Collectors.joining(SEPARATOR));
        document.setUnmatchedProviders(StringUtils.trimToNull(left)); // NOSONAR javabugs:S2259 - names(null) is empty, so a known recipient has a document
        return true;
    }

    /**
     * Lists the recipients that nobody has dealt with yet.
     *
     * @param document HRMDocument the stored report, may be {@code null}
     * @return List of recipients, each with the identifier and the name the sending facility gave
     */
    public static List<String> names(HRMDocument document) {
        String stored = document == null ? null : document.getUnmatchedProviders();
        return stored == null ? List.of() : Arrays.stream(stored.split("[|;]")).map(String::trim)
                .filter(name -> !name.isEmpty()).toList();
    }

    private static String recipientOf(HRMReport copy) {
        String id = StringUtils.trimToEmpty(copy.getDeliverToUserId());
        String name = StringUtils.trimToEmpty(copy.getRecipientDisplayName());
        if (id.isEmpty() || name.isEmpty()) {
            return id + name;
        }
        return id + " (" + name + ")";
    }
}
