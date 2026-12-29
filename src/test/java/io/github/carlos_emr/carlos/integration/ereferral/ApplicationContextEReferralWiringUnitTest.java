/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao;
import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import java.beans.Introspector;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectFactory;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.ObjectFactoryCreatingFactoryBean;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Repository;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Reflection contract test verifying every {@code <bean>} declared in
 * {@code src/main/resources/applicationContextEReferral.xml} resolves to a real compiled class with
 * a matching public constructor (arity and assignable parameter types), {@code factory-method},
 * {@code init-method}, {@code destroy-method}, and {@code <property>} setters, preventing runtime
 * Spring {@code BeanCreationException} regressions (Phase C B5, M3, M4).
 *
 * @since 2026-12-21
 */
@Tag("unit")
@DisplayName("Track 2 — applicationContextEReferral.xml Reflection Wiring Contract")
class ApplicationContextEReferralWiringUnitTest {

    private static final Path EREFERRAL_CONTEXT =
            Path.of("src/main/resources/applicationContextEReferral.xml");
    private static final Path RESOURCES_DIR = Path.of("src/main/resources");
    private static final Set<String> CREATED_AT_START_WITHOUT_READING = Set.of("smartClock", "smartFeatureAvailability");

    @Test
    void shouldResolveEveryBeanConstructorFactoryInitDestroyAndPropertyInApplicationContextEReferral()
            throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        dbf.setNamespaceAware(true);
        DocumentBuilder db = dbf.newDocumentBuilder();

        Map<String, Class<?>> beanTypes = indexAllSpringBeans(db);
        Document doc = db.parse(EREFERRAL_CONTEXT.toFile());
        Document smart = db.parse(RESOURCES_DIR.resolve("applicationContextSmart.xml").toFile());
        for (Element bean : directChildren(smart.getDocumentElement(), "bean")) {
            doc.getDocumentElement().appendChild(doc.importNode(bean, true));
        }
        NodeList beanNodes = doc.getDocumentElement().getChildNodes();

        Map<String, Element> localBeans = new HashMap<>();
        int checkedBeans = 0;
        for (int i = 0; i < beanNodes.getLength(); i++) {
            Node node = beanNodes.item(i);
            if (!(node instanceof Element el) || !"bean".equals(el.getLocalName())) {
                continue;
            }
            checkedBeans++;
            String beanId = el.getAttribute("id");
            String className = el.getAttribute("class");
            assertThat(beanId).as("Every SMART or eReferral <bean> must have an id").isNotBlank();
            assertThat(className).as("Bean %s must specify a class", beanId).isNotBlank();
            localBeans.put(beanId, el);

            Class<?> beanClass = Class.forName(className);
            List<Class<?>> ctorArgTypes = resolveConstructorArgTypes(el, beanId, beanTypes);

            String factoryMethod = el.getAttribute("factory-method");
            if (factoryMethod != null && !factoryMethod.isBlank()) {
                assertThat(hasMatchingFactoryMethod(beanClass, factoryMethod, ctorArgTypes))
                        .as("Bean %s factory-method %s(%s) on %s", beanId, factoryMethod, ctorArgTypes, className)
                        .isTrue();
            } else {
                assertThat(hasMatchingConstructor(beanClass, ctorArgTypes))
                        .as("Bean %s must have a matching public constructor on %s for args %s",
                                beanId, className, ctorArgTypes)
                        .isTrue();
            }

            String initMethod = el.getAttribute("init-method");
            if (initMethod != null && !initMethod.isBlank()) {
                Method m = beanClass.getMethod(initMethod);
                assertThat(Modifier.isPublic(m.getModifiers()))
                        .as("Bean %s init-method %s must be public", beanId, initMethod)
                        .isTrue();
            }
            String destroyMethod = el.getAttribute("destroy-method");
            if (destroyMethod != null && !destroyMethod.isBlank()) {
                Method m = beanClass.getMethod(destroyMethod);
                assertThat(Modifier.isPublic(m.getModifiers()))
                        .as("Bean %s destroy-method %s must be public", beanId, destroyMethod)
                        .isTrue();
            }

            verifyProperties(el, beanId, beanClass, beanTypes);

            String lazyInit = el.getAttribute("lazy-init");
            if ("eReferralRetryBootstrap".equals(beanId)) {
                assertThat(lazyInit).isEqualTo("false");
            } else if (CREATED_AT_START_WITHOUT_READING.contains(beanId)) {
                assertThat(lazyInit).as("Bean %s, which page controllers take directly", beanId).isEqualTo("false");
                assertThat(ctorArgTypes).as("Bean %s must need nothing that reads the database", beanId).isEmpty();
                assertThat(directChildren(el, "property")).as("Bean %s must need nothing that reads the database", beanId).isEmpty();
                assertThat(initMethod).as("Bean %s must do nothing when it is created", beanId).isNullOrEmpty();
            } else {
                assertThat(lazyInit)
                        .as("Bean %s must remain lazy-init=true so non-Ontario installs execute zero SQL", beanId)
                        .isEqualTo("true");
            }
        }

