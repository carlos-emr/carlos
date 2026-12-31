/*
 * Copyright (c) 2026 CARLOS EMR Contributors.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.commn.dao.FavoriteDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Favorite;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.builders.ProviderTestBuilder;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Outside the transaction of the test, so that the service commits or rolls back itself. */
@DisplayName("A favourite in the database")
@Tag("integration")
@Tag("prescription")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class RxFavoriteServiceIntegrationTest extends CarlosTestBase {

    private static final String OWNER = "997301";
    private static final String SOMEBODY_ELSE = "997302";

    @Autowired
    private FavoriteDao favorites;
    @Autowired
    private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private RxFavoriteService service;
    private int favoriteId;

    @BeforeEach
    void storeOne() {
        ProxyFactory factory = new ProxyFactory(new RxFavoriteService(favorites));
        factory.setProxyTargetClass(true);
        factory.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        service = (RxFavoriteService) factory.getProxy();
        // A favourite is stored only for a prescriber who is there.
        new TransactionTemplate(transactions).executeWithoutResult(status ->
                entityManager.persist(ProviderTestBuilder.aProvider().withProviderNo(OWNER).build()));
        service.add(OWNER, "FAKE first", drug("1 tab daily"));
        favoriteId = stored().getFirst().getId();
    }

    @AfterEach
    void removeAll() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            entityManager.createQuery("delete from Favorite where providerNo in (:owners)")
                    .setParameter("owners", List.of(OWNER, SOMEBODY_ELSE)).executeUpdate();
            entityManager.remove(entityManager.find(Provider.class, OWNER));
        });
    }

    private static Drug drug(String directions) {
        Drug drug = new Drug();
        drug.setDemographicId(990_301);
        drug.setBrandName("FAKE drug");
        drug.setSpecial(directions);
        drug.setQuantity("30");
        drug.setRepeat(1);
        return drug;
    }

    private List<Favorite> stored() {
        return new TransactionTemplate(transactions).execute(status -> entityManager
                .createQuery("select f from Favorite f where f.providerNo = :owner order by f.name", Favorite.class)
                .setParameter("owner", OWNER).getResultList());
    }

    private RxUpdateFavoriteForm form(String name, String duration) {
        return new RxUpdateFavoriteForm(favoriteId, name, null, null, null, "OD", duration, "D", "30", false, "1", false,
                false, false, null, null);
    }

    @Test
    void shouldStoreTheChange_ofTheOwner() {
        service.edit(OWNER, form("FAKE renamed", "30"));

        assertThat(stored()).singleElement().satisfies(favorite -> {
            assertThat(favorite.getName()).isEqualTo("FAKE renamed");
            assertThat(favorite.getDuration()).isEqualTo("30");
        });
    }

    @Test
    void shouldKeepTheStoredFavourite_whenAValueDoesNotFit() {
        RxUpdateFavoriteForm tooLong = form("N".repeat(51), "30");

        assertThatThrownBy(() -> service.edit(OWNER, tooLong)).isInstanceOf(ResponseStatusException.class);

        assertThat(stored()).singleElement().extracting(Favorite::getName).isEqualTo("FAKE first");
    }

    @Test
    void shouldKeepTheFavourite_whenSomebodyElseChangesOrDeletesIt() {
        RxUpdateFavoriteForm change = form("FAKE taken over", "30");

        assertThatThrownBy(() -> service.edit(SOMEBODY_ELSE, change)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> service.delete(SOMEBODY_ELSE, favoriteId)).isInstanceOf(SecurityException.class);

        assertThat(stored()).singleElement().extracting(Favorite::getName).isEqualTo("FAKE first");
    }

    @Test
    void shouldRemoveOnlyTheNamedFavourite_whenTheOwnerDeletesIt() {
        service.add(OWNER, "FAKE second", drug("2 tabs daily"));

        service.delete(OWNER, favoriteId);

        assertThat(stored()).singleElement().extracting(Favorite::getName).isEqualTo("FAKE second");
        assertThatThrownBy(() -> service.delete(OWNER, favoriteId)).isInstanceOf(ResponseStatusException.class);
    }
}
