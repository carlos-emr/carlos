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
package io.github.carlos_emr.carlos.demographic.cdsexport.cli;

import io.github.carlos_emr.carlos.demographic.cds.cli.CdsProcessPersistence;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.*;
import io.github.carlos_emr.carlos.commn.dao.CdsExportRunDao;
import io.github.carlos_emr.carlos.commn.dao.CdsExportEventDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDaoImpl;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDaoImpl;
import io.github.carlos_emr.carlos.daos.security.SecobjprivilegeDaoImpl;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDaoImpl;
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.catalog.InstalledForms;
import io.github.carlos_emr.carlos.form.engine.compiler.DefaultPackageCompiler;
import io.github.carlos_emr.carlos.form.engine.compiler.PackageCompiler;
import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.lifecycle.CapturedReportService;
import io.github.carlos_emr.carlos.form.engine.lifecycle.MessageComposer;
import io.github.carlos_emr.carlos.form.engine.report.PdfReportRenderer;
import io.github.carlos_emr.carlos.form.engine.store.ReportStoreComponents;
import io.github.carlos_emr.carlos.form.engine.store.SourceInventory;
import io.github.carlos_emr.carlos.managers.SecurityInfoManagerImpl;
import io.github.carlos_emr.carlos.db.FlywaySchemaValidator;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsJdbcAdmissionInitializer;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import jakarta.persistence.EntityManagerFactory;
import java.util.Properties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cache.CacheManager;
import org.springframework.cache.support.NoOpCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/** Dedicated foreground/status context; dispatcher starts are never invoked and both worker properties are forced false by bootstrap. */
@Configuration(proxyBeanMethods = false)
@Profile("cds-export-cli")
@EnableTransactionManagement(proxyTargetClass = true)
// The one HTML-to-PDF module prints the CDS data summaries; its beans are package-private.
@org.springframework.context.annotation.ComponentScan(
        basePackageClasses =
                io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfRenderService
                        .class)
