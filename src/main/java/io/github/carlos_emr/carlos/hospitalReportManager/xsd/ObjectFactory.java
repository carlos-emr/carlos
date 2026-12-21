package io.github.carlos_emr.carlos.hospitalReportManager.xsd;

import javax.xml.namespace.QName;
import jakarta.xml.bind.JAXBElement;
import jakarta.xml.bind.annotation.XmlElementDecl;
import jakarta.xml.bind.annotation.XmlRegistry;
import jakarta.xml.bind.annotation.adapters.CollapsedStringAdapter;
import jakarta.xml.bind.annotation.adapters.XmlJavaTypeAdapter;


/**
 * This object contains factory methods for each 
 * Java content interface and Java element interface 
 * generated in the io.github.carlos_emr.carlos.hospitalReportManager.xsd package. 
 * <p>An ObjectFactory allows you to programmatically 
 * construct new instances of the Java representation 
 * for XML content. The Java representation of XML 
 * content can consist of schema derived interfaces 
 * and classes representing the binding of schema 
 * type definitions, element declarations and model 
 * groups.  Factory methods for each of these are 
 * provided in this class.
 * 
 */
@XmlRegistry
public class ObjectFactory {

    private static final QName _PhoneNumberPhoneNumber_QNAME = new QName("cds_dt", "phoneNumber");
    private static final QName _PhoneNumberExtension_QNAME = new QName("cds_dt", "extension");
    private static final QName _PhoneNumberAreaCode_QNAME = new QName("cds_dt", "areaCode");
    private static final QName _PhoneNumberNumber_QNAME = new QName("cds_dt", "number");
    private static final QName _PhoneNumberExchange_QNAME = new QName("cds_dt", "exchange");

    /**
     * Create a new ObjectFactory that can be used to create new instances of schema derived classes for package: io.github.carlos_emr.carlos.hospitalReportManager.xsd
     * 
     */
    public ObjectFactory() {
    }

    /**
     * Create an instance of {@link Demographics }
     * 
     * @return
     *     the new instance of {@link Demographics }
     */
    public Demographics createDemographics() {
        return new Demographics();
    }

    /**
     * Create an instance of {@link ReportsReceived }
     * 
     * @return
     *     the new instance of {@link ReportsReceived }
     */
    public ReportsReceived createReportsReceived() {
        return new ReportsReceived();
    }

    /**
     * Create an instance of {@link ResidualInformation }
     * 
     * @return
     *     the new instance of {@link ResidualInformation }
     */
    public ResidualInformation createResidualInformation() {
        return new ResidualInformation();
    }

    /**
     * Create an instance of {@link PersonNameStandard }
     * 
     * @return
     *     the new instance of {@link PersonNameStandard }
     */
    public PersonNameStandard createPersonNameStandard() {
        return new PersonNameStandard();
    }

    /**
     * Create an instance of {@link PersonNameStandard.OtherNames }
     * 
     * @return
     *     the new instance of {@link PersonNameStandard.OtherNames }
     */
    public PersonNameStandard.OtherNames createPersonNameStandardOtherNames() {
        return new PersonNameStandard.OtherNames();
    }

    /**
     * Create an instance of {@link PersonNameStandard.LegalName }
     * 
     * @return
     *     the new instance of {@link PersonNameStandard.LegalName }
     */
    public PersonNameStandard.LegalName createPersonNameStandardLegalName() {
        return new PersonNameStandard.LegalName();
    }

    /**
     * Create an instance of {@link OmdCds }
     * 
     * @return
     *     the new instance of {@link OmdCds }
     */
    public OmdCds createOmdCds() {
        return new OmdCds();
    }

    /**
     * Create an instance of {@link PatientRecord }
     * 
     * @return
     *     the new instance of {@link PatientRecord }
     */
    public PatientRecord createPatientRecord() {
        return new PatientRecord();
    }

    /**
     * Create an instance of {@link DateFullOrPartial }
     * 
     * @return
     *     the new instance of {@link DateFullOrPartial }
     */
    public DateFullOrPartial createDateFullOrPartial() {
        return new DateFullOrPartial();
    }

