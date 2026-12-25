/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.utility;

import java.lang.reflect.Field;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link SpringUtils} bean lookup caching, uncapitalized simple-name override
 * precedence, stale cache recovery, and factory swapping.
 *
 * @since 2026-12-25
 */
@DisplayName("SpringUtils bean lookup and type-match cache")
@Tag("unit")
@Tag("fast")
class SpringUtilsUnitTest {

    private BeanFactory previousFactory;

    interface SampleCollaborator {
    }

    static final class FirstCollaborator implements SampleCollaborator {
    }

    static final class SecondCollaborator implements SampleCollaborator {
    }

    @BeforeEach
    void captureFactory() {
        previousFactory = SpringUtils.getBeanFactory();
    }

    @AfterEach
    void restoreFactory() throws Exception {
        replaceFactory(previousFactory);
    }

    private static void replaceFactory(BeanFactory factory) throws Exception {
        Field field = SpringUtils.class.getDeclaredField("beanFactory");
        field.setAccessible(true);
        field.set(null, factory);
    }

    @Test
    @DisplayName("should prefer uncapitalized simple name over cached type-match lookups")
    void shouldPreferSimpleNameBean_overCachedTypeMatch() throws Exception {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        SampleCollaborator first = new FirstCollaborator();
        factory.registerSingleton("customNameCollaborator", first);
        replaceFactory(null);
        SpringUtils.setBeanFactory(factory);

        // First lookup populates the type-match cache; second lookup hits the cache.
        assertThat(SpringUtils.getBean(SampleCollaborator.class)).isSameAs(first);
        assertThat(SpringUtils.getBean(SampleCollaborator.class)).isSameAs(first);
        assertThat(SpringUtils.getBean("customNameCollaborator")).isSameAs(first);

        // Registering an override under the uncapitalized simple name immediately wins.
        SampleCollaborator override = new SecondCollaborator();
        factory.registerSingleton("sampleCollaborator", override);
        assertThat(SpringUtils.getBean(SampleCollaborator.class)).isSameAs(override);
    }

    @Test
    @DisplayName("should recover cleanly when a cached type-match bean name becomes stale")
    void shouldRecoverFromStaleCacheEntry_whenBeanDefinitionChanges() throws Exception {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        SampleCollaborator first = new FirstCollaborator();
        factory.registerSingleton("ephemeralBean", first);
        replaceFactory(factory);

        assertThat(SpringUtils.getBean(SampleCollaborator.class)).isSameAs(first);

        // Evict the cached singleton and register a replacement under a new name.
        factory.destroySingleton("ephemeralBean");
        SampleCollaborator replacement = new SecondCollaborator();
        factory.registerSingleton("replacementBean", replacement);

        assertThat(SpringUtils.getBean(SampleCollaborator.class)).isSameAs(replacement);
    }

    @Test
    @DisplayName("should throw NoSuchBeanDefinitionException when no matching bean exists or factory is non-listable")
    void shouldThrowNoSuchBeanDefinition_whenNoMatchingBeanExists() throws Exception {
        DefaultListableBeanFactory emptyListable = new DefaultListableBeanFactory();
        replaceFactory(emptyListable);
        assertThatThrownBy(() -> SpringUtils.getBean(SampleCollaborator.class))
                .isInstanceOf(NoSuchBeanDefinitionException.class);

        BeanFactory nonListable = mock(BeanFactory.class);
        when(nonListable.containsBean("sampleCollaborator")).thenReturn(false);
        replaceFactory(nonListable);
        assertThatThrownBy(() -> SpringUtils.getBean(SampleCollaborator.class))
                .isInstanceOf(NoSuchBeanDefinitionException.class);
        verify(nonListable, times(1)).containsBean("sampleCollaborator");
    }

    @Test
    @DisplayName("should throw NullPointerException when beanFactory is uninitialized")
    void shouldThrowNullPointerException_whenBeanFactoryUninitialized() throws Exception {
        replaceFactory(null);
        SpringUtils.setBeanFactory(null);
        assertThatThrownBy(() -> SpringUtils.getBean(SampleCollaborator.class))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("beanFactory");
    }
}
