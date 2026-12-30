/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import io.github.carlos_emr.carlos.test.base.RestTestResponse;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.springframework.jdbc.core.JdbcTemplate;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.history.ChartHistory;
import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.RecordSummary;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManagerImpl;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.base.CarlosRestTestBase;
import io.github.carlos_emr.carlos.webserv.rest.to.model.FormListTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.FormTo1;
import io.github.carlos_emr.carlos.webserv.rest.exceptionMapping.SecurityExceptionMapper;

/**
 * Exercises CXF path binding, real patient-specific privilege resolution, and the real
 * chart history over isolated H2 data. Only the principal, role/privilege DAO results, and form
 * registry are fixtures; authorization is not mocked and records are read by patient number.
 *
 * @since 2026-10-19
 */
@Tag("unit")
@Tag("endpoint")
@Tag("rest")
@Tag("read")
@DisplayName("Completed encounter forms patient authorization")
class FormsServicePatientAuthorizationEndpointTest extends CarlosRestTestBase {

    private static final String FORMS_OBJECT = "_newCasemgmt.forms";

    @Mock
    private FormsManager mockFormsManager;

    @Mock
    private SecuserroleDao mockRoleDao;

    @Mock
    private SecRoleDao mockSecRoleDao;

    @Mock
    private SecObjPrivilegeDao mockPrivilegeDao;

    private Connection database;
    private JdbcTemplate jdbc;
    /** The registration is a fixture; the records come from the database. */
    private final FakeForms site = new FakeForms() {
        @Override
        public List<RecordSummary> sourceRecords(HistorySource source, int demographicNo) {
            return jdbc.query("SELECT ID, formCreated, formEdited FROM " + source.relations().get("record").table() + " WHERE demographic_no = ?",
                    (row, index) -> new RecordSummary(new RecordRef(source.key(), row.getInt(1)), null, row.getTimestamp(2).toLocalDateTime(),
                            row.getTimestamp(3).toLocalDateTime(), null, null, "carlos", null, false), demographicNo);
        }
    };

    @Override
    protected Object getServiceBean() {
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("101");
        when(mockLoggedInInfo.getSession()).thenReturn(mockServletRequest.getSession());
        Secuserrole role = new Secuserrole();
        role.setProviderNo("101");
        role.setRoleName("doctor");
        when(mockRoleDao.findActiveByProviderNo("101")).thenReturn(List.of(role));

        registerMock(SecObjPrivilegeDao.class, mockPrivilegeDao);
        List<SecObjPrivilege> privileges = List.of(
                privilege(FORMS_OBJECT, "r"), privilege(FORMS_OBJECT + "$1", "o"), privilege("_form", "r"), privilege("_demographic", "r"),
                privilege("_form$3", "o"));
        when(mockPrivilegeDao.findByObjectNames(any())).thenAnswer(invocation -> {
            Collection<String> names = invocation.getArgument(0);
            return privileges.stream().filter(p -> names.contains(p.getId().getObjectName())).toList();
        });

        SecurityInfoManagerImpl security = new SecurityInfoManagerImpl();
        injectDependency(security, "secUserRoleDao", mockRoleDao);
        injectDependency(security, "secRoleDao", mockSecRoleDao);
        FormsService service = new FormsService(mockFormsManager,
                new ChartHistory(site, site.availability(), site, new FormAccess(security), site.registry, site.merges));
        injectDependency(service, "securityInfoManager", security);
        return service;
    }

    @Override
    protected List<Object> additionalServerProviders() {
        return List.of(new SecurityExceptionMapper());
    }