    /**
     * Create an instance of {@link HealthCard }
     * 
     * @return
     *     the new instance of {@link HealthCard }
     */
    public HealthCard createHealthCard() {
        return new HealthCard();
    }

    /**
     * Create an instance of {@link Address }
     * 
     * @return
     *     the new instance of {@link Address }
     */
    public Address createAddress() {
        return new Address();
    }

    /**
     * Create an instance of {@link PhoneNumber }
     * 
     * @return
     *     the new instance of {@link PhoneNumber }
     */
    public PhoneNumber createPhoneNumber() {
        return new PhoneNumber();
    }

    /**
     * Create an instance of {@link Demographics.Contact }
     * 
     * @return
     *     the new instance of {@link Demographics.Contact }
     */
    public Demographics.Contact createDemographicsContact() {
        return new Demographics.Contact();
    }

    /**
     * Create an instance of {@link Demographics.PrimaryPhysician }
     * 
     * @return
     *     the new instance of {@link Demographics.PrimaryPhysician }
     */
    public Demographics.PrimaryPhysician createDemographicsPrimaryPhysician() {
        return new Demographics.PrimaryPhysician();
    }

    /**
     * Create an instance of {@link ReportContent }
     * 
     * @return
     *     the new instance of {@link ReportContent }
     */
    public ReportContent createReportContent() {
        return new ReportContent();
    }

    /**
     * Create an instance of {@link PersonNameSimple }
     * 
     * @return
     *     the new instance of {@link PersonNameSimple }
     */
    public PersonNameSimple createPersonNameSimple() {
        return new PersonNameSimple();
    }

    /**
     * Create an instance of {@link ReportsReceived.OBRContent }
     * 
     * @return
     *     the new instance of {@link ReportsReceived.OBRContent }
     */
    public ReportsReceived.OBRContent createReportsReceivedOBRContent() {
        return new ReportsReceived.OBRContent();
    }

    /**
     * Create an instance of {@link TransactionInformation }
     * 
     * @return
     *     the new instance of {@link TransactionInformation }
     */
    public TransactionInformation createTransactionInformation() {
        return new TransactionInformation();
    }

    /**
     * Create an instance of {@link AddressStructured }
     * 
     * @return
     *     the new instance of {@link AddressStructured }
     */
    public AddressStructured createAddressStructured() {
        return new AddressStructured();
    }

    /**
     * Create an instance of {@link Code }
     * 
     * @return
     *     the new instance of {@link Code }
     */
    public Code createCode() {
        return new Code();
    }

    /**
     * Create an instance of {@link DrugMeasure }
     * 
     * @return
     *     the new instance of {@link DrugMeasure }
     */
    public DrugMeasure createDrugMeasure() {
        return new DrugMeasure();
    }

    /**
     * Create an instance of {@link EnrollmentInfo }
     * 
     * @return
     *     the new instance of {@link EnrollmentInfo }
     */
    public EnrollmentInfo createEnrollmentInfo() {
        return new EnrollmentInfo();
    }

    /**
     * Create an instance of {@link PersonNameSimpleWithMiddleName }
     * 
     * @return
     *     the new instance of {@link PersonNameSimpleWithMiddleName }
     */
    public PersonNameSimpleWithMiddleName createPersonNameSimpleWithMiddleName() {
        return new PersonNameSimpleWithMiddleName();
    }

    /**
     * Create an instance of {@link PostalZipCode }
     * 
     * @return
     *     the new instance of {@link PostalZipCode }
     */
    public PostalZipCode createPostalZipCode() {
        return new PostalZipCode();
    }

    /**
     * Create an instance of {@link YnIndicator }
     * 
     * @return
     *     the new instance of {@link YnIndicator }
     */
    public YnIndicator createYnIndicator() {
        return new YnIndicator();
    }

    /**
     * Create an instance of {@link YnIndicatorAndBlank }
     * 
     * @return
     *     the new instance of {@link YnIndicatorAndBlank }
     */
    public YnIndicatorAndBlank createYnIndicatorAndBlank() {
        return new YnIndicatorAndBlank();
    }

