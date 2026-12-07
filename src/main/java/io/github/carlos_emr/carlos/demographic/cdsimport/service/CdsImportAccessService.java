/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderFacilityDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.command.CdsImportCommand;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportActorDto;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsImportJobDto;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Date;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reconstructs and reauthorizes explicit operator/provider scopes at each durable write boundary. */
@Service
public class CdsImportAccessService {
    private final SecurityInfoManager security;
    private final CdsImportConfigurationService configuration;
    private final CdsCourseService courses;
    private final CdsProgramContextService programs;
    private final ProviderDao providers;
    private final SecurityDao accounts;
    private final ProviderFacilityDao memberships;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    public CdsImportAccessService(SecurityInfoManager security, CdsImportConfigurationService configuration,
            CdsCourseService courses, CdsProgramContextService programs, ProviderDao providers,
            SecurityDao accounts, ProviderFacilityDao memberships) {
        this.security = security;
        this.configuration = configuration;
        this.courses = courses;
        this.programs = programs;
        this.providers = Objects.requireNonNull(providers);
        this.accounts = Objects.requireNonNull(accounts);
        this.memberships = Objects.requireNonNull(memberships);
    }

    @Transactional(readOnly = true)
    public CdsImportActorDto webActor(LoggedInInfo supplied, CdsImportCommand command) {
        if (supplied == null || supplied.getLoggedInSecurity() == null
                || supplied.getLoggedInProviderNo() == null) deny();
        Security account = activeAccount(supplied.getLoggedInSecurity().getSecurityNo());
        if (!Objects.equals(account.getProviderNo(), supplied.getLoggedInProviderNo())) deny();
        String operator = "web-" + account.getSecurityNo();
        if (!Objects.equals(command.providerNo(), account.getProviderNo())) {
            configuration.requireDelegation(operator, command.providerNo(), command.facilityId(), command.programId());
        }
        CdsImportActorDto actor = new CdsImportActorDto(operator, command.providerNo(), account.getProviderNo(),
                account.getSecurityNo(), command.facilityId(), command.programId());
        context(actor, command, null);
        return actor;
    }

    /** Caller supplies an independently verified root-owned delegation ticket, never an arbitrary username. */
    @Transactional(readOnly = true)
    public CdsImportActorDto delegatedActor(String verifiedOperator, CdsImportCommand command) {
        configuration.requireDelegation(verifiedOperator, command.providerNo(), command.facilityId(), command.programId());
        CdsImportActorDto actor = new CdsImportActorDto(verifiedOperator, command.providerNo(), null, null,
                command.facilityId(), command.programId());
        context(actor, command, null);
        return actor;
    }

    @Transactional(readOnly = true)
    public LoggedInInfo context(CdsImportActorDto actor, CdsImportCommand command, Integer target) {
        if (actor == null || !Objects.equals(actor.providerNo(), command.providerNo())
                || !Objects.equals(actor.facilityId(), command.facilityId())
                || !Objects.equals(actor.programId(), command.programId())) deny();
        configuration.requireSource(command.sourceNamespace(), command.sourceProfile());
        Security account = actor.securityNo() == null ? null : activeAccount(actor.securityNo());
        if (account != null) {
            if (!Objects.equals(account.getProviderNo(), actor.operatorProviderNo())
                    || !Objects.equals(actor.operator(), "web-" + account.getSecurityNo())) deny();
            if (!Objects.equals(actor.providerNo(), actor.operatorProviderNo())) {
                configuration.requireDelegation(actor.operator(), actor.providerNo(), actor.facilityId(), actor.programId());
            }
        } else configuration.requireDelegation(actor.operator(), actor.providerNo(), actor.facilityId(), actor.programId());

        // A historical clinical migration is an explicit administrative capability. Ordinary
        // demographic editing alone cannot authorize writes to prescriptions, labs and notes.
        if (account != null) requireImportPrivilege(providerContext(actor.operatorProviderNo(), actor.facilityId(), account));

        LoggedInInfo effective = providerContext(actor.providerNo(), actor.facilityId(), account);
        requirePrivileges(effective, command.mergeExisting(), target);
        if (account != null && !Objects.equals(actor.operatorProviderNo(), actor.providerNo())) {
            requirePrivileges(providerContext(actor.operatorProviderNo(), actor.facilityId(), account), command.mergeExisting(), target);
        }
        if (command.synthetic()) courses.requireCopy(actor, command);
        if (actor.programId() != null && !command.synthetic()) {
            var program = programs.metadata(actor.programId());
            if (program == null
                    || !io.github.carlos_emr.carlos.utility.CdsImportKeys.asciiKeyword("active", program.status())
                    || (actor.facilityId() != null && !Objects.equals(program.facilityId(), actor.facilityId()))) deny();
            if (!programs.member(actor.providerNo(), actor.programId())) deny();
        }
        effective.setInitiatingCode("CdsImport/" + actor.operator());
        effective.setIp(actor.securityNo() == null ? "cli/delegated" : "web/import-worker");
        return effective;
    }