@Import({
    CdsExportAuditPersister.class,
    io.github.carlos_emr.carlos.commn.dao.OscarLogDaoImpl.class,
    CdsExportSourceSnapshotService.class,
    io.github.carlos_emr.carlos.commn.dao.CdsExportSourceCatalogueDao.class,
    CdsExportSourceCatalogueReader.class,
    io.github.carlos_emr.carlos.commn.dao.CdsExportDataSummaryReadDao.class,
    CdsExportListedSourceReader.class,
    CdsExportDataSummaryOccurrenceService.class,
    CdsExportDataSummaryPdfService.class,
    // No eForm renderer bean here: a command-line process renders nothing, and its eForms carry
    // the "rendered form unavailable" note when it runs a job itself.
    io.github.carlos_emr.carlos.commn.dao.CdsExportEformRenderReadDao.class,
    CdsExportEformRenderService.class,
    CdsExportEformRenderingSourceReader.class,
    // The clinician's printed consultation letters and encounter forms beside their data summaries.
    io.github.carlos_emr.carlos.commn.dao.CdsExportPrintedFormReadDao.class,
    // The letter's stored signature is checked and decrypted as the chart's Print does it.
    io.github.carlos_emr.carlos.commn.dao.DigitalSignatureDaoImpl.class,
    io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDaoImpl.class,
    io.github.carlos_emr.carlos.managers.DigitalSignatureManagerImpl.class,
    CdsExportConsultationLetterComposer.class,
    // Compile the same approved packages as the chart, without a form lifecycle or any clinical operations.
    ReportStoreComponents.class,
    DeclaredContracts.class,
    DefaultExpressionCompiler.class,
    DefaultPackageCompiler.class,
    FormAccess.class,
    MessageComposer.class,
    PdfReportRenderer.class,
    CapturedReportService.class,
    CdsExportEngineFormComposer.class,
    CdsExportEncounterFormComposer.class,
    io.github.carlos_emr.carlos.commn.dao.CdsExportHospitalReportReadDao.class,
    CdsExportHospitalReportScopeSourceReader.class,
    CdsExportHospitalReportSourceReader.class,
    CdsExportHospitalReportCommentSourceReader.class,
    CdsExportHospitalReportSubClassSourceReader.class,
    CdsExportHospitalReportRouteSourceReader.class,
    CdsExportHospitalReportFileSourceReader.class,
    CdsExportHospitalReportOccurrenceService.class,
    io.github.carlos_emr.carlos.commn.dao.CtlDocumentDaoImpl.class,
    CdsExportDocumentSourceReader.class,
    CdsExportReportOccurrenceService.class,
    CdsExportDocumentFileSourceReader.class,
    CdsExportDocumentLinkSourceReader.class,
    CdsExportCareOccurrenceService.class,
    io.github.carlos_emr.carlos.commn.dao.MeasurementDaoImpl.class,
    CdsExportMeasurementSourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDaoImpl.class,
    CdsExportMeasurementExtensionSourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDaoImpl.class,
    CdsExportDeletedMeasurementSourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDaoImpl.class,
    CdsExportMeasurementTypeSourceReader.class,
    // Laboratory readings whose report is no longer linked to the chart, listed in the ReadMe.
    CdsExportUnlinkedLaboratoryReadingSourceReader.class,
    CdsExportNewCategoryOccurrenceService.class,
    CdsExportCategoryOccurrenceRegistry.class,
    CdsExportLaboratoryOccurrenceService.class,
    io.github.carlos_emr.carlos.commn.dao.CdsLaboratoryResultDao.class,
    CdsExportLaboratorySourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDaoImpl.class,
    CdsExportLaboratoryMessageSourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDaoImpl.class,
    CdsExportLaboratoryInfoSourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDaoImpl.class,
    CdsExportLaboratoryRoutingSourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.CdsExportReviewerReadDao.class,
    CdsExportLaboratoryReviewerSourceReader.class,
    CdsExportDocumentRouteSourceReader.class,
    CdsExportDocumentReviewSourceReader.class,
    CdsExportDocumentExtraReviewerSourceReader.class,
    io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDisclosurePolicyService
            .class,
    CdsExportImportOptionsSourceReader.class,
    CdsExportPersonalContactProjectionService.class,
    CdsExportPharmacyProjectionService.class,
    io.github.carlos_emr.carlos.commn.dao.ContactDaoImpl.class,
    io.github.carlos_emr.carlos.commn.dao.DemographicContactDaoImpl.class,
    io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDaoImpl.class,
    io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDaoImpl.class,
    CdsExportContactSourceReader.class,
    CdsExportDemographicContactSourceReader.class,
    CdsExportPharmacyLinkSourceReader.class,
    CdsExportPharmacySourceReader.class,
    CdsExportDemographicPhoneProjectionService.class,
    CdsExportEnrolmentProjectionService.class,
    CdsExportClinicalZoneService.class,
    CdsExportClinicalZoneSourceReader.class,
    CdsExportAppointmentOccurrenceService.class,
    CdsExportImmunizationOccurrenceService.class,
    CdsExportImmunizationCaptureValidator.class,
    io.github.carlos_emr.carlos.commn.dao.PreventionExtDaoImpl.class,
    CdsExportImmunizationSourceReader.class,
    CdsExportImmunizationExtSourceReader.class,
    CdsExportImmunizationPrecisionSourceReader.class,
    CdsExportScreeningSourceReader.class,
    CdsExportScreeningExtSourceReader.class,
    CdsExportScreeningPrecisionSourceReader.class,
    CdsExportScreeningOccurrenceService.class,
    io.github.carlos_emr.carlos.commn.dao.DxresearchDAOImpl.class,
    io.github.carlos_emr.carlos.commn.dao.EpisodeDaoImpl.class,
    CdsExportDiseaseRegistrySourceReader.class,
    CdsExportDiseaseRegistryPrecisionSourceReader.class,
    CdsExportEpisodeSourceReader.class,
    CdsExportDiagnosisCodeReferenceSourceReader.class,
    CdsExportProblemRegistryOccurrenceService.class,
    CdsExportPreventionConfigurationLoader.class,
    CdsExportPreventionSnapshotService.class,
    CdsExportPreventionConfigurationSourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.PreventionDaoImpl.class,
    CdsExportPreventionAccessService.class,
    CdsExportPreventionScopeSourceReader.class,
    CdsExportPreventionClassificationService.class,
    CdsExportPreventionConfigurationService.class,
    io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDaoImpl.class,
    io.github.carlos_emr.carlos.commn.dao.CVCMappingDaoImpl.class,
    CdsExportCvcImmunizationSourceReader.class,
    CdsExportCvcMappingSourceReader.class,
    io.github.carlos_emr.carlos.demographic.cds.security.CdsFreshAuthorizationReadAspect.class,
    CdsExportRunDao.class,
    CdsExportEventDao.class,
    io.github.carlos_emr.carlos.commn.dao.CdsExportAttemptDao.class,
    io.github.carlos_emr.carlos.commn.dao.CdsExportHeldPatientDao.class,
    io.github.carlos_emr.carlos.commn.dao.DemographicDaoImpl.class,
    SecurityDaoImpl.class,
    ProviderDaoImpl.class,
    SecObjPrivilegeDaoImpl.class,
    SecRoleDaoImpl.class,
    SecobjprivilegeDaoImpl.class,
    SecuserroleDaoImpl.class,
    SecurityInfoManagerImpl.class,
    CdsExportNoteExtensionSourceReader.class,
    CdsExportNoteLinkSourceReader.class,
    CdsExportHistoryOccurrenceService.class,
    CdsExportHistoryInventoryService.class,
    CdsExportNoteRevisionInventoryService.class,
    CdsExportNoteIssueLinkSourceReader.class,
    CdsExportCaseIssueSourceReader.class,
    CdsExportIssueCatalogueSourceReader.class,
    io.github.carlos_emr.carlos.casemgmt.dao.IssueDAOImpl.class,
    io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteExtDAOImpl.class,
    io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAOImpl.class,
    CdsExportNoteSourceReader.class,
    CdsExportNoteScopeProjectionService.class,
    CdsExportDocumentProgramScopeService.class,
    CdsExportConfigurationService.class,
    CdsExportAccessService.class,
    io.github.carlos_emr.carlos.casemgmt.dao.CdsExportNoteAccessDao.class,
    CdsExportLedgerService.class,
    io.github.carlos_emr.carlos.demographic.cdsexport.engine.CdsExportClinicalEngine.class,
    CdsExportEngineRegistry.class,
    CdsExportExecutionService.class,
    CdsExportService.class,
    CdsExportStagingFactory.class,
    CdsExportSelectionFileService.class,
    CdsExportSelectionService.class,
    // Groups the selection by Merge Records (charts linked by it are one patient file).
    io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportMergeGroupPlanner.class,
    CdsExportNativeCaptureService.class,
    CdsExportDemographicSourceReader.class,
    CdsExportCohortService.class,
    io.github.carlos_emr.carlos.commn.dao.DemographicMergedDaoImpl.class,
    CdsExportDemographicMergeSourceReader.class,
    // The Merge Records privilege row of every chart (merge_privileges, under Demographics).
    io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportMergePrivilegeSourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.DemographicArchiveDaoImpl.class,
    CdsExportDemographicArchiveSourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.DemographicExtDaoImpl.class,
    io.github.carlos_emr.carlos.commn.dao.DemographicCustDaoImpl.class,
    CdsExportDemographicExtSourceReader.class,
    CdsExportDemographicCustSourceReader.class,
    CdsExportAllergySourceReader.class,
    CdsExportMedicationSourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.DrugReasonDaoImpl.class,
    CdsExportMedicationReasonSourceReader.class,
    CdsExportDrugReferenceSourceReader.class,
    CdsExportDrugReferenceProjectionService.class,
    CdsExportDrugReferenceLookupService.class,
    CdsExportPrescriptionSourceReader.class,
    CdsExportPrescriptionOccurrenceService.class,
    io.github.carlos_emr.carlos.commn.dao.PartialDateDaoImpl.class,
    CdsExportPartialDateSourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.CdsImportFieldDao.class,
    io.github.carlos_emr.carlos.commn.dao.CdsImportUnitDao.class,
    io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao.class,
    io.github.carlos_emr.carlos.commn.dao.CdsImportDependencyDao.class,
    io.github.carlos_emr.carlos.commn.dao.CdsImportPatientDao.class,
    CdsExportRetainedFieldSourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.CdsImportFileDao.class,
    io.github.carlos_emr.carlos.commn.dao.CdsImportFileReferenceDao.class,
    CdsExportRetainedFileSourceReader.class,
    CdsExportRetainedFileReferenceSourceReader.class,
    CdsExportRetainedUnitSourceReader.class,
    CdsExportRetainedPreparationSourceReader.class,
    CdsExportRetainedDependencySourceReader.class,
    CdsExportRetainedPatientSourceReader.class,
    CdsExportRetainedPayloadService.class,
    CdsExportRetainedValuesService.class,
    CdsExportRetainedPreparationReader.class,
    CdsExportClinicalOccurrenceService.class,
    CdsExportDemographicOccurrenceService.class,
    CdsExportPatientInventoryService.class,
    CdsExportPatientDocumentService.class,
    CdsExportPackageInventoryService.class,
    CdsExportPatientFileBindingService.class,
    CdsExportChartAdoptionService.class,
    CdsExportClinicalPackageService.class,
    CdsExportDisclosureScopeService.class,
    CdsExportDeliveryService.class,
    CdsExportPublicationService.class,
    CdsExportArtifactService.class,
    CdsExportRetentionService.class,
    CdsExportImplementationIdentityService.class,
    CdsExportActivePlanService.class,
    CdsExportClinicalJobService.class,
    io.github.carlos_emr.carlos.commn.dao.CdsImportRunDao.class,
    CdsExportRetainedRunSourceReader.class,
    CdsExportRetainedIndexService.class,
    io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDaoImpl.class,
    CdsExportAppointmentSourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDaoImpl.class,
    CdsExportAppointmentStatusSourceReader.class,
    io.github.carlos_emr.carlos.commn.dao.LookupListItemDaoImpl.class,
    CdsExportAppointmentReasonCodeSourceReader.class,
    CdsExportPublicProviderSourceReader.class,
    CdsExportNativeRowReceiptReader.class,
    CdsExportRetainedReceiptVerificationService.class,
    io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDaoImpl.class,
    CdsExportAppointmentArchiveSourceReader.class,
    CdsExportDemographicProjectionService.class
})
public class CdsExportCliSpringConfiguration {
    /** All foreground consumers must use the catalogue that can only verify the site's existing inventory. */
    @Bean
    @Primary
    public FormCatalog formCatalog(PackageCompiler compiler, SourceInventory sources,
            @Qualifier("cdsExportProperties") Properties properties) {
        return InstalledForms.readOnly(compiler, sources, properties.getProperty("carlos.forms.root"),
                properties.getProperty("billregion", ""));
    }