    @BeforeEach
    void setUpFormDatabase() throws SQLException {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:forms-authz-" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false");
        database = dataSource.getConnection();
        registerMock(DataSource.class, dataSource);
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("CREATE TABLE formGrowth0_36 (ID INT, demographic_no INT, formCreated DATE, formEdited TIMESTAMP)");
        jdbc.update("INSERT INTO formGrowth0_36 VALUES (?, ?, CURRENT_DATE, CURRENT_TIMESTAMP)", 11, 1);
        jdbc.update("INSERT INTO formGrowth0_36 VALUES (?, ?, CURRENT_DATE, CURRENT_TIMESTAMP)", 22, 2);
        jdbc.update("INSERT INTO formGrowth0_36 VALUES (?, ?, CURRENT_DATE, CURRENT_TIMESTAMP)", 33, 3);
        site.register("Synthetic encounter form", "../form/formgrowth0_36.jsp?demographic_no=", "formGrowth0_36", 1);
    }

    @AfterEach
    void closeFormDatabase() throws SQLException {
        if (database != null) {
            database.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "01", "001", "+1"})
    @DisplayName("should deny every numeric spelling of a patient with a no-rights rule")
    void shouldDenyCompletedForms_whenPatientSpecificRuleOverridesGeneralRead(String patientId) {
        try (RestTestResponse response = request().path("/forms/" + patientId + "/completedEncounterForms").get()) {
            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.readEntity(String.class))
                    .contains("\"code\":\"SECURITY_ERROR\"")
                    .doesNotContain("Synthetic");
        }
        verifyNoInteractions(mockFormsManager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2", "02", "002"})
    @DisplayName("should return only the authorized patient's forms for canonical and leading-zero paths")
    void shouldReturnCompletedForms_whenPatientHasGeneralReadWithoutAnOverride(String patientId) {
        try (RestTestResponse response = request().path("/forms/" + patientId + "/completedEncounterForms").get()) {
            assertThat(response.getStatus()).isEqualTo(200);
            FormListTo1 forms = response.readEntity(FormListTo1.class);
            assertThat(forms.getList()).singleElement().satisfies(form -> {
                assertThat(form.getDemographicNo()).isEqualTo(2);
                assertThat(form.getFormId()).isEqualTo(22);
                assertThat(form.getName()).isEqualTo("Synthetic encounter form");
            });
            assertThat(forms.getProblems()).isEmpty();
        }
    }

    @Test
    void shouldDenyCompletedForms_whenFormsOfPatientAreClosed() {
        try (RestTestResponse response = request().path("/forms/3/completedEncounterForms").get()) {
            assertThat(response.getStatus()).isEqualTo(403);
        }
    }

    /** Each number of a merged patient has its own latest record, and a record can only be opened with its own number. */
    @Test
    void shouldListFormsOfEarlierNumbers_whenThePatientWasMerged() {
        jdbc.update("INSERT INTO formGrowth0_36 VALUES (?, ?, CURRENT_DATE, CURRENT_TIMESTAMP)", 44, 4);
        jdbc.update("INSERT INTO formGrowth0_36 VALUES (?, ?, CURRENT_DATE, DATEADD('DAY', -1, CURRENT_TIMESTAMP))", 43, 4);
        site.merged.put(2, List.of(4));
        site.merged.put(5, List.of(4));

        try (RestTestResponse both = request().path("/forms/2/completedEncounterForms").get();
             RestTestResponse earlier = request().path("/forms/5/completedEncounterForms").get()) {
            FormListTo1 forms = both.readEntity(FormListTo1.class);
            assertThat(forms.getList()).extracting(FormTo1::getDemographicNo, FormTo1::getFormId).containsExactlyInAnyOrder(tuple(2, 22), tuple(4, 44));
            assertThat(forms.getProblems()).isEmpty();
            assertThat(earlier.readEntity(FormListTo1.class).getList()).extracting(FormTo1::getFormId).containsExactly(44);
        }
    }

    /** Number 1 is closed by the right of this service and 3 by the right of the forms. */
    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void shouldSayThatFormsAreMissing_whenAnEarlierNumberIsClosed(int closed) {
        site.merged.put(2, List.of(closed));

        try (RestTestResponse response = request().path("/forms/2/completedEncounterForms").get()) {
            FormListTo1 forms = response.readEntity(FormListTo1.class);
            assertThat(forms.getList()).extracting(FormTo1::getFormId).containsExactly(22);
            assertThat(forms.getProblems()).singleElement().asString().startsWith("Some saved forms of this patient are not shown here").doesNotContain("Synthetic");
        }
    }

    @Test
    void shouldSayWhatIsMissing_whenOneRelationCannotBeRead() {
        site.register("Damaged", "../form/formchf.jsp?demographic_no=", "formchf", 2);

        try (RestTestResponse response = request().path("/forms/2/completedEncounterForms").get()) {
            FormListTo1 forms = response.readEntity(FormListTo1.class);
            assertThat(forms.getList()).extracting(FormTo1::getName).containsExactly("Synthetic encounter form");
            assertThat(forms.getProblems()).singleElement().asString().startsWith("Damaged: ").contains("There may be records that are not listed");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-number", "2147483648"})
    @DisplayName("should reject malformed or overflowing patient IDs before reading forms")
    void shouldRejectCompletedForms_whenPatientIdCannotBindToAnInteger(String patientId) {
        try (RestTestResponse response = request().path("/forms/" + patientId + "/completedEncounterForms").get()) {
            assertThat(response.getStatus()).isEqualTo(404);
        }
        verifyNoInteractions(mockFormsManager, mockRoleDao, mockPrivilegeDao);
    }

    private static SecObjPrivilege privilege(String objectName, String right) {
        SecObjPrivilege privilege = new SecObjPrivilege();
        privilege.setId(new SecObjPrivilegePrimaryKey("doctor", objectName));
        privilege.setPrivilege(right);
        privilege.setPriority(0);
        return privilege;
    }
}