        assertThat(checkedBeans).isGreaterThanOrEqualTo(30);

        // Explicit assertions on critical Phase C remediated wirings (B1, B2, B3, B4, B5, M3, M4)
        assertThat(directChildren(localBeans.get("smartAuditService"), "constructor-arg")).hasSize(2);
        assertThat(localBeans).containsKeys(
                "smartReplayProtectionService",
                "eReferralOutboundRetryDeliveryHandler",
                "eReferralMaintenanceActiveSupplier",
                "eReferralRetryScheduler",
                "eReferralRetryBootstrap");
    }

    @Test
    @DisplayName("should leave the attachments that wait for Ocean alone when an eReferral is revoked")
    void shouldLeaveOceanAttachmentsWaiting_whenReferralIsRevoked() {
        EReferralRequest referral = new EReferralRequest();
        referral.setId(7L);
        referral.setFhirServiceRequestId("FAKE-sr-7");
        referral.setDemographicNo(1001);
        EReferralRequestDao requestDao = mock(EReferralRequestDao.class);
        when(requestDao.find(7L)).thenReturn(referral);
        when(requestDao.findByFhirServiceRequestIdForUpdate("FAKE-sr-7")).thenReturn(Optional.of(referral));
        EReferAttachment batch = new EReferAttachment(1001);
        batch.setId(505);
        batch.setAttachments(List.of(new EReferAttachmentData(batch, 777, "D")));
        EReferAttachmentDao batchDao = mock(EReferAttachmentDao.class);
        when(batchDao.getRecentByDemographic(any(), any())).thenReturn(batch, (EReferAttachment) null);
        when(batchDao.find(Integer.valueOf(505))).thenReturn(batch);
        EReferAttachmentDataDao documentDao = mock(EReferAttachmentDataDao.class);
        DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        new XmlBeanDefinitionReader(beans).loadBeanDefinitions(new FileSystemResource(EREFERRAL_CONTEXT));
        beans.registerSingleton("eReferralRequestDao", requestDao);
        beans.registerSingleton("eReferralCommunicationDao", mock(EReferralCommunicationDao.class));
        beans.registerSingleton("eReferralQuestionnaireResponseDao", mock(EReferralQuestionnaireResponseDao.class));
        beans.registerSingleton("eReferralMessageLogDao", mock(EReferralMessageLogDao.class));
        beans.registerSingleton("eReferralConfigDao", mock(EReferralConfigDao.class));
        beans.registerSingleton("smartAuditService", mock(SmartAuditService.class));
        beans.registerSingleton("smartClock", Clock.systemUTC());
        beans.registerSingleton("consultationRequestDao", mock(ConsultationRequestDao.class));
        beans.registerSingleton("jpaEReferAttachmentDao", batchDao);
        beans.registerSingleton("EReferAttachmentDataDaoImpl", documentDao);

        beans.getBean(EReferralRevocationService.class).revokeAndErasePhi("FAKE-sr-7", "999998", null, "corr", true);

        assertThat(referral.isRevoked()).isTrue();
        assertThat(batch.isArchived()).as("nothing says which referral the batch belongs to").isFalse();
        verifyNoInteractions(documentDao);
    }

    @Test
    void shouldDeclareSinglePrimaryClockBean_whenAllIntegrationContextsLoadTogether() throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        dbf.setNamespaceAware(true);
        DocumentBuilder db = dbf.newDocumentBuilder();

        List<String> allClockIds = new ArrayList<>();
        List<String> primaryClockIds = new ArrayList<>();
        try (Stream<Path> files = Files.list(RESOURCES_DIR)) {
            List<Path> xmls = files
                    .filter(p -> p.getFileName().toString().startsWith("applicationContext")
                            && p.getFileName().toString().endsWith(".xml"))
                    .toList();
            for (Path xml : xmls) {
                Document doc = db.parse(xml.toFile());
                NodeList nodes = doc.getElementsByTagName("*");
                for (int i = 0; i < nodes.getLength(); i++) {
                    if (nodes.item(i) instanceof Element el
                            && "bean".equals(el.getLocalName())
                            && "java.time.Clock".equals(el.getAttribute("class"))) {
                        String id = el.getAttribute("id");
                        allClockIds.add(id);
                        if ("true".equals(el.getAttribute("primary"))) {
                            primaryClockIds.add(id);
                        }
                    }
                }
            }
        }
        assertThat(allClockIds).contains("oneIdClock", "hrmClock", "olisClock", "smartClock");
        assertThat(primaryClockIds)
                .as("Exactly one java.time.Clock bean must be primary=true so unqualified Clock autowiring never throws NoUniqueBeanDefinitionException")
                .containsExactly("oneIdClock");
    }

    private static Map<String, Class<?>> indexAllSpringBeans(DocumentBuilder db) throws Exception {
        Map<String, Class<?>> map = new HashMap<>();

        // 1. Scan @Component / @Service / @Repository stereotypes on classpath
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Component.class));
        scanner.addIncludeFilter(new AnnotationTypeFilter(Service.class));
        scanner.addIncludeFilter(new AnnotationTypeFilter(Repository.class));
        for (BeanDefinition bd : scanner.findCandidateComponents("io.github.carlos_emr.carlos")) {
            String clsName = bd.getBeanClassName();
            if (clsName == null) {
                continue;
            }
            Class<?> cls = Class.forName(clsName);
            String beanName = resolveStereotypeBeanName(cls);
            map.putIfAbsent(beanName, cls);
        }

        // 2. Parse all applicationContext*.xml files in src/main/resources
        try (Stream<Path> files = Files.list(RESOURCES_DIR)) {
            List<Path> xmls = files
                    .filter(p -> {
                        String name = p.getFileName().toString();
                        return (name.startsWith("applicationContext") || "spring_jpa.xml".equals(name))
                                && name.endsWith(".xml");
                    })
                    .toList();
            for (Path xml : xmls) {
                Document doc = db.parse(xml.toFile());
                NodeList nodes = doc.getElementsByTagNameNS("http://www.springframework.org/schema/beans", "bean");
                for (int i = 0; i < nodes.getLength(); i++) {
                    Element el = (Element) nodes.item(i);
                    String id = el.getAttribute("id");
                    String clsName = el.getAttribute("class");
                    if (id != null && !id.isBlank() && clsName != null && !clsName.isBlank()) {
                        Class<?> cls = Class.forName(clsName);
                        String factoryMethod = el.getAttribute("factory-method");
                        if (factoryMethod != null && !factoryMethod.isBlank()) {
                            for (Method m : cls.getMethods()) {
                                if (m.getName().equals(factoryMethod) && Modifier.isStatic(m.getModifiers())) {
                                    cls = m.getReturnType();
                                    break;
                                }
                            }
                        }
                        map.put(id, cls);
                    }
                }
            }
        }
        return map;
    }

    private static String resolveStereotypeBeanName(Class<?> cls) {
        Repository repo = cls.getAnnotation(Repository.class);
        if (repo != null && !repo.value().isBlank()) {
            return repo.value();
        }
        Service svc = cls.getAnnotation(Service.class);
        if (svc != null && !svc.value().isBlank()) {
            return svc.value();
        }
        Component comp = cls.getAnnotation(Component.class);
        if (comp != null && !comp.value().isBlank()) {
            return comp.value();
        }
        return Introspector.decapitalize(cls.getSimpleName());
    }

    private static List<Class<?>> resolveConstructorArgTypes(
            Element beanEl, String beanId, Map<String, Class<?>> beanTypes) {
        List<Class<?>> args = new ArrayList<>();
        for (Element argEl : directChildren(beanEl, "constructor-arg")) {
            String ref = argEl.getAttribute("ref");
            if (ref != null && !ref.isBlank()) {
                Class<?> refType = beanTypes.get(ref);
                assertThat(refType)
                        .as("Bean %s constructor-arg ref='%s' must resolve to a registered Spring bean", beanId, ref)
                        .isNotNull();
                args.add(refType);
            } else if (!directChildren(argEl, "list").isEmpty()) {
                for (Element listEl : directChildren(argEl, "list")) {
                    for (Element refEl : directChildren(listEl, "ref")) {
                        String listBean = refEl.getAttribute("bean");
                        assertThat(beanTypes.get(listBean))
                                .as("Bean %s list ref bean='%s' must exist", beanId, listBean)
                                .isNotNull();
                    }
                }
                args.add(List.class);
            } else if (!directChildren(argEl, "bean").isEmpty()) {
                // The one kind of inner bean in use: it looks a bean up by name when it is needed.
                Element lookup = directChildren(argEl, "bean").getFirst();
                assertThat(lookup.getAttribute("class")).isEqualTo(ObjectFactoryCreatingFactoryBean.class.getName());
                String target = directChildren(lookup, "property").getFirst().getAttribute("value");
                assertThat(beanTypes).as("Bean %s looks up '%s'", beanId, target).containsKey(target);
                args.add(ObjectFactory.class);
            } else {
                args.add(String.class);
            }
        }
        return args;
    }

    private static void verifyProperties(
            Element beanEl, String beanId, Class<?> beanClass, Map<String, Class<?>> beanTypes) {
        for (Element propEl : directChildren(beanEl, "property")) {
            String propName = propEl.getAttribute("name");
            assertThat(propName).as("Property on bean %s must have a name", beanId).isNotBlank();
            String setterName = "set" + propName.substring(0, 1).toUpperCase(Locale.ROOT) + propName.substring(1);
            String ref = propEl.getAttribute("ref");
            Class<?> refType = (ref != null && !ref.isBlank()) ? beanTypes.get(ref) : String.class;
            assertThat(refType)
                    .as("Bean %s property '%s' ref='%s' must resolve to a registered Spring bean",
                            beanId, propName, ref)
                    .isNotNull();
            boolean foundSetter = false;
            for (Method m : beanClass.getMethods()) {
                if (m.getName().equals(setterName)
                        && m.getParameterCount() == 1
                        && m.getParameterTypes()[0].isAssignableFrom(refType)) {
                    foundSetter = true;
                    break;
                }
            }
            assertThat(foundSetter)
                    .as("Bean %s class %s must expose public %s(%s)",
                            beanId, beanClass.getName(), setterName, refType.getSimpleName())
                    .isTrue();
        }
    }

    private static boolean hasMatchingConstructor(Class<?> beanClass, List<Class<?>> argTypes) {
        for (Constructor<?> ctor : beanClass.getConstructors()) {
            if (ctor.getParameterCount() != argTypes.size()) {
                continue;
            }
            Class<?>[] paramTypes = ctor.getParameterTypes();
            boolean allMatch = true;
            for (int i = 0; i < paramTypes.length; i++) {
                if (!paramTypes[i].isAssignableFrom(argTypes.get(i))) {
                    allMatch = false;
                    break;
                }
            }
            if (allMatch) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMatchingFactoryMethod(
            Class<?> beanClass, String methodName, List<Class<?>> argTypes) {
        for (Method m : beanClass.getMethods()) {
            if (!Modifier.isStatic(m.getModifiers())
                    || !m.getName().equals(methodName)
                    || m.getParameterCount() != argTypes.size()) {
                continue;
            }
            Class<?>[] paramTypes = m.getParameterTypes();
            boolean allMatch = true;
            for (int i = 0; i < paramTypes.length; i++) {
                if (!paramTypes[i].isAssignableFrom(argTypes.get(i))) {
                    allMatch = false;
                    break;
                }
            }
            if (allMatch) {
                return true;
            }
        }
        return false;
    }

    private static List<Element> directChildren(Element parent, String localName) {
        List<Element> out = new ArrayList<>();
        if (parent == null) {
            return out;
        }
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node n = children.item(i);
            if (n instanceof Element el && localName.equals(el.getLocalName())) {
                out.add(el);
            }
        }
        return out;
    }
}