    @Bean
    public io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAOImpl
            caseManagementIssueDAO() {
        return new io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAOImpl();
    }

    @Bean
    public io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAOImpl
            caseManagementNoteDAO() {
        return new io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAOImpl();
    }

    // The web context also has a merged-document DAO; export requires the exact-patient owner in
    // both transports.
    @Bean
    public io.github.carlos_emr.carlos.commn.dao.DocumentDaoImpl documentDaoImpl() {
        return new io.github.carlos_emr.carlos.commn.dao.DocumentDaoImpl();
    }

    @Bean
    public io.github.carlos_emr.carlos.commn.dao.DrugDaoImpl drugDao() {
        return new io.github.carlos_emr.carlos.commn.dao.DrugDaoImpl();
    }

    @Bean
    public io.github.carlos_emr.carlos.commn.dao.PrescriptionDaoImpl prescriptionDaoImpl() {
        return new io.github.carlos_emr.carlos.commn.dao.PrescriptionDaoImpl();
    }

    @Bean
    public io.github.carlos_emr.carlos.commn.dao.AllergyDaoImpl allergyDao() {
        return new io.github.carlos_emr.carlos.commn.dao.AllergyDaoImpl();
    }

    @Bean
    public CacheManager cacheManager() {
        return new NoOpCacheManager();
    }

    @Bean(destroyMethod = "close")
    public CarlosDataSource dataSource(
            @Qualifier("cdsExportProperties") Properties properties) {
        return CdsProcessPersistence.dataSource(properties);
    }

    @Bean
    public FlywaySchemaValidator cdsCliSchemaGate(
            CarlosDataSource source,
            @Qualifier("cdsExportProperties") Properties properties) {
        return CdsProcessPersistence.schemaGate(source, properties);
    }

    @Bean(initMethod = "initialize")
    @DependsOn("cdsCliSchemaGate")
    public CdsJdbcAdmissionInitializer cdsCliAdmissionInitializer(
            CarlosDataSource source) {
        return CdsProcessPersistence.admissionInitializer(source);
    }

    @Bean(name = "entityManagerFactory")
    @DependsOn("cdsCliAdmissionInitializer")
    public LocalContainerEntityManagerFactoryBean entityManagerFactory(
            CarlosDataSource source,
            @Qualifier("cdsExportProperties") Properties properties) {
        return CdsProcessPersistence.entityManagerFactory(source, properties);
    }

    @Bean
    public PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
        return CdsProcessPersistence.transactionManager(factory);
    }
}
