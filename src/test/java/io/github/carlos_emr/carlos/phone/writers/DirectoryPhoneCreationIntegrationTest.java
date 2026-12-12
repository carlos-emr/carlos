/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.writers;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.PMmodule.utility.ProgramAccessCache;
import io.github.carlos_emr.carlos.PMmodule.web.admin.ProgramManager2Action;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.web.SitesManage2Action;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Execute the actual new-row actions without an enclosing test transaction. */
@Tag("integration")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DirectoryPhoneCreationIntegrationTest extends CarlosTestBase {
    @Autowired @Qualifier("dataSource") private DataSource source;
    @Autowired private SiteDao sites;
    @Autowired private ProgramManager programs;
    @Autowired private PlatformTransactionManager transactions;

    private static final String TYPED = "604=555-0100";
    private static final String STORED = "+16045550100";

    @ParameterizedTest
    @CsvSource({"site,false", "site,true", "program,false", "program,true"})
    void shouldShareTheInsertedPhysicalKeyAndRollbackWithItsOriginal(String table, boolean failArchive) throws Exception {
        var jdbc = new JdbcTemplate(source);
        String migration = Files.readString(Path.of("database/mysql/migration/common/V1.0.59.71__phone_number_columns_and_archive.sql"));
        String ddl = migration.substring(migration.indexOf("CREATE TABLE IF NOT EXISTS phone_number_original"));
        jdbc.execute(ddl.substring(0, ddl.indexOf(") ENGINE=") + 1));
        String name = "FAKE-" + UUID.randomUUID().toString().substring(0, 10);
        String idColumn = table.equals("site") ? "site_id" : "id";
        var savedKey = new java.util.concurrent.atomic.AtomicReference<String>();
        var archive = applicationContext.getAutowireCapableBeanFactory().createBean(PhoneOriginalDao.class);
        var boundary = mock(PhoneOriginalDao.class);
        doAnswer(call -> {
            List<PhoneOriginalRow> rows = call.getArgument(0);
            String key = call.getArgument(1);
            savedKey.set(key);
            assertThat(rows).singleElement().satisfies(row -> {
                assertThat(row.table()).isEqualTo(table);
                assertThat(row.rowKey()).isEqualTo(key);
                assertThat(row.before()).isEqualTo(TYPED);
                assertThat(row.after()).isEqualTo(STORED);
            });
            archive.save(rows, key);
            if (failArchive) {
                // A second insert violates the physical NOT NULL route constraint after the first succeeded.
                var invalid = new PhoneOriginalRow(null, null, "typo-fixed", table, "phone", key, TYPED, STORED, "A", null);
                archive.save(List.of(invalid), key);
            }
            return null;
        }).when(boundary).save(anyList(), anyString());

        try {
            if (failArchive) {
                assertThatThrownBy(() -> submit(table, name, boundary)).isInstanceOf(DataAccessResourceFailureException.class);
            } else {
                submit(table, name, boundary);
            }
            String key = savedKey.get();
            assertThat(key).isNotBlank();
            assertThat(jdbc.queryForList("select phone from " + table + " where " + idColumn + " = ? and name = ?",
                    String.class, Integer.valueOf(key), name)).isEqualTo(failArchive ? List.of() : List.of(STORED));
            assertThat(jdbc.queryForList("select value_after from phone_number_original where table_name = ? and row_key = ?",
                    String.class, table, key)).isEqualTo(failArchive ? List.of() : List.of(STORED));
            if ("program".equals(table)) {
                assertThat(jdbc.queryForList("select programId from programSignature where programName = ?", Integer.class, name))
                        .isEqualTo(failArchive ? List.of() : List.of(Integer.valueOf(key)));
            }
        } finally {
            if (savedKey.get() != null) {
                jdbc.update("delete from phone_number_original where table_name = ? and row_key = ?", table, savedKey.get());
            }
            if ("program".equals(table)) jdbc.update("delete from programSignature where programName = ?", name);
            jdbc.update("delete from " + table + " where name = ?", name);
        }
    }

    private void submit(String table, String name, PhoneOriginalDao archive) throws Exception {
        var req = new MockHttpServletRequest("POST", "/");
        var res = new MockHttpServletResponse();
        req.setParameter("method", "save");
        var actor = mock(LoggedInInfo.class);
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(actor), anyString(), eq("w"), (String) isNull())).thenReturn(true);
        var providers = mock(ProviderManager.class);
        var signer = new Provider();
        signer.setProviderNo("77");
        signer.setFirstName("FAKE");
        signer.setLastName("Signer");
        when(providers.getProvider("77")).thenReturn(signer);
        Map<Class<?>, Object> beans = new HashMap<>();
        beans.put(SecurityInfoManager.class, security);
        beans.put(SiteDao.class, sites);
        beans.put(ProviderSiteDao.class, applicationContext.getBean(ProviderSiteDao.class));
        beans.put(ProviderDao.class, applicationContext.getBean(ProviderDao.class));
        beans.put(PlatformTransactionManager.class, transactions);
        beans.put(PhoneOriginalDao.class, archive);
        beans.put(ProviderManager.class, providers);
        // Forward the two writes to the normal manager. Screen-render lookups use empty fixtures.
        var programWrites = mock(ProgramManager.class);
        doAnswer(i -> { programs.saveProgram(i.getArgument(0)); return null; }).when(programWrites).saveProgram(any());
        doAnswer(i -> { programs.saveProgramSignature(i.getArgument(0)); return null; }).when(programWrites).saveProgramSignature(any());
        beans.put(ProgramManager.class, programWrites);
        try (var spring = mockStatic(SpringUtils.class); var servlet = mockStatic(ServletActionContext.class);
                var session = mockStatic(LoggedInInfo.class); var audit = mockStatic(LogAction.class);
                var cache = mockStatic(ProgramAccessCache.class)) {
            spring.when(() -> SpringUtils.getBean(any(Class.class))).thenAnswer(i -> beans.computeIfAbsent(
                    i.getArgument(0, Class.class), k -> mock(k)));
            servlet.when(ServletActionContext::getRequest).thenReturn(req);
            servlet.when(ServletActionContext::getResponse).thenReturn(res);
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(req)).thenReturn(actor);
            if ("site".equals(table)) {
                var site = new Site();
                site.setName(name);
                site.setShortName(name.substring(0, 10));
                site.setBgColor("#aabbcc");
                site.setStatus((byte) 1);
                req.setParameter("site.phone", TYPED);
                var action = new SitesManage2Action();
                action.setSite(site);
                assertThat(action.execute()).isEqualTo("list");
            } else {
                var program = new Program();
                program.setName(name); program.setType(Program.SERVICE_TYPE);
                program.setProgramStatus(Program.PROGRAM_STATUS_ACTIVE); program.setMaxAllowed(1);
                req.setParameter("program.phone", TYPED); req.setParameter("program.facilityId", "1");
                req.setParameter("program.programStatus", "active"); req.setParameter("old_maxAllowed", "1");
                req.setParameter("old_name", ""); req.getSession().setAttribute("user", "77");
                var settings = spy(CarlosProperties.getInstance());
                doReturn(true).when(settings).isProgramsEnabled();
                try (var properties = mockStatic(CarlosProperties.class)) {
                    properties.when(CarlosProperties::getInstance).thenReturn(settings);
                    var action = spy(new ProgramManager2Action());
                    doReturn("Saved").when(action).getText(anyString(), anyString());
                    doReturn("edit").when(action).edit();
                    action.setProgram(program);
                    assertThat(action.execute()).isEqualTo("edit");
                }
            }
        }
    }
}
