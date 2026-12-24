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
package io.github.carlos_emr.carlos.integration.cms.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsRealIdentity;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.support.CmsIdentifierSystems;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/**
 * Builds who the signed-in user is for {@code OH.userLogin} (CM02.01, CM02.02, DHDR10.01).
 *
 * <ul>
 *   <li><b>Organization</b>: the organisation of the ONE ID grant, always sent, even when the
 *   user has only one. The gateway accepts a grant only when its organisation is the one its
 *   token names, so this is the organisation CMS checks the event against.</li>
 *   <li><b>Practitioner</b>: the provider's given and family name, and the identifier the
 *   token's {@code rid} supports. A licence or UPI in {@code rid} is used as it stands;
 *   {@code URP} (not a regulated provider) and a {@code rid} this release cannot read give no
 *   identifier, because the viewlet refuses one that differs from the token's; with no
 *   {@code rid} at all, the provider record's licence type and number are used when both are
 *   present and the type is one the colleges' systems cover.</li>
 *   <li><b>Location</b>: only when the multisite feature is on, the user is assigned to exactly
 *   one active site, and that site's address differs from the clinic's. With several sites
 *   CARLOS cannot know where the user is.</li>
 *   <li><b>Language</b>: {@code fr} when the user's CARLOS language is French and {@code en}
 *   otherwise; the viewlets accept only those two (VF02.02).</li>
 * </ul>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
@Transactional(readOnly = true)
public class CmsUserContextLoader {

    private static final Pattern LICENCE_NUMBER = Pattern.compile("^[A-Za-z0-9-]{1,20}$");
    private static final Pattern NOT_ADDRESS_TEXT = Pattern.compile("[^a-z0-9]+");

    private final ProviderDao providerDao;
    private final SiteDao siteDao;
    private final ClinicDAO clinicDao;
    private final CmsRealIdentityParser realIdentityParser;
    private final BooleanSupplier multisitesEnabled;

    /**
     * @param providerDao        ProviderDao the provider records
     * @param siteDao            SiteDao the clinic's sites
     * @param clinicDao          ClinicDAO the clinic record
     * @param realIdentityParser CmsRealIdentityParser reads the token's {@code rid}
     */
    @Autowired
    public CmsUserContextLoader(ProviderDao providerDao, SiteDao siteDao, ClinicDAO clinicDao,
                                CmsRealIdentityParser realIdentityParser) {
        this(providerDao, siteDao, clinicDao, realIdentityParser, IsPropertiesOn::isMultisitesEnable);
    }

    CmsUserContextLoader(ProviderDao providerDao, SiteDao siteDao, ClinicDAO clinicDao,
                         CmsRealIdentityParser realIdentityParser, BooleanSupplier multisitesEnabled) {
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
        this.siteDao = Objects.requireNonNull(siteDao, "siteDao");
        this.clinicDao = Objects.requireNonNull(clinicDao, "clinicDao");
        this.realIdentityParser = Objects.requireNonNull(realIdentityParser, "realIdentityParser");
        this.multisitesEnabled = Objects.requireNonNull(multisitesEnabled, "multisitesEnabled");
    }

    /**
     * @param providerNo String the signed-in user
     * @param context    OneIdLaunchContext the grant the event will be sent under
     * @param locale     Locale the user's CARLOS language
     * @return CmsUserContext who the user is; {@link CmsUserContext#missingItems()} names what is
     *         missing
     */
    public CmsUserContext load(String providerNo, OneIdLaunchContext context, Locale locale) {
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(context, "context");
        Provider provider = providerDao.getProvider(providerNo);
        List<String> givenNames = new ArrayList<>();
        String familyName = null;
        if (provider != null) {
            if (provider.getFirstName() != null) {
                givenNames.add(provider.getFirstName());
            }
            familyName = provider.getLastName();
        }
        return new CmsUserContext(
                providerNo,
                context.uaoUpi(),
                context.uaoName(),
                givenNames,
                familyName,
                identity(context, provider),
                location(providerNo).orElse(null),
                language(locale));
    }

    /**
     * @param locale Locale the user's CARLOS language, or {@code null}
     * @return String {@code fr} for French, otherwise {@code en}
     */
    public static String language(Locale locale) {
        return locale != null && CmsUserContext.FRENCH.equals(locale.getLanguage())
                ? CmsUserContext.FRENCH : CmsUserContext.ENGLISH;
    }

    private CmsRealIdentity identity(OneIdLaunchContext context, Provider provider) {
        CmsRealIdentity fromToken = realIdentityParser.parse(context.parameters().rid());
        if (fromToken.kind() != CmsRealIdentity.Kind.ABSENT) {
            return fromToken.hasIdentifier() ? fromToken : CmsRealIdentity.without(fromToken.kind());
        }
        if (provider == null) {
            return fromToken;
        }
        Optional<String> system = CmsIdentifierSystems.forProviderRecordType(provider.getPractitionerNoType());
        String number = provider.getPractitionerNo() == null ? null : provider.getPractitionerNo().trim();
        if (system.isPresent() && number != null && LICENCE_NUMBER.matcher(number).matches()) {
            return new CmsRealIdentity(CmsRealIdentity.Kind.LICENCE, system.get(), number);
        }
        return fromToken;
    }

    private Optional<CmsUserContext.Location> location(String providerNo) {
        if (!multisitesEnabled.getAsBoolean()) {
            return Optional.empty();
        }
        List<Site> sites = siteDao.getActiveSitesByProviderNo(providerNo);
        if (sites == null || sites.size() != 1) {
            return Optional.empty();
        }
        Site site = sites.get(0);
        if (site.getSiteId() == null || site.getName() == null || site.getName().isBlank()) {
            return Optional.empty();
        }
        Clinic clinic = clinicDao.getClinic();
        if (clinic != null && sameAddress(site, clinic)) {
            // Both specifications leave the Location out when it is the organisation's address.
            return Optional.empty();
        }
        return Optional.of(new CmsUserContext.Location(
                String.valueOf(site.getSiteId()),
                site.getName().trim(),
                site.getAddress(),
                site.getCity(),
                site.getProvince(),
                site.getPostal()));
    }

    /** Compares street, city and postal code, ignoring case, spaces and punctuation. */
    static boolean sameAddress(Site site, Clinic clinic) {
        return normalised(site.getAddress()).equals(normalised(clinic.getClinicAddress()))
                && normalised(site.getCity()).equals(normalised(clinic.getClinicCity()))
                && normalised(site.getPostal()).equals(normalised(clinic.getClinicPostal()));
    }

    private static String normalised(String text) {
        return text == null ? "" : NOT_ADDRESS_TEXT.matcher(text.toLowerCase(Locale.ROOT)).replaceAll("");
    }
}
