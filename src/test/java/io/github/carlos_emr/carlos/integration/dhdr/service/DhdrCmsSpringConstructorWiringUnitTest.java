/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License,
 * version 3 or (at your option) any later version (AGPL-3.0-or-later).
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.cms.service.CmsUserContextLoader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AutowiredAnnotationBeanPostProcessor;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies Spring's constructor-injection resolver selects an unambiguous public
 * production constructor for every multi-constructor DHDR/CMS service bean.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("dhdr")
@DisplayName("DHDR and CMS Spring Constructor Wiring")
class DhdrCmsSpringConstructorWiringUnitTest {

    @Test
    void shouldSelectUnambiguousPublicConstructor_forMultiConstructorBeans() {
        AutowiredAnnotationBeanPostProcessor processor = new AutowiredAnnotationBeanPostProcessor();
        List<Class<?>> beans = List.of(
                DhdrEmrMedicationLoader.class,
                CmsUserContextLoader.class,
                DhdrSessionLimitResolver.class,
                DhdrSettingsPersister.class,
                DhdrConsentReportLoader.class,
                DhdrTransactionLogLoader.class,
                DhdrBundleParser.class,
                DhdrSearchService.class
        );

        for (Class<?> beanClass : beans) {
            Constructor<?>[] candidates = processor.determineCandidateConstructors(beanClass, beanClass.getSimpleName());
            assertThat(candidates)
                    .as("Spring candidate constructors for %s", beanClass.getSimpleName())
                    .isNotNull()
                    .hasSize(1);
            assertThat(Modifier.isPublic(candidates[0].getModifiers()))
                    .as("Selected constructor for %s must be public", beanClass.getSimpleName())
                    .isTrue();
        }
    }
}