    /**
     * Create an instance of {@link SmokingStatus }
     * 
     * @return
     *     the new instance of {@link SmokingStatus }
     */
    public SmokingStatus createSmokingStatus() {
        return new SmokingStatus();
    }

    /**
     * Create an instance of {@link SmokingPacks }
     * 
     * @return
     *     the new instance of {@link SmokingPacks }
     */
    public SmokingPacks createSmokingPacks() {
        return new SmokingPacks();
    }

    /**
     * Create an instance of {@link Weight }
     * 
     * @return
     *     the new instance of {@link Weight }
     */
    public Weight createWeight() {
        return new Weight();
    }

    /**
     * Create an instance of {@link Height }
     * 
     * @return
     *     the new instance of {@link Height }
     */
    public Height createHeight() {
        return new Height();
    }

    /**
     * Create an instance of {@link WaistCircumference }
     * 
     * @return
     *     the new instance of {@link WaistCircumference }
     */
    public WaistCircumference createWaistCircumference() {
        return new WaistCircumference();
    }

    /**
     * Create an instance of {@link BloodPressure }
     * 
     * @return
     *     the new instance of {@link BloodPressure }
     */
    public BloodPressure createBloodPressure() {
        return new BloodPressure();
    }

    /**
     * Create an instance of {@link DiabetesComplicationScreening }
     * 
     * @return
     *     the new instance of {@link DiabetesComplicationScreening }
     */
    public DiabetesComplicationScreening createDiabetesComplicationScreening() {
        return new DiabetesComplicationScreening();
    }

    /**
     * Create an instance of {@link DiabetesMotivationalCounselling }
     * 
     * @return
     *     the new instance of {@link DiabetesMotivationalCounselling }
     */
    public DiabetesMotivationalCounselling createDiabetesMotivationalCounselling() {
        return new DiabetesMotivationalCounselling();
    }

    /**
     * Create an instance of {@link DiabetesSelfManagementCollaborative }
     * 
     * @return
     *     the new instance of {@link DiabetesSelfManagementCollaborative }
     */
    public DiabetesSelfManagementCollaborative createDiabetesSelfManagementCollaborative() {
        return new DiabetesSelfManagementCollaborative();
    }

    /**
     * Create an instance of {@link DiabetesSelfManagementChallenges }
     * 
     * @return
     *     the new instance of {@link DiabetesSelfManagementChallenges }
     */
    public DiabetesSelfManagementChallenges createDiabetesSelfManagementChallenges() {
        return new DiabetesSelfManagementChallenges();
    }

    /**
     * Create an instance of {@link DiabetesEducationalSelfManagement }
     * 
     * @return
     *     the new instance of {@link DiabetesEducationalSelfManagement }
     */
    public DiabetesEducationalSelfManagement createDiabetesEducationalSelfManagement() {
        return new DiabetesEducationalSelfManagement();
    }

    /**
     * Create an instance of {@link HypoglycemicEpisodes }
     * 
     * @return
     *     the new instance of {@link HypoglycemicEpisodes }
     */
    public HypoglycemicEpisodes createHypoglycemicEpisodes() {
        return new HypoglycemicEpisodes();
    }

    /**
     * Create an instance of {@link SelfMonitoringBloodGlucose }
     * 
     * @return
     *     the new instance of {@link SelfMonitoringBloodGlucose }
     */
    public SelfMonitoringBloodGlucose createSelfMonitoringBloodGlucose() {
        return new SelfMonitoringBloodGlucose();
    }

    /**
     * Create an instance of {@link ResidualInformation.DataElement }
     * 
     * @return
     *     the new instance of {@link ResidualInformation.DataElement }
     */
    public ResidualInformation.DataElement createResidualInformationDataElement() {
        return new ResidualInformation.DataElement();
    }

    /**
     * Create an instance of {@link PersonNameStandard.OtherNames.OtherName }
     * 
     * @return
     *     the new instance of {@link PersonNameStandard.OtherNames.OtherName }
     */
    public PersonNameStandard.OtherNames.OtherName createPersonNameStandardOtherNamesOtherName() {
        return new PersonNameStandard.OtherNames.OtherName();
    }

