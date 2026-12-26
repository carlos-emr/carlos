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
package io.github.carlos_emr.carlos.config;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashSet;
import java.util.function.Predicate;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.Pointcut;
import org.springframework.aop.PointcutAdvisor;
import org.springframework.aop.framework.autoproxy.AbstractAutoProxyCreator;
import org.springframework.aop.support.AopUtils;
import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.BeanNameAware;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.core.Ordered;
import org.springframework.core.ResolvableType;

/**
 * Advice that must surround the service transaction. Spring's infrastructure proxy creator
 * ignores ordinary advisors, and a second creator can wrap the transaction twice. Refuse
 * either configuration before the application can serve requests.
 */
public abstract class ServiceBoundaryAdvisor extends StaticMethodMatcherPointcut
        implements PointcutAdvisor, MethodInterceptor, Ordered, BeanNameAware, BeanFactoryAware {

    public static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 100;

    private String beanName;

    @Override
    public final int getOrder() {
        return ORDER;
    }

    @Override
    public final MethodInterceptor getAdvice() {
        return this;
    }

    @Override
    public final Pointcut getPointcut() {
        return this;
    }

    @Override
    public final void setBeanName(String name) {
        beanName = name;
    }

    /**
     * Validates the advisor registration during startup, after Spring supplies its bean name.
     * The factory must contain a definition under that name with the infrastructure role and
     * exactly one {@link AbstractAutoProxyCreator} to apply the advice once.
     *
     * @param beanFactory the owning {@link ConfigurableListableBeanFactory}
     * @throws ClassCastException if the factory does not support definition and type lookup
     * @throws org.springframework.beans.factory.NoSuchBeanDefinitionException if the named definition is missing
     * @throws IllegalStateException if the role is wrong or the creator count is not one
     */
    @Override
    public final void setBeanFactory(BeanFactory beanFactory) {
        var factory = (ConfigurableListableBeanFactory) beanFactory;
        if (factory.getBeanDefinition(beanName).getRole() != BeanDefinition.ROLE_INFRASTRUCTURE) {
            throw new IllegalStateException(beanName + " requires ROLE_INFRASTRUCTURE to be applied");
        }
        String[] creators = factory.getBeanNamesForType(AbstractAutoProxyCreator.class, true, false);
        if (creators.length != 1) {
            throw new IllegalStateException(beanName + " needs exactly one auto-proxy creator, found "
                    + Arrays.toString(creators));
        }
    }

    /**
     * An override still implements the contract of its parent or interface, even across package
     * boundaries. Start at the actual implementation so unrelated inherited methods stay out.
     */
    protected static boolean isPublicAndDeclaredBy(Method method, Class<?> targetClass,
            Predicate<Class<?>> declaringType) {
        Method specific = AopUtils.getMostSpecificMethod(method, targetClass);
        if (!Modifier.isPublic(specific.getModifiers())) {
            return false;
        }
        var pending = new ArrayDeque<Class<?>>();
        var seen = new HashSet<Class<?>>();
        pending.add(specific.getDeclaringClass());
        while (!pending.isEmpty()) {
            Class<?> type = pending.remove();
            if (!seen.add(type)) {
                continue;
            }
            if (declaringType.test(type) && declares(type, specific)) {
                return true;
            }
            if (type.getSuperclass() != null) {
                pending.add(type.getSuperclass());
            }
            pending.addAll(Arrays.asList(type.getInterfaces()));
        }
        return false;
    }

    private static boolean declares(Class<?> type, Method method) {
        if (type == method.getDeclaringClass()) {
            return true;
        }
        for (Method candidate : type.getDeclaredMethods()) {
            int modifiers = candidate.getModifiers();
            if (candidate.getName().equals(method.getName()) && !candidate.isBridge()
                    && !Modifier.isPrivate(modifiers) && !Modifier.isStatic(modifiers)
                    && hasParametersOf(candidate, method)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasParametersOf(Method candidate, Method method) {
        Class<?>[] parameters = method.getParameterTypes();
        if (candidate.getParameterCount() != parameters.length) {
            return false;
        }
        if (Arrays.equals(candidate.getParameterTypes(), parameters)) {
            return true;
        }
        for (int i = 0; i < parameters.length; i++) {
            if (ResolvableType.forMethodParameter(candidate, i, method.getDeclaringClass()).toClass() != parameters[i]) {
                return false;
            }
        }
        return true;
    }
}
