/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
package io.github.carlos_emr.carlos.tickler.model;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.TicklerDocsDao;
import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerComment;
import io.github.carlos_emr.carlos.commn.model.TicklerUpdate;
import io.github.carlos_emr.carlos.casemgmt.print.OscarChartPrinter;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.managers.TicklerManagerImpl;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.webserv.rest.TicklerWebService;
import io.github.carlos_emr.carlos.webserv.rest.conversion.TicklerConverter;
import jakarta.persistence.EntityManager;
import jakarta.persistence.FetchType;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Root;
import org.hibernate.annotations.NotFound;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for the Tickler relationship lazy-fetch migration.
 *
 * @since 2026-05-05
 */
@DisplayName("Tickler lazy fetch migration")
@Tag("unit")
@Tag("fast")
class TicklerLazyFetchMigrationUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should use lazy fetch for all Tickler relationships")
    void shouldUseLazyFetch_forAllTicklerRelationships() {
        List<FetchType> relationshipFetchTypes = Stream.of(Tickler.class.getDeclaredFields())
                .map(this::relationshipFetchType)
                .filter(Objects::nonNull)
                .toList();

        assertThat(Stream.of(Tickler.class.getDeclaredFields())
                .filter(field -> relationshipFetchType(field) != null)
                .map(Field::getName)
                .toList()).contains(
                        "updates", "comments", "ticklerCategory", "demographic", "provider", "assignee", "program");
        assertThat(relationshipFetchTypes).isNotEmpty().allMatch(FetchType.LAZY::equals);
        List<Field> manyToOneFields = Stream.of(Tickler.class.getDeclaredFields())
                .filter(field -> field.getAnnotation(ManyToOne.class) != null)
                .toList();
        assertThat(manyToOneFields)
                .extracting(field -> field.getAnnotation(ManyToOne.class).fetch())
                .containsOnly(FetchType.LAZY);
        assertThat(manyToOneFields.stream()
                .map(field -> field.getAnnotation(NotFound.class))
                .filter(Objects::nonNull)
                .toList()).isEmpty();
    }

    @Test
    @DisplayName("should declare transactional boundary for relationship mutators")
    void shouldDeclareTransactionalBoundary_forRelationshipMutators() throws NoSuchMethodException {
        Method updateTickler = TicklerManagerImpl.class.getMethod(
                "updateTickler",
                io.github.carlos_emr.carlos.utility.LoggedInInfo.class,
                Tickler.class);
        Method reassign = TicklerManagerImpl.class.getMethod(
                "reassign",
                io.github.carlos_emr.carlos.utility.LoggedInInfo.class,
                Integer.class,
                String.class,
                String.class);

        assertThat(updateTickler.getAnnotation(Transactional.class)).isNotNull();
        assertThat(reassign.getAnnotation(Transactional.class)).isNotNull();
    }

    @Test
    @DisplayName("should resolve provider names without entity traversal for chart printing")
    void shouldResolveProviderNamesWithoutEntityTraversal_forChartPrinting() throws Exception {
        ProviderDao providerDao = mock(ProviderDao.class);
        TicklerManager ticklerManager = mock(TicklerManager.class);
        registerMock(ProviderDao.class, providerDao);
        registerMock(TicklerManager.class, ticklerManager);
        registerMock(DemographicCustDao.class, mock(DemographicCustDao.class));
        registerMock(DemographicDao.class, mock(DemographicDao.class));
        registerMock(OscarAppointmentDao.class, mock(OscarAppointmentDao.class));
        registerMock(PreventionDao.class, mock(PreventionDao.class));
        registerMock(DemographicExtDao.class, mock(DemographicExtDao.class));

        Tickler tickler = new Tickler();
        tickler.setCreator("101");
        tickler.setTaskAssignedTo("202");
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(123);
        Provider creator = mock(Provider.class);
        Provider assignee = mock(Provider.class);
        when(creator.getFormattedName()).thenReturn("Creator Provider");
        when(assignee.getFormattedName()).thenReturn("Assignee Provider");
        when(providerDao.getProvider("101")).thenReturn(creator);
        when(providerDao.getProvider("202")).thenReturn(assignee);
        when(ticklerManager.getTicklers(any(), any(CustomFilter.class))).thenReturn(List.of(tickler));

        try (OscarChartPrinter printer = new OscarChartPrinter(mock(jakarta.servlet.http.HttpServletRequest.class),
                new ByteArrayOutputStream(),
                new OscarChartPrinter.Collaborators(providerDao, null, null, null, null, null,
                        ticklerManager, null, null, () -> null, () -> null))) {
            printer.setDemographic(demographic);
            printer.printTicklers(null);
        }

        verify(providerDao).getProvider("101");
        verify(providerDao).getProvider("202");
    }

    @Test
    @DisplayName("should join fetch detail graph for Tickler find")
    void shouldJoinFetchDetailGraph_forTicklerFind() {
        EntityManager entityManager = mock(EntityManager.class);
        TypedQuery<Tickler> query = mock(TypedQuery.class);
        TicklerDaoImpl ticklerDao = new TicklerDaoImpl();
        ReflectionTestUtils.setField(ticklerDao, "entityManager", entityManager);
        when(entityManager.createQuery(contains("left join fetch t.comments"), eq(Tickler.class))).thenReturn(query);
        when(query.setParameter(eq("id"), eq(123))).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(new Tickler()));

        ticklerDao.find(123);

        ArgumentCaptor<String> queryCaptor = ArgumentCaptor.forClass(String.class);
        verify(entityManager).createQuery(queryCaptor.capture(), eq(Tickler.class));
        assertThat(queryCaptor.getValue())
                .contains("left join fetch t.comments")
                .contains("left join fetch t.demographic")
                .contains("left join fetch t.provider")
                .contains("left join fetch t.assignee")
                .contains("left join fetch t.ticklerCategory")
                .contains("left join fetch t.program");
        verify(query, never()).setMaxResults(anyInt());
    }

    @Test
    @DisplayName("should fetch provider columns only for list provider expansion")
    void shouldFetchProviderColumnsOnly_forListProviderExpansion() {
        EntityManager entityManager = mock(EntityManager.class);
        CriteriaBuilder builder = mock(CriteriaBuilder.class, RETURNS_DEEP_STUBS);
        CriteriaQuery<Tickler> criteria = mock(CriteriaQuery.class, RETURNS_SELF);
        Root<Tickler> root = mock(Root.class);
        TypedQuery<Tickler> query = mock(TypedQuery.class);
        TicklerDaoImpl ticklerDao = new TicklerDaoImpl();
        CustomFilter filter = new CustomFilter();
        filter.setStartDate(null);
        filter.setEndDate(null);
        filter.setStatus("Z");
        ReflectionTestUtils.setField(ticklerDao, "entityManager", entityManager);
        when(entityManager.getCriteriaBuilder()).thenReturn(builder);
        when(builder.createQuery(Tickler.class)).thenReturn(criteria);
        when(criteria.from(Tickler.class)).thenReturn(root);
        when(entityManager.createQuery(criteria)).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());
        boolean includeComments = true;
        boolean includeUpdates = true;
        boolean includeProvider = true;
        boolean includeAssignee = true;

        ticklerDao.getTicklers(filter, 0, 25, includeComments, includeUpdates, includeProvider, includeAssignee);

        verify(root).fetch("provider", JoinType.LEFT);
        verify(root).fetch("assignee", JoinType.LEFT);
        verify(root, never()).fetch(eq("comments"), any(JoinType.class));
        verify(root, never()).fetch(eq("updates"), any(JoinType.class));
        verify(query).setFirstResult(0);
        verify(query).setMaxResults(25);
    }

    @Test
    @DisplayName("should avoid shared converter include state for REST tickler responses")
    void shouldAvoidSharedConverterIncludeState_inRestTicklerResponses() {
        assertThat(Stream.of(TicklerWebService.class.getDeclaredFields())
                .filter(field -> TicklerConverter.class.equals(field.getType()))
                .toList()).isEmpty();
    }

    @Test
    @DisplayName("should preserve formatted provider names for expanded REST rows")
    void shouldPreserveFormattedProviderNames_forExpandedRestRows() throws Exception {
        ProviderDao providerDao = mock(ProviderDao.class);
        DemographicDao demographicDao = mock(DemographicDao.class);
        registerMock(ProviderDao.class, providerDao);
        registerMock(DemographicDao.class, demographicDao);
        registerMock(TicklerDocsDao.class, mock(TicklerDocsDao.class));
        registerMock(ProgramDao.class, mock(ProgramDao.class));

        Tickler tickler = new Tickler();
        tickler.setDemographicNo(123);
        TicklerComment comment = new TicklerComment();
        comment.setProviderNo("101");
        comment.setMessage("comment");
        tickler.setComments(Set.of(comment));
        TicklerUpdate update = new TicklerUpdate();
        update.setProviderNo("101");
        tickler.setUpdates(Set.of(update));
        Demographic demographic = new Demographic();
        demographic.setLastName("Patient");
        demographic.setFirstName("Test");
        Provider provider = new Provider();
        provider.setProviderNo("101");
        provider.setLastName("Last");
        provider.setFirstName("First");
        when(demographicDao.getDemographicById(123)).thenReturn(demographic);
        when(providerDao.getProvidersByIds(List.of("101"))).thenReturn(List.of(provider));

        TicklerConverter converter = new TicklerConverter(providerDao, demographicDao, null, null, null, null);
        converter.setIncludeComments(true);
        converter.setIncludeUpdates(true);

        var transferObject = converter.getAsTransferObject(null, tickler);
        assertThat(transferObject.getTicklerComments())
                .singleElement()
                .extracting("providerName")
                .isEqualTo("Last, First");
        assertThat(transferObject.getTicklerUpdates())
                .singleElement()
                .extracting("providerName")
                .isEqualTo("Last, First");
    }

    private FetchType relationshipFetchType(Field field) {
        ManyToOne manyToOne = field.getAnnotation(ManyToOne.class);
        if (manyToOne != null) {
            return manyToOne.fetch();
        }
        OneToMany oneToMany = field.getAnnotation(OneToMany.class);
        if (oneToMany != null) {
            return oneToMany.fetch();
        }
        return null;
    }
}
