/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.PMmodule.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramTeamDAO;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramTeam;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Admission;
import java.util.List;
import java.util.Properties;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedGenericBeanDefinition;
import org.springframework.beans.factory.xml.XmlBeanDefinitionReader;
import org.springframework.context.annotation.AnnotationBeanNameGenerator;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.context.support.PropertySourcesPlaceholderConfigurer;
import org.springframework.core.io.FileSystemResource;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
class ProgramManagerWiringUnitTest {
    @Test
    void shouldPreserveMissingTeamError_whenDeletingAnUnknownTeam() {
        var teams = mock(ProgramTeamDAO.class);
        var manager = new ProgramManagerImpl();
        manager.setProgramTeamDAO(teams);
        var missing = new org.springframework.dao.EmptyResultDataAccessException(1);
        org.mockito.Mockito.doThrow(missing).when(teams).deleteProgramTeam(7);

        assertThatThrownBy(() -> manager.deleteProgramTeam("7")).isSameAs(missing);
    }

    @Test
    void shouldRejectDeletionBeforeLookup_whenTeamIdIsMalformed() {
        var teams = mock(ProgramTeamDAO.class);
        var manager = new ProgramManagerImpl();
        manager.setProgramTeamDAO(teams);

        assertThatThrownBy(() -> manager.deleteProgramTeam("invalid"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Program team ID must be an integer")
                .hasCauseInstanceOf(NumberFormatException.class);
        org.mockito.Mockito.verifyNoInteractions(teams);
    }

    @Test
    void shouldRejectDeletion_whenAnyAdmissionOrProviderReferencesTheTeam() {
        var teams = mock(ProgramTeamDAO.class);
        var admissions = mock(AdmissionDao.class);
        var providers = mock(ProgramProviderDAO.class);
        var manager = new ProgramManagerImpl();
        manager.setProgramTeamDAO(teams);
        manager.setAdmissionDao(admissions);
        manager.setProgramProviderDAO(providers);
        var team = new ProgramTeam(7);
        team.setProgramId(42);
        when(teams.getProgramTeam(7)).thenReturn(team);
        when(admissions.hasAnyAdmissionsInTeam(42, 7)).thenReturn(true);
        assertThatThrownBy(() -> manager.deleteProgramTeam("7"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        when(admissions.hasAnyAdmissionsInTeam(42, 7)).thenReturn(false);
        when(providers.getProgramProvidersInTeam(42, 7)).thenReturn(List.of(new ProgramProvider()));
        assertThatThrownBy(() -> manager.deleteProgramTeam("7"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        verify(teams, never()).deleteProgramTeam(7);

        when(providers.getProgramProvidersInTeam(42, 7)).thenReturn(List.of());
        manager.deleteProgramTeam("7");
        verify(teams).deleteProgramTeam(7);
    }

    @Test
    void shouldWireTheScannedAdmissionDao_forTeamClientLookup() throws Exception {
        var resource = new FileSystemResource("src/main/resources/applicationContext.xml");
        var parser = DocumentBuilderFactory.newDefaultInstance();
        parser.setNamespaceAware(true);
        parser.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        parser.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        parser.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        parser.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

        try (var input = resource.getInputStream(); var context = new GenericApplicationContext()) {
            var document = parser.newDocumentBuilder().parse(input);
            Element root = document.getDocumentElement();
            for (Node child = root.getFirstChild(); child != null; ) {
                Node next = child.getNextSibling();
                if (!(child instanceof Element element) || !"programManager".equals(element.getAttribute("id"))) {
                    root.removeChild(child);
                }
                child = next;
            }
            new XmlBeanDefinitionReader(context).registerBeanDefinitions(document, resource);

            var admission = new Admission();
            var dao = mock(AdmissionDao.class);
            when(dao.getAdmissionsInTeam(42, 7)).thenReturn(List.of(admission));
            var definition = new AnnotatedGenericBeanDefinition(AdmissionDaoImpl.class);
            String daoName = AnnotationBeanNameGenerator.INSTANCE.generateBeanName(definition, context);
            context.getBeanFactory().registerSingleton(daoName, dao);

            var settings = new Properties();
            settings.setProperty("pmm.refer.temporaryAdmission.enabled", "false");
            var placeholders = new PropertySourcesPlaceholderConfigurer();
            placeholders.setProperties(settings);
            context.addBeanFactoryPostProcessor(placeholders);
            context.refresh();

            var manager = context.getBean("programManager", ProgramManager.class);
            assertThat(manager.getAllClientsInTeam(42, 7)).singleElement().isSameAs(admission);
        }
    }
}
