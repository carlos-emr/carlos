/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.List;

/**
 * Immutable page model for {@code WEB-INF/jsp/admin/providerPrivilege.jsp}.
 *
 * @param keyword         String active filter keyword
 * @param fullAdmin       boolean whether the actor may manage privileges
 * @param superAdmin      boolean whether the actor is an unrestricted super-admin
 * @param rights          List&lt;RightOption&gt; configured privilege bits
 * @param roleNames       List&lt;String&gt; assignable role names for the add form
 * @param providers       List&lt;ProviderOption&gt; administrable providers for the add form
 * @param entries         List&lt;PrivilegeEntry&gt; matching privilege rows
 * @param securityObjects List&lt;SecurityObjectOption&gt; selectable security objects for the add form
 * @param priorities      List&lt;String&gt; selectable priority values from 10 down to 0
 * @since 2027-01-01
 */
public record ProviderPrivilegeViewModel(
        String keyword,
        boolean fullAdmin,
        boolean superAdmin,
        List<RightOption> rights,
        List<String> roleNames,
        List<ProviderOption> providers,
        List<PrivilegeEntry> entries,
        List<SecurityObjectOption> securityObjects,
        List<String> priorities) {

    /** Defensively copies all list components. */
    public ProviderPrivilegeViewModel {
        keyword = keyword == null ? "" : keyword;
        rights = rights == null ? List.of() : List.copyOf(rights);
        roleNames = roleNames == null ? List.of() : List.copyOf(roleNames);
        providers = providers == null ? List.of() : List.copyOf(providers);
        entries = entries == null ? List.of() : List.copyOf(entries);
        securityObjects = securityObjects == null ? List.of() : List.copyOf(securityObjects);
        priorities = priorities == null ? List.of() : List.copyOf(priorities);
    }

    /**
     * One privilege bit option.
     *
     * @param code          String single-letter or short privilege code
     * @param displayDesc   String abbreviated description for the existing-rows table
     * @param rawDesc       String full description for the add-privileges form
     * @param startsNewLine boolean whether a line break precedes this option
     */
    public record RightOption(String code, String displayDesc, String rawDesc, boolean startsNewLine) {
    }

    /**
     * One administrable provider option.
     *
     * @param providerNo  String provider identifier
     * @param displayName String formatted provider name
     */
    public record ProviderOption(String providerNo, String displayName) {
    }

    /**
     * One row in the role/privilege list.
     *
     * @param roleUserGroup   String raw role or provider identifier
     * @param roleDisplayName String provider display name when applicable, otherwise role name
     * @param objectName      String security object identifier
     * @param privilege       String granted privilege letters
     * @param priority        String priority value
     * @param editable        boolean whether the actor may update or delete this row
     */
    public record PrivilegeEntry(
            String roleUserGroup,
            String roleDisplayName,
            String objectName,
            String privilege,
            String priority,
            boolean editable) {
    }

    /**
     * One security object option in the add-privileges table.
     *
     * @param name             String security object identifier
     * @param queueDescription String formatted queue description suffix, or empty
     */
    public record SecurityObjectOption(String name, String queueDescription) {
    }
}
