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
 */
package io.github.carlos_emr.carlos.commn.web;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.service.SitePersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneFormFailures;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Administration ▸ Satellite-sites Admin (issue #4700): adding, opening and saving a site.
 *
 * <p>Isolated because two tests set {@code multioffice.formalize.provider.id} on the shared
 * {@link CarlosProperties} singleton.</p>
 */
@Isolated
@Tag("unit")
@Tag("web")
@DisplayName("SitesManageController")
class SitesManageControllerUnitTest extends CarlosUnitTestBase {

    private static final String FORMALIZE = "multioffice.formalize.provider.id";
    private static final String SAVE = "/admin/ManageSitesSave";
    private static final String DETAILS = "/WEB-INF/jsp/admin/sitesAdminDetail.jsp";
    private static final String LIST = "/carlos/admin/ManageSites";

    private SiteDao siteDao;
    private SecurityInfoManager security;
    private PageServletFixture pages;
    private MockHttpServletRequest request;
    private Object formalizeBefore;

    @BeforeEach
    void prepare() {
        siteDao = createAndRegisterMock(SiteDao.class);
        registerMock(SitePersister.class, new SitePersister(siteDao,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                org.mockito.Mockito.mock(org.springframework.transaction.PlatformTransactionManager.class)));
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_admin"), eq("w"), any())).thenReturn(true);
        // Hashtable read: getProperty(String) would log a missing-key warning.
        formalizeBefore = CarlosProperties.getInstance().get(FORMALIZE);
        CarlosProperties.getInstance().setProperty(FORMALIZE, "false");
        pages = PageServletFixture.withRegisteredMocks(SitesManageController.class, PhoneFormFailures.class);
    }

    @AfterEach
    void release() {
        pages.close();
        if (formalizeBefore == null) {
            CarlosProperties.getInstance().remove(FORMALIZE);
        } else {
            CarlosProperties.getInstance().put(FORMALIZE, formalizeBefore);
        }
    }

    private MockHttpServletResponse send(String verb, String address, Map<String, String> values) throws Exception {
        request = pages.signedIn(verb, address);
        values.forEach(request::setParameter);
        return pages.send(request);
    }

    private Site shown() {
        return (Site) request.getAttribute("site");
    }

    private Site saved() {
        ArgumentCaptor<Site> saved = ArgumentCaptor.forClass(Site.class);
        verify(siteDao).save(saved.capture());
        return saved.getValue();
    }

    private static Site stored() {
        Site stored = new Site();
        stored.setSiteId(7);
        stored.setName("FAKE North");
        stored.setShortName("FNORTH");
        stored.setBgColor("#C0FFEE");
        stored.setPhone("555-0100");
        stored.setStatus((byte) 1);
        stored.setProvince("BC");
        stored.setSiteLogoId(12);
        stored.setSiteUrl("https://fake-site.example");
        stored.setAddress("10 FAKE North Street");
        stored.setCity("Faketown");
        stored.setProviderIdFrom(700);
        stored.setProviderIdTo(799);
        return stored;
    }

    @Test
    @DisplayName("should list the sites")
    void shouldListSites_forTheSection() throws Exception {
        List<Site> sites = List.of(stored());
        when(siteDao.getAllSites()).thenReturn(sites);

        assertThat(send("GET", "/admin/ManageSites", Map.of()).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/admin/sitesAdmin.jsp");

        assertThat(request.getAttribute("sites")).isEqualTo(sites);
        assertThat(request.getAttribute("formalizeProviderId")).isEqualTo(false);
    }

    @Test
    @DisplayName("should store a new site as it was typed, and open the list again")
    void shouldStoreNewSite_whenRequiredFieldsPosted() throws Exception {
        MockHttpServletResponse response = send("POST", SAVE, Map.of("siteId", "", "name", "FAKE East", "shortName", "FEAST",
                "bgColor", "#ABCDEF", "status", "1", "phone", "604-555-0199", "address", "1 FAKE East Street",
                "city", "Eastville", "province", "ON", "postal", "A1A 1A1"));

        assertThat(response.getRedirectedUrl()).isEqualTo(LIST);
        assertThat(saved()).returns(null, Site::getSiteId).returns("FAKE East", Site::getName)
                .returns("FEAST", Site::getShortName).returns("#ABCDEF", Site::getBgColor).returns((byte) 1, Site::getStatus)
                .returns("604-555-0199", Site::getPhone).returns("1 FAKE East Street", Site::getAddress)
                .returns("Eastville", Site::getCity).returns("ON", Site::getProvince).returns("A1A 1A1", Site::getPostal);
    }

    @ParameterizedTest
    @CsvSource({"false,,", "true,700,799"})
    @DisplayName("should not store a value that the form for a new site does not carry")
    void shouldDropOtherFields_whenCreatingSite(String isRangeOnForm, Integer from, Integer to) throws Exception {
        CarlosProperties.getInstance().setProperty(FORMALIZE, isRangeOnForm);

        send("POST", SAVE, Map.of("siteId", "", "name", "FAKE East", "shortName", "FEAST", "bgColor", "#ABCDEF",
                "siteLogoId", "12", "siteUrl", "https://fake-site.example", "providerIdFrom", "700",
                "providerIdTo", "799"));

        assertThat(saved()).returns(null, Site::getSiteLogoId).returns("", Site::getSiteUrl)
                .returns(from, Site::getProviderIdFrom).returns(to, Site::getProviderIdTo);
    }

    @Test
    @DisplayName("should return to the form naming each missing field with what was typed, and store nothing")
    void shouldReturnToForm_whenRequiredFieldsMissing() throws Exception {
        MockHttpServletResponse response = send("POST", SAVE, Map.of("siteId", "7", "name", " ", "shortName", "",
                "phone", "604-555-0199", "address", "1 FAKE Street"));

        assertThat(response.getForwardedUrl()).isEqualTo(DETAILS);
        assertThat(request.getAttribute("missingFields")).isEqualTo(List.of("admin.sitesAdminDetail.label.siteName",
                "admin.sitesAdminDetail.label.shortName", "admin.sitesAdminDetail.label.themeColor"));
        assertThat(shown()).returns(7, Site::getSiteId).returns("604-555-0199", Site::getPhone)
                .returns("1 FAKE Street", Site::getAddress);
        verify(siteDao, never()).save(any());
    }

    @Test
    @DisplayName("should return to an empty form when a save posts no site fields")
    void shouldReturnToForm_whenNoSiteFieldsPosted() throws Exception {
        assertThat(send("POST", SAVE, Map.of()).getForwardedUrl()).isEqualTo(DETAILS);

        assertThat(shown()).isNotNull();
        assertThat((List<?>) request.getAttribute("missingFields")).hasSize(3);
        verify(siteDao, never()).save(any());
    }

    @Test
    @DisplayName("should return to the form when a required field contains only Unicode whitespace")
    void shouldReturnToForm_whenSiteNameIsUnicodeWhitespace() throws Exception {
        MockHttpServletResponse response = send("POST", SAVE, Map.of("name", "\u3000", "shortName", "FNORTH",
                "bgColor", "#C0FFEE"));

        assertThat(response.getForwardedUrl()).isEqualTo(DETAILS);
        assertThat(request.getAttribute("missingFields")).isEqualTo(List.of("admin.sitesAdminDetail.label.siteName"));
        verify(siteDao, never()).save(any());
    }

    @Test
    @DisplayName("should answer 400 and store nothing when provider id range start is unreadable")
    void shouldRefuseSave_whenProviderIdFromIsUnreadable() throws Exception {
        MockHttpServletResponse response = send("POST", SAVE, Map.of("name", "FAKE North", "shortName", "FNORTH",
                "bgColor", "#C0FFEE", "providerIdFrom", "abc"));

        assertThat(response.getStatus()).isEqualTo(400);
        verify(siteDao, never()).save(any());
    }

    @Test
    @DisplayName("should update the stored site and keep fields the form does not carry")
    void shouldKeepStoredFields_whenUpdatingSite() throws Exception {
        Site stored = stored();
        when(siteDao.findForUpdate(7)).thenReturn(stored);

        MockHttpServletResponse response = send("POST", SAVE, Map.of("siteId", "7", "name", "FAKE North renamed",
                "shortName", "FNORTH", "bgColor", "#C0FFEE", "phone", "604-555-0199"));

        assertThat(response.getRedirectedUrl()).isEqualTo(LIST);
        assertThat(saved()).returns(7, Site::getSiteId).returns("FAKE North renamed", Site::getName)
                .returns("604-555-0199", Site::getPhone).returns(12, Site::getSiteLogoId)
                .returns("https://fake-site.example", Site::getSiteUrl).returns(700, Site::getProviderIdFrom)
                .returns(799, Site::getProviderIdTo);
        // SiteDao.save finds the new name by comparing the two.
        assertThat(stored.getName()).isEqualTo("FAKE North");
    }

    @Test
    @DisplayName("should store the typed address and city of a site that exists")
    void shouldStoreTheTypedAddress_whenUpdatingSite() throws Exception {
        when(siteDao.findForUpdate(7)).thenReturn(stored());

        send("POST", SAVE, Map.of("siteId", "7", "name", "FAKE North", "shortName", "FNORTH", "bgColor", "#C0FFEE",
                "address", "20 FAKE South Street", "city", "Newville"));

        assertThat(saved()).returns("20 FAKE South Street", Site::getAddress).returns("Newville", Site::getCity);
    }

    @Test
    @DisplayName("should take the provider-id range from the form while provider-id formalizing shows it")
    void shouldTakePostedRange_whenFormalizingShowsIt() throws Exception {
        CarlosProperties.getInstance().setProperty(FORMALIZE, "true");
        when(siteDao.findForUpdate(7)).thenReturn(stored());

        send("POST", SAVE, Map.of("siteId", "7", "name", "FAKE North", "shortName", "FNORTH", "bgColor", "#C0FFEE",
                "providerIdFrom", "800", "providerIdTo", "899"));

        assertThat(saved()).returns(800, Site::getProviderIdFrom).returns(899, Site::getProviderIdTo)
                .returns(12, Site::getSiteLogoId);
    }

    @Test
    @DisplayName("should store nothing and name the box when a number cannot be read")
    void shouldStoreNothing_whenPhoneIsNoNumber() throws Exception {
        when(siteDao.findForUpdate(7)).thenReturn(stored());

        MockHttpServletResponse response = send("POST", SAVE, Map.of("siteId", "7", "name", "FAKE North",
                "shortName", "FNORTH", "bgColor", "#C0FFEE", "phone", "604-555-0100 (mom)"));

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/phoneFormError.jsp");
        assertThat(request.getAttribute("phoneFormErrors").toString()).contains("phone");
        verify(siteDao, never()).save(any());
    }

    @Test
    @DisplayName("should answer 404 and store nothing when the posted site id is unknown")
    void shouldRefuseSave_whenSiteIdUnknown() throws Exception {
        MockHttpServletResponse response = send("POST", SAVE, Map.of("siteId", "99", "name", "FAKE West",
                "shortName", "FWEST", "bgColor", "#123456"));

        assertThat(response.getStatus()).isEqualTo(404);
        verify(siteDao, never()).save(any());
    }

    @Test
    @DisplayName("should open the site in the form with its stored values")
    void shouldOpenStoredSite_whenEditRequested() throws Exception {
        Site stored = stored();
        when(siteDao.getById(7)).thenReturn(stored);

        assertThat(send("GET", "/admin/ManageSitesEdit", Map.of("siteId", "7")).getForwardedUrl()).isEqualTo(DETAILS);

        assertThat(shown()).isSameAs(stored);
        verify(siteDao, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc", "7 OR 1=1"})
    @DisplayName("should answer 400 when the site id to open is not a number")
    void shouldRefuseOpen_whenSiteIdInvalid(String siteId) throws Exception {
        assertThat(send("GET", "/admin/ManageSitesEdit", Map.of("siteId", siteId)).getStatus()).isEqualTo(400);

        verifyNoInteractions(siteDao);
    }

    @Test
    @DisplayName("should answer 404 when the site to open does not exist")
    void shouldRefuseOpen_whenSiteUnknown() throws Exception {
        assertThat(send("GET", "/admin/ManageSitesEdit", Map.of("siteId", "99")).getStatus()).isEqualTo(404);

        assertThat(shown()).isNull();
    }

    @Test
    @DisplayName("should open an empty form for Add New Site")
    void shouldOpenEmptyForm_whenAddRequested() throws Exception {
        assertThat(send("GET", "/admin/ManageSitesNew", Map.of()).getForwardedUrl()).isEqualTo(DETAILS);

        assertThat(shown().getSiteId()).isNull();
        assertThat(request.getAttribute("formalizeProviderId")).isEqualTo(false);
        verifyNoInteractions(siteDao);
    }

    @ParameterizedTest
    @CsvSource({"GET,/admin/ManageSites", "GET,/admin/ManageSitesNew", "GET,/admin/ManageSitesEdit", "POST," + SAVE})
    @DisplayName("should refuse every operation without administration write rights")
    void shouldRefuse_whenAdminWriteMissing(String verb, String address) throws Exception {
        when(security.hasPrivilege(any(), eq("_admin"), eq("w"), any())).thenReturn(false);

        assertThat(send(verb, address, Map.of("siteId", "7")).getStatus()).isEqualTo(403);

        verifyNoInteractions(siteDao);
    }
}