    @Transactional(readOnly = true)
    public void requireView(LoggedInInfo supplied, CdsImportJobDto job) {
        if (supplied == null || supplied.getLoggedInSecurity() == null) deny();
        Security account = activeAccount(supplied.getLoggedInSecurity().getSecurityNo());
        if (!Objects.equals(account.getProviderNo(), supplied.getLoggedInProviderNo())) deny();
        LoggedInInfo current = providerContext(account.getProviderNo(),
                supplied.getCurrentFacility() == null ? null : supplied.getCurrentFacility().getId(), account);
        requireImportPrivilege(current);
        if (!Objects.equals(job.operator(), "web-" + account.getSecurityNo())
                && !security.hasPrivilegeReadOnly(current, "_admin", "w", null)) deny();
        requirePrivileges(current, false, null);
    }

    /** Administrative transfer/status requests recheck the current account and provider independently of session age. */
    @Transactional(readOnly = true)
    public void requireOperatorSession(LoggedInInfo supplied) {
        if (supplied == null || supplied.getLoggedInSecurity() == null) deny();
        Security account = activeAccount(supplied.getLoggedInSecurity().getSecurityNo());
        if (!Objects.equals(account.getProviderNo(), supplied.getLoggedInProviderNo())) deny();
        LoggedInInfo current = providerContext(account.getProviderNo(),
                supplied.getCurrentFacility() == null ? null : supplied.getCurrentFacility().getId(), account);
        requirePrivileges(current, false, null);
        requireImportPrivilege(current);
    }

    /** Case-management note/history categories that require {@code _eChart} read and chart program-domain checks. */
    public static final java.util.Set<String> CASE_MANAGEMENT_CATEGORIES = java.util.Set.of(
            "ClinicalNotes",
            "PersonalHistory",
            "FamilyHistory",
            "PastHealth",
            "ProblemList",
            "RiskFactors",
            "AlertsAndSpecialNeeds");

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private io.github.carlos_emr.carlos.casemgmt.dao.CdsExportNoteAccessDao noteAccessDao;

    /** Recheck the live account, requested patient and category read right for every clinical source-field read. */
    @Transactional(readOnly = true)
    public void requireClinicalRead(LoggedInInfo supplied, int demographicNo, String category) {
        requireClinicalReadContext(supplied, demographicNo, category);
    }

    /**
     * Verifies live account, patient lockout, site/team privacy, category read rights (role- and
     * patient-level), and {@code _eChart} + program-domain rights for case-management categories,
     * returning the verified live {@link LoggedInInfo} for per-field authorization (#6682, #6683, #6684).
     */
    @Transactional(readOnly = true)
    public LoggedInInfo requireClinicalReadContext(LoggedInInfo supplied, int demographicNo, String category) {
        if (supplied == null || supplied.getLoggedInSecurity() == null || demographicNo < 1) deny();
        final String object;
        try {
            object = io.github.carlos_emr.carlos.demographic.cds.security.CdsCategoryReadPermission.object(
                    io.github.carlos_emr.carlos.demographic.cds.contract.CdsCategory.fromWireName(category));
        } catch (IllegalArgumentException invalid) { throw new IllegalArgumentException("IMPORT_CATEGORY_INVALID"); }
        Security account = activeAccount(supplied.getLoggedInSecurity().getSecurityNo());
        if (!Objects.equals(account.getProviderNo(), supplied.getLoggedInProviderNo())) deny();
        LoggedInInfo current = providerContext(account.getProviderNo(),
                supplied.getCurrentFacility() == null ? null : supplied.getCurrentFacility().getId(), account);
        String patient = Integer.toString(demographicNo);
        if (!security.hasPrivilegeReadOnly(current, "_demographic", "r", null)
                || !security.hasPrivilegeReadOnly(current, "_demographic", "r", patient)
                || !security.hasPrivilegeReadOnly(current, object, "r", null)
                || !security.hasPrivilegeReadOnly(current, object, "r", patient)
                || !security.isAllowedAccessToPatientRecord(current, demographicNo)) deny();
        if (CASE_MANAGEMENT_CATEGORIES.contains(category)) {
            if (!security.hasPrivilegeReadOnly(current, "_eChart", "r", null)
                    || !security.hasPrivilegeReadOnly(current, "_eChart", "r", patient)) {
                throw new SecurityException("missing required sec object (_eChart)");
            }
            if (noteAccessDao != null && !noteAccessDao.canReadChart(current.getLoggedInProviderNo(), demographicNo)) {
                deny();
            }
        }
        enforcePatientPrivacyScope(current, demographicNo);
        return current;
    }

    /**
     * Checks whether the already-verified live actor holds read privilege (role-level and
     * patient-level) for every security object in {@code objects}.
     */
    public boolean hasClinicalReadObjects(LoggedInInfo current, int demographicNo, java.util.Set<String> objects) {
        if (current == null || demographicNo < 1 || objects == null || objects.isEmpty()) return false;
        String patient = Integer.toString(demographicNo);
        for (String object : objects) {
            if (!security.hasPrivilegeReadOnly(current, object, "r", null)
                    || !security.hasPrivilegeReadOnly(current, object, "r", patient)) {
                return false;
            }
        }
        return true;
    }