    /**
     * Create an instance of {@link PersonNameStandard.LegalName.FirstName }
     * 
     * @return
     *     the new instance of {@link PersonNameStandard.LegalName.FirstName }
     */
    public PersonNameStandard.LegalName.FirstName createPersonNameStandardLegalNameFirstName() {
        return new PersonNameStandard.LegalName.FirstName();
    }

    /**
     * Create an instance of {@link PersonNameStandard.LegalName.LastName }
     * 
     * @return
     *     the new instance of {@link PersonNameStandard.LegalName.LastName }
     */
    public PersonNameStandard.LegalName.LastName createPersonNameStandardLegalNameLastName() {
        return new PersonNameStandard.LegalName.LastName();
    }

    /**
     * Create an instance of {@link PersonNameStandard.LegalName.OtherName }
     * 
     * @return
     *     the new instance of {@link PersonNameStandard.LegalName.OtherName }
     */
    public PersonNameStandard.LegalName.OtherName createPersonNameStandardLegalNameOtherName() {
        return new PersonNameStandard.LegalName.OtherName();
    }

    /**
     * Create an instance of {@link JAXBElement }{@code <}{@link String }{@code >}
     * 
     * @param value
     *     Java instance representing xml element's value.
     * @return
     *     the new instance of {@link JAXBElement }{@code <}{@link String }{@code >}
     */
    @XmlElementDecl(namespace = "cds_dt", name = "phoneNumber", scope = PhoneNumber.class)
    public JAXBElement<String> createPhoneNumberPhoneNumber(String value) {
        return new JAXBElement<>(_PhoneNumberPhoneNumber_QNAME, String.class, PhoneNumber.class, value);
    }

    /**
     * Create an instance of {@link JAXBElement }{@code <}{@link String }{@code >}
     * 
     * @param value
     *     Java instance representing xml element's value.
     * @return
     *     the new instance of {@link JAXBElement }{@code <}{@link String }{@code >}
     */
    @XmlElementDecl(namespace = "cds_dt", name = "extension", scope = PhoneNumber.class)
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    public JAXBElement<String> createPhoneNumberExtension(String value) {
        return new JAXBElement<>(_PhoneNumberExtension_QNAME, String.class, PhoneNumber.class, value);
    }

    /**
     * Create an instance of {@link JAXBElement }{@code <}{@link String }{@code >}
     * 
     * @param value
     *     Java instance representing xml element's value.
     * @return
     *     the new instance of {@link JAXBElement }{@code <}{@link String }{@code >}
     */
    @XmlElementDecl(namespace = "cds_dt", name = "areaCode", scope = PhoneNumber.class)
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    public JAXBElement<String> createPhoneNumberAreaCode(String value) {
        return new JAXBElement<>(_PhoneNumberAreaCode_QNAME, String.class, PhoneNumber.class, value);
    }

    /**
     * Create an instance of {@link JAXBElement }{@code <}{@link String }{@code >}
     * 
     * @param value
     *     Java instance representing xml element's value.
     * @return
     *     the new instance of {@link JAXBElement }{@code <}{@link String }{@code >}
     */
    @XmlElementDecl(namespace = "cds_dt", name = "number", scope = PhoneNumber.class)
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    public JAXBElement<String> createPhoneNumberNumber(String value) {
        return new JAXBElement<>(_PhoneNumberNumber_QNAME, String.class, PhoneNumber.class, value);
    }

    /**
     * Create an instance of {@link JAXBElement }{@code <}{@link String }{@code >}
     * 
     * @param value
     *     Java instance representing xml element's value.
     * @return
     *     the new instance of {@link JAXBElement }{@code <}{@link String }{@code >}
     */
    @XmlElementDecl(namespace = "cds_dt", name = "exchange", scope = PhoneNumber.class)
    @XmlJavaTypeAdapter(CollapsedStringAdapter.class)
    public JAXBElement<String> createPhoneNumberExchange(String value) {
        return new JAXBElement<>(_PhoneNumberExchange_QNAME, String.class, PhoneNumber.class, value);
    }

}
