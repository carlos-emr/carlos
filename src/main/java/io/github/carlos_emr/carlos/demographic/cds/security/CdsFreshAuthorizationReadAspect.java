/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cds.security;

import io.github.carlos_emr.carlos.config.DaoCacheSupport;
import io.github.carlos_emr.carlos.config.ServiceBoundaryAdvisor;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportAccessService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportAccessService;
import jakarta.persistence.EntityManagerFactory;
import java.lang.reflect.Method;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Role;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * An Open-EntityManager-in-View holder can survive several successful read transactions and
 * retain an old account/provider/role. Suspend only that nontransactional view holder before
 * CDS authorization advice begins; the normal transaction manager owns a fresh context.
 * Active transactions/synchronizations retain their existing Spring suspension semantics.
 * Restore the view holder without clearing/detaching another operation's managed entities.
 */
@Component
@Role(BeanDefinition.ROLE_INFRASTRUCTURE)
public class CdsFreshAuthorizationReadAspect extends ServiceBoundaryAdvisor
        implements SmartInitializingSingleton {
    private final ObjectProvider<EntityManagerFactory> factories;

    public CdsFreshAuthorizationReadAspect(
            @Qualifier("entityManagerFactory") ObjectProvider<EntityManagerFactory> factories) {
        this.factories = factories;
    }

    @Override
    public void afterSingletonsInstantiated() {
        // Wait until proxy infrastructure has been built, but fail before accepting any calls.
        factories.getObject();
    }

    @Override
    public boolean matches(Method method, Class<?> targetClass) {
        return isPublicAndDeclaredBy(method, targetClass,
                type -> type == CdsExportAccessService.class || type == CdsImportAccessService.class);
    }

    @Override
    public Object invoke(MethodInvocation operation) throws Throwable {
        try (var _ = DaoCacheSupport.bypassAuthorizationCaches()) {
            return freshViewRead(operation);
        }
    }

    // Cleanup only throws without a primary failure; otherwise its error is suppressed on that
    // failure.
    @SuppressWarnings("java:S1143")
    private Object freshViewRead(MethodInvocation operation) throws Throwable {
        // A lazy proxy would be a different resource key from the view's factory.
        EntityManagerFactory factory = factories.getObject();
        if (TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isSynchronizationActive()
                || !TransactionSynchronizationManager.hasResource(factory))
            return operation.proceed();
        Object view = TransactionSynchronizationManager.unbindResource(factory);
        Throwable primary = null;
        try {
            return operation.proceed();
        } catch (Throwable failure) {
            primary = failure;
            throw failure;
        } finally {
            Object unretired = TransactionSynchronizationManager.unbindResourceIfPossible(factory);
            try {
                if (unretired != null) {
                    // This boundary is read-only. Never retain a leaked authorization context or
                    // silently let it replace the request's unrelated view context.
                    if (unretired instanceof EntityManagerHolder holder)
                        EntityManagerFactoryUtils.closeEntityManager(holder.getEntityManager());
                    var failure =
                            new IllegalStateException("CDS_AUTHORIZATION_CONTEXT_NOT_RETIRED");
                    if (primary != null) primary.addSuppressed(failure);
                    else throw failure;
                }
            } finally {
                TransactionSynchronizationManager.bindResource(factory, view);
            }
        }
    }
}
