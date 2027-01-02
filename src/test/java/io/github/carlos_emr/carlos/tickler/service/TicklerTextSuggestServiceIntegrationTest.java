/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.service;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.AdditionalAnswers;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.TicklerTextSuggestDao;
import io.github.carlos_emr.carlos.commn.model.TicklerTextSuggest;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The two lists of ready texts are stored together. */
@DisplayName("Storing the ready texts for ticklers")
@Tag("integration")
@Tag("tickler")
@Tag("update")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TicklerTextSuggestServiceIntegrationTest extends CarlosTestBase {

    private static final String STORED = "FAKE stored suggestion";
    private static final String NEW = "FAKE new suggestion";
    private static final String FAILING = "FAKE suggestion that fails";

    @Autowired
    private TicklerTextSuggestDao texts;

    @Autowired
    private PlatformTransactionManager transactions;

    @Test
    void shouldLeaveBothListsAsTheyWere_whenATextCannotBeStored() {
        TicklerTextSuggest stored = new TicklerTextSuggest();
        stored.setSuggestedText(STORED);
        stored.setCreator("FAKE");
        new TransactionTemplate(transactions).executeWithoutResult(status -> texts.persist(stored));
        TicklerTextSuggestDao failing = mock(TicklerTextSuggestDao.class, AdditionalAnswers.delegatesTo(texts));
        doThrow(new DataAccessResourceFailureException("Unavailable")).when(failing)
                .persist(argThat((TicklerTextSuggest text) -> text != null && FAILING.equals(text.getSuggestedText())));
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        try {
            assertThatThrownBy(() -> service(failing).save(user, List.of("text:" + NEW),
                    List.of(stored.getId().toString(), "text:" + FAILING), true))
                    .isInstanceOf(DataAccessResourceFailureException.class);

            assertThat(texts.getActiveTicklerTextSuggests()).extracting(TicklerTextSuggest::getSuggestedText)
                    .contains(STORED).doesNotContain(NEW);
        } finally {
            new TransactionTemplate(transactions).executeWithoutResult(status -> texts.remove(stored.getId()));
        }
    }

    /** The service with the transaction that its annotation asks for. */
    private TicklerTextSuggestService service(TicklerTextSuggestDao dao) {
        ProxyFactory proxy = new ProxyFactory(new TicklerTextSuggestService(dao));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        return (TicklerTextSuggestService) proxy.getProxy();
    }
}
