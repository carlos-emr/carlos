/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import javax.xml.namespace.QName;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.annotation.XmlElementDecl;
import jakarta.xml.bind.annotation.XmlRegistry;
import jakarta.xml.bind.annotation.adapters.CollapsedStringAdapter;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;


/**
 * Creates the classes of this package and the {@link JAXBElement} wrappers of the elements that
 * need one. A JAXB context built from the package name finds the classes through this factory.
 */
@XmlRegistry
public class ObjectFactory {

    private static final QName _PhoneNumberPhoneNumber_QNAME = new QName("cds_dt", "phoneNumber");
    private static final QName _PhoneNumberExtension_QNAME = new QName("cds_dt", "extension");
    private static final QName _PhoneNumberAreaCode_QNAME = new QName("cds_dt", "areaCode");
    private static final QName _PhoneNumberNumber_QNAME = new QName("cds_dt", "number");
    private static final QName _PhoneNumberExchange_QNAME = new QName("cds_dt", "exchange");

    public ObjectFactory() {
    }

    public Demographics createDemographics() {
        return new Demographics();
    }

    public ReportsReceived createReportsReceived() {
        return new ReportsReceived();
    }

    public ResidualInformation createResidualInformation() {
        return new ResidualInformation();
    }

    public PersonNameStandard createPersonNameStandard() {
        return new PersonNameStandard();
    }

    public PersonNameStandard.OtherNames createPersonNameStandardOtherNames() {
        return new PersonNameStandard.OtherNames();
    }

    public PersonNameStandard.LegalName createPersonNameStandardLegalName() {
        return new PersonNameStandard.LegalName();
    }

    public OmdCds createOmdCds() {
        return new OmdCds();
    }

    public PatientRecord createPatientRecord() {
        return new PatientRecord();
    }

    public DateFullOrPartial createDateFullOrPartial() {
        return new DateFullOrPartial();
    }

    public HealthCard createHealthCard() {
        return new HealthCard();
    }

    public Address createAddress() {
        return new Address();
    }

    public PhoneNumber createPhoneNumber() {
        return new PhoneNumber();
    }

    public Demographics.Contact createDemographicsContact() {
        return new Demographics.Contact();
    }

    public Demographics.PrimaryPhysician createDemographicsPrimaryPhysician() {
        return new Demographics.PrimaryPhysician();
    }

    public ReportContent createReportContent() {
        return new ReportContent();
    }

    public PersonNameSimple createPersonNameSimple() {
        return new PersonNameSimple();
    }

    public ReportsReceived.OBRContent createReportsReceivedOBRContent() {
        return new ReportsReceived.OBRContent();
    }

    public TransactionInformation createTransactionInformation() {
        return new TransactionInformation();
    }

    public AddressStructured createAddressStructured() {
        return new AddressStructured();
    }

    public Code createCode() {
        return new Code();
    }

    public DrugMeasure createDrugMeasure() {
        return new DrugMeasure();
    }

    public EnrollmentInfo createEnrollmentInfo() {
        return new EnrollmentInfo();
    }

    public PersonNameSimpleWithMiddleName createPersonNameSimpleWithMiddleName() {
        return new PersonNameSimpleWithMiddleName();
    }

    public PostalZipCode createPostalZipCode() {
        return new PostalZipCode();
    }

    public YnIndicator createYnIndicator() {
        return new YnIndicator();
    }

    public YnIndicatorAndBlank createYnIndicatorAndBlank() {
        return new YnIndicatorAndBlank();
    }

    public SmokingStatus createSmokingStatus() {
        return new SmokingStatus();
    }

    public SmokingPacks createSmokingPacks() {
        return new SmokingPacks();
    }

    public Weight createWeight() {
        return new Weight();
    }

    public Height createHeight() {
        return new Height();
    }

    public WaistCircumference createWaistCircumference() {
        return new WaistCircumference();
    }

    public BloodPressure createBloodPressure() {
        return new BloodPressure();
    }

    public DiabetesComplicationScreening createDiabetesComplicationScreening() {
        return new DiabetesComplicationScreening();
    }

    public DiabetesMotivationalCounselling createDiabetesMotivationalCounselling() {
        return new DiabetesMotivationalCounselling();
    }

    public DiabetesSelfManagementCollaborative createDiabetesSelfManagementCollaborative() {
        return new DiabetesSelfManagementCollaborative();
    }

    public DiabetesSelfManagementChallenges createDiabetesSelfManagementChallenges() {
        return new DiabetesSelfManagementChallenges();
    }

    public DiabetesEducationalSelfManagement createDiabetesEducationalSelfManagement() {
        return new DiabetesEducationalSelfManagement();
    }

    public HypoglycemicEpisodes createHypoglycemicEpisodes() {
        return new HypoglycemicEpisodes();
    }

    public SelfMonitoringBloodGlucose createSelfMonitoringBloodGlucose() {
        return new SelfMonitoringBloodGlucose();
    }

    public ResidualInformation.DataElement createResidualInformationDataElement() {
        return new ResidualInformation.DataElement();
    }

    public PersonNameStandard.OtherNames.OtherName createPersonNameStandardOtherNamesOtherName() {
        return new PersonNameStandard.OtherNames.OtherName();
    }

    public PersonNameStandard.LegalName.FirstName createPersonNameStandardLegalNameFirstName() {
        return new PersonNameStandard.LegalName.FirstName();
    }

    public PersonNameStandard.LegalName.LastName createPersonNameStandardLegalNameLastName() {
        return new PersonNameStandard.LegalName.LastName();
    }

    public PersonNameStandard.LegalName.OtherName createPersonNameStandardLegalNameOtherName() {
        return new PersonNameStandard.LegalName.OtherName();
    }

    @XmlElementDecl(namespace = "cds_dt", name = "phoneNumber", scope = PhoneNumber.class)
    public JAXBElement<String> createPhoneNumberPhoneNumber(String value) {
        return new JAXBElement<>(_PhoneNumberPhoneNumber_QNAME, String.class, PhoneNumber.class, value);
    }

    @XmlElementDecl(namespace = "cds_dt", name = "extension", scope = PhoneNumber.class)
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    public JAXBElement<String> createPhoneNumberExtension(String value) {
        return new JAXBElement<>(_PhoneNumberExtension_QNAME, String.class, PhoneNumber.class, value);
    }

    @XmlElementDecl(namespace = "cds_dt", name = "areaCode", scope = PhoneNumber.class)
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    public JAXBElement<String> createPhoneNumberAreaCode(String value) {
        return new JAXBElement<>(_PhoneNumberAreaCode_QNAME, String.class, PhoneNumber.class, value);
    }

    @XmlElementDecl(namespace = "cds_dt", name = "number", scope = PhoneNumber.class)
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    public JAXBElement<String> createPhoneNumberNumber(String value) {
        return new JAXBElement<>(_PhoneNumberNumber_QNAME, String.class, PhoneNumber.class, value);
    }

    @XmlElementDecl(namespace = "cds_dt", name = "exchange", scope = PhoneNumber.class)
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    public JAXBElement<String> createPhoneNumberExchange(String value) {
        return new JAXBElement<>(_PhoneNumberExchange_QNAME, String.class, PhoneNumber.class, value);
    }

}
