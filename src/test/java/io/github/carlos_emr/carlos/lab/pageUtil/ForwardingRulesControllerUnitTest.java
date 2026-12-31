/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.IncomingLabRulesDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDaoImpl;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.springframework.test.util.ReflectionTestUtils;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.commn.model.Provider;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.params.provider.NullAndEmptySource;

import java.util.List;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
class ForwardingRulesControllerUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER = "999998";

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final LoggedInInfo info = mock(LoggedInInfo.class);
    private SecurityInfoManager security;
    private IncomingLabRulesDao dao;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(info.getLoggedInProviderNo()).thenReturn(PROVIDER);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        dao = createAndRegisterMock(IncomingLabRulesDao.class);
        when(security.hasPrivilege(info, "_lab", "w", null)).thenReturn(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"update", "clear", "remove", "unknown", ""})
    void shouldRefuseOperation_forGetAndHead(String operation) throws Exception {
        request.addParameter("providerNo", PROVIDER);
        request.addParameter("operation", operation);
        for (String verb : List.of("GET", "HEAD")) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            request.setMethod(verb);

            assertThat(newController(ForwardingRulesController.class).execute(request, response)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(dao);
    }

    @Test
    void shouldOpenRules_forTheSessionProvider() throws Exception {
        request.setMethod("GET");
        request.addParameter("providerNo", PROVIDER);

        assertThat(newController(ForwardingRulesController.class).execute(request, new MockHttpServletResponse())).isEqualTo(PageSupport.SUCCESS);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldSaveRecipientAndArchiveDirectFiling_forTheSessionProvider() throws Exception {
        request.setMethod("POST");
        request.addParameter("providerNo", PROVIDER);
        request.addParameter("operation", "update");
        request.addParameter("status", "N");
        request.addParameter("providerNums", "100");

        IncomingLabRules directFiling = new IncomingLabRules();
        when(dao.findCurrentByProviderNoAndFrwdProvider(PROVIDER, "0")).thenReturn(List.of(directFiling));
        IncomingLabRules activeRule = new IncomingLabRules();
        Provider recipient = new Provider();
        recipient.setProviderNo("100");
        when(dao.findRules(PROVIDER)).thenReturn(List.<Object[]>of(new Object[]{activeRule, recipient}));
        when(dao.findCurrentByProviderNo(PROVIDER)).thenReturn(List.of(activeRule));

        assertThat(newController(ForwardingRulesController.class).execute(request, new MockHttpServletResponse())).isEqualTo(PageSupport.SUCCESS);
        assertThat(directFiling.getArchive()).isEqualTo("1");
        assertThat(activeRule.getStatus()).isEqualTo("N");
        verify(dao).merge(directFiling);
        verify(dao).merge(activeRule);
        ArgumentCaptor<IncomingLabRules> saved = ArgumentCaptor.forClass(IncomingLabRules.class);
        verify(dao).persist(saved.capture());
        assertThat(saved.getValue().getProviderNo()).isEqualTo(PROVIDER);
        assertThat(saved.getValue().getFrwdProviderNo()).isEqualTo("100");
    }

    @Test
    void shouldArchiveRecipient_forTheSessionProvider() throws Exception {
        request.setMethod("POST");
        request.addParameter("providerNo", PROVIDER);
        request.addParameter("operation", "remove");
        request.addParameter("remProviderNum", "100");
        IncomingLabRules rule = new IncomingLabRules();
        when(dao.findByProviderNoAndFrwdProvider(PROVIDER, "100")).thenReturn(List.of(rule));

        assertThat(newController(ForwardingRulesController.class).execute(request, new MockHttpServletResponse())).isEqualTo(PageSupport.SUCCESS);
        assertThat(rule.getArchive()).isEqualTo("1");
        verify(dao).merge(rule);
    }

    @Test
    void shouldClearRules_forTheSessionProvider() throws Exception {
        clearRulesFor(PROVIDER);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"100", "999998 ", "0"})
    void shouldRefuseClear_whenProviderDoesNotExactlyMatchSession(String owner) {
        request.setMethod("POST");
        request.addParameter("operation", "clear");
        if (owner != null) {
            request.addParameter("providerNo", owner);
        }

        assertThatThrownBy(() -> newController(ForwardingRulesController.class).execute(request, new MockHttpServletResponse())).isInstanceOf(SecurityException.class);
        verifyNoInteractions(dao);
    }

    @Test
    void shouldRefuseView_forAnotherProvidersRules() {
        request.setMethod("GET");
        request.addParameter("providerNo", "100");

        assertThatThrownBy(() -> newController(ForwardingRulesController.class).execute(request, new MockHttpServletResponse())).isInstanceOf(SecurityException.class);
        verifyNoInteractions(dao);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.misc"})
    void shouldClearAnotherProvidersRules_whenAdminWriteIsGranted(String adminObject) throws Exception {
        when(security.hasPrivilege(info, adminObject, "w", null)).thenReturn(true);
        clearRulesFor("100");
    }

    @Test
    void shouldRefuseRules_withoutLabWrite() {
        when(security.hasPrivilege(info, "_lab", "w", null)).thenReturn(false);
        request.setMethod("GET");
        request.addParameter("providerNo", PROVIDER);

        assertThatThrownBy(() -> PageRequests.answer(newController(ForwardingRulesController.class), security, request, new MockHttpServletResponse())).isInstanceOf(SecurityException.class);
        verifyNoInteractions(dao);
    }

    private void clearRulesFor(String owner) throws Exception {
        request.setMethod("POST");
        request.addParameter("providerNo", owner);
        request.addParameter("operation", "clear");
        IncomingLabRules rule = new IncomingLabRules();
        when(dao.findByProviderNo(owner)).thenReturn(List.of(rule));

        assertThat(newController(ForwardingRulesController.class).execute(request, new MockHttpServletResponse())).isEqualTo(PageSupport.SUCCESS);
        assertThat(rule.getArchive()).isEqualTo("1");
        verify(dao).merge(rule);
    }

    @Test
    void shouldFileOnlyForTheOwner_whenTheLastRecipientIsRemovedTwice() throws Exception {
        request.setMethod("POST");
        request.addParameter("providerNo", PROVIDER);
        request.addParameter("operation", "remove");
        request.addParameter("remProviderNum", "100");
        var recipient = new IncomingLabRules();
        recipient.setStatus("F");
        recipient.setFrwdProviderNo("100");
        when(dao.findByProviderNoAndFrwdProvider(PROVIDER, "100")).thenReturn(List.of(recipient));
        when(dao.findCurrentByProviderNo(PROVIDER)).thenReturn(List.of(recipient)).thenReturn(List.of());
        var props = mock(CarlosProperties.class);
        when(props.getProperty("AUTO_FILE_LABS")).thenReturn("yes");
        var saved = ArgumentCaptor.forClass(IncomingLabRules.class);
        try (var configuration = mockStatic(CarlosProperties.class)) {
            configuration.when(CarlosProperties::getInstance).thenReturn(props);
            assertThat(newController(ForwardingRulesController.class).execute(request, new MockHttpServletResponse())).isEqualTo(PageSupport.SUCCESS);
            verify(dao).persist(saved.capture());
            when(dao.findCurrentByProviderNo(PROVIDER)).thenReturn(List.of(saved.getValue()));
            assertThat(newController(ForwardingRulesController.class).execute(request, new MockHttpServletResponse())).isEqualTo(PageSupport.SUCCESS);
            verify(dao).persist(org.mockito.ArgumentMatchers.any(IncomingLabRules.class));
        }
        assertThat(recipient.getArchive()).isEqualTo("1");
        assertThat(saved.getValue().getFrwdProviderNo()).isEqualTo("0");

        var routing = new ProviderInboxRoutingDaoImpl();
        var em = mock(EntityManager.class);
        ReflectionTestUtils.setField(routing, "entityManager", em);
        Query rules = mock(Query.class);
        Query existing = mock(Query.class);
        when(em.createQuery(org.mockito.ArgumentMatchers.startsWith("FROM IncomingLabRules"))).thenReturn(rules);
        when(em.createQuery(org.mockito.ArgumentMatchers.startsWith("select p from ProviderInboxItem"))).thenReturn(existing);
        when(rules.getResultList()).thenReturn(List.of(saved.getValue()));
        routing.addToProviderInboxStrict(PROVIDER, 17, "HL7");

        var item = ArgumentCaptor.forClass(ProviderInboxItem.class);
        verify(em).persist(item.capture());
        assertThat(item.getValue().getProviderNo()).isEqualTo(PROVIDER);
        assertThat(item.getValue().getStatus()).isEqualTo(ProviderInboxItem.FILE);
    }

    @Test
    void shouldPersistOnlyADirectFilingRule_whenUpdatingWithoutRecipients() throws Exception {
        request.setMethod("POST");
        request.addParameter("providerNo", PROVIDER);
        request.addParameter("operation", "update");
        request.addParameter("status", "F");

        assertThat(newController(ForwardingRulesController.class).execute(request, new MockHttpServletResponse())).isEqualTo(PageSupport.SUCCESS);
        var saved = ArgumentCaptor.forClass(IncomingLabRules.class);
        verify(dao).persist(saved.capture());
        assertThat(saved.getValue().getProviderNo()).isEqualTo(PROVIDER);
        assertThat(saved.getValue().getFrwdProviderNo()).isEqualTo("0");
        assertThat(saved.getValue().getStatus()).isEqualTo("F");
    }
}
