/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.managers;

import java.util.List;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Tag("unit")
class ProviderManager2LabFilingUnitTest {
    private final ProviderManager2 manager = new ProviderManager2();
    private final PropertyDao properties = mock(PropertyDao.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final LoggedInInfo info = mock(LoggedInInfo.class);
    @BeforeEach void fixture() {
        ReflectionTestUtils.setField(manager, "propertyDao", properties);
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        when(security.hasPrivilege(info, "_lab", "r", null)).thenReturn(true);
        when(security.hasPrivilege(info, "_lab", "w", null)).thenReturn(true);
    }
    @Test void shouldDefaultOfferToOff_whenPreferenceIsAbsent() {
        assertThat(manager.isHl7OfferFileForOthers(info, "100001")).isFalse();
    }
    @Test void shouldOfferFiling_whenProviderExplicitlyOptsIn() {
        var property = new Property(); property.setValue("true");
        when(properties.findByNameAndProvider(Property.PROPERTY_KEY.hl7_offer_file_for_others, "100001"))
                .thenReturn(List.of(property));
        assertThat(manager.isHl7OfferFileForOthers(info, "100001")).isTrue();
    }
    @Test void shouldDefaultConsentToOff_whenPreferenceIsAbsent() {
        assertThat(manager.isHl7AllowOthersFileForYou(info, "100001")).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"offer,false", "offer,true", "allow,false", "allow,true"})
    void shouldUpdateHl7FilingPreferenceInOneTransaction_whenCalledThroughProxy(String kind, boolean failing) {
        var first = new Property();
        var second = new Property();
        var key = "offer".equals(kind)
                ? Property.PROPERTY_KEY.hl7_offer_file_for_others
                : Property.PROPERTY_KEY.hl7_allow_others_file_for_you;
        when(properties.findByNameAndProvider(key, "100001")).thenReturn(List.of(first, second));
        when(properties.isActiveBooleanProperty(key, "100001")).thenReturn(true);
        if (failing) {
            doThrow(new IllegalStateException("FAKE failure")).when(properties).merge(second);
        }
        var transactions = mock(PlatformTransactionManager.class);
        var status = mock(TransactionStatus.class);
        when(transactions.getTransaction(any())).thenReturn(status);
        var factory = new ProxyFactory(manager);
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        var proxied = (ProviderManager2) factory.getProxy();

        if (failing) {
            assertThatThrownBy(() -> updatePreference(proxied, kind))
                    .isInstanceOf(IllegalStateException.class);
            verify(transactions).rollback(status);
            verify(transactions, never()).commit(any());
        } else {
            assertThat(updatePreference(proxied, kind)).isTrue();
            verify(transactions).commit(status);
        }
        verify(transactions).getTransaction(any());
        verify(properties).merge(first);
        verify(properties).merge(second);
    }

    private boolean updatePreference(ProviderManager2 target, String kind) {
        return "offer".equals(kind)
                ? target.updateHl7OfferFileForOthers(info, "100001", "true")
                : target.updateHl7AllowOthersFileForYou(info, "100001", "true");
    }
}
