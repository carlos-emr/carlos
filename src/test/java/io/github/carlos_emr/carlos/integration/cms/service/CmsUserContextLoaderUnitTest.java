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
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsRealIdentity;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.support.CmsIdentifierSystems;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Who the user is for {@code OH.userLogin}: the identifier rule, the location rule and the language.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("cms")
class CmsUserContextLoaderUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-08T15:00:00Z");

    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final SiteDao siteDao = mock(SiteDao.class);
    private final ClinicDAO clinicDao = mock(ClinicDAO.class);

    private CmsUserContextLoader loader(boolean multisites) {
        return new CmsUserContextLoader(providerDao, siteDao, clinicDao, new CmsRealIdentityParser(),
                () -> multisites);
    }

    private static OneIdLaunchContext context(List<String> rid) {
        return new OneIdLaunchContext(7L, "1234567890123", "FAKE Clinic",
                new OneIdLaunchParameters(Map.of(), null, rid), NOW.plusSeconds(600), NOW.plusSeconds(600));
    }

    private void provider(String type, String number) {
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("FAKE-Jo");
        provider.setLastName("FAKE-Doc");
        provider.setPractitionerNoType(type);
        provider.setPractitionerNo(number);
        when(providerDao.getProvider("999998")).thenReturn(provider);
    }

    private static Site site(int id, String address, String city, String postal) {
        Site site = new Site();
        site.setSiteId(id);
        site.setName("FAKE Site " + id);
        site.setAddress(address);
        site.setCity(city);
        site.setPostal(postal);
        site.setProvince("ON");
        return site;
    }

    private static Clinic clinic(String address, String city, String postal) {
        Clinic clinic = new Clinic();
        clinic.setClinicAddress(address);
        clinic.setClinicCity(city);
        clinic.setClinicPostal(postal);
        return clinic;
    }

    @Test
    @DisplayName("should use the token's licence and the grant's organisation")
    void shouldUseTokenLicence_whenRidNamesOne() {
        provider("CPSO", "99999");

        CmsUserContext user = loader(false).load("999998", context(List.of("CPSO:12345:Unverified")), Locale.ENGLISH);

        assertThat(user.organizationUpi()).isEqualTo("1234567890123");
        assertThat(user.organizationName()).isEqualTo("FAKE Clinic");
        assertThat(user.practitionerGivenNames()).containsExactly("FAKE-Jo");
        assertThat(user.practitionerFamilyName()).isEqualTo("FAKE-Doc");
        assertThat(user.practitionerIdentity().value()).isEqualTo("12345");
        assertThat(user.missingItems()).isEmpty();
        assertThat(user.location()).isNull();
        assertThat(user.appLanguage()).isEqualTo("en");
        verifyNoInteractions(siteDao, clinicDao);
    }

    @Test
    @DisplayName("should send no identifier for URP whatever the provider record holds")
    void shouldSendNoIdentifier_forNotRegulatedUser() {
        provider("CPSO", "99999");
        CmsUserContext user = loader(false).load("999998", context(List.of("URP")), Locale.ENGLISH);
        assertThat(user.practitionerIdentity().kind()).isEqualTo(CmsRealIdentity.Kind.NOT_REGULATED);
        assertThat(user.practitionerIdentity().hasIdentifier()).isFalse();
    }

    @Test
    @DisplayName("should send no identifier for a rid it cannot read")
    void shouldSendNoIdentifier_forUnrecognisedRid() {
        provider("CPSO", "99999");
        CmsUserContext user = loader(false).load("999998", context(List.of("XYZ:1")), Locale.ENGLISH);
        assertThat(user.practitionerIdentity().hasIdentifier()).isFalse();
    }

    @Test
    @DisplayName("should fall back to the provider record's licence when the token has no rid")
    void shouldUseProviderRecord_whenRidAbsent() {
        provider("CNORN", " 77777 ");
        CmsRealIdentity identity = loader(false).load("999998", context(List.of()), Locale.ENGLISH)
                .practitionerIdentity();
        assertThat(identity.kind()).isEqualTo(CmsRealIdentity.Kind.LICENCE);
        assertThat(identity.system()).isEqualTo(CmsIdentifierSystems.NURSE);
        assertThat(identity.value()).isEqualTo("77777");

        provider("BCMSP", "77777");
        assertThat(loader(false).load("999998", context(List.of()), Locale.ENGLISH).practitionerIdentity()
                .hasIdentifier()).isFalse();
        provider("CPSO", null);
        assertThat(loader(false).load("999998", context(List.of()), Locale.ENGLISH).practitionerIdentity()
                .hasIdentifier()).isFalse();
    }

    @Test
    @DisplayName("should report the names as missing when there is no provider record")
    void shouldReportMissingNames_withoutProviderRecord() {
        CmsUserContext user = loader(false).load("999998", context(List.of()), Locale.ENGLISH);
        assertThat(user.missingItems()).containsExactly(CmsUserContext.Item.PRACTITIONER_GIVEN_NAME,
                CmsUserContext.Item.PRACTITIONER_FAMILY_NAME);
    }

    @Test
    @DisplayName("should send the one site whose address differs from the clinic's")
    void shouldSendLocation_forOneSiteAtAnotherAddress() {
        provider("CPSO", "1");
        when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(site(3, "1 North Rd", "Faketown",
                "A1A 1A1")));
        when(clinicDao.getClinic()).thenReturn(clinic("9 Main St", "Faketown", "B2B 2B2"));

        CmsUserContext.Location location = loader(true).load("999998", context(List.of()), Locale.ENGLISH).location();

        assertThat(location).isNotNull();
        assertThat(location.siteKey()).isEqualTo("3");
        assertThat(location.name()).isEqualTo("FAKE Site 3");
        assertThat(location.line()).isEqualTo("1 North Rd");
    }

    @Test
    @DisplayName("should leave out the location at the clinic's address, with several sites, or without multisite")
    void shouldOmitLocation_whenRuleNotMet() {
        provider("CPSO", "1");
        when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(site(3, "9 MAIN ST.", "faketown",
                "b2b2b2")));
        when(clinicDao.getClinic()).thenReturn(clinic("9 Main St", "Faketown", "B2B 2B2"));
        assertThat(loader(true).load("999998", context(List.of()), Locale.ENGLISH).location()).isNull();

        when(siteDao.getActiveSitesByProviderNo("999998")).thenReturn(List.of(site(3, "1 North Rd", "X", "Y"),
                site(4, "2 South Rd", "X", "Y")));
        assertThat(loader(true).load("999998", context(List.of()), Locale.ENGLISH).location()).isNull();

        assertThat(loader(false).load("999998", context(List.of()), Locale.ENGLISH).location()).isNull();
    }

    @Test
    @DisplayName("should send French only for a French CARLOS language")
    void shouldChooseLanguage_fromLocale() {
        assertThat(CmsUserContextLoader.language(Locale.CANADA_FRENCH)).isEqualTo("fr");
        assertThat(CmsUserContextLoader.language(Locale.FRENCH)).isEqualTo("fr");
        assertThat(CmsUserContextLoader.language(Locale.of("es"))).isEqualTo("en");
        assertThat(CmsUserContextLoader.language(null)).isEqualTo("en");
    }
}
