/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.providers;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.ServletRequest;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.apache.commons.lang3.StringUtils;

/**
 * The names of the providers a page shows as recorded: a patient's doctor, an appointment's provider.
 *
 * <p>Such a provider may have left the clinic, or joined it after the user logged in. The session's
 * {@code providerBean}, which the schedule fills once with the active providers, holds neither, so a
 * page that read names from it showed the patient as having no doctor. This class reads the provider
 * record and marks an inactive provider in the words of the Master Record's edit form.</p>
 *
 * <p>Create one for each page: it asks for each provider once, and is not thread-safe.</p>
 *
 * @since 2026-12-24
 */
public final class ProviderNameResolver {
    /** The {@code provider.status} value of a provider who works in the clinic. */
    private static final String ACTIVE_STATUS = "1";

    private final Function<String, Provider> providerByNo;
    private final String inactiveMark;
    private final Map<String, Optional<Provider>> providers = new HashMap<>();

    ProviderNameResolver(Function<String, Provider> providerByNo, String inactiveWord) {
        this.providerByNo = providerByNo;
        this.inactiveMark = " (" + inactiveWord + ")";
    }

    /** @return the resolver for one page, with its mark in the language of the page */
    public static ProviderNameResolver forPage(ServletRequest request) {
        return new ProviderNameResolver(SpringUtils.getBean(ProviderDao.class)::getProvider,
                LocaleUtils.getMessage(request, "admin.provider.formStatusInactive"));
    }

    /**
     * @param providerNo a stored provider number
     * @return "last name, first name"; the number itself when no provider record holds it, as an import
     *         can leave behind; empty when no provider is recorded
     */
    public String name(String providerNo) {
        if (StringUtils.isBlank(providerNo)) return "";
        return find(providerNo).map(Provider::getFormattedName).orElse(providerNo);
    }

    /** @return " (Inactive)" in the user's language for a provider who is not active, otherwise empty */
    public String inactiveMark(String providerNo) {
        return find(providerNo).isPresent() && !isActive(providerNo) ? inactiveMark : "";
    }

    /** @return the name, followed by the mark of an inactive provider */
    public String label(String providerNo) {
        return name(providerNo) + inactiveMark(providerNo);
    }

    /** @return whether the number is that of a provider who works in the clinic */
    public boolean isActive(String providerNo) {
        return find(providerNo).filter(provider -> ACTIVE_STATUS.equals(provider.getStatus())).isPresent();
    }

    private Optional<Provider> find(String providerNo) {
        if (StringUtils.isBlank(providerNo)) return Optional.empty();
        return providers.computeIfAbsent(providerNo, number -> Optional.ofNullable(providerByNo.apply(number)));
    }
}