    private LoggedInInfo providerContext(String providerNo, Integer facilityId, Security account) {
        Provider provider = providers.getProvider(providerNo);
        if (provider == null || !"1".equals(provider.getStatus())) deny();
        LoggedInInfo context = new LoggedInInfo();
        context.setLoggedInProvider(provider);
        context.setLoggedInSecurity(account);
        if (facilityId != null) {
            // FacilityDao's cache infrastructure is outside this minimal CLI context.
            // Keep this fresh, single-key read without loading cached facility lists.
            Facility facility = entityManager.find(Facility.class, facilityId);
            if (facility == null) deny();
            if (memberships.countByProviderAndFacility(providerNo, facilityId) == 0) deny();
            context.setCurrentFacility(facility);
        }
        return context;
    }

    private Security activeAccount(Integer securityNo) {
        Security account = securityNo == null ? null : accounts.find(securityNo.intValue());
        // Local/remote lock flags configure login PIN checks; they are not account-disable flags.
        if (account == null || (Integer.valueOf(1).equals(account.getBExpireset())
                && account.getDateExpiredate() != null && account.getDateExpiredate().before(new Date()))) deny();
        return account;
    }

    private void requirePrivileges(LoggedInInfo actor, boolean merge, Integer target) {
        String patient = target == null ? null : target.toString();
        if (!security.hasPrivilegeReadOnly(actor, "_demographic", "w", patient)
                || (merge && !security.hasPrivilegeReadOnly(actor, "_demographic", "r", patient))
                || (target != null && !security.isAllowedAccessToPatientRecord(actor, target))) deny();
        if (target != null) {
            enforcePatientPrivacyScope(actor, target);
        }
    }

    private void enforcePatientPrivacyScope(LoggedInInfo actor, int demographicNo) {
        var allowed =
                io.github.carlos_emr.carlos.commn.ProviderScopeResolver.resolveAllowedProviderNos(
                        actor.getLoggedInProviderNo(),
                        object -> security.hasPrivilegeReadOnly(actor, object, "r", null),
                        io.github.carlos_emr.carlos.commn.IsPropertiesOn::isMultisitesEnable,
                        this::readActiveSitePeerProviders,
                        this::readTeamPeerProviders);
        if (allowed.isEmpty()) return;
        String patientProvider = readDemographicProviderNo(demographicNo);
        if (!io.github.carlos_emr.carlos.commn.ProviderScopeResolver.isProviderInScope(
                allowed, patientProvider)) deny();
    }

    @SuppressWarnings("unchecked")
    private java.util.Set<String> readActiveSitePeerProviders(String providerNo) {
        if (entityManager == null) return java.util.Set.of();
        var rows = entityManager.createNativeQuery(
                        "SELECT DISTINCT s.provider_no FROM providersite s "
                                + "JOIN site st ON st.site_id = s.site_id AND st.status = 1 "
                                + "JOIN providersite mine ON mine.site_id = s.site_id "
                                + "WHERE mine.provider_no = :provider")
                .setParameter("provider", providerNo)
                .getResultList();
        return extractStrings(rows);
    }

    @SuppressWarnings("unchecked")
    private java.util.Set<String> readTeamPeerProviders(String providerNo) {
        if (entityManager == null) return java.util.Set.of();
        var rows = entityManager.createNativeQuery(
                        "SELECT DISTINCT p.provider_no FROM provider p "
                                + "WHERE p.team IN (SELECT team FROM provider "
                                + "WHERE team IS NOT NULL AND team <> '' AND provider_no = :provider)")
                .setParameter("provider", providerNo)
                .getResultList();
        return extractStrings(rows);
    }

    private String readDemographicProviderNo(int demographicNo) {
        if (entityManager == null) return null;
        var rows = entityManager.createNativeQuery(
                        "SELECT provider_no FROM demographic WHERE demographic_no = :patient")
                .setParameter("patient", demographicNo)
                .setMaxResults(1)
                .getResultList();
        if (rows.isEmpty() || rows.getFirst() == null) return null;
        return String.valueOf(rows.getFirst()).trim();
    }

    private static java.util.Set<String> extractStrings(java.util.List<?> rows) {
        if (rows == null || rows.isEmpty()) return java.util.Set.of();
        var result = new java.util.LinkedHashSet<String>();
        for (Object row : rows) {
            if (row != null) {
                String value = String.valueOf(row).trim();
                if (!value.isEmpty()) result.add(value);
            }
        }
        return java.util.Set.copyOf(result);
    }

    private void requireImportPrivilege(LoggedInInfo actor) {
        if (!security.hasPrivilegeReadOnly(actor, "_admin", "w", null)
                && !security.hasPrivilegeReadOnly(actor, "_cds_import", "w", null)) {
            throw new SecurityException("CDS import administration privilege required");
        }
    }

    private static void deny() { throw new SecurityException("missing required sec object (_demographic)"); }
}
